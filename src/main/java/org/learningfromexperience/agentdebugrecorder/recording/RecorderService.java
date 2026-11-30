package org.learningfromexperience.agentdebugrecorder.recording;

import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.xdebugger.XDebuggerManager;
import com.intellij.xdebugger.breakpoints.XBreakpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;
import org.learningfromexperience.agentdebug.report.ActivityEvents;
import org.learningfromexperience.agentdebug.report.HtmlReportWriter;
import org.learningfromexperience.agentdebug.report.Redaction;
import org.learningfromexperience.agentdebug.report.ReportEvent;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepKind;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;
import org.learningfromexperience.agentdebug.report.ReportSettings;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.debugger.BreakpointTracker;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Records one project's debugging investigations. Everything it hears (debug sessions, pauses, breakpoint changes,
 * agent hook events) becomes events of the shared report format: the live view's {@link ActivityStore} and the
 * {@link HtmlReportWriter} receive the same events, so view and report always agree.
 *
 * <p><b>Never in the way of debugging</b> (the Eclipse plugin's ADR-009 rule): callers on the debugger, UI or network
 * threads only hand over what they already have; all work runs on one background thread, in order, and any failure is
 * logged, never thrown back.
 *
 * <p><b>When an investigation starts and ends.</b> It starts with the first debug session, the first agent hook
 * event or the Start button, and ends with the Finish button or when everything has been quiet for a while (no debug
 * session and no event for {@link #QUIET_AFTER_SESSIONS}). Breakpoint changes are recorded only while an investigation
 * is open; the breakpoints already set when it starts are listed in its first step.
 */
@Service(Service.Level.PROJECT)
public final class RecorderService implements Disposable {

    private static final Logger LOG = Logger.getInstance(RecorderService.class);

    static final Duration QUIET_AFTER_SESSIONS = Duration.ofSeconds(30);
    static final Duration QUIET_WITHOUT_SESSION = Duration.ofMinutes(10);
    static final String MODE = "RECORDED";
    static final String DEBUGGER_CLIENT = "IntelliJ IDEA debugger";
    static final String USER_CLIENT = "You, in IntelliJ IDEA";
    static final String CLAUDE_CODE = "Claude Code (hooks)";
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Project project;
    private final ActivityStore store = new ActivityStore();
    private final ExecutorService executor =
            AppExecutorUtil.createBoundedApplicationPoolExecutor("Agent Debug Recorder", 1);
    private final ScheduledFuture<?> quietCheck;
    private volatile @Nullable Path reportFolderOverride;
    private volatile boolean disposed;

    // Confined to the executor thread.
    private @Nullable HtmlReportWriter writer;
    private @Nullable String openId;
    private @Nullable Instant openStartedAt;
    private boolean hasRequest;
    private boolean sawSession;
    private int activeSessions;
    private int counter;
    private Instant lastEvent = Instant.EPOCH;
    private final Map<String, Deque<Instant>> toolStarts = new HashMap<>();

    public RecorderService(@NotNull Project project) {
        this.project = project;
        this.quietCheck = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(() -> submit(this::endIfQuiet), 5, 5, TimeUnit.SECONDS);
    }

    public static @NotNull RecorderService getInstance(@NotNull Project project) {
        return project.getService(RecorderService.class);
    }

    /** What the live view shows. */
    public @NotNull ActivityStore store() {
        return store;
    }

    /** {@code <project>/debug-reports}: reports, and the raw hook events under {@code capture}. */
    public @NotNull Path reportFolder() {
        Path override = reportFolderOverride;
        if (override != null) return override;
        String base = project.getBasePath();
        return (base == null ? Path.of(System.getProperty("user.home")) : Path.of(base)).resolve("debug-reports");
    }

    // ---------------------------------------------------------------- input, from any thread

    public void startByUser() {
        submit(() -> {
            if (openId == null) start(null, USER_CLIENT);
        });
    }

    public void finishByUser() {
        submit(() -> finish("Recording finished by you in IntelliJ IDEA."));
    }

    public void sessionStarted(@NotNull String name) {
        Instant at = Instant.now();
        submit(() -> {
            ensureOpen(DEBUGGER_CLIENT);
            activeSessions++;
            sawSession = true;
            step(StepKind.LAUNCH, "Debug session started: " + name, StepStatus.OK,
                    Steps.observedDetails(List.of("Session: " + name)), at, at);
            store.program(ActivityStore.PROGRAM_RUNNING, null);
        });
    }

    /**
     * @param line         1-based
     * @param presentation the debugger's text for the top frame, for example {@code quote:24, OrderService (com.x)}
     */
    public void paused(@NotNull String session, @Nullable String fileName, int line, @Nullable String presentation,
                       @NotNull String thread) {
        Instant at = Instant.now();
        submit(() -> {
            ensureOpen(DEBUGGER_CLIENT);
            String frame = Steps.frame(presentation, fileName, line);
            String where = Steps.shortWhere(frame);
            step(StepKind.STOP, "Paused at " + where, StepStatus.OK, Steps.pauseDetails(thread, frame, session), at, at);
            store.program(ActivityStore.PROGRAM_PAUSED, where);
        });
    }

    public void resumed(@NotNull String session) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            step(StepKind.STEP, "Resumed: " + session, StepStatus.OK, Steps.observedDetails(List.of("Session: " + session)), at, at);
            store.program(ActivityStore.PROGRAM_RUNNING, null);
        });
    }

    public void sessionStopped(@NotNull String name) {
        Instant at = Instant.now();
        submit(() -> {
            activeSessions = Math.max(0, activeSessions - 1);
            if (openId == null) return;
            step(StepKind.STOP, "Program ended: " + name, StepStatus.OK, Steps.observedDetails(List.of("Session: " + name)), at, at);
            store.program(ActivityStore.PROGRAM_ENDED, null);
        });
    }

    /** @param change "added", "removed" or "changed" */
    public void breakpoint(@NotNull String change, @NotNull String description) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            step(StepKind.BREAKPOINT, "Breakpoint " + change + ": " + description, StepStatus.OK,
                    Steps.observedDetails(List.of(description)), at, at);
        });
    }

    /** One agent hook event; {@code body} is kept as it came, in the capture file. */
    public void hook(@NotNull String body, @NotNull HookEvent event) {
        Instant at = Instant.now();
        submit(() -> {
            capture(body, at);
            switch (event.event()) {
                case "UserPromptSubmit" -> prompt(event.prompt(), at);
                case "PreToolUse" -> {
                    ensureOpen(CLAUDE_CODE);
                    toolStarts.computeIfAbsent(toolKey(event), k -> new ArrayDeque<>()).addLast(at);
                    lastEvent = at;
                }
                case "PostToolUse", "PostToolUseFailure" -> toolCalled(event, at);
                case "Stop" -> {
                    if (openId != null) step(StepKind.OTHER, "Agent finished its turn", StepStatus.INFO, List.of(), at, at);
                }
                default -> lastEvent = at;
            }
        });
    }

    // ---------------------------------------------------------------- on the executor thread

    private void prompt(@Nullable String prompt, Instant at) {
        if (openId == null) {
            start(prompt, CLAUDE_CODE);
        } else if (!hasRequest && prompt != null) {
            // The investigation was opened by the debugger: the prompt becomes its request.
            ReportEvent.InvestigationStarted again = new ReportEvent.InvestigationStarted(openId,
                    openStartedAt == null ? at : openStartedAt, MODE, CLAUDE_CODE, prompt, true);
            feed(ActivityEvents.json(again));
            withWriter(w -> w.investigationStarted(again));
            hasRequest = true;
            lastEvent = at;
        } else if (prompt != null) {
            step(StepKind.OTHER, "Follow-up prompt", StepStatus.INFO, List.of(Redaction.shorten(prompt)), at, at);
        }
    }

    private void toolCalled(HookEvent event, Instant at) {
        ensureOpen(CLAUDE_CODE);
        Deque<Instant> starts = toolStarts.get(toolKey(event));
        Instant start = starts == null || starts.isEmpty() ? at : starts.pollFirst();
        ToolName name = ToolName.of(event.toolName());
        boolean failed = "PostToolUseFailure".equals(event.event()) || Steps.failed(event.toolResponse());
        step(Steps.kind(name.tool()), Steps.toolTitle(name, event.toolInput()), failed ? StepStatus.FAILED : StepStatus.OK,
                Steps.toolDetails(name, event.toolInput(), event.toolResponse(), CLAUDE_CODE), start, at);
    }

    private static String toolKey(HookEvent event) {
        return event.toolUseId() != null ? event.toolUseId() : String.valueOf(event.toolName());
    }

    private void ensureOpen(String client) {
        if (openId == null) start(null, client);
    }

    private void start(@Nullable String request, String client) {
        Instant now = Instant.now();
        openId = "intellij-" + ID_TIME.format(LocalDateTime.now()) + "-" + (++counter);
        openStartedAt = now;
        hasRequest = request != null;
        sawSession = activeSessions > 0;
        toolStarts.clear();
        lastEvent = now;
        ReportEvent.InvestigationStarted started =
                new ReportEvent.InvestigationStarted(openId, now, MODE, client, request, request != null);
        feed(ActivityEvents.json(started));
        withWriter(w -> w.investigationStarted(started));
        List<String> breakpoints = currentBreakpoints();
        step(StepKind.BREAKPOINT, "Breakpoints at start: " + breakpoints.size(), StepStatus.INFO,
                Steps.observedDetails(breakpoints), now, now);
    }

    private void finish(String conclusion) {
        if (openId == null) return;
        Instant now = Instant.now();
        ReportEvent.InvestigationFinished finished = new ReportEvent.InvestigationFinished(openId, now,
                ReportEvent.Outcome.ENDED_WITHOUT_FINISH, conclusion, List.of());
        feed(ActivityEvents.json(finished));
        int before = writer == null ? 0 : writer.writtenReports().size();
        withWriter(w -> w.investigationFinished(finished));
        openId = null;
        openStartedAt = null;
        toolStarts.clear();
        if (writer != null && writer.writtenReports().size() > before) {
            List<Path> written = writer.writtenReports();
            reportWritten(written.get(written.size() - 1));
        }
    }

    private void endIfQuiet() {
        if (openId == null) return;
        Instant now = Instant.now();
        if (sawSession && activeSessions == 0 && lastEvent.plus(QUIET_AFTER_SESSIONS).isBefore(now)) {
            finish("Recording ended: no debug session and no agent activity for "
                    + QUIET_AFTER_SESSIONS.toSeconds() + " seconds.");
        } else if (!sawSession && activeSessions == 0 && lastEvent.plus(QUIET_WITHOUT_SESSION).isBefore(now)) {
            finish("Recording ended: no activity for " + QUIET_WITHOUT_SESSION.toMinutes() + " minutes.");
        }
    }

    private void step(StepKind kind, String title, StepStatus status, List<String> details, Instant start, Instant end) {
        if (openId == null) return;
        lastEvent = end.isAfter(lastEvent) ? end : lastEvent;
        Instant begin = start.isAfter(end) ? end : start;
        ReportEvent.StepStarted started = new ReportEvent.StepStarted(openId, begin, kind, title);
        ReportEvent.StepRecorded recorded = new ReportEvent.StepRecorded(openId, end, kind, status, title, details,
                List.of(), Duration.between(begin, end).toMillis());
        feed(ActivityEvents.json(started));
        feed(ActivityEvents.json(recorded));
        withWriter(w -> {
            w.stepStarted(started);
            w.stepRecorded(recorded);
        });
    }

    private void feed(String json) {
        String reply = store.accept(ActivityEvents.encode(json));
        if (!reply.contains("success")) LOG.warn("Agent Debug Recorder: event not taken by the live view: " + reply);
    }

    private interface WriterCall {
        void run(HtmlReportWriter writer) throws Exception;
    }

    private void withWriter(WriterCall call) {
        try {
            if (writer == null) writer = new HtmlReportWriter(new ReportSettings("html", reportFolder(), project.getName()));
            call.run(writer);
        } catch (Exception e) {
            LOG.warn("Agent Debug Recorder: report writer failed", e);
        }
    }

    private List<String> currentBreakpoints() {
        try {
            XBreakpoint<?>[] all = ReadAction.compute(
                    () -> XDebuggerManager.getInstance(project).getBreakpointManager().getAllBreakpoints());
            List<String> lines = new ArrayList<>();
            for (XBreakpoint<?> breakpoint : all)
                if (breakpoint.isEnabled()) lines.add(BreakpointTracker.describe(breakpoint));
            return lines;
        } catch (RuntimeException e) {
            LOG.warn("Agent Debug Recorder: could not list breakpoints", e);
            return List.of();
        }
    }

    /** Appends the raw hook payload, one JSON line, to {@code debug-reports/capture/claude-hooks-<date>.jsonl}. */
    private void capture(String body, Instant at) {
        try {
            Path folder = Files.createDirectories(reportFolder().resolve("capture"));
            Path file = folder.resolve("claude-hooks-" + LocalDate.now() + ".jsonl");
            String line = "{\"receivedAt\":\"" + at + "\",\"payload\":" + body.replace('\r', ' ').replace('\n', ' ') + "}\n";
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Agent Debug Recorder: could not write the hook capture file", e);
        }
    }

    private void reportWritten(Path file) {
        if (disposed || project.isDisposed()) return;
        NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(AgentDebugRecorderBundle.message("notification.report.written", file.getFileName()),
                        NotificationType.INFORMATION)
                .addAction(NotificationAction.createSimpleExpiring(
                        AgentDebugRecorderBundle.message("notification.report.open"), () -> BrowserUtil.browse(file.toFile())))
                .notify(project);
    }

    private void submit(Runnable work) {
        if (disposed) return;
        executor.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: recording failed", e);
            }
        });
    }

    @Override
    public void dispose() {
        quietCheck.cancel(false);
        disposed = true;
        Future<?> last = executor.submit(() -> {
            try {
                finish("Recording ended: the project was closed.");
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: could not finish the recording", e);
            }
        });
        try {
            last.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.info("Agent Debug Recorder: last recording not finished in time");
        }
        executor.shutdown();
    }

    // ---------------------------------------------------------------- tests

    @TestOnly
    public void useReportFolder(@NotNull Path folder) {
        reportFolderOverride = folder;
    }

    /** Waits until everything handed over so far has been recorded. */
    @TestOnly
    public void awaitRecorded() throws Exception {
        executor.submit(() -> { }).get(10, TimeUnit.SECONDS);
    }
}
