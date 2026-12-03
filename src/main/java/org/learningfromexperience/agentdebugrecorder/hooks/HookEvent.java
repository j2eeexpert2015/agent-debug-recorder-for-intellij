package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * One agent hook event, as far as the recorder uses it (fields as Claude Code sent them in Test B, 30 Nov and 1 Dec
 * 2026: {@code docs/design/research/claude-code-hook-payloads.md}). Every field may be missing: unknown or absent fields are
 * tolerated, so a change in the agent's payload costs detail, never the recording. The OS user paths Claude Code also
 * sends ({@code transcript_path}, {@code scratchpad_dir}) are not kept.
 *
 * @param event         the hook event name, for example {@code PostToolUse}; empty when missing
 * @param sessionId     the agent's session ID
 * @param promptId      the ID of the prompt the event belongs to (missing before the first prompt)
 * @param cwd           the agent's working folder, used to find the IntelliJ project
 * @param toolName      for tool events, the full tool name ({@code mcp__<server>__<tool>})
 * @param toolUseId     for tool events, the ID that pairs a call's start and end
 * @param toolInput     for tool events, the arguments (empty when missing)
 * @param toolResponse  for {@code PostToolUse}, the tool's result as parsed JSON
 * @param prompt        for {@code UserPromptSubmit}, the prompt the user typed
 * @param error         for {@code PostToolUseFailure}, why the call failed
 * @param interrupted   for {@code PostToolUseFailure}, true when the user interrupted the call
 * @param durationMs    for {@code PostToolUse} and {@code PostToolUseFailure}, how long the call took, or -1
 * @param lastMessage   for {@code Stop}, the agent's final message of the turn (its conclusion)
 * @param effort        the effort level the agent reported ({@code effort.level}), or null
 * @param reason        for {@code SessionEnd}, why the session ended ({@code clear}, {@code resume}, {@code logout},
 *                      {@code prompt_input_exit}, {@code other})
 * @param errorDetails  for {@code StopFailure}, more about the API error, or null
 * @param notificationType for {@code Notification}, which one ({@code permission_prompt}, {@code idle_prompt}, ...)
 * @param message       for {@code Notification}, the notification's text
 */
public record HookEvent(@NotNull String event, @Nullable String sessionId, @Nullable String promptId,
                        @Nullable String cwd, @Nullable String toolName, @Nullable String toolUseId,
                        @NotNull Map<String, Object> toolInput, @Nullable Object toolResponse, @Nullable String prompt,
                        @Nullable String error, boolean interrupted, long durationMs, @Nullable String lastMessage,
                        @Nullable String effort, @Nullable String reason, @Nullable String errorDetails,
                        @Nullable String notificationType, @Nullable String message) {
}
