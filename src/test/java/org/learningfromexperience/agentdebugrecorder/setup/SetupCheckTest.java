package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Check Agent Recording Setup (REC-124): SET-25 to SET-28 in docs/testing/testing.md. */
class SetupCheckTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private static List<SetupCheck.Level> levels(SetupCheck.Result r) {
        return r.rows().stream().map(SetupCheck.Row::level).toList();
    }

    private static String text(SetupCheck.Result r, String name) {
        return r.rows().stream().filter(x -> x.name().equals(name)).findFirst().orElseThrow().text();
    }

    @Test
    @DisplayName("SET-25: everything set up: one verdict, four lines, no Update")
    void allGood() {
        SetupCheck.Result r = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, NOW.minusSeconds(180), NOW);
        assertEquals(SetupCheck.Level.OK, r.level());
        assertEquals("Agent recording is set up for this project: nothing to do", r.verdict());
        assertEquals(List.of("Hooks", "Debugging skill", "Private token", "Last contact"),
                r.rows().stream().map(SetupCheck.Row::name).toList());
        assertEquals(List.of(SetupCheck.Level.OK, SetupCheck.Level.OK, SetupCheck.Level.OK, SetupCheck.Level.OK), levels(r));
        assertTrue(text(r, "Hooks").contains("port 64512"));
        assertEquals("Claude Code reached the recorder 3 minutes ago", text(r, "Last contact"));
        assertFalse(r.update());
    }

    @Test
    @DisplayName("SET-26: an older debugging skill: a warning, the verdict says so, Update offered; an edited one is left alone")
    void olderSkill() {
        SetupCheck.Result r = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.OLDER,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, null, NOW);
        assertEquals(SetupCheck.Level.WARN, r.level());
        assertTrue(r.verdict().startsWith("The debugging skill is out of date"), r.verdict());
        assertTrue(r.update());
        assertTrue(text(r, "Last contact").startsWith("None since IntelliJ started"));
        SetupCheck.Result edited = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.EDITED,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, null, NOW);
        assertEquals(SetupCheck.Level.OK, edited.level(), "information only");
        assertFalse(edited.update(), "Set Up would not change an edited skill");
        SetupCheck.Result notWanted = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false,
                SetupCheck.Skill.NOT_WANTED, GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, null, NOW);
        assertFalse(notWanted.update(), "a skill left out by choice is not pushed");
    }

    @Test
    @DisplayName("SET-27: hooks for an earlier port, not set up, or a token git tracks: tool calls not recorded, said plainly")
    void problems() {
        SetupCheck.Result port = SetupCheck.evaluate(ClaudeHookSettings.State.NEEDS_UPDATE, 64512, true, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, null, NOW);
        assertEquals(SetupCheck.Level.BAD, port.level());
        assertEquals("Tool calls are not recorded in this project", port.verdict());
        assertTrue(text(port, "Hooks").contains("earlier port") && text(port, "Hooks").contains("64512"));
        assertTrue(port.update());

        SetupCheck.Result none = SetupCheck.evaluate(ClaudeHookSettings.State.NOT_CONFIGURED, 64512, false, SetupCheck.Skill.MISSING,
                GitExclude.Exclude.WILL_ADD, GitExclude.Tracked.UNKNOWN, null, NOW);
        assertEquals("None written yet", text(none, "Private token"));
        assertTrue(none.update());

        SetupCheck.Result tracked = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.WILL_ADD, GitExclude.Tracked.TRACKED, null, NOW);
        assertEquals(SetupCheck.Level.BAD, tracked.level());
        assertEquals("A problem needs your attention", tracked.verdict());
        assertTrue(text(tracked, "Private token").contains("the token would be committed"));

        SetupCheck.Result two = SetupCheck.evaluate(ClaudeHookSettings.State.NEEDS_UPDATE, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.WILL_ADD, GitExclude.Tracked.TRACKED, null, NOW);
        assertEquals("Tool calls are not recorded in this project: 2 problems", two.verdict());
    }

    @Test
    @DisplayName("SET-28: the skill as found against the one Set Up writes now; times said in words")
    void skillAndTimes() {
        String now = DebugSkill.render(5, 5, false, "idea");
        String older = DebugSkill.render(3, 5, false, "idea");
        assertEquals(SetupCheck.Skill.CURRENT, SetupCheck.skill(now, true, now));
        assertEquals(SetupCheck.Skill.OLDER, SetupCheck.skill(older, true, now));
        assertEquals(SetupCheck.Skill.EDITED, SetupCheck.skill(now + "\nMy own line.\n", true, now));
        assertEquals(SetupCheck.Skill.MISSING, SetupCheck.skill(null, true, now));
        assertEquals(SetupCheck.Skill.OTHER, SetupCheck.skill("# Someone else's skill\n", true, now));
        assertEquals(SetupCheck.Skill.UNREADABLE, SetupCheck.skill(null, false, now));
        assertEquals("less than a minute ago", SetupCheck.ago(Duration.ofSeconds(20)));
        assertEquals("1 minute ago", SetupCheck.ago(Duration.ofSeconds(61)));
        assertEquals("2 hours ago", SetupCheck.ago(Duration.ofMinutes(150)));
    }
}
