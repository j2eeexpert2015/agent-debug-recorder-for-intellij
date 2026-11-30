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
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.vfs.VirtualFile;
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
import org.learningfromexperience.agentdebugrecorder.debugger.FrameNamer;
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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Records one project's debugging investigations. Everything it hears (debug sessions, pauses, breakpoint changes,
 * agent hook events) becomes events of the shared report format: the live view's {@link ActivityStore} receives them
 * at once, the {@link HtmlReportWriter} receives the same events when the investigation ends, so view and report
 * always agree.
 *
 * <p><b>Never in the way of debugging</b> (the Eclipse plugin's ADR-009 rule): callers on the debugger, UI or network
 * threads only hand over what they already have; all work runs on one background thread, in order, and any failure is
 * logged, never thrown back.
 *
 * <p><b>When an investigation starts and ends.</b> It starts with the first debug session, the first agent hook
 * event or the Start button. It ends:
 * <ul>
 *   <li>when the agent finishes its turn (the {@code Stop} hook): its last message is the conclusion and the outcome
 *       is {@code FINISHED}; if a debug session is still running, the end waits for that session (or the quiet
 *       period), so the program's end is still recorded;</li>
 *   <li>with the Finish button;</li>
 *   <li>when nothing has happened for {@link RecordingLimits#QUIET} and no debug session is running.</li>
 * </ul>
 * A tool call is shown as running from its {@code PreToolUse} event, so the timeline keeps the order the agent called
 * the tools in; a call with no reply for {@link RecordingLimits#NO_REPLY} is closed as "no reply".
 *
 * <p><b>Only debugging is reported.</b> An investigation in which nothing was debugged (no debug session, pause,
 * breakpoint change or debugger tool call) and that you did not start yourself writes no report; the live view says
 * so. Breakpoint changes are recorded only while an investigation is open; the breakpoints already set when it starts
 * are listed in its first step.
 */
@Service(Service.Level.PROJECT)
public final class RecorderService implements Disposable {

    private static final Logger LOG = Logger.getInstance(RecorderService.class);

    /** Registry key: keep the raw hook payloads in {@code debug-reports/capture} (off by default; for diagnosis). */
    public static final String CAPTURE_KEY = "agent.debug.recorder.capture.hooks";
    static final String MODE = "RECORDED";
    static final String DEBUGGER_CLIENT = "IntelliJ IDEA debugger";
    static final String USER_CLIENT = "You, in IntelliJ IDEA";
    static final String CLAUDE_CODE = "Claude Code (hooks)";
    static final String NOT_DEBUGGED = "No debugging happened, so no report was written.";
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Where the JVM paused, as the Java debugger reported it ({@code java.JvmPauseWatcher}). */
    private record JvmPause(String className, String method, int line) {
    }

    /** How long a pause waits for the JVM's report when it arrives first (both come from the debugger). */
    static final long JVM_WAIT_MS = 500;

    /** A tool call shown as running, waiting for its result. */
    private record Pending(StepKind kind, String title, Instant start, ToolName name, Map<String, Object> input) {
    }

    private final Project project;
    private final ActivityStore store = new ActivityStore();
    private final ExecutorService executor =
            AppExecutorUtil.createBoundedApplicationPoolExecutor("Agent Debug Recorder", 1);
    private final ScheduledFuture<?> quietCheck;
    private volatile @Nullable Path reportFolderOverride;
    private volatile boolean disposed;

    // Confined to the executor thread.
    private @Nullable HtmlReportWriter writer;
    private @Nullable Path writerFolder;
    private final List<ReportEvent> forReport = new ArrayList<>();
    private @Nullable String openId;
    private @Nullable Instant openStartedAt;
    private @Nullable String request;
    private String client = CLAUDE_CODE;
    private @Nullable String effort;
    private boolean byUser;
    private boolean debugged;
    private @Nullable String agentConclusion;
    private boolean agentFinished;
    private @Nullable String lastBreakpointTitle;
    private @Nullable String promptId;
    /** After Finish: the agent turn that is still running; its events are ignored until a new prompt or Start. */
    private @Nullable String heldPromptId;
    private Instant heldSince = Instant.EPOCH;
    private long ignoredAfterFinish;
    private int activeSessions;
    private int counter;
    private Instant lastEvent = Instant.EPOCH;
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final Map<String, JvmPause> jvmPauses = new HashMap<>();
    /** Debug sessions the Java debugger reports pauses for (any thread). */
    private final Set<String> jvmSessions = ConcurrentHashMap.newKeySet();

    public RecorderService(@NotNull Project project) {
        this.project = project;
        this.quietCheck = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(() -> submit(() -> endIfQuiet(Instant.now())), 5, 5, TimeUnit.SECONDS);
    }

    public static @NotNull RecorderService getInstance(@NotNull Project project) {
        return project.getService(RecorderService.class);
    }

    /** What the live view shows. */
    public @NotNull ActivityStore store() {
        return store;
    }

    /** {@code <project>/debug-reports}: reports, and the raw hook events under {@code capture} when enabled. */
    public @NotNull Path reportFolder() {
        Path override = reportFolderOverride;
        if (override != null) return override;
        String base = project.getBasePath();
        return (base == null ? Path.of(System.getProperty("user.home")) : Path.of(base)).resolve("debug-reports");
    }

    // ---------------------------------------------------------------- input, from any thread

    public void startByUser() {
        submit(() -> {
            release();
            if (openId == null) start(null, USER_CLIENT, Instant.now());
            byUser = true;
        });
    }

    public void finishByUser() {
        submit(() -> {
            if (openId == null) return;
            String turn = agentFinished ? null : promptId;
            finish(ReportEvent.Outcome.ENDED_WITHOUT_FINISH, "Recording finished by you in IntelliJ IDEA.");
            // The agent may still be working on the turn: the rest of it must not open a new report (AR-01, Finish).
            heldPromptId = turn;
            heldSince = Instant.now();
        });
    }

    public void sessionStarted(@NotNull String name) {
        Instant at = Instant.now();
        submit(() -> {
            ensureOpen(DEBUGGER_CLIENT, at);
            activeSessions++;
            debugged = true;
            step(StepKind.LAUNCH, "Debug session started: " + name, StepStatus.OK,
                    Steps.observedDetails(List.of("Session: " + name)), at, at);
            store.program(ActivityStore.PROGRAM_RUNNING, null);
        });
    }

    /** The Java debugger will report this session's pauses ({@link #jvmPaused}); a pause then waits for that report. */
    public void jvmWatched(@NotNull String session) {
        jvmSessions.add(session);
    }

    /** Where the JVM paused: class and method as the JVM names them ({@code com.example.Outer$Inner}, {@code lambda$run$0}). */
    public void jvmPaused(@NotNull String session, @NotNull String className, @NotNull String method, int line) {
        submit(() -> jvmPauses.put(session, new JvmPause(className, method, line)));
    }

    /**
     * @param file         the source file of the paused position, or null
     * @param line         1-based
     * @param presentation the debugger's text for the top frame (its format differs between IntelliJ versions; kept as
     *                     a technical detail and used only when neither the JVM nor the code gives the method)
     */
    public void paused(@NotNull String session, @Nullable VirtualFile file, int line, @Nullable String presentation,
                       @NotNull String thread) {
        Instant at = Instant.now();
        submit(() -> pausedStep(session, file, line, presentation, thread, at, true));
    }

    private void pausedStep(String session, @Nullable VirtualFile file, int line, @Nullable String presentation,
                            String thread, Instant at, boolean mayWait) {
        JvmPause jvm = jvmPauses.remove(session);
        if (jvm == null && mayWait && jvmSessions.contains(session)) {
            // The JVM's report has not arrived yet: record the pause once it has, or after a short wait without it.
            AppExecutorUtil.getAppScheduledExecutorService().schedule(
                    () -> submit(() -> pausedStep(session, file, line, presentation, thread, at, false)),
                    JVM_WAIT_MS, TimeUnit.MILLISECONDS);
            return;
        }
        ensureOpen(DEBUGGER_CLIENT, at);
        debugged = true;
        String fileName = file == null ? null : file.getName();
        String frame;
        String method;
        boolean found = true;
        if (jvm != null && (line <= 0 || jvm.line() == line)) {
            int shown = line > 0 ? line : jvm.line();
            frame = Steps.jvmFrame(jvm.className(), jvm.method(), shown);
            method = "Method: " + Steps.methodWords(jvm.method()) + ", from the running program (JVM)";
        } else {
            String why = jvm != null ? "the running program reported line " + jvm.line() + ", not " + line
                    : jvmSessions.contains(session) ? "the running program did not report it"
                    : "not a Java debug session, so the running program is not asked";
            String resolved = FrameNamer.nameOf(project, file, line - 1);
            String parsed = Steps.parsedFrame(presentation);
            if (resolved != null) {
                frame = Steps.frame(resolved, null, fileName, line);
                method = "Method: " + resolved.substring(resolved.lastIndexOf('.') + 1) + ", from the source code at line "
                        + line + " (" + why + ")";
            } else if (parsed != null) {
                frame = parsed;
                method = "Method: from the debugger's frame text (" + why + "; line " + line
                        + " was not found inside a method in the source code)";
            } else {
                frame = Steps.frame(null, fileName, line);
                found = false;
                method = "Method: not found (" + why + "; line " + line + " is not inside a method in the source code"
                        + (presentation == null || presentation.isBlank() ? "; the debugger gave no frame text)"
                        : "; the debugger's frame text below does not name one)");
            }
        }
        String where = found ? Steps.shortWhere(frame)
                : (fileName == null ? "an unknown file" : fileName) + ":" + line + " (method not found)";
        step(StepKind.STOP, "Paused at " + where, StepStatus.OK,
                Steps.pauseDetails(thread, frame, method, session, presentation), at, at);
        store.program(ActivityStore.PROGRAM_PAUSED, found ? where : (fileName == null ? "" : fileName) + ":" + line);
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
        jvmSessions.remove(name);
        submit(() -> {
            jvmPauses.remove(name);
            activeSessions = Math.max(0, activeSessions - 1);
            if (openId == null) return;
            step(StepKind.STOP, "Program ended: " + name, StepStatus.OK, Steps.observedDetails(List.of("Session: " + name)), at, at);
            store.program(ActivityStore.PROGRAM_ENDED, null);
            if (agentFinished && activeSessions == 0) finish(ReportEvent.Outcome.FINISHED, agentConclusion);
        });
    }

    /** @param change "added", "removed" or "changed" */
    public void breakpoint(@NotNull String change, @NotNull String description) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            String title = "Breakpoint " + change + ": " + description;
            // IntelliJ reports one edit as several changes; a change that shows nothing new is not repeated.
            if (title.equals(lastBreakpointTitle)) return;
            lastBreakpointTitle = title;
            debugged = true;
            step(StepKind.BREAKPOINT, title, StepStatus.OK, Steps.observedDetails(List.of(description)), at, at);
        });
    }

    /** One agent hook event; {@code body} is kept as it came in the capture file, when capturing is on. */
    public void hook(@NotNull String body, @NotNull HookEvent event) {
        Instant at = Instant.now();
        submit(() -> {
            if (Registry.is(CAPTURE_KEY, false)) capture(body, at);
            if (held(event, at)) return;
            if (event.promptId() != null) promptId = event.promptId();
            switch (event.event()) {
                case "UserPromptSubmit" -> prompt(event.prompt(), at);
                case "PreToolUse" -> toolStarted(event, at);
                case "PostToolUse", "PostToolUseFailure" -> toolEnded(event, at);
                case "Stop" -> agentStopped(event.lastMessage(), at);
                default -> lastEvent = at;
            }
            if (openId != null) effort(event.effort());
        });
    }

    // ---------------------------------------------------------------- on the executor thread

    /**
     * Whether the event belongs to the agent turn you finished; such events are ignored and counted. A new prompt
     * (another prompt ID) ends the hold, as does Start or a quiet period.
     */
    private boolean held(HookEvent event, Instant at) {
        if (heldPromptId == null) return false;
        boolean sameTurn = heldPromptId.equals(event.promptId())
                || (event.promptId() == null && !"UserPromptSubmit".equals(event.event()));
        if (sameTurn && heldSince.plus(RecordingLimits.QUIET).isAfter(at)) {
            ignoredAfterFinish++;
            heldSince = at;
            LOG.info("Agent Debug Recorder: event after Finish ignored (" + ignoredAfterFinish + " so far)");
            return true;
        }
        release();
        return false;
    }

    private void release() {
        heldPromptId = null;
    }

    private void prompt(@Nullable String prompt, Instant at) {
        if (openId == null) {
            start(prompt, CLAUDE_CODE, at);
        } else if (request == null && prompt != null) {
            // The investigation was opened by the debugger or by you: the prompt becomes its request.
            request = prompt;
            client = CLAUDE_CODE;
            announce();
            lastEvent = at;
        } else if (prompt != null) {
            // A follow-up in the same investigation: the agent's turn goes on.
            agentFinished = false;
            agentConclusion = null;
            step(StepKind.OTHER, "Follow-up prompt", StepStatus.INFO, List.of(Redaction.shorten(prompt)), at, at);
        }
    }

    private void toolStarted(HookEvent event, Instant at) {
        ensureOpen(CLAUDE_CODE, at);
        ToolName name = ToolName.of(event.toolName());
        StepKind kind = Steps.kind(name.tool(), event.toolInput());
        String title = Steps.toolTitle(name, event.toolInput());
        if (qualifies(name)) debugged = true;
        pending.put(toolKey(event), new Pending(kind, title, at, name, event.toolInput()));
        lastEvent = at;
        emit(new ReportEvent.StepStarted(openId, at, kind, title));
    }

    private void toolEnded(HookEvent event, Instant at) {
        ensureOpen(CLAUDE_CODE, at);
        Pending started = pending.remove(toolKey(event));
        ToolName name = started != null ? started.name() : ToolName.of(event.toolName());
        Map<String, Object> input = started != null ? started.input() : event.toolInput();
        StepKind kind = started != null ? started.kind() : Steps.kind(name.tool(), input);
        String title = started != null ? started.title() : Steps.toolTitle(name, input);
        if (qualifies(name)) debugged = true;
        Instant begin = started != null ? started.start()
                : event.durationMs() >= 0 ? at.minusMillis(event.durationMs()) : at;
        if (started == null) emit(new ReportEvent.StepStarted(openId, begin, kind, title));
        boolean failed = "PostToolUseFailure".equals(event.event()) || Steps.failed(event.toolResponse());
        long duration = event.durationMs() >= 0 ? event.durationMs() : Duration.between(begin, at).toMillis();
        lastEvent = at;
        emit(new ReportEvent.StepRecorded(openId, at, kind, failed ? StepStatus.FAILED : StepStatus.OK, title,
                Steps.toolDetails(name, input, event.toolResponse(), event.error(), event.interrupted(), CLAUDE_CODE),
                List.of(), duration));
    }

    /** The agent finished its turn: its last message is the conclusion. */
    private void agentStopped(@Nullable String lastMessage, Instant at) {
        lastEvent = at;
        if (openId == null) return;
        agentFinished = true;
        agentConclusion = RecordingLimits.conclusion(lastMessage);
        closePending(at, "No reply before the agent finished its turn; the outcome is unknown.");
        if (activeSessions == 0) finish(ReportEvent.Outcome.FINISHED, agentConclusion);
    }

    /** The effort level, shown with the request, as soon as the agent first reports it. */
    private void effort(@Nullable String level) {
        if (level == null || level.isBlank() || level.equals(effort)) return;
        effort = level;
        announce();
    }

    /**
     * Whether a call makes the investigation one worth a report (AR-01, Section 10.1): any debugger tool, also a failed
     * one, and the run configuration and build calls that prepare a launch. Reading or searching files does not.
     */
    static boolean qualifies(ToolName name) {
        String tool = name.tool();
        return tool.startsWith("xdebug_") || tool.equals("get_run_configurations") || tool.equals("build_project");
    }

    /** Calls are paired by agent session and tool-use ID (AR-02); parallel calls arrive interleaved. */
    private static String toolKey(HookEvent event) {
        return event.sessionId() + ":" + (event.toolUseId() != null ? event.toolUseId() : String.valueOf(event.toolName()));
    }

    private void ensureOpen(String by, Instant at) {
        if (openId == null) start(null, by, at);
    }

    private void start(@Nullable String prompt, String by, Instant at) {
        openId = "intellij-" + ID_TIME.format(LocalDateTime.now()) + "-" + (++counter);
        openStartedAt = at;
        request = prompt;
        client = by;
        effort = null;
        byUser = false;
        debugged = activeSessions > 0;
        agentFinished = false;
        agentConclusion = null;
        lastBreakpointTitle = null;
        pending.clear();
        forReport.clear();
        lastEvent = at;
        announce();
        List<String> breakpoints = currentBreakpoints();
        step(StepKind.BREAKPOINT, "Breakpoints at start: " + breakpoints.size(), StepStatus.INFO,
                Steps.observedDetails(breakpoints), at, at);
    }

    /** Sends the investigation's start; again whenever its request or effort becomes known (same ID, same start). */
    private void announce() {
        if (openId == null) return;
        emit(new ReportEvent.InvestigationStarted(openId, openStartedAt == null ? Instant.now() : openStartedAt, MODE,
                client, request, request != null, null, null, effort));
    }

    private void finish(ReportEvent.Outcome outcome, @Nullable String conclusion) {
        if (openId == null) return;
        Instant now = Instant.now();
        boolean report = debugged || byUser;
        String text = report ? conclusion
                : conclusion == null ? NOT_DEBUGGED : conclusion + "\n\n" + NOT_DEBUGGED;
        ReportEvent.InvestigationFinished finished =
                new ReportEvent.InvestigationFinished(openId, now, outcome, text, List.of());
        feed(ActivityEvents.json(finished));
        if (report) {
            int before = writer == null || !reportFolder().equals(writerFolder) ? 0 : writer.writtenReports().size();
            List<ReportEvent> events = List.copyOf(forReport);
            withWriter(w -> {
                for (ReportEvent event : events) send(w, event);
                w.investigationFinished(finished);
            });
            if (writer != null && writer.writtenReports().size() > before) {
                List<Path> written = writer.writtenReports();
                reportWritten(written.get(written.size() - 1));
            }
        }
        openId = null;
        openStartedAt = null;
        pending.clear();
        forReport.clear();
        agentFinished = false;
        agentConclusion = null;
    }

    /** Closes calls with no reply in time, then ends the investigation if everything has been quiet. */
    void endIfQuiet(Instant now) {
        if (openId == null) return;
        closePending(now.minus(RecordingLimits.NO_REPLY), now, "No reply from the agent within "
                + RecordingLimits.NO_REPLY.toMinutes() + " minutes; the outcome is unknown.");
        // After the agent's Stop, a debug session it left running does not keep the recording open past the quiet period.
        if ((activeSessions > 0 && !agentFinished) || !pending.isEmpty()
                || !lastEvent.plus(RecordingLimits.QUIET).isBefore(now)) return;
        if (agentFinished) finish(ReportEvent.Outcome.FINISHED, agentConclusion);
        else finish(ReportEvent.Outcome.ENDED_WITHOUT_FINISH, "Recording ended: no debug session and no agent activity for "
                + RecordingLimits.QUIET.toMinutes() + " minutes.");
    }

    private void closePending(Instant at, String why) {
        closePending(at, at, why);
    }

    /** Closes the calls started before {@code startedBefore} as "outcome unknown" (never as failed: AR-01). */
    private void closePending(Instant startedBefore, Instant at, String why) {
        for (Iterator<Pending> it = pending.values().iterator(); it.hasNext(); ) {
            Pending call = it.next();
            if (call.start().isAfter(startedBefore)) continue;
            it.remove();
            emit(new ReportEvent.StepRecorded(openId, at, call.kind(), StepStatus.INFO, call.title(), List.of(why),
                    List.of(), -1));
        }
    }

    private void step(StepKind kind, String title, StepStatus status, List<String> details, Instant start, Instant end) {
        if (openId == null) return;
        lastEvent = end.isAfter(lastEvent) ? end : lastEvent;
        Instant begin = start.isAfter(end) ? end : start;
        emit(new ReportEvent.StepStarted(openId, begin, kind, title));
        emit(new ReportEvent.StepRecorded(openId, end, kind, status, title, details, List.of(),
                Duration.between(begin, end).toMillis()));
    }

    /** To the live view now; to the report when the investigation ends (if it is reported). */
    private void emit(ReportEvent event) {
        feed(json(event));
        forReport.add(event);
    }

    /** {@code ActivityEvents.json} has one overload per event type; this picks it for any event the recorder sends. */
    private static String json(ReportEvent event) {
        if (event instanceof ReportEvent.InvestigationStarted e) return ActivityEvents.json(e);
        if (event instanceof ReportEvent.StepStarted e) return ActivityEvents.json(e);
        if (event instanceof ReportEvent.StepRecorded e) return ActivityEvents.json(e);
        if (event instanceof ReportEvent.InvestigationFinished e) return ActivityEvents.json(e);
        throw new IllegalArgumentException("Not an event the recorder sends: " + event.getClass().getSimpleName());
    }

    private static void send(HtmlReportWriter w, ReportEvent event) {
        if (event instanceof ReportEvent.InvestigationStarted e) w.investigationStarted(e);
        else if (event instanceof ReportEvent.StepStarted e) w.stepStarted(e);
        else if (event instanceof ReportEvent.StepRecorded e) w.stepRecorded(e);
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
            // A new writer when the report folder changed (the folder is read when the writer is made).
            Path folder = reportFolder();
            if (writer == null || !folder.equals(writerFolder)) {
                writer = new HtmlReportWriter(new ReportSettings("html", folder, project.getName()));
                writerFolder = folder;
            }
            call.run(writer);
        } catch (Exception e) {
            LOG.warn("Agent Debug Recorder: report writer failed", e);
        }
    }

    private List<String> currentBreakpoints() {
        try {
            XBreakpoint<?>[] all = ReadAction.nonBlocking(
                    () -> XDebuggerManager.getInstance(project).getBreakpointManager().getAllBreakpoints())
                    .executeSynchronously();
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
            if (disposed || project.isDisposed()) return;
            try {
                work.run();
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: recording failed", e);
            }
        });
    }

    /**
     * Stops at once and waits for nothing (AR-05, decision D11): an investigation still open when the project closes
     * is lost, which is documented as best effort.
     */
    @Override
    public void dispose() {
        disposed = true;
        quietCheck.cancel(false);
        executor.shutdownNow();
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

    /** Ends whatever an earlier test left open, without a report and without holding its agent turn. */
    @TestOnly
    public void resetForTest() throws Exception {
        executor.submit(() -> {
            openId = null;
            pending.clear();
            forReport.clear();
            heldPromptId = null;
            promptId = null;
            jvmPauses.clear();
            jvmSessions.clear();
            activeSessions = 0;
            agentFinished = false;
            agentConclusion = null;
        }).get(10, TimeUnit.SECONDS);
    }

    /** Runs the quiet check as if it were {@code now}. */
    @TestOnly
    public void checkQuietAt(@NotNull Instant now) throws Exception {
        executor.submit(() -> endIfQuiet(now)).get(10, TimeUnit.SECONDS);
    }
}
