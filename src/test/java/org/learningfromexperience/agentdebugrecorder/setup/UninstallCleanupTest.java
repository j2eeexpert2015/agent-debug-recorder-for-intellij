package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-221: what uninstalling takes out of a project's settings; SET-44 and SET-45 in docs/testing/testing.md. */
class UninstallCleanupTest {

    @Test
    @DisplayName("SET-44: on uninstall the recorder's hooks, the agent-context settings Set Up wrote and its off for the skill are taken out; everything else in the file stays; a second run changes nothing")
    void takesOutOnlyOurs() throws Exception {
        String mine = "{\"permissions\":{\"allow\":[\"Bash(ls)\"]},\"skillOverrides\":{\"mine\":\"name-only\"}}";
        String hooked = ClaudeHookSettings.configure(mine, HookConfig.groups(63342, "secret-token", "idea")).newText();
        assertNotNull(hooked);
        LeanContext.Result lean = LeanContext.apply(hooked, new LeanContext.Wanted(true, false, List.of("docx")), LeanContext.Prior.NONE);
        RecordingSkill.Result off = RecordingSkill.off(lean.text(), null);

        ClaudeSetupService.Uninstall u = ClaudeSetupService.uninstallText(off.text(),
                new LeanContext.Prior(true, true, lean.owned()), off.before());
        assertNull(u.problem());
        assertNotNull(u.newText());
        Map<String, Object> root = StrictJson.asObject(StrictJson.parse(u.newText()));
        assertNull(root.get("hooks"), "no hooks of ours left");
        assertNull(root.get(LeanContext.CONNECTORS));
        assertNull(root.get(LeanContext.BUILT_IN));
        Map<String, Object> overrides = StrictJson.asObject(root.get(LeanContext.OVERRIDES));
        assertEquals(Map.of("mine", "name-only"), overrides, "only the user's own entry stays");
        assertTrue(u.newText().contains("Bash(ls)"), "the user's permissions stay");
        assertTrue(!u.newText().contains("secret-token"), "the private token is gone with the hooks");

        assertNull(ClaudeSetupService.uninstallText(u.newText(), LeanContext.Prior.NONE, null).newText(), "nothing left to take out");
    }

    @Test
    @DisplayName("SET-45: no settings file, or one without anything of ours: nothing changes; a file that is not valid JSON is left alone with the reason")
    void nothingOrInvalid() {
        assertNull(ClaudeSetupService.uninstallText(null, LeanContext.Prior.NONE, null).newText());
        assertNull(ClaudeSetupService.uninstallText("{\"model\":\"haiku\"}", LeanContext.Prior.NONE, null).newText());
        ClaudeSetupService.Uninstall bad = ClaudeSetupService.uninstallText("{ not json", LeanContext.Prior.NONE, null);
        assertNull(bad.newText());
        assertNotNull(bad.problem());
    }
}
