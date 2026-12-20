package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Check Agent Recording Setup (Claude Code) (REC-124, Ayan 6 Dec 2026 01:58-02:21; mockup check-agent-recording-setup):
 * what the project's setup is like, in four lines (five with the MCP server, B9) and one verdict, from what was read. Nothing is written. Pure, so it is
 * unit-tested; the reading is in {@link ClaudeSetupService#check}.
 */
public final class SetupCheck {

    public enum Level { OK, WARN, BAD, INFO }

    /** One line of the check: what was looked at and what it found. */
    public record Row(@NotNull Level level, @NotNull String name, @NotNull String text) {
    }

    /**
     * The verdict and the lines.
     *
     * @param level   the worst line (INFO counts as OK)
     * @param verdict one sentence for the top of the dialog
     * @param update  whether Set Up would change something worth changing (hooks or our unedited skill)
     */
    public record Result(@NotNull Level level, @NotNull String verdict, @NotNull List<Row> rows, boolean update) {
    }

    /** The skill as found: whether it is ours and, if ours and unedited, whether it is the current one. */
    public enum Skill { CURRENT, OLDER, EDITED, MISSING, NOT_WANTED, OTHER, UNREADABLE }

    private SetupCheck() {
    }

    /** What the skill file holds, against the text Set Up would write now. */
    public static @NotNull Skill skill(@Nullable String current, boolean readable, @NotNull String wanted) {
        if (!readable) return Skill.UNREADABLE;
        return switch (DebugSkill.found(current)) {
            case NONE -> Skill.MISSING;
            case OTHER -> Skill.OTHER;
            case OURS_EDITED -> Skill.EDITED;
            case OURS -> DebugSkill.configure(current, wanted).newText() == null ? Skill.CURRENT : Skill.OLDER;
        };
    }

    /**
     * The check.
     *
     * @param hooks       the settings file against the wanted hooks for this IntelliJ's port and token
     * @param port        this IntelliJ's receiver port
     * @param portChanged whether the receiver had to take a new port at this start
     * @param skill       the debugging skill
     * @param exclude     {@code .git/info/exclude}
     * @param tracked     whether git tracks the settings file
     * @param lastHook    the last hook event from this project since IntelliJ started, or null
     * @param now         the time of the check
     */
    public static @NotNull Result evaluate(@NotNull ClaudeHookSettings.State hooks, int port, boolean portChanged,
                                           @NotNull Skill skill, @NotNull GitExclude.Exclude exclude,
                                           @NotNull GitExclude.Tracked tracked, @Nullable Instant lastHook,
                                           @NotNull Instant now) {
        return evaluate(hooks, port, portChanged, skill, exclude, tracked, lastHook, now, null);
    }

    /**
     * The check with the connection to IntelliJ IDEA's MCP server (B9, {@link McpCheck}) as one more line.
     *
     * @param mcp the line for the MCP server, or null when it was not checked
     */
    public static @NotNull Result evaluate(@NotNull ClaudeHookSettings.State hooks, int port, boolean portChanged,
                                           @NotNull Skill skill, @NotNull GitExclude.Exclude exclude,
                                           @NotNull GitExclude.Tracked tracked, @Nullable Instant lastHook,
                                           @NotNull Instant now, @Nullable Row mcp) {
        return evaluate(hooks, port, portChanged, skill, exclude, tracked, lastHook, now, mcp, null);
    }

    /**
     * The check with the agent context (REC-179, {@link LeanContext}) as one more line after the MCP server's.
     *
     * @param lean the line for the agent context, or null when it was not checked
     */
    public static @NotNull Result evaluate(@NotNull ClaudeHookSettings.State hooks, int port, boolean portChanged,
                                           @NotNull Skill skill, @NotNull GitExclude.Exclude exclude,
                                           @NotNull GitExclude.Tracked tracked, @Nullable Instant lastHook,
                                           @NotNull Instant now, @Nullable Row mcp, @Nullable Row lean) {
        return evaluate(hooks, port, portChanged, skill, exclude, tracked, lastHook, now, mcp, lean, null);
    }

    /**
     * The check with IntelliJ's debugger skill (REC-183) as one more information line after the agent context's.
     *
     * @param ij the line for IntelliJ's debugger skill, or null when it was not checked
     */
    public static @NotNull Result evaluate(@NotNull ClaudeHookSettings.State hooks, int port, boolean portChanged,
                                           @NotNull Skill skill, @NotNull GitExclude.Exclude exclude,
                                           @NotNull GitExclude.Tracked tracked, @Nullable Instant lastHook,
                                           @NotNull Instant now, @Nullable Row mcp, @Nullable Row lean, @Nullable Row ij) {
        List<Row> rows = new ArrayList<>();
        if (mcp != null) rows.add(mcp);
        if (lean != null) rows.add(lean);
        if (ij != null) rows.add(ij);
        rows.add(switch (hooks) {
            case CONFIGURED -> new Row(Level.OK, "Hooks", "Set up for this IntelliJ (port " + port + "), with every event the recorder uses");
            case NEEDS_UPDATE -> new Row(Level.BAD, "Hooks", portChanged
                    ? "Set up for an earlier port of this IntelliJ (now " + port + "): tool calls are not recorded"
                    : "From an older Agent Debug Recorder or another IntelliJ: some or all tool calls are not recorded");
            case NOT_CONFIGURED -> new Row(Level.BAD, "Hooks", "Not set up: nothing the agent does is recorded");
            case INVALID -> new Row(Level.BAD, "Hooks", ".claude/settings.local.json can't be read as Claude Code settings");
        });
        rows.add(switch (skill) {
            case CURRENT -> new Row(Level.OK, "Debugging skill", "Up to date");
            case OLDER -> new Row(Level.WARN, "Debugging skill", "From an older Agent Debug Recorder or older settings: Update writes the current one");
            case EDITED -> new Row(Level.INFO, "Debugging skill", "Edited by hand: left as it is; Update does not change it");
            case MISSING -> new Row(Level.WARN, "Debugging skill", "Not in this project: the agent debugs without the recorder's instructions");
            case NOT_WANTED -> new Row(Level.INFO, "Debugging skill", "Not installed (your choice in Set Up)");
            case OTHER -> new Row(Level.INFO, "Debugging skill", "A skill named agent-debug-recorder that the recorder did not write: left as it is");
            case UNREADABLE -> new Row(Level.INFO, "Debugging skill", "Its file can't be read: left as it is");
        });
        if (tracked == GitExclude.Tracked.TRACKED)
            rows.add(new Row(Level.BAD, "Private token", "Git tracks .claude/settings.local.json: the token would be committed"));
        else if (hooks == ClaudeHookSettings.State.NOT_CONFIGURED)
            rows.add(new Row(Level.INFO, "Private token", "None written yet"));
        else rows.add(switch (exclude) {
            case ALREADY_LISTED -> new Row(Level.OK, "Private token", "Kept out of git (.git/info/exclude)");
            case NO_REPOSITORY -> new Row(Level.INFO, "Private token", "This folder is not a git repository");
            case CANNOT_ADD -> new Row(Level.INFO, "Private token", "A git worktree or submodule: keep .claude/settings.local.json out of git yourself");
            case WILL_ADD -> tracked == GitExclude.Tracked.NOT_TRACKED
                    ? new Row(Level.OK, "Private token", "Not tracked by git")
                    : new Row(Level.WARN, "Private token", "Not listed in .git/info/exclude: Update adds it");
        });
        rows.add(lastHook == null
                ? new Row(Level.INFO, "Last contact", "None since IntelliJ started (normal until Claude Code runs in this project)")
                : new Row(Level.OK, "Last contact", "Claude Code reached the recorder " + ago(Duration.between(lastHook, now))));

        boolean hooksBad = hooks != ClaudeHookSettings.State.CONFIGURED;
        long bad = rows.stream().filter(r -> r.level() == Level.BAD).count();
        boolean warn = rows.stream().anyMatch(r -> r.level() == Level.WARN);
        boolean tokenToAdd = rows.stream().anyMatch(r -> r.name().equals("Private token") && r.level() == Level.WARN);
        // Set Up changes something worth changing: hooks it can write, our skill when older or missing, the exclude line
        boolean update = hooks == ClaudeHookSettings.State.NOT_CONFIGURED || hooks == ClaudeHookSettings.State.NEEDS_UPDATE
                || skill == Skill.OLDER || skill == Skill.MISSING || tokenToAdd
                || (lean != null && lean.level() == Level.WARN);   // REC-179: new skills to turn off
        if (bad > 0) {
            boolean mcpBad = mcp != null && mcp.level() == Level.BAD;
            String verdict = hooksBad ? "Tool calls are not recorded in this project"
                    : mcpBad && bad == 1 ? "The agent can't use IntelliJ IDEA's tools in this project"
                    : "A problem needs your attention";
            return new Result(Level.BAD, bad > 1 ? verdict + ": " + bad + " problems" : verdict, rows, update);
        }
        if (warn) return new Result(Level.WARN, skill == Skill.OLDER ? "The debugging skill is out of date: Update to get the current one"
                : "Recording works; something can be updated", rows, update);
        // REC-184: the MCP check ran its own new Claude Code session; a session started while IntelliJ IDEA was still
        // loading the project may not have reached it
        return new Result(Level.OK, "Agent recording is set up for this project: nothing to do"
                + (mcp != null && mcp.level() == Level.OK ? ". Start Claude Code after IntelliJ IDEA has finished loading the project" : ""),
                rows, false);
    }

    static @NotNull String ago(@NotNull Duration d) {
        long s = Math.max(0, d.getSeconds());
        if (s < 60) return "less than a minute ago";
        long m = s / 60;
        if (m < 60) return m + (m == 1 ? " minute ago" : " minutes ago");
        long h = m / 60;
        return h + (h == 1 ? " hour ago" : " hours ago");
    }
}
