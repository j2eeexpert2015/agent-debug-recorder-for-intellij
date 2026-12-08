package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.openapi.util.SystemInfo;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;

/**
 * B9 (Ayan 8 Dec 2026 00:19): Check Agent Recording Setup also says whether Claude Code reaches IntelliJ IDEA's MCP
 * server, the way the agent will in this project. Without that connection the agent has none of IntelliJ IDEA's tools,
 * which the hooks and the skill cannot show (a scripted run once failed at once with ECONNREFUSED when the IDE was
 * not running).
 *
 * <p>It runs {@code claude mcp get <server>} in the project folder, Claude Code's documented command that shows one
 * server with its status ("✔ Connected", "✘ Failed to connect - reason", "! Needs authentication", "⏸ Pending
 * approval"). Only that one server is checked, so the user's other servers are not started. The status is read by its
 * words, not by its symbols. Nothing is written. {@link #parse} is pure, so it is unit-tested.
 */
public final class McpCheck {

    /** How long Claude Code may take to answer: it connects to the server to tell its status. */
    static final int TIMEOUT_MS = 45_000;

    public enum State { CONNECTED, TOOLS_FAILED, NEEDS_AUTH, PENDING, FAILED, NOT_CONFIGURED, NO_CLAUDE, TIMED_OUT, NOT_READ }

    /** What was found, and the reason Claude Code gave after a failed connection (or ""). */
    public record Found(@NotNull State state, @NotNull String detail) {
    }

    private McpCheck() {
    }

    /** Runs Claude Code in the project folder. Off the UI thread; it waits for at most {@link #TIMEOUT_MS}. */
    public static @NotNull Found run(@NotNull Path root, @NotNull String server) {
        GeneralCommandLine command = SystemInfo.isWindows
                // claude may be claude.exe or the claude.cmd of an npm install: cmd finds either on the PATH
                ? new GeneralCommandLine("cmd.exe", "/c", "claude", "mcp", "get", server)
                : new GeneralCommandLine("claude", "mcp", "get", server);
        command.withWorkDirectory(root.toFile())
                .withCharset(StandardCharsets.UTF_8)
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE);
        try {
            ProcessOutput out = new CapturingProcessHandler(command).runProcess(TIMEOUT_MS, true);
            if (out.isTimeout()) return new Found(State.TIMED_OUT, "");
            return parse(out.getStdout() + "\n" + out.getStderr(), out.getExitCode());
        } catch (ExecutionException e) {
            return new Found(State.NO_CLAUDE, "");
        }
    }

    /** Claude Code's answer, by its words. */
    static @NotNull Found parse(@NotNull String output, int exitCode) {
        String all = output.toLowerCase(Locale.ROOT);
        if (all.contains("no mcp server found")) return new Found(State.NOT_CONFIGURED, "");
        if (exitCode == 9009 || all.contains("is not recognized as an internal or external command")
                || all.contains("command not found")) return new Found(State.NO_CLAUDE, "");
        for (String line : output.split("\\R")) {
            String t = line.strip();
            if (!t.regionMatches(true, 0, "Status:", 0, 7)) continue;
            return status(t.substring(7).strip());
        }
        return new Found(State.NOT_READ, "");
    }

    private static Found status(String status) {
        String s = status.toLowerCase(Locale.ROOT);
        int failed = s.indexOf("failed to connect");
        if (failed >= 0) {
            String reason = status.substring(failed + "failed to connect".length()).replaceFirst("^[\\s\\-–—:]+", "").strip();
            return new Found(State.FAILED, reason);
        }
        if (s.contains("needs authentication")) return new Found(State.NEEDS_AUTH, "");
        if (s.contains("pending approval")) return new Found(State.PENDING, "");
        if (s.contains("tools fetch failed")) return new Found(State.TOOLS_FAILED, "");
        if (s.contains("connected")) return new Found(State.CONNECTED, "");
        return new Found(State.NOT_READ, "");
    }

    /** The line of the check. */
    static @NotNull SetupCheck.Row row(@NotNull Found found, @NotNull String server) {
        String name = "IntelliJ IDEA's tools";
        String q = "\"" + server + "\"";
        String settings = "turn it on in IntelliJ IDEA's Settings, MCP Server page, and use Auto-Configure for Claude Code";
        return switch (found.state()) {
            case CONNECTED -> new SetupCheck.Row(SetupCheck.Level.OK, name, "A new Claude Code session connects to IntelliJ IDEA's MCP server " + q);   // REC-184: what was tested
            case TOOLS_FAILED -> new SetupCheck.Row(SetupCheck.Level.WARN, name,
                    "Claude Code reaches the MCP server " + q + " but could not list its tools: run claude mcp get " + server + " for the reason");
            case NEEDS_AUTH -> new SetupCheck.Row(SetupCheck.Level.WARN, name,
                    "The MCP server " + q + " asks Claude Code to sign in: run claude and open /mcp");
            case PENDING -> new SetupCheck.Row(SetupCheck.Level.WARN, name,
                    "Claude Code has not approved the MCP server " + q + " for this project yet: run claude here and approve it");
            case FAILED -> new SetupCheck.Row(SetupCheck.Level.BAD, name,
                    "Claude Code can't reach IntelliJ IDEA's MCP server " + q
                            + (found.detail().isEmpty() ? "" : " (" + found.detail() + ")")
                            + ": the agent gets none of IntelliJ IDEA's tools; " + settings);
            case NOT_CONFIGURED -> new SetupCheck.Row(SetupCheck.Level.BAD, name,
                    "Claude Code has no MCP server named " + q + " in this project: the agent gets none of IntelliJ IDEA's tools; " + settings);
            case NO_CLAUDE -> new SetupCheck.Row(SetupCheck.Level.INFO, name, "Claude Code was not found on the PATH: the connection was not checked");
            case TIMED_OUT -> new SetupCheck.Row(SetupCheck.Level.INFO, name,
                    "Claude Code did not answer within " + TIMEOUT_MS / 1000 + " seconds: the connection was not checked");
            case NOT_READ -> new SetupCheck.Row(SetupCheck.Level.INFO, name,
                    "Claude Code's answer could not be read: the connection was not checked (claude mcp get " + server + " shows it)");
        };
    }
}
