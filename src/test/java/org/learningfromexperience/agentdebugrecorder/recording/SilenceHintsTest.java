package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeHookSettings;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-69: when the recorder says why nothing (or little) was recorded ({@link SilenceHints}).
 *
 * @author Ayan Dutta
 */
class SilenceHintsTest {

    @Test
    @DisplayName("U-69 nothing from Claude Code: only with the setup in place, recording on, no hook since the start, once")
    void nothingFromAgent() {
        assertTrue(SilenceHints.nothingFromAgent(true, ClaudeHookSettings.State.CONFIGURED, null, false));
        assertFalse(SilenceHints.nothingFromAgent(true, ClaudeHookSettings.State.CONFIGURED, Instant.now(), false),
                "a hook arrived: Claude Code runs in the right folder");
        assertFalse(SilenceHints.nothingFromAgent(true, ClaudeHookSettings.State.NOT_CONFIGURED, null, false),
                "not set up: debugging by hand is not a problem");
        assertFalse(SilenceHints.nothingFromAgent(true, ClaudeHookSettings.State.NEEDS_UPDATE, null, false),
                "an outdated setup has its own notice");
        assertFalse(SilenceHints.nothingFromAgent(false, ClaudeHookSettings.State.CONFIGURED, null, false), "recording off");
        assertFalse(SilenceHints.nothingFromAgent(true, ClaudeHookSettings.State.CONFIGURED, null, true), "shown already");
    }

    @Test
    @DisplayName("U-69 no debugger calls: a session started during the recording and no call of an MCP server; the agent's own tools don't count")
    void noDebuggerCalls() {
        assertTrue(SilenceHints.noDebuggerCalls(true, false, false));
        assertFalse(SilenceHints.noDebuggerCalls(true, true, false), "the server's calls were recorded");
        assertFalse(SilenceHints.noDebuggerCalls(false, false, false), "no debug session in this recording");
        assertFalse(SilenceHints.noDebuggerCalls(true, false, true), "shown already");
        assertTrue(SilenceHints.serverCall(ToolName.of("mcp__idea__xdebug_resume")));
        assertTrue(SilenceHints.serverCall(ToolName.of("mcp__jetbrains__xdebug_resume")), "any server name");
        assertFalse(SilenceHints.serverCall(ToolName.of("Bash")));
        assertFalse(SilenceHints.serverCall(ToolName.of("PowerShell")));
        assertFalse(SilenceHints.serverCall(ToolName.of("Read")));
    }
}
