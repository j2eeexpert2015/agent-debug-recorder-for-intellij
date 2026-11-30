package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;

/**
 * The Claude Code hook settings that send events to this IDE: HTTP hooks (no process is started per call) posting to
 * the recorder's loopback address with its token. Tool hooks match only MCP tools ({@code mcp__.*}), never Read, Bash
 * and the like. The user pastes this into {@code .claude/settings.json} himself; the plugin never edits that file.
 */
public final class HookConfig {

    /** Seconds Claude Code waits for the recorder; it answers at once, so this only matters if the IDE hangs. */
    static final int TIMEOUT_SECONDS = 2;
    static final String MCP_TOOLS = "mcp__.*";

    private HookConfig() {
    }

    public static @NotNull String claudeCode(int port, @NotNull String token) {
        String hook = "{ \"type\": \"http\", \"url\": \"http://127.0.0.1:" + port + HookServer.PATH + "\", "
                + "\"headers\": { \"" + HookServer.TOKEN_HEADER_DISPLAY + "\": \"" + token + "\" }, "
                + "\"timeout\": " + TIMEOUT_SECONDS + " }";
        return "{\n"
                + "  \"hooks\": {\n"
                + "    \"UserPromptSubmit\": [ { \"hooks\": [ " + hook + " ] } ],\n"
                + "    \"PreToolUse\": [ { \"matcher\": \"" + MCP_TOOLS + "\", \"hooks\": [ " + hook + " ] } ],\n"
                + "    \"PostToolUse\": [ { \"matcher\": \"" + MCP_TOOLS + "\", \"hooks\": [ " + hook + " ] } ],\n"
                + "    \"PostToolUseFailure\": [ { \"matcher\": \"" + MCP_TOOLS + "\", \"hooks\": [ " + hook + " ] } ],\n"
                + "    \"Stop\": [ { \"hooks\": [ " + hook + " ] } ]\n"
                + "  }\n"
                + "}\n";
    }
}
