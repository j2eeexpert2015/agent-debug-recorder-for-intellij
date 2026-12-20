package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Keep the agent's context small" (REC-179): SET-35 to SET-38 in docs/testing/testing.md. */
class LeanContextTest {

    private static Map<String, Object> json(String text) throws StrictJson.Problem {
        return StrictJson.asObject(StrictJson.parse(text));
    }

    private static Map<String, Object> overrides(String text) throws StrictJson.Problem {
        return StrictJson.asObject(json(text).get(LeanContext.OVERRIDES));
    }

    @Test
    @DisplayName("SET-35: ticked: connectors and built-in skills off, the chosen skills off, agent-debug-recorder written as on; nothing else in the file changes; a second Set Up changes nothing")
    void turnsOff() throws Exception {
        String before = "{\"permissions\":{\"allow\":[\"Bash(ls)\"]},\"skillOverrides\":{\"mine\":\"name-only\"}}";
        LeanContext.Wanted wanted = new LeanContext.Wanted(true, false, List.of("docx", "eclipse-debugger", "agent-debug-recorder", "intellij-debugging"));
        LeanContext.Result r = LeanContext.apply(before, wanted, LeanContext.Prior.NONE);
        Map<String, Object> after = json(r.text());
        assertEquals(true, after.get(LeanContext.CONNECTORS));
        assertEquals(true, after.get(LeanContext.BUILT_IN));
        Map<String, Object> o = overrides(r.text());
        assertEquals("on", o.get(LeanContext.OURS), "ours is never turned off, and kept on explicitly");
        assertNull(o.get(LeanContext.OLD), "the old name is never written");
        assertEquals("off", o.get("docx"));
        assertEquals("off", o.get("eclipse-debugger"));
        assertEquals("name-only", o.get("mine"), "the user's own entry stays");
        assertEquals(StrictJson.write(json(before).get("permissions")), StrictJson.write(after.get("permissions")));
        assertEquals("Turn off connectors and built-in and 2 other skills in this project", r.summary());
        assertTrue(r.changes().stream().allMatch(c -> c.startsWith(LeanContext.PREFIX)));
        assertEquals(List.of("docx", "eclipse-debugger"), r.owned());

        LeanContext.Result again = LeanContext.apply(r.text(), wanted, new LeanContext.Prior(true, true, r.owned()));
        assertNull(again.text(), "already as wanted: nothing to write");
        assertEquals(List.of("docx", "eclipse-debugger"), again.owned());
    }

    @Test
    @DisplayName("SET-36: a skill ticked to keep later is turned back on; built-in skills kept; unticked, only what Set Up wrote is taken out (a user's own off stays)")
    void takesOutOnlyOurs() throws Exception {
        String user = "{\"skillOverrides\":{\"pdf\":\"off\"}}";
        LeanContext.Result first = LeanContext.apply(user, new LeanContext.Wanted(true, false, List.of("docx", "pdf")), LeanContext.Prior.NONE);
        assertEquals(List.of("docx"), first.owned(), "pdf was off already, by the user: not ours");
        LeanContext.Prior prior = new LeanContext.Prior(true, true, first.owned());

        LeanContext.Result keep = LeanContext.apply(first.text(), new LeanContext.Wanted(true, true, List.of("pdf")), prior);
        Map<String, Object> o = overrides(keep.text());
        assertFalse(o.containsKey("docx"), "docx kept now: its off taken out");
        assertFalse(json(keep.text()).containsKey(LeanContext.BUILT_IN), "built-in skills kept now");
        assertTrue(keep.changes().stream().anyMatch(c -> c.contains("turn 1 skill back on: docx")));

        LeanContext.Result off = LeanContext.apply(first.text(), LeanContext.Wanted.NOTHING, prior);
        Map<String, Object> after = json(off.text());
        assertFalse(after.containsKey(LeanContext.CONNECTORS));
        assertFalse(after.containsKey(LeanContext.BUILT_IN));
        assertEquals(Map.of("pdf", "off"), overrides(off.text()), "the user's own entry stays; ours and docx are gone");
        assertEquals("Turn connectors and skills back on in this project", off.summary());

        assertNull(LeanContext.apply(user, LeanContext.Wanted.NOTHING, LeanContext.Prior.NONE).text(), "never chosen: nothing to do");
        assertEquals("\"skillOverrides\" is not a JSON object",
                LeanContext.apply("{\"skillOverrides\":[1]}", new LeanContext.Wanted(true, false, List.of()), LeanContext.Prior.NONE).problem());
    }

