package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-222: the skill is agent-debug-recorder since 0.5.10 (intellij-debugging before); SET-46 and SET-47 in docs/testing/testing.md. */
class SkillRenameTest {

    private static final Path ROOT = Path.of("project");

    private static SettingsFile.Snapshot snap(Path file, String text) {
        return new SettingsFile.Snapshot(file, text != null, text, new byte[0]);
    }

    private static ClaudeSetupService.Preview preview(ClaudeSetupService.Operation op, String current, String old) {
        return new ClaudeSetupService.Preview(op, ROOT, ROOT.resolve(".claude/settings.local.json"), null, 64512, "t",
                GitExclude.Exclude.ALREADY_LISTED, null, snap(DebugSkill.file(ROOT), current), List.of(), false,
                snap(DebugSkill.oldFile(ROOT), old));
    }


    @Test
    @DisplayName("SET-46: the new folder and name; Set Up writes the new skill and removes the old one when unedited; an edited old one is kept and named; Remove takes out both; unticked, the old one is left alone")
    void renames() {
        assertEquals(ROOT.resolve(".claude/skills/agent-debug-recorder/SKILL.md"), DebugSkill.file(ROOT));
        assertEquals(ROOT.resolve(".claude/skills/intellij-debugging/SKILL.md"), DebugSkill.oldFile(ROOT));
        String ours = DebugSkill.render(3, false, "idea");
        assertTrue(ours.startsWith("---\nname: agent-debug-recorder\n"));

        // the skill as 0.5.9 wrote it, under the old name: still recognised as ours (its marker is over its own text)
        String old = DebugSkill.named(ours, DebugSkill.OLD_NAME);
        assertTrue(old.startsWith("---\nname: intellij-debugging\n"));
        assertEquals(DebugSkill.Found.OURS, DebugSkill.found(old));

        DebugSkill.Plan setUp = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.CONFIGURE, null, old), true, ours);
        assertEquals(ours, setUp.newText());
        assertTrue(setUp.removeOld(), "the unedited old skill goes");
        assertTrue(setUp.change().contains(".claude/skills/intellij-debugging is removed"), setUp.change());

        String edited = old.replace("every 15 to 20 seconds", "every 30 seconds");
        DebugSkill.Plan keep = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.CONFIGURE, null, edited), true, ours);
        assertEquals(ours, keep.newText());
        assertFalse(keep.removeOld(), "edited by hand: kept");
        assertTrue(keep.change().contains("edited by hand: kept"), keep.change());

        DebugSkill.Plan other = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.CONFIGURE, null, "---\nname: intellij-debugging\n---\nMine.\n"), true, ours);
        assertFalse(other.removeOld(), "not written by the recorder: never touched");

        DebugSkill.Plan unticked = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.CONFIGURE, null, old), false, ours);
        assertFalse(unticked.removeOld(), "not installing: the old one is left alone, as the new one would be");

        DebugSkill.Plan remove = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.REMOVE, ours, old), false, ours);
        assertTrue(remove.delete());
        assertTrue(remove.removeOld());
        assertTrue(remove.writes());

        DebugSkill.Plan nothingOld = ClaudeSetupService.skillPlan(preview(ClaudeSetupService.Operation.CONFIGURE, null, null), true, ours);
        assertFalse(nothingOld.removeOld());
        assertFalse(nothingOld.change().contains("old name"));
    }

    @Test
    @DisplayName("SET-47: the old name is never offered or written off; an on an older Set Up wrote for it is taken out by Set Up and by Remove; the recording off is for the new name")
    void oldNameInSettings() throws Exception {
        String older = "{\"skillOverrides\":{\"intellij-debugging\":\"on\",\"docx\":\"off\"}}";
        LeanContext.Result r = LeanContext.apply(older, new LeanContext.Wanted(true, false, List.of("docx", "intellij-debugging")),
                new LeanContext.Prior(true, true, List.of("docx")));
        Map<String, Object> o = overrides(r.text());
        assertFalse(o.containsKey("intellij-debugging"), "the old entry is taken out, never written off");
        assertEquals("on", o.get("agent-debug-recorder"));
        assertTrue(r.changes().contains(LeanContext.PREFIX + "take out the entry for the old name intellij-debugging."));

        LeanContext.Result removed = LeanContext.apply(older, LeanContext.Wanted.NOTHING, new LeanContext.Prior(true, true, List.of("docx")));
        assertFalse(overrides(removed.text()).containsKey("intellij-debugging"));

        String usersOwn = "{\"skillOverrides\":{\"intellij-debugging\":\"off\"}}";
        String after = LeanContext.apply(usersOwn, LeanContext.Wanted.NOTHING, LeanContext.Prior.NONE).text();
        assertEquals("off", overrides(after == null ? usersOwn : after).get("intellij-debugging"), "a user's own off stays");

        RecordingSkill.Result off = RecordingSkill.off("{}", null);
        assertEquals("off", overrides(off.text()).get("agent-debug-recorder"));
        assertNull(overrides(off.text()).get("intellij-debugging"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> overrides(String text) throws Exception {
        Object o = ((Map<String, Object>) StrictJson.parse(text)).get(LeanContext.OVERRIDES);   // same package as StrictJson
        return o == null ? Map.of() : (Map<String, Object>) o;
    }
}
