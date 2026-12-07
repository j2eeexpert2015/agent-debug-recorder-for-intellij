package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.setup.StrictJson;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HookConfigTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> obj(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> arr(Object value) {
        return (List<Object>) value;
    }

    @Test
    @DisplayName("SET-19: the clipboard text is strict JSON with all five events, the loopback URL and the token header")
    void clipboardConfigIsStrictJson() throws StrictJson.Problem {
        String config = HookConfig.claudeCode(51234, "secret", "idea");
        Map<String, Object> hooks = obj(obj(StrictJson.parse(config)).get("hooks"));
        assertEquals(HookConfig.EVENTS, List.copyOf(hooks.keySet()));
        Map<String, Object> group = obj(arr(hooks.get("PostToolUse")).get(0));
        assertEquals("^(mcp__idea__.*|Bash|PowerShell|Monitor|Read|Grep|Glob|LSP|Edit|Write|MultiEdit|NotebookEdit|Skill)$", group.get("matcher"));
        Map<String, Object> hook = obj(arr(group.get("hooks")).get(0));
        assertEquals("http", hook.get("type"));
        assertEquals("http://127.0.0.1:51234/agent-debug-recorder/hook", hook.get("url"));
        assertEquals("secret", obj(hook.get("headers")).get(HookProtocol.TOKEN_HEADER));
        assertEquals("2", hook.get("timeout").toString());
        assertFalse(obj(arr(hooks.get("Stop")).get(0)).containsKey("matcher"), "Stop has no tool matcher");
        assertFalse(obj(arr(hooks.get("UserPromptSubmit")).get(0)).containsKey("matcher"));
        // v0.3-16: the lifecycle events; no SessionStart (Claude Code takes no HTTP hook there)
        assertEquals("permission_prompt|idle_prompt", obj(arr(hooks.get("Notification")).get(0)).get("matcher"));
        assertFalse(obj(arr(hooks.get("SessionEnd")).get(0)).containsKey("matcher"));
        assertFalse(obj(arr(hooks.get("StopFailure")).get(0)).containsKey("matcher"));
        assertFalse(hooks.containsKey("SessionStart"));
    }

    @Test
    @DisplayName("SET-19: the matcher takes IntelliJ's MCP server's tools (decided 1 Dec 2026), Claude's shell tool (2 Dec 2026) and, since REC-114, PowerShell, Monitor, Read, Grep, Glob and LSP, and, since REC-111, Edit, Write, MultiEdit and NotebookEdit, and, since REC-179, Skill")
    void matcherTakesOnlyTheChosenServer() {
        Pattern matcher = Pattern.compile(HookConfig.toolMatcher("idea"));
        assertTrue(matcher.matcher("mcp__idea__xdebug_set_breakpoint").find());
        assertTrue(matcher.matcher("mcp__idea__read_file").find());
        assertFalse(matcher.matcher("mcp__ideax__read_file").find());
        assertFalse(matcher.matcher("mcp__eclipse-debugger__set_breakpoint").find());
        assertTrue(matcher.matcher("Bash").find(), "shell commands too (v0.3-33)");
        for (String own : List.of("PowerShell", "Monitor", "Read", "Grep", "Glob", "LSP"))
            assertTrue(matcher.matcher(own).find(), own + " (REC-114)");
        for (String edit : List.of("Edit", "Write", "MultiEdit", "NotebookEdit"))
            assertTrue(matcher.matcher(edit).find(), edit + " (REC-111: the agent's code changes)");
        assertFalse(matcher.matcher("Editor").find(), "only the editing tools themselves");
        assertTrue(matcher.matcher("Skill").find(), "Skill (REC-179: whether the debugging skill was loaded)");
        assertFalse(matcher.matcher("Skills").find(), "only the Skill tool itself");
        for (String not : List.of("WebFetch","WebSearch", "Agent", "TaskCreate", "ReadMcpResourceTool"))
            assertFalse(matcher.matcher(not).find(), not + " is not recorded");
        assertFalse(matcher.matcher("BashOutput").find(), "only the shell tool itself");
        assertFalse(matcher.matcher("MyBash").find());
        assertFalse(matcher.matcher("mcp__other__mcp__idea__x").find(), "anchored at the start");
    }

    @Test
    @DisplayName("SET-21: only plain server names; nothing that would need escaping in a matcher")
    void serverNamesAreChecked() {
        assertTrue(HookConfig.validServerName("idea"));
        assertTrue(HookConfig.validServerName("my-idea_2"));
        assertFalse(HookConfig.validServerName(""));
        assertFalse(HookConfig.validServerName(".*"));
        assertFalse(HookConfig.validServerName("idea|Bash"));
        assertFalse(HookConfig.validServerName("a b"));
        assertFalse(HookConfig.validServerName("x".repeat(65)));
        assertThrows(IllegalArgumentException.class, () -> HookConfig.toolMatcher("idea.*"));
    }
}