    @Test
    @DisplayName("SET-37: the skills found: the user's skills, the claude.ai skills (synced/<account>/) and the project's, the name from SKILL.md, ours and hidden folders left out")
    void findsSkills(@TempDir Path dir) throws Exception {
        Path user = dir.resolve("user");
        Path project = dir.resolve("project");
        write(user.resolve("docx").resolve("SKILL.md"), "---\nname: docx\ndescription: Word\n---\n");
        write(user.resolve("folder-name").resolve("SKILL.md"), "no front matter\n");
        write(user.resolve(".trash").resolve("old").resolve("SKILL.md"), "---\nname: old\n---\n");
        write(user.resolve("eclipse").resolve("SKILL.md"), "---\nname: \"eclipse-debugger\"\n---\n");
        write(project.resolve("agent-debug-recorder").resolve("SKILL.md"), "---\nname: agent-debug-recorder\n---\n");
        write(project.resolve("intellij-debugging").resolve("SKILL.md"), "---\nname: intellij-debugging\n---\n");   // REC-222: the old name
        write(project.resolve("team").resolve("SKILL.md"), "---\nname: team-review\n---\n");
        // fix21-2: claude.ai skills are in synced/<account>/<skill>/ (Ayan's machine, 8 Dec)
        write(user.resolve("synced").resolve("a1_b2").resolve("course-video-script").resolve("SKILL.md"), "---\nname: course-video-script\n---\n");
        write(user.resolve("synced").resolve("a1_b2").resolve("pptx").resolve("SKILL.md"), "---\nname: pptx\n---\n");
        assertEquals(List.of(new LeanContext.Skill("docx", "user"), new LeanContext.Skill("eclipse-debugger", "user"),
                        new LeanContext.Skill("folder-name", "user"), new LeanContext.Skill("course-video-script", "claude.ai"),
                        new LeanContext.Skill("pptx", "claude.ai"), new LeanContext.Skill("team-review", "project")),
                LeanContext.find(user, project));
        assertEquals(List.of(), LeanContext.find(dir.resolve("none"), dir.resolve("none2")));
    }

