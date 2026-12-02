package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.Json;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CaptureRedaction}: what the hook capture file keeps and drops.
 *
 * @author Ayan Dutta
 */
class CaptureRedactionTest {

    private static final String HOME = "C:\\Users\\ayan";

    @Test
    @DisplayName("C-01: drops the local-only fields and keeps what the recorder reads")
    void dropsLocalFields() {
        String body = "{\"hook_event_name\":\"PreToolUse\",\"session_id\":\"s1\","
                + "\"transcript_path\":\"C:\\\\Users\\\\ayan\\\\.claude\\\\projects\\\\x.jsonl\","
                + "\"scratchpad_dir\":\"C:\\\\tmp\\\\pad\",\"background_tasks\":[1],\"session_crons\":[],"
                + "\"tool_name\":\"mcp__idea__xdebug_get_stack\",\"tool_input\":{\"maxFrames\":20,\"all\":true}}";
        Map<String, Object> out = Json.obj(Json.parse(CaptureRedaction.redact(body, HOME)));
        for (String dropped : CaptureRedaction.DROPPED) assertFalse(out.containsKey(dropped), dropped);
        assertEquals("PreToolUse", out.get("hook_event_name"));
        assertEquals("mcp__idea__xdebug_get_stack", out.get("tool_name"));
        assertEquals("20", Json.str(Json.obj(out.get("tool_input")).get("maxFrames")));
        assertEquals(Boolean.TRUE, Json.obj(out.get("tool_input")).get("all"));
    }

    @Test
    @DisplayName("C-02: the home folder becomes ~ with either slash and any case; quotes stay valid JSON")
    void replacesHome() {
        String body = "{\"cwd\":\"c:\\\\users\\\\Ayan\\\\proj\",\"tool_input\":{\"filePath\":\"C:/Users/ayan/proj/A.java\","
                + "\"note\":\"say \\\"hi\\\"\\nnext\"}}";
        String line = CaptureRedaction.redact(body, HOME);
        assertFalse(line.contains("\n"));
        Map<String, Object> out = Json.obj(Json.parse(line));
        assertEquals("~\\proj", out.get("cwd"));
        assertEquals("~/proj/A.java", Json.obj(out.get("tool_input")).get("filePath"));
        assertEquals("say \"hi\"\nnext", Json.obj(out.get("tool_input")).get("note"));
    }

    @Test
    @DisplayName("C-03: a body that is not JSON is kept as a string, home replaced")
    void notJson() {
        String line = CaptureRedaction.redact("broken C:\\Users\\ayan\\x {", HOME);
        assertTrue(line.startsWith("\"") && line.endsWith("\""));
        assertEquals("broken ~\\x {", Json.parse(line));
    }
}
