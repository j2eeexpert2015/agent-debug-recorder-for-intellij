package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HookEventsTest {

    @Test
    void parsesPostToolUse() {
        HookEvent event = HookEvents.parse("{\"hook_event_name\":\"PostToolUse\",\"session_id\":\"s1\","
                + "\"cwd\":\"C:\\\\work\\\\demo\",\"tool_name\":\"mcp__idea__xdebug_resume\",\"tool_use_id\":\"t1\","
                + "\"tool_input\":{\"session\":\"App\"},\"tool_response\":[{\"type\":\"text\",\"text\":\"ok\"}],"
                + "\"unknown_field\":42}");
        assertEquals("PostToolUse", event.event());
        assertEquals("s1", event.sessionId());
        assertEquals("C:\\work\\demo", event.cwd());
        assertEquals("mcp__idea__xdebug_resume", event.toolName());
        assertEquals("t1", event.toolUseId());
        assertEquals("App", event.toolInput().get("session"));
        assertTrue(event.toolResponse() instanceof List<?>);
        assertNull(event.prompt());
    }

    @Test
    @DisplayName("U-27: failure, duration, conclusion and effort fields of Claude Code 2.1 payloads")
    void parsesNewerFields() {
        HookEvent failure = HookEvents.parse("{\"hook_event_name\":\"PostToolUseFailure\",\"tool_name\":\"mcp__idea__x\","
                + "\"error\":\"Timed out\",\"is_interrupt\":true,\"duration_ms\":60012,\"prompt_id\":\"p1\","
                + "\"effort\":{\"level\":\"high\"}}");
        assertEquals("Timed out", failure.error());
        assertTrue(failure.interrupted());
        assertEquals(60012, failure.durationMs());
        assertEquals("p1", failure.promptId());
        assertEquals("high", failure.effort());

        HookEvent stop = HookEvents.parse("{\"hook_event_name\":\"Stop\",\"last_assistant_message\":\"The discount is applied twice.\"}");
        assertEquals("The discount is applied twice.", stop.lastMessage());
        assertEquals(-1, stop.durationMs());
        assertNull(stop.effort());
    }

    @Test
    @DisplayName("U-37: lifecycle fields of SessionEnd, StopFailure and Notification (v0.3-16)")
    void lifecycleFields() {
        assertEquals("clear", HookEvents.parse("{\"hook_event_name\":\"SessionEnd\",\"reason\":\"clear\"}").reason());
        HookEvent failure = HookEvents.parse("{\"hook_event_name\":\"StopFailure\",\"error\":\"server_error\","
                + "\"error_details\":\"529 overloaded\",\"last_assistant_message\":\"Checking\"}");
        assertEquals("server_error", failure.error());
        assertEquals("529 overloaded", failure.errorDetails());
        assertEquals("Checking", failure.lastMessage());
        HookEvent note = HookEvents.parse("{\"hook_event_name\":\"Notification\",\"notification_type\":\"idle_prompt\","
                + "\"message\":\"Claude is waiting for your input\"}");
        assertEquals("idle_prompt", note.notificationType());
        assertEquals("Claude is waiting for your input", note.message());
        assertNull(HookEvents.parse("{}").reason());
    }

    @Test
    void toleratesMissingFields() {
        HookEvent event = HookEvents.parse("{}");
        assertEquals("", event.event());
        assertTrue(event.toolInput().isEmpty());
    }

    @Test
    @DisplayName("U-14: the project whose folder holds the agent's working folder; the deepest one when nested")
    void findsTheProjectOfTheWorkingFolder() {
        List<String> bases = Arrays.asList("C:/work/demo", "C:/work/demo/sub", null, "C:/other");
        assertEquals(0, HookEvents.projectIndex("C:\\Work\\demo", bases, true));
        assertEquals(1, HookEvents.projectIndex("c:\\work\\demo\\sub\\module", bases, true));
        assertEquals(3, HookEvents.projectIndex("C:/other/", bases, true));
        assertEquals(-1, HookEvents.projectIndex("C:/elsewhere", bases, true));
        assertEquals(-1, HookEvents.projectIndex("C:/work/demonstration", bases, true));
    }

    @Test
    @DisplayName("U-14 / D2: a folder that is not open is never given to the only open project (privacy)")
    void unmatchedFolderIsRejectedEvenWithOneProject() {
        assertEquals(-1, HookEvents.projectIndex("D:/anything", List.of("C:/only"), true));
        assertEquals(-1, HookEvents.projectIndex(null, List.of("C:/only"), true));
        assertEquals(-1, HookEvents.projectIndex("  ", List.of("C:/only"), true));
    }

    @Test
    @DisplayName("U-14: case matters where the file system cares (Linux, macOS), not on Windows")
    void caseRulesFollowTheOperatingSystem() {
        List<String> bases = List.of("/home/ayan/Demo");
        assertEquals(-1, HookEvents.projectIndex("/home/ayan/demo", bases, false));
        assertEquals(0, HookEvents.projectIndex("/home/ayan/Demo/module", bases, false));
        assertEquals(0, HookEvents.projectIndex("/home/ayan/demo", bases, true));
    }
}
