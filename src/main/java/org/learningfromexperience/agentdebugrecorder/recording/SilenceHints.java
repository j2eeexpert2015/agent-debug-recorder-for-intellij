package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeHookSettings;

import java.time.Instant;

/**
 * When the recorder says, once, why nothing (or little) is being recorded (setup review, point 3; Ayan, 5 Dec 13:49:
 * calm, professional wording, an information balloon, never an alarm). Only from what the recorder already sees; nothing
 * extra is read. Each hint at most once per IntelliJ start and project.
 *
 * <ul>
 *   <li><b>Nothing from Claude Code:</b> the project is set up, a debug session starts, and no hook event has arrived
 *       since IntelliJ started. Typical cause: Claude Code started in another folder (its parent, say), so the
 *       project's hooks aren't loaded.</li>
 *   <li><b>No debugger calls:</b> a recording is open (its prompt arrived), a debug session started during it, and the
 *       agent's answer came without any call of an MCP server recorded. Typical cause: IntelliJ's MCP server is listed
 *       in Claude Code under another name than the one in the setup, so the tool hooks don't match its calls.</li>
 * </ul>
 */
public final class SilenceHints {

    private SilenceHints() {
    }

    /** The "nothing from Claude Code" hint is due. */
    public static boolean nothingFromAgent(boolean recordingOn, ClaudeHookSettings.State setup, @Nullable Instant lastHook,
                                           boolean alreadyShown) {
        return recordingOn && !alreadyShown && lastHook == null && setup == ClaudeHookSettings.State.CONFIGURED;
    }

    /** The "no debugger calls" hint is due. */
    public static boolean noDebuggerCalls(boolean sessionStartedDuringRecording, boolean sawServerCall, boolean alreadyShown) {
        return sessionStartedDuringRecording && !sawServerCall && !alreadyShown;
    }

    /** A call of an MCP server ({@code mcp__<server>__<tool>}), as opposed to the agent's own tools (Bash, Read, ...). */
    public static boolean serverCall(ToolName name) {
        return name.server() != null && !name.server().isBlank();
    }
}
