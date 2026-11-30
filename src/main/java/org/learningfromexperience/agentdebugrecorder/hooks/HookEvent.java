package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * One agent hook event, as far as the recorder uses it. Every field may be missing: unknown or absent fields are
 * tolerated, so a change in the agent's payload costs detail, never the recording.
 *
 * @param event        the hook event name, for example {@code PostToolUse}; empty when missing
 * @param sessionId    the agent's session ID
 * @param cwd          the agent's working folder, used to find the IntelliJ project
 * @param toolName     for tool events, the full tool name ({@code mcp__<server>__<tool>})
 * @param toolUseId    for tool events, the ID that pairs a call's start and end
 * @param toolInput    for tool events, the arguments (empty when missing)
 * @param toolResponse for {@code PostToolUse}, the tool's result as parsed JSON
 * @param prompt       for {@code UserPromptSubmit}, the prompt the user typed
 */
public record HookEvent(@NotNull String event, @Nullable String sessionId, @Nullable String cwd,
                        @Nullable String toolName, @Nullable String toolUseId, @NotNull Map<String, Object> toolInput,
                        @Nullable Object toolResponse, @Nullable String prompt) {
}