    @Test
    @DisplayName("SET-38: Check Setup's Agent context line: small, not chosen, new skills on again (Update offered), ours off in another settings file")
    void checkLine() {
        String local = "{\"disableClaudeAiConnectors\":true,\"skillOverrides\":{\"agent-debug-recorder\":\"on\",\"docx\":\"off\"}}";
        List<LeanContext.Skill> found = List.of(new LeanContext.Skill("docx", "user"), new LeanContext.Skill("morning", "user"),
                new LeanContext.Skill("kept-one", "user"));
        List<String> fresh = LeanContext.newSkills(local, found, List.of("kept-one"));
        assertEquals(List.of("morning"), fresh);
        assertEquals(LeanContext.State.NEW_SKILLS, LeanContext.state(true, false, fresh));
        assertEquals("1 new skill is on again: Update", LeanContext.row(LeanContext.State.NEW_SKILLS, fresh).text());
        assertEquals("Small: only agent-debug-recorder and IntelliJ's tools", LeanContext.row(LeanContext.State.SMALL, List.of()).text());
        assertEquals(SetupCheck.Level.INFO, LeanContext.row(LeanContext.State.NOT_CHOSEN, List.of()).level());
        assertEquals(LeanContext.State.OURS_OFF, LeanContext.state(false, true, List.of()));
        assertEquals(SetupCheck.Level.BAD, LeanContext.row(LeanContext.State.OURS_OFF, List.of()).level());
        assertTrue(LeanContext.turnsOursOff("{\"skillOverrides\":{\"agent-debug-recorder\":\"off\"}}"));
        assertEquals("on", LeanContext.oursSetting(local));

        Instant now = Instant.parse("2026-12-08T10:00:00Z");
        SetupCheck.Result r = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, now, now, null,
                LeanContext.row(LeanContext.State.NEW_SKILLS, fresh));
        assertTrue(r.update(), "new skills: Update offered");
        assertEquals("Agent context", r.rows().get(0).name());
    }

    @Test
    @DisplayName("SET-39 (REC-183): IntelliJ's ij-debugger skill is never offered or written off; an off an older Set Up wrote is taken out; a user's own off stays; Check Setup shows whether it is installed")
    void neverBlocksIjDebugger(@TempDir Path dir) throws Exception {
        Path user = dir.resolve("user");
        Path project = dir.resolve("project");
        write(user.resolve("ij-debugger").resolve("SKILL.md"), "---\nname: ij-debugger\n---\n");
        write(user.resolve("docx").resolve("SKILL.md"), "---\nname: docx\n---\n");
        assertEquals(List.of(new LeanContext.Skill("docx", "user")), LeanContext.find(user, project), "not offered for turning off");
        assertTrue(LeanContext.ijInstalled(user, project));
        assertFalse(LeanContext.ijInstalled(project, project));

        LeanContext.Result r = LeanContext.apply(null, new LeanContext.Wanted(true, false, List.of("docx", "ij-debugger", "IJ-Debugger")),
                LeanContext.Prior.NONE);
        assertFalse(overrides(r.text()).containsKey("ij-debugger"), "never written off, even when asked");
        assertEquals(List.of("docx"), r.owned());

        String older = "{\"skillOverrides\":{\"intellij-debugging\":\"on\",\"ij-debugger\":\"off\",\"docx\":\"off\"}}";
        LeanContext.Result again = LeanContext.apply(older, new LeanContext.Wanted(true, false, List.of("docx")),
                new LeanContext.Prior(true, true, List.of("ij-debugger", "docx")));
        assertFalse(overrides(again.text()).containsKey("ij-debugger"), "the off an older Set Up wrote is taken out");
        String usersOwn = "{\"skillOverrides\":{\"ij-debugger\":\"off\"}}";
        assertNull(overrides(LeanContext.apply(usersOwn, new LeanContext.Wanted(true, false, List.of()), LeanContext.Prior.NONE).text())
                .get("docx"));
        assertEquals("off", overrides(LeanContext.apply(usersOwn, new LeanContext.Wanted(true, false, List.of()), LeanContext.Prior.NONE).text())
                .get("ij-debugger"), "a user's own off stays");
        assertEquals("off", LeanContext.ijSetting(usersOwn));

        assertEquals(SetupCheck.Level.OK, LeanContext.ijRow(true, false).level());
        assertEquals("ij-debugger is installed and on", LeanContext.ijRow(true, false).text());
        assertEquals(SetupCheck.Level.INFO, LeanContext.ijRow(true, true).level(), "information only: our skill covers the tools");
        assertEquals(SetupCheck.Level.INFO, LeanContext.ijRow(false, false).level());
        Instant now = Instant.parse("2026-12-08T10:00:00Z");
        SetupCheck.Result check = SetupCheck.evaluate(ClaudeHookSettings.State.CONFIGURED, 64512, false, SetupCheck.Skill.CURRENT,
                GitExclude.Exclude.ALREADY_LISTED, GitExclude.Tracked.NOT_TRACKED, now, now, null, null, LeanContext.ijRow(false, false));
        assertEquals("IntelliJ's debugger skill", check.rows().get(0).name());
        assertEquals(SetupCheck.Level.OK, check.level(), "never a problem");
    }

    private static void write(Path file, String text) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
