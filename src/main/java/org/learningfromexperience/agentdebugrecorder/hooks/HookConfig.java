package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.setup.StrictJson;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The Claude Code hook settings that send events to this IDE: HTTP hooks (no process is started per call) posting to
 * the recorder's loopback address with its token. Tool hooks match the tools of IntelliJ IDEA's own MCP server
 * (decided by Ayan, 1 Dec 2026) and Claude Code's own tools listed in {@link #AGENT_TOOLS}, never other MCP servers'
 * tools. Plain Java: unit-tested without an IDE.
 *
 * <p>Used by Set Up Agent Recording (Claude Code) (which merges these entries into the project's {@code .claude/settings.local.json})
 * and by Copy Agent Recording Hooks (Claude Code) (the manual fallback).
 */
public final class HookConfig {

    /** The name IntelliJ IDEA's MCP server usually has in Claude Code; the user can change it in the setup dialog. */
    public static final String DEFAULT_SERVER = "idea";
    /**
     * The hook events the recorder uses, in the order they are written. SessionEnd, StopFailure and Notification
     * (v0.3-16, docs/design/research/agent-lifecycle.md) tell the live view when the agent's session ends, its turn fails on
     * an API error, or it waits for the user. All accept HTTP hooks; SessionStart does not, so it is not used.
     */
    public static final List<String> EVENTS = List.of("UserPromptSubmit", "PreToolUse", "PostToolUse",
            "PostToolUseFailure", "Stop", "StopFailure", "Notification", "SessionEnd");
    /**
     * Claude Code's own tools the recorder records besides IntelliJ's (names as in Claude Code's tools reference): the
     * shell tools {@code Bash} (v0.3-33) and {@code PowerShell} (Windows), {@code Monitor} (a command in the background),
     * and the code-reading tools {@code Read}, {@code Grep}, {@code Glob} and {@code LSP} (REC-114, Ayan 5 Dec 2026: the
     * agent's readiness checks ran through PowerShell and the report showed only "Agent thinking"), and the editing
     * tools {@code Edit}, {@code Write}, {@code MultiEdit} and {@code NotebookEdit} (REC-111, Ayan 6 Dec 2026: the
     * capstone's fix was in the code but not in the report). Not web, subagent or bookkeeping tools.
     */
    // REC-179: Skill too, so the report can say whether the agent loaded the debugging skill
    public static final List<String> AGENT_TOOLS = List.of("Bash", "PowerShell", "Monitor", "Read", "Grep", "Glob", "LSP",
            "Edit", "Write", "MultiEdit", "NotebookEdit", "Skill");
    /** Only the notifications that say the agent waits for the user; Claude Code has many others. */
    public static final String NOTIFICATION_MATCHER = "permission_prompt|idle_prompt";
    private static final Set<String> TOOL_EVENTS = Set.of("PreToolUse", "PostToolUse", "PostToolUseFailure");
    /** Server names as Claude Code puts them in tool names; nothing that needs escaping in a matcher. */
    private static final Pattern SERVER_NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private HookConfig() {
    }

    public static boolean validServerName(@NotNull String name) {
        return SERVER_NAME.matcher(name).matches();
    }

    /**
     * The matcher for one MCP server's tools ({@code mcp__<server>__<tool>}) and Claude Code's own tools in
     * {@link #AGENT_TOOLS} (v0.3-33, Ayan 2 Dec 13:10: Claude's shell commands, like curl while the program waits at a
     * breakpoint, are part of the investigation; without them the live view showed minutes of "no activity"; REC-114:
     * PowerShell, Monitor and the code-reading tools too).
     */
    public static @NotNull String toolMatcher(@NotNull String server) {
        if (!validServerName(server)) throw new IllegalArgumentException("Invalid MCP server name");
        return "^(mcp__" + server + "__.*|" + String.join("|", AGENT_TOOLS) + ")$";
    }

    /** One hook handler: an HTTP POST to the receiver with the token header. */
    public static @NotNull Map<String, Object> handler(int port, @NotNull String token) {
        Map<String, Object> headers = new LinkedHashMap<>();
        headers.put(HookProtocol.TOKEN_HEADER, token);
        Map<String, Object> handler = new LinkedHashMap<>();
        handler.put("type", "http");
        handler.put("url", HookProtocol.url(port));
        handler.put("headers", headers);
        handler.put("timeout", BigDecimal.valueOf(HookProtocol.TIMEOUT_SECONDS));
        return handler;
    }

    /**
     * The recorder's own matcher group for each event: event name to group ({@code matcher} for tool events, and a
     * {@code hooks} list with the one handler). Ordered like {@link #EVENTS}.
     */
    public static @NotNull Map<String, Map<String, Object>> groups(int port, @NotNull String token, @NotNull String server) {
        String matcher = toolMatcher(server);
        Map<String, Map<String, Object>> groups = new LinkedHashMap<>();
        for (String event : EVENTS) {
            Map<String, Object> group = new LinkedHashMap<>();
            if (TOOL_EVENTS.contains(event)) group.put("matcher", matcher);
            else if (event.equals("Notification")) group.put("matcher", NOTIFICATION_MATCHER);
            List<Object> hooks = new ArrayList<>();
            hooks.add(handler(port, token));
            group.put("hooks", hooks);
            groups.put(event, group);
        }
        return groups;
    }

    /** The whole {@code {"hooks": …}} block, for the clipboard. */
    public static @NotNull String claudeCode(int port, @NotNull String token, @NotNull String server) {
        Map<String, Object> hooks = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> entry : groups(port, token, server).entrySet()) {
            List<Object> list = new ArrayList<>();
            list.add(entry.getValue());
            hooks.put(entry.getKey(), list);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("hooks", hooks);
        return StrictJson.write(root);
    }
}
