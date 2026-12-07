package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.ReportFormat;

/**
 * JUnit 5 unit tests for the report side of the recorder findings from the IntelliJ course runs (Ayan, 6 Dec 2026;
 * project doc {@code claude/recorder-findings-from-course-runs.md}): code changes as their own kind (REC-111), an
 * answer while a background task runs (REC-132), router or direct mode (REC-133), the wait for your permission
 * (REC-134) and refused calls by cause (REC-135). Steps are shaped like the IntelliJ plugin writes them.
 *
 * @author Ayan Dutta
 */
class CourseRunFindingsTest {

    private static final String HOOK = "Source: agent hook, reported by the agent";
    private static final String OBSERVED = "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder";

    private static ActivityStore.Step step(String status, String title, String start, String end, List<String> reader,
                                           String... tech) {
        List<String> details = new ArrayList<>(reader);
        details.add(ReportFormat.TECHNICAL_DETAILS);
        details.addAll(List.of(tech));
        return new ActivityStore.Step("OTHER", title, status, details, 1000, start, end);
    }

    private static ActivityStore.Step call(String status, String title, String... tech) {
        return step(status, title, "2026-12-06T12:00:00Z", "2026-12-06T12:00:01Z", List.of(), tech);
    }

    @Test @DisplayName("CF-01 REC-111: Claude Code's and IntelliJ's editing tools, and a command that changed files, are code changes")
    void editsAreCodeChanges() {
        ActivityStore.Step edit = call("OK", "Edit OrderRepository.java", "Tool: Edit", "Agent: Claude Code", HOOK);
        assertEquals(ActivityKinds.EDIT, ActivityKinds.kind(edit));
        assertEquals("code change", ActivityKinds.label(ActivityKinds.EDIT, edit));
        assertEquals("Agent (Claude) changed code: Edit OrderRepository.java", ActivityKinds.title(edit, "Agent (Claude)"));
        ActivityStore.Step replace = call("OK", "Change Order.java", "Tool: replace_text_in_file", "Server: idea", HOOK);
        assertEquals(ActivityKinds.EDIT, ActivityKinds.kind(replace));
        ActivityStore.Step sed = call("OK", "Shell: sed -i 's/At(/AtDesc(/' OrderRepository.java", "Tool: Bash",
                "Changed: OrderHistoryService.java", "Agent: Claude Code", HOOK);
        assertEquals(ActivityKinds.EDIT, ActivityKinds.kind(sed));
        assertEquals("Agent (Claude) changed OrderHistoryService.java with a command: sed -i 's/At(/AtDesc(/' OrderRepository.java",
                ActivityKinds.title(sed, "Agent (Claude)"));
        assertEquals(ActivityKinds.COMMAND, ActivityKinds.kind(call("OK", "Shell: git status", "Tool: Bash", HOOK)),
                "a command without the note stays a command");
    }

    @Test @DisplayName("CF-02 REC-132: an answer while the agent's background task runs is not the end of the debugging")
    void interimAnswerIsNotTheFirstAnswer() {
        List<ActivityStore.Step> steps = List.of(
                call("OK", "Monitor: until grep -q BUILD log", "Tool: Monitor", HOOK),
                step("INFO", "Agent (Claude): Nothing has hit the breakpoint yet.", "2026-12-06T12:06:19Z", "2026-12-06T12:06:19Z",
                        List.of("Nothing has hit the breakpoint yet."),
                        "Message: from agent (Claude), update, its background task is still running"),
                step("INFO", "When the agent (Claude) paused for its background task: program running", "2026-12-06T12:06:19Z",
                        "2026-12-06T12:06:19Z", List.of(), OBSERVED),
                step("INFO", "Background task completed: Monitor stream ended", "2026-12-06T12:07:11Z", "2026-12-06T12:07:11Z",
                        List.of("Sent by the agent (Claude), not typed by you.")),
                step("INFO", "When the agent (Claude) answered: program ended", "2026-12-06T12:13:00Z", "2026-12-06T12:13:00Z",
                        List.of(), OBSERVED));
        assertEquals(4, ActivityPage.firstAnswer(steps));
        assertEquals(2, ActivityPage.firstAnswer(steps.subList(0, 3)), "no answer yet: the last update counts");
        assertArrayEquals(new boolean[]{false, false, true, true, false}, ActivityPage.waitingForTask(steps));
        assertArrayEquals(new boolean[5], ActivityPage.waitingForYou(steps), "the agent's own wait is not yours");
    }

