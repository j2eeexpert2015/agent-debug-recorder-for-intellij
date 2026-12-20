package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The "Set Up will:" summary of the Set Up dialog (REC-130): SET-29 to SET-31 in docs/testing/testing.md. */
class SetupSummaryTest {

    private static final DebugSkill.Plan ADD = new DebugSkill.Plan("x", false, "Add the debugging skill .claude/skills/agent-debug-recorder/SKILL.md");
    private static final DebugSkill.Plan UP_TO_DATE = new DebugSkill.Plan(null, false, "The debugging skill is already up to date");
    private static final DebugSkill.Plan OLDER = new DebugSkill.Plan("x", false, "Update the debugging skill (written by an older Agent Debug Recorder)");

    private static List<SetupCheck.Level> levels(List<SetupSummary.Line> lines) {
        return lines.stream().map(SetupSummary.Line::level).toList();
    }

    @Test
    @DisplayName("SET-29: a new project: three lines saying what Set Up adds")
    void newProject() {
        List<SetupSummary.Line> lines = SetupSummary.lines(ClaudeHookSettings.State.NOT_CONFIGURED, true, null, true,
                DebugSkill.Found.NONE, ADD, GitExclude.Exclude.WILL_ADD);
        assertEquals(3, lines.size());
        assertEquals(List.of(SetupCheck.Level.INFO, SetupCheck.Level.INFO, SetupCheck.Level.INFO), levels(lines));
        assertEquals("Add the recorder's hooks to this project's Claude Code settings", lines.get(0).text());
        assertEquals(ADD.change(), lines.get(1).text());
        assertTrue(lines.get(2).text().contains(".git/info/exclude"));
    }

    @Test
    @DisplayName("SET-30: already set up: three ticks; an older skill or hooks are flagged as updates")
    void setUpAndOutdated() {
        assertEquals(List.of(SetupCheck.Level.OK, SetupCheck.Level.OK, SetupCheck.Level.OK),
                levels(SetupSummary.lines(ClaudeHookSettings.State.CONFIGURED, false, null, true, DebugSkill.Found.OURS,
                        UP_TO_DATE, GitExclude.Exclude.ALREADY_LISTED)));
        List<SetupSummary.Line> old = SetupSummary.lines(ClaudeHookSettings.State.NEEDS_UPDATE, true, null, true,
                DebugSkill.Found.OURS, OLDER, GitExclude.Exclude.ALREADY_LISTED);
        assertEquals(List.of(SetupCheck.Level.WARN, SetupCheck.Level.WARN, SetupCheck.Level.OK), levels(old));
        assertTrue(old.get(0).text().startsWith("Update the recorder's hooks"));
        assertEquals(OLDER.change(), old.get(1).text());
    }

    @Test
    @DisplayName("SET-31: skill not wanted, an unreadable settings file, a hand-edited skill, git can't be told")
    void otherCases() {
        List<SetupSummary.Line> lines = SetupSummary.lines(ClaudeHookSettings.State.INVALID, false, "not JSON", false,
                DebugSkill.Found.OURS_EDITED, UP_TO_DATE, GitExclude.Exclude.CANNOT_ADD);
        assertEquals(List.of(SetupCheck.Level.BAD, SetupCheck.Level.INFO, SetupCheck.Level.WARN), levels(lines));
        assertEquals("The settings file can't be changed safely: not JSON", lines.get(0).text());
        // fix4: unticked with a skill there, Set Up leaves it (Remove Agent Recording Setup removes it)
        assertEquals("The debugging skill is left as it is, not updated (your choice)", lines.get(1).text());
        assertEquals("The debugging skill is not installed (your choice)",
                SetupSummary.skill(false, DebugSkill.Found.NONE, UP_TO_DATE).text());
        DebugSkill.Plan edited = new DebugSkill.Plan(null, false, "The debugging skill was edited by hand: left as it is");
        assertEquals(SetupCheck.Level.WARN, SetupSummary.skill(true, DebugSkill.Found.OURS_EDITED, edited).level());
        assertEquals(SetupCheck.Level.WARN, SetupSummary.skill(true, null, edited).level());
        assertEquals(SetupCheck.Level.OK, SetupSummary.token(GitExclude.Exclude.NO_REPOSITORY).level());
    }

    @Test
    @DisplayName("SET-32: nothing to change only when the settings file, the skill and .git/info/exclude all stay as they are")
    void nothingToChange() {
        ClaudeHookSettings.Plan same = new ClaudeHookSettings.Plan(ClaudeHookSettings.State.CONFIGURED, null, List.of("Already set up: nothing to change."), null);
        ClaudeHookSettings.Plan write = new ClaudeHookSettings.Plan(ClaudeHookSettings.State.NEEDS_UPDATE, "{}", List.of("Update the hooks"), null);
        ClaudeHookSettings.Plan broken = new ClaudeHookSettings.Plan(ClaudeHookSettings.State.INVALID, null, List.of(), "not JSON");
        DebugSkill.Plan remove = new DebugSkill.Plan(null, true, "Remove the debugging skill");
        assertTrue(SetupSummary.nothingToChange(same, UP_TO_DATE, GitExclude.Exclude.ALREADY_LISTED));
        assertTrue(SetupSummary.nothingToChange(same, UP_TO_DATE, GitExclude.Exclude.NO_REPOSITORY));
        assertFalse(SetupSummary.nothingToChange(write, UP_TO_DATE, GitExclude.Exclude.ALREADY_LISTED), "hooks written");
        assertFalse(SetupSummary.nothingToChange(same, OLDER, GitExclude.Exclude.ALREADY_LISTED), "skill written");
        assertFalse(SetupSummary.nothingToChange(same, remove, GitExclude.Exclude.ALREADY_LISTED), "skill removed");
        assertFalse(SetupSummary.nothingToChange(same, UP_TO_DATE, GitExclude.Exclude.WILL_ADD), ".git/info/exclude written");
        assertFalse(SetupSummary.nothingToChange(broken, UP_TO_DATE, GitExclude.Exclude.ALREADY_LISTED), "a problem is not 'nothing'");
    }
}
