package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.Test;
import org.learningfromexperience.agentdebug.report.format.Json;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HookEventsTest {

    @Test
    public void parsesPostToolUse() {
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
    public void toleratesMissingFields() {
        HookEvent event = HookEvents.parse("{}");
        assertEquals("", event.event());
        assertTrue(event.toolInput().isEmpty());
    }

    @Test
    public void findsTheProjectOfTheWorkingFolder() {
        List<String> bases = Arrays.asList("C:/work/demo", "C:/work/demo/sub", null, "C:/other");
        assertEquals(0, HookEvents.projectIndex("C:\\Work\\demo", bases));
        assertEquals(1, HookEvents.projectIndex("c:\\work\\demo\\sub\\module", bases));
        assertEquals(3, HookEvents.projectIndex("C:/other/", bases));
        assertEquals(-1, HookEvents.projectIndex("C:/elsewhere", bases));
        assertEquals(-1, HookEvents.projectIndex("C:/work/demonstration", bases));
        assertEquals(0, HookEvents.projectIndex("D:/anything", List.of("C:/only")));
        assertEquals(0, HookEvents.projectIndex(null, List.of("C:/only")));
    }

    @Test
    public void claudeCodeConfigIsValidJson() {
        String config = HookConfig.claudeCode(51234, "secret");
        Map<String, Object> hooks = Json.obj(Json.obj(Json.parse(config)).get("hooks"));
        assertTrue(hooks.containsKey("PostToolUse"));
        Map<String, Object> group = Json.obj(Json.arr(hooks.get("PostToolUse")).get(0));
        assertEquals("mcp__.*", group.get("matcher"));
        Map<String, Object> hook = Json.obj(Json.arr(group.get("hooks")).get(0));
        assertEquals("http", hook.get("type"));
        assertEquals("http://127.0.0.1:51234/agent-debug-recorder/hook", hook.get("url"));
        assertEquals("secret", Json.obj(hook.get("headers")).get(HookServer.TOKEN_HEADER_DISPLAY));
    }
}