    @Test @DisplayName("CF-03 REC-133: router mode, direct mode or both, from the recorded calls to IntelliJ's server")
    void mcpMode() {
        ActivityStore.Step router = call("OK", "Check the debugger status", "Tool: xdebug_get_debugger_status",
                "Called through: execute_tool (IntelliJ IDEA's router mode)", "Server: idea", HOOK);
        ActivityStore.Step direct = call("OK", "List breakpoints", "Tool: xdebug_list_breakpoints", "Server: idea", HOOK);
        ActivityStore.Step shell = call("OK", "Shell: ls", "Tool: Bash", HOOK);
        ActivityPage.McpMode r = ActivityPage.mcpMode(List.of(shell, router, router));
        assertEquals("router mode", r.mode());
        assertEquals(2, r.firstStep());
        assertEquals("IntelliJ MCP: router mode, from the agent's calls (first at step 2): 2 calls through execute_tool (router), 0 direct",
                r.line());
        assertEquals("direct mode", ActivityPage.mcpMode(List.of(direct)).mode());
        assertEquals("router and direct mode", ActivityPage.mcpMode(List.of(direct, router)).mode());
        assertNull(ActivityPage.mcpMode(List.of(shell)), "no call to the server: no mode");
    }

    @Test @DisplayName("CF-04 REC-134: a call's measured wait for your permission is left out of the debugging time")
    void permissionWait() {
        List<ActivityStore.Step> steps = List.of(
                call("OK", "Shell: curl -s http://localhost:8081/api/demo/ready", "Tool: Bash", "PermissionWaitMs: 72000", HOOK),
                call("OK", "Shell: ls", "Tool: Bash", HOOK));
        assertEquals(72000, ActivityPage.permissionWaitMs(steps));
        assertEquals(0, ActivityPage.permissionWaitMs(List.of(call("OK", "x", "PermissionWaitMs: abc"))));
    }

    @Test @DisplayName("CF-05 REC-135: refused calls grouped by cause, most frequent first")
    void refusalsByCause() {
        assertEquals("project not recognized", ActivityPage.refusalCause("Error: Unable to determine the target project for the current MCP tool call."));
        assertEquals("timed out", ActivityPage.refusalCause("Error: The operation timed out."));
        assertEquals("unknown tool", ActivityPage.refusalCause("Error: Tool '--help' not found. Available tools: analyze_calls"));
        assertEquals("wrong arguments", ActivityPage.refusalCause("Error: Parameter 'help' requires a value"));
        assertEquals("missing argument", ActivityPage.refusalCause("Error: Pass either configurationName or filePath + line."));
        // REC-143 (R1): the two refusals of 6 Dec that were "other"
        assertEquals("missing argument", ActivityPage.refusalCause(
                "Error: MCP tool call has been failed: No argument is passed for required parameter 'q'"));
        assertEquals("missing argument", ActivityPage.refusalCause(
                "Error: Provide filePath+line in location mode, or breakpointId in ID mode."));
        assertEquals("expression did not compile", ActivityPage.refusalCause("Error: Evaluation failed: Compilation failed: cannot find symbol"));
        assertEquals("no run configuration", ActivityPage.refusalCause("Error: No run configuration could be created from Foo.java:75."));
        assertEquals("command failed", ActivityPage.refusalCause("Error: Exit code 1 TIMEOUT"), "a shell timeout of its own words");
        assertEquals("other", ActivityPage.refusalCause(null));
        List<ActivityStore.Step> steps = List.of(
                step("FAILED", "List breakpoints", "2026-12-06T12:00:00Z", "2026-12-06T12:00:01Z",
                        List.of("Error: Unable to determine the target project"), "Tool: xdebug_list_breakpoints", HOOK),
                step("FAILED", "Check the debugger status", "2026-12-06T12:00:00Z", "2026-12-06T12:00:01Z",
                        List.of("Error: Unable to determine the target project"), "Tool: xdebug_get_debugger_status", HOOK),
                step("FAILED", "Wait for the program to pause", "2026-12-06T12:00:00Z", "2026-12-06T12:00:01Z",
                        List.of("Error: The operation timed out."), "Tool: xdebug_control_session", HOOK),
                call("OK", "Shell: ls", "Tool: Bash", HOOK));
        assertEquals("2 × project not recognized · 1 × timed out", ActivityPage.refusalSummary(steps));
        assertEquals("", ActivityPage.refusalSummary(List.of(call("OK", "Shell: ls", "Tool: Bash", HOOK))));
        assertTrue(ActivityPage.banner(new ActivityStore.Investigation("i1", "RECORDED", "Claude Code (hooks)", "Why?", true,
                "2026-12-06T12:00:00Z", steps, 0, "FINISHED", null, List.of(), null, "2026-12-06T12:01:00Z", null, null,
                null, null, null, null, null))
                .contains("title=\"Refused: 2 &#215; project not recognized &#183; 1 &#215; timed out\""),
                "the banner's tooltip, escaped as the page escapes text");
    }

