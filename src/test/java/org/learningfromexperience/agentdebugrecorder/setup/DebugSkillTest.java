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
        assertTrue(skill.startsWith("---\nname: agent-debug-recorder\ndescription: "));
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
        assertEquals(DebugSkill.Found.OTHER, DebugSkill.found("---\nname: agent-debug-recorder\n---\nMine.\n"));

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
    @DisplayName("U-107 (REC-220): Remove with \"delete the skill too\": our edited skill is removed as well; ours unedited as before; a skill the recorder did not write never")
    void removeEditedToo() {
        String ours = DebugSkill.render(3, false, "idea");
        String edited = ours.replace("every 15 to 20 seconds", "every 30 seconds");
        assertTrue(DebugSkill.removeEdited(edited).delete(), "edited, and you chose to delete it");
        assertTrue(DebugSkill.removeEdited(ours).delete());
        assertFalse(DebugSkill.removeEdited("---\nname: agent-debug-recorder\n---\nMine.\n").writes(), "not ours: kept");
        assertFalse(DebugSkill.removeEdited(null).writes());
    }

    @Test
    @DisplayName("U-49: install, update and remove on a real folder; a file changed in between is not touched")
    void onDisk() throws Exception {
        Path root = Files.createTempDirectory("skill-test");
        Path file = DebugSkill.file(root);
        assertEquals(root.resolve(".claude/skills/agent-debug-recorder/SKILL.md"), file);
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
        assertTrue(skill.contains("Do not replace the checks with one long fixed sleep."));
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
        // REC-228 (0.5.12): "Say whether you actually ran it" became: whether it failed without the fix, its result with it
        assertTrue(skill.contains("say whether you saw\n  it fail without the fix, and give its result with the fix."));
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
        assertTrue(skill.contains("`## What happened`") && skill.contains("**Deciding value**"));
        assertTrue(skill.contains("as one decision, not a choice"));
        assertTrue(skill.contains("a line\n  `// before`") && skill.contains("a line `// after`"), "the shape the report draws as before and after");
        // REC-230 (0.5.13): an applied fix is not written again; a suggested one shows only real lines, a block per place
        assertTrue(skill.contains("If you applied it, say so in its first sentence,\n  and do not write the code again"));
        assertTrue(skill.contains("Show only real lines from the file: no `...`, and no comments that describe code instead of showing it. If the\n  change is in several places, give each place its own block."));
        assertTrue(skill.contains("how to reproduce a problem the user describes in words"), "the description says so");
        // REC-140 (fix6, the three automated runs of 6 Dec): the port is looked up, not guessed; no stopping to ask;
        // projectPath on every call, a real start target, router arguments, tool names from IntelliJ's own list
        assertTrue(skill.contains("If you need to send requests to the program, find the address it listens on (host and port)"));
        assertTrue(skill.contains("carry on: do not stop to ask"));
        assertTrue(skill.contains("Pass `projectPath` (the project's folder) with this first call and with every call after it"));
        // fix6c: general wording (any program, not only the demo's web shop)
        assertTrue(skill.contains("If the user names none, check the program's\n   console for its own \"started\" line"));
        assertTrue(skill.contains("If nothing in the project matches the description, say what you looked for and stop."));
        assertTrue(skill.contains("Start the program or test in debug mode"));
        assertFalse(skill.contains("Ravi"), "no example from the demo project in the skill");
        assertTrue(skill.contains("In router mode give each argument as `--name value`"));
        assertTrue(skill.contains("or take the right name from the list in it; do not guess another name"));
    }

    @Test
    @DisplayName("U-78 (REC-142): the agent cleans up what it started unless asked to keep it, checks its fix at the pause and where else the code is reached, after a code change builds and reads the results, and looks up a method that does not compile")
    void cleanUpCheckFixBuildAndRead() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        // S1: clean up by default; what was there before stays
        int done = skill.indexOf("## When you are done");
        assertTrue(skill.indexOf("## When you are asked to fix the bug") < done && done < skill.indexOf("## Your final answer"),
                "after the fix rule, before the final answer");
        assertTrue(skill.contains("Clean up after yourself, unless the user asks you to keep things:"));
        assertTrue(skill.contains("- stop every program you started, in debug mode or not: the debug session in IntelliJ IDEA"));
        assertTrue(skill.contains("- remove the breakpoints and logpoints you added."));
        assertTrue(skill.contains("breakpoints and logpoints the user had set, and a program the user\nstarted"));
        // S2: the fix's key expression checked at the pause, or said not checked
        assertTrue(skill.contains("check its key\n  expression at a pause or with a logpoint if you can"));
        assertTrue(skill.contains("say that the fix is not checked"));
        // S3, S4: build after a change, then read the result, not only the exit code
        assertTrue(skill.contains("After changing code, build the project in IntelliJ IDEA before you run anything again"));
        assertTrue(skill.contains("not only the exit code"));
        assertFalse(skill.contains("build_project"), "no tool name for the build: it can differ by version");
        // S5: the fix covers every way into the broken code
        assertTrue(skill.contains("Look at where else the broken code is\n  reached (other callers of the method you change, other entry points) and say whether your fix covers them."));
        // S6: an expression that does not compile is looked up and tried once more; a stand-in value is named as such
        int read = skill.indexOf("## Reading values at a pause or from a logpoint");
        assertTrue(skill.indexOf("## After the debug session has started") < read
                && read < skill.indexOf("## When the user describes the problem in words"));
        assertTrue(skill.contains("look it up in the class's source and try\nonce more. If you report a different value instead, say what it stands for."));
    }

    @Test
    @DisplayName("U-79 (REC-147): a launch that fails is read; a port held by another process is reported and the user asked; requests that never hit a breakpoint are checked; the port is not assumed")
    void portTakenAndWrongInstance() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int web = skill.indexOf("## Starting a web application");
        assertTrue(skill.indexOf("## After the debug session has started") < web
                && web < skill.indexOf("## Reading values at a pause or from a logpoint"), "after the readiness rule, before reading values");
        assertTrue(skill.contains("If a launch fails, read why before you go on."));
        assertTrue(skill.contains("If the port is held by another process, say which process holds it and\nask the user whether to stop it or to start the application on another port."));
        assertTrue(skill.contains("If requests succeed but your breakpoints\nor logpoints are never hit, check that the requests reach the application you started."));
        assertFalse(skill.contains("work with the application that is running"), "an instance not started by the debugger cannot be debugged");
        assertTrue(skill.contains("(for example `server.port` for Spring Boot, otherwise the framework's default)"));
        assertFalse(skill.contains("8080"), "no port number in the skill");
    }

    @Test
    @DisplayName("U-80 (REC-148): breakpoints or logpoints, no preference; a fix found earlier is not debugged again; the test is not weakened and the regression test is added; after the change: build, restart, read the result and the deciding value again, run the other ways in; the applied fix says so")
    void fixAndVerifyRoutes() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        // S8: both named, the agent chooses
        assertTrue(skill.contains("5. Put your breakpoints or logpoints where the wrong thing happens, whichever suits the problem"));
        assertTrue(skill.contains("the value you read at a pause or from a logpoint that proves the cause"));
        assertFalse(skill.toLowerCase(java.util.Locale.ROOT).contains("prefer logpoints")
                || skill.toLowerCase(java.util.Locale.ROOT).contains("prefer breakpoints"), "no preference");
        int fix = skill.indexOf("## When you are asked to fix the bug");
        int done = skill.indexOf("## When you are done");
        // S11: a follow-up reuses the investigation
        int again = skill.indexOf("If the cause was already found earlier in this conversation, do not debug it again: run the failing test or request\nonce to see that it still fails (the code may have changed since), then fix and verify.");
        assertTrue(fix < again && again < done, "in the fix rule");
        assertTrue(skill.contains("Under `## Root cause` you may\nrefer to your earlier answer instead of repeating it."));
        // S9: no weakened test; the regression test goes into the project; an applied fix says so
        int test = skill.indexOf("Change the code under test, not the failing test, unless the user asks you to change the test.");
        assertTrue(fix < test && test < done);
        // REC-228 (0.5.12): the regression test is part of a fix when the project has tests; a request check does not
        // replace it; skipped only without tests or when the bug is not in the code, and then said under ## Test
        int regression = skill.indexOf("If the project has tests, add a regression test for this bug next to them. The test must fail without your fix and\npass with it.");
        assertTrue(fix < regression && regression < done, "in the fix rule");
        assertTrue(skill.contains("Write this test even if you also check the fix by sending requests to the running program: the requests\nshow that the fix works now, the test keeps checking it later."));
        assertTrue(skill.contains("Skip the test only when the project has no tests, or\nwhen the bug is not in the code (for example in a configuration file or in the environment). Then say under `## Test`\nwhy you did not write one."));
        assertTrue(skill.contains("- `## Test`: whenever you changed code. Name the regression test you added (file and test name), say whether you saw\n  it fail without the fix, and give its result with the fix. If you did not write one, say why, and how you checked\n  the fix instead."));
        assertFalse(skill.contains("if one fits"), "no open-ended way out (21 Dec: two runs fixed the bug and wrote no test)");
        assertTrue(skill.contains("If you applied it, say so in its first sentence,"), "REC-230: the sentence goes on: and do not write the code again");
        assertTrue(skill.contains("the lines as they were before the fix"), "not \"as they are now\": after the fix they are the new lines");
        assertTrue(skill.contains("If you applied the fix, give the result you saw before and after it."));
        // S12, S10: restart, then read the deciding value again and run the other ways in
        int restart = skill.indexOf("A program you started before the change still runs the old code: restart it before you send requests again.");
        assertTrue(fix < restart && restart < done);
        assertTrue(skill.contains("If you can, read the deciding value again at the same place (a pause or a logpoint)\nand say what it is now; if you could not, say so."));
        assertTrue(skill.contains("Also run the other ways into the broken code that you named under\n`## Fix`."));
    }

    @Test
    @DisplayName("U-81 (REC-149): every code change is validated before the answer, again after another change, or the answer says why not; a failed test run: the message read from the output or once from the test report")
    void everyChangeValidated() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int fix = skill.indexOf("## When you are asked to fix the bug");
        int done = skill.indexOf("## When you are done");
        int must = skill.indexOf("Every change to the code must be validated before you finish");
        assertTrue(fix < must && must < done, "in the fix rule, after building and reading the result");
        assertTrue(skill.contains("If you change the code again, validate again. If you cannot\nvalidate, say why under `## How to check`."));
        int tests = skill.indexOf("When a test run fails, read the failure message from the command's output");
        assertTrue(fix < tests && tests < done);
        assertTrue(skill.contains("or once from the build tool's test report\nfor that test"));
        assertFalse(skill.contains("ij_run"), "no IntelliJ internal file names");
        assertFalse(skill.contains("-1"), "no exit code other than 0 is relied on");
    }

    @Test
    @DisplayName("U-82 (REC-156): first, the agent checks that IntelliJ IDEA's tools are there; if not, it says so at once and stops")
    void stopsWithoutIntelliJ() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int check = skill.indexOf("Check this first. If neither the `xdebug_` tools nor `mcp__idea__execute_tool` are available");
        assertTrue(check > 0 && check < skill.indexOf("## Starting a debug session"), "before anything else is done");
        assertTrue(skill.contains("say at once that IntelliJ IDEA's MCP server is not reachable"));
        assertTrue(skill.contains("and stop: do not debug, change or check the code in another way."));
    }

    @Test
    @DisplayName("U-91 (REC-182): the tool names and arguments of IntelliJ IDEA 2026.3: breakpoints as lists, exception breakpoints, both prefixes, lists as JSON text in router mode")
    void toolNames() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        assertTrue(skill.contains("xdebug_* and jvm_debug_*"), "the description names both prefixes");
        assertTrue(skill.contains("The debugger tools start with `xdebug_` or `jvm_debug_`."));
        assertTrue(skill.contains("`xdebug_set_breakpoints` with `breakpoints`, a list such as"));
        assertTrue(skill.contains("`xdebug_remove_breakpoints` and `breakpoints`, a list such as\n  `[{\"breakpointId\": \"bp#6\"}]`"));
        assertTrue(skill.contains("`jvm_debug_set_exception_breakpoint` with `exceptionClass`, `notifyCaught` and\n  `notifyUncaught`"));
        assertTrue(skill.contains("--breakpoints '[{"));
        assertFalse(skill.contains("`xdebug_set_breakpoint` "), "the singular name IntelliJ 2026.3 refuses");
        assertFalse(skill.contains("`xdebug_remove_breakpoint` "));
        int names = skill.indexOf("## Tool names and arguments");
        assertTrue(names > 0 && names < skill.indexOf("## Starting a debug session"));
    }

    @Test
    @DisplayName("U-83 (REC-161): after the change, the regression test once and the whole suite once; a test the change does not touch that fails only in the suite is named and not investigated further")
    void fewerTestRuns() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int at = skill.indexOf("Each test run starts the tests anew, which can take long.");
        assertTrue(at > skill.indexOf("## When you are asked to fix the bug") && at < skill.indexOf("## When you are done"),
                "in the fix rule");
        assertTrue(skill.contains("run the regression test once, and when it\npasses, the whole test suite once"));
        assertTrue(skill.contains("name it under `## How to check` as failing only in the whole suite and do not\ninvestigate it further unless the user asks"));
        assertTrue(skill.contains("If it fails on its own too, find out whether your change caused it."),
                "a real failure is still investigated, never hidden");
    }

    @Test
    @DisplayName("U-84 (REC-166): the pause between readiness checks uses the shell's own sleep, not Python; the tools' arguments are named; the last resume passes a short timeout")
    void fasterAndFewerRefusals() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        assertTrue(skill.contains("pause with the shell's own command (`sleep 3` in Bash, `Start-Sleep -Seconds 3` in PowerShell)"));
        assertTrue(skill.contains("do not depend on Python or another language being installed"));
        int args = skill.indexOf("## Tool names and arguments");
        assertTrue(args > 0 && args < skill.indexOf("## Starting a debug session"), "before the first call");
        assertTrue(skill.contains("`xdebug_start_debugger_session` with `configurationName`, or with `filePath` and `line`"));
        assertTrue(skill.contains("`xdebug_set_breakpoints` with `breakpoints`"), "REC-182: the list form of IntelliJ IDEA 2026.3");
        assertTrue(skill.contains("`xdebug_control_session` with `sessionId` and `action`"));
        assertTrue(skill.contains("If IntelliJ refuses a call, read its error message"), "a renamed argument is corrected, not guessed");
        assertTrue(skill.contains("## Resuming and stepping"));
        assertTrue(skill.contains("waits up to its `timeout` (30 seconds by default)"));
        assertTrue(skill.contains("pass a short `timeout` such as\n2000"));
        assertFalse(skill.contains("ShopFlow"), "the skill stays generic");
    }

    @Test
    @DisplayName("U-85 (REC-169): only checks actually made are named (no \"checked at a pause\" without one), test counts as the run reported them, temporary files in the system's temporary folder")
    void honestChecksAndTempFiles() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        assertTrue(skill.contains("Name only checks you actually made: if you did not pause in the changed code"));
        assertTrue(skill.contains("do not say it was checked at a pause; say how you checked it instead"));
        assertTrue(skill.contains("Give test counts as the test run\nreported them"));
        int temp = skill.indexOf("Write temporary files (logs, saved responses) to the system's temporary folder");
        assertTrue(temp > skill.indexOf("## When you are done") && temp < skill.indexOf("## Your final answer"), "with the cleanup rules");
        assertFalse(skill.contains("ShopFlow"), "the skill stays generic");
    }

    @Test
    @DisplayName("U-86 (REC-171, REC-227): at most the set number of attempts at a fix (3 by default, 1 to 5), an attempt defined, problems of the environment not counted, then the agent stops and says what it tried; files changed with the edit tools, not a script in another language")
    void retryLimitAndEdits() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int limit = skill.indexOf("You have at most 3 attempts at a fix. An attempt is: read why the test or request failed, make a new change to\nthe code, and run the same test or request again.");
        assertTrue(limit > skill.indexOf("## When you are asked to fix the bug") && limit < skill.indexOf("## When you are done"), "in the fix rule");
        assertTrue(skill.contains("Running it again without a new change, or making the same change\nagain, is not a new attempt."));
        assertTrue(skill.contains("does not count as an attempt: stop and report it instead of changing code around it."));
        assertTrue(skill.contains("say under `## How to check` what you changed in each\nattempt, what each run showed, what you think is still wrong, and which of your changes are still in the code."));
        assertFalse(skill.contains("second attempt"), "the fixed limit before 0.5.11");
        assertTrue(DebugSkill.render(5, 5, 5, false, "idea").contains("You have at most 5 attempts at a fix."));
        assertTrue(DebugSkill.render(5, 5, 9, false, "idea").contains("You have at most 5 attempts at a fix."), "at most 5");
        assertTrue(DebugSkill.render(5, 5, 0, false, "idea").contains("You have at most 1 attempt at a fix."), "at least 1");
        assertFalse(skill.contains("git "), "the skill does not tell the agent how to use git");
        assertTrue(skill.contains("Change files with your own file-editing tools, not with a script in another language"));
        assertFalse(skill.contains("ShopFlow"), "the skill stays generic");
    }

    @Test
    @DisplayName("U-87 (REC-172, REC-176, REC-180): tests run in the shell with the build tool's wrapper, one command that waits, its output kept short, no sleep loop; IntelliJ IDEA only when the user asks")
    void testsInTheShell() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int at = skill.indexOf("Run tests in the shell with the project's build tool, through its wrapper");
        assertTrue(at > skill.indexOf("## When you are asked to fix the bug") && at < skill.indexOf("## When you are done"), "in the fix rule");
        assertTrue(skill.contains("Use one command per test run that waits until the tests finish; do not start it in the background, and do\nnot check on it with `sleep` in a loop."));
        assertTrue(skill.contains("Keep its output short, for example its last lines or only the lines with the\ntest results."));
        assertFalse(skill.contains("Do not chain or pipe"), "REC-180: the no-pipe rule made the agent read the reports in extra calls");
        assertTrue(skill.contains("Run tests through IntelliJ IDEA only if the user asks for it."));
        assertFalse(skill.contains("Run tests through IntelliJ IDEA, not with a build tool in the shell"), "the v0.5.0 fix18 rule is gone");
        assertFalse(skill.contains("ShopFlow"), "the skill stays generic");
    }

    @Test
    @DisplayName("U-88 (REC-174): an edit can move a breakpoint; before checking the change the agent lists the breakpoints and removes its own by id, and does not wait for an answer from a paused program")
    void breakpointsAfterAnEdit() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int at = skill.indexOf("An edit can move a breakpoint to another line");
        assertTrue(at > skill.indexOf("## When you are asked to fix the bug") && at < skill.indexOf("## When you are done"), "in the fix rule");
        assertTrue(skill.contains("list the breakpoints and remove the ones you added by the id IntelliJ IDEA gives"));
        assertTrue(skill.contains("do not wait for its\nanswer in a loop without checking the debugger status"));
        assertFalse(skill.contains("ShopFlow"), "the skill stays generic");
    }

    @Test
    @DisplayName("U-93 (REC-194): projectPath from the very first call; the user's breakpoints left alone while debugging; a late session stopped at the end; no second wait after a build or launch timeout; each rule said once")
    void part5Rules() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        // the 8 Dec runs: every refusal was the first status check without projectPath
        assertTrue(skill.contains("for example\n`xdebug_get_debugger_status` with `projectPath`."), "the example the agent copies first");
        int first = skill.indexOf("Pass `projectPath` (the project's folder) with this first call");
        assertTrue(first > 0 && first < skill.indexOf("## Tool names and arguments"), "said before the first call");
        assertEquals(1, count(skill, "Pass `projectPath`"), "said once");
        assertEquals(1, count(skill, "`--name value`"), "said once");
        // a logpoint of the user's overwritten mid-run
        int step5 = skill.indexOf("5. Put your breakpoints or logpoints where the wrong thing happens");
        int own = skill.indexOf("Do not change or remove a breakpoint or\n   logpoint you did not set.");
        assertTrue(step5 > 0 && own > step5 && own < skill.indexOf("## When you are asked to fix the bug"), "while debugging, not only at cleanup");
        // failed-order: a session that started late was left running
        assertTrue(skill.contains("and stop a session that started after you stopped waiting for it"));
        // a 12-minute build_project
        int build = skill.indexOf("If IntelliJ's build or a new launch times out, do not wait for it again");
        assertTrue(build > skill.indexOf("After changing code, build the project in IntelliJ IDEA"));
        assertFalse(skill.contains("build_project"), "still no tool name for the build");
    }

    @Test
    @DisplayName("U-94 (REC-200): a fix is checked with requests to a program started normally, not in debug mode, unless a pause is needed there")
    void checkFixWithoutDebugger() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int at = skill.indexOf("To check the change with requests, start the program normally, not in debug mode, unless you need a pause there");
        assertTrue(at > skill.indexOf("## When you are asked to fix the bug") && at < skill.indexOf("## When you are done"), "in the fix rule");
        assertTrue(skill.contains("any\nbreakpoint, yours or the user's, holds a request until you resume."));
    }

    @Test
    @DisplayName("U-97 (REC-206): at the end the agent stops every program it started, also one started with a build tool or command in the background, and checks that its port is free")
    void stopsEveryProgramItStarted() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int done = skill.indexOf("## When you are done");
        int rule = skill.indexOf("- stop every program you started, in debug mode or not:");
        assertTrue(done > 0 && rule > done, "in the cleanup");
        // the 9 Dec 19:47 run: ShopFlow started with mvnw spring-boot:run to check the fix was left on port 8081
        assertTrue(skill.contains("a program you started with a\n  build tool or a command, for example `mvnw spring-boot:run` in the background."), skill.substring(rule, rule + 400));
        assertTrue(skill.contains("Then check that its port no longer answers, so the next run finds it free;"));
        // REC-227: the 21 Dec run ended the server's process, and Claude Code still listed the command as running
        assertTrue(skill.contains("Stop a command you started in the\n  background with your own tool for stopping background commands, by its id, and not only by ending its process"));
        assertFalse(skill.contains("and the program you started;"), "the old wording, read as the debug program only");
        assertTrue(skill.indexOf("a program the user\nstarted.") > rule, "a program the user started is still left alone");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) n++;
        return n;
    }

    @Test
    @DisplayName("U-113 (REC-234): the skill asks for a plain opening, and for a table with the picture's four columns when the result depends on the case; no value that was not read")
    void answerForThePicture() {
        String skill = DebugSkill.render(5, 5, false, "idea");
        int section = skill.indexOf("## Your final answer"), opening = skill.indexOf("**In short**", section),
                value = skill.indexOf("**Deciding value**", section), happened = skill.indexOf("`## What happened`", section), fix = skill.indexOf("- `## Fix`", section);
        assertTrue(section > 0 && section < opening && opening < value && value < happened && happened < fix, "a section of its own (REC-238)");
        assertTrue(skill.contains("Use these six headings, in this order.") && skill.contains("| Step | Place | What happens | Value read |"));
        assertTrue(skill.contains("| Case | Before it | Deciding value | Result |"), "the columns the page draws");
        assertTrue(skill.contains("Start every result with `correct`, `wrong`, `passes` or `fails`, then the test or method as `Class.method`."));
        assertTrue(skill.contains("**Starts at**: the `File.java:line` of the one line where it begins, as the file was before your fix."), "REC-239");
        assertTrue(skill.contains("deciding value only if you read it while that case ran"));
    }

    @Test
    @DisplayName("U-114 (REC-237): with the picture turned off the skill asks for the answer as before REC-234; no marker is left in either text; on by default")
    void pictureOff() {
        String on = DebugSkill.render(5, 5, 3, false, true, "idea"), off = DebugSkill.render(5, 5, 3, false, false, "idea");
        assertEquals(on, DebugSkill.render(5, 5, 3, false, "idea"), "on by default");
        assertTrue(on.contains("**In short**") && on.contains("| Case | Before it |"));
        assertFalse(off.contains("**In short**") || off.contains("| Case | Before it |"));
        assertTrue(off.contains("  1. One or two sentences that a developer who does not know the framework's internals can follow"));
        assertTrue(off.contains("**What happened**") && off.contains("Use these five headings, in this order.") && !off.contains("`## What happened`"));
        for (String skill : java.util.List.of(on, off)) {
            assertFalse(skill.contains("PICTURE}}"), "no marker left");
            assertEquals(DebugSkill.Found.OURS, DebugSkill.found(skill), "still ours, so a changed setting can update it");
        }
    }

    @Test
    @DisplayName("U-117 (REC-241): tests that fail only together are debugged in one run: the agent makes a temporary run configuration for the folder when none covers it, deletes it, and asks only when that fails; with the picture on or off")
    void testsThatFailOnlyTogether() {
        for (boolean picture : new boolean[] {true, false}) {
            String skill = DebugSkill.render(5, 5, 3, false, picture, "idea");
            int start = skill.indexOf("## Starting a debug session"), rule = skill.indexOf("A folder or package is not a file to start."),
                    file = skill.indexOf("write `agent-debug-tests.run.xml` directly in that root folder"), ask = skill.indexOf("ask the user to run that folder once");
            assertTrue(start > 0 && start < rule && rule < file && file < ask && ask < skill.indexOf("## After a timeout"), "make it first, ask only then");
            assertTrue(skill.contains("<configuration name=\"agent-debug-tests\" type=\"JUnit\" factoryName=\"JUnit\">")
                    && skill.contains("<option name=\"TEST_OBJECT\" value=\"directory\" />"));
            assertTrue(skill.contains("delete the file you wrote"));
            assertTrue(skill.contains("When the cause is in a\ntest (for example one that leaves shared state behind), fix it there"), "REC-243");
            assertTrue(skill.contains("When you only want its answer, remove your breakpoints first."), "REC-246");
            assertEquals(picture, skill.contains("The first row is the case that works, of that same"), "REC-246");
            assertEquals(picture, skill.contains("Never a number alone in a cell"), "REC-247");
            assertTrue(skill.contains("If nobody can answer, say under `## Root cause`"), "a run without a user still ends with an answer");
        }
    }

    @Test
    @DisplayName("U-119 (REC-263, REC-268): the description begins with what a user asks for; the answer's headings stand near the top; a change is told as Before, Now, Should be; a value as name = value; a chain through several places as steps")
    void descriptionHeadingsAndTheChangeExplained() {
        String skill = DebugSkill.render(3, false, "idea");
        String description = skill.substring(skill.indexOf("description: "), skill.indexOf("\n---", 5));
        assertTrue(description.length() < 1_100 && !description.contains("\n"), "one line, well under Claude Code's limit: " + description.length());
        assertTrue(description.startsWith("description: Use whenever the user asks to debug") && description.contains("conditional breakpoint")
                && description.contains("exception breakpoint") && description.contains("why a Java or Kotlin program, test or request fails"), description);
        assertFalse(description.substring(13).contains(": "), "still plain YAML");
        int brief = skill.indexOf("## The answer in short");
        assertTrue(brief > 0 && brief < skill.indexOf("## Tool names and arguments") && brief < 3_000, "also when only the beginning is read");
        assertTrue(skill.contains("**Before**: what the old code did") && skill.contains("**Now**: what the new code does")
                && skill.contains("**Should be**: what is required"));
        assertTrue(skill.contains("`expression` = `value`") && skill.contains("goes wrong through several places in turn"));
    }

    @Test
    @DisplayName("U-120 (REC-279): a pause is read before the program is resumed, also one inside the JDK; a step names one line; an expression is not shortened")
    void pauseIsReadFirst() {
        String skill = DebugSkill.render(3, false, "idea");
        assertTrue(skill.contains("When a start or a resume answers that the program is paused, look where before you resume again"));
        assertTrue(skill.contains("An exception breakpoint often stops inside the JDK"));
        assertTrue(skill.contains("name one line, not a range") && skill.contains("without `...`"));
    }
}
