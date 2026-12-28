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
    @DisplayName("U-30: plain titles and kinds for the remaining official debugger tools")
    void remainingTools() {
        assertEquals("Read the variables", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_frame_values"), Map.of("depth", 1.0)));
        assertEquals("Read the variables of frame 2", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_frame_values"), Map.of("frameIndex", 2.0)));
        assertEquals("Read the call stack", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_stack"), Map.of()));
        assertEquals("List threads", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_threads"), Map.of()));
        assertEquals("Read items[0].name", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_value_by_path"),
                Map.of("path", List.of("items", "[0]", "name"))));
        assertEquals("Run to Order.java:30", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_run_to_line"),
                Map.of("filePath", "src/Order.java", "line", 30.0)));
        assertEquals("Set rate = 0.15", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_set_variable"), Map.of("name", "rate", "value", "0.15")));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_get_frame_values", Map.of()));
        assertEquals(StepKind.INSPECT, Steps.kind("xdebug_get_value_by_path", Map.of()));
        assertEquals(StepKind.STEP, Steps.kind("xdebug_run_to_line", Map.of()));
        assertEquals(StepKind.OTHER, Steps.kind("xdebug_set_variable", Map.of()));
    }

    @Test
    @DisplayName("U-32: a set_breakpoint that moves a breakpoint is titled with IntelliJ's words (1 Dec run, steps 4 and 5)")
    void relocatedBreakpoint() {
        ToolName name = ToolName.of("mcp__idea__xdebug_set_breakpoint");
        String base = "line|file://C:/All_GitHub_Desktop/demo/src/main/java/org/x/OrderFileReader.java|";
        Map<String, Object> input = Map.of("breakpointId", base + "25", "line", 24.0,
                "filePath", "java-debugging-demo/src/main/java/org/x/OrderFileReader.java",
                "condition", "line.startsWith(\"CUST-0427\")");
        String response = "{\"breakpointId\":\"" + base + "23\",\"previousBreakpointId\":\"" + base + "25\","
                + "\"message\":\"Relocated line breakpoint to new file/line.\"}";
        String title = Steps.toolTitle(name, input);
        assertEquals("Relocated line breakpoint to OrderFileReader.java:24 (was 26) if line.startsWith(\"CUST-0427\")",
                Steps.resultTitle(name, input, response, title));
        assertEquals(title, Steps.resultTitle(name, input, "{\"message\":\"Breakpoint created.\"}", title));
        assertEquals("Read the call stack", Steps.resultTitle(ToolName.of("mcp__idea__xdebug_get_stack"), Map.of(),
                response, "Read the call stack"));
        assertEquals(List.of("Order.java", "1"), List.of(Steps.breakpointLocation("line|file://C:/a/Order.java|0")));
        assertNull(Steps.breakpointLocation("exception|java.lang.Exception"));
        assertNull(Steps.breakpointLocation(null));
    }

    @Test
    @DisplayName("U-33: breakpoints at start: active ones counted (the live view reads the number), all listed by kind")
    void breakpointsAtStart() {
        Steps.BreakpointAtStart line = new Steps.BreakpointAtStart("Line", "Order.java:24 if qty > 10", true, true);
        Steps.BreakpointAtStart any = new Steps.BreakpointAtStart("Java Exception Breakpoints", "Any exception", false, false);
        Steps.BreakpointAtStart npe = new Steps.BreakpointAtStart("Java Exception Breakpoints", "NullPointerException", true, false);
        assertEquals("Breakpoints at start: 0", Steps.breakpointsAtStartTitle(List.of()));
        assertEquals("Breakpoints at start: 0 active (2 disabled)", Steps.breakpointsAtStartTitle(List.of(any, any)));
        assertEquals("Breakpoints at start: 2 active (1 line, 1 other; 1 disabled)",
                Steps.breakpointsAtStartTitle(List.of(line, any, npe)));
        assertEquals(List.of("Line: Order.java:24 if qty > 10", "Java Exception Breakpoints: Any exception (disabled)"),
                Steps.breakpointsAtStartLines(List.of(line, any)));
    }

    @Test
    @DisplayName("U-34: the call stack keeps the program's frames and counts the JDK and framework ones (Spring, 1 Dec)")
    void foldFrames() {
        List<String> classes = List.of(
                "org.demo.confirmation.AuditClient",
                "org.demo.confirmation.AuditService",
                "java.lang.invoke.DirectMethodHandle$Holder",
                "jdk.internal.reflect.DirectMethodHandleAccessor",
                "org.springframework.aop.framework.ReflectiveMethodInvocation",
                "org.demo.confirmation.AuditService$$SpringCGLIB$$0",
                "org.demo.confirmation.ConfirmationService",
                "org.demo.confirmation.ConfirmationController");
        List<String> formatted = List.of("AuditClient.send:17", "AuditService.recordConfirmation:17", "Holder.invokeVirtual:-1",
                "DirectMethodHandleAccessor.invoke:104", "ReflectiveMethodInvocation.proceed:163",
                "AuditService$$SpringCGLIB$$0.recordConfirmation:-1", "ConfirmationService.confirm:33",
                "ConfirmationController.confirm:21");
        assertEquals(List.of("AuditClient.send:17", "AuditService.recordConfirmation:17", "ConfirmationService.confirm:33",
                        "ConfirmationController.confirm:21", "(4 JDK and framework frames not shown)", "(62 more)"),
                Steps.foldFrames(classes, formatted, 70, 20));
        assertEquals(List.of("AuditClient.send:17", "(4 JDK and framework frames not shown)", "(3 more)"),
                Steps.foldFrames(classes, formatted, 8, 1));
        assertEquals(List.of("HashMap.get:5"),
                Steps.foldFrames(List.of("java.util.HashMap"), List.of("HashMap.get:5"), 1, 20),
                "the top frame stays, also in the JDK");
        assertTrue(Steps.framework("jdk.proxy2.$Proxy122"));
        assertFalse(Steps.framework("org.example.batch.BatchPricingService"));
    }

    @Test
    @DisplayName("U-35: class names: inner classes with a dot, generated ones keep their $")
    void javaNames() {
        assertEquals("demo.Outer.Inner", Steps.javaName("demo.Outer$Inner"));
        assertEquals("$Proxy122", Steps.javaName("$Proxy122"));
        assertEquals("jdk.proxy2.$Proxy122", Steps.javaName("jdk.proxy2.$Proxy122"));
        assertEquals("AuditService$$SpringCGLIB$$0", Steps.javaName("AuditService$$SpringCGLIB$$0"));
    }

    @Test
    @DisplayName("U-36: the conclusion: every turn's reply in order, each under what it answered; background-task message recognised")
    void conclusionAndBackgroundTask() {
        assertEquals("Analysis.", Steps.conclusion(List.<String[]>of(new String[]{null, " Analysis. "})));
        assertEquals("**After your request:**\n\nReady.\n\n**After your follow-up \u201cdone\u201d:**\n\nAnalysis.\n\n"
                        + "**After your follow-up \u201cstop\u201d:**\n\nStopped.",
                Steps.conclusion(List.of(new String[]{null, "Ready."}, new String[]{"your follow-up \u201cdone\u201d", "Analysis."},
                        new String[]{"your follow-up \u201cstop\u201d", " Stopped. "}, new String[]{"your follow-up \u201cx\u201d", " "})));
        assertNull(Steps.conclusion(List.of()));
        assertEquals("Background task completed: Background command \"mvn test\" finished",
                Steps.backgroundTask("<task-notification>\n<task-id>b4</task-id>\n<status>completed</status>\n"
                        + "<summary>Background command \"mvn test\" finished</summary>\n</task-notification>"));
        assertNull(Steps.backgroundTask("stop the debug session"));
        assertNull(Steps.backgroundTask(null));
    }

    @Test
    @DisplayName("U-31: variables as the page's table, columns aligned")
    void variableTable() {
        List<String> t = Steps.variableTable(List.of(new String[]{"rate", "BigDecimal", "0.05"}, new String[]{"order", "", "null"}));
        assertEquals("Variable  Type        Value", t.get(0));
        assertEquals("rate      BigDecimal  0.05", t.get(1));
        assertEquals("order     -           null", t.get(2));
        assertEquals(List.of(), Steps.variableTable(List.of()));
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

    @Test
    @DisplayName("U-50: Claude Code's paste markers are taken out of your prompt; the pasted text stays")
    void pasteTags() {
        assertEquals("In this project, find out why.\n1. Set breakpoints.",
                Steps.withoutPasteTags("\n\n<pasted_content id=\"f459\">\nIn this project, find out why.\n1. Set breakpoints.\n</pasted_content>\n"));
        assertEquals("Look at <b>this</b>", Steps.withoutPasteTags("Look at <b>this</b>"));
        assertNull(Steps.withoutPasteTags(null));
        assertEquals("<pasted_content id=\"x\"></pasted_content>", Steps.withoutPasteTags("<pasted_content id=\"x\"></pasted_content>"),
                "nothing but markers: kept as sent");
    }

    @Test
    @DisplayName("U-51: Claude's shell commands (Bash) as steps: the command on one line, cut at 90 characters; an exit code as the error")
    void shellCommands() {
        ToolName bash = ToolName.of("Bash");
        assertEquals("Shell: curl -s -X POST http://localhost:8085/api/orders/ORD-1001/confirm",
                Steps.toolTitle(bash, java.util.Map.of("command", "curl -s -X POST\n  http://localhost:8085/api/orders/ORD-1001/confirm",
                        "description", "Send the request")));
        String longOne = "./mvnw -B -pl shopflow -Dtest=OrderServiceCheckoutTest -Dsurefire.failIfNoSpecifiedTests=false test 2>&1 | tail -40";
        String title = Steps.toolTitle(bash, java.util.Map.of("command", longOne));
        assertEquals(98, title.length(), title);
        assertTrue(title.endsWith("\u2026"));
        // REC-177: a wait loop is titled by what it does (U-89), not cut
        assertEquals("Shell: wait until localhost:8080 answers (up to 30 checks), then 1 more request", Steps.toolTitle(bash, java.util.Map.of("command",
                "for i in $(seq 1 30); do curl -s -o /dev/null http://localhost:8080/ && break; sleep 5; done; curl -s -o /dev/null -w x")));
        assertEquals("Shell command", Steps.toolTitle(bash, java.util.Map.of()));
        assertEquals(org.learningfromexperience.agentdebug.report.ReportEvent.StepKind.OTHER, Steps.kind("Bash", java.util.Map.of("command", "curl x")));
        java.util.List<String> failed = Steps.toolDetails(bash, java.util.Map.of("command", "curl x"), null, "Exit code 7", false, "Claude Code");
        assertEquals("Error: Exit code 7", failed.get(0));
        assertTrue(failed.contains("Tool: Bash"));
    }

    @Test
    @DisplayName("U-52: the recording names the agent 'agent (Claude)', never bare; the name comes from the hook client")
    void agentNamedWithBrackets() {
        assertEquals("Claude", Steps.agentName("Claude Code"));
        assertEquals("Claude", Steps.agentName("Claude Code (hooks)"));
        assertEquals("GitHub Copilot", Steps.agentName("GitHub Copilot"), "another agent: its own name");
        assertEquals("unknown", Steps.agentName(null));
        assertEquals("agent (Claude)", Steps.AGENT);
        assertEquals("Agent (Claude): Which order fails?", Steps.messageTitle(true, "Which order fails?"));
        assertEquals("You: ORD-1001", Steps.messageTitle(false, "ORD-1001"));
        assertEquals(java.util.List.of("Which order fails?", Steps.TECH, "Message: from agent (Claude), " + Steps.MESSAGE_ANSWER,
                "Source: agent hook, sent by the agent (Claude)"), Steps.messageDetails(true, "Which order fails?", Steps.MESSAGE_ANSWER));
        assertEquals("The agent (Claude) sent SessionEnd with reason clear (/clear).", Steps.sessionEndInWords("clear"));
        for (String kind : java.util.List.of(Steps.MESSAGE_ANSWER, Steps.MESSAGE_PERMISSION, Steps.MESSAGE_FAILED))
            assertFalse(kind.contains("Claude"), kind);
    }

    @Test
    @DisplayName("U-60: titles for a breakpoint removed by its ID and for the other IntelliJ MCP tools (no raw call as a title)")
    void moreToolTitles() {
        String id = "line|file://C:/All_GitHub_Desktop/demo/src/main/java/org/x/ConfirmationService.java|28";
        assertEquals("Remove breakpoint ConfirmationService.java:29", title("xdebug_remove_breakpoint", Map.of("breakpointId", id)));
        assertEquals("ConfirmationService.java:29", Steps.breakpointWhere(id), "IntelliJ counts the line from 0 in the ID");
        assertNull(Steps.breakpointWhere("java-exception|NullPointerException"));
        assertNull(Steps.breakpointWhere("line|file://C:/p/A.java|"));
        assertEquals("Remove breakpoints", title("xdebug_remove_breakpoint", Map.of("breakpointId", "something-else")));
        assertEquals("Remove the agent's breakpoints", title("xdebug_remove_breakpoint", Map.of("owner", "agent")));

        assertEquals("Find files spring-boot-debugging-demo/src/**",
                title("search_file", Map.of("q", "spring-boot-debugging-demo/src/**", "projectPath", "C:/p", "limit", 200L)));
        assertEquals("Search for /confirm\\w+/", title("search_regex", Map.of("q", "confirm\\w+")));
        assertEquals("Find symbol ConfirmationService", title("search_symbol", Map.of("q", "ConfirmationService")));
        assertEquals("List folder spring-boot-debugging-demo/src", title("list_directory_tree", Map.of("directoryPath", "spring-boot-debugging-demo/src")));
        assertEquals("Symbol info at Order.java:12", title("get_symbol_info", Map.of("filePath", "src/Order.java", "line", 12L, "column", 5L)));
        assertEquals("Check problems in Order.java", title("get_file_problems", Map.of("filePath", "src/Order.java")));
        assertEquals("Check problems in 3 files", title("lint_files", Map.of("files", List.of("a.java", "b.java", "c.java"))));
        assertEquals("Reformat Order.java", title("reformat_file", Map.of("files", List.of("src/Order.java"))));
        assertEquals("Rename total to grandTotal", title("rename_refactoring", Map.of("symbolName", "total", "newName", "grandTotal", "pathInProject", "src/Order.java")));
        assertEquals("Open Order.java in the editor", title("open_file_in_editor", Map.of("filePath", "src/Order.java")));
        assertEquals("Create Notes.md", title("create_new_file", Map.of("pathInProject", "docs/Notes.md")));
        assertEquals("Apply a patch", title("apply_patch", Map.of("patch", "...")));
        assertEquals("Run DebuggingDemoApplication", title("execute_run_configuration", Map.of("configurationName", "DebuggingDemoApplication")));
        assertEquals("Call hierarchy of Order#total", title("analyze_calls", Map.of("symbolFqn", "com.acme.Order#total")));
        assertEquals("List project dependencies", title("get_project_dependencies", Map.of()));
        assertEquals("List project modules", title("get_project_modules", Map.of()));
        assertEquals("List open files", title("get_all_open_file_paths", Map.of()));
    }

    private static String title(String tool, Map<String, Object> input) {
        return Steps.toolTitle(ToolName.of("mcp__idea__" + tool), input);
    }

    @Test
    @DisplayName("U-68 (REC-114): titles for Claude Code's other own tools: PowerShell and Monitor commands, Read, Grep, Glob; unknown inputs fall back to the tool and its arguments; long output is cut")
    void agentOwnTools() {
        assertEquals("PowerShell: Invoke-WebRequest http://localhost:8081/api/demo/ready -UseBasicParsing",
                Steps.toolTitle(ToolName.of("PowerShell"), java.util.Map.of("command",
                        "Invoke-WebRequest http://localhost:8081/api/demo/ready\n  -UseBasicParsing")));
        assertEquals("PowerShell command", Steps.toolTitle(ToolName.of("PowerShell"), java.util.Map.of()));
        String longOne = "for ($i = 0; $i -lt 150; $i++) { try { $r = Invoke-WebRequest http://localhost:8081/api/demo/ready } catch { } }";
        String title = Steps.toolTitle(ToolName.of("PowerShell"), java.util.Map.of("command", longOne));
        assertTrue(title.startsWith("PowerShell: for ($i = 0;") && title.endsWith("\u2026") && title.length() <= 102, title);
        assertEquals("Monitor: tail -f app.log", Steps.toolTitle(ToolName.of("Monitor"), java.util.Map.of("command", "tail -f app.log")));
        assertTrue(Steps.toolTitle(ToolName.of("Monitor"), java.util.Map.of("url", "ws://x")).startsWith("Monitor"),
                "no command: the tool and its arguments");
        assertEquals("Read OrderService.java", Steps.toolTitle(ToolName.of("Read"),
                java.util.Map.of("file_path", "C:\\work\\shopflow\\OrderService.java")));
        assertEquals("Search for Idempotency-Key in **/*.java", Steps.toolTitle(ToolName.of("Grep"),
                java.util.Map.of("pattern", "Idempotency-Key", "glob", "**/*.java")));
        assertEquals("Search for placeOrder in checkout", Steps.toolTitle(ToolName.of("Grep"),
                java.util.Map.of("pattern", "placeOrder", "path", "/work/shopflow/checkout")));
        assertEquals("Find files src/**/*.properties", Steps.toolTitle(ToolName.of("Glob"), java.util.Map.of("pattern", "src/**/*.properties")));
        assertTrue(Steps.toolTitle(ToolName.of("LSP"), java.util.Map.of("operation", "findReferences")).startsWith("LSP"));
        for (String own : java.util.List.of("PowerShell", "Monitor", "Read", "Grep", "Glob", "LSP"))
            assertEquals(org.learningfromexperience.agentdebug.report.ReportEvent.StepKind.OTHER,
                    Steps.kind(own, java.util.Map.of("command", "start the app")), own + " is the agent's own work, not a debugger step");

        // A command's long multi-line output is cut to about 3,000 characters, not kept whole; since REC-128 its start
        // and its end are kept, with the number of lines left out between (a Maven run's summary is at its end).
        java.util.List<String> lines = Steps.resultLines("{\"stdout\": \"[INFO] Building\\n" + "line\\n".repeat(2000)
                + "[INFO] Tests run: 2, Failures: 0\\n[INFO] BUILD SUCCESS\"}");
        assertTrue(lines.size() < 1000, "cut: " + lines.size() + " lines");
        assertEquals(java.util.List.of("Result:", "  stdout:", "    [INFO] Building"), lines.subList(0, 3));
        assertEquals("    [INFO] BUILD SUCCESS", lines.get(lines.size() - 1));
        assertTrue(lines.contains("    [INFO] Tests run: 2, Failures: 0"), "the end is kept");
        assertTrue(lines.stream().anyMatch(l -> l.matches("    \\.\\.\\. \\(\\d+ lines not shown\\)")), "the gap is counted");
        assertEquals(java.util.List.of("a", "b"), Steps.headAndTail(java.util.List.of("a", "b"), 3000), "short output whole");
        String flat = Steps.resultLines("x".repeat(5000) + "END").get(0);
        assertTrue(flat.endsWith("END") && flat.contains("characters not shown"), "plain text: start and end");
    }

    @Test
    @DisplayName("U-74 (REC-111): titles for Claude Code's editing tools and IntelliJ's replace_text_in_file; a command's changed files")
    void edits() {
        assertEquals("Edit OrderRepository.java", Steps.toolTitle(ToolName.of("Edit"),
                Map.of("file_path", "C:\\work\\shopflow\\OrderRepository.java", "old_string", "a", "new_string", "b")));
        assertEquals("Edit Order.java (2 changes)", Steps.toolTitle(ToolName.of("MultiEdit"),
                Map.of("file_path", "/w/Order.java", "edits", List.of(Map.of(), Map.of()))));
        assertEquals("Write Notes.md", Steps.toolTitle(ToolName.of("Write"), Map.of("file_path", "/w/Notes.md", "content", "x")));
        assertEquals("Edit analysis.ipynb", Steps.toolTitle(ToolName.of("NotebookEdit"), Map.of("notebook_path", "/w/analysis.ipynb")));
        assertEquals("Change Order.java", Steps.toolTitle(ToolName.of("mcp__idea__replace_text_in_file"),
                Map.of("pathInProject", "src/Order.java")));
        assertEquals(StepKind.OTHER, Steps.kind("Edit", Map.of()), "an edit is the agent's own work, not a debugger step");
        String result = "{\"stdout\":\"2 files changed\",\"staleReadFileStateHint\":\"[This command modified 1 file you've "
                + "previously read: shopflow\\\\src\\\\orders\\\\OrderHistoryService.java. Call Read before editing.]\"}";
        assertEquals(List.of("OrderHistoryService.java"), Steps.changedByCommand(result));
        assertEquals(List.of(), Steps.changedByCommand("{\"stdout\":\"ok\"}"));
        List<String> details = Steps.toolDetails(ToolName.of("Bash"), Map.of("command", "sed -i s/a/b/ x"), result, "Claude Code");
        assertTrue(details.contains("Changed: OrderHistoryService.java"), details.toString());
        assertTrue(details.stream().anyMatch(l -> l.startsWith("Changed files (Claude Code's note on the command): ")));
    }

    @Test
    @DisplayName("U-100 (REC-207, REC-211): a command left running at the answer: the message kind, its words and the port its description or command names; the console output tool's title")
    void leftRunningAndConsoleOutput() {
        assertEquals("answer, waiting for you; 1 background command still running", Steps.answerLeftRunning(1));
        assertEquals("2 background commands still running", Steps.leftRunningWords(2));
        assertEquals("8081", Steps.portNamed("Start ShopFlow normally on port 8081", "./mvnw spring-boot:run"));
        assertEquals("9090", Steps.portNamed("", "java -jar app.jar --server.port=9090"));
        assertEquals("3000", Steps.portNamed(null, "npx serve --port 3000"));
        assertNull(Steps.portNamed("Start ShopFlow", "./mvnw -pl shopflow spring-boot:run"), "none named: nothing guessed");
        assertEquals("Read the program's console output", Steps.toolTitle(ToolName.of("mcp__idea__xdebug_get_process_output"),
                Map.of("sessionId", "s1")));
    }

    @Test
    @DisplayName("U-75 (REC-132): background tasks: the ID a call leaves running, and the notification that ends it")
    void backgroundTasks() {
        assertEquals("bfecjdr27", Steps.backgroundTaskId("Monitor", Map.of("command", "until grep -q x log; do sleep 2; done"),
                "{\"taskId\":\"bfecjdr27\",\"timeoutMs\":120000}"));
        assertEquals("b4", Steps.backgroundTaskId("Bash", Map.of("command", "mvnw verify", "run_in_background", true),
                Map.of("backgroundTaskId", "b4")));
        assertEquals("Monitor", Steps.backgroundTaskId("Monitor", Map.of(), null), "no ID in the result: the tool");
        assertNull(Steps.backgroundTaskId("Bash", Map.of("command", "ls"), "{\"stdout\":\"a\"}"), "not in the background");
        assertEquals("b4", Steps.endedTaskId("<task-notification>\n<task-id>b4</task-id>\n<status>completed</status>\n"
                + "<summary>Background command finished</summary>\n</task-notification>"));
        assertEquals("", Steps.endedTaskId("<task-notification><summary>Monitor \"Wait for test finish\" stream ended</summary>"
                + "</task-notification>"), "ended, no ID");
        assertNull(Steps.endedTaskId("<task-notification><summary>Monitor event: \"Wait for test log\"</summary></task-notification>"),
                "a Monitor's event line: the task goes on");
        assertNull(Steps.endedTaskId("<task-notification><task-id>m1</task-id><status>running</status></task-notification>"));
        assertNull(Steps.endedTaskId("done"), "an ordinary prompt");
    }

    @Test
    @DisplayName("U-76 (REC-134): the permission request reads as a wait for you")
    void permissionTitle() {
        assertEquals("Waiting for your permission: Claude needs your permission to use Bash",
                Steps.permissionTitle("Claude needs your permission\n to use Bash"));
    }

    @Test
    @DisplayName("ST-E1 (REC-150, D11): an edit keeps its texts whole, line by line: old and new text and the file before it, beyond the old 300-character cut; repeated result fields are left out; a text past the limit says how much is missing")
    void editTextsKeptWhole() {
        String body = "        int x = 1;\n".repeat(40);           // 760 characters: cut at 300 before
        String original = "package demo;\n\nclass A {\n" + body + "}\n";
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("file_path", "C:\\p\\A.java");
        input.put("old_string", body);
        input.put("new_string", body.replace("1", "2"));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("filePath", "C:\\p\\A.java");
        response.put("oldString", body);
        response.put("newString", body);
        response.put("originalFile", original);
        response.put("structuredPatch", List.of());
        List<String> d = Steps.toolDetails(ToolName.of("Edit"), input, response, "Claude Code (hooks)");
        assertTrue(d.contains("  old_string:"), "a multi-line text starts its own block");
        assertEquals(80, d.stream().filter("            int x = 1;"::equals).count(),
                "every line of the old text and of the file before it, indented under their names");
        assertTrue(d.contains("  originalFile:") && d.contains("    package demo;") && d.contains("    class A {"));
        assertFalse(d.stream().anyMatch(l -> l.startsWith("  oldString") || l.startsWith("  structuredPatch")),
                "fields that repeat the arguments are left out");
        assertFalse(String.join("\n", d).contains("more characters"), "nothing cut below the limits");

        String huge = "a".repeat(Steps.MAX_EDIT_TEXT + 5);
        List<String> cut = Steps.toolDetails(ToolName.of("Write"), Map.of("file_path", "B.java", "content", huge),
                null, "Claude Code (hooks)");
        assertTrue(cut.contains("  content: " + "a".repeat(Steps.MAX_EDIT_TEXT) + "... (5 more characters)"));

        List<String> read = Steps.toolDetails(ToolName.of("Read"), Map.of("file_path", "x".repeat(400)), null, "Claude Code (hooks)");
        assertTrue(read.stream().anyMatch(l -> l.endsWith("... (100 more characters)")), "other tools keep the old cut");
    }

    @Test
    @DisplayName("U-89 (REC-177, REC-181): a loop that asks a web address until it answers, pausing between tries, is titled by what it does; a loop that sends data, or one without a pause, keeps its command")
    void waitLoopTitles() {
        assertEquals("Shell: wait until localhost:8081 answers (up to 20 checks)", Steps.toolTitle(ToolName.of("Bash"), Map.of("command",
                "for i in $(seq 1 20); do c=$(curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8081/api/demo/ready); [ \"$c\" = 200 ] && break; sleep 3; done")));
        assertEquals("Shell: wait until localhost:8085 answers (up to 30 checks)", Steps.toolTitle(ToolName.of("Bash"), Map.of("command",
                "for i in {1..30}; do curl -s http://localhost:8085/ >/dev/null && break; sleep 1; done")));
        assertEquals("Shell: wait until 127.0.0.1:8080 answers", Steps.toolTitle(ToolName.of("Bash"), Map.of("command",
                "until curl -sf http://127.0.0.1:8080/actuator/health; do sleep 2; done")), "no count: no number");
        assertEquals("PowerShell: wait until localhost:8081 answers (up to 40 checks)", Steps.toolTitle(ToolName.of("PowerShell"), Map.of("command",
                "for ($i = 0; $i -lt 40; $i++) { try { Invoke-WebRequest http://localhost:8081/api/demo/ready -UseBasicParsing; break } catch { Start-Sleep -Seconds 3 } }")));
        assertTrue(Steps.toolTitle(ToolName.of("Bash"), Map.of("command",
                "for i in 1 2 3; do curl -s -X POST http://localhost:8081/api/orders -d '{}'; sleep 1; done")).startsWith("Shell: for i in 1 2 3"),
                "a loop that sends data is not a wait");
        assertTrue(Steps.toolTitle(ToolName.of("Bash"), Map.of("command", "sleep 20; grep -c testFinished run.log")).startsWith("Shell: sleep 20"),
                "no loop and no web address: the command");
        // REC-181: a written-out list counts, and requests after the loop are named
        assertEquals("Shell: wait until localhost:8081 answers (up to 12 checks), then 2 more requests", Steps.toolTitle(ToolName.of("Bash"), Map.of("command",
                "for i in 1 2 3 4 5 6 7 8 9 10 11 12; do r=$(curl -s -m 5 http://localhost:8081/api/demo/ready); case \"$r\" in *READY*) break;; esac; sleep 10; done; echo ---; curl -s http://localhost:8081/api/customers; curl -s \"http://localhost:8081/api/products?region=\"")));
    }

    @Test
    @DisplayName("U-90 (REC-179): Claude Code's Skill tool as a step: \"Load skill <name>\"")
    void skillTitle() {
        assertEquals("Load skill intellij-debugging", Steps.toolTitle(ToolName.of("Skill"), Map.of("skill", "intellij-debugging")));
        assertEquals("Load a skill", Steps.toolTitle(ToolName.of("Skill"), Map.of()));
    }

    @Test
    @DisplayName("U-92 (REC-185): IntelliJ IDEA 2026.3's breakpoint tools: lists of breakpoints (also as JSON text in router mode), exception breakpoints; their kind is BREAKPOINT")
    void listBreakpointTools() {
        ToolName set = ToolName.of("mcp__idea__xdebug_set_breakpoints");
        assertEquals("Set breakpoint LoyaltyPointsCalculator.java:24", Steps.toolTitle(set, Map.of("projectPath", "C:/p",
                "breakpoints", List.of(Map.of("filePath", "C:/p/shopflow/src/main/java/LoyaltyPointsCalculator.java", "line", 24.0)))));
        assertEquals("Set breakpoint DiscountCalculator.java:15 if customer.customerId().equals(\"CUST-0427\")",
                Steps.toolTitle(set, Map.of("breakpoints", List.of(Map.of("filePath", "src/DiscountCalculator.java", "line", 15.0,
                        "condition", "customer.customerId().equals(\"CUST-0427\")")))));
        assertEquals("Set 2 breakpoints: A.java:3, B.java:7", Steps.toolTitle(set,
                Map.of("breakpoints", "[{\"filePath\":\"src/A.java\",\"line\":3},{\"filePath\":\"src/B.java\",\"line\":7}]")), "router mode: JSON text");
        assertEquals("Set breakpoint Order.java:31", Steps.toolTitle(set, Map.of("filePath", "src/Order.java", "line", 31.0)),
                "the refused form, with filePath and line at the top");
        ToolName remove = ToolName.of("mcp__idea__xdebug_remove_breakpoints");
        assertEquals("Remove breakpoints bp#6, bp#7", Steps.toolTitle(remove, Map.of("breakpoints",
                List.of(Map.of("breakpointId", "bp#6", "owner", "agent"), Map.of("breakpointId", "bp#7", "owner", "agent")))));
        assertEquals("Remove breakpoint bp#9", Steps.toolTitle(remove, Map.of("breakpointIds", List.of("bp#9"))));
        assertEquals("Set exception breakpoint DateTimeParseException (caught)", Steps.toolTitle(
                ToolName.of("mcp__idea__jvm_debug_set_exception_breakpoint"), Map.of("exceptionClass", "java.time.format.DateTimeParseException",
                        "notifyCaught", true, "notifyUncaught", false)));
        assertEquals("List exception breakpoints", Steps.toolTitle(ToolName.of("mcp__idea__jvm_debug_list_exception_breakpoints"), Map.of()));
        for (String tool : List.of("xdebug_set_breakpoints", "xdebug_remove_breakpoints", "jvm_debug_set_exception_breakpoint",
                "jvm_debug_list_exception_breakpoints", "jvm_debug_remove_exception_breakpoint"))
            assertEquals(StepKind.BREAKPOINT, Steps.kind(tool, Map.of()), tool);
    }

    @Test
    @DisplayName("U-95 (REC-201): a logpoint's output in a debugger result is kept whole, one line per output with the place it came from, not one JSON line cut at 300 characters; an empty list stays as it was")
    void logpointOutputKept() {
        StringBuilder outputs = new StringBuilder();
        String[] products = {"P-SPEAKER", "P-MOUSE", "P-WEBCAM", "P-BACKPACK", "P-KEYBOARD", "P-WATCH", "P-HUB", "P-HEADPHONES"};
        for (String p : products) {
            if (outputs.length() > 0) outputs.append(',');
            outputs.append("{\"type\":\"TRACEPOINT_OUTPUT\",\"sessionId\":\"ShopFlow\",\"message\":\"Breakpoint reached at ")
                    .append("org.learningfromexperience.shopflow.pricing.PricingService.priceFor(PricingService.java:31)\\nPRICE COMPUTED key=PriceKey[")
                    .append(p).append(", EAST] list=2999.00\"}");
        }
        List<String> lines = Steps.resultLines("{\"status\":\"running\",\"breakpointErrorsTail\":[],\"tracepointOutputsTail\":[" + outputs + "]}");
        assertEquals("  breakpointErrorsTail: []", lines.get(2), "an empty list as before");
        assertEquals("  logpoint output (8):", lines.get(3));
        assertEquals("    PricingService.java:31 \u00b7 PRICE COMPUTED key=PriceKey[P-SPEAKER, EAST] list=2999.00", lines.get(4));
        assertEquals("    PricingService.java:31 \u00b7 PRICE COMPUTED key=PriceKey[P-HEADPHONES, EAST] list=2999.00", lines.get(11));
        assertEquals(12, lines.size(), "all eight, nothing cut");
        assertEquals(List.of("plain text"), Steps.logpointOutput(List.of("plain text")), "a message without the place: as it is");
    }

    @Test
    @DisplayName("U-108 (REC-229): a shell command is kept up to 2,000 characters, so its end (the fixed file copied back) is in the recording; other arguments keep the 300-character cut")
    void longCommandKept() {
        String command = "git checkout -- A.java && ./mvnw test " + "x".repeat(1500) + "; cp /tmp/fixed.java A.java";
        List<String> d = Steps.toolDetails(ToolName.of("Bash"), Map.of("command", command, "description", "d".repeat(400)), null, "Claude Code (hooks)");
        assertTrue(d.contains("  command: " + command), "whole");
        assertTrue(d.stream().anyMatch(l -> l.startsWith("  description: ") && l.endsWith("... (100 more characters)")), "the old cut for others");
        String huge = "y".repeat(Steps.MAX_COMMAND + 7);
        assertTrue(Steps.toolDetails(ToolName.of("Bash"), Map.of("command", huge), null, "Claude Code (hooks)")
                .contains("  command: " + "y".repeat(Steps.MAX_COMMAND) + "... (7 more characters)"));
    }

    @Test
    @DisplayName("U-111 (REC-233): a command of several lines is kept as a block, every line indented under it; one line stays one line")
    void multiLineCommandKept() {
        String command = "./mvnw spring-boot:run > app.log 2>&1 &\nsleep 20\ncurl -s -X POST http://localhost:8080/api/orders -w \"HTTP %{http_code}\"";
        List<String> d = Steps.toolDetails(ToolName.of("Bash"), Map.of("command", command), null, "Claude Code (hooks)");
        int at = d.indexOf("  command:");
        assertTrue(at >= 0, "a block: " + d);
        assertEquals(List.of("    ./mvnw spring-boot:run > app.log 2>&1 &", "    sleep 20",
                "    curl -s -X POST http://localhost:8080/api/orders -w \"HTTP %{http_code}\""), d.subList(at + 1, at + 4));
        assertTrue(Steps.toolDetails(ToolName.of("Bash"), Map.of("command", "mvn test"), null, "Claude Code (hooks)").contains("  command: mvn test"));
    }

    @Test
    @DisplayName("S-60 (REC-256): the output of a run the agent reads from IntelliJ's log is kept in lines, start and end; another file as before")
    void runLogKeptInLines() {
        String log = "Batch finished: 2 customers\r\nCUST-1  2%\r\nCUST-2  17%\r\n";
        Map<String, Object> answer = Map.of("type", "text", "file", Map.of("content", log, "numLines", 3.0));
        List<String> lines = Steps.toolDetails(ToolName.of("Read"), Map.of("file_path", "C:\\tmp\\ij_run__OrderBatch_123.log"), answer, null, false, "Claude Code");
        assertTrue(lines.containsAll(List.of("  content:", "    Batch finished: 2 customers", "    CUST-1  2%", "    CUST-2  17%")), lines.toString());
        assertNull(Steps.runLogLines("C:\\src\\Order.java", answer));
        assertNull(Steps.runLogLines("C:/tmp/ij_run__OrderBatch_123.log", "text only"));
        String longLog = "first line\n" + "x".repeat(60).concat("\n").repeat(200) + "last line";
        List<String> cut = Steps.runLogLines("/tmp/ij_run__OrderBatch_9.log", Map.of("file", Map.of("content", longLog)));
        assertTrue(cut.contains("    first line") && cut.contains("    last line") && String.join("\n", cut).length() < 4_500);
    }

    @Test
    @DisplayName("S-61 (REC-268): what the recorder told the agent about the skill is a step that says who said it and how to turn it off")
    void skillAskedDetails() {
        List<String> told = Steps.skillAskedDetails(false, "agent-debug-recorder"), back = Steps.skillAskedDetails(true, "agent-debug-recorder");
        assertTrue(told.get(0).contains("ran as always") && back.get(0).contains("goes through when it is made again"));
        assertTrue(told.contains("Source: Agent Debug Recorder") && told.toString().contains("agent.debug.recorder.skill.reminder"));
    }

    @Test
    @DisplayName("S-62 (REC-285): a command that stops a process and names the port, or whose pkill pattern is in the background command, stopped it; one that says it is still there, or names another port, did not")
    void stopsBackgroundCommand() {
        String run = "cd shop && mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8080";
        String byPort = "$c = Get-NetTCPConnection -LocalPort 8080 -State Listen; if ($c) { Stop-Process -Id $c.OwningProcess -Force }; if ($s) { \"still listening\" } else { \"port 8080 free\" }";
        assertTrue(Steps.stopsBackground(byPort, "", "listening pid 8896\nport 8080 free", run, "8080"));
        assertFalse(Steps.stopsBackground(byPort, "", "still listening", run, "8080"));
        assertFalse(Steps.stopsBackground(byPort, "", "Stop-Process : Access is denied", run, "8080"));
        assertFalse(Steps.stopsBackground(byPort, "", "port 8080 free", run, "8081"));
        assertFalse(Steps.stopsBackground(byPort, "", "port 8080 free", run, null));
        assertTrue(Steps.stopsBackground("taskkill //F //PID 5772", "Stop the shop on port 8080", "SUCCESS", run, "8080"));
        assertFalse(Steps.stopsBackground("taskkill //F //PID 8080", "Stop the shop", "SUCCESS", "npm run dev", "3000"));
        assertFalse(Steps.stopsBackground("kill -0 5772", "Is the shop on port 8080 alive", "", run, "8080"));
        assertFalse(Steps.stopsBackground("curl -s http://localhost:8080/api/products", "", "[]", run, "8080"));
        assertTrue(Steps.stopsBackground("pkill -f spring-boot:run", "", "", run, null));
        assertTrue(Steps.stopsBackground("sleep 1; pkill -9 -f 'mvn spring-boot:run'", "", "", run, null));
        assertFalse(Steps.stopsBackground("pkill -f node", "", "", run, null));
    }
}
