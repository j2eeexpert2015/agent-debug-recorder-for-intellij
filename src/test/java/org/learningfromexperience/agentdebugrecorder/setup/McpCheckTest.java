package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Check Setup: the connection to IntelliJ IDEA's MCP server (REC-178): SET-33 and SET-34 in docs/testing/testing.md. */
class McpCheckTest {

    private static McpCheck.State state(String output, int exit) {
        return McpCheck.parse(output, exit).state();
    }

    @Test
    @DisplayName("SET-33: Claude Code's answer to claude mcp get, read by its words: connected, failed with the reason, sign-in, approval, tools not listed, no such server, no Claude Code")
    void readsTheAnswer() {
        assertEquals(McpCheck.State.CONNECTED, state("idea:\n  Scope: Local config\n  Status: ✔ Connected\n  Type: http\n", 0));
        McpCheck.Found failed = McpCheck.parse("idea:\n  Status: ✘ Failed to connect - ECONNREFUSED: Unable to connect\n", 0);
        assertEquals(McpCheck.State.FAILED, failed.state());
        assertEquals("ECONNREFUSED: Unable to connect", failed.detail());
        assertEquals("", McpCheck.parse("idea:\n  Status: ✗ Failed to connect\n", 0).detail(), "no reason given");
        assertEquals(McpCheck.State.NEEDS_AUTH, state("idea:\n  Status: ! Needs authentication\n", 0));
        assertEquals(McpCheck.State.PENDING, state("idea:\n  Status: ⏸ Pending approval (run `claude` to approve)\n", 0));
        assertEquals(McpCheck.State.TOOLS_FAILED, state("idea:\n  Status: ! Connected · tools fetch failed\n", 0));
        assertEquals(McpCheck.State.NOT_CONFIGURED, state("No MCP server found with name: idea\n", 1));
        assertEquals(McpCheck.State.NO_CLAUDE, state("'claude' is not recognized as an internal or external command,\n", 9009));
        assertEquals(McpCheck.State.NOT_READ, state("something else\n", 0));
    }

    @Test
    @DisplayName("SET-34: the line in Check Setup: connected is fine, unreachable or missing is a problem with the way out and its own verdict, not checked is information")
    void lineAndVerdict() {
        SetupCheck.Row ok = McpCheck.row(new McpCheck.Found(McpCheck.State.CONNECTED, ""), "idea");
        assertEquals(SetupCheck.Level.OK, ok.level());
        assertEquals("A new Claude Code session connects to IntelliJ IDEA's MCP server \"idea\"", ok.text(), "REC-184: says what was tested");
        SetupCheck.Row bad = McpCheck.row(new McpCheck.Found(McpCheck.State.FAILED, "ECONNREFUSED"), "idea");
        assertEquals(SetupCheck.Level.BAD, bad.level());
        assertTrue(bad.text().startsWith("Claude Code can't reach IntelliJ IDEA's MCP server \"idea\" (ECONNREFUSED): the agent gets none"));
        assertTrue(bad.text().endsWith("MCP Server page, and use Auto-Configure for Claude Code"));
        assertEquals(SetupCheck.Level.BAD, McpCheck.row(new McpCheck.Found(McpCheck.State.NOT_CONFIGURED, ""), "idea").level());
        assertEquals(SetupCheck.Level.INFO, McpCheck.row(new McpCheck.Found(McpCheck.State.NO_CLAUDE, ""), "idea").level());
        assertEquals(SetupCheck.Level.INFO, McpCheck.row(new McpCheck.Found(McpCheck.State.TIMED_OUT, ""), "idea").level());
        assertEquals(SetupCheck.Level.WARN, McpCheck.row(new McpCheck.Found(McpCheck.State.PENDING, ""), "idea").level());

        Instant now = Instant.parse("2026-12-08T10:00:00Z");
        SetupCheck.Result r = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, now, now, bad);
        assertEquals(SetupCheck.Level.BAD, r.level());
        assertEquals("The agent can't use IntelliJ IDEA's tools in this project", r.verdict());
        assertEquals(List.of("IntelliJ IDEA's tools", "Hooks", "Debugging skill", "Private token", "Last contact"),
                r.rows().stream().map(SetupCheck.Row::name).toList(), "the connection first");
        assertTrue(!r.update(), "Set Up can't fix it, so no Update button");
        SetupCheck.Result good = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, now, now, ok);
        assertEquals("Agent recording is set up for this project: nothing to do. Start Claude Code after IntelliJ IDEA has finished loading the project",
                good.verdict(), "REC-184");
    }
}
