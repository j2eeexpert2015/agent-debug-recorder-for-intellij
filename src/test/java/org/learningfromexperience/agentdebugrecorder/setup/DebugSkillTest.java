package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The debugging skill Set Up Agent Recording (Claude Code) writes (v0.3-32): its text, ours or yours, install, update, remove. */
class DebugSkillTest {

    @Test
    @DisplayName("U-47: the skill's text: the minutes, the server's tool names, build first only when chosen, no placeholders left")
    void text() {
        String skill = DebugSkill.render(3, false, "idea");
        assertTrue(skill.startsWith("---\nname: intellij-debugging\ndescription: "));
        assertTrue(skill.contains("for up to 3 minutes in total"));
        assertTrue(skill.contains("Do not call `mcp__idea__xdebug_start_debugger_session` again"));
        assertTrue(skill.contains("`mcp__idea__xdebug_get_debugger_status` every 15 to 20 seconds"));
        assertFalse(skill.contains("build_project"));
        assertFalse(skill.contains("{{"));
        String build = DebugSkill.render(5, true, "my-ide");
        assertTrue(build.contains("- Build the project first with `mcp__my-ide__build_project`"));
        assertTrue(build.contains("for up to 5 minutes"));
        assertTrue(DebugSkill.render(99, false, "idea").contains("for up to 15 minutes"), "kept within 1 to 15");
        assertTrue(DebugSkill.render(0, false, "idea").contains("for up to 1 minutes"));
        assertTrue(skill.endsWith(" -->\n"));
    }

    @Test
    @DisplayName("U-48: ours, edited, someone else's: only ours unedited is updated or removed")
    void oursOrYours() {
        String ours = DebugSkill.render(3, false, "idea");
        assertEquals(DebugSkill.Found.NONE, DebugSkill.found(null));
        assertEquals(DebugSkill.Found.OURS, DebugSkill.found(ours));
        assertEquals(DebugSkill.Found.OURS, DebugSkill.found(ours.replace("\n", "\r\n")), "line endings changed by git");
        String edited = ours.replace("every 15 to 20 seconds", "every 30 seconds");
        assertEquals(DebugSkill.Found.OURS_EDITED, DebugSkill.found(edited));
        assertEquals(DebugSkill.Found.OTHER, DebugSkill.found("---\nname: intellij-debugging\n---\nMine.\n"));

        assertEquals(ours, DebugSkill.configure(null, ours).newText());
        assertNull(DebugSkill.configure(ours, ours).newText(), "already up to date: nothing written");
        String five = DebugSkill.render(5, false, "idea");
        assertEquals(five, DebugSkill.configure(ours, five).newText(), "our unedited skill follows the settings");
        assertNull(DebugSkill.configure(edited, five).newText(), "an edited skill is kept");
        assertNull(DebugSkill.configure("mine", five).newText());

        assertTrue(DebugSkill.remove(ours).delete());
        assertFalse(DebugSkill.remove(edited).writes());
        assertFalse(DebugSkill.remove("mine").writes());
        assertFalse(DebugSkill.remove(null).writes());
    }

    @Test
    @DisplayName("U-49: install, update and remove on a real folder; a file changed in between is not touched")
    void onDisk() throws Exception {
        Path root = Files.createTempDirectory("skill-test");
        Path file = DebugSkill.file(root);
        assertEquals(root.resolve(".claude/skills/intellij-debugging/SKILL.md"), file);
        SettingsFile.Snapshot none = SettingsFile.read(file);
        SettingsFile.replace(none, DebugSkill.configure(none.text(), DebugSkill.render(3, false, "idea")).newText());
        assertEquals(DebugSkill.Found.OURS, DebugSkill.found(Files.readString(file)));

        SettingsFile.Snapshot ours = SettingsFile.read(file);
        Files.writeString(file, Files.readString(file) + "\nmy note\n");
        boolean refused = false;
        try {
            SettingsFile.delete(ours);
        } catch (SettingsFile.Changed e) {
            refused = true;
        }
        assertTrue(refused, "changed since it was read: not deleted");
        assertTrue(Files.exists(file));
        assertEquals(DebugSkill.Found.OURS_EDITED, DebugSkill.found(Files.readString(file)));

        Files.writeString(file, DebugSkill.render(3, false, "idea"));
        SettingsFile.Snapshot again = SettingsFile.read(file);
        assertTrue(DebugSkill.remove(again.text()).delete());
        SettingsFile.delete(again);
        assertFalse(Files.exists(file));
    }

    @Test
    @DisplayName("U-53: a skill written by v0.3-32..34 (marker 'Set Up Claude Code') is still ours and is updated to the new marker")
    void olderMarkerStillOurs() {
        String now = DebugSkill.render(3, false, "idea");
        assertTrue(now.contains("(Set Up Agent Recording)"));
        String older = now.replace("(Set Up Agent Recording)", "(Set Up Claude Code)");
        assertEquals(DebugSkill.Found.OURS, DebugSkill.found(older));
        assertEquals(now, DebugSkill.configure(older, now).newText());
        assertEquals("Update the debugging skill (written by an older Agent Debug Recorder)", DebugSkill.configure(older, now).change());
        assertEquals("Update the debugging skill (newer text or changed settings)", DebugSkill.configure(older, DebugSkill.render(5, false, "idea")).change());
        assertTrue(DebugSkill.remove(older).delete());
        assertEquals(DebugSkill.Found.OURS_EDITED, DebugSkill.found(older.replace("every 15 to 20 seconds", "every 30 seconds")));
    }

