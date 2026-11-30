package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.ReportFormat;

/**
 * The page drawn by one script for the Agent Activity view and the HTML report (29 Nov 2026). The drawing itself is
 * checked in a browser (docs/design/activity-layout.md); these tests pin what Java promises the script: the page,
 * the update call, the model and the self-contained report with its no-script fallback.
 */
class ActivityAppTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private static ActivityStore.Step step(String kind, String title, String status, long ms, String start, String end,
                                           String... details) {
        return new ActivityStore.Step(kind, title, status, List.of(details), ms, start, end);
    }

    private static ActivityStore.Investigation inv(boolean finished, List<ActivityStore.Step> steps) {
        return new ActivityStore.Investigation("eef84716-1111-2222-3333-444455556666", "NORMAL", "claude-code 2.1.332",
                "Why is the <b>total</b> wrong?", true, "2026-11-29T08:31:30Z", steps, 0, finished ? "FINISHED" : null,
                finished ? "The rate is **0**." : null, finished ? List.of("Removed own breakpoint OrderService:24") : List.of(),
                finished ? "C:/r/OrdersApplication-v1.html" : null, finished ? "2026-11-29T08:31:52Z" : null,
                finished ? ActivityStore.PROGRAM_ENDED : ActivityStore.PROGRAM_PAUSED, finished ? null : "OrderService.quote:24",
                "2026-11-29T08:31:50Z",
                finished ? "{\"title\":\"Rate is 0\",\"trackedValue\":{\"name\":\"rate\",\"expected\":\"10\",\"actual\":\"0\"}}" : null,
                "eclipse-debugger 0.1.8", "claude-sonnet-5-5", "low");
    }

    private static List<ActivityStore.Step> steps(boolean running) {
        return List.of(
                step("LAUNCH", "Started application in debug mode: OrdersApplication", "OK", 685,
                        "2026-11-29T08:31:34Z", "2026-11-29T08:31:34.685Z", "Started a new JVM in debug mode.",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: start_java_application"),
                running ? step("INSPECT", "Expanded variable: order", "RUNNING", 0, "2026-11-29T08:31:40Z", null)
                        : step("STOP", "Paused at breakpoint: OrderService.quote, line 24", "OK", 55,
                        "2026-11-29T08:31:37Z", "2026-11-29T08:31:37.055Z", "Thread: main (index 0)",
                        "Frames: OrderService.quote:24  <  OrderController.quote:31", "",
                        "Variable    Type    Value", "--------    ----    -----", "rate        int     0",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: wait_for_stop"));
    }

    @Test
    @DisplayName("AA-U1: the view's page has the script and the update entry point, light unless dark was chosen")
    void aaU1() {
        String light = ActivityApp.shell(false), dark = ActivityApp.shell(true);
        assertTrue(light.startsWith("<!DOCTYPE html>"));
        assertTrue(light.contains("function adUpdate(") && light.contains("function adToast("), "what ActivityPanel calls");
        assertTrue(light.contains("<body class=\"light\">"), "light by default");
        assertTrue(dark.contains("<body>"), "dark when chosen");
        assertTrue(light.contains("id=\"top\"") && light.contains("id=\"app\"") && light.contains("id=\"pop\""));
    }

    @Test
    @DisplayName("AA-U2: an update is one adUpdate call with the model; '<' never appears raw")
    void aaU2() {
        String js = ActivityApp.update(inv(false, steps(true)), 0, ZONE);
        assertTrue(js.startsWith("adUpdate({") && js.endsWith("});"), js);
        assertTrue(js.contains("\"live\":true") && js.contains("\"id\":\"eef84716-1111-2222-3333-444455556666\""), js);
        assertFalse(js.contains("<"), "every '<' escaped, so the model is safe in a script: " + js);
        assertTrue(js.contains("\\u003cb\\u003etotal"), "the request, escaped: " + js);
        assertTrue(js.contains("\"program\":\"PAUSED\"") && js.contains("\"programWhere\":\"OrderService.quote:24\""), js);
        assertTrue(js.contains("\"status\":\"RUNNING\"") && js.contains("\"lastActivity\":"), js);
        String running = js.substring(js.indexOf("\"title\":\"Expanded variable: order\""));
        assertFalse(running.substring(0, running.indexOf('}')).contains("\"end\""), "a running step has no end");
        assertTrue(ActivityApp.update(null, 2, ZONE).equals("adUpdate({\"live\":true,\"dropped\":2,\"none\":true});"));
    }

    @Test
    @DisplayName("AA-U3: the report is one file: the model inside, nothing loaded, a no-script fallback, light by default")
    void aaU3() {
        String html = ActivityApp.report(inv(true, steps(false)), 0, ZONE, "Agentic Debugger for Eclipse");
        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertTrue(html.contains("<title>Debugging OrdersApplication - debugging session report - 14:01:30</title>"), html);
        assertTrue(html.contains("<body class=\"light\">"), "light by default");
        assertTrue(html.contains("window.AD_MODEL={\"live\":false"), "the final model inside");
        assertTrue(html.contains("\"analysis\":{\"title\":\"Rate is 0\""), "the agent's findings, re-written as JSON");
        assertFalse(html.contains("\"lastActivity\""), "no receive time: a report rebuilt from its events comes out the same");
        assertFalse(html.contains("\"hasReport\":true"), "no Open report button inside the report itself");
        assertFalse(html.contains("<link") || html.contains(" src=\""), "nothing linked or loaded");
        assertFalse(html.contains("<b>total</b>"), "the request escaped everywhere");
        int noscript = html.indexOf("<noscript>");
        assertTrue(noscript > 0 && html.indexOf("</noscript>") > noscript, "the earlier page as the no-script fallback");
        String fallback = html.substring(noscript, html.indexOf("</noscript>"));
        assertTrue(fallback.contains("<span class=\"lbl\">Request") && fallback.contains("<h2>From the agent</h2>"),
                "what the trials' REPORT CHECK looks for");
        assertFalse(fallback.contains("<script"), "no script in the fallback");
    }

    @Test
    @DisplayName("AA-U4: the script ships next to the class and has no literal that would end the script element")
    void aaU4() {
        String page = ActivityApp.shell(false);
        String script = page.substring(page.lastIndexOf("<script>") + 8, page.lastIndexOf("</script>"));
        assertFalse(script.contains("</script") || script.contains("<!--"), "the script must not close itself");
        assertTrue(script.contains("function rows(") && script.contains("function callMap("), "call log, call path");
        assertTrue(script.contains("adCall('stop')") && script.contains("openReport") && script.contains("adCall('open'")
                && script.contains("copyReportPath"), "the actions ActivityPanel answers");
    }

    @Test
    @DisplayName("AA-U5: the live model names the report file for the end notice; a report never names it")
    void aaU5() {
        String live = ActivityApp.update(inv(true, steps(false)), 0, ZONE);
        assertTrue(live.contains("\"hasReport\":true") && live.contains("\"reportPath\":\"C:/r/OrdersApplication-v1.html\""), live);
        assertFalse(ActivityApp.update(inv(false, steps(true)), 0, ZONE).contains("reportPath"), "no report yet");
        assertFalse(ActivityApp.report(inv(true, steps(false)), 0, ZONE, "Agentic Debugger for Eclipse").contains("\"reportPath\""),
                "not inside the report itself");
    }
}
