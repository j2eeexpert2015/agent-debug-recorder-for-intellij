package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepsTest {

    @Test
    void javaFrameTextBecomesQualifiedFrame() {
        assertEquals("com.example.orders.OrderService.quote:24",
                Steps.frame("quote:24, OrderService (com.example.orders)", "OrderService.java", 24));
        assertEquals("demo.App.lambda$main$0:12", Steps.frame("lambda$main$0:12, App (demo)", "App.java", 12));
        assertEquals("App.main:5", Steps.frame("main:5, App", "App.java", 5));
        assertEquals("demo.Order.init:9", Steps.frame("<init>:9, Order (demo)", "Order.java", 9));
    }

    @Test
    void otherFrameTextFallsBackToFileAndLine() {
        assertEquals("OrderService.unknown:7", Steps.frame(null, "OrderService.java", 7));
        assertEquals("OrderService.unknown:7", Steps.frame("something else", "OrderService.java", 7));
        assertEquals("Unknown.unknown:0", Steps.frame(null, null, 0));
    }

    @Test
    void shortWhereKeepsClassMethodAndLine() {
        assertEquals("OrderService.quote:24", Steps.shortWhere("com.example.orders.OrderService.quote:24"));
        assertEquals("App.main:5", Steps.shortWhere("App.main:5"));
        assertEquals("OrderService.unknown:7", Steps.shortWhere("OrderService.unknown:7"));
    }

    @Test
    void pauseDetailsUseTheReportLines() {
        List<String> details = Steps.pauseDetails("\"main\"@1", "demo.App.main:5", "App");
        assertEquals("Thread: main", details.get(0));
        assertEquals("Frames: demo.App.main:5", details.get(1));
        assertTrue(details.contains(Steps.TECH));
    }

    @Test
    void toolKindsFromNames() {
        assertEquals(StepKind.BREAKPOINT, Steps.kind("xdebug_set_breakpoint"));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_evaluate_expression"));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_get_stack_frames"));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_step_over"));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_resume"));
        assertEquals(StepKind.LAUNCH, Steps.kind("xdebug_start_debug_session"));
        assertEquals(StepKind.OTHER, Steps.kind("execute_tool"));
    }

    @Test
    void toolNameSplitsServerAndTool() {
        assertEquals(new ToolName("idea", "xdebug_resume"), ToolName.of("mcp__idea__xdebug_resume"));
        assertEquals(new ToolName("my-server", "do_it"), ToolName.of("mcp__my-server__do_it"));
        assertEquals(new ToolName(null, "Read"), ToolName.of("Read"));
        assertEquals(new ToolName(null, "unknown tool"), ToolName.of(null));
    }

    @Test
    void toolTitleAndDetails() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("filePath", "src/main/java/com/example/OrderService.java");
        input.put("line", 24.0);
        input.put("condition", "qty > 10");
        ToolName name = ToolName.of("mcp__idea__xdebug_set_breakpoint");
        assertEquals("Set breakpoint OrderService.java:24 if qty > 10", Steps.toolTitle(name, input));

        List<String> details = Steps.toolDetails(name, input,
                List.of(Map.of("type", "text", "text", "Breakpoint set")), "Claude Code (hooks)");
        assertTrue(details.contains("  condition: qty > 10"));
        assertTrue(details.contains("Result: Breakpoint set"));
        assertTrue(details.contains("Tool: xdebug_set_breakpoint"));
        assertTrue(details.contains("Server: idea"));
        assertTrue(details.indexOf(Steps.TECH) < details.indexOf("Tool: xdebug_set_breakpoint"));
    }

    @Test
    @DisplayName("U-20: a method read from the code wins over the debugger's frame text")
    void resolvedMethodWins() {
        assertEquals("com.example.BatchPricingService.price:12",
                Steps.frame("com.example.BatchPricingService.price", "whatever 2026.2 shows", "BatchPricingService.java", 12));
        assertEquals("com.example.Order.init:9", Steps.frame("com.example.Order.<init>", null, "Order.java", 9));
        assertEquals("BatchPricingService.unknown:12", Steps.frame(null, null, "BatchPricingService.java", 12));
    }

    @Test
    @DisplayName("U-21: the thread name without the JVM state IntelliJ appends")
    void threadNameWithoutState() {
        assertEquals("main", Steps.threadName("\"main\"@1 in group \"main\": RUNNING"));
        assertEquals("worker-1", Steps.threadName("worker-1: WAIT"));
        assertEquals("main", Steps.threadName("main"));
        assertEquals("", Steps.threadName(null));
    }

    @Test
    @DisplayName("U-22: the raw frame text is kept as a technical line")
    void pauseDetailsKeepFrameText() {
        List<String> details = Steps.pauseDetails("main", "demo.App.main:5", "App", "main:5, App (demo)");
        assertTrue(details.contains("Frame text: main:5, App (demo)"));
        assertTrue(details.indexOf(Steps.TECH) < details.indexOf("Frame text: main:5, App (demo)"));
    }

    @Test
    @DisplayName("U-23: kinds of the IntelliJ MCP tools seen in Test B")
    void kindCatalogue() {
        assertEquals(StepKind.BREAKPOINT, Steps.kind("xdebug_set_breakpoint", Map.of()));
        assertEquals(StepKind.BREAKPOINT, Steps.kind("xdebug_remove_breakpoint", Map.of("owner", "agent")));
        assertEquals(StepKind.LAUNCH, Steps.kind("xdebug_start_debugger_session", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("xdebug_control_session", Map.of("action", "WAIT_FOR_PAUSE")));
        assertEquals(StepKind.OTHER, Steps.kind("xdebug_control_session", Map.of("action", "STOP")));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_control_session", Map.of("action", "STEP_OVER")));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_control_session", Map.of("action", "RESUME")));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_evaluate_expression", Map.of()));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_get_debugger_status", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("get_run_configurations", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("build_project", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("read_file", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("search_text", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("something_new", Map.of()));
    }

    @Test
    @DisplayName("U-24: plain titles for the IntelliJ MCP tools")
    void plainTitles() {
        assertEquals("Start debugging BatchDiscountApp", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_start_debugger_session"),
                Map.of("configurationName", "BatchDiscountApp")));
        assertEquals("Wait for the program to pause", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_control_session"),
                Map.of("action", "WAIT_FOR_PAUSE")));
        assertEquals("Remove the agent's breakpoints", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_remove_breakpoint"),
                Map.of("owner", "agent")));
        assertEquals("Evaluate total", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_evaluate_expression"),
                Map.of("expression", "total")));
        assertEquals("xdebug_new_tool a=1", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_new_tool"), Map.of("a", "1")));
    }

    @Test
    @DisplayName("U-25: a JSON result is shown per field; long variable trees are kept, not cut at 300 characters")
    void resultLinesPerField() {
        String values = "price = 10\n".repeat(60);
        List<String> lines = Steps.resultLines("{\"status\":\"PAUSED\",\"frameValues\":\"" + values.replace("\n", "\\n") + "\"}");
        assertEquals("Result:", lines.get(0));
        assertEquals("  status: PAUSED", lines.get(1));
        assertEquals("  frameValues:", lines.get(2));
        assertEquals(63, lines.size());
        assertEquals(List.of("Result: done"), Steps.resultLines("done"));
    }

    @Test
    @DisplayName("U-26: a failed call shows its error, an interrupted one says so")
    void failedCallDetails() {
        List<String> details = Steps.toolDetails(ToolName.of("mcp__idea__xdebug_start_debugger_session"),
                Map.of("configurationName", "App"), null, "Timed out after 60 s", true, "Claude Code (hooks)");
        assertEquals("Interrupted by the user.", details.get(0));
        assertEquals("Error: Timed out after 60 s", details.get(1));
    }

    @Test
    @DisplayName("U-29: JVM names: lambdas as their method, inner classes with dots, constructors")
    void jvmNames() {
        assertEquals("com.example.BatchPricingService.price:12", Steps.jvmFrame("com.example.BatchPricingService", "price", 12));
        assertEquals("com.example.BatchPricingService.price:12", Steps.jvmFrame("com.example.BatchPricingService", "lambda$price$0", 12));
        assertEquals("demo.Outer.Inner.init:7", Steps.jvmFrame("demo.Outer$Inner", "<init>", 7));
        assertEquals("price", Steps.methodWords("price"));
        assertEquals("a lambda in price", Steps.methodWords("lambda$price$3"));
        assertEquals("the constructor", Steps.methodWords("<init>"));
        assertEquals("the static initializer", Steps.methodWords("<clinit>"));
        assertNull(Steps.parsedFrame("something 2026.2 shows"));
    }

    @Test
    void failedResults() {
        assertTrue(Steps.failed(Map.of("isError", true)));
        assertFalse(Steps.failed(Map.of("isError", false)));
        assertFalse(Steps.failed("text"));
    }

    @Test
    void compactJson() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("a", 1.0);
        value.put("b", List.of("x\"y", true));
        assertEquals("{\"a\":1,\"b\":[\"x\\\"y\",true]}", Steps.json(value));
    }
}
