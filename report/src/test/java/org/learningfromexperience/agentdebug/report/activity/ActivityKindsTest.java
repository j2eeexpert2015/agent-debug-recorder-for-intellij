package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.ReportFormat;

/**
 * JUnit 5 unit tests for {@link ActivityKinds} (AK-U1, REC-115): the kind, title and label of each step of an IntelliJ
 * recording. Steps are shaped like the IntelliJ plugin writes them.
 *
 * @author Ayan Dutta
 */
class ActivityKindsTest {

    private static final String HOOK = "Source: agent hook, reported by the agent";
    private static final String OBSERVED = "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder";

    private static ActivityStore.Step step(String kind, String title, List<String> reader, String... tech) {
        List<String> details = new ArrayList<>(reader);
        details.add(ReportFormat.TECHNICAL_DETAILS);
        details.addAll(List.of(tech));
        return new ActivityStore.Step(kind, title, "OK", details, 1000, "2026-12-05T00:00:01Z", "2026-12-05T00:00:02Z");
    }

    private static ActivityStore.Investigation inv(String mode, String client) {
        return new ActivityStore.Investigation("inv-ak", mode, client, "Why?", true, "2026-12-05T00:00:00Z", List.of(), 0,
                null, null, List.of(), null, null, ActivityStore.PROGRAM_RUNNING, null, "2026-12-05T00:00:02Z", null, null, null, null);
    }

    private static String[] all(ActivityStore.Step s) {
        String k = ActivityKinds.kind(s);
        return new String[] {k, ActivityKinds.title(s, "Agent (Claude)"), ActivityKinds.label(k, s)};
    }

