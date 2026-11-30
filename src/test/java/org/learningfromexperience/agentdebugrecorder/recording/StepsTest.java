package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.Test;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepsTest {

    @Test
    public void javaFrameTextBecomesQualifiedFrame() {
        assertEquals("com.example.orders.OrderService.quote:24",
                Steps.frame("quote:24, OrderService (com.example.orders)", "OrderService.java", 24));
        assertEquals("demo.App.lambda$main$0:12", Steps.frame("lambda$main$0:12, App (demo)", "App.java", 12));
        assertEquals("App.main:5", Steps.frame("main:5, App", "App.java", 5));
        assertEquals("demo.Order.init:9", Steps.frame("<init>:9, Order (demo)", "Order.java", 9));
    }

    @Test
    public void otherFrameTextFallsBackToFileAndLine() {
        assertEquals("OrderService.unknown:7", Steps.frame(null, "OrderService.java", 7));
        assertEquals("OrderService.unknown:7", Steps.frame("something else", "OrderService.java", 7));
        assertEquals("Unknown.unknown:0", Steps.frame(null, null, 0));
    }

    @Test
    public void shortWhereKeepsClassMethodAndLine() {
        assertEquals("OrderService.quote:24", Steps.shortWhere("com.example.orders.OrderService.quote:24"));
        assertEquals("App.main:5", Steps.shortWhere("App.main:5"));
        assertEquals("OrderService.unknown:7", Steps.shortWhere("OrderService.unknown:7"));
    }

    @Test
    public void pauseDetailsUseTheReportLines() {
        List<String> details = Steps.pauseDetails("\"main\"@1", "demo.App.main:5", "App");
        assertEquals("Thread: \"main\"@1", details.get(0));
        assertEquals("Frames: demo.App.main:5", details.get(1));
        assertTrue(details.contains(Steps.TECH));
    }

    @Test
    public void toolKindsFromNames() {
        assertEquals(StepKind.BREAKPOINT, Steps.kind("xdebug_set_breakpoint"));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_evaluate_expression"));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_get_stack_frames"));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_step_over"));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_resume"));
        assertEquals(StepKind.LAUNCH, Steps.kind("xdebug_start_debug_session"));
        assertEquals(StepKind.OTHER, Steps.kind("execute_tool"));
    }

    @Test
    public void toolNameSplitsServerAndTool() {
        assertEquals(new ToolName("idea", "xdebug_resume"), ToolName.of("mcp__idea__xdebug_resume"));
        assertEquals(new ToolName("my-server", "do_it"), ToolName.of("mcp__my-server__do_it"));
        assertEquals(new ToolName(null, "Read"), ToolName.of("Read"));
        assertEquals(new ToolName(null, "unknown tool"), ToolName.of(null));
    }

    @Test
    public void toolTitleAndDetails() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("file", "OrderService.java");
        input.put("line", 24.0);
        input.put("condition", "qty > 10");
        ToolName name = ToolName.of("mcp__idea__xdebug_set_breakpoint");
        assertEquals("xdebug_set_breakpoint file=OrderService.java, line=24", Steps.toolTitle(name, input));

        List<String> details = Steps.toolDetails(name, input,
                List.of(Map.of("type", "text", "text", "Breakpoint set")), "Claude Code (hooks)");
        assertTrue(details.contains("  condition: qty > 10"));
        assertTrue(details.contains("Result: Breakpoint set"));
        assertTrue(details.contains("Tool: xdebug_set_breakpoint"));
        assertTrue(details.contains("Server: idea"));
        assertTrue(details.indexOf(Steps.TECH) < details.indexOf("Tool: xdebug_set_breakpoint"));
    }

    @Test
    public void failedResults() {
        assertTrue(Steps.failed(Map.of("isError", true)));
        assertFalse(Steps.failed(Map.of("isError", false)));
        assertFalse(Steps.failed("text"));
    }

    @Test
    public void compactJson() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("a", 1.0);
        value.put("b", List.of("x\"y", true));
        assertEquals("{\"a\":1,\"b\":[\"x\\\"y\",true]}", Steps.json(value));
    }
}