    @Test @DisplayName("CF-06 fix3c: \"not suspended\" is its own cause; the mode and the refusals are in the model the drawn report and the live view use")
    void modelHasModeAndRefusals() {
        assertEquals("not paused yet", ActivityPage.refusalCause("Error: Session FunctionalPlaywrightTest is not suspended"));
        List<ActivityStore.Step> steps = List.of(
                call("OK", "Check the debugger status", "Tool: xdebug_get_debugger_status",
                        "Called through: execute_tool (IntelliJ IDEA's router mode)", "Server: idea", HOOK),
                step("FAILED", "List breakpoints", "2026-12-06T12:00:00Z", "2026-12-06T12:00:01Z",
                        List.of("Error: Unable to determine the target project"), "Tool: xdebug_list_breakpoints", "Server: idea", HOOK));
        String model = ActivityApp.model(new ActivityStore.Investigation("i1", "RECORDED", "Claude Code (hooks)", "Why?", true,
                "2026-12-06T12:00:00Z", steps, 0, "FINISHED", null, List.of(), null, "2026-12-06T12:01:00Z", null, null,
                null, null, null, null, null), 0, false, "demo");
        assertTrue(model.contains("\"mcpMode\":\"router and direct mode\""), model);   // one call each way
        assertTrue(model.contains("\"mcpFirstStep\":1") && model.contains("\"refusedCount\":1") && model.contains("\"refusedCauses\":"), model);
    }

    @Test @DisplayName("CF-07 REC-153 (P9): \"Cannot access file\" is \"file not found\"; each refused call has a meaning and the next step, in the model and the Markdown")
    void refusalsExplained() {
        assertEquals("file not found", ActivityPage.refusalCause("Error: Cannot access file C:\\work\\shop\\src\\test\\java\\ART.java"));
        assertEquals("command failed", ActivityPage.refusalCause("Error: Exit code 1"), "an earlier cause still wins");
        for (String cause : List.of("project not recognized", "command failed", "timed out", "unknown tool", "missing argument",
                "wrong arguments", "expression did not compile", "no run configuration", "not paused yet", "file not found", "other"))
            assertTrue(ActivityPage.refusalMeaning(cause).endsWith("."), cause);
        List<ActivityStore.Step> steps = List.of(
                step("FAILED", "Run CheckoutRollbackTest", "2026-12-07T09:00:00Z", "2026-12-07T09:00:01Z",
                        List.of("Error: Cannot access file C:\\work\\ART.java"), "Tool: execute_run_configuration", "Server: idea", HOOK),
                call("OK", "Build the project", "Tool: build_project", "Server: idea", HOOK));
        List<ActivityPage.Refusal> refusals = ActivityPage.refusals(steps);
        assertEquals(1, refusals.size());
        assertEquals(1, refusals.get(0).n());
        assertEquals("file not found", refusals.get(0).cause());
        assertEquals("Build the project", refusals.get(0).next());
        ActivityStore.Investigation inv = new ActivityStore.Investigation("i1", "RECORDED", "Claude Code (hooks)", "Why?", true,
                "2026-12-07T09:00:00Z", steps, 0, "FINISHED", null, List.of(), null, "2026-12-07T09:01:00Z", null, null,
                null, null, null, null, null);
        String model = ActivityApp.model(inv, 0, false, "demo");
        assertTrue(model.contains("\"refusals\":[{") && model.contains("\"cause\":\"file not found\""), model);
        String md = ActivityPage.markdown(inv, java.time.ZoneId.of("UTC"));
        assertTrue(md.contains("## Refused calls\n\n- Step 1, Run CheckoutRollbackTest: file not found. The file was not found;")
                && md.contains("Next: Build the project."), md);
    }
}