    @Test @DisplayName("AK-U1 REC-115: each step's kind, a title that names its source, and a label; only IntelliJ recordings")
    void akU1() {
        assertTrue(ActivityKinds.applies(inv("RECORDED", "Claude Code (hooks)")));
        assertFalse(ActivityKinds.applies(inv("NORMAL", "Claude Code")), "Eclipse recordings keep their look");
        assertEquals("Agent (Claude)", ActivityKinds.agent(inv("RECORDED", "Claude Code (hooks)")));
        assertEquals("Agent", ActivityKinds.agent(inv("RECORDED", "copilot")), "never a name that wasn't recorded");

        assertEquals(List.of("cmd", "Agent (Claude) ran: mvn -q test", "command"),
                List.of(all(step("OTHER", "PowerShell: mvn -q test", List.of(), "Tool: PowerShell", HOOK))));
        assertEquals(List.of("cmd", "Agent (Claude) ran: curl -s http://localhost:8080/", "command"),
                List.of(all(step("OTHER", "Shell: curl -s http://localhost:8080/", List.of(), "Tool: Bash", HOOK))));
        assertEquals(List.of("cmd", "Agent (Claude) ran a command", "command"),
                List.of(all(step("OTHER", "PowerShell command", List.of(), "Tool: PowerShell", HOOK))));
        assertEquals(List.of("rd", "Agent (Claude) read: OrderService.java", "code"),
                List.of(all(step("OTHER", "Read OrderService.java", List.of(), "Tool: Read", HOOK))));
        assertEquals(List.of("rd", "Agent (Claude) searched: discount in *.java", "code"),
                List.of(all(step("OTHER", "Search for discount in *.java", List.of(), "Tool: Grep", HOOK))));
        assertEquals(List.of("rd", "Agent (Claude) found files: **/*Service.java", "code"),
                List.of(all(step("OTHER", "Find files **/*Service.java", List.of(), "Tool: Glob", HOOK))));

        assertEquals(List.of("bp", "Set breakpoint: OrderService.java, line 15", "● breakpoint"),
                List.of(all(step("BREAKPOINT", "Set breakpoint: OrderService.java, line 15", List.of(), "Tool: xdebug_set_breakpoint"))));
        assertEquals(List.of("lp", "Set logpoint: OrderService.java, line 15 (doesn't pause)", "○ logpoint"),
                List.of(all(step("BREAKPOINT", "Set breakpoint: OrderService.java, line 15",
                        List.of("  suspendPolicy: NONE"), "Tool: xdebug_set_breakpoint"))));
        assertEquals("lp", ActivityKinds.kind(step("BREAKPOINT", "Set breakpoint: OrderService.java, line 15",
                List.of("  logExpression: \"qty=\" + qty"), "Tool: xdebug_set_breakpoint")), "a log message without a pause");
        assertEquals(List.of("bpx", "Removed breakpoint: OrderService.java, line 15", "● removed"),
                List.of(all(step("BREAKPOINT", "Removed breakpoint: OrderService.java, line 15", List.of(), "Tool: xdebug_remove_breakpoint"))));
        assertEquals("dbg", ActivityKinds.kind(step("OTHER", "Listed breakpoints", List.of(), "Tool: xdebug_list_breakpoints")));

        // Breakpoints you set by hand in IntelliJ, as the plugin observes them.
        assertEquals("bp", ActivityKinds.kind(step("BREAKPOINT", "Breakpoint added: OrderService.java:15", List.of(), OBSERVED)));
        assertEquals("lp", ActivityKinds.kind(step("BREAKPOINT", "Breakpoint added: OrderService.java:15 (doesn't pause)", List.of(), OBSERVED)));
        assertEquals("bpx", ActivityKinds.kind(step("BREAKPOINT", "Breakpoint removed: OrderService.java:15", List.of(), OBSERVED)));

        assertEquals(List.of("dbg", "Stepped over", "debugger"),
                List.of(all(step("STEP", "Stepped over", List.of(), "Tool: xdebug_step_over"))));
        assertEquals(List.of("dbg", "Opened OrderService.java", "IntelliJ tool"),
                List.of(all(step("OTHER", "Opened OrderService.java", List.of(), "Tool: open_file_in_editor"))));
        assertEquals(List.of("ob", "IntelliJ: Program ended: App", "IntelliJ"),
                List.of(all(step("STOP", "Program ended: App", List.of("Session: App"), OBSERVED))));
        assertEquals("IntelliJ IDEA started the debug session",
                ActivityKinds.title(step("OTHER", "IntelliJ IDEA started the debug session", List.of(), OBSERVED), "Agent (Claude)"),
                "no second \"IntelliJ\"");

        assertEquals("", ActivityKinds.kind(step("OTHER", "Agent (Claude): answer, waiting for you", List.of(),
                "Message: from agent (Claude), answer, waiting for you", HOOK)), "messages keep their look");
        assertEquals("", ActivityKinds.kind(step("OTHER", "When the agent (Claude) answered: program ended", List.of(), OBSERVED)));
        assertEquals("", ActivityKinds.kind(step("OTHER", "Recording stopped", List.of(), "Source: Agent Debug Recorder")),
                "the recorder's own notes keep their look");
    }

    @Test
    @DisplayName("AK-OWN (REC-241): the run configuration the agent writes for itself and deletes again is not a code change; any other run configuration is")
    void theAgentsOwnRunConfiguration() {
        assertEquals("dbg", ActivityKinds.kind(step("OTHER", "Write agent-debug-tests.run.xml", List.of(), "Tool: Write", HOOK)));
        assertEquals("cmd", ActivityKinds.kind(step("OTHER", "Shell: rm agent-debug-tests.run.xml", List.of(), "Tool: Bash",
                "Changed: agent-debug-tests.run.xml", HOOK)));
        assertEquals("ed", ActivityKinds.kind(step("OTHER", "Write Orders.run.xml", List.of(), "Tool: Write", HOOK)));
        assertEquals("ed", ActivityKinds.kind(step("OTHER", "Edit Order.java", List.of(), "Tool: Edit", HOOK)));
    }
}
