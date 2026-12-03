package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** IntelliJ's router mode (REC-87): an {@code execute_tool} call read as the tool it runs. */
class RouterCallTest {

    private static HookEvent event(String json) {
        return HookEvents.parse(json);
    }

    @Test
    @DisplayName("U-56: an execute_tool call is read as the tool it runs, with its arguments and IntelliJ's own error text")
    void readsTheRoutedTool() {
        HookEvent routed = event("""
                {"hook_event_name":"PostToolUseFailure","session_id":"s1","tool_use_id":"t1",
                 "tool_name":"mcp__idea__execute_tool",
                 "tool_input":{"command":"xdebug_start_debugger_session --configurationName DebuggingDemoApplication --timeout 60000","projectPath":"C:/p"},
                 "error":"Tool execution failed: [error]: Timed out","duration_ms":60100}""");
        RouterCall.Read read = RouterCall.read(routed);
        assertEquals("xdebug_start_debugger_session --configurationName DebuggingDemoApplication --timeout 60000", read.command());
        HookEvent e = read.event();
        assertEquals("mcp__idea__xdebug_start_debugger_session", e.toolName());
        assertEquals(Map.of("configurationName", "DebuggingDemoApplication", "timeout", 60000L, "projectPath", "C:/p"), e.toolInput());
        assertEquals(new ArrayList<>(List.of("configurationName", "timeout", "projectPath")), new ArrayList<>(e.toolInput().keySet()),
                "the command's order, then execute_tool's own arguments");
        assertEquals("Timed out", e.error());
        assertEquals("t1", e.toolUseId());
        assertEquals(60100, e.durationMs());
        assertEquals("PostToolUseFailure", e.event());

        ToolName name = ToolName.of(e.toolName());
        assertEquals("Start debugging DebuggingDemoApplication", Steps.toolTitle(name, e.toolInput()));
        assertEquals("LAUNCH", Steps.kind(name.tool(), e.toolInput()).name());
    }

    @Test
    @DisplayName("U-57: other calls stay as they came: a direct call, a shell command, an execute_tool without a readable command")
    void leavesOtherCallsAlone() {
        HookEvent direct = event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_list_breakpoints\",\"tool_input\":{}}");
        assertSame(direct, RouterCall.read(direct).event());
        assertNull(RouterCall.read(direct).command());
        HookEvent bash = event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"Bash\",\"tool_input\":{\"command\":\"xdebug_resume --x 1\"}}");
        assertSame(bash, RouterCall.read(bash).event(), "a shell command named like a tool is still a shell command");
        HookEvent empty = event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__execute_tool\",\"tool_input\":{\"command\":\"  \"}}");
        assertSame(empty, RouterCall.read(empty).event());
        HookEvent flagsOnly = event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__execute_tool\",\"tool_input\":{\"command\":\"--line 3\"}}");
        assertSame(flagsOnly, RouterCall.read(flagsOnly).event());
        HookEvent noInput = event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__execute_tool\"}");
        assertSame(noInput, RouterCall.read(noInput).event());
    }

    @Test
    @DisplayName("U-58: the command is split like IntelliJ splits it: quotes group, Windows paths keep their backslashes, values by their look")
    void splitsLikeIntelliJ() {
        assertEquals(List.of("xdebug_set_breakpoint", "--filePath", "C:\\p\\Order Service.java", "--line", "31",
                        "--condition", "qty > 10 && name == \"x\""),
                RouterCall.words("xdebug_set_breakpoint --filePath \"C:\\p\\Order Service.java\" --line 31 "
                        + "--condition 'qty > 10 && name == \"x\"'"));
        assertEquals(List.of("a", "say \"hi\""), RouterCall.words("a \"say \\\"hi\\\"\""), "an escaped quote inside quotes");
        assertEquals(List.of("a", "", "b"), RouterCall.words("a \"\" b"), "an empty quoted value is still a value");
        assertEquals(List.of(), RouterCall.words("   "));

        Map<String, Object> args = RouterCall.arguments(RouterCall.words(
                "--line 31 --enabled false --path '[\"items\",\"[0]\"]' --expression order.total() --depth -1 --broken"));
        assertEquals(31L, args.get("line"));
        assertEquals(Boolean.FALSE, args.get("enabled"));
        assertEquals(List.of("items", "[0]"), args.get("path"));
        assertEquals("order.total()", args.get("expression"));
        assertEquals(-1L, args.get("depth"));
        assertTrue(!args.containsKey("broken"), "a flag without a value is dropped");
        assertEquals("[not json", RouterCall.value("[not json"));
        assertEquals("12345678901234567890", RouterCall.value("12345678901234567890"), "too long for a number: text");

        assertEquals("Timed out", RouterCall.error("MCP error -32603: Tool execution failed: [error]: Timed out"));
        assertEquals("Tool 'xdebug_nope' not found. Available tools: a, b", RouterCall.error("Tool 'xdebug_nope' not found. Available tools: a, b"));
        assertNull(RouterCall.error(null));
    }

    @Test
    @DisplayName("U-59: a routed call's details say it came through execute_tool and show the command")
    void routedLines() {
        ToolName name = ToolName.of("mcp__idea__xdebug_list_breakpoints");
        List<String> details = new ArrayList<>(Steps.toolDetails(name, Map.of(), null, "Claude Code (hooks)"));
        Steps.addRoutedLines(details, name, "xdebug_list_breakpoints");
        int tool = details.indexOf("Tool: xdebug_list_breakpoints");
        assertEquals("Called through: execute_tool (IntelliJ IDEA's router mode)", details.get(tool + 1));
        assertEquals("Command: xdebug_list_breakpoints", details.get(tool + 2));
        assertEquals("Server: idea", details.get(tool + 3));
    }
}
