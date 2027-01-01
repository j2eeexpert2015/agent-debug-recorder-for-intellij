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
import com.intellij.ui.JBColor;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.xdebugger.XDebuggerManager;
import com.intellij.xdebugger.breakpoints.XBreakpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;
import org.learningfromexperience.agentdebug.report.ActivityEvents;
import org.learningfromexperience.agentdebug.report.HtmlReportWriter;
import org.learningfromexperience.agentdebug.report.IdeLook;
import org.learningfromexperience.agentdebug.report.ReportEvent;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepKind;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;
import org.learningfromexperience.agentdebug.report.ReportSettings;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.debugger.BreakpointTracker;
import org.learningfromexperience.agentdebugrecorder.debugger.FrameNamer;
import org.learningfromexperience.agentdebugrecorder.hooks.CaptureRedaction;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeHookSettings;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupFlow;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupService;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupState;
import org.learningfromexperience.agentdebugrecorder.ui.LiveView;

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
import java.util.HashSet;
import java.util.Iterator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.LongSupplier;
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
 * <p><b>When an investigation starts and ends</b> (Ayan, 1 Dec 2026: "Claude starts, we start; Claude answers, we
 * stop"). It starts with your prompt to Claude Code (or the agent's first hook event, when the recorder started in the
 * middle of a turn); debugging without a prompt is not recorded. Each time Claude answers (the {@code Stop} hook) the
 * report is written, with the program's status at that moment: IntelliJ normally keeps the debug session on, so the
 * report never waits for the program to end. A reply in the same Claude conversation (its session ID) continues the same
 * investigation, including what the debugger did in between (the pause your request caused), and the report is
 * written again at the next answer. A prompt from another Claude conversation ({@code /clear}, a new {@code claude})
 * closes it and starts a new one. Your prompts and the agent's answers are steps of their own ("You: ...",
 * "Agent (Claude): ..."), marked by a {@code Message:} line, so the page shows the conversation apart from the tool calls.
 * <p>
 * A tool call is shown as running from its {@code PreToolUse} event, so the timeline keeps the order the agent called
 * the tools in; a call with no reply for {@link RecordingLimits#NO_REPLY} is closed as "no reply".
 *
 * <p><b>Only debugging is reported.</b> An investigation in which nothing was debugged (no debug session, pause,
 * breakpoint change or debugger tool call) writes no report. Debugger events are recorded only while an investigation
 * is open; the breakpoints already set when it starts, and a program already being debugged, are listed at its start.
 */
@Service(Service.Level.PROJECT)
public final class RecorderService implements Disposable {

    private static final Logger LOG = Logger.getInstance(RecorderService.class);

    /** Registry key: keep the raw hook payloads in {@code debug-reports/capture} (off by default; for diagnosis). */
    public static final String CAPTURE_KEY = "agent.debug.recorder.capture.hooks";
    static final String MODE = "RECORDED";
    static final String CLAUDE_CODE = Steps.HOOK_CLIENT + " (hooks)";
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Where the JVM paused, as the Java debugger reported it ({@code java.JvmPauseWatcher}). */
    private record JvmPause(String className, String method, int line, List<String> frames, List<String[]> variables) {
    }

    /** An agent launch that failed, to explain a debug session that starts after it (late launch). */
    private record FailedLaunch(String title, Instant at, @Nullable String error) {
    }

    /** How long a pause waits for the JVM's report when it arrives first (both come from the debugger). */
    static final long JVM_WAIT_MS = 500;

    /** A tool call shown as running, waiting for its result. */
    /** A call waiting for its result; {@code routed} is the {@code execute_tool} command it came in, or null (REC-87). */
    private record Pending(StepKind kind, String title, Instant start, ToolName name, Map<String, Object> input,
                           @Nullable String routed) {
    }

    private final Project project;
    private final ActivityStore store = new ActivityStore();
    private final ExecutorService executor =
            AppExecutorUtil.createBoundedApplicationPoolExecutor("Agent Debug Recorder", 1);
    private final ScheduledFuture<?> staleCheck;
    private volatile @Nullable Path reportFolderOverride;
    private volatile boolean disposed;

    // Confined to the executor thread.
    /** The report of the open investigation once written: written again, in place, at each later answer. */
    /** Written on the recorder's thread, read by Open report on the UI thread. */
    private volatile @Nullable Path reportFile;
    /** The Claude conversation (hook session ID) the open investigation belongs to. */
    private @Nullable String openSession;
    private final List<ReportEvent> forReport = new ArrayList<>();
    /** REC-162: the open investigation's model usage, from Claude Code's telemetry (empty without it). */
    private ModelUsage.Tally modelUsage = new ModelUsage.Tally();
    private @Nullable String openId;
    private @Nullable Instant openStartedAt;
    private @Nullable String request;
    private @Nullable String effort;
    private boolean debugged;
    private @Nullable String agentConclusion;
    /** The lines at the place the agent's answer names as the root cause (CauseSource), for the report; null if none. */
    private @Nullable String answerAnalysis;
    /** The agent's reply at the end of each turn, with the follow-up it answered (null for the first turn). */
    private final List<String[]> replies = new ArrayList<>();
    /** StopFailure and the permission Notification (v0.3-16); "waiting for your input" is ignored. */
    private final AgentLifecycle lifecycle = new AgentLifecycle();
    /** What the agent's current turn answers, in words ("your follow-up \u201cdone\u201d"); null for the request. */
    private @Nullable String answering;
    private boolean agentFinished;
    /**
     * REC-132: the agent's own background tasks still running (Monitor, a shell command left running), by task ID as its
     * result gave it. An answer while one it waits for runs (not a shell command, REC-207) is an update, not the end of
     * the debugging.
     */
    private final Map<String, Background> backgroundTasks = new LinkedHashMap<>();

    /**
     * REC-207: a background task of the agent: its tool ({@code Monitor}, {@code Bash}, ...), when its call started, its
     * command and the agent's description of it, and the port the description or command names (or null).
     */
    private record Background(String tool, Instant begin, String command, String what, @Nullable String port) {
        /** A shell command left running (a server): the agent does not wait for it, unlike a Monitor or a subagent. */
        boolean shell() {
            return "Bash".equals(tool) || "PowerShell".equals(tool);
        }
    }
    /** REC-134: when the agent last asked for your permission while one of its calls was open; null otherwise. */
    private @Nullable Instant permissionAskedAt;
    private @Nullable String lastBreakpointTitle;
    private int activeSessions;
    /** The program's state as the debugger last reported it, kept also between investigations: shown at their start
     * and at each answer. */
    private @Nullable String programState;
    private @Nullable String programWhere;
    private @Nullable String programName;
    /** After Stop Recording or SessionEnd: the rest of that conversation is ignored until your next prompt. */
    private boolean holdTurn;
    private int counter;
    private Instant lastEvent = Instant.EPOCH;
    /** SilenceHints: a debug session started during the open recording; a call of an MCP server was recorded in it. */
    private boolean sessionDuringRecording;
    private boolean sawServerCall;
    /** Each hint once per IntelliJ start (this service lives as long as the project is open). */
    private boolean nothingFromAgentShown;
    private boolean noDebuggerCallsShown;
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final Map<String, JvmPause> jvmPauses = new HashMap<>();
    /** Debug sessions the Java debugger reports pauses for (any thread). */
    private final Set<String> jvmSessions = ConcurrentHashMap.newKeySet();
    private final Set<String> jvmLooking = ConcurrentHashMap.newKeySet();
    /** Breakpoint changes the debugger reported during an agent's breakpoint call: shown in that call, not as steps. */
    private final Map<String, List<String>> observedDuring = new HashMap<>();
    private @Nullable FailedLaunch lastFailedLaunch;
    /** REC-209: logpoint hits IntelliJ reported during the open recording, by the agent's call running at the time. */
    private final LogpointHits logpoints = new LogpointHits();
    /** REC-209: class and method at a logpoint's place ({@code PricingService.java:34}), looked up once per place. */
    private final Map<String, String[]> logpointMethods = new HashMap<>();
    /** REC-209: the places of the line breakpoints and logpoints set before the recording started (yours). */
    private final Set<String> placesAtStart = new HashSet<>();
    /** REC-209: writes the hits that came with no agent call running, once 2 seconds pass without another. */
    private @Nullable ScheduledFuture<?> looseFlush;
    /** REC-209 (item 4): per running call, the pending update of its logpoint lines to the live view, at most one per 2 s. */
    private final Map<String, ScheduledFuture<?>> logpointProgress = new HashMap<>();
    /** What IntelliJ does between a launch request and the debug session: launch, build, indexing (v0.3-31). */
    private final LaunchActivityTracker launches = new LaunchActivityTracker();

    public RecorderService(@NotNull Project project) {
        this.project = project;
        this.staleCheck = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(() -> submit(() -> closeStaleCalls(Instant.now())), 5, 5, TimeUnit.SECONDS);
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

    /** The report written for the open investigation so far (first at the agent's answer), or null. For Open report. */
    public @Nullable Path currentReport() {
        return reportFile;
    }

    /**
     * Stop Recording (End Investigation until v0.3-40, Mark as Finished until v0.3-37; Ayan 3 Dec 15:35: the button
     * ends the recording, not the agent's investigation, which goes on). Its report is written one last time with
     * everything recorded so far, ending in "Recording stopped (from recorder - Stop Recording)"; the agent and the
     * program are not touched. What the agent still sends for this turn is ignored; your next prompt starts a new
     * recording.
     */
    public void stopRecording() {
        submit(() -> {
            if (openId == null) return;
            close(Instant.now(), Steps.STOP_RECORDING, List.of("You clicked Stop Recording in Agent Debug Recorder. "
                    + "The " + Steps.AGENT + " was not stopped."),
                    Steps.RECORDER_SOURCE);
            holdTurn = true;
        });
    }

    public void sessionStarted(@NotNull String name) {
        Instant at = Instant.now();
        submit(() -> {
            activeSessions++;
            programState = ActivityStore.PROGRAM_RUNNING;
            programWhere = null;
            programName = name;
            // Debugging without a prompt is not recorded (Ayan, 1 Dec 2026): only the program's state is kept.
            if (openId == null) {
                hintIfNothingFromAgent();
                return;
            }
            debugged = true;
            sessionDuringRecording = true;
            List<String> lines = new ArrayList<>(List.of("Session: " + name));
            String launching = pendingKey(t -> t.equals("xdebug_start_debugger_session"));
            if (launching != null) {
                Pending call = pending.get(launching);
                lines.add("Started while the launch call from the " + Steps.AGENT + " was still waiting ("
                        + Duration.between(call.start(), at).toSeconds() + " s after the call began).");
            } else if (lastFailedLaunch != null && lastFailedLaunch.at().plus(RecordingLimits.QUIET).isAfter(at)) {
                // What was observed, not a conclusion: a session of this name started this long after the call failed
                // (Ayan, 1 Dec 23:07). Shown under the step in the Timeline.
                String error = lastFailedLaunch.error();
                lines.add("Started " + Duration.between(lastFailedLaunch.at(), at).toSeconds() + " s after the launch call from the " + Steps.AGENT + " "
                        + (error != null && error.toLowerCase(java.util.Locale.ROOT).contains("timed out") ? "timed out."
                        : "failed" + (error == null ? "." : " (" + error + ").")));
            }
            step(StepKind.LAUNCH, "Debug session started: " + name, StepStatus.OK, Steps.observedDetails(lines), at, at);
            store.program(ActivityStore.PROGRAM_RUNNING, null);
        });
    }

    // ---------------------------------------------------------------- IntelliJ's launch pipeline (launch package)

    /** IntelliJ scheduled a run or debug ({@code ExecutionListener.processStartScheduled}). */
    public void launchScheduled(@NotNull Object key, @NotNull LongSupplier executionId, @NotNull String config,
                                @NotNull String executor) {
        Instant at = Instant.now();
        submit(() -> apply(launches.scheduled(key, executionId, config, executor, at, recording())));
    }

    /** Its Before launch tasks are done; IntelliJ starts the process ({@code processStarting}). */
    public void launchStarting(@NotNull Object key) {
        Instant at = Instant.now();
        submit(() -> launches.starting(key, at));
    }

    /** The process runs ({@code processStarted}). */
    public void launchStarted(@NotNull Object key) {
        Instant at = Instant.now();
        submit(() -> apply(launches.started(key, at)));
    }

    /** IntelliJ did not start it ({@code processNotStarted}). */
    public void launchNotStarted(@NotNull Object key, @Nullable String cause) {
        Instant at = Instant.now();
        submit(() -> apply(launches.notStarted(key, cause, at)));
    }

    /** A build started ({@code ProjectTaskListener.started}); {@code sessionId} is a launch's execution id for a Before launch build. */
    public void buildStarted(@NotNull Object key, @Nullable Object sessionId, @Nullable String config) {
        Instant at = Instant.now();
        submit(() -> apply(launches.buildStarted(key, sessionId, config, at, recording())));
    }

    /** The build ended ({@code ProjectTaskListener.finished}). */
    public void buildFinished(@NotNull Object key, boolean aborted, boolean errors) {
        Instant at = Instant.now();
        submit(() -> apply(launches.buildFinished(key, aborted, errors, at)));
    }

    /**
     * REC-162: model calls from Claude Code's telemetry (any session on this machine); those of the open investigation's
     * Claude Code session are added up and shown, the others are ignored. A call reported again is counted once.
     */
    public void usage(@NotNull List<ModelUsage.Call> calls) {
        submit(() -> {
            if (openId == null || openSession == null) return;
            boolean changed = false;
            for (ModelUsage.Call c : calls) if (openSession.equals(c.sessionId())) changed |= modelUsage.add(c);
            if (!changed) return;
            ReportEvent.UsageRecorded event = new ReportEvent.UsageRecorded(openId, Instant.now(), modelUsage.json());
            feed(json(event));
            forReport.removeIf(e -> e instanceof ReportEvent.UsageRecorded);   // only the newest counts
            forReport.add(event);
        });
    }

    /** REC-152 (G1): a finished test run in IntelliJ IDEA, as a step of the open investigation. */
    /** REC-170: IntelliJ started a test run: a running step, which its progress and its result then complete. */
    public void testsStarted(@NotNull String name) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            lastEvent = at.isAfter(lastEvent) ? at : lastEvent;
            emit(new ReportEvent.StepStarted(openId, at, StepKind.OTHER, TestResults.TITLE + (name.isBlank() ? "tests" : name)));
        });
    }

    /** REC-170: the tests of a run going on, as they pass or fail; to the live view only (the result carries them all). */
    public void testsProgress(@NotNull String name, @NotNull List<String> details) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            feed(ActivityEvents.progress(openId, at.toString(), TestResults.TITLE + (name.isBlank() ? "tests" : name), details));
        });
    }

    public void testsFinished(@NotNull TestResults.Run run) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            TestResults.Step step = TestResults.step(run);
            lastEvent = at.isAfter(lastEvent) ? at : lastEvent;
            emit(new ReportEvent.StepRecorded(openId, at, StepKind.OTHER, step.status(), step.title(), step.details(),
                    List.of(), run.durationMs() == null ? -1 : run.durationMs()));
        });
    }

    /** IntelliJ entered ({@code true}) or left dumb mode, updating its indexes ({@code DumbService.DUMB_MODE}). */
    public void indexing(boolean started) {
        Instant at = Instant.now();
        submit(() -> apply(started
                ? launches.indexingStarted(at, recording(), pendingKey(t -> t.equals("xdebug_start_debugger_session")) != null)
                : launches.indexingFinished(at)));
    }

    /** Whether IntelliJ's own activity is shown now: an investigation is open and not marked finished. */
    private boolean recording() {
        return openId != null && !holdTurn;
    }

    /** The tracker's steps, to the live view and the report like any other step. */
    private void apply(List<LaunchActivityTracker.Change> changes) {
        for (LaunchActivityTracker.Change c : changes) {
            if (openId == null) return;
            lastEvent = c.at().isAfter(lastEvent) ? c.at() : lastEvent;
            if (c.open()) {
                emit(new ReportEvent.StepStarted(openId, c.at(), StepKind.OTHER, c.title()));
                continue;
            }
            List<String> details = new ArrayList<>(c.lines());
            details.add(Steps.TECH);
            details.add(LaunchActivityTracker.ACTIVITY + LaunchActivityTracker.activityOf(c.title()));
            details.add(LaunchActivityTracker.SOURCE);
            emit(new ReportEvent.StepRecorded(openId, c.at(), StepKind.OTHER, c.status(), c.title(), details, List.of(),
                    c.durationMs()));
        }
    }

    /** The Java watcher is looking for this session's Java debugger (it may register a moment later). */
    public void jvmLooking(@NotNull String session) {
        jvmLooking.add(session);
    }

    /** The Java debugger will report this session's pauses ({@link #jvmPaused}); a pause then waits for that report. */
    public void jvmWatched(@NotNull String session) {
        jvmSessions.add(session);
    }

    /**
     * Where the JVM paused: class and method as the JVM names them ({@code com.example.Outer$Inner},
     * {@code lambda$run$0}), the call stack (top first) and the variables of the top frame (name, type, value).
     */
    public void jvmPaused(@NotNull String session, @NotNull String className, @NotNull String method, int line,
                          @NotNull List<String> frames, @NotNull List<String[]> variables) {
        submit(() -> jvmPauses.put(session, new JvmPause(className, method, line, List.copyOf(frames), List.copyOf(variables))));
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
        if (jvm == null && mayWait && (jvmSessions.contains(session) || jvmLooking.contains(session))) {
            // The JVM's report has not arrived yet: record the pause once it has, or after a short wait without it.
            AppExecutorUtil.getAppScheduledExecutorService().schedule(
                    () -> submit(() -> pausedStep(session, file, line, presentation, thread, at, false)),
                    JVM_WAIT_MS, TimeUnit.MILLISECONDS);
            return;
        }
        String fileName = file == null ? null : file.getName();
        String frame;
        String method;
        List<String> frames = null;
        List<String[]> variables = List.of();
        boolean found = true;
        if (jvm != null && (line <= 0 || jvm.line() == line)) {
            int shown = line > 0 ? line : jvm.line();
            frame = Steps.jvmFrame(jvm.className(), jvm.method(), shown);
            method = "Method: " + Steps.methodWords(jvm.method()) + ", from the running program (JVM)";
            frames = jvm.frames().isEmpty() ? null : jvm.frames();
            variables = jvm.variables();
        } else {
            String why = jvm != null ? "the running program reported line " + jvm.line() + ", not " + line
                    : jvmSessions.contains(session) ? "the running program did not report it"
                    : jvmLooking.contains(session) ? "the Java debugger of this session was not found"
                    : "not a Java debug session";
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
        programState = ActivityStore.PROGRAM_PAUSED;
        programWhere = where;
        if (openId == null) return;
        debugged = true;
        step(StepKind.STOP, "Paused at " + where, StepStatus.OK,
                Steps.pauseDetails(thread, frames != null ? frames : List.of(frame), variables, method, session, presentation),
                at, at);
        store.program(ActivityStore.PROGRAM_PAUSED, found ? where : (fileName == null ? "" : fileName) + ":" + line);
    }

    public void resumed(@NotNull String session) {
        Instant at = Instant.now();
        submit(() -> {
            programState = ActivityStore.PROGRAM_RUNNING;
            programWhere = null;
            if (openId == null) return;
            step(StepKind.STEP, "Resumed: " + session, StepStatus.OK, Steps.observedDetails(List.of("Session: " + session)), at, at);
            store.program(ActivityStore.PROGRAM_RUNNING, null);
        });
    }

    public void sessionStopped(@NotNull String name) {
        Instant at = Instant.now();
        jvmSessions.remove(name);
        jvmLooking.remove(name);
        submit(() -> {
            jvmPauses.remove(name);
            activeSessions = Math.max(0, activeSessions - 1);
            if (activeSessions == 0) {
                programState = ActivityStore.PROGRAM_ENDED;
                programWhere = null;
            }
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
            String title = "Breakpoint " + change + ": " + description;
            // IntelliJ reports one edit as several changes; a change that shows nothing new is not repeated.
            if (title.equals(lastBreakpointTitle)) return;
            lastBreakpointTitle = title;
            debugged = true;
            // A change made by the agent's own breakpoint call belongs to that call (Set, added, changed: one step).
            String call = pendingKey(t -> t.equals("xdebug_set_breakpoint") || t.equals("xdebug_remove_breakpoint")
                    || t.equals("xdebug_set_breakpoints") || t.equals("xdebug_remove_breakpoints")   // REC-185: 2026.3
                    || t.equals("jvm_debug_set_exception_breakpoint"));
            if (call != null) {
                observedDuring.computeIfAbsent(call, k -> new ArrayList<>()).add(title);
                lastEvent = at;
                return;
            }
            step(StepKind.BREAKPOINT, title, StepStatus.OK, Steps.observedDetails(List.of(description)), at, at);
        });
    }

    /**
     * A logpoint printed something (REC-209, IntelliJ's {@code XBreakpointListener.breakpointLogMessage}): kept with the
     * agent's call running now, or, with none running, for a "Program" step of its own. Only during a recording.
     *
     * @param fileUrl the logpoint's file (its URL), or null for a breakpoint that is not on a line
     * @param line    1-based, or 0 when not known
     */
    public void logpointHit(@NotNull String place, @Nullable String fileUrl, int line, @NotNull String message) {
        Instant at = Instant.now();
        submit(() -> {
            if (openId == null) return;
            debugged = true;
            String[] cm = logpointMethods.computeIfAbsent(place, k -> methodAt(place, fileUrl, line));
            LogpointHits.Hit hit = new LogpointHits.Hit(at.toEpochMilli(), place, cm[0], cm[1], line,
                    LogpointHits.text(message), placesAtStart.contains(place));
            String call = pendingKey(t -> true);
            logpoints.add(call, hit);
            if (call == null) scheduleLooseFlush();
            else scheduleLogpointProgress(call);
        });
    }

    /**
     * REC-209 (item 4): the live view shows a running call's logpoint lines while it runs, through the same "step
     * progress" the test runs use (REC-170). At most one update per call every 2 seconds, however fast the hits come,
     * so a logpoint in a loop cannot flood the live view; the recorded step at the call's end has them all.
     */
    private void scheduleLogpointProgress(String call) {
        if (logpointProgress.containsKey(call)) return;
        logpointProgress.put(call, AppExecutorUtil.getAppScheduledExecutorService()
                .schedule(() -> submit(() -> logpointProgress(call)), 2, TimeUnit.SECONDS));
    }

    private void logpointProgress(String call) {
        logpointProgress.remove(call);
        Pending running = pending.get(call);
        LogpointHits.Batch batch = logpoints.peekCall(call);
        if (openId == null || running == null || batch == null) return;   // the call ended: its step has the hits
        List<String> details = new ArrayList<>();
        LogpointHits.addTo(details, batch);
        feed(ActivityEvents.progress(openId, Instant.now().toString(), running.title(), details));
    }

    private void cancelLogpointProgress() {
        for (ScheduledFuture<?> f : logpointProgress.values()) f.cancel(false);
        logpointProgress.clear();
    }

    /** {class, method} at a logpoint's place; the method is empty when the code model can't tell. */
    private String[] methodAt(String place, @Nullable String fileUrl, int line) {
        String fileName = place.contains(":") ? place.substring(0, place.lastIndexOf(':')) : place;
        String cls = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        if (fileUrl == null || line <= 0) return new String[] {cls, ""};
        VirtualFile file = com.intellij.openapi.vfs.VirtualFileManager.getInstance().findFileByUrl(fileUrl);
        String name = FrameNamer.nameOf(project, file, line - 1);   // package.Class.method
        if (name == null || !name.contains(".")) return new String[] {cls, ""};
        String owner = name.substring(0, name.lastIndexOf('.'));
        return new String[] {owner.substring(owner.lastIndexOf('.') + 1), name.substring(name.lastIndexOf('.') + 1)};
    }

    private void scheduleLooseFlush() {
        if (looseFlush != null) looseFlush.cancel(false);
        looseFlush = AppExecutorUtil.getAppScheduledExecutorService().schedule(() -> submit(this::flushLoose), 2, TimeUnit.SECONDS);
    }

    /** The hits that came with no agent call running, as one "Program" step at their time (REC-209). */
    private void flushLoose() {
        if (looseFlush != null) {
            looseFlush.cancel(false);
            looseFlush = null;
        }
        LogpointHits.Batch batch = logpoints.takeLoose();
        if (batch == null || openId == null) return;
        List<String> details = new ArrayList<>(List.of("While no call of the " + Steps.AGENT
                + " was running, the program printed this through its logpoints."));
        details.add(Steps.TECH);
        details.add(Steps.OBSERVED);
        LogpointHits.addTo(details, batch);
        Instant first = batch.firstAt() < 0 ? Instant.now() : Instant.ofEpochMilli(batch.firstAt());
        Instant last = batch.lastAt() < 0 ? first : Instant.ofEpochMilli(batch.lastAt());
        step(StepKind.OTHER, LogpointHits.looseTitle(batch), StepStatus.OK, details, first, last);
    }

    /** The key of the newest call still waiting for its result whose tool matches, or null. */
    private @Nullable String pendingKey(java.util.function.Predicate<String> tool) {
        String found = null;
        for (Map.Entry<String, Pending> e : pending.entrySet()) if (tool.test(e.getValue().name().tool())) found = e.getKey();
        return found;
    }

    /**
     * Whether this project records (REC-95, v0.3-40, Ayan 3 Dec 11:40: people who want only the agentic debugging).
     * Kept per project in {@link ClaudeSetupState}; on unless you turned it off.
     */
    public boolean recordingOn() {
        return ClaudeSetupState.getInstance(project).recording();
    }

    /**
     * Turns recording on or off for this project. Off: the receiver still answers every Claude Code hook at once (so
     * Claude shows no "hook failed"), but nothing is kept, not even in the capture file; an open investigation ends
     * now with its report. Debug sessions without an open investigation were never recorded, so they need nothing.
     * On again: recording starts with your next prompt; what the agent still does in the current turn is ignored.
     */
    public void recordingOn(boolean on) {
        ClaudeSetupState.getInstance(project).recording(on);
        // REC-219 (Ayan, 20 Dec 2026): off means off as a whole, the debugging skill too; on again puts it back as it was
        org.learningfromexperience.agentdebugrecorder.setup.RecordingSkillSync.syncLater(project);
        if (on) return;
        submit(() -> {
            holdTurn = true;
            if (openId == null) return;
            close(Instant.now(), Steps.RECORDING_OFF, List.of("You turned recording off for this project in Agent Debug "
                    + "Recorder's settings. The " + Steps.AGENT + " keeps debugging, without the debugging skill; nothing is recorded until "
                    + "you turn it on again."),
                    Steps.RECORDER_SOURCE);
        });
    }

    /** One agent hook event; {@code body} is kept as it came in the capture file, when capturing is on. */
    public void hook(@NotNull String body, @NotNull HookEvent event) {
        if (!recordingOn()) return;   // recording off for this project: answered by the receiver, nothing kept
        Instant at = Instant.now();
        submit(() -> {
            if (Registry.is(CAPTURE_KEY, false)) capture(body, at);
            if (holdTurn) {
                if (!"UserPromptSubmit".equals(event.event())) return;
                holdTurn = false;
            }
            switch (event.event()) {
                case "UserPromptSubmit" -> {
                    prompt(event.prompt(), event.sessionId(), at);
                    modelUsage.prompt(event.promptId(), Steps.withoutPasteTags(event.prompt()));   // REC-162
                }
                // IntelliJ's router mode: an execute_tool call is recorded as the tool it runs (REC-87)
                case "PreToolUse" -> {
                    RouterCall.Read call = RouterCall.read(event);
                    toolStarted(call.event(), call.command(), at);
                }
                case "PostToolUse", "PostToolUseFailure" -> {
                    RouterCall.Read call = RouterCall.read(event);
                    toolEnded(call.event(), call.command(), at);
                }
                case "Stop" -> agentStopped(event.lastMessage(), at);
                case "SessionEnd" -> sessionEnded(event, at);
                case "StopFailure", "Notification" -> agentLifecycle(event, at);
                default -> lastEvent = at;
            }
            if (openId != null) effort(event.effort());
        });
    }

    /** REC-268: the receiver told the agent that the debugging skill was not loaded; a step, so it can be seen in the report. */
    public void skillAsked(boolean callSentBack, @NotNull String skill) {
        if (!recordingOn()) return;
        Instant at = Instant.now();
        submit(() -> step(StepKind.OTHER, callSentBack ? "Skill still not loaded: one debugger call sent back" : "Skill not loaded: reminder to the " + Steps.AGENT,
                StepStatus.INFO, Steps.skillAskedDetails(callSentBack, skill), at, at));
    }

    // ---------------------------------------------------------------- on the executor thread

    private void prompt(@Nullable String prompt, @Nullable String session, Instant at) {
        lifecycle.newTurn();
        prompt = Steps.withoutPasteTags(prompt);
        String background = Steps.backgroundTask(prompt);
        if (background != null) {
            // Claude Code's own message, not the user's: it never opens a recording or becomes its request.
            if (openId == null || request == null) return;
            backgroundEnded(Steps.endedTaskId(prompt));
            // Only a message that starts a turn (the agent had finished) heads the reply that follows; one that
            // arrives while the agent works on your prompt is a step, and the reply still answers your prompt.
            if (agentFinished) answering = "a background task finished";
            agentFinished = false;
            agentConclusion = null;
            answerAnalysis = null;
            step(StepKind.OTHER, background, StepStatus.INFO, List.of("Sent by the " + Steps.AGENT + ", not typed by you."), at, at);
            return;
        }
        // A prompt from another Claude conversation without a SessionEnd before it (a killed terminal, a second claude):
        // nothing said the last one ended, so its report stays as written at Claude's last answer (Ayan, 1 Dec 23:34).
        if (openId != null && session != null && openSession != null && !session.equals(openSession)) leave(at);
        if (openId == null) {
            start(prompt, session, at);
            if (prompt != null) message(false, prompt, Steps.MESSAGE_PROMPT, StepStatus.INFO, at);
        } else if (request == null && prompt != null) {
            // Opened by the agent's first hook event (the recorder started during a turn): the prompt is its request.
            request = prompt;
            announce();
            message(false, prompt, Steps.MESSAGE_PROMPT, StepStatus.INFO, at);
        } else if (prompt != null) {
            // Your reply in the same conversation: the investigation goes on. A call still open was interrupted (Esc).
            closePending(at, "No reply: you sent a new message before the call ended (interrupted).");
            agentFinished = false;
            agentConclusion = null;
            answerAnalysis = null;
            String asked = prompt.strip().replace('\n', ' ');
            answering = "your follow-up \u201c" + (asked.length() > 80 ? asked.substring(0, 80) + "\u2026" : asked) + "\u201d";
            message(false, prompt, Steps.MESSAGE_REPLY, StepStatus.INFO, at);
        }
    }

    /**
     * One message between you and the agent: its own step, apart from the tool calls (Ayan, 1 Dec 2026). The text is kept
     * like the conclusion, up to {@link RecordingLimits#CONCLUSION_MAX_CHARS}: cut at 300 characters (a tool value's
     * limit), the live view's Conclusion and the Timeline showed "... (2099 more characters)" while the report's
     * Conclusion was whole (Ayan, 2 Dec 14:02).
     */
    private void message(boolean fromClaude, String text, String kind, StepStatus status, Instant at) {
        flushLoose();
        step(StepKind.OTHER, Steps.messageTitle(fromClaude, text), status,
                Steps.messageDetails(fromClaude, RecordingLimits.conclusion(text), kind), at, at);
    }

    private void toolStarted(HookEvent event, @Nullable String routed, Instant at) {
        ensureOpen(event.sessionId(), at);
        flushLoose();
        ToolName name = ToolName.of(event.toolName());
        StepKind kind = Steps.kind(name.tool(), event.toolInput());
        String title = Steps.toolTitle(name, event.toolInput());
        if (qualifies(name)) debugged = true;
        if (SilenceHints.serverCall(name)) sawServerCall = true;
        pending.put(toolKey(event), new Pending(kind, title, at, name, event.toolInput(), routed));
        lastEvent = at;
        emit(new ReportEvent.StepStarted(openId, at, kind, title));
    }

    private void toolEnded(HookEvent event, @Nullable String routedNow, Instant at) {
        ensureOpen(event.sessionId(), at);
        Pending started = pending.remove(toolKey(event));
        ToolName name = started != null ? started.name() : ToolName.of(event.toolName());
        Map<String, Object> input = started != null ? started.input() : event.toolInput();
        StepKind kind = started != null ? started.kind() : Steps.kind(name.tool(), input);
        String title = started != null ? started.title() : Steps.toolTitle(name, input);
        if (qualifies(name)) debugged = true;
        if (SilenceHints.serverCall(name)) sawServerCall = true;
        Instant begin = started != null ? started.start()
                : event.durationMs() >= 0 ? at.minusMillis(event.durationMs()) : at;
        if (started == null) emit(new ReportEvent.StepStarted(openId, begin, kind, title));
        boolean failed = "PostToolUseFailure".equals(event.event()) || Steps.failed(event.toolResponse());
        title = Steps.resultTitle(name, input, event.toolResponse(), title);
        long duration = event.durationMs() >= 0 ? event.durationMs() : Duration.between(begin, at).toMillis();
        lastEvent = at;
        List<String> details = new ArrayList<>(
                Steps.toolDetails(name, input, event.toolResponse(), event.error(), event.interrupted(), CLAUDE_CODE));
        String routed = started != null && started.routed() != null ? started.routed() : routedNow;
        if (routed != null) Steps.addRoutedLines(details, name, routed);
        List<String> observed = observedDuring.remove(toolKey(event));
        if (observed != null) {
            int tech = details.indexOf(Steps.TECH);
            List<String> lines = new ArrayList<>();
            lines.add("Seen in the IntelliJ debugger:");
            for (String o : observed) lines.add("  " + o);
            details.addAll(tech < 0 ? details.size() : tech, lines);
        }
        // REC-209: what the logpoints printed while this call ran (a request the agent sent, a resume)
        LogpointHits.Batch hits = logpoints.takeCall(toolKey(event));
        if (hits != null) LogpointHits.addTo(details, hits);
        // REC-173: tests run with Maven or Gradle in the shell: their JUnit reports, as for an IntelliJ test run
        if ("Bash".equals(name.tool()) || "PowerShell".equals(name.tool())) addShellTests(details, input, begin, duration);
        // REC-174: IntelliJ removed nothing (an edit can move a breakpoint to another line): not a plain OK
        boolean nothingRemoved = !failed && Steps.nothingRemoved(name.tool(), event.toolResponse());
        if (nothingRemoved) {
            title = title + ": nothing removed";
            details.add(0, "IntelliJ IDEA removed no breakpoint: it found none of the agent's breakpoints there.");
        }
        long permissionWait = permissionWaitMs(begin, at, event.durationMs());
        if (permissionWait >= 1000) {
            int tech = details.indexOf(Steps.TECH);
            details.add(tech < 0 ? details.size() : tech, "Waited for your permission: "
                    + Steps.seconds(permissionWait) + " (from the request until the call ran)");
            details.add(Steps.PERMISSION_WAIT + permissionWait);
        }
        if (!failed) {
            if (!backgroundTasks.isEmpty() && ("Bash".equals(name.tool()) || "PowerShell".equals(name.tool()))) stoppedBackground(input, event.toolResponse());
            String task = Steps.backgroundTaskId(name.tool(), input, event.toolResponse());
            if (task != null) {
                String command = input == null ? "" : String.valueOf(input.getOrDefault("command", ""));
                String what = input == null ? "" : String.valueOf(input.getOrDefault("description", ""));
                backgroundTasks.put(task, new Background(name.tool(), begin, command, what, Steps.portNamed(what, command)));
            }
        }
        if (kind == StepKind.LAUNCH && failed) {
            lastFailedLaunch = new FailedLaunch(title, at, event.error());
            // What was measured when the call ended, not why (Ayan, 2 Dec 09:51): the timeout it asked for, how long it
            // took, and what IntelliJ was still doing at that moment.
            List<String> lines = new ArrayList<>(Steps.launchTimeoutLines(name.tool(), input, duration));
            lines.addAll(launches.stillRunningAt(at));
            int tech = details.indexOf(Steps.TECH);
            details.addAll(tech < 0 ? details.size() : tech, lines);
        }
        emit(new ReportEvent.StepRecorded(openId, at, kind, failed ? StepStatus.FAILED : nothingRemoved ? StepStatus.INFO : StepStatus.OK, title,
                details, List.of(), duration));
    }

    /** REC-285: a background command the agent has just stopped itself is not "still running" at its answer. */
    private void stoppedBackground(@Nullable Map<String, Object> input, @Nullable Object response) {
        if (input == null) return;
        String command = String.valueOf(input.getOrDefault("command", ""));
        String what = String.valueOf(input.getOrDefault("description", ""));
        String output = response == null ? "" : Steps.responseText(response);
        backgroundTasks.values().removeIf(b -> b.shell() && Steps.stopsBackground(command, what, output, b.command(), b.port()));
    }

    /** REC-173: the JUnit reports a shell test command wrote, as lines of its step; nothing for other commands. */
    private void addShellTests(List<String> details, @Nullable Map<String, Object> input, Instant begin, long duration) {
        Object c = input == null ? null : input.get("command");
        String command = c == null ? null : String.valueOf(c);
        String tool = ShellTestResults.tool(command);
        String base = project.getBasePath();
        if (tool == null || base == null) return;
        try {
            ShellTestResults.Lines lines = ShellTestResults.lines(tool, command,
                    ShellTestResults.read(java.nio.file.Path.of(base), begin), duration >= 0 ? duration : null);
            if (lines == null) return;
            details.addAll(0, lines.reader());
            if (!details.contains(Steps.TECH)) details.add(Steps.TECH);
            details.addAll(lines.technical());
        } catch (RuntimeException unreadable) {
            // observed only: reports the recorder cannot read add nothing
        }
    }

    /**
     * Claude answered (the {@code Stop} hook): its message is a step, the program's status at this moment another, and
     * the report is written (again, in place, after a reply). The investigation stays open for your reply.
     */
    private void agentStopped(@Nullable String lastMessage, Instant at) {
        lastEvent = at;
        if (openId == null) return;
        closePending(at, "No reply before the agent finished its turn; the outcome is unknown.");
        agentFinished = true;
        // REC-207: only a background task the agent waits for (a Monitor, a subagent) makes this an update; shell
        // commands left running (a server it started) do not: this is its answer, saying what still runs
        boolean interim = backgroundTasks.values().stream().anyMatch(b -> !b.shell());
        int left = interim ? 0 : backgroundTasks.size();
        if (lastMessage != null && !lastMessage.isBlank()) {
            replies.add(new String[]{answering, lastMessage});
            message(true, lastMessage, interim ? Steps.MESSAGE_INTERIM : left > 0 ? Steps.answerLeftRunning(left) : Steps.MESSAGE_ANSWER,
                    StepStatus.INFO, at);
        }
        agentConclusion = RecordingLimits.conclusion(Steps.conclusion(replies));
        answered(at, interim);
    }

    /**
     * REC-132: one of the agent's background tasks ended (Claude Code's task notification): the one with that ID, or
     * when the ID is unknown or not one we saw start, the oldest still running. {@code null}: not an end (a Monitor's
     * event line).
     */
    private void backgroundEnded(@Nullable String taskId) {
        if (taskId == null || backgroundTasks.isEmpty()) return;
        if (!taskId.isEmpty() && backgroundTasks.remove(taskId) != null) return;
        Iterator<String> oldest = backgroundTasks.keySet().iterator();
        oldest.next();
        oldest.remove();
    }

    /**
     * REC-134: how long a call waited for your permission, when the agent asked for it while the call was open and
     * Claude Code reported the call's own run time: from the request until the call started running. 0 when either is
     * missing, so nothing is subtracted that was not measured.
     */
    private long permissionWaitMs(Instant begin, Instant end, long ranMs) {
        Instant asked = permissionAskedAt;
        if (asked == null || asked.isBefore(begin) || asked.isAfter(end)) return 0;
        permissionAskedAt = null;
        if (ranMs < 0) return 0;
        long wait = Duration.between(asked, end).toMillis() - ranMs;
        return Math.max(0, wait);
    }

    /**
     * Claude Code's SessionEnd (/clear, /resume, logout, exit, other) ends the investigation of that conversation:
     * "Investigation ended (SessionEnd - clear)", the reason exactly as sent (Ayan, 1 Dec 23:30). A SessionEnd of
     * another conversation (a second terminal) changes nothing. Never stops the program.
     */
    private void sessionEnded(HookEvent event, Instant at) {
        if (openId == null) return;
        if (event.sessionId() != null && openSession != null && !event.sessionId().equals(openSession)) return;
        close(at, "SessionEnd - " + (event.reason() == null || event.reason().isBlank() ? "(none)" : event.reason()),
                List.of(Steps.sessionEndInWords(event.reason())), Steps.MESSAGE_SOURCE);
        holdTurn = true;
    }

    /**
     * StopFailure ends the turn like an answer, with the API error as Claude's message; the permission Notification is
     * Claude asking you (v0.3-16). "Waiting for your input" changes nothing. Never opens a recording, never stops the
     * program.
     */
    private void agentLifecycle(HookEvent event, Instant at) {
        AgentLifecycle.Change change = lifecycle.on(event);
        if (change == null || openId == null) return;
        if (change.kind() == AgentLifecycle.Kind.WAITING_FOR_PERMISSION) {
            lastEvent = at;
            if (!pending.isEmpty()) permissionAskedAt = at;
            String text = event.message() == null || event.message().isBlank() ? Steps.AGENT_TITLE + " needs your permission to continue."
                    : event.message();
            // REC-134: a wait for you, titled so; still the agent's message (Message: from agent ..., asks for your permission)
            step(StepKind.OTHER, Steps.permissionTitle(text), StepStatus.INFO,
                    Steps.messageDetails(true, RecordingLimits.conclusion(text), Steps.MESSAGE_PERMISSION), at, at);
            return;
        }
        if (change.kind() != AgentLifecycle.Kind.TURN_FAILED) return;
        lastEvent = at;
        closePending(at, "No reply: the agent's turn ended with an API error.");
        String text = "The turn ended with an API error: " + (event.error() == null ? "unknown" : event.error()) + "."
                + (event.errorDetails() == null || event.errorDetails().isBlank() ? "" : " " + event.errorDetails());
        replies.add(new String[]{answering, "*" + text + "*"});
        message(true, text, Steps.MESSAGE_FAILED, StepStatus.FAILED, at);
        agentFinished = true;
        agentConclusion = RecordingLimits.conclusion(Steps.conclusion(replies));
        answered(at, false);
    }

    /**
     * After Claude's answer: the program's status as a step, then the report. An {@code interim} answer (REC-132: its
     * background task still runs) is titled "When the agent (Claude) paused for its background task: ...", so the
     * debugging time does not end there ("When the agent (Claude) answered: ..." marks that).
     */
    private void answered(Instant at, boolean interim) {
        flushLoose();
        if (!debugged) return;
        hintIfNoDebuggerCalls(at);
        List<String> lines = new ArrayList<>();
        if (activeSessions > 0 && programName != null) lines.add("The debug session is still on in IntelliJ IDEA: " + programName + ".");
        lines.add("The recording follows the answers of the " + Steps.AGENT + "; what IntelliJ does after this one is recorded only if you reply to it.");
        if (interim) lines.add(0, "The " + Steps.AGENT + " ended its turn while its own background task was still running"
                + " (" + String.join(", ", backgroundTasks.keySet()) + "); this is an update, not its answer.");
        // REC-207: shell commands the agent started in the background and left running at its answer
        List<Map<String, Object>> leftRunning = new ArrayList<>();
        if (!interim) for (Map.Entry<String, Background> e : backgroundTasks.entrySet()) {
            Background b = e.getValue();
            if (!b.shell()) continue;
            lines.add(leftRunning.size(), "Still running when the " + Steps.AGENT + " answered: " + (b.command().length() > 200 ? b.command().substring(0, 199) + "\u2026" : b.command())
                    + (b.what().isBlank() ? "" : " (\u201c" + b.what() + "\u201d)") + "; started in the background, still running at its answer"
                    + (b.port() == null ? "." : "; it keeps port " + b.port() + " busy until it is stopped."));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.getKey());
            m.put("t", b.begin().toEpochMilli());
            m.put("cmd", b.command());
            m.put("what", b.what());
            if (b.port() != null) m.put("port", b.port());
            leftRunning.add(m);
        }
        List<String> details = new ArrayList<>(Steps.observedDetails(lines));
        if (!leftRunning.isEmpty()) details.add(Steps.LEFT_RUNNING + ": " + Steps.json(leftRunning));
        step(StepKind.OTHER, "When the " + Steps.AGENT + (interim ? " paused for its background task: " : " answered: ")
                + programStatus() + (leftRunning.isEmpty() ? "" : " \u00b7 " + Steps.leftRunningWords(leftRunning.size())),
                StepStatus.INFO, details, at, at);
        answerAnalysis = CauseSource.withPicture(CauseSource.analysis(project, agentConclusion),
                ClaudeSetupState.getInstance(project).conclusionPicture());
        writeReport(ReportEvent.Outcome.FINISHED, agentConclusion, at);
    }

    /** The program's state in words: "program paused at Foo.bar:12", "program running", "no program running". */
    private String programStatus() {
        if (activeSessions > 0 && ActivityStore.PROGRAM_PAUSED.equals(programState) && programWhere != null)
            return "program paused at " + programWhere;
        if (activeSessions > 0) return "program running";
        return ActivityStore.PROGRAM_ENDED.equals(programState) ? "program ended" : "no program running";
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

    /**
     * A debug session started with no recording open: if the project is set up and no hook event has arrived since
     * IntelliJ started, say once where Claude Code has to run (SilenceHints). On the recorder's thread.
     */
    private void hintIfNothingFromAgent() {
        if (nothingFromAgentShown || !recordingOn()) return;
        ClaudeSetupService setup = ClaudeSetupService.getInstance(project);
        if (setup.lastHook() != null) return;   // cheap check first; inspect reads the settings file
        HookServer server = HookServer.getInstance();
        ClaudeHookSettings.State state = server.running() ? setup.inspect(server.port(), server.token())
                : ClaudeHookSettings.State.NOT_CONFIGURED;
        if (!SilenceHints.nothingFromAgent(true, state, setup.lastHook(), false)) return;
        nothingFromAgentShown = true;
        Path root = setup.root();
        notifyHint(AgentDebugRecorderBundle.message("hint.nothing.from.agent", root == null ? project.getName() : root.toString()), false);
    }

    /**
     * The agent answered: a debug session started during this recording, yet no call of an MCP server was recorded.
     * One information step in the recording and, once per IntelliJ start, a balloon (SilenceHints).
     */
    private void hintIfNoDebuggerCalls(Instant at) {
        if (!SilenceHints.noDebuggerCalls(sessionDuringRecording, sawServerCall, false)) return;
        String server = ClaudeSetupState.getInstance(project).serverName();
        String text = AgentDebugRecorderBundle.message("hint.no.debugger.calls", server);
        sessionDuringRecording = false;   // once per recording
        step(StepKind.OTHER, AgentDebugRecorderBundle.message("hint.no.debugger.calls.title"), StepStatus.INFO,
                List.of(text, Steps.TECH, Steps.RECORDER_SOURCE), at, at);
        if (noDebuggerCallsShown) return;
        noDebuggerCallsShown = true;
        notifyHint(text, true);
    }

    private void notifyHint(String text, boolean setUpAction) {
        if (disposed || project.isDisposed()) return;
        com.intellij.notification.Notification n = NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(text, NotificationType.INFORMATION);
        if (setUpAction) n.addAction(NotificationAction.createSimpleExpiring(
                AgentDebugRecorderBundle.message("hint.set.up.action"), () -> ClaudeSetupFlow.configure(project)));
        n.notify(project);
    }

    /** Calls are paired by agent session and tool-use ID (AR-02); parallel calls arrive interleaved. */
    private static String toolKey(HookEvent event) {
        return event.sessionId() + ":" + (event.toolUseId() != null ? event.toolUseId() : String.valueOf(event.toolName()));
    }

    /** The agent's hook event when nothing is open: the recorder started during a turn, so the turn is recorded. */
    private void ensureOpen(@Nullable String session, Instant at) {
        if (openId == null) start(null, session, at);
    }

    private void start(@Nullable String prompt, @Nullable String session, Instant at) {
        openId = "intellij-" + ID_TIME.format(LocalDateTime.now()) + "-" + (++counter);
        openStartedAt = at;
        openSession = session;
        reportFile = null;
        request = prompt;
        modelUsage = new ModelUsage.Tally();
        effort = null;
        debugged = activeSessions > 0;
        sessionDuringRecording = false;
        sawServerCall = false;
        agentFinished = false;
        agentConclusion = null;
        answerAnalysis = null;
        replies.clear();
        answering = null;
        backgroundTasks.clear();
        permissionAskedAt = null;
        lastBreakpointTitle = null;
        pending.clear();
        observedDuring.clear();
        logpoints.clear();
        cancelLogpointProgress();
        logpointMethods.clear();
        lastFailedLaunch = null;
        forReport.clear();
        lastEvent = at;
        announce();
        LiveView.getInstance(project).openOnStart();
        List<Steps.BreakpointAtStart> breakpoints = currentBreakpoints();
        placesAtStart.clear();
        for (Steps.BreakpointAtStart b : breakpoints) if (b.line()) placesAtStart.add(b.description().split(" ", 2)[0]);
        step(StepKind.BREAKPOINT, Steps.breakpointsAtStartTitle(breakpoints), StepStatus.INFO,
                Steps.observedDetails(Steps.breakpointsAtStartLines(breakpoints)), at, at);
        // A program already being debugged (left on after an earlier answer, or started by you): its state now.
        if (activeSessions > 0) {
            step(StepKind.OTHER, "At the start: " + programStatus(), StepStatus.INFO, Steps.observedDetails(List.of(
                    "Debug session: " + (programName == null ? "unknown" : programName) + ". Started before this prompt.")), at, at);
            store.program(programState == null ? ActivityStore.PROGRAM_RUNNING : programState, programWhere);
        }
    }

    /** Sends the investigation's start; again whenever its request or effort becomes known (same ID, same start). */
    private void announce() {
        if (openId == null) return;
        emit(new ReportEvent.InvestigationStarted(openId, openStartedAt == null ? Instant.now() : openStartedAt, MODE,
                CLAUDE_CODE, request, request != null, null, null, effort));
    }

    /**
     * Tells the report module IntelliJ's current theme, so the report is written in the same look as the IDE and its
     * live view (taken over from Eclipse, 1 Dec 2026: there the IDE reports it through {@link IdeLook#seen}).
     */
    static void ideLook() {
        IdeLook.seen("{\"" + IdeLook.FIELD + "\":\"" + (JBColor.isBright() ? "light" : "dark") + "\"}");
    }

    /**
     * Writes the open investigation's report as it is now, marked finished at {@code at}: the first time under a new
     * name, then again in place (the live view is not finished: the investigation stays open for your reply).
     */
    private void writeReport(ReportEvent.Outcome outcome, @Nullable String conclusion, Instant at) {
        if (openId == null || !debugged) return;
        ideLook();
        ReportEvent.InvestigationFinished finished =
                new ReportEvent.InvestigationFinished(openId, at, outcome, conclusion, List.of(), reportFile, answerAnalysis);
        try {
            // A new writer each time: it holds the events of one writing only.
            HtmlReportWriter writer = new HtmlReportWriter(new ReportSettings("html", reportFolder(), project.getName()));
            for (ReportEvent event : forReport) send(writer, event);
            writer.investigationFinished(finished);
            List<Path> written = writer.writtenReports();
            if (written.isEmpty()) return;
            boolean first = reportFile == null;
            reportFile = written.get(written.size() - 1);
            if (first) reportWritten(reportFile);
        } catch (Exception e) {
            LOG.warn("Agent Debug Recorder: report writer failed", e);
        }
    }

    /**
     * Ends the open investigation: Claude Code's SessionEnd or Mark as Finished, the only signals that say it is over (never
     * the words of a prompt; Ayan, 1 Dec 23:34). Its report is written one last time with a last step saying why
     * ("Investigation ended (SessionEnd - clear)") and everything recorded since Claude's last answer: FINISHED if
     * Claude answered, ENDED if it never did (until then it said "Claude answered"; Ayan, 1 Dec 22:57).
     */
    private void close(Instant at, String why, List<String> said, String source) {
        if (openId == null) return;
        flushLoose();
        closePending(at, "No reply: the investigation ended.");
        apply(launches.closeShown(at));
        boolean answered = !replies.isEmpty();
        ReportEvent.Outcome outcome = answered ? ReportEvent.Outcome.FINISHED : ReportEvent.Outcome.ENDED_WITHOUT_FINISH;
        String conclusion = answered ? RecordingLimits.conclusion(Steps.conclusion(replies))
                : why.startsWith(Steps.FROM_RECORDER)
                        ? "The recording was stopped (" + why + ") before the " + Steps.AGENT + " answered. The "
                                + Steps.AGENT + " was not stopped and may still be working in its terminal."
                        : "The " + Steps.AGENT + " did not answer before the investigation ended (" + why + ").";
        List<String> details = new ArrayList<>(said);
        details.add("The program was not touched.");
        details.add(Steps.TECH);
        details.add(source);
        step(StepKind.OTHER, Steps.endedTitle(why), StepStatus.INFO, details, at, at);
        writeReport(outcome, conclusion, at);
        // The report written for this investigation (now, or at the agent's answer) stays with it: the live view's
        // Open report button reads it from here once the recording has ended.
        feed(ActivityEvents.json(new ReportEvent.InvestigationFinished(openId, at, outcome, conclusion, List.of(), reportFile,
                answered ? answerAnalysis : null)));
        forget();
    }

    /**
     * Leaves the open investigation for a new conversation, without saying it ended: nothing said so. Its report stays
     * as written at Claude's last answer ("Claude answered"); with no answer at all it is written now, without one.
     */
    private void leave(Instant at) {
        closePending(at, "No reply: another conversation with the " + Steps.AGENT + " started.");
        apply(launches.closeShown(at));
        boolean answered = !replies.isEmpty();
        ReportEvent.Outcome outcome = answered ? ReportEvent.Outcome.FINISHED : ReportEvent.Outcome.ENDED_WITHOUT_FINISH;
        String conclusion = answered ? RecordingLimits.conclusion(Steps.conclusion(replies))
                : "The " + Steps.AGENT + " did not answer before another conversation with it started.";
        if (!answered) writeReport(outcome, conclusion, at);
        // The report written for this investigation (now, or at the agent's answer) stays with it: the live view's
        // Open report button reads it from here once the recording has ended.
        feed(ActivityEvents.json(new ReportEvent.InvestigationFinished(openId, at, outcome, conclusion, List.of(), reportFile,
                answered ? answerAnalysis : null)));
        forget();
    }

    private void forget() {
        logpoints.clear();
        cancelLogpointProgress();
        openId = null;
        openStartedAt = null;
        openSession = null;
        reportFile = null;
        pending.clear();
        forReport.clear();
        agentFinished = false;
        agentConclusion = null;
        answerAnalysis = null;
        replies.clear();
        answering = null;
    }

    /** Closes calls with no reply in time as "outcome unknown"; never ends the investigation. */
    void closeStaleCalls(Instant now) {
        if (openId == null) return;
        closePending(now.minus(RecordingLimits.NO_REPLY), now, "No reply from the agent within "
                + RecordingLimits.NO_REPLY.toMinutes() + " minutes; the outcome is unknown.");
    }

    private void closePending(Instant at, String why) {
        closePending(at, at, why);
    }

    /** Closes the calls started before {@code startedBefore} as "outcome unknown" (never as failed: AR-01). */
    private void closePending(Instant startedBefore, Instant at, String why) {
        for (Iterator<Map.Entry<String, Pending>> it = pending.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Pending> entry = it.next();
            Pending call = entry.getValue();
            if (call.start().isAfter(startedBefore)) continue;
            it.remove();
            List<String> details = new ArrayList<>(List.of(why));
            LogpointHits.Batch hits = logpoints.takeCall(entry.getKey());   // REC-209: kept with the call
            if (hits != null) LogpointHits.addTo(details, hits);
            emit(new ReportEvent.StepRecorded(openId, at, call.kind(), StepStatus.INFO, call.title(), details,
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
        if (event instanceof ReportEvent.UsageRecorded e) return ActivityEvents.json(e);
        throw new IllegalArgumentException("Not an event the recorder sends: " + event.getClass().getSimpleName());
    }

    private static void send(HtmlReportWriter w, ReportEvent event) {
        if (event instanceof ReportEvent.InvestigationStarted e) w.investigationStarted(e);
        else if (event instanceof ReportEvent.StepStarted e) w.stepStarted(e);
        else if (event instanceof ReportEvent.StepRecorded e) w.stepRecorded(e);
        else if (event instanceof ReportEvent.UsageRecorded e) w.usageRecorded(e);
    }

    private void feed(String json) {
        String reply = store.accept(ActivityEvents.encode(json));
        if (!reply.contains("success")) LOG.warn("Agent Debug Recorder: event not taken by the live view: " + reply);
    }

    /** Every breakpoint of the project, enabled or not, as IntelliJ holds them in memory (one call, no disk). */
    private List<Steps.BreakpointAtStart> currentBreakpoints() {
        try {
            XBreakpoint<?>[] all = ReadAction.nonBlocking(
                    () -> XDebuggerManager.getInstance(project).getBreakpointManager().getAllBreakpoints())
                    .executeSynchronously();
            List<Steps.BreakpointAtStart> found = new ArrayList<>();
            for (XBreakpoint<?> breakpoint : all) found.add(BreakpointTracker.atStart(breakpoint));
            return found;
        } catch (RuntimeException e) {
            LOG.warn("Agent Debug Recorder: could not list breakpoints", e);
            return List.of();
        }
    }

    /** Appends the hook payload, cleaned by {@link CaptureRedaction}, one JSON line, to {@code debug-reports/capture/claude-hooks-<date>.jsonl}. */
    private void capture(String body, Instant at) {
        try {
            Path folder = Files.createDirectories(reportFolder().resolve("capture"));
            Path file = folder.resolve("claude-hooks-" + LocalDate.now() + ".jsonl");
            String line = "{\"receivedAt\":\"" + at + "\",\"payload\":" + CaptureRedaction.redact(body) + "}\n";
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
                        AgentDebugRecorderBundle.message("notification.report.open"), () -> BrowserUtil.browse(file.toUri().toString())))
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
        staleCheck.cancel(false);
        executor.shutdownNow();
    }

    // ---------------------------------------------------------------- tests

    @TestOnly
    public void useReportFolder(@NotNull Path folder) {
        reportFolderOverride = folder;
    }

    /**
     * How long a test waits for the recorder's thread: 60 s, not 10 s (9 Dec 2026: on a 2-core machine running the tests,
     * the browser tests and buildSearchableOptions at once, 10 s timed out three times in different tests). A real hang
     * still fails.
     */
    private static final int TEST_WAIT_S = 60;

    /** Waits until everything handed over so far has been recorded. */
    @TestOnly
    public void awaitRecorded() throws Exception {
        executor.submit(() -> { }).get(TEST_WAIT_S, TimeUnit.SECONDS);
    }

    /** Ends whatever an earlier test left open, without a report and without holding its agent turn. */
    @TestOnly
    public void resetForTest() throws Exception {
        ClaudeSetupState.getInstance(project).recording(true);   // the light project's settings are shared too
        executor.submit(() -> {
            launches.clear();
            // The live view's store is shared too: an investigation left open would stay its "current" one.
            if (openId != null) feed(ActivityEvents.json(new ReportEvent.InvestigationFinished(openId, Instant.now(),
                    ReportEvent.Outcome.ENDED_WITHOUT_FINISH, "Ended by the test set-up.", List.of())));
            openId = null;
            openSession = null;
            reportFile = null;
            holdTurn = false;
            pending.clear();
            forReport.clear();
            jvmPauses.clear();
            jvmSessions.clear();
            jvmLooking.clear();
            observedDuring.clear();
            logpoints.clear();
            cancelLogpointProgress();
            lastFailedLaunch = null;
            activeSessions = 0;
            programState = null;
            programWhere = null;
            programName = null;
            agentFinished = false;
            agentConclusion = null;
            answerAnalysis = null;
            replies.clear();
            answering = null;
        }).get(TEST_WAIT_S, TimeUnit.SECONDS);
    }

    /** Runs the check for calls with no reply as if it were {@code now}. */
    @TestOnly
    public void checkStaleAt(@NotNull Instant now) throws Exception {
        executor.submit(() -> closeStaleCalls(now)).get(TEST_WAIT_S, TimeUnit.SECONDS);
    }

    /** The open investigation's report file, once written (null before Claude's first answer). */
    @TestOnly
    public @Nullable Path reportFileForTest() throws Exception {
        return executor.submit(() -> reportFile).get(TEST_WAIT_S, TimeUnit.SECONDS);
    }
}