    @Test
    @DisplayName("U-67 (REC-116): how long to wait for the started program to be ready: in the skill, kept within 1 to 30; both waits default to 5 minutes")
    void readyWait() {
        String skill = DebugSkill.render(3, 7, false, "idea");
        assertTrue(skill.contains("## After the debug session has started"));
        assertTrue(skill.contains("for up to 7 minutes in total from the session's start"), skill);
        assertTrue(skill.contains("If it is still not ready after 7 minutes"));
        assertTrue(skill.contains("for up to 3 minutes in total from"), "the launch wait is still its own number");
        assertTrue(skill.contains("Do not wait with a fixed sleep instead"));
        assertTrue(skill.contains("A time limit in the user's own request takes the place of 7 minutes"));
        assertFalse(skill.contains("{{"));
        assertTrue(DebugSkill.render(3, 99, false, "idea").contains("for up to 30 minutes in total from the session's start"));
        assertTrue(DebugSkill.render(3, 0, false, "idea").contains("for up to 1 minutes in total from the session's start"));
        assertEquals(DebugSkill.render(3, DebugSkill.DEFAULT_READY_MINUTES, false, "idea"), DebugSkill.render(3, false, "idea"),
                "the three-argument form uses the default ready wait");

        assertEquals(5, DebugSkill.DEFAULT_MINUTES, "launch wait default (Ayan, 5 Dec 10:07)");
        assertEquals(5, DebugSkill.DEFAULT_READY_MINUTES);
        ClaudeSetupState.Settings fresh = new ClaudeSetupState.Settings();
        assertEquals(5, fresh.launchWaitMinutes, "a project never set up waits 5 minutes for the launch");
        assertEquals(5, fresh.readyWaitMinutes, "and 5 minutes for the program to be ready");
    }

    @Test
    @DisplayName("U-71 (REC-121): the skill asks for a final answer that can be applied and checked, after the investigation: five headings in order, File.java:line, observed apart from inferred, no claim of applying or running what wasn't")
    void finalAnswer() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int section = skill.indexOf("## Your final answer");
        assertTrue(section > 0 && skill.indexOf("## After the debug session has started") < section, "after the debugging guidance");
        assertTrue(skill.contains("Finish the investigation first. This section only says how to write your final answer; it does not change how you\ndebug."),
                "never at the cost of the investigation");
        // within the section: the fix rule before it names "## How to check" too (U-73)
        int cause = skill.indexOf("`## Root cause`", section), fix = skill.indexOf("`## Fix`", section),
                test = skill.indexOf("`## Test`", section), check = skill.indexOf("`## How to check`", section),
                evidence = skill.indexOf("`## Evidence`", section);
        assertTrue(section < cause && cause < fix && fix < test && test < check && check < evidence, "the five headings, in this order");
        assertTrue(skill.contains("`File.java:line`"));
        assertTrue(skill.contains("Keep what you observed at runtime apart from what you infer."));
        assertTrue(skill.contains("do not present a fix as certain"));
        assertTrue(skill.contains("Say whether you\n  actually ran it."));
        assertTrue(skill.contains("Do not claim that a fix or test was\napplied, run or verified unless it was."));
        assertTrue(skill.contains("how to write the final answer"), "the description says when the skill applies");
    }

    @Test
    @DisplayName("U-73 (REC-129): asked to fix, the agent first sees the reported failure itself, between the debugging guidance and the final answer")
    void failureBeforeFix() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int fix = skill.indexOf("## When you are asked to fix the bug");
        assertTrue(skill.indexOf("## After the debug session has started") < fix && fix < skill.indexOf("## Your final answer"));
        assertTrue(skill.contains("Before you change any code, see the reported failure yourself"));
        assertTrue(skill.contains("If you could not, say so under\n`## How to check`."));
    }

    @Test
    @DisplayName("U-77 (REC-139): a problem described in words is reproduced from the project; the root cause tells what happened with the deciding value; the fix is one before/after decision")
    void describedProblemAndAnswerShape() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int words = skill.indexOf("## When the user describes the problem in words");
        assertTrue(skill.indexOf("## After the debug session has started") < words
                && words < skill.indexOf("## When you are asked to fix the bug"), "with the debugging guidance, before the fix rule");
        assertTrue(skill.contains("Say exactly what you sent or ran."));
        assertTrue(skill.contains("**What happened**") && skill.contains("**Deciding value**"));
        assertTrue(skill.contains("as one decision, not a choice"));
        assertTrue(skill.contains("a line `// before`") && skill.contains("a line\n  `// after`"), "the shape the report draws as before and after");
        assertTrue(skill.contains("how to reproduce a problem the user describes in words"), "the description says so");
        // REC-140 (fix6, the three automated runs of 6 Dec): the port is looked up, not guessed; no stopping to ask;
        // projectPath on every call, a real start target, router arguments, tool names from IntelliJ's own list
        assertTrue(skill.contains("If you need to send requests to the program, find the address it listens on (host and port)"));
        assertTrue(skill.contains("carry on: do not stop to ask"));
        assertTrue(skill.contains("Pass `projectPath` (the project's folder) with every call to IntelliJ's tools"));
        // fix6c: general wording (any program, not only the demo's web shop)
        assertTrue(skill.contains("If the user names none, check the program's\n   console for its own \"started\" line"));
        assertTrue(skill.contains("If nothing in the project matches the description, say what you looked for and stop."));
        assertTrue(skill.contains("Start the program or test in debug mode"));
        assertFalse(skill.contains("Ravi"), "no example from the demo project in the skill");
        assertTrue(skill.contains("In router mode, give the arguments as\n  `--name value`."));
        assertTrue(skill.contains("take the right one from the list in its error message"));
    }
}
