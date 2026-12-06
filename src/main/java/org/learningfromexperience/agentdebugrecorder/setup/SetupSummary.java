package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The "Set Up will:" summary at the top of the Set Up Agent Recording dialog (REC-130, Ayan 6 Dec 2026: "in setup do we
 * really need to show such details?"; mockup mockup-setup-dialog-simpler). Three lines: the hooks, the debugging skill and
 * the private token. Each says what Set Up does, or that nothing is needed. The exact list of changes stays in the dialog,
 * folded. Pure, so it is unit-tested.
 */
public final class SetupSummary {

    /** One line: its icon level and its text. INFO means "will be done", OK "already fine", WARN "look at this". */
    public record Line(@NotNull SetupCheck.Level level, @NotNull String text) {
    }

    private SetupSummary() {
    }

    /**
     * The three lines.
     *
     * @param hooks       the settings file before Set Up
     * @param hooksWrite  whether Set Up writes the settings file
     * @param problem     why the settings file can't be changed, or null
     * @param install     whether the debugging skill is wanted
     * @param skillFound  the skill file as found, or null when it can't be read
     * @param skillPlan   what Set Up does with the skill
     * @param exclude     {@code .git/info/exclude}
     */
    public static @NotNull List<Line> lines(@NotNull ClaudeHookSettings.State hooks, boolean hooksWrite, @Nullable String problem,
                                            boolean install, @Nullable DebugSkill.Found skillFound,
                                            @NotNull DebugSkill.Plan skillPlan, @NotNull GitExclude.Exclude exclude) {
        return List.of(hooks(hooks, hooksWrite, problem), skill(install, skillFound, skillPlan), token(exclude));
    }

    /**
     * fix3b (Ayan, 6 Dec 11:27, mockup mockup-fix3-setup-and-timeline): whether Set Up would write nothing at all: the
     * settings file, the skill and {@code .git/info/exclude} stay as they are. The dialog then says "Exact changes (none)"
     * and "Set Up (nothing to change)".
     */
    public static boolean nothingToChange(@NotNull ClaudeHookSettings.Plan hooks, @NotNull DebugSkill.Plan skill,
                                          @NotNull GitExclude.Exclude exclude) {
        return hooks.problem() == null && !hooks.writes() && !skill.writes() && exclude != GitExclude.Exclude.WILL_ADD;
    }

    static @NotNull Line hooks(@NotNull ClaudeHookSettings.State hooks, boolean write, @Nullable String problem) {
        if (problem != null || hooks == ClaudeHookSettings.State.INVALID)
            return new Line(SetupCheck.Level.BAD, "The settings file can't be changed safely" + (problem == null ? "" : ": " + problem));
        return switch (hooks) {
            case NOT_CONFIGURED -> new Line(SetupCheck.Level.INFO, "Add the recorder's hooks to this project's Claude Code settings");
            case NEEDS_UPDATE -> new Line(SetupCheck.Level.WARN, "Update the recorder's hooks: they differ from what this version writes");
            case CONFIGURED -> write
                    ? new Line(SetupCheck.Level.INFO, "Update the recorder's hooks to the new settings")
                    : new Line(SetupCheck.Level.OK, "The recorder's hooks are already in place");
            case INVALID -> throw new IllegalStateException();   // handled above
        };
    }

    static @NotNull Line skill(boolean install, @Nullable DebugSkill.Found found, @NotNull DebugSkill.Plan plan) {
        if (!install) return new Line(SetupCheck.Level.INFO, found == null || found == DebugSkill.Found.NONE
                ? "The debugging skill is not installed (your choice)"
                : "The debugging skill is left as it is, not updated (your choice)");
        if (found == null) return new Line(SetupCheck.Level.WARN, plan.change());
        return switch (found) {
            case NONE -> new Line(SetupCheck.Level.INFO, plan.change());
            case OURS -> plan.writes()
                    ? new Line(SetupCheck.Level.WARN, plan.change())
                    : new Line(SetupCheck.Level.OK, plan.change());
            case OURS_EDITED, OTHER -> new Line(SetupCheck.Level.WARN, plan.change());
        };
    }

    static @NotNull Line token(@NotNull GitExclude.Exclude exclude) {
        return switch (exclude) {
            case NO_REPOSITORY -> new Line(SetupCheck.Level.OK, "Keep the private token out of git: not a git repository, nothing to do");
            case ALREADY_LISTED -> new Line(SetupCheck.Level.OK, "Keep the private token out of git: already in .git/info/exclude");
            case WILL_ADD -> new Line(SetupCheck.Level.INFO,
                    "Keep the private token out of git: add the settings file to .git/info/exclude (this clone only)");
            case CANNOT_ADD -> new Line(SetupCheck.Level.WARN,
                    "Keep the private token out of git yourself: add .claude/settings.local.json to your ignore rules");
        };
    }
}
