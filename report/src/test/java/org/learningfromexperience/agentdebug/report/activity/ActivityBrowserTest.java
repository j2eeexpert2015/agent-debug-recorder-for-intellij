package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.ReportFormat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;

/**
 * The live view page and the HTML report in a real browser: headless Chromium through Playwright, the engine JCEF is
 * built on (Agent Debug Recorder for IntelliJ, 1 Dec 2026; docs/testing.md there). Added in that project, not in the
 * Eclipse original (report/ORIGIN.md). Tag "browser": runs with {@code gradlew :report:browserTest}, never in the
 * ordinary build.
 *
 * <p>What the Java tests can't see: the script runs without errors on a real model, and text an agent or a user typed
 * (prompt, tool arguments, results) stays text, even when it looks like HTML or script.
 */
@Tag("browser")
class ActivityBrowserTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    /** Text that would run script or add an element if it were ever put into the page as HTML. */
    private static final String HOSTILE = "</script><img src=\"x\" onerror=\"window.__pwned=1\"><b id=\"pw\">x</b>"
            + "   ' \" & <!--";

    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stopBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    private static ActivityStore.Investigation investigation(boolean finished) {
        List<ActivityStore.Step> steps = List.of(
                new ActivityStore.Step("LAUNCH", "Debug session started: BatchDiscountApp", "OK",
                        List.of("Observed in the IntelliJ IDEA debugger.", ReportFormat.TECHNICAL_DETAILS,
                                "Tool: xdebug_start_debugger_session", "configurationName: " + HOSTILE),
                        120, "2026-11-30T17:24:42Z", "2026-11-30T17:24:42.120Z"),
                new ActivityStore.Step("BREAKPOINT", "xdebug_set_breakpoint line=11", "FAILED",
                        List.of("Error: " + HOSTILE, ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_set_breakpoint",
                                "condition: \"CUST-0427\".equals(order.customerId())"),
                        739, "2026-11-30T17:23:30Z", "2026-11-30T17:23:31Z"),
                new ActivityStore.Step("STOP", "Paused at BatchPricingService.price:11", "OK",
                        List.of("Thread: \"main\"@1", "Frames: demo.BatchPricingService.price:11 < demo.BatchDiscountApp.main:21",
                                ReportFormat.TECHNICAL_DETAILS, "Session: BatchDiscountApp"),
                        0, "2026-11-30T17:25:00Z", "2026-11-30T17:25:00Z"));
        return new ActivityStore.Investigation("aaaa1111-2222-3333-4444-555566667777", "RECORDED", "Claude Code (hooks)",
                "Why does CUST-0427 get the wrong discount? " + HOSTILE, true, "2026-11-30T17:23:05Z", steps, 0,
                finished ? "ENDED_WITHOUT_FINISH" : null, finished ? "Conclusion " + HOSTILE : null, List.of(),
                null, finished ? "2026-11-30T17:26:57Z" : null,
                finished ? ActivityStore.PROGRAM_ENDED : ActivityStore.PROGRAM_PAUSED,
                finished ? null : "BatchPricingService.price:11", "2026-11-30T17:25:00Z", null,
                "IntelliJ IDEA debugger", null, null);
    }

    /** Opens a page that records script errors and dialogs. */
    private static Page page(List<String> problems) {
        Page page = browser.newPage();
        page.onPageError(error -> problems.add("page error: " + error));
        page.onDialog(dialog -> {
            problems.add("dialog: " + dialog.message());
            dialog.dismiss();
        });
        return page;
    }

    private static void assertNothingInjected(Page page, List<String> problems) {
        assertEquals(List.of(), problems, "no script error and no dialog");
        assertEquals(Boolean.TRUE, page.evaluate("() => window.__pwned === undefined"), "hostile text never ran");
        assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('img[src=\"x\"], b#pw').length")).intValue(),
                "hostile text never became an element");
    }

    @Test
    @DisplayName("BR-01: the HTML report renders in Chromium without errors; typed text stays text")
    void report() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertTrue(((Number) page.evaluate("() => document.getElementById('app').children.length")).intValue() > 0,
                    "the script drew the report");
            assertNothingInjected(page, problems);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BR-02: the live view page takes an update like the plugin sends it, without errors; typed text stays text")
    void liveView() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.shell(false));
            page.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(investigation(false), 0, ZONE)));
            assertTrue(((Number) page.evaluate("() => document.getElementById('app').children.length")).intValue() > 0,
                    "the script drew the live view");
            assertNothingInjected(page, problems);
        } finally {
            page.close();
        }
    }

    /** Every word a reader sees (text and tooltips), without the page's own script and styles. */
    private static String visibleWords(Page page) {
        return (String) page.evaluate("() => { const b = document.body.cloneNode(true);"
                + " b.querySelectorAll('script,style').forEach(e => e.remove());"
                + " const titles = Array.from(document.querySelectorAll('[title]')).map(e => e.getAttribute('title'));"
                + " return b.textContent + ' ' + titles.join(' '); }");
    }

    @Test
    @DisplayName("BR-03: a recorded investigation (IntelliJ) never mentions Eclipse, in the report or the live view")
    void recordedModeSaysNothingAboutEclipse() {
        List<String> problems = new ArrayList<>();
        Page report = page(problems);
        Page live = page(problems);
        try {
            report.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            String words = visibleWords(report);
            assertTrue(!words.contains("Eclipse"), "report: " + around(words, "Eclipse"));

            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(investigation(false), 0, ZONE)));
            words = visibleWords(live);
            assertTrue(!words.contains("Eclipse"), "live view: " + around(words, "Eclipse"));
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            report.close();
            live.close();
        }
    }

    /** The text around the first occurrence of {@code word}, for the failure message. */
    private static String around(String text, String word) {
        int at = text.indexOf(word);
        return at < 0 ? "" : text.substring(Math.max(0, at - 80), Math.min(text.length(), at + 80)).replaceAll("\\s+", " ");
    }
}
