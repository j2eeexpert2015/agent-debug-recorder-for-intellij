package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** REC-219: recording off turns the debugging skill off; SET-40 to SET-43 in docs/testing/testing.md. */
class RecordingSkillTest {

    private static Map<String, Object> json(String text) throws StrictJson.Problem {
        return StrictJson.asObject(StrictJson.parse(text));
    }

    @Test
    @DisplayName("SET-40: recording off writes skillOverrides agent-debug-recorder off and keeps everything else; on again puts back what was there (no entry, or Set Up's on)")
    void offAndBack() throws Exception {
        String hooks = "{\"hooks\":{\"PreToolUse\":[]},\"skillOverrides\":{\"docx\":\"off\"}}";
        RecordingSkill.Result off = RecordingSkill.off(hooks, null);
        assertNull(off.problem());
        assertEquals("off", LeanContext.oursSetting(off.text()));
        assertEquals(RecordingSkill.NONE, off.before(), "there was no entry for ours");
        Map<String, Object> root = json(off.text());
        assertNotNull(root.get("hooks"), "the hooks stay");
        assertEquals("off", StrictJson.asObject(root.get(LeanContext.OVERRIDES)).get("docx"), "other skills stay as they are");

        RecordingSkill.Result on = RecordingSkill.restore(off.text(), off.before(), false);
        assertNull(on.before(), "nothing of ours left");
        assertNull(LeanContext.oursSetting(on.text()), "no entry again");
        assertEquals("off", StrictJson.asObject(json(on.text()).get(LeanContext.OVERRIDES)).get("docx"));

        String kept = "{\"skillOverrides\":{\"agent-debug-recorder\":\"on\"}}";
        RecordingSkill.Result off2 = RecordingSkill.off(kept, null);
        assertEquals("on", off2.before());
        RecordingSkill.Result on2 = RecordingSkill.restore(off2.text(), off2.before(), false);
        assertEquals("on", LeanContext.oursSetting(on2.text()), "Set Up's keep-it-on is back");

        RecordingSkill.Result empty = RecordingSkill.off(null, null);
        assertEquals("off", LeanContext.oursSetting(empty.text()), "no file yet: written with the entry alone");
        RecordingSkill.Result emptyOn = RecordingSkill.restore(empty.text(), empty.before(), false);
        assertNull(json(emptyOn.text()).get(LeanContext.OVERRIDES), "an empty skillOverrides is taken out");
    }

    @Test
    @DisplayName("SET-41: an off you wrote yourself is never ours: recording off changes nothing, recording on leaves it off")
    void yourOffStays() {
        String yours = "{\"skillOverrides\":{\"agent-debug-recorder\":\"off\"}}";
        RecordingSkill.Result off = RecordingSkill.off(yours, null);
        assertNull(off.text(), "nothing to write");
        assertNull(off.before(), "nothing of ours");
        RecordingSkill.Result on = RecordingSkill.restore(yours, off.before(), false);
        assertNull(on.text(), "your off stays");
        RecordingSkill.Result again = RecordingSkill.off(yours, RecordingSkill.NONE);
        assertEquals(RecordingSkill.NONE, again.before(), "already ours from before: still remembered");
    }

    @Test
    @DisplayName("SET-42: changed by you while recording is off (say, to name-only): recording on leaves your change and forgets ours")
    void yourChangeWins() {
        String changed = "{\"skillOverrides\":{\"agent-debug-recorder\":\"name-only\"}}";
        RecordingSkill.Result on = RecordingSkill.restore(changed, RecordingSkill.NONE, false);
        assertNull(on.text());
        assertNull(on.before());
    }

    @Test
    @DisplayName("SET-43: Remove takes out the recorder's off, and Set Up's on behind it; a file that is not valid JSON is left alone with the reason")
    void removeAndInvalid() {
        String offOverOn = "{\"skillOverrides\":{\"agent-debug-recorder\":\"off\"}}";
        RecordingSkill.Result removed = RecordingSkill.restore(offOverOn, "on", true);
        assertNull(LeanContext.oursSetting(removed.text()), "nothing of ours left after Remove");
        RecordingSkill.Result bad = RecordingSkill.off("{ not json", "on");
        assertNull(bad.text());
        assertNotNull(bad.problem());
        assertEquals("on", bad.before(), "what was remembered is kept");
        RecordingSkill.Result notObject = RecordingSkill.off("{\"skillOverrides\":[]}", null);
        assertNotNull(notObject.problem());
    }
}
