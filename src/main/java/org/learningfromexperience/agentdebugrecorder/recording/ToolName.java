package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An agent's tool name split into MCP server and tool: {@code mcp__idea__xdebug_resume} is server {@code idea}, tool
 * {@code xdebug_resume}. A name without the {@code mcp__<server>__} prefix has no server.
 *
 * @param server the MCP server's name as the agent knows it, or null
 * @param tool   the tool's own name
 */
public record ToolName(@Nullable String server, @NotNull String tool) {

    private static final String MCP_PREFIX = "mcp__";
    private static final String SEPARATOR = "__";

    public static @NotNull ToolName of(@Nullable String fullName) {
        if (fullName == null || fullName.isBlank()) return new ToolName(null, "unknown tool");
        if (fullName.startsWith(MCP_PREFIX)) {
            String rest = fullName.substring(MCP_PREFIX.length());
            int separator = rest.indexOf(SEPARATOR);
            if (separator > 0 && separator + SEPARATOR.length() < rest.length())
                return new ToolName(rest.substring(0, separator), rest.substring(separator + SEPARATOR.length()));
        }
        return new ToolName(null, fullName);
    }
}
