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
 * store shows and the report writer writes as HTML. Each test ends the investigation it opened (the light project,
 * and so the recorder, is shared between tests).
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

    private List<Path> reports() throws Exception {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.getFileName().toString().endsWith(".html")).toList();
        }
    }

    /** R-01: without a Java debugger, the method of a pause is read from the code, never from the frame text alone. */
    public void testDebuggerAndHookEventsBecomeOneInvestigationWithReport() throws Exception {
        VirtualFile file = myFixture.configureByText("OrderService.java", """
                package com.example.orders;
                public class OrderService {
                    int quote(int quantity) {
                        return quantity * 2;
                    }
                }
                """).getVirtualFile();

        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"prompt\":\"Why is the total wrong?\"}");
        recorder.sessionStarted("OrdersApplication");
        recorder.paused("OrdersApplication", file, 4, "frame text in a format nobody knows",
                "\"main\"@1 in group \"main\": RUNNING");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_control_session\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{\"action\":\"RESUME\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_control_session\","
                + "\"tool_use_id\":\"t1\",\"tool_input\":{\"action\":\"RESUME\"},\"tool_response\":\"resumed\"}");
        recorder.sessionStopped("OrdersApplication");
        recorder.finishByUser();
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = current();
        assertTrue(investigation.finished());
        assertEquals("Why is the total wrong?", investigation.request());
        ActivityStore.Step pause = investigation.steps().stream()
                .filter(s -> s.title().startsWith("Paused at")).findFirst().orElseThrow();
        assertEquals("Paused at OrderService.quote:4", pause.title());
        assertTrue(pause.details().contains("Thread: main"));
        assertTrue(pause.details().contains("Frames: com.example.orders.OrderService.quote:4"));
        assertTrue(pause.details().contains(
                "Method: quote, from the source code at line 4 (not a Java debug session, so the running program is not asked)"));
        assertTrue(investigation.steps().stream().anyMatch(s -> s.title().equals("Resume the program")));
        assertEquals(1, reports().size());
        assertFalse("capture is off by default", Files.exists(folder.resolve("capture")));
    }

    /** R-02: Test B of 1 Dec 2026, replayed: conclusion, FINISHED, order, kinds, error text and effort. */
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
        assertEquals("FINISHED", investigation.outcome());
        assertNotNull(conclusion);
        assertEquals(conclusion.strip(), investigation.conclusion());
        assertEquals("medium", investigation.effort());

        List<String> agentCalls = investigation.steps().stream()
                .filter(s -> !s.title().startsWith("Breakpoints at start") && !s.title().startsWith("Debug session")
                        && !s.title().startsWith("Program ended"))
                .map(ActivityStore.Step::title).toList();
        assertEquals("List run configurations", agentCalls.get(0));
        assertTrue(agentCalls.get(1), agentCalls.get(1).startsWith("Set breakpoint BatchPricingService.java:12"));
        assertEquals("Start debugging BatchDiscountApp", agentCalls.get(2));
        assertEquals("Wait for the program to pause", agentCalls.get(3));
        assertEquals("Wait for the program to pause", agentCalls.get(4));
        assertTrue(agentCalls.get(5), agentCalls.get(5).startsWith("Evaluate "));
        assertEquals("Stop the debug session", agentCalls.get(6));
        assertEquals("Remove the agent's breakpoints", agentCalls.get(7));

        ActivityStore.Step failed = investigation.steps().stream()
                .filter(s -> s.title().equals("Wait for the program to pause")).findFirst().orElseThrow();
        assertEquals("FAILED", failed.status());
        assertTrue(failed.details().stream().anyMatch(d -> d.startsWith("Error: Unable to determine the target project")));
        ActivityStore.Step start = investigation.steps().stream()
                .filter(s -> s.title().equals("Start debugging BatchDiscountApp")).findFirst().orElseThrow();
        assertEquals("LAUNCH", start.kind());
        assertEquals(34783, start.durationMs());
        assertEquals("OTHER", investigation.steps().stream()
                .filter(s -> s.title().equals("List run configurations")).findFirst().orElseThrow().kind());
        assertTrue(investigation.steps().stream().noneMatch(ActivityStore.Step::running));

        assertEquals(1, reports().size());
        try (Stream<Path> files = Files.list(folder.resolve("capture"))) {
            assertEquals(1, files.count());
        }
    }

    /** R-03: a conversation in which nothing was debugged writes no report, and the live view says so. */
    public void testNoReportWithoutDebugging() throws Exception {
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"prompt\":\"What does this project do?\"}");
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__read_file\",\"tool_use_id\":\"r1\","
                + "\"tool_input\":{\"filePath\":\"README.md\"}}");
        hook("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__read_file\",\"tool_use_id\":\"r1\","
                + "\"tool_input\":{\"filePath\":\"README.md\"},\"tool_response\":\"# Demo\"}");
        hook("{\"hook_event_name\":\"Stop\",\"last_assistant_message\":\"It is a demo.\"}");
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = current();
        assertEquals("FINISHED", investigation.outcome());
        assertTrue(investigation.conclusion(), investigation.conclusion().endsWith(RecorderService.NOT_DEBUGGED));
        assertTrue(reports().isEmpty());
    }

    /** R-04: the same breakpoint change reported twice is one step. */
    public void testRepeatedBreakpointChangeIsOneStep() throws Exception {
        recorder.startByUser();
        recorder.breakpoint("changed", "BatchPricingService.java:12 if tier == null");
        recorder.breakpoint("changed", "BatchPricingService.java:12 if tier == null");
        recorder.finishByUser();
        recorder.awaitRecorded();

        assertEquals(1, current().steps().stream().filter(s -> s.title().startsWith("Breakpoint changed")).count());
        assertEquals("started by you: reported", 1, reports().size());
    }

    /** R-05: a quiet period ends the recording; a call with no reply is closed first, as "outcome unknown". */
    public void testQuietPeriodEndsTheRecording() throws Exception {
        hook("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_evaluate_expression\","
                + "\"tool_use_id\":\"e1\",\"tool_input\":{\"expression\":\"total\"}}");
        recorder.awaitRecorded();
        Instant later = Instant.now().plus(RecordingLimits.NO_REPLY).plusSeconds(1);
        recorder.checkQuietAt(later);

        ActivityStore.Investigation investigation = current();
        assertEquals("ENDED_WITHOUT_FINISH", investigation.outcome());
        assertTrue(investigation.conclusion(), investigation.conclusion().contains("5 minutes"));
        ActivityStore.Step call = investigation.steps().stream()
                .filter(s -> s.title().equals("Evaluate total")).findFirst().orElseThrow();
        assertEquals("INFO", call.status());
        assertTrue(call.details().get(0).contains("outcome is unknown"));
    }

    /** R-06: after Finish, the rest of the agent's turn opens no new report; a new prompt does. */
    public void testFinishHoldsTheRestOfTheTurn() throws Exception {
        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"prompt_id\":\"p1\",\"prompt\":\"Debug it\"}");
        hook("{\"hook_event_name\":\"PreToolUse\",\"prompt_id\":\"p1\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\","
                + "\"tool_use_id\":\"b1\",\"tool_input\":{}}");
        recorder.finishByUser();
        hook("{\"hook_event_name\":\"PostToolUse\",\"prompt_id\":\"p1\",\"tool_name\":\"mcp__idea__xdebug_set_breakpoint\","
                + "\"tool_use_id\":\"b1\",\"tool_input\":{},\"tool_response\":\"ok\"}");
        recorder.awaitRecorded();
        ActivityStore.Investigation finished = current();
        assertTrue(finished.finished());
        assertEquals("Debug it", finished.request());

        hook("{\"hook_event_name\":\"UserPromptSubmit\",\"prompt_id\":\"p2\",\"prompt\":\"Try again\"}");
        recorder.awaitRecorded();
        ActivityStore.Investigation next = current();
        assertEquals("Try again", next.request());
        assertFalse(next.finished());
        recorder.finishByUser();
        recorder.awaitRecorded();
    }

    /** R-07: in a Java session the method comes from the running program (JVM), and the step says so. */
    public void testMethodFromTheRunningProgram() throws Exception {
        recorder.startByUser();
        recorder.sessionStarted("BatchDiscountApp");
        recorder.jvmWatched("BatchDiscountApp");
        recorder.jvmPaused("BatchDiscountApp", "org.example.batch.BatchPricingService", "lambda$price$0", 12);
        recorder.paused("BatchDiscountApp", null, 12, "text in an unknown format", "main");
        recorder.awaitRecorded();

        ActivityStore.Step pause = current().steps().stream()
                .filter(s -> s.title().startsWith("Paused at")).findFirst().orElseThrow();
        assertEquals("Paused at BatchPricingService.price:12", pause.title());
        assertTrue(pause.details().contains("Frames: org.example.batch.BatchPricingService.price:12"));
        assertTrue(pause.details().contains("Method: a lambda in price, from the running program (JVM)"));
        assertTrue(pause.details().contains("Frame text: text in an unknown format"));
        recorder.sessionStopped("BatchDiscountApp");
        recorder.finishByUser();
        recorder.awaitRecorded();
    }

    /** R-08: when the JVM's report comes just after the platform's pause, the pause waits for it. */
    public void testPauseWaitsBrieflyForTheJvm() throws Exception {
        recorder.startByUser();
        recorder.sessionStarted("App");
        recorder.jvmWatched("App");
        recorder.paused("App", null, 7, null, "main");
        recorder.jvmPaused("App", "demo.Outer$Inner", "<init>", 7);
        Thread.sleep(RecorderService.JVM_WAIT_MS + 500);
        recorder.awaitRecorded();

        ActivityStore.Step pause = current().steps().stream()
                .filter(s -> s.title().startsWith("Paused at")).findFirst().orElseThrow();
        assertEquals("Paused at Inner.init:7", pause.title());
        assertTrue(pause.details().contains("Method: the constructor, from the running program (JVM)"));
        recorder.sessionStopped("App");
        recorder.finishByUser();
        recorder.awaitRecorded();
    }

    /** R-09: nothing names the method: the step says why, instead of a bare "unknown". */
    public void testMethodNotFoundSaysWhy() throws Exception {
        recorder.startByUser();
        recorder.paused("App", null, 3, null, "main");
        recorder.awaitRecorded();

        ActivityStore.Step pause = current().steps().stream()
                .filter(s -> s.title().startsWith("Paused at")).findFirst().orElseThrow();
        assertEquals("Paused at an unknown file:3 (method not found)", pause.title());
        assertTrue(pause.details().stream().anyMatch(d -> d.startsWith("Method: not found (not a Java debug session")));
        recorder.finishByUser();
        recorder.awaitRecorded();
    }
}
