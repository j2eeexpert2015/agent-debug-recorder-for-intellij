package org.learningfromexperience.agentdebugrecorder.recording;

import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvents;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The recorder inside a light test project: debugger and hook input become one investigation, which the live view's
 * store shows and the report writer writes as HTML at each answer of Claude. An investigation starts with a prompt and
 * stays open for a reply; {@code setUp} forgets whatever an earlier test left open (the light project, and so the
 * recorder and its store, is shared between tests).
 */
public class RecorderServiceTest extends BasePlatformTestCase {

    private RecorderService recorder;
    private Path folder;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        recorder = RecorderService.getInstance(getProject());
        recorder.resetForTest();
        folder = Files.createTempDirectory("agent-debug-recorder-test");
        recorder.useReportFolder(folder);
    }

    private void hook(String json) {
        recorder.hook(json, HookEvents.parse(json));
    }

    private ActivityStore.Investigation current() {
        ActivityStore.Investigation investigation = recorder.store().current();
        assertNotNull(investigation);
        return investigation;
    }

    /** A prompt in Claude conversation {@code s1}, the one the tests use unless they say otherwise. */
    private void prompt(String text) {
        prompt("s1", text);
    }

    private void prompt(String session, String text) {
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"session_id\":\"" + session + "\",\"prompt\":\"" + text + "\"}");
    }

    private void stop(String answer) {
        hook("{\"hook_event_name\":\"Stop\",\"session_id\":\"s1\",\"last_assistant_message\":\"" + answer + "\"}");
    }

    /** Leaves the open investigation the way the recorder does for a prompt from another conversation, and returns it. */
    private ActivityStore.Investigation closeByAnotherConversation() throws Exception {
        recorder.awaitRecorded();
        String id = current().id();
        prompt("s-other", "Something else");
        recorder.awaitRecorded();
        return recorder.store().investigations().stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow();
    }

    private static ActivityStore.Step step(ActivityStore.Investigation investigation, String titleStart) {
        return investigation.steps().stream().filter(s -> s.title().startsWith(titleStart)).findFirst()
                .orElseThrow(() -> new AssertionError("no step \"" + titleStart + "...\" in " + investigation.steps().stream()
                        .map(ActivityStore.Step::title).toList()));
    }

    private List<Path> reports() throws Exception {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().endsWith(".html")).toList();
        }
    }

    /** R-01: without a Java debugger, the method of a pause is read from the code; Claude's answer writes the report. */
    public void testDebuggerAndHookEventsBecomeOneInvestigationWithReport() throws Exception {
        VirtualFile file = myFixture.configureByText("OrderService.java", """
                package com.example.orders;
                public class OrderService {
                    int quote(int quantity) {
                        return quantity * 2;
                    }
                }
                """).getVirtualFile();

        prompt("Why is the total wrong?");
        recorder.sessionStarted("OrdersApplication");
        recorder.paused("OrdersApplication", file, 4, "frame text in a format nobody knows",
                "\"main\"@1 in group \"main\": RUNNING");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_control_session\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{\"action\":\"RESUME\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_control_session\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{\"action\":\"RESUME\"},\"tool_response\":\"resumed\"}");
        stop("The quantity is doubled.");
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = current();
        assertFalse("open for your reply", investigation.finished());
        assertEquals("Why is the total wrong?", investigation.request());
        ActivityStore.Step pause = step(investigation, "Paused at");
        assertEquals("Paused at OrderService.quote:4", pause.title());
        assertTrue(pause.details().contains("Thread: main"));
        assertTrue(pause.details().contains("Frames: com.example.orders.OrderService.quote:4"));
        assertTrue(pause.details().contains(
                "Method: quote, from the source code at line 4 (not a Java debug session)"));
        assertTrue(investigation.steps().stream().anyMatch(s -> s.title().equals("Resume the program")));
        step(investigation, "When the agent (Claude) answered: program paused at OrderService.quote:4");
        assertEquals(1, reports().size());
        assertTrue(Files.readString(reports().get(0)).contains("\"outcome\":\"FINISHED\""));
        assertFalse("capture is off by default", Files.exists(folder.resolve("capture")));
        recorder.stopRecording();
        recorder.awaitRecorded();
        assertTrue("ended", current().finished());
        String kept = current().reportFile();
        assertTrue("after Stop Recording the live view still has the report (Open report): " + kept,
                kept != null && kept.endsWith(reports().get(0).getFileName().toString()));
    }

    /** R-02: Test B of 1 Dec 2026, replayed: Claude's answer, the calls in order, error text and effort. */
    public void testReplayOfTestBGivesTheAgentsConclusionAndTheCallsInOrder() throws Exception {
        Registry.get(RecorderService.CAPTURE_KEY).setValue(true, getTestRootDisposable());
        List<String> lines;
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/fixtures/claude-hooks-2026-12-01.jsonl"))) {
            lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).toList();
        }
        String conclusion = null;
        for (String line : lines) {
            var event = HookEvents.parse(line);
            if ("Stop".equals(event.event())) conclusion = event.lastMessage();
            // The debugger's own events, where IntelliJ sent them in Test B.
            if ("PostToolUse".equals(event.event()) && event.toolName().endsWith("xdebug_control_session")
                    && "STOP".equals(event.toolInput().get("action"))) recorder.sessionStopped("BatchDiscountApp");
            recorder.hook(line, event);
            if ("PreToolUse".equals(event.event()) && event.toolName().endsWith("xdebug_start_debugger_session"))
                recorder.sessionStarted("BatchDiscountApp");
        }
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = current();
        assertNotNull(conclusion);
        assertEquals(Steps.messageTitle(true, conclusion), step(investigation, "Agent (Claude): ").title());
        assertEquals("medium", investigation.effort());

        List<String> agentCalls = investigation.steps().stream().map(ActivityStore.Step::title)
                .filter(t -> !t.startsWith("Breakpoints at start") && !t.startsWith("Debug session") && !t.startsWith("Program ended")
                        && !t.startsWith("You: ") && !t.startsWith("Agent (Claude): ") && !t.startsWith("When the agent (Claude) answered"))
                .toList();
        assertEquals("List run configurations", agentCalls.get(0));
        assertTrue(agentCalls.get(1), agentCalls.get(1).startsWith("Set breakpoint BatchPricingService.java:12"));
        assertEquals("Start debugging BatchDiscountApp", agentCalls.get(2));
        assertEquals("Wait for the program to pause", agentCalls.get(3));
        assertEquals("Wait for the program to pause", agentCalls.get(4));
        assertTrue(agentCalls.get(5), agentCalls.get(5).startsWith("Evaluate "));
        assertEquals("Stop the debug session", agentCalls.get(6));
        assertEquals("Remove the agent's breakpoints", agentCalls.get(7));

        ActivityStore.Step failed = step(investigation, "Wait for the program to pause");
        assertEquals("FAILED", failed.status());
        assertTrue(failed.details().stream().anyMatch(d -> d.startsWith("Error: Unable to determine the target project")));
        ActivityStore.Step start = step(investigation, "Start debugging BatchDiscountApp");
        assertEquals("LAUNCH", start.kind());
        assertEquals(34783, start.durationMs());
        assertEquals("OTHER", step(investigation, "List run configurations").kind());
        assertTrue(investigation.steps().stream().noneMatch(ActivityStore.Step::running));
        step(investigation, "When the agent (Claude) answered: program ended");

        assertEquals(1, reports().size());
        try (Stream<Path> files = Files.list(folder.resolve("capture"))) {
            assertEquals(1, files.count());
        }
    }

    /** R-03: a conversation in which nothing was debugged writes no report. */
    public void testNoReportWithoutDebugging() throws Exception {
        prompt("What does this project do?");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__read_file\",\"tool_use_id\":\"r1\","
                + "\"tool_input\":{\"filePath\":\"README.md\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__read_file\",\"tool_use_id\":\"r1\","
                + "\"tool_input\":{\"filePath\":\"README.md\"},\"tool_response\":\"# Demo\"}");
        stop("It is a demo.");
        recorder.awaitRecorded();

        assertEquals("Agent (Claude): It is a demo.", step(current(), "Agent (Claude): ").title());
        assertTrue(current().steps().stream().noneMatch(s -> s.title().startsWith("When the agent (Claude) answered")));
        assertTrue(reports().isEmpty());
        assertNull(recorder.reportFileForTest());
    }

    /** R-04: the same breakpoint change reported twice is one step. */
    public void testRepeatedBreakpointChangeIsOneStep() throws Exception {
        prompt("Debug the tier check");
        recorder.breakpoint("changed", "BatchPricingService.java:12 if tier == null");
        recorder.breakpoint("changed", "BatchPricingService.java:12 if tier == null");
        recorder.awaitRecorded();

        assertEquals(1, current().steps().stream().filter(s -> s.title().startsWith("Breakpoint changed")).count());
    }

    /** R-05: a call with no reply for {@link RecordingLimits#NO_REPLY} is closed as "outcome unknown"; nothing ends. */
    public void testCallWithNoReplyIsClosed() throws Exception {
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_evaluate_expression\","
                + "\"tool_use_id\":\"e1\",\"tool_input\":{\"expression\":\"total\"}}");
        recorder.awaitRecorded();
        recorder.checkStaleAt(Instant.now().plus(RecordingLimits.NO_REPLY).plusSeconds(1));

        ActivityStore.Investigation investigation = current();
        assertFalse(investigation.finished());
        ActivityStore.Step call = step(investigation, "Evaluate total");
        assertEquals("INFO", call.status());
        assertTrue(call.details().get(0).contains("outcome is unknown"));
    }

    /**
     * R-06: your reply in the same Claude conversation continues the investigation (Ayan, 1 Dec 2026: Claude asks you
     * to send a request, you say "done"); a prompt from another conversation starts a new one and leaves the last one as
     * written at Claude's answer, without saying it ended (nothing said so; Ayan, 1 Dec 23:34).
     */
    public void testReplyContinuesAndAnotherConversationStartsANewOne() throws Exception {
        prompt("Debug it");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\","
                + "\"tool_use_id\":\"b1\",\"tool_input\":{}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\","
                + "\"tool_use_id\":\"b1\",\"tool_input\":{},\"tool_response\":\"ok\"}");
        stop("Send the request now.");
        recorder.sessionStarted("App");
        recorder.paused("App", null, 9, null, "http-nio-8080-exec-1");
        prompt("done, I sent it");
        recorder.awaitRecorded();
        ActivityStore.Investigation first = current();
        assertEquals("Debug it", first.request());
        assertFalse(first.finished());
        List<String> titles = first.steps().stream().map(ActivityStore.Step::title).toList();
        assertTrue(titles.toString(), titles.indexOf("Agent (Claude): Send the request now.") < titles.indexOf("You: done, I sent it"));
        assertTrue("the pause between the turns is kept", titles.stream().anyMatch(t -> t.startsWith("Paused at")));

        prompt("s2", "Try again");
        recorder.awaitRecorded();
        ActivityStore.Investigation next = current();
        assertFalse(first.id().equals(next.id()));
        assertEquals("Try again", next.request());
        step(next, "At the start: program paused at");
        ActivityStore.Investigation closed = recorder.store().investigations().stream()
                .filter(i -> i.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals("FINISHED", closed.outcome());
        assertEquals("Send the request now.", closed.conclusion());
        assertTrue("no step says it ended", closed.steps().stream().noneMatch(s -> s.title().startsWith(Steps.ENDED_TITLE)));
        assertTrue("the ended investigation keeps its report, for Open report: " + closed.reportFile(), closed.reportFile() != null
                && closed.reportFile().endsWith(reports().get(0).getFileName().toString()));
        String report = Files.readString(reports().get(0));
        assertTrue("the report stays as written at Claude's answer", report.contains("Send the request now.")
                && !report.contains(Steps.ENDED_TITLE) && !report.contains("done, I sent it"));
    }

    /** R-07: in a Java session the method comes from the running program (JVM), and the step says so. */
    public void testMethodFromTheRunningProgram() throws Exception {
        prompt("Debug the batch");
        recorder.sessionStarted("BatchDiscountApp");
        recorder.jvmWatched("BatchDiscountApp");
        recorder.jvmPaused("BatchDiscountApp", "org.example.batch.BatchPricingService", "lambda$price$0", 12,
                List.of("org.example.batch.BatchPricingService.price:12", "org.example.batch.BatchDiscountApp.main:20"),
                List.<String[]>of(new String[]{"order", "CustomerOrder", "CustomerOrder[customerId=\"CUST-0427\", membershipTier=\"GOLD \"]"}));
        recorder.paused("BatchDiscountApp", null, 12, "text in an unknown format", "main");
        recorder.awaitRecorded();

        ActivityStore.Step pause = step(current(), "Paused at");
        assertEquals("Paused at BatchPricingService.price:12", pause.title());
        assertTrue(pause.details().contains(
                "Frames: org.example.batch.BatchPricingService.price:12 < org.example.batch.BatchDiscountApp.main:20"));
        assertTrue(pause.details().stream().anyMatch(d -> d.startsWith("Variable") && d.contains("Type") && d.endsWith("Value")));
        assertTrue(pause.details().stream().anyMatch(d -> d.startsWith("order") && d.contains("membershipTier=\"GOLD \"")));
        assertTrue(pause.details().contains("Method: a lambda in price, from the running program (JVM)"));
        assertTrue(pause.details().contains("Frame text: text in an unknown format"));
    }

    /** R-08: when the JVM's report comes just after the platform's pause, the pause waits for it. */
    public void testPauseWaitsBrieflyForTheJvm() throws Exception {
        prompt("Debug the app");
        recorder.sessionStarted("App");
        recorder.jvmWatched("App");
        recorder.paused("App", null, 7, null, "main");
        recorder.jvmPaused("App", "demo.Outer$Inner", "<init>", 7, List.of(), List.of());
        Thread.sleep(RecorderService.JVM_WAIT_MS + 500);
        recorder.awaitRecorded();

        ActivityStore.Step pause = step(current(), "Paused at");
        assertEquals("Paused at Inner.init:7", pause.title());
        assertTrue(pause.details().contains("Method: the constructor, from the running program (JVM)"));
    }

    /** R-09: nothing names the method: the step says why, instead of a bare "unknown". */
    public void testMethodNotFoundSaysWhy() throws Exception {
        prompt("Debug the app");
        recorder.paused("App", null, 3, null, "main");
        recorder.awaitRecorded();

        ActivityStore.Step pause = step(current(), "Paused at");
        assertEquals("Paused at an unknown file:3 (method not found)", pause.title());
        assertTrue(pause.details().stream().anyMatch(d -> d.startsWith("Method: not found (not a Java debug session")));
    }

    /** R-10: the agent's breakpoint call and the debugger's "added" and "changed" are one step. */
    public void testBreakpointCallAndItsObservationsAreOneStep() throws Exception {
        prompt("Set a breakpoint");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"filePath\":\"src/BatchPricingService.java\",\"line\":12}}");
        recorder.breakpoint("added", "BatchPricingService.java:12");
        recorder.breakpoint("changed", "BatchPricingService.java:12 if tier == null");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"filePath\":\"src/BatchPricingService.java\",\"line\":12},\"tool_response\":\"ok\"}");
        recorder.breakpoint("removed", "BatchPricingService.java:12 if tier == null");
        recorder.awaitRecorded();

        List<ActivityStore.Step> steps = current().steps();
        ActivityStore.Step set = step(current(), "Set breakpoint");
        assertTrue(set.details().contains("Seen in the IntelliJ debugger:"));
        assertTrue(set.details().contains("  Breakpoint added: BatchPricingService.java:12"));
        assertTrue(set.details().contains("  Breakpoint changed: BatchPricingService.java:12 if tier == null"));
        assertTrue(set.details().indexOf("Seen in the IntelliJ debugger:") < set.details().indexOf(Steps.TECH));
        assertEquals(0, steps.stream().filter(s -> s.title().startsWith("Breakpoint added")).count());
        assertEquals("a change outside an agent call is still its own step", 1,
                steps.stream().filter(s -> s.title().startsWith("Breakpoint removed")).count());
    }

    /** R-11: a session that starts during or after the agent's launch call says so (late launch). */
    public void testLateLaunchIsExplained() throws Exception {
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"l1\","
                + "\"tool_input\":{\"configurationName\":\"BatchDiscountApp\"}}");
        hook("{\"hook_event_name\":\"PostToolUseFailure\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"l1\","
                + "\"tool_input\":{\"configurationName\":\"BatchDiscountApp\"},\"error\":\"The operation timed out.\"}");
        recorder.sessionStarted("BatchDiscountApp");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"l2\","
                + "\"tool_input\":{\"configurationName\":\"BatchDiscountApp\"}}");
        recorder.sessionStarted("BatchDiscountApp (1)");
        recorder.awaitRecorded();

        List<ActivityStore.Step> started = current().steps().stream()
                .filter(s -> s.title().startsWith("Debug session started")).toList();
        assertTrue(started.get(0).details().toString(), started.get(0).details().stream()
                .anyMatch(d -> d.matches("Started \\d+ s after the launch call from the agent \\(Claude\\) timed out\\.")));
        assertTrue(started.get(1).details().stream().anyMatch(d -> d.startsWith("Started while the launch call from the agent (Claude) was still waiting")));
    }

    /**
     * R-23 (Ayan, 2 Dec 09:51): IntelliJ's launch pipeline in the recording. Claude's launch call times out while IntelliJ
     * builds; the call says what it asked for, how long it took and what IntelliJ was still doing; the build and the
     * launch are their own steps with measured times; the late session still says it came after the timeout.
     */
    public void testLaunchPipelineIsRecorded() throws Exception {
        prompt("Debug App.");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"l1\","
                + "\"tool_input\":{\"configurationName\":\"App\"}}");
        Object env = new Object(), build = new Object();
        recorder.launchScheduled(env, () -> 7L, "App", "Debug");
        recorder.buildStarted(build, 7L, "App");
        recorder.awaitRecorded();
        ActivityStore.Step running = step(current(), "Build before launch: App");
        assertTrue("open while IntelliJ builds", running.running());
        assertTrue(step(current(), "IntelliJ launch: App (Debug)").running());

        hook("{\"hook_event_name\":\"PostToolUseFailure\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"l1\","
                + "\"tool_input\":{\"configurationName\":\"App\"},\"error\":\"The operation timed out.\",\"duration_ms\":62311}");
        recorder.awaitRecorded();
        ActivityStore.Step call = current().steps().stream().filter(s -> "FAILED".equals(s.status()) && s.title().contains("App"))
                .findFirst().orElseThrow();
        assertTrue(call.details().toString(), call.details().contains(
                "Timeout asked for: none (IntelliJ's documented default for this tool is 60 s); the call ended after 1 min 2 s."));
        assertTrue(call.details().toString(), call.details().stream().anyMatch(d -> d.startsWith(
                "When this call ended, IntelliJ was still launching App (scheduled ") && d.contains("its build had been running for")));
        assertTrue(step(current(), "Build before launch: App").running());

        recorder.buildFinished(build, false, false);
        recorder.launchStarting(env);
        recorder.launchStarted(env);
        recorder.sessionStarted("App");
        recorder.awaitRecorded();
        ActivityStore.Step built = step(current(), "Build before launch: App");
        assertEquals("OK", built.status());
        assertTrue(built.details().get(0), built.details().get(0).matches("Build finished without errors\\. Took \\d+ s\\."));
        assertTrue(built.details().contains(LaunchActivityTracker.ACTIVITY + "build"));
        assertTrue(built.details().contains(LaunchActivityTracker.SOURCE));
        ActivityStore.Step launched = step(current(), "IntelliJ launch: App (Debug)");
        assertEquals("OK", launched.status());
        assertTrue(launched.details().get(0).startsWith("IntelliJ started it "));
        assertTrue(step(current(), "Debug session started: App").details().stream()
                .anyMatch(d -> d.matches("Started \\d+ s after the launch call from the agent \\(Claude\\) timed out\\.")));

        stop("Found it.");
        recorder.awaitRecorded();
        String report = Files.readString(reports().get(0));
        assertTrue("the report has the same steps", report.contains("Build before launch: App") && report.contains("IntelliJ launch: App (Debug)"));
    }

    /** R-24: steps still open when the investigation ends are closed as still in progress, not left running. */
    public void testOpenLaunchActivityClosedAtTheEnd() throws Exception {
        prompt("Debug App.");
        Object env = new Object(), build = new Object();
        recorder.launchScheduled(env, () -> 8L, "App", "Debug");
        recorder.buildStarted(build, 8L, "App");
        recorder.stopRecording();
        recorder.awaitRecorded();
        ActivityStore.Investigation ended = current();
        for (String title : List.of("IntelliJ launch: App (Debug)", "Build before launch: App")) {
            ActivityStore.Step s = step(ended, title);
            assertFalse(title, s.running());
            assertEquals("INFO", s.status());
            assertEquals(List.of("Still in progress when the investigation ended.", Steps.TECH,
                    LaunchActivityTracker.ACTIVITY + LaunchActivityTracker.activityOf(title), LaunchActivityTracker.SOURCE), s.details());
        }
        recorder.buildFinished(build, false, false);
        recorder.launchStarted(env);
        recorder.awaitRecorded();
        assertEquals("nothing added after the end", 1, current().steps().stream()
                .filter(s -> s.title().equals("Build before launch: App")).count());
    }

    /**
     * R-26 (Ayan, 2 Dec 13:10): Claude's shell commands are steps of the investigation: open while they run, then with
     * their result or exit code. They do not count as debugging (a conversation with only shell commands writes no report).
     */
    public void testShellCommandsAreRecorded() throws Exception {
        prompt("Check the app.");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/\",\"description\":\"Is the app up?\"}}");
        recorder.awaitRecorded();
        assertTrue("open while it runs", step(current(), "Shell: curl -s http://localhost:8080/").running());
        hook("{\"hook_event_name\":\"PostToolUseFailure\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/\"},\"error\":\"Exit code 7\",\"duration_ms\":200000}");
        recorder.awaitRecorded();
        ActivityStore.Step shell = step(current(), "Shell: curl -s http://localhost:8080/");
        assertEquals("FAILED", shell.status());
        assertEquals("Error: Exit code 7", shell.details().get(0));
        assertTrue(shell.details().contains("Tool: Bash"));
        stop("The app is down.");
        recorder.awaitRecorded();
        assertTrue("only shell commands: no debugging, no report", reports().isEmpty());
    }

    /** R-12: a set_breakpoint call that moved a breakpoint ends with IntelliJ's "Relocated line breakpoint" title. */
    public void testRelocatedBreakpointKeepsIntelliJsWords() throws Exception {
        prompt("Set a breakpoint");
        String input = "\"tool_input\":{\"breakpointId\":\"line|file://C:/p/OrderFileReader.java|25\","
                + "\"filePath\":\"src/OrderFileReader.java\",\"line\":24}";
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\",\"tool_use_id\":\"m1\"," + input + "}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\",\"tool_use_id\":\"m1\"," + input
                + ",\"tool_response\":\"{\\\"previousBreakpointId\\\":\\\"line|file://C:/p/OrderFileReader.java|25\\\","
                + "\\\"message\\\":\\\"Relocated line breakpoint to new file/line.\\\"}\"}");
        recorder.awaitRecorded();
        List<ActivityStore.Step> steps = current().steps();
        assertTrue(steps.stream().anyMatch(s -> s.title().equals("Relocated line breakpoint to OrderFileReader.java:24 (was 26)")
                && !s.running()));
        assertEquals("no step is left running under the start title", 0,
                steps.stream().filter(s -> s.title().startsWith("Set breakpoint")).count());
    }

    /**
     * R-13: every turn's reply is kept, in order, under what it answered (1 Dec, DebuggingDemoApplication-v1 of 14:23:
     * "ready, send the request" - "done" - a background task ends while the agent works - the analysis - "stop the
     * session"). A background-task message during a turn is a step, not a prompt, and does not change the heading.
     */
    public void testEveryTurnsReplyIsKeptAndBackgroundTasksAreNotPrompts() throws Exception {
        prompt("I tried to confirm an order, but it failed.");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"DebuggingDemoApplication\"}}");
        recorder.sessionStarted("DebuggingDemoApplication");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"DebuggingDemoApplication\"},\"tool_response\":\"ok\"}");
        stop("The app is running. Send the request now.");
        prompt("done");
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"session_id\":\"s1\",\"prompt\":\"<task-notification>\\n<task-id>b4</task-id>\\n"
                + "<status>completed</status>\\n<summary>Background command finished</summary>\\n</task-notification>\"}");
        stop("Root cause: the audit call fails and the transaction rolls back.");
        prompt("stop the session");
        stop("I stopped the debug session.");
        recorder.sessionStopped("DebuggingDemoApplication");

        ActivityStore.Investigation investigation = closeByAnotherConversation();
        assertEquals("FINISHED", investigation.outcome());
        assertEquals("""
                **After your request:**

                The app is running. Send the request now.

                **After your follow-up \u201cdone\u201d:**

                Root cause: the audit call fails and the transaction rolls back.

                **After your follow-up \u201cstop the session\u201d:**

                I stopped the debug session.""", investigation.conclusion());
        List<String> titles = investigation.steps().stream().map(ActivityStore.Step::title).toList();
        assertTrue(titles.toString(), titles.contains("Background task completed: Background command finished"));
        assertEquals(3, titles.stream().filter(t -> t.startsWith("You: ")).count());
        assertEquals(3, titles.stream().filter(t -> t.startsWith("Agent (Claude): ")).count());
        assertEquals("one report, written again in place", 1, reports().size());
    }

    /** R-14: a background task that ends after the agent's turn starts a turn of its own, headed as such. */
    public void testBackgroundTaskAfterTheTurnHeadsItsReply() throws Exception {
        prompt("Debug the batch.");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"App\"}}");
        recorder.sessionStarted("App");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"App\"},\"tool_response\":\"ok\"}");
        stop("Analysis.");
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"session_id\":\"s1\",\"prompt\":\"<task-notification><status>completed</status>"
                + "<summary>Tests finished</summary></task-notification>\"}");
        stop("The tests passed.");
        recorder.sessionStopped("App");

        assertEquals("**After your request:**\n\nAnalysis.\n\n**After a background task finished:**\n\nThe tests passed.",
                closeByAnotherConversation().conclusion());
    }

    private void agentStartsDebugging(String app) {
        prompt("Debug " + app + ".");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"" + app + "\"}}");
        recorder.sessionStarted(app);
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_start_debugger_session\",\"tool_use_id\":\"s1\","
                + "\"tool_input\":{\"configurationName\":\"" + app + "\"},\"tool_response\":\"ok\"}");
    }

    /**
     * R-15 (Ayan, 1 Dec 23:30): /clear (SessionEnd) ends the investigation of its conversation: "Investigation ended
     * (SessionEnd - clear)", the report written; ENDED as Claude never answered. Later events of that conversation are
     * ignored until the next prompt.
     */
    public void testSessionEndEndsTheInvestigation() throws Exception {
        agentStartsDebugging("App");
        hook("{\"hook_event_name\":\"SessionEnd\",\"session_id\":\"s1\",\"reason\":\"clear\"}");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"mcp__idea__xdebug_get_debugger_status\","
                + "\"tool_use_id\":\"q1\",\"tool_input\":{}}");
        recorder.awaitRecorded();
        ActivityStore.Investigation closed = current();
        assertTrue(closed.finished());
        assertEquals("ENDED_WITHOUT_FINISH", closed.outcome());
        assertEquals("The agent (Claude) did not answer before the investigation ended (SessionEnd - clear).", closed.conclusion());
        ActivityStore.Step last = closed.steps().get(closed.steps().size() - 1);
        assertEquals("Investigation ended (SessionEnd - clear)", last.title());
        assertEquals("The agent (Claude) sent SessionEnd with reason clear (/clear).", last.details().get(0));
        assertTrue("nothing after it", closed.steps().stream().noneMatch(s -> s.title().startsWith("Check the debugger")));
        assertEquals(1, reports().size());
        assertTrue(Files.readString(reports().get(0)).contains("Investigation ended (SessionEnd - clear)"));
    }

    /**
     * R-22 (Ayan, 1 Dec 23:30): every SessionEnd reason is shown as sent; a SessionEnd of another conversation (a second
     * terminal) changes nothing; one Claude answered is FINISHED.
     */
    public void testSessionEndReasonAsSent() throws Exception {
        agentStartsDebugging("App");
        stop("Found it.");
        hook("{\"hook_event_name\":\"SessionEnd\",\"session_id\":\"s-other\",\"reason\":\"other\"}");
        recorder.awaitRecorded();
        assertFalse("another conversation's end changes nothing", current().finished());
        hook("{\"hook_event_name\":\"SessionEnd\",\"session_id\":\"s1\",\"reason\":\"prompt_input_exit\"}");
        recorder.awaitRecorded();
        ActivityStore.Investigation closed = current();
        assertEquals("FINISHED", closed.outcome());
        assertEquals("Found it.", closed.conclusion());
        ActivityStore.Step last = closed.steps().get(closed.steps().size() - 1);
        assertEquals("Investigation ended (SessionEnd - prompt_input_exit)", last.title());
        assertEquals("The agent (Claude) sent SessionEnd with reason prompt_input_exit (exit from the prompt (/exit, Ctrl+C twice)).",
                last.details().get(0));
        assertEquals("The agent (Claude) sent SessionEnd with reason resume (/resume to another conversation).", Steps.sessionEndInWords("resume"));
        assertEquals("The agent (Claude) sent SessionEnd with reason logout (logout).", Steps.sessionEndInWords("logout"));
        assertEquals("an unknown value as sent", "The agent (Claude) sent SessionEnd with reason new_thing.", Steps.sessionEndInWords("new_thing"));
    }

    /** R-16: the report is written at each answer, in place: one file, the newest answer in it. */
    public void testReportIsWrittenAgainInPlaceAfterAReply() throws Exception {
        agentStartsDebugging("App");
        stop("Please send the request.");
        recorder.awaitRecorded();
        Path first = recorder.reportFileForTest();
        assertNotNull(first);
        step(current(), "When the agent (Claude) answered: program running");

        prompt("done");
        recorder.paused("App", null, 5, null, "main");
        stop("The tier has a trailing space.");
        recorder.awaitRecorded();
        assertEquals(first, recorder.reportFileForTest());
        assertEquals(1, reports().size());
        assertTrue(Files.readString(first).contains("The tier has a trailing space."));
        assertEquals(2, current().steps().stream().filter(s -> s.title().startsWith("When the agent (Claude) answered")).count());
    }

    /** R-17 (v0.3-16): an API error ends the turn like an answer: Claude's message FAILED, the report written. */
    public void testStopFailureEndsTheTurn() throws Exception {
        agentStartsDebugging("App");
        hook("{\"hook_event_name\":\"StopFailure\",\"error\":\"rate_limit\",\"error_details\":\"429\"}");
        recorder.awaitRecorded();

        ActivityStore.Step failed = step(current(), "Agent (Claude): The turn ended with an API error: rate_limit.");
        assertEquals("FAILED", failed.status());
        assertTrue(failed.details().contains("Message: from agent (Claude), " + Steps.MESSAGE_FAILED));
        assertEquals(1, reports().size());
        assertTrue(closeByAnotherConversation().conclusion().contains("The turn ended with an API error: rate_limit."));
    }

    /**
     * R-18 (v0.3-16): Claude asking for permission is its message, once, and ends nothing. REC-134: titled as a wait for
     * you ("Waiting for your permission: ...").
     */
    public void testPermissionNotificationIsClaudesMessage() throws Exception {
        agentStartsDebugging("App");
        String waiting = "{\"hook_event_name\":\"Notification\",\"notification_type\":\"permission_prompt\","
                + "\"message\":\"Claude needs your permission to use Bash\"}";
        hook(waiting);
        hook(waiting);
        hook("{\"hook_event_name\":\"Notification\",\"notification_type\":\"idle_prompt\",\"message\":\"Claude is waiting for your input\"}");
        recorder.awaitRecorded();

        assertFalse(current().finished());
        assertEquals(1, current().steps().stream().filter(s -> s.title().equals("Waiting for your permission: Claude needs your permission to use Bash")).count());
        assertTrue("waiting for your input is not recorded", current().steps().stream().noneMatch(s -> s.title().contains("waiting for your input")));
        assertTrue(step(current(), "Waiting for your permission: ").details().contains("Message: from agent (Claude), " + Steps.MESSAGE_PERMISSION));
    }

    /** R-19: debugging without a prompt is not recorded; a prompt then starts with the program's state. */
    public void testDebuggingWithoutAPromptIsNotRecorded() throws Exception {
        // The store keeps the investigations of earlier tests (and only the newest ones): compare the newest.
        ActivityStore.Investigation newest = recorder.store().current();
        long revision = recorder.store().revision();
        recorder.sessionStarted("App");
        recorder.paused("App", null, 3, null, "main");
        recorder.breakpoint("added", "App.java:3");
        recorder.awaitRecorded();
        assertEquals("nothing recorded", revision, recorder.store().revision());
        assertEquals(newest == null ? null : newest.id(), recorder.store().current() == null ? null : recorder.store().current().id());

        prompt("Why is it paused?");
        recorder.awaitRecorded();
        assertEquals("Why is it paused?", current().request());
        step(current(), "At the start: program paused at an unknown file:3 (method not found)");
        assertTrue(current().steps().stream().noneMatch(s -> s.title().startsWith("Paused at")));
    }

    /** R-20: your prompts and Claude's answers are messages: their own steps, marked for the page. */
    public void testConversationIsMarkedAsMessages() throws Exception {
        prompt("Find the bug");
        stop("Which order fails?");
        prompt("Order 1001");
        recorder.awaitRecorded();

        List<ActivityStore.Step> steps = current().steps();
        assertTrue(step(current(), "You: Find the bug").details().contains("Message: from you, " + Steps.MESSAGE_PROMPT));
        assertTrue(step(current(), "Agent (Claude): Which order fails?").details().contains("Message: from agent (Claude), " + Steps.MESSAGE_ANSWER));
        assertTrue(step(current(), "You: Order 1001").details().contains("Message: from you, " + Steps.MESSAGE_REPLY));
        assertEquals("Find the bug", steps.stream().filter(s -> s.title().equals("You: Find the bug")).findFirst().orElseThrow().details().get(0));
    }

    /**
     * R-27 (Ayan, 2 Dec 14:02): a long answer is kept whole in its message step, like the report's Conclusion (it was
     * cut at 300 characters, so the live view's Conclusion ended in "... (2099 more characters)").
     */
    public void testLongAnswerKeptWhole() throws Exception {
        prompt("Find the bug");
        String answer = "The cause is the audit call. ".repeat(80).strip();   // about 2300 characters
        stop(answer);
        recorder.awaitRecorded();
        ActivityStore.Step message = step(current(), "Agent (Claude): The cause");
        assertEquals(answer, message.details().get(0));
        assertFalse(message.details().get(0).contains("more characters"));
    }

    /**
     * R-21 (Ayan, 1 Dec 23:10): Mark as Finished ends the investigation now: the report written one last time as
     * finished, with what happened after Claude's answer; the rest of Claude's turn is ignored; the next prompt starts
     * a new recording. The program is not touched.
     */
    public void testMarkAsFinished() throws Exception {
        agentStartsDebugging("App");
        stop("I couldn't start it.");
        recorder.sessionStarted("App (late)");
        recorder.awaitRecorded();
        Path file = recorder.reportFileForTest();
        assertFalse("written at the answer, without the late session", Files.readString(file).contains("App (late)"));

        recorder.stopRecording();
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"mcp__idea__xdebug_get_debugger_status\","
                + "\"tool_use_id\":\"q1\",\"tool_input\":{}}");
        recorder.awaitRecorded();
        ActivityStore.Investigation finished = current();
        assertTrue("finished in the live view", finished.finished());
        assertEquals("FINISHED", finished.outcome());
        assertEquals("Recording stopped (from recorder - Stop Recording)", finished.steps().get(finished.steps().size() - 1).title());
        assertTrue("the rest of the turn is ignored", finished.steps().stream().noneMatch(s -> s.title().startsWith("Check the debugger")));
        String report = Files.readString(file);
        assertTrue("one file, written again", reports().size() == 1 && report.contains("App (late)"));
        assertTrue("the final step is in the report", report.contains("Recording stopped (from recorder - Stop Recording)"));

        prompt("Next question");
        recorder.awaitRecorded();
        assertFalse(finished.id().equals(current().id()));
        assertEquals("Next question", current().request());
    }

    /**
     * R-28: IntelliJ's router mode (REC-87): calls through {@code execute_tool} are recorded as the tool they run, with
     * the same titles, kinds and launch handling as direct calls, and say how they were called.
     */
    public void testRouterModeCallsAreRecordedAsTheToolTheyRun() throws Exception {
        prompt("Why does ORD-1001 stay unconfirmed?");
        String bp = "\"tool_name\":\"mcp__idea__execute_tool\",\"tool_use_id\":\"r1\",\"tool_input\":{\"command\":"
                + "\"xdebug_set_breakpoint --filePath src/main/java/com/example/ConfirmationService.java --line 31\"}";
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\"," + bp + "}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\"," + bp
                + ",\"tool_response\":\"{\\\"breakpointId\\\":\\\"line|file://C:/p/ConfirmationService.java|30\\\"}\"}");
        String launch = "\"tool_name\":\"mcp__idea__execute_tool\",\"tool_use_id\":\"r2\",\"tool_input\":{\"command\":"
                + "\"xdebug_start_debugger_session --configurationName DebuggingDemoApplication --timeout 60000\"}";
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\"," + launch + "}");
        hook("{\"hook_event_name\":\"PostToolUseFailure\",\"session_id\":\"s1\"," + launch
                + ",\"error\":\"Tool execution failed: [error]: Timed out waiting for the debug session\",\"duration_ms\":60500}");
        stop("Found it.");
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = current();
        ActivityStore.Step breakpoint = step(investigation, "Set breakpoint ConfirmationService.java:31");
        assertEquals("BREAKPOINT", breakpoint.kind());
        assertTrue(breakpoint.details().contains("Tool: xdebug_set_breakpoint"));
        assertTrue(breakpoint.details().contains("Called through: execute_tool (IntelliJ IDEA's router mode)"));
        assertTrue(breakpoint.details().stream().anyMatch(d -> d.startsWith("Command: xdebug_set_breakpoint --filePath")));
        ActivityStore.Step start = step(investigation, "Start debugging DebuggingDemoApplication");
        assertEquals("LAUNCH", start.kind());
        assertEquals("FAILED", start.status());
        assertTrue(start.details().contains("Error: Timed out waiting for the debug session"));
        assertTrue(String.valueOf(start.details()), start.details().stream().anyMatch(d -> d.startsWith("Timeout asked for: 1 min 0 s")));
        assertEquals("a debugger call through execute_tool makes the investigation a report", 1, reports().size());
    }

    /**
     * R-29: recording off for the project (REC-95): an open investigation ends with its report; then nothing is kept,
     * not a prompt, not a call, not the capture file; on again, recording starts with the next prompt, not with what
     * the agent still does in its turn.
     */
    public void testRecordingOffKeepsNothingAndOnStartsWithTheNextPrompt() throws Exception {
        Registry.get(RecorderService.CAPTURE_KEY).setValue(true, getTestRootDisposable());
        String call = "\"tool_name\":\"mcp__idea__xdebug_list_breakpoints\",\"tool_use_id\":\"%s\",\"tool_input\":{}";
        prompt("Why does ORD-1001 stay unconfirmed?");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\"," + call.formatted("a1") + "}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\"," + call.formatted("a1") + ",\"tool_response\":\"[]\"}");
        recorder.awaitRecorded();
        String first = current().id();

        recorder.recordingOn(false);
        recorder.awaitRecorded();
        assertFalse(recorder.recordingOn());
        ActivityStore.Investigation ended = recorder.store().investigations().stream().filter(i -> i.id().equals(first))
                .findFirst().orElseThrow();
        assertTrue("ended at once", ended.finished());
        step(ended, "Recording stopped (from recorder - recording turned off)");
        assertEquals("its report is written", 1, reports().size());
        long captured;
        try (Stream<Path> files = Files.list(folder.resolve("capture"))) {
            captured = files.mapToLong(f -> {
                try { return Files.readAllLines(f).size(); } catch (Exception e) { throw new RuntimeException(e); }
            }).sum();
        }

        prompt("Another question while recording is off");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\"," + call.formatted("a2") + "}");
        recorder.awaitRecorded();
        assertEquals("nothing new while off", first, recorder.store().current().id());
        try (Stream<Path> files = Files.list(folder.resolve("capture"))) {
            assertEquals("not even in the capture file", captured, files.mapToLong(f -> {
                try { return Files.readAllLines(f).size(); } catch (Exception e) { throw new RuntimeException(e); }
            }).sum());
        }

        recorder.recordingOn(true);
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\"," + call.formatted("a3") + "}");
        recorder.awaitRecorded();
        assertEquals("the rest of the agent's turn is not recorded", first, recorder.store().current().id());
        prompt("Next question");
        recorder.awaitRecorded();
        assertFalse("the next prompt starts a recording", first.equals(current().id()));
        assertEquals("Next question", current().request());
    }

    /**
     * R-30: a debug session started during the recording and the agent answered, but no call of an MCP server was
     * recorded (wrong server name in the setup): one information step says so, once per recording. With a call of the
     * server, nothing is added.
     */
    public void testNoDebuggerCallsIsSaidOnceAsInformation() throws Exception {
        prompt("Why is the total wrong?");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/\"},\"tool_response\":{\"stdout\":\"ok\"}}");
        recorder.sessionStarted("App");
        stop("Send the request now.");
        stop("Found it.");
        recorder.awaitRecorded();
        List<ActivityStore.Step> hints = current().steps().stream()
                .filter(s -> s.title().equals("No debugger calls from the agent were recorded")).toList();
        assertEquals("once per recording", 1, hints.size());
        assertEquals("INFO", hints.get(0).status());
        assertTrue(hints.get(0).details().get(0).contains("under a name other than \"idea\""));

        prompt("s2", "And now?");
        recorder.sessionStarted("App (1)");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s2\",\"tool_name\":\"mcp__idea__xdebug_get_debugger_status\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s2\",\"tool_name\":\"mcp__idea__xdebug_get_debugger_status\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{},\"tool_response\":\"running\"}");
        hook("{\"hook_event_name\":\"Stop\",\"session_id\":\"s2\",\"last_assistant_message\":\"Done.\"}");
        recorder.awaitRecorded();
        assertFalse("the server's calls were recorded", current().steps().stream()
                .anyMatch(s -> s.title().equals("No debugger calls from the agent were recorded")));
    }

    /**
     * R-31 (REC-132, Ayan 6 Dec 2026, the second capstone run): an answer while the agent's Monitor still runs is an
     * update, titled so; the debugging ends at the answer after the task ended.
     */
    public void testAnswerWhileBackgroundTaskRunsIsAnUpdate() throws Exception {
        agentStartsDebugging("AshaTest");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Monitor\",\"tool_use_id\":\"m1\","
                + "\"tool_input\":{\"command\":\"until grep -q BUILD test.log; do sleep 2; done\"},"
                + "\"tool_response\":{\"taskId\":\"bf1\",\"timeoutMs\":120000}}");
        stop("Nothing has hit the breakpoint yet. I'm waiting on the monitor.");
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"session_id\":\"s1\",\"prompt\":\"<task-notification>\\n<task-id>bf1</task-id>\\n"
                + "<status>completed</status>\\n<summary>Monitor stream ended</summary>\\n</task-notification>\"}");
        stop("Root cause: the query keeps the oldest 40 orders.");
        recorder.awaitRecorded();

        ActivityStore.Step update = step(current(), "Agent (Claude): Nothing has hit");
        assertTrue(update.details().contains("Message: from agent (Claude), " + Steps.MESSAGE_INTERIM));
        step(current(), "When the agent (Claude) paused for its background task: ");
        assertTrue(step(current(), "Agent (Claude): Root cause").details().contains("Message: from agent (Claude), " + Steps.MESSAGE_ANSWER));
        step(current(), "When the agent (Claude) answered: ");
    }

    /**
     * R-33 (REC-207, Ayan 9 Dec 20:46-20:56, run of 9 Dec 19:47): a server the agent started in the background and did
     * not stop does not make its answer an update: it is the answer, saying what still runs, with the command, its
     * description and the port it names for the report.
     */
    public void testAnswerWithACommandLeftRunning() throws Exception {
        agentStartsDebugging("ShopFlowApplication");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b1\","
                + "\"tool_input\":{\"command\":\"./mvnw -pl shopflow spring-boot:run\",\"run_in_background\":true,"
                + "\"description\":\"Start ShopFlow normally on port 8081\"},\"tool_response\":{\"backgroundTaskId\":\"bg7\"}}");
        stop("Root cause: PriceKey ignores the region.");
        recorder.awaitRecorded();

        assertTrue(step(current(), "Agent (Claude): Root cause").details()
                .contains("Message: from agent (Claude), answer, waiting for you; 1 background command still running"));
        ActivityStore.Step answered = step(current(), "When the agent (Claude) answered: ");
        assertTrue(answered.title(), answered.title().endsWith(" \u00b7 1 background command still running"));
        assertTrue(answered.details().toString(), answered.details().get(0).startsWith(
                "Still running when the agent (Claude) answered: ./mvnw -pl shopflow spring-boot:run (\u201cStart ShopFlow normally on port 8081\u201d)"));
        String field = answered.details().stream().filter(l -> l.startsWith(Steps.LEFT_RUNNING + ": ")).findFirst().orElseThrow();
        assertTrue(field, field.contains("\"id\":\"bg7\"") && field.contains("\"port\":\"8081\"") && field.contains("\"cmd\":\"./mvnw -pl shopflow spring-boot:run\""));
    }

    /** R-35 (REC-285): the agent stopped the background command itself before its answer: no longer "still running". */
    public void testBackgroundCommandTheAgentStopped() throws Exception {
        agentStartsDebugging("ShopFlowApplication");
        for (String port : List.of("8080", "8081"))
            hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"b" + port + "\","
                    + "\"tool_input\":{\"command\":\"mvn spring-boot:run\",\"run_in_background\":true,\"description\":\"Start ShopFlow on port " + port + "\"},"
                    + "\"tool_response\":{\"backgroundTaskId\":\"bg" + port + "\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"PowerShell\",\"tool_use_id\":\"k1\","
                + "\"tool_input\":{\"command\":\"Stop-Process -Id 5772 -Force; Get-NetTCPConnection -LocalPort 8080\"},\"tool_response\":{\"stdout\":\"port 8080 free\"}}");
        stop("Root cause: the retry does not wait.");
        recorder.awaitRecorded();
        ActivityStore.Step answered = step(current(), "When the agent (Claude) answered: ");
        assertTrue(answered.title(), answered.title().endsWith(" \u00b7 1 background command still running"));
        assertTrue(answered.details().toString(), answered.details().stream().anyMatch(l -> l.contains("\"id\":\"bg8081\"")));
        assertFalse(answered.details().toString(), answered.details().stream().anyMatch(l -> l.contains("bg8080")));
    }

    /**
     * R-34 (REC-209 item 4): while a call runs, the live view gets its logpoint lines so far, at most once per 2
     * seconds; the recorded step at the call's end has them all.
     */
    public void testLogpointLinesWhileACallRuns() throws Exception {
        agentStartsDebugging("ShopFlowApplication");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"c1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/api/products?region=east\"}}");
        for (int i = 0; i < 50; i++) recorder.logpointHit("PricingService.java:34", null, 34, "PRICE COMPUTED P" + i);
        recorder.awaitRecorded();
        String title = "Shell: curl -s http://localhost:8080/api/products?region=east";
        assertFalse("nothing before 2 seconds", step(current(), title).details().stream().anyMatch(l -> l.startsWith(LogpointHits.HEADING)));
        Thread.sleep(2600);
        recorder.awaitRecorded();
        assertTrue(step(current(), title).details().toString(),
                step(current(), title).details().contains(LogpointHits.HEADING + " (50):"));
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"c1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8080/api/products?region=east\"},\"tool_response\":{\"stdout\":\"[]\"}}");
        recorder.awaitRecorded();
        assertTrue(step(current(), title).details().contains(LogpointHits.HEADING + " (50):"));
    }

    /** R-32 (REC-134): a call that waited for your permission says how long, from Claude Code's own run time of the call. */
    public void testPermissionWaitInsideACall() throws Exception {
        agentStartsDebugging("ShopFlowApplication");
        hook("{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"w1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8081/api/demo/ready\"}}");
        hook("{\"hook_event_name\":\"Notification\",\"notification_type\":\"permission_prompt\","
                + "\"message\":\"Claude needs your permission to use Bash\"}");
        Thread.sleep(1500);
        hook("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\",\"tool_name\":\"Bash\",\"tool_use_id\":\"w1\","
                + "\"tool_input\":{\"command\":\"curl -s http://localhost:8081/api/demo/ready\"},"
                + "\"tool_response\":{\"stdout\":\"READY\"},\"duration_ms\":20}");
        recorder.awaitRecorded();

        List<String> details = step(current(), "Shell: curl -s http://localhost:8081/api/demo/ready").details();
        assertTrue(details.toString(), details.stream().anyMatch(l -> l.startsWith("Waited for your permission: ")));
        assertTrue(details.toString(), details.stream().anyMatch(l -> l.startsWith(Steps.PERMISSION_WAIT)));
    }
}
