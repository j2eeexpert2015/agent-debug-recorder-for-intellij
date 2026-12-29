package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * built on (Agent Debug Recorder for IntelliJ, 1 Dec 2026; docs/testing/testing.md there). Added in that project, not in the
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

    /**
     * The sizes the page gets in an IntelliJ editor tab (docs/developer/tools/ide-view-simulator.html shows the same); 700 and
     * 855 px are Ayan's tab of 1 Dec, which the Eclipse layout of 1 Dec (two columns from 760 px) now covers.
     */
    private static final int[][] TAB_SIZES = {{510, 418}, {700, 520}, {855, 520}, {1023, 418}, {1363, 618}, {1580, 730},
            {1918, 968}};

    /** Problems a reader would see: the page scrolling sideways, or a status, time or title that is cut off. */
    private static final String LAYOUT_PROBLEMS = "() => {const bad=[];const root=document.scrollingElement;"
            + "if(root.scrollWidth>root.clientWidth+1)bad.push('page scrolls sideways');"
            + "for(const sel of ['.stage .ns .tx','table.c td','.phd b','.phd2 b','.lg .d','.lg .t','.nowbar .tm','.blk .at']){"
            + "document.querySelectorAll(sel).forEach(e=>{if(e.offsetParent===null)return;const cs=getComputedStyle(e);"
            + "if(e.scrollWidth>e.clientWidth+1&&(cs.overflow!=='visible'||cs.textOverflow==='ellipsis'))bad.push(sel+': '+e.textContent.trim().slice(0,40));});}"
            + "document.querySelectorAll('.lcol,.rcol,#tcb,#dbg').forEach(e=>{if(e.scrollWidth>e.clientWidth+1&&getComputedStyle(e).overflowX!=='visible')"
            + "bad.push('sideways in '+(e.id||e.className));});return bad;}";

    private static ActivityStore.Investigation finishedWithTable() {
        ActivityStore.Investigation i = investigation(true);
        return new ActivityStore.Investigation(i.id(), i.mode(), i.client(), i.request(), i.requestExact(), i.startedAt(),
                i.steps(), i.droppedSteps(), "FINISHED", "The tier is \"GOLD \".\n\n| Value | Seen at runtime |\n|---|---|\n"
                + "| `rate` | `0.05` |\n\n```\nCUST-0427,GOLD ,175.00\n```", i.cleanup(), i.reportFile(), i.finishedAt(),
                i.program(), i.programWhere(), i.lastActivity(), i.analysis(), i.skill(), i.model(), "medium");
    }

    /**
     * Fails with what the page looks like when the tab bar is missing, instead of a click timing out: the script errors,
     * whether the page holds the tabs script at all, and the state the tabs code reads (1 Dec 2026, BR-04/06/07 on
     * Ayan's machine).
     */
    private static void assertTabBar(Page page, String html, List<String> problems, String at) {
        if (((Number) page.evaluate("() => document.querySelectorAll('#avbar').length")).intValue() == 1) return;
        Object state = page.evaluate("() => JSON.stringify({body: document.body.className, M: typeof window.M,"
                + " mode: window.M ? window.M.mode : null, draw: typeof window.draw, avIn: window.__avIn,"
                + " scripts: document.scripts.length, app: (document.getElementById('app') || {innerHTML: 'no #app'})"
                + ".innerHTML.slice(0, 300)})");
        throw new AssertionError(at + ": no tab bar (#avbar). Page has the tabs script: " + html.contains("TABS=[")
                + ", page length " + html.length() + ", script errors " + problems + ", state " + state);
    }

    @Test
    @DisplayName("BR-04: at every editor-tab size nothing is cut off or scrolls sideways; the conclusion comes first")
    void editorTabSizes() throws Exception {
        java.nio.file.Path shots = java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "screenshots"));
        String report = ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ");
        String live = "window.adAction=function(){return '';};" + ActivityApp.update(investigation(false), 0, ZONE);
        for (int[] size : TAB_SIZES) {
            String at = size[0] + "x" + size[1];
            for (boolean isReport : new boolean[]{true, false}) {
                List<String> problems = new ArrayList<>();
                Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(size[0], size[1]));
                page.onPageError(error -> problems.add("page error: " + error));
                try {
                    if (isReport) page.setContent(report);
                    else {
                        page.setContent(ActivityApp.shell(false));
                        page.addScriptTag(new Page.AddScriptTagOptions().setContent(live));
                    }
                    page.evaluate("() => {const e=document.getElementById('endn');if(e)e.remove();}");
                    assertTabBar(page, isReport ? report : live, problems, (isReport ? "report " : "live view ") + at);
                    page.click(ONE_PAGE);   // this test is about the one-page view; BR-06 the tabs
                    @SuppressWarnings("unchecked")
                    List<String> bad = (List<String>) page.evaluate(LAYOUT_PROBLEMS);
                    problems.addAll(bad);
                    if (isReport) {
                        assertEquals(Boolean.TRUE, page.evaluate("() => {const f=document.getElementById('fin'),a=document.getElementById('ad');"
                                + "return !!f&&!!f.closest('.rcol')&&!!(f.compareDocumentPosition(a)&Node.DOCUMENT_POSITION_FOLLOWING);}"),
                                at + ": the conclusion is at the top of the right column");
                        assertEquals(1, ((Number) page.evaluate("() => document.querySelectorAll('#fin table.mdt').length")).intValue(),
                                at + ": the agent's Markdown table is a table");
                    }
                    page.screenshot(new Page.ScreenshotOptions().setPath(shots.resolve((isReport ? "report-" : "live-") + at + ".png")));
                    assertEquals(List.of(), problems, (isReport ? "report " : "live view ") + at);
                } finally {
                    page.close();
                }
            }
        }
    }

    @Test
    @DisplayName("BR-05: the breakpoint count reads the agent's calls (\"Seen in the IntelliJ debugger\") and active breakpoints at start")
    void breakpointCountReadsMergedChanges() {
        List<String> problems = new ArrayList<>();
        Page live = page(problems);
        try {
            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(investigation(false), 0, ZONE)));
            String steps = "[{title:'Breakpoints at start: 0 active (2 disabled)',reader:['Java Exception Breakpoints: Any exception (disabled)']},"
                    + "{title:'Set breakpoint A.java:12',reader:['Seen in the IntelliJ debugger:','  Breakpoint added: A.java:12',"
                    + "'  Breakpoint changed: A.java:12 if x']},"
                    + "{title:'Set breakpoint B.java:3',reader:['Seen in the IntelliJ debugger:','  Breakpoint added: B.java:3']}]";
            assertEquals(2, ((Number) live.evaluate("() => bpCount(" + steps + ")")).intValue(), "two set by the agent");
            assertEquals(0, ((Number) live.evaluate("() => bpCount([{title:'Breakpoints at start: 2 active (2 line, 0 other)',reader:[]},"
                    + "{title:\"Remove the agent's breakpoints\",reader:['  Breakpoint removed: A','  Breakpoint removed: B']}])")).intValue(),
                    "both removed");
            assertEquals(1, ((Number) live.evaluate("() => bpCount([{title:'Breakpoint added: C.java:5',reader:['C.java:5']}])")).intValue(),
                    "a change of yours is still its own step");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-09: a long wait reads in hours, and the call log's duration column grows instead of pushing the page sideways")
    void longWaitInTheCallLog() {
        List<String> problems = new ArrayList<>();
        Page live = browser.newPage(new Browser.NewPageOptions().setViewportSize(855, 520));
        live.onPageError(error -> problems.add("page error: " + error));
        try {
            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(investigation(false), 0, ZONE)));
            assertEquals("1 min 29 s", live.evaluate("() => dur(89000)"), "under an hour: minutes and seconds");
            assertEquals("18 h 41 min", live.evaluate("() => dur((18*3600+41*60+56)*1000)"), "an hour or more: hours and minutes");
            assertEquals("100 h 0 min", live.evaluate("() => dur(100*3600*1000)"), "days of waiting stay in hours");
            live.click(ONE_PAGE);
            // the recording's last pause was on 30 Nov, so the Idle row at the end has waited many hours
            assertEquals(Boolean.TRUE, live.evaluate("() => Array.from(document.querySelectorAll('.lg .c-idle .d')).some(d => / h /.test(d.textContent))"),
                    "the last Idle row reads in hours");
            assertEquals(List.of(), live.evaluate("() => Array.from(document.querySelectorAll('.lg .d'))"
                    + ".filter(d => d.offsetParent!==null && d.scrollWidth>d.clientWidth+1).map(d => d.textContent)"),
                    "no duration is wider than its column");
            assertEquals(Boolean.TRUE, live.evaluate("() => document.scrollingElement.scrollWidth<=document.scrollingElement.clientWidth+1"),
                    "the page doesn't scroll sideways");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    /** Tabs in Ayan's order (1 Dec 2026), each with the one part of the page it shows. */
    /** The tabs of the Eclipse page taken over in v0.3-26 (Ayan, 1 Dec 21:35), and the parts each one shows. */
    // REC-157: in IntelliJ recordings Agent details is shown in the Overview, not as a tab of its own
    // REC-187, REC-189 (0.5.1): the Overview last; the agent's and the run's details are inside it (no #ag in IntelliJ)
    private static final String[][] TABS = {{"Timeline", "#dbg"},
            {"Communication and Call Log", "#ad .p1l,#ad .p1r"},
            {"Runtime Sequence", "#rs"}, {"Prompt", "#hd .prompt"}, {"Conclusion", "#cc"}, {"Overview", "#ov"}};
    /** The One page | Tabs switch, and a tab by its name (the page's buttons have no IDs of their own). */
    private static final String ONE_PAGE = "#avbar .avsw button:has-text('One Page')";

    private static String tab(String name) {
        return "#avbar .avt:has-text('" + name + "')";
    }

    @Test
    @DisplayName("BR-06: tabs (the Eclipse page's set): by default for a recording, one part per tab, nothing cut off at any size")
    void tabs() {
        String report = ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ");
        // the tool window at the bottom (wide and low), Ayan's tab, a laptop editor tab, a separate window
        for (int[] size : new int[][]{{1300, 280}, {855, 520}, {1023, 418}, {1600, 900}}) {
            String at = size[0] + "x" + size[1];
            List<String> problems = new ArrayList<>();
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(size[0], size[1]));
            page.onPageError(error -> problems.add("page error: " + error));
            try {
                page.setContent(report);
                assertTabBar(page, report, problems, "tabs " + at);
                // REC-187: Overview last; Changes & validation only when the agent changed code (not in this recording)
                assertEquals(List.of("Timeline", "Communication and Call Log", "Runtime Sequence", "Prompt", "Changes & Validation", "Conclusion", "Overview"),
                        page.evaluate("() => Array.from(document.querySelectorAll('#avbar .avt')).map(b => b.firstChild.textContent)"),
                        at + ": the tabs, in order, shown by default for a recording");
                for (String[] tab : TABS) {
                    page.click(tab(tab[0]));
                    String shown = (String) page.evaluate("() => ['#ov','#ad .p1l','#dbg','#ad .p1r','#rs','#cc','#hd .prompt','#ag']"
                            + ".filter(s => {const e=document.querySelector(s);return e&&e.offsetParent!==null&&e.offsetHeight>0;}).join(',')");
                    assertEquals(tab[1], shown, at + ": tab " + tab[0] + " shows its own part only");
                    @SuppressWarnings("unchecked")
                    List<String> bad = (List<String>) page.evaluate(LAYOUT_PROBLEMS);
                    for (String b : bad) problems.add(tab[0] + ": " + b);
                }
                page.click(ONE_PAGE);
                assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#avbar .avt').length")).intValue(),
                        at + ": One page hides the tabs");
                assertEquals(Boolean.TRUE, page.evaluate("() => document.getElementById('dbg').offsetParent!==null"
                        + "&&document.getElementById('cc').offsetParent!==null"), at + ": and shows every part again");
                assertEquals(List.of(), problems, "tabs " + at);
            } finally {
                page.close();
            }
        }
    }

    /** Where the message arrow starts and ends, against the diagram's boxes: "ok" when both ends touch a box. */
    private static final String ARROW_ENDS = "() => {const l=document.querySelector('#wire line');if(!l)return 'no arrow';"
            + "const st=document.getElementById('stage').getBoundingClientRect();"
            + "const xs=[+l.getAttribute('x1')+st.left,+l.getAttribute('x2')+st.left];"
            + "const boxes=Array.from(document.querySelectorAll('.stage .nd')).map(n=>n.getBoundingClientRect());"
            + "return xs.every(x=>boxes.some(b=>x>=b.left-4&&x<=b.right+4))?'ok':'arrow ends off the boxes: '+xs.map(Math.round);}";

    @Test
    @DisplayName("BR-07: the message arrow reaches its boxes after the window is resized and after a tab change (1 Dec 16:34)")
    void arrowFollowsTheDiagram() {
        List<String> problems = new ArrayList<>();
        Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(900, 400));
        page.onPageError(error -> problems.add("page error: " + error));
        try {
            String report = ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ");
            page.setContent(report);
            assertTabBar(page, report, problems, "arrow");
            page.click(tab("Communication and call log"));
            // a replayed message, standing still, so the arrow stays drawn
            page.evaluate("() => {animOn=false;for(let i=rplRows().length-1;i>=0;i--){rplShow(i);if(document.querySelector('#wire line'))break;}}");
            assertEquals("ok", page.evaluate(ARROW_ENDS), "drawn in the tab");
            page.setViewportSize(1357, 400);
            page.waitForTimeout(300);
            assertEquals("ok", page.evaluate(ARROW_ENDS), "after the window grew");
            page.click(tab("Timeline"));
            page.setViewportSize(1000, 400);
            page.click(tab("Communication and call log"));
            assertEquals("ok", page.evaluate(ARROW_ENDS), "after a tab change at another size");
            page.click(ONE_PAGE);
            page.setViewportSize(1400, 500);
            page.waitForTimeout(300);
            assertEquals("ok", page.evaluate(ARROW_ENDS), "in the one-page view too");
            assertEquals(List.of(), problems);
        } finally {
            page.close();
        }
    }

    /** The live investigation with one more step and the program in the given state. */
    private static ActivityStore.Investigation liveWith(ActivityStore.Step extra, String program) {
        ActivityStore.Investigation i = investigation(false);
        List<ActivityStore.Step> steps = new ArrayList<>(i.steps());
        if (extra != null) steps.add(extra);
        return new ActivityStore.Investigation(i.id(), i.mode(), i.client(), i.request(), i.requestExact(), i.startedAt(),
                steps, i.droppedSteps(), null, null, i.cleanup(), i.reportFile(), null, program, null, i.lastActivity(),
                i.analysis(), i.skill(), i.model(), i.effort());
    }

    /** A message as the recorder writes it since v0.3-34 ("Message: from agent (Claude), ..." or "Message: from you, ..."). */
    private static ActivityStore.Step messageStep(boolean fromClaude, String text, String status, String kind) {
        return messageStep(fromClaude, text, status, kind, "2026-11-30T17:25:10Z");
    }

    /** The same, at the given time (the live view only lets a message glow for two minutes after it). */
    private static ActivityStore.Step messageStep(boolean fromClaude, String text, String status, String kind, String at) {
        return new ActivityStore.Step("OTHER", (fromClaude ? "Agent (Claude): " : "You: ") + text, status,
                List.of(text, ReportFormat.TECHNICAL_DETAILS, "Message: " + (fromClaude ? "from agent (Claude), " : "from you, ") + kind,
                        "Source: agent hook, sent by the agent (Claude)"), 0, at, at);
    }

    private static Page liveView(List<String> problems, ActivityStore.Investigation inv) {
        Page live = page(problems);
        live.setContent(ActivityApp.shell(false));
        live.addScriptTag(new Page.AddScriptTagOptions()
                .setContent("window.adAction=function(){return '';};" + ActivityApp.update(inv, 0, ZONE)));
        return live;
    }

    @Test
    @DisplayName("BR-08: the status line says who has to act, from the newest message; never 'working' for ever")
    void agentLifecycleStatus() {
        Object[][] cases = {
                {messageStep(true, "Please send the request.", "INFO", "answer, waiting for you"), "AGENT (CLAUDE) ANSWERED"},
                {messageStep(true, "Claude needs your permission to use Bash", "INFO", "asks for your permission"), "NEEDS YOU"},
                {messageStep(true, "The turn ended with an API error: rate_limit.", "FAILED", "turn failed"), "TURN FAILED"},
                {messageStep(false, "done, I sent it", "INFO", "your reply"), "AGENT WORKING"},
                {null, "NO ACTIVITY"}};   // the steps are from 30 Nov: long without any event
        for (Object[] c : cases) {
            List<String> problems = new ArrayList<>();
            Page live = liveView(problems, liveWith((ActivityStore.Step) c[0], ActivityStore.PROGRAM_RUNNING));
            try {
                String top = (String) live.evaluate("() => document.getElementById('top').innerText");
                assertTrue(top.contains((String) c[1]), c[1] + " in: " + top);
                if (!"AGENT WORKING".equals(c[1])) assertFalse(top.contains("AGENT WORKING"), "not 'working' here: " + top);
                assertEquals(List.of(), problems);
            } finally {
                live.close();
            }
        }
    }

    @Test
    @DisplayName("BR-10: the conversation in the Timeline: Claude red, you blue, only the newest glows, live only; INFO cyan")
    void conversationInTheTimeline() {
        ActivityStore.Investigation base = liveWith(messageStep(false, "Why is the total wrong?", "INFO", "your prompt"),
                ActivityStore.PROGRAM_RUNNING);
        List<ActivityStore.Step> steps = new ArrayList<>(base.steps());
        steps.add(0, new ActivityStore.Step("BREAKPOINT", "Breakpoints at start: 0 active", "INFO",
                List.of("No breakpoints.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"),
                0, "2026-11-30T17:23:05Z", "2026-11-30T17:23:05Z"));
        String justNow = java.time.Instant.now().toString(); // the newest message glows only for two minutes
        steps.add(messageStep(true, "Please send the request and tell me.", "INFO", "answer, waiting for you", justNow));
        ActivityStore.Investigation inv = new ActivityStore.Investigation(base.id(), base.mode(), base.client(), base.request(),
                base.requestExact(), base.startedAt(), steps, base.droppedSteps(), null, null, base.cleanup(), base.reportFile(),
                null, ActivityStore.PROGRAM_RUNNING, null, base.lastActivity(), base.analysis(), base.skill(), base.model(), base.effort());
        List<String> problems = new ArrayList<>();
        Page live = liveView(problems, inv);
        try {
            live.click(tab("Timeline"));
            assertEquals(List.of("cv y|YOU", "cv c glow|AGENT"), live.evaluate("() => Array.from(document.querySelectorAll('#dbg tr.cv'))"
                    + ".map(r => r.className.trim() + '|' + r.querySelector('.st').textContent)"));
            assertEquals("Please send the request and tell me.", live.evaluate("() => document.querySelector('#dbg tr.cv.c .msg').textContent"));
            assertEquals("rgb(220, 38, 38)", live.evaluate("() => getComputedStyle(document.querySelector('#dbg tr.cv.c .st')).backgroundColor"));
            assertEquals("rgb(29, 78, 216)", live.evaluate("() => getComputedStyle(document.querySelector('#dbg tr.cv.y .st')).backgroundColor"));
            assertEquals("rgb(8, 145, 178)", live.evaluate("() => getComputedStyle(document.querySelector('#dbg .st.info')).backgroundColor"),
                    "INFO is cyan, not grey");
            assertEquals(Boolean.TRUE, live.evaluate("() => /waiting for you/.test(document.querySelector('#dbg tr.cv.glow .cvh').textContent)"));
            assertEquals(0, ((Number) live.evaluate("() => Array.from(document.querySelectorAll('#logsc li .m'))"
                    + ".filter(e => /^(You|Agent \\(Claude\\)):/.test(e.textContent)).length")).intValue(), "messages are not calls in the call log");
            assertEquals(List.of(), problems);
        } finally {
            live.close();
        }
        // the saved report: the same colours and tags, nothing glows (Claude's answer at its time, before the finish)
        steps.set(steps.size() - 1, messageStep(true, "Please send the request and tell me.", "INFO", "answer, waiting for you"));
        Page report = page(problems);
        try {
            report.setContent(ActivityApp.report(new ActivityStore.Investigation(inv.id(), inv.mode(), inv.client(), inv.request(),
                    inv.requestExact(), inv.startedAt(), steps, inv.droppedSteps(), "FINISHED", "Please send the request and tell me.",
                    List.of(), inv.reportFile(), "2026-11-30T17:26:00Z", ActivityStore.PROGRAM_RUNNING, null, inv.lastActivity(),
                    inv.analysis(), inv.skill(), inv.model(), inv.effort()), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            report.click(tab("Timeline"));
            assertEquals(2L, ((Number) report.evaluate("() => document.querySelectorAll('#dbg tr.cv').length")).longValue());
            assertEquals(0L, ((Number) report.evaluate("() => document.querySelectorAll('#dbg tr.cv.glow').length")).longValue());
            assertEquals(List.of(), problems);
        } finally {
            report.close();
        }
    }

    /** The live investigation (or a finished report of it) with these steps added at the end. */
    private static ActivityStore.Investigation with(List<ActivityStore.Step> extra, boolean finished) {
        ActivityStore.Investigation i = liveWith(null, ActivityStore.PROGRAM_RUNNING);
        List<ActivityStore.Step> steps = new ArrayList<>(i.steps());
        steps.addAll(extra);
        return new ActivityStore.Investigation(i.id(), i.mode(), i.client(), i.request(), i.requestExact(), i.startedAt(),
                steps, i.droppedSteps(), finished ? "FINISHED" : null, finished ? "Answer." : null, List.of(), i.reportFile(),
                finished ? "2026-11-30T17:26:00Z" : null, ActivityStore.PROGRAM_RUNNING, null, i.lastActivity(), i.analysis(),
                i.skill(), i.model(), i.effort());
    }

    private static ActivityStore.Step observed(String title, String line, String at) {
        return new ActivityStore.Step("LAUNCH", title, "OK", List.of("Session: App", line, ReportFormat.TECHNICAL_DETAILS,
                "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0, at, at);
    }

    @Test
    @DisplayName("BR-11: a report says AGENT (CLAUDE) ANSWERED until it is finished; the live AGENT (CLAUDE) ANSWERED stops blinking once something newer happens; the late-launch line shows in the Timeline")
    void claudeAnsweredAndLateLaunch() {
        ActivityStore.Step answer = messageStep(true, "I could not start it.", "INFO", "answer, waiting for you");
        ActivityStore.Step late = observed("Debug session started: App",
                "Started 223 s after the launch call from the agent (Claude) timed out.", "2026-11-30T17:25:20Z");
        ActivityStore.Step end = new ActivityStore.Step("OTHER", "Investigation ended (from recorder - Mark as Finished)", "INFO",
                List.of("The investigation ended here.", ReportFormat.TECHNICAL_DETAILS, "Source: Agent Debug Recorder"), 0,
                "2026-11-30T17:26:00Z", "2026-11-30T17:26:00Z");
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(with(List.of(answer), true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            String top = (String) page.evaluate("() => document.getElementById('top').innerText");
            assertTrue(top.contains("AGENT (CLAUDE) ANSWERED") && !top.contains("FINISHED"), "written at Claude's answer: " + top);
            page.setContent(ActivityApp.report(with(List.of(answer, late, end), true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            top = (String) page.evaluate("() => document.getElementById('top').innerText");
            assertTrue(top.contains("FINISHED") && !top.contains("ANSWERED"), "finished: " + top);
            page.click(tab("Timeline"));
            assertEquals(Boolean.TRUE, page.evaluate("() => Array.from(document.querySelectorAll('#dbg tr')).some(r => "
                    + "r.innerText.includes('Debug session started: App') && r.innerText.includes('223 s after the launch call from the agent (Claude) timed out'))"),
                    "the late-launch line under the step");
            assertEquals(List.of(), problems);
        } finally {
            page.close();
        }
        // live: Claude's answer blinks while it is the newest thing, and stops once something newer happens
        java.time.Instant now = java.time.Instant.now();
        ActivityStore.Step recentAnswer = messageStep(true, "I could not start it.", "INFO", "answer, waiting for you",
                now.minusSeconds(30).toString());
        ActivityStore.Step recentLate = observed("Debug session started: App",
                "Started 223 s after the launch call from the agent (Claude) timed out.", now.minusSeconds(5).toString());
        Page blinking = liveView(problems, with(List.of(recentAnswer), false));
        try {
            assertEquals(1, ((Number) blinking.evaluate("() => document.querySelectorAll('.nowbar .chip .ldot').length")).intValue(),
                    "AGENT (CLAUDE) ANSWERED blinks while the answer is the newest thing");
        } finally {
            blinking.close();
        }
        Page live = liveView(problems, with(List.of(recentAnswer, recentLate), false));
        try {
            String top = (String) live.evaluate("() => document.getElementById('top').innerText");
            assertTrue(top.contains("AGENT (CLAUDE) ANSWERED") && !top.contains("YOUR TURN"), top);
            assertEquals(0, ((Number) live.evaluate("() => document.querySelectorAll('.nowbar .chip .ldot').length")).intValue(),
                    "no blinking once something newer than Claude's message happened");
            assertEquals(0, ((Number) live.evaluate("() => document.querySelectorAll('#dbg tr.cv.glow').length")).intValue());
            assertEquals(List.of(), problems);
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-12: IntelliJ's backgrounds and fonts: Inter and JetBrains Mono load from the page itself, white or #1E1F22 page (Ayan, 2 Dec 2026)")
    void intellijBackgroundsAndFonts() {
        List<String> problems = new ArrayList<>();
        for (boolean dark : new boolean[]{false, true}) {
            Page page = page(problems);
            try {
                page.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ", dark));
                page.evaluate("() => document.fonts.ready");
                assertEquals(dark ? "rgb(30, 31, 34)" : "rgb(255, 255, 255)",
                        page.evaluate("() => getComputedStyle(document.body).backgroundColor"));
                assertEquals(Boolean.TRUE, page.evaluate("() => getComputedStyle(document.body).fontFamily.startsWith('Inter')"));
                assertEquals(Boolean.TRUE, page.evaluate("() => document.fonts.check('13px Inter') && document.fonts.check('600 13px Inter')"
                        + " && document.fonts.check('13px \"JetBrains Mono\"')"), "the embedded fonts are there");
                assertEquals(Boolean.TRUE, page.evaluate("() => Array.from(document.fonts).filter(f => f.status === 'loaded')"
                        + ".some(f => f.family.replace(/\"/g, '') === 'Inter')"), "Inter loaded from the page");
                assertEquals(List.of(), problems);
            } finally {
                page.close();
            }
        }
    }

    /** IntelliJ's launch pipeline as the recorder writes it (v0.3-31): steps without details while open. */
    private static List<ActivityStore.Step> launchSteps(java.time.Instant now, boolean callTimedOut, boolean done) {
        String t = ReportFormat.TECHNICAL_DETAILS;
        List<ActivityStore.Step> steps = new ArrayList<>();
        steps.add(callTimedOut || done
                ? new ActivityStore.Step("LAUNCH", "Start debugging App", "FAILED", List.of("Error: The operation timed out.",
                "Timeout asked for: none (IntelliJ's documented default for this tool is 60 s); the call ended after 1 min 2 s.", t,
                "Tool: xdebug_start_debugger_session"), 62_000, now.minusSeconds(70).toString(), now.minusSeconds(8).toString())
                : new ActivityStore.Step("LAUNCH", "Start debugging App", "RUNNING", List.of(), -1, now.minusSeconds(50).toString(), null));
        if (!done) {
            steps.add(new ActivityStore.Step("OTHER", "IntelliJ launch: App (Debug)", "RUNNING", List.of(), -1, now.minusSeconds(49).toString(), null));
            steps.add(new ActivityStore.Step("OTHER", "Build before launch: App", "RUNNING", List.of(), -1, now.minusSeconds(48).toString(), null));
            return steps;
        }
        String src = "Source: IntelliJ IDEA run and build events, observed by Agent Debug Recorder";
        steps.add(new ActivityStore.Step("OTHER", "IntelliJ launch: App (Debug)", "OK", List.of("IntelliJ started it 3 min 43 s after scheduling it.",
                t, "Activity: launch", src), 223_000, now.minusSeconds(69).toString(), now.plusSeconds(154).toString()));
        steps.add(new ActivityStore.Step("OTHER", "Build before launch: App", "OK", List.of("Build finished without errors. Took 3 min 38 s.",
                "Linked to the launch by IntelliJ's execution id.", t, "Activity: build", src), 218_000,
                now.minusSeconds(68).toString(), now.plusSeconds(150).toString()));
        steps.add(new ActivityStore.Step("LAUNCH", "Debug session started: App", "OK", List.of("Session: App",
                // the wording before v0.3-34, as older reports have it: still shown
                "Started 3 min 2 s after Claude's launch call for it timed out.", t, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"),
                0, now.plusSeconds(155).toString(), now.plusSeconds(155).toString()));
        return steps;
    }

    @Test
    @DisplayName("BR-13: while IntelliJ builds before a launch, the status line says what Claude, IntelliJ, the build and the debugger are doing; the report keeps the steps")
    void launchPipeline() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        Page live = liveView(problems, with(launchSteps(now, false, false), false));
        try {
            assertEquals(Boolean.TRUE, live.evaluate("() => document.querySelector('.nowbar .chip').innerText.includes('BUILDING')"));
            String rows = (String) live.evaluate("() => document.querySelector('#nowh .lrows').innerText");
            for (String part : List.of("Agent (Claude)", "Waiting for the launch result", "IntelliJ", "Launch scheduled", "not started yet",
                    "Build", "Running for", "no further progress reported", "Debugger", "Not started yet"))
                assertTrue(rows.contains(part), part + " in: " + rows);
        } finally {
            live.close();
        }
        Page timedOut = liveView(problems, with(launchSteps(now, true, false), false));
        try {
            String rows = (String) timedOut.evaluate("() => document.querySelector('#nowh .lrows').innerText");
            assertTrue(rows.contains("Its launch call ended after 1 min 2 s (The operation timed out.); IntelliJ went on"), rows);
            assertTrue(rows.contains("Running for"), "the timeout does not end the build: " + rows);
            assertEquals(Boolean.TRUE, timedOut.evaluate("() => document.querySelector('.nowbar .chip').innerText.includes('BUILDING')"));
        } finally {
            timedOut.close();
        }
        Page report = page(problems);
        try {
            // before the report's finish (17:26), so every step is in it
            report.setContent(ActivityApp.report(with(launchSteps(java.time.Instant.parse("2026-11-30T17:20:00Z"), false, true), true),
                    0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertEquals(0, ((Number) report.evaluate("() => document.querySelectorAll('.lrows').length")).intValue(),
                    "a finished report has no live status rows");
            report.click(tab("Timeline"));
            String timeline = (String) report.evaluate("() => document.getElementById('dbg').innerText");
            for (String part : List.of("IntelliJ launch: App (Debug)", "Build before launch: App", "Debug session started: App"))
                assertTrue(timeline.contains(part), part + " in the Timeline");
            assertEquals(List.of(), problems);
        } finally {
            report.close();
        }
    }

    @Test
    @DisplayName("BR-14: a running shell command is SHELL, not an MCP message; Claude's answer shows as the Conclusion while the investigation is open; the tab row wraps")
    void shellAndLiveConclusion() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        ActivityStore.Step shell = new ActivityStore.Step("OTHER", "Shell: curl -s http://localhost:8080/", "RUNNING", List.of(), -1,
                now.minusSeconds(40).toString(), null);
        Page live = liveView(problems, with(List.of(shell), false));
        try {
            assertEquals(Boolean.TRUE, live.evaluate("() => document.querySelector('.nowbar .chip').innerText.includes('SHELL')"));
            assertTrue(((String) live.evaluate("() => document.querySelector('.nowbar').innerText")).contains("curl -s http://localhost:8080/"));
            assertEquals(Boolean.TRUE, live.evaluate("() => document.getElementById('n-agent').classList.contains('busy')"),
                    "PERF-2: the diagram's state is kept while its tab is hidden");
            live.click(tab("Communication and call log"));   // PERF-2: a hidden tab's call log is built when opened
            assertEquals(Boolean.FALSE, live.evaluate("() => document.getElementById('p1log').innerText.includes('Shell:')"),
                    "not an MCP message in the call log");
            assertEquals(Boolean.FALSE, live.evaluate("() => document.getElementById('n-mcp').classList.contains('busy')"),
                    "the MCP server is not busy with a shell command");
            assertEquals(Boolean.TRUE, live.evaluate("() => document.getElementById('n-agent').classList.contains('busy')"));
            // v0.3-38a: on failure, say which rules for the tab row the page has (it failed once on Ayan's machine and not here)
            String why = (String) live.evaluate("() => { var out = []; for (const sh of document.styleSheets) { var n = 0;"
                    + " for (const r of sh.cssRules) { n++; if (r.cssText.indexOf('avtabs') >= 0) out.push(r.cssText.slice(0, 160)); }"
                    + " out.push('rules: ' + n); } out.push('width: ' + innerWidth + ', body: ' + document.body.className); return out.join(' || '); }");
            assertEquals("wrap", live.evaluate("() => getComputedStyle(document.querySelector('#avbar .avtabs')).flexWrap"), why);
        } finally {
            live.close();
        }
        ActivityStore.Step answer = messageStep(true, "The order ORD-1001 is confirmed twice.", "INFO", "answer, waiting for you",
                now.minusSeconds(5).toString());
        Page answered = liveView(problems, with(List.of(answer), false));
        try {
            answered.click(tab("Conclusion"));
            String conclusion = (String) answered.evaluate("() => document.getElementById('cc').innerText");
            assertTrue(conclusion.contains("The order ORD-1001 is confirmed twice."), conclusion);
            assertTrue(conclusion.contains("The investigation is still open"), conclusion);
            assertTrue(conclusion.contains("Answer of the agent (Claude) at"), conclusion);
            assertEquals(List.of(), problems);
        } finally {
            answered.close();
        }
    }

    @Test
    @DisplayName("BR-15: the page names the agent as 'agent (Claude)', never bare, also for a report written before v0.3-34")
    void agentNamedWithBrackets() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        // before v0.3-34 the recorder wrote "Claude: ..." and "Message: from Claude, Claude's answer, waiting for you"
        ActivityStore.Step old = new ActivityStore.Step("OTHER", "Claude: Please send the request.", "INFO",
                List.of("Please send the request.", ReportFormat.TECHNICAL_DETAILS, "Message: from Claude, Claude's answer, waiting for you",
                        "Source: agent hook, sent by Claude Code"), 0, now.minusSeconds(5).toString(), now.minusSeconds(5).toString());
        for (ActivityStore.Step answer : List.of(old,
                messageStep(true, "Please send the request.", "INFO", "answer, waiting for you", now.minusSeconds(5).toString()))) {
            Page live = liveView(problems, with(List.of(answer), false));
            try {
                String top = (String) live.evaluate("() => document.getElementById('top').innerText");
                assertTrue(top.contains("AGENT (CLAUDE) ANSWERED") && top.contains("Agent (Claude) answered at"), top);
                live.click(tab("Timeline"));
                String timeline = (String) live.evaluate("() => document.getElementById('dbg').textContent");
                assertTrue(timeline.contains("Agent (Claude) \u2192 you"), timeline);
                assertEquals(List.of(), problems);
            } finally {
                live.close();
            }
        }
    }

    @Test
    @DisplayName("BR-16: nothing is remembered: a page opens in Tabs on the Timeline (REC-187) whatever was chosen before, and a new investigation goes back to it")
    void nothingRemembered() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        Page live = liveView(problems, with(List.of(messageStep(true, "Done.", "INFO", "answer, waiting for you", now.minusSeconds(5).toString())), false));
        try {
            live.evaluate("() => { try { localStorage.setItem('adView', 'page'); localStorage.setItem('adTab', 'cc'); } catch (e) {} }");
            live.click(tab("Conclusion"));
            assertEquals(Boolean.TRUE, live.evaluate("() => document.body.classList.contains('av-cc')"));
            // the next investigation (another id) starts on the Timeline again (REC-187, Ayan 8 Dec 23:04)
            ActivityStore.Investigation base = with(List.of(), false);
            ActivityStore.Investigation next = new ActivityStore.Investigation("bbbb1111-2222-3333-4444-555566667777", base.mode(),
                    base.client(), base.request(), base.requestExact(), base.startedAt(), base.steps(), base.droppedSteps(), null, null,
                    base.cleanup(), base.reportFile(), null, base.program(), null, base.lastActivity(), base.analysis(), base.skill(),
                    base.model(), base.effort());
            live.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(next, 0, ZONE)));
            assertEquals(Boolean.TRUE, live.evaluate("() => document.body.classList.contains('av') && document.body.classList.contains('av-tl')"));
        } finally {
            live.close();
        }
        Page again = liveView(problems, with(List.of(), false));
        try {
            assertEquals(Boolean.TRUE, again.evaluate("() => document.body.classList.contains('av') && document.body.classList.contains('av-tl')"),
                    "a stored choice from before v0.3-36 is ignored");
            assertEquals(List.of(), problems);
        } finally {
            again.close();
        }
    }

    @Test
    @DisplayName("BR-17: a long message folds at 8 whole lines with 'show all', opens and folds again; a short one has no button")
    void longMessageFolds() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        String longText = String.join("\n", java.util.Collections.nCopies(14, "The cause is the audit call that marks the transaction rollback-only."));
        Page live = liveView(problems, with(List.of(
                messageStep(false, "Short prompt", "INFO", "your prompt", now.minusSeconds(60).toString()),
                messageStep(true, longText, "INFO", "answer, waiting for you", now.minusSeconds(5).toString())), false));
        try {
            live.click(tab("Timeline"));   // the live view opens on the Overview (Ayan, 7 Dec 23:13)
            String q = "() => Array.from(document.querySelectorAll('#p2b tr.cv')).map(r => r.querySelector('.msg').className"
                    + " + '|' + (r.querySelector('.mm') ? r.querySelector('.mm').textContent : '-'))";
            assertEquals(List.of("msg|-", "msg clip|show all \u25be"), live.evaluate(q));
            Number shown = (Number) live.evaluate("() => document.querySelectorAll('#p2b .msg.clip .mt')[0].clientHeight");
            Number line = (Number) live.evaluate("() => parseFloat(getComputedStyle(document.querySelector('#p2b .mt')).lineHeight)");
            assertEquals(8 * line.doubleValue(), shown.doubleValue(), 1.0, "exactly 8 lines, no part of a 9th");
            live.click("#p2b .mm");
            assertEquals(List.of("msg|-", "msg|show less \u25b4"), live.evaluate(q));
            live.waitForTimeout(1500);   // stays open across the live view's redraws
            assertEquals(List.of("msg|-", "msg|show less \u25b4"), live.evaluate(q));
            live.click("#p2b .mm");
            assertEquals(List.of("msg|-", "msg clip|show all \u25be"), live.evaluate(q));
            assertEquals(List.of(), problems);
        } finally {
            live.close();
        }
    }

    /** The investigation with a report file, as IntelliJ's live view gives it once the report is written (v0.3-38). */
    private static ActivityStore.Investigation withReportFile(ActivityStore.Investigation b, String file) {
        return new ActivityStore.Investigation(b.id(), b.mode(), b.client(), b.request(), b.requestExact(), b.startedAt(),
                b.steps(), b.droppedSteps(), b.outcome(), b.conclusion(), b.cleanup(), file, b.finishedAt(), b.program(),
                b.programWhere(), b.lastActivity(), b.analysis(), b.skill(), b.model(), b.effort());
    }

    @Test
    @DisplayName("BR-18: IntelliJ's live view: the agent's answer as Markdown (bubble and Conclusion, whole), your prompt as text; Open report and the red Stop Recording button reach IntelliJ; none in a saved report")
    void markdownAndLiveButtons() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        String answer = "## Root cause\n\nThe **audit** call in `AuditService` rolls back.\n\n| Pause | Line |\n|---|---|\n| 1 | 29 |\n\nLast line <script>x</script>";
        ActivityStore.Investigation inv = withReportFile(with(List.of(
                messageStep(false, "Find **why** ORD-1001 fails", "INFO", "your prompt", now.minusSeconds(60).toString()),
                messageStep(true, answer, "INFO", "answer, waiting for you", now.minusSeconds(5).toString())), false),
                "C:/demo/debug-reports/DebuggingDemoApplication-v1.html");
        Page live = page(problems);
        try {
            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions().setContent(
                    "window.__calls=[];window.adAction=function(n){window.__calls.push(n);return '';};" + ActivityApp.update(inv, 0, ZONE)));
            String bubbles = (String) live.evaluate("() => Array.from(document.querySelectorAll('#p2b tr.cv .mt')).map(m => m.innerHTML).join('|||')");
            String[] parts = bubbles.split("\\|\\|\\|");
            assertTrue(parts[0].contains("**why**") && !parts[0].contains("<b>"), "your prompt stays text: " + parts[0]);
            assertTrue(parts[1].contains("<h4>Root cause</h4>") && parts[1].contains("<b>audit</b>") && parts[1].contains("<code>AuditService</code>")
                    && parts[1].contains("<table class=\"mdt\">") && !parts[1].contains("<script>"), "the answer as Markdown: " + parts[1]);
            live.click(tab("Conclusion"));
            String conclusion = (String) live.evaluate("() => document.getElementById('cc').innerText");
            assertTrue(conclusion.contains("Root cause") && conclusion.contains("Last line"), "the whole answer, not its first line: " + conclusion);
            String top = (String) live.evaluate("() => document.getElementById('top').innerText");
            assertTrue(top.contains("Open report") && top.contains("Stop Recording"), top);
            Object red = live.evaluate("() => getComputedStyle(document.querySelector('#top .ijb.end')).color");
            assertTrue(List.of("rgb(229, 87, 101)", "rgb(219, 92, 92)").contains(red),
                    "Stop Recording is red, like the title bar's stop square (IntelliJ's red, light or dark): " + red);
            live.click("#top .ijb >> text=Open report");
            live.click("#top .ijb.end");
            assertEquals(List.of("openReport", "stopRecording"), live.evaluate("() => window.__calls"));
            assertEquals(List.of(), problems);
        } finally {
            live.close();
        }
        Page report = page(problems);
        try {
            report.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertEquals(0, ((Number) report.evaluate("() => document.querySelectorAll('.ijb').length")).intValue(),
                    "a saved report has no IntelliJ buttons");
            assertEquals(List.of(), problems);
        } finally {
            report.close();
        }
    }

    private static ActivityStore.Investigation steps(int count, java.time.Instant now) {
        return steps(count, now, false);
    }

    private static ActivityStore.Investigation steps(int count, java.time.Instant now, boolean finished) {
        List<ActivityStore.Step> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            java.time.Instant t = now.minusSeconds(400 - i * 4L);
            list.add(new ActivityStore.Step("OTHER", "Step " + i, "OK", List.of(), 0, t.toString(), t.plusMillis(50).toString()));
        }
        return with(list, finished);
    }

    @Test
    @DisplayName("BR-19: in Tabs on Timeline a new row scrolls the page to it when you were at the bottom; scrolled up, the page stays; Follow off, never")
    void timelineFollows() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        for (String mode : List.of("bottom", "up", "off")) {
            Page live = liveView(problems, steps(40, now));
            try {
                live.evaluate("() => avSet(null, 'tl')");   // the live view opens on the Overview
                live.setViewportSize(1000, 700);
                live.waitForTimeout(200);
                if (mode.equals("up")) live.evaluate("() => window.scrollTo(0, 200)");
                else live.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
                if (mode.equals("off")) live.evaluate("() => { follow = false; }");
                live.waitForTimeout(200);
                double before = ((Number) live.evaluate("() => window.scrollY")).doubleValue();
                live.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(43, now), 0, ZONE)));
                live.waitForTimeout(1200);
                double after = ((Number) live.evaluate("() => window.scrollY")).doubleValue();
                double bottom = ((Number) live.evaluate("() => document.documentElement.scrollHeight - window.innerHeight")).doubleValue();
                if (mode.equals("bottom")) assertEquals(bottom, after, 2.0, "followed to the new row");
                else assertEquals(before, after, 2.0, mode + ": the page stays where it was");
            } finally {
                live.close();
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("BR-20: each tab keeps its place: back on Timeline live with Follow you land on the newest row; left while reading, or in a report, where you were")
    void tabsKeepTheirPlace() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        for (String mode : List.of("live-bottom", "live-reading", "report")) {
            Page p = mode.equals("report") ? page(problems) : liveView(problems, steps(40, now));
            try {
                if (mode.equals("report")) p.setContent(ActivityApp.report(steps(40, now), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
                p.setViewportSize(1000, 700);
                p.evaluate("() => avSet('tabs', 'tl')");
                p.waitForTimeout(200);
                if (mode.equals("live-bottom")) p.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
                else p.evaluate("() => window.scrollTo(0, 300)");
                p.waitForTimeout(200);
                p.evaluate("() => avSet(null, 'cc')");
                if (mode.equals("live-bottom")) {   // rows arrive while you are on another tab
                    p.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(46, now), 0, ZONE)));
                    p.waitForTimeout(300);
                }
                p.evaluate("() => avSet(null, 'tl')");
                p.waitForTimeout(300);
                double y = ((Number) p.evaluate("() => window.scrollY")).doubleValue();
                double bottom = ((Number) p.evaluate("() => document.documentElement.scrollHeight - window.innerHeight")).doubleValue();
                assertTrue(bottom > 400, mode + ": the Timeline is long enough to scroll (" + bottom + ")");
                if (mode.equals("live-bottom")) assertEquals(bottom, y, 2.0, "back at the newest row");
                else assertEquals(300, y, 2.0, mode + ": back where you left it");
            } finally {
                p.close();
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("BR-22: IntelliJ's end window after Stop Recording says \"Recording stopped\", not \"Investigation ended\"")
    void endWindowAfterStopRecording() {
        List<String> problems = new ArrayList<>();
        Page live = page(problems);
        try {
            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions().setContent("window.adAction=function(){return '';};"
                    + ActivityApp.update(steps(5, java.time.Instant.now()), 0, ZONE)));
            live.evaluate("() => { D.steps.push({kind:'OTHER',title:'Recording stopped (from recorder - Stop Recording)',status:'INFO',"
                    + "details:[],durationMs:0}); D.outcome='ENDED_WITHOUT_FINISH'; D.finish=D.finish||60000; endNotice(); }");
            String card = (String) live.evaluate("() => document.getElementById('endn').innerText");
            assertTrue(card.contains("Recording stopped") && card.contains("You stopped the recording") && !card.contains("Investigation ended"), card);
            assertEquals(List.of(), problems);
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-23 (REC-113): the end window's 'took' leaves out the time the agent waited for you, and names the recording's length")
    void tookLeavesOutYourTime() {
        List<String> problems = new ArrayList<>();
        // Answer at 17:25:10, the debugger's event at 17:30, your reply at 17:40:10: 15 minutes were yours.
        ActivityStore.Investigation inv = with(List.of(
                messageStep(true, "Found it.", "INFO", "answer, waiting for you", "2026-11-30T17:25:10Z"),
                observed("Program ended: App", "Exit code 0", "2026-11-30T17:30:00Z"),
                messageStep(false, "Thanks.", "INFO", "your reply", "2026-11-30T17:40:10Z")), false);
        Page live = liveView(problems, inv);
        try {
            assertEquals(900000.0, ((Number) live.evaluate("() => waitedForYou()")).doubleValue(), "17:25:10 to 17:40:10");
            live.evaluate("() => { D.outcome='FINISHED'; D.finish=D.steps[D.steps.length-1].end+5000; endNotice(); }");
            String card = (String) live.evaluate("() => document.getElementById('endn').innerText");
            assertTrue(card.contains("recording 17 min"), card);
            assertTrue(card.contains("2 min"), "17 min 10 s of recording, 15 min of it yours: " + card);
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-31 (REC-131): once the agent answered, the end window shows the debugging up to that answer, the recording's length in brackets")
    void endWindowDebuggingTime() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = with(List.of(
                messageStep(true, "Found it.", "INFO", "answer, waiting for you", "2026-11-30T17:25:10Z"),
                new ActivityStore.Step("OTHER", "When the agent (Claude) answered: program running", "INFO",
                        List.of("The debug session is still on.", ReportFormat.TECHNICAL_DETAILS,
                                "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0,
                        "2026-11-30T17:25:10Z", "2026-11-30T17:25:10Z")), false);
        Page live = liveView(problems, inv);
        try {
            assertTrue(((Number) live.evaluate("() => firstAnswer()")).intValue() >= 0, "the answer is found");
            live.evaluate("() => { D.outcome='FINISHED'; D.finish=D.steps[firstAnswer()].start+17*60000; endNotice(); }");
            String card = (String) live.evaluate("() => document.getElementById('endn').innerText");
            // The fixture starts 2 min 5 s before the answer: 2 min 5 s of debugging, 19 min 5 s of recording.
            assertTrue(card.contains("2 min 5 s") && card.contains("debugging (recording ran 19 min 5 s)"), card);
            assertFalse(card.contains("took"), card);
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-32 (fix3b): the debugging time is in the top bar and under the prompt; the end window says the answer's time, not the end of the recording")
    void debuggingTimeShown() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = with(List.of(
                messageStep(true, "Found it.", "INFO", "answer, waiting for you", "2026-11-30T17:25:10Z"),
                new ActivityStore.Step("OTHER", "When the agent (Claude) answered: program running", "INFO",
                        List.of("The debug session is still on.", ReportFormat.TECHNICAL_DETAILS,
                                "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0,
                        "2026-11-30T17:25:10Z", "2026-11-30T17:25:10Z")), false);
        Page live = liveView(problems, inv);
        try {
            // Recording ended 17 minutes after the answer (as BR-31): 2 min 5 s of debugging, 19 min 5 s of recording.
            live.evaluate("() => { D.outcome='FINISHED'; D.finish=D.steps[firstAnswer()].start+17*60000; M.finishedAt=M.startedAt+D.finish; }");
            String line = (String) live.evaluate("() => debugLine(debugTimes())");
            assertTrue(line.startsWith("Debugged in 2 min 5 s (") && line.endsWith("; recording ran 19 min 5 s)"), line);
            assertTrue(line.contains(" \u2192 "), line);
            String head = (String) live.evaluate("() => timesLine()");
            assertTrue(head.contains("Debugging finished") && head.contains("Recording ended"), head);
            live.evaluate("() => endNotice()");
            String card = (String) live.evaluate("() => document.getElementById('endn').innerText");
            String answeredAt = (String) live.evaluate("() => debugTimes().toShort");
            assertTrue(card.contains("the agent finished at " + answeredAt), card);
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-33 (fix3c, REC-188; 0.5.4): refused calls by cause are visible in the drawn page (the refused-calls chip); IntelliJ's MCP mode is shown nowhere in the Overview (no mode, no router note, no mode chip)")
    void mcpModeAndRefusalsVisible() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = with(List.of(
                new ActivityStore.Step("INSPECT", "Check the debugger status", "OK",
                        List.of("Running", ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_get_debugger_status",
                                "Called through: execute_tool (IntelliJ IDEA's router mode)", "Server: idea",
                                "Source: agent hook, reported by the agent"), 20, "2026-11-30T17:25:01Z", "2026-11-30T17:25:01Z"),
                new ActivityStore.Step("INSPECT", "List breakpoints", "FAILED",
                        List.of("Error: Unable to determine the target project", ReportFormat.TECHNICAL_DETAILS,
                                "Tool: xdebug_list_breakpoints", "Called through: execute_tool (IntelliJ IDEA's router mode)",
                                "Server: idea", "Source: agent hook, reported by the agent"), 20,
                        "2026-11-30T17:25:02Z", "2026-11-30T17:25:02Z")), false);
        Page live = liveView(problems, inv);
        try {
            // The fixture's own steps can hold other refused calls too, so the counts come from the model the page drew
            String bar = (String) live.evaluate("() => document.querySelector('.nowbar').innerText");
            String refused = (String) live.evaluate("() => M.refusedCount + (M.refusedCount === 1 ? ' CALL' : ' CALLS') + ' REFUSED'");
            assertTrue(!bar.contains("ROUTER MODE") && bar.contains(refused), "REC-188: no mode chip in the top bar: " + bar);
            String top = (String) live.evaluate("() => ovTop(state(Infinity))");
            // 0.5.4 (Ayan, 17 Dec 2026): no direct/router mode in the Overview; the refused calls stay
            assertTrue(!top.contains("IntelliJ MCP") && !top.contains("router mode") && !top.contains("execute_tool")
                    && top.contains("refused call"), top);
            // REC-153 (P9): the chip opens the list of refused calls: step link, cause, meaning, the next step
            live.click(".nowbar .chip.refc");
            String list = (String) live.evaluate("() => document.querySelector('.refl').innerText");
            assertTrue(list.contains("Refused calls") && list.contains("project not recognized")
                    && list.contains("did not know which open project") && list.contains("step "), list);
            live.click(".nowbar .chip.refc");
            assertEquals(0, ((Number) live.evaluate("() => document.querySelectorAll('.refl').length")).intValue(),
                    "a second click closes the list");
            // 0.5.5 (Ayan, 19 Dec 2026): no mode in Agent details or the banner of an IntelliJ recording either
            String lines = (String) live.evaluate("() => recordedLines()");
            assertTrue(!lines.contains("router mode") && !lines.contains("execute_tool"), lines);
            String banner = ActivityPage.banner(inv);
            assertTrue(!banner.contains("router mode") && !banner.contains("direct mode") && banner.contains("refused"), banner);
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-24 (REC-114): PowerShell is a command like Bash; the agent's other own tools (Read, ...) are work outside the debugger, not MCP messages in the call log")
    void agentOwnToolsAreNotMcpMessages() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        ActivityStore.Step read = new ActivityStore.Step("OTHER", "Read OrderService.java", "OK",
                List.of("Arguments:", "  file_path: OrderService.java", ReportFormat.TECHNICAL_DETAILS, "Tool: Read",
                        "Agent: Claude Code", "Source: agent hook, reported by the agent"), 0,
                now.minusSeconds(70).toString(), now.minusSeconds(69).toString());
        ActivityStore.Step poll = new ActivityStore.Step("OTHER", "PowerShell: Invoke-WebRequest http://localhost:8081/api/demo/ready", "RUNNING",
                List.of(ReportFormat.TECHNICAL_DETAILS, "Tool: PowerShell", "Agent: Claude Code", "Source: agent hook, reported by the agent"),
                -1, now.minusSeconds(40).toString(), null);
        Page live = liveView(problems, with(List.of(read, poll), false));
        try {
            assertEquals(Boolean.TRUE, live.evaluate("() => document.querySelector('.nowbar .chip').innerText.includes('SHELL')"),
                    "a PowerShell command is a running command, like Bash");
            String bar = (String) live.evaluate("() => document.querySelector('.nowbar').innerText");
            assertTrue(bar.contains("Invoke-WebRequest http://localhost:8081/api/demo/ready") && !bar.contains("PowerShell: Invoke"), bar);
            String log = (String) live.evaluate("() => document.getElementById('p1log').innerText");
            assertFalse(log.contains("PowerShell") || log.contains("Read OrderService.java") || log.contains("file_path"),
                    "neither is an MCP message: " + log);
            assertEquals(Boolean.FALSE, live.evaluate("() => document.getElementById('n-mcp').classList.contains('busy')"));
            assertEquals(Boolean.TRUE, live.evaluate("() => isLocal(D.steps.filter(function(s){return s.tool==='Read';})[0])"));
            assertEquals(Boolean.FALSE, live.evaluate("() => isLocal(D.steps.filter(function(s){return s.tool==='xdebug_set_breakpoint';})[0])"),
                    "IntelliJ's tools stay MCP messages");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-25 (REC-115): the Timeline names who did what and colours it; the call log says what filled a gap: the agent's own commands, or no recorded call")
    void whoDidWhat() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Step mvn = new ActivityStore.Step("OTHER", "PowerShell: mvn -q test", "OK",
                List.of(ReportFormat.TECHNICAL_DETAILS, "Tool: PowerShell", "Agent: Claude Code", "Source: agent hook, reported by the agent"),
                2000, "2026-11-30T17:25:05Z", "2026-11-30T17:25:07Z");
        ActivityStore.Step read = new ActivityStore.Step("OTHER", "Read OrderService.java", "OK",
                List.of(ReportFormat.TECHNICAL_DETAILS, "Tool: Read", "Agent: Claude Code", "Source: agent hook, reported by the agent"),
                1000, "2026-11-30T17:25:08Z", "2026-11-30T17:25:09Z");
        Page live = liveView(problems, with(List.of(mvn, read), false));
        try {
            live.click(tab("Timeline"));
            String cmd = (String) live.evaluate("() => document.querySelector('tr.ak-cmd').innerText");
            assertTrue(cmd.contains("Agent (Claude) ran: mvn -q test") && cmd.contains("command"), cmd);
            String rd = (String) live.evaluate("() => document.querySelector('tr.ak-rd').innerText");
            assertTrue(rd.contains("Agent (Claude) read: OrderService.java") && rd.contains("code"), rd);
            String bp = (String) live.evaluate("() => document.querySelector('tr.ak-bp').innerText");
            assertTrue(bp.contains("\u25CF breakpoint"), "the agent's breakpoint, labelled: " + bp);
            String edge = (String) live.evaluate("() => getComputedStyle(document.querySelector('tr.ak-bp td')).boxShadow");
            assertTrue(edge.contains("240, 123, 134") || edge.contains("229, 87, 101"),
                    "IntelliJ red on the left edge (dark or light): " + edge + " · " + live.evaluate("() => document.body.className"
                    + " + ' · row: ' + document.querySelector('tr.ak-bp').className + ' · in #tcb: ' + !!document.querySelector('#tcb tr.ak-bp')"));
            assertEquals(Boolean.TRUE, live.evaluate("() => !!document.querySelector('tr.ak-ps')"), "the pause is marked as a pause");

            live.click(tab("Communication and call log"));
            // the page shows row names in capitals (MEANWHILE, NO REQUEST), and innerText returns them so: compare in lower case
            String log = ((String) live.evaluate("() => document.getElementById('p1log').innerText")).toLowerCase(java.util.Locale.ROOT);
            assertTrue(log.contains("meanwhile") && log.contains("outside the debugger"), log);
            assertTrue(log.contains("no request") && log.contains("was working, no recorded call"), "the gap before the pause: " + log);
            assertFalse(log.contains("no request from the agent"), "IntelliJ recordings say what is known instead of Idle: " + log);
            assertFalse(log.contains("powershell") || log.contains("read orderservice.java"), "still not MCP messages: " + log);
            assertEquals(Boolean.TRUE, live.evaluate("() => D.steps.some(function(s){return s.tool==='PowerShell';})"
                    + " && rows(state(nowT())).some(function(r){return r.kl==='Meanwhile'&&/ran: mvn -q test \\(2\\.0 s\\)/.test(r.body);})"),
                    "the row lists the recorded command with its time");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    /** An answer written to the debugging skill's headings (REC-121), with an opening line and no test. */
    private static final String FIX_ANSWER = "I found it: **the tier is never trimmed.**\n\n"
            + "## Root cause\nThe tier has a trailing space, so `BatchPricingService.java:11` finds no rate.\n\n"
            + "## Fix\nUse `tier.strip()` before the lookup.\n\nBefore:\n```java\ndouble rate = RATES.get(order.tier());\nreturn total;\n```\n"
            + "After:\n```java\ndouble rate = RATES.get(order.tier().strip());\nreturn total;\n```\n\n"
            + "## How to check\nWait for `GET /api/demo/ready`, then send:\n\n```\nPOST http://localhost:8081/api/orders\n{\"tier\": \"GOLD\"}\n```\n\n"
            + "Then check `GET /api/missing`. CUST-0427 gets 108.00.\n\n"
            + "## Evidence\n**Pause 1 (`BatchPricingService.java:11`)**\n- `rate` is 0.05 at the pause.";

    private static ActivityStore.Step shell(String command, String result, String status, String at) {
        return shell(command, null, result, status, at);
    }

    private static ActivityStore.Step shell(String command, String description, String result, String status, String at) {
        List<String> d = new ArrayList<>(List.of("Arguments:", "  command: " + command));
        if (description != null) d.add("  description: " + description);
        d.addAll(List.of("Result:", "  stdout: " + result, ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"));
        return new ActivityStore.Step("OTHER", "Shell: " + command, status, d, 500, at, at);
    }

    /** A request run in the background (no answer in its own step) and the agent's later read of its output. */
    private static List<ActivityStore.Step> background(String command, String description, String answer, String at, String readAt) {
        return List.of(new ActivityStore.Step("OTHER", "Shell: " + command, "OK", List.of("Arguments:", "  command: " + command,
                        "  run_in_background: true", "  description: " + description, "Result:", "  stdout: ", "  backgroundTaskId: bg42",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"), 300, at, at),
                new ActivityStore.Step("OTHER", "Read bg42.output", "OK", List.of("Arguments:", "  file_path: C:\\tmp\\tasks\\bg42.output",
                        "Result:", "  type: text", "  file: {\"filePath\":\"C:\\\\tmp\\\\tasks\\\\bg42.output\",\"content\":\"" + answer + "\"}",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: Read"), 80, readAt, readAt));
    }

    /** A finished IntelliJ recording with the given extra steps, answer and code read at the answer. */
    private static ActivityStore.Investigation answered(String mode, List<ActivityStore.Step> extra, String answer, String analysis) {
        ActivityStore.Investigation i = investigation(true);
        List<ActivityStore.Step> steps = new ArrayList<>(i.steps());
        steps.addAll(extra);
        return new ActivityStore.Investigation(i.id(), mode, i.client(), i.request(), i.requestExact(), i.startedAt(), steps, 0,
                "FINISHED", answer, List.of(), null, i.finishedAt(), i.program(), i.programWhere(), i.lastActivity(), analysis,
                i.skill(), i.model(), "medium");
    }

    private static final String SOURCE = "{\"source\":{\"path\":\"demo/BatchPricingService.java\",\"from\":10,\"highlightFrom\":11,"
            + "\"highlightTo\":11,\"lines\":[\"    double price(Order order) {\",\"        double rate = RATES.get(order.tier());\"]},"
            + "\"refs\":{\"BatchPricingService.java:11\":\"        double rate = RATES.get(order.tier());\"}}";

    private static Page conclusion(List<String> problems, ActivityStore.Investigation inv) {
        Page page = page(problems);
        page.setContent(ActivityApp.report(inv, 0, ZONE, "Agent Debug Recorder for IntelliJ"));
        page.click(tab("Conclusion"));
        return page;
    }

    /** The visible text of block n of the Fix and verify section; folded parts by textContent (all of it). */
    private static final String BLOCK = "(n) => document.querySelectorAll('.fv .fvp')[n].innerText";
    private static final String BLOCK_ALL = "(n) => document.querySelectorAll('.fv .fvp')[n].textContent";

    @Test
    @DisplayName("BR-26 (REC-121): Fix and verify under three questions, in the report and the live view: the agent's opening line; Root cause, where it goes wrong, how the agent knows with the line at each place; the fix's before and after marked; How to check with the requests it names as recorded, the test, then the record folded, one line per command with each request's method, full URL and data and a background request's answer; labels say only what the report knows; links and Copy in the live view only")
    void fixAndVerify() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> extra = new ArrayList<>(List.of(
                shell("B=http://localhost:8081; curl -s $B/api/demo/ready", "HTTP 000", "OK", "2026-11-30T17:24:40Z")));
        extra.addAll(background("curl -s -X POST http://localhost:8081/api/orders -H 'Authorization: Bearer s3cr3t' -d '{\"tier\":\"GOLD\"}'",
                "Send the order", "{\\\"status\\\":409}\\nHTTP 409\\n", "2026-11-30T17:24:50Z", "2026-11-30T17:24:52Z"));
        extra.add(shell("grep -rn tier src", "src/A.java:3: tier", "OK", "2026-11-30T17:24:55Z"));
        Page report = conclusion(problems, answered("RECORDED", extra, FIX_ANSWER, SOURCE));
        try {
            String all = (String) report.evaluate("() => document.querySelector('.fv').innerText");
            int why = all.indexOf("Why did the problem happen?"), what = all.indexOf("What should I change?"),
                    how = all.indexOf("How can I check that the change works?");
            assertTrue(why > 0 && why < what && what < how, "the three questions, in order: " + all);
            assertTrue(all.contains("This report does not check whether they are correct."), "the review note");
            assertTrue(((String) report.evaluate("() => document.querySelector('.fv .fvlead').innerText")).contains("the tier is never trimmed"),
                    "the agent's opening line leads");
            String[] titles = {"ROOT CAUSE", "WHERE IT STARTS", "HOW THE AGENT (CLAUDE) KNOWS", "SUGGESTED FIX", "HOW TO CHECK",
                    "SUGGESTED REGRESSION TEST", "REPRODUCE THE PROBLEM: AS RECORDED"};
            for (int n = 0; n < titles.length; n++) {
                String t = ((String) report.evaluate(BLOCK, n)).toUpperCase();
                assertTrue(t.startsWith(titles[n]), "block " + n + ": " + t);
            }
            String labels = (String) report.evaluate("() => [...document.querySelectorAll('.fv .fvlbl')].map(e => e.innerText).join(' | ')");
            assertTrue(labels.contains("not verified by this report"), labels);
            assertFalse(labels.contains("not applied") || labels.contains("not tested") || labels.contains("not run"),
                    "never a status the report can't know: " + labels);
            String code = (String) report.evaluate(BLOCK, 1);
            assertTrue(code.contains("BatchPricingService.java:11") && code.contains("as it was when the agent (Claude) answered"), code);
            String knows = (String) report.evaluate(BLOCK, 2);
            assertTrue(knows.contains("0.05") && knows.contains("double rate = RATES.get(order.tier());"),
                    "the line at the place a pause names: " + knows);
            assertEquals(List.of("fvdel: double rate = RATES.get(order.tier());", "fvadd: double rate = RATES.get(order.tier().strip());"),
                    report.evaluate("() => [...document.querySelectorAll('pre.fvdiff span.fvdel, pre.fvdiff span.fvadd')]"
                            + ".map(e => e.className + ': ' + e.innerText.replace(/^[\\u2212+]/, '').trim())"),
                    "only the changed line is marked; 'return total;' stays plain");
            assertTrue(((String) report.evaluate(BLOCK, 5)).contains("didn't give one"), "a missing test is said, never filled in");
            assertEquals(Boolean.FALSE, report.evaluate("() => document.querySelector('.fv details.fvrd').open"), "the record starts folded");
            String repro = (String) report.evaluate(BLOCK_ALL, 6);
            assertTrue(repro.contains("GET http://localhost:8081/api/demo/ready") && repro.contains("$B is http://localhost:8081")
                    && repro.contains("no response (HTTP 000)"), "the full URL, with $B filled in from the same command: " + repro);
            assertTrue(repro.contains("Send the order") && repro.contains("POST http://localhost:8081/api/orders")
                    && repro.contains("body {\"tier\":\"GOLD\"}"), "the agent's description, then the method, URL and data: " + repro);
            assertTrue(repro.contains("HTTP 409") && repro.contains("{\"status\":409}") && repro.contains("from the background output"),
                    "a background request's answer, from the agent's read of its output: " + repro);
            assertTrue(repro.contains("-X POST http://localhost:8081/api/orders"), "the command stays, folded");
            String lines = (String) report.evaluate("() => [...document.querySelectorAll('.fv .fvreq, .fv .fvbody')].map(e => e.textContent).join(' | ')");
            assertFalse(lines.contains("s3cr3t") || lines.contains("Authorization"), "headers are never on the request lines: " + lines);
            String check = (String) report.evaluate(BLOCK_ALL, 4);
            assertTrue(check.contains("The requests named above, as recorded") && check.contains("GET http://localhost:8081/api/demo/ready")
                    && check.contains("same data as the request in the recording") && check.contains("HTTP 409"),
                    "How to check: each request it names, as recorded: " + check);
            assertTrue(check.contains("/api/missing") && check.contains("Not in the recording."), "a request never made is said: " + check);
            assertFalse(repro.contains("grep -rn"), "exploring commands are not part of reproducing");
            assertEquals(0, ((Number) report.evaluate("() => document.querySelectorAll('a.srcl').length")).intValue(),
                    "the saved report keeps File.java:line as text");
            assertNothingInjected(report, problems);

            report.setContent(ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            report.click(tab("Conclusion"));
            assertEquals(0, ((Number) report.evaluate("() => document.querySelectorAll('.fv').length")).intValue(),
                    "an answer without the headings shows as before");
        } finally {
            report.close();
        }

        List<ActivityStore.Step> open = new ArrayList<>(extra);
        open.add(messageStep(true, FIX_ANSWER, "INFO", "answer, waiting for you"));
        Page live = liveView(problems, with(open, false));
        try {
            live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
            live.click(tab("Conclusion"));
            assertEquals(Boolean.TRUE, live.evaluate("() => !!document.querySelector('.fv')"), "while the recording is open, too");
            live.click(".fv .fvp a.srcl:has-text('BatchPricingService.java:11')");
            assertEquals(List.of("openSource", "BatchPricingService.java", "11"), live.evaluate("() => window.__calls[0]"));
            live.click(".fv details.fvrd > summary");
            live.click(".fv button:has-text('Copy all')");
            String copied = (String) live.evaluate("() => window.__calls[1][0] + '|' + window.__calls[1][1]");
            assertTrue(copied.startsWith("copyText|") && copied.contains("-X POST http://localhost:8081/api/orders"), copied);
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-27 (REC-121): a cut command is marked and not copied; build and test commands count, exploring does not; a request in a loop and data from a file said as such; a PowerShell command over several lines and an address cut off; evidence as a table; a fix as one block marked // before and // after; a recording with no command; nothing after the program ended; a heading inside a code block or twice keeps the Conclusion as before; Eclipse recordings unchanged")
    void fixAndVerifyEdges() {
        List<String> problems = new ArrayList<>();
        String cut = "curl -s -X POST http://localhost:8081/api/demo/reset; grep -h Mapping src/main/java/very/long/pa... (45 more characters)";
        List<ActivityStore.Step> extra = List.of(shell(cut, "HTTP 204", "OK", "2026-11-30T17:24:41Z"),
                shell("mvn -q test -Dtest=BatchPricingServiceTest", "Tests run: 1, Failures: 1", "OK", "2026-11-30T17:24:42Z"),
                shell("sleep 5", "", "OK", "2026-11-30T17:24:43Z"),
                shell("for i in 1 2 3; do curl -s http://localhost:8081/api/demo/ready; sleep 1; done", "ready", "OK", "2026-11-30T17:24:44Z"),
                shell("curl -s -X PUT http://localhost:8081/api/orders/7 -d @order.json", "HTTP 200", "OK", "2026-11-30T17:24:45Z"),
                new ActivityStore.Step("OTHER", "PowerShell: $r=Invoke-WebRequest -Method Post -Uri http://localhost:8081/api/demo/reset", "OK",
                        List.of("Arguments:", "  command: $r=Invoke-WebRequest -Method Post -Uri http://localhost:8081/api/demo/reset -UseBasicParsing\n"
                                        + "(Invoke-WebRequest -Uri http://localhost:8081/api/products -UseBasicParsing).Content\n"
                                        + "(Invoke-WebRequest -Uri ht... (88 more characters)",
                                "  description: Reset and read the stock", "Result:", "  stdout: 204", ReportFormat.TECHNICAL_DETAILS, "Tool: PowerShell"),
                        400, "2026-11-30T17:24:46Z", "2026-11-30T17:24:46Z"),
                new ActivityStore.Step("STOP", "Program ended: BatchDiscountApp", "OK", List.of("Session: BatchDiscountApp",
                        ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0,
                        "2026-11-30T17:26:00Z", "2026-11-30T17:26:00Z"),
                shell("curl -s http://localhost:8081/api/after-the-end", "HTTP 000", "FAILED", "2026-11-30T17:26:10Z"));
        Page page = conclusion(problems, answered("RECORDED", extra, FIX_ANSWER, null));
        try {
            String repro = (String) page.evaluate(BLOCK_ALL, 6);
            assertTrue(repro.contains("command incomplete in the recording; not copied"), repro);
            assertTrue(repro.contains("mvn -q test -Dtest=BatchPricingServiceTest") && repro.contains("Tests run: 1, Failures: 1"),
                    "a test command counts, with its first output line: " + repro);
            assertFalse(repro.contains("sleep 5"));
            assertTrue(repro.contains("repeated in a loop"), "a request in a loop says so: " + repro);
            assertTrue(repro.contains("POST http://localhost:8081/api/demo/reset") && repro.contains("GET http://localhost:8081/api/products"),
                    "a PowerShell command over several lines: every request in it: " + repro);
            assertTrue(repro.contains("a further request whose address is cut off in the recording") && !repro.contains("GET ht "),
                    "an address cut off is said, never shown half: " + repro);
            assertTrue(repro.contains("PUT http://localhost:8081/api/orders/7") && repro.contains("from order.json (its contents are not in the recording)"),
                    "data from a file is named, never guessed: " + repro);
            assertFalse(repro.contains("after-the-end"), "nothing after the program ended reproduces anything");
            String copy = (String) page.evaluate("() => document.getElementById('fvrepro').textContent");
            assertFalse(copy.contains("more characters") || copy.contains("demo/reset"), "a cut command is never copied: " + copy);
            assertTrue(copy.contains("mvn -q test"), copy);
            assertTrue(((String) page.evaluate(BLOCK, 1)).contains("Not captured"), "no code read: said, not filled in");
        } finally {
            page.close();
        }
        // Evidence as a table: the lines at its places come in one box after the table, so the table stays whole.
        String tabled = FIX_ANSWER.replace("**Pause 1 (`BatchPricingService.java:11`)**\n- `rate` is 0.05 at the pause.",
                "| Place | Value |\n|---|---|\n| `BatchPricingService.java:11` | `rate` is 0.05 |");
        Page t = conclusion(problems, answered("RECORDED", List.of(), tabled, SOURCE));
        try {
            assertEquals(1, ((Number) t.evaluate("() => document.querySelectorAll('.fv .fvp')[2].querySelectorAll('table tr').length - 1")).intValue(),
                    "the table keeps its row");
            assertTrue(((String) t.evaluate(BLOCK, 2)).contains("BatchPricingService.java:11  double rate = RATES.get(order.tier());"),
                    "the line, with its place, after the table");
        } finally {
            t.close();
        }
        // A fix as one block marked "// before" and "// after", and a recording with no request or build command.
        String oneBlock = FIX_ANSWER.substring(0, FIX_ANSWER.indexOf("## Fix")) + "## Fix\nIn `BatchPricingService.java:11`:\n\n```java\n// before\n"
                + "double rate = RATES.get(order.tier());\n\n// after\ndouble rate = RATES.get(order.tier().strip());\n```\n\n"
                + FIX_ANSWER.substring(FIX_ANSWER.indexOf("## How to check"));
        Page one = conclusion(problems, answered("RECORDED", List.of(), oneBlock, null));
        try {
            assertEquals(List.of("fvdel: double rate = RATES.get(order.tier());", "fvadd: double rate = RATES.get(order.tier().strip());"),
                    one.evaluate("() => [...document.querySelectorAll('pre.fvdiff span.fvdel, pre.fvdiff span.fvadd')]"
                            + ".map(e => e.className + ': ' + e.innerText.replace(/^[\\u2212+]/, '').trim())"),
                    "one block marked before and after: shown as Before and After, the changed line marked");
            String steps = (String) one.evaluate(BLOCK_ALL, 6);
            assertTrue(steps.contains("in debug mode from IntelliJ IDEA") && steps.contains("No request or build command was recorded."),
                    "with no command, the launch is still listed and the missing commands said: " + steps);
            assertFalse(steps.contains("Copy all") || steps.contains("(0 commands)"), steps);
        } finally {
            one.close();
        }
        String[] notStructured = {
                "## Root cause\nThe tier has a trailing space.\n\n```\n## Fix\n```\nNothing else.",
                "## Root cause\nThe tier has a trailing space.\n\n## Fix\nB.\n\n## Fix\nC."};
        for (String answer : notStructured) {
            Page p = conclusion(problems, answered("RECORDED", List.of(), answer, null));
            try {
                assertEquals(0, ((Number) p.evaluate("() => document.querySelectorAll('.fv').length")).intValue(), "as before: " + answer);
                assertTrue(((String) p.evaluate("() => document.body.innerText")).contains("The tier has a trailing space"), "the answer is shown");
            } finally {
                p.close();
            }
        }
        // An Eclipse recording opens as one page (no tab bar), so the whole page is checked.
        Page eclipse = page(problems);
        eclipse.setContent(ActivityApp.report(answered("NORMAL", List.of(), FIX_ANSWER, SOURCE), 0, ZONE, "Agentic Debugger for Eclipse"));
        try {
            assertEquals(0, ((Number) eclipse.evaluate("() => document.querySelectorAll('.fv').length")).intValue(),
                    "Eclipse recordings keep their Conclusion");
            assertTrue(((String) eclipse.evaluate("() => document.body.innerText")).contains("trailing space"), "the answer is still shown");
        } finally {
            eclipse.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-34 (fix7): a fix block whose first lines are comments (\"// OrderService.java\") before \"// before\" is still shown as Before and After, the comments as its caption; code before \"// before\" keeps the block whole")
    void fixBlockWithCaption() {
        List<String> problems = new ArrayList<>();
        String head = FIX_ANSWER.substring(0, FIX_ANSWER.indexOf("## Fix")) + "## Fix\n";
        String tail = FIX_ANSWER.substring(FIX_ANSWER.indexOf("## How to check"));
        String captioned = head + "```java\n// BatchPricingService.java, price()\n\n// before\ndouble rate = RATES.get(order.tier());\n"
                + "// after\ndouble rate = RATES.get(order.tier().strip());\n```\n\n" + tail;
        Page p = conclusion(problems, answered("RECORDED", List.of(), captioned, null));
        try {
            assertEquals(List.of("fvdel: double rate = RATES.get(order.tier());", "fvadd: double rate = RATES.get(order.tier().strip());"),
                    p.evaluate("() => [...document.querySelectorAll('pre.fvdiff span.fvdel, pre.fvdiff span.fvadd')]"
                            + ".map(e => e.className + ': ' + e.innerText.replace(/^[\\u2212+]/, '').trim())"),
                    "comment lines before // before: still Before and After");
            String text = (String) p.evaluate("() => document.body.innerText");
            assertTrue(text.contains("BatchPricingService.java, price()") && !text.contains("// BatchPricingService.java"),
                    "the comment is shown as the caption, without its comment mark: " + text);
        } finally {
            p.close();
        }
        String codeFirst = head + "```java\nint unchanged = 1;\n// before\ndouble rate = RATES.get(order.tier());\n"
                + "// after\ndouble rate = RATES.get(order.tier().strip());\n```\n\n" + tail;
        Page q = conclusion(problems, answered("RECORDED", List.of(), codeFirst, null));
        try {
            assertEquals(0, ((Number) q.evaluate("() => document.querySelectorAll('pre.fvdiff').length")).intValue(),
                    "code before // before: the block is shown whole, as the agent wrote it");
            assertTrue(((String) q.evaluate("() => document.body.innerText")).contains("int unchanged = 1;"), "the block is shown");
        } finally {
            q.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-28 (REC-121): in the Timeline, a command that sends requests says \"sent\" with the method, the full URL, a background note and its recorded result; the read of a background request's output says whose answer it is; other commands, headers and Eclipse recordings as before")
    void requestsInTimeline() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> extra = new ArrayList<>(List.of(
                shell("B=http://localhost:8081; curl -s $B/api/demo/ready", "HTTP 000", "OK", "2026-11-30T17:24:40Z")));
        extra.addAll(background("curl -s -i -X POST http://localhost:8081/api/orders -H 'Authorization: Bearer s3cr3t' -d '{\"tier\":\"GOLD\"}'",
                "Send the order", "HTTP/1.1 409 \\nContent-Type: application/json\\n\\n{\\\"status\\\":409}\\n", "2026-11-30T17:24:50Z", "2026-11-30T17:24:52Z"));
        extra.add(shell("grep -rn tier src", "src/A.java:3: tier", "OK", "2026-11-30T17:24:55Z"));
        String rows = "() => [...document.querySelectorAll('td.n')].map(t => t.parentNode.children[2].innerText.split('\\n')[0]).join(' | ')";
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", extra, FIX_ANSWER, SOURCE), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String all = (String) page.evaluate(rows);
            assertTrue(all.contains("sent GET http://localhost:8081/api/demo/ready") && all.contains("no response (HTTP 000)"),
                    "the full URL ($B filled in) and the result: " + all);
            assertTrue(all.contains("sent POST http://localhost:8081/api/orders in the background HTTP 409") && all.contains("answer read at step "),
                    "a background request with the answer the agent read (curl -i: status line, not headers): " + all);
            assertTrue(all.contains("read the answer to POST http://localhost:8081/api/orders step "), "the read says whose answer it is: " + all);
            assertTrue(all.contains("ran: grep -rn tier src"), "other commands as before: " + all);
            assertFalse(all.contains("s3cr3t") || all.contains("bg42.output"), "no header, no temp file name in the titles: " + all);
            assertTrue(((Number) page.evaluate("() => [...document.querySelectorAll('.akl')].filter(e => e.textContent === 'request').length")).intValue() >= 3,
                    "labelled as requests");
            page.setContent(ActivityApp.report(answered("NORMAL", extra, FIX_ANSWER, SOURCE), 0, ZONE, "Agentic Debugger for Eclipse"));
            assertFalse(((String) page.evaluate("() => document.body.innerText")).contains("sent POST"), "Eclipse recordings unchanged");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    private static ActivityStore.Step evaluate(String expression, String value, String at) {
        return new ActivityStore.Step("INSPECT", "Evaluate " + expression, "OK", List.of("Arguments:", "  expression: " + expression,
                "Result: " + expression + " = " + value, ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_evaluate_expression"), 50, at, at);
    }

    private static final List<ActivityStore.Step> CHECKS = List.of(
            evaluate("\"rate=\" + rate + \" | tier=\" + order.tier()", "\"rate=0.05 | tier=GOLD\"", "2026-11-30T17:25:05Z"),
            evaluate("java.util.Arrays.toString(order.tier().chars().toArray())", "\"[71, 79, 76, 68, 160]\"", "2026-11-30T17:25:06Z"),
            evaluate("\"a=\" + a + \" b=\" + b", "\"something else\"", "2026-11-30T17:25:07Z"));

    @Test
    @DisplayName("BR-29 (REC-125, REC-193): the values the agent evaluated while paused, under that pause: code without package names, then \u2192 and its result (the type in words, not {Type@id}), a text built from parts split by its labels, else shown whole; the Evaluate rows fold in; Eclipse recordings as before")
    void valuesCheckedAtPause() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", CHECKS, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String box = (String) page.evaluate("() => [...document.querySelectorAll('.tlchk tr')].map(r => r.innerText.replace(/\\s+/g, ' ').trim()).join(' | ')");
            assertTrue(box.contains("rate rate \u2192 0.05") || box.contains("rate \u2192 0.05"), "the first part with its label: " + box);
            assertTrue(box.contains("order.tier() tier \u2192 GOLD"), "the second part with the agent's label: " + box);
            assertTrue(((String) page.evaluate("() => document.querySelector('.tlchk .r12h').innerText")).equalsIgnoreCase("Expression \u2192 result"),
                    "REC-193: the header says what the values are");
            assertEquals(List.of("2999.00", "BigDecimal", "\"GOLD\"", "", "true", ""), page.evaluate(
                    "() => [tlValue('\"2999.00\" {BigDecimal@17476}'), tlValue('\"GOLD\" {java.lang.String@12}'), tlValue('true')].flatMap(r => [r.v, r.t])"),
                    "REC-193: IntelliJ's {Type@id} becomes the type in words; quotes kept only for a String");
            assertTrue(box.contains("Arrays.toString(order.tier().chars().toArray()) \u2192 [71, 79, 76, 68, 160]") && !box.contains("java.util."),
                    "package names dropped from the code, the value as recorded: " + box);
            assertTrue(box.contains("something else"), "parts that can't be matched: shown whole: " + box);
            String rows = (String) page.evaluate("() => [...document.querySelectorAll('td.n')].map(t => t.parentNode.children[2].innerText.split('\\n')[0]).join(' | ')");
            assertFalse(rows.contains("Evaluate "), "the Evaluate rows fold into their pause: " + rows);
            assertTrue(rows.contains("Paused at BatchPricingService.price:11") && rows.contains("values checked"), rows);
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('td a.srcl').length")).intValue(),
                    "the saved report keeps code places as text");
            page.setContent(ActivityApp.report(answered("NORMAL", CHECKS, FIX_ANSWER, null), 0, ZONE, "Agentic Debugger for Eclipse"));
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('.tlchk').length")).intValue(), "Eclipse recordings as before");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-35 (REC-144): a pause lasts until the agent stops the session (or a resume, or the program's end): the pause group's range, the pause row's time and how it ended; each checked value with the time it was read")
    void pauseLastsUntilItEnds() {
        List<String> problems = new ArrayList<>();
        // As in the lesson 14 Selenium run (6 Dec 22:05): paused at 1:55, values read at 2:00-2:02, stopped by the agent at 2:15
        List<ActivityStore.Step> extra = new ArrayList<>(CHECKS);
        extra.add(new ActivityStore.Step("OTHER", "Stop the debug session", "OK", List.of("Arguments:", "  action: STOP",
                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_control_session"), 1700, "2026-11-30T17:25:20Z", "2026-11-30T17:25:21.700Z"));
        extra.add(new ActivityStore.Step("STOP", "Program ended: BatchDiscountApp", "OK", List.of(ReportFormat.TECHNICAL_DETAILS,
                "Session: BatchDiscountApp"), 0, "2026-11-30T17:25:22Z", "2026-11-30T17:25:22Z"));
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", extra, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            assertEquals("1:55 – 2:15", page.evaluate("() => document.querySelector('#p0 .at').textContent"),
                    "the pause group runs until the agent's stop, not 1:55 – 1:55");
            assertTrue(((String) page.evaluate("() => document.querySelector('.tlchh').innerText"))
                    .contains("paused 1:55 – 2:15, stopped by the agent (Claude)"), "how the pause ended, in the values box");
            assertEquals(List.of("2:00 ·", "2:00 ·", "2:01 ·", "2:02 ·"),
                    page.evaluate("() => [...document.querySelectorAll('.tlchk .cat')].map(c => c.textContent)"),
                    "each value with the time it was read (a text built from two parts: two rows at one time)");
            assertEquals("20 s", page.evaluate("() => [...document.querySelectorAll('tr')].find(r => r.querySelector('.tlchk'))"
                    + ".querySelectorAll(':scope > td.t')[1].textContent"), "the pause row: how long it was paused, not 0 ms");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-36 (REC-146): code the agent changed is in the Conclusion under the suggested fix, marked OBSERVED: file and line, step, tool, the whole lines before and after from the Edit call; a top bar chip; the Markdown report too; nothing when it changed nothing")
    void codeChangedInConclusion() {
        List<String> problems = new ArrayList<>();
        // As in the lesson 14 fix run (6 Dec 19:49): Claude Code's Edit with a part of a line, and the file before it
        ActivityStore.Step edit = new ActivityStore.Step("OTHER", "Edit BatchPricingService.java", "OK", List.of("Arguments:",
                "  file_path: C:\\demo\\src\\BatchPricingService.java", "  old_string: RATES.get(order.tier())",
                "  new_string: RATES.get(order.tier().strip())", "  replace_all: false", "Result:",
                "  filePath: C:\\demo\\src\\BatchPricingService.java", "  originalFile:", "    package demo;", "    ",
                "    class BatchPricingService {", "        double price(Order order) {",
                "            double rate = RATES.get(order.tier());", "        }", "    }",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"), 40, "2026-11-30T17:25:30Z", "2026-11-30T17:25:30Z");
        ActivityStore.Investigation inv = answered("RECORDED", List.of(edit), FIX_ANSWER, null);
        Page page = conclusion(problems, inv);
        try {
            // REC-154: the chip also says the result; nothing was checked after this change
            assertEquals("\u270e 1 FILE CHANGED \u00b7 NOT VALIDATED", page.evaluate("() => document.querySelector('.nowbar .chip.edc').textContent"));
            // textContent: the heading is drawn in capitals (CSS), innerText would read it so
            String block = (String) page.evaluate("() => document.getElementById('fvcode').textContent");
            assertTrue(block.contains("Code changed during this investigation") && block.contains("OBSERVED"), block);
            assertTrue(block.contains("BatchPricingService.java:5") && block.contains("step 4"),
                    "the file and line found in the file before the change, the step: " + block);
            assertEquals(List.of("cvdel: double rate = RATES.get(order.tier());", "cvadd: double rate = RATES.get(order.tier().strip());"),
                    page.evaluate("() => [...document.querySelectorAll('#fvcode span.cvdel, #fvcode span.cvadd')]"
                            + ".map(e => e.className + ': ' + e.innerText.replace(/^\\d*\\s*[\\u2212+]/, '').trim())"),
                    "the whole line before and after, not only the replaced text");
            assertEquals(Boolean.TRUE, page.evaluate("() => document.querySelectorAll('.fv section.fvq')[1].contains(document.getElementById('fvcode'))"),
                    "under What should I change?");
        } finally {
            page.close();
        }
        String markdown = ActivityPage.markdown(inv, ZONE);
        assertTrue(markdown.contains("## Code changed during this investigation (recorded)")
                && markdown.contains("- `BatchPricingService.java:5` · step 4 · Edit tool")
                && markdown.contains("  -         double rate = RATES.get(order.tier());")
                && markdown.contains("  +         double rate = RATES.get(order.tier().strip());"), markdown);
        // No change: no chip, no block, no Markdown section
        Page none = conclusion(problems, answered("RECORDED", List.of(), FIX_ANSWER, null));
        try {
            assertEquals(0, ((Number) none.evaluate("() => document.querySelectorAll('.chip.edc, #fvcode').length")).intValue());
        } finally {
            none.close();
        }
        assertFalse(ActivityPage.markdown(answered("RECORDED", List.of(), FIX_ANSWER, null), ZONE).contains("Code changed"));
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** REC-223: a Maven run from the shell, with the counts and test names the recorder read from the JUnit reports. */
    private static ActivityStore.Step mavenRun(String command, List<String> names, int passed, int failed, String stdout, String at) {
        List<String> d = new ArrayList<>(List.of("Maven test run, from its JUnit reports:", passed + " passed, " + failed + " failed. Took 2.0 s."));
        d.addAll(names);
        d.addAll(List.of("Arguments:", "  command: " + command, "Result:", "  stdout:", "    " + stdout, ReportFormat.TECHNICAL_DETAILS,
                "Tool: Bash", "Source: agent hook, reported by the agent", "Tests: passed=" + passed + " failed=" + failed + " skipped=0 stopped=false",
                "Source: Maven's JUnit reports (target/surefire-reports), read by Agent Debug Recorder"));
        return new ActivityStore.Step("OTHER", "Shell: " + command, "OK", d, 2000, at, at);
    }

    /**
     * REC-223: the run of 21 Dec (ShopFlowApplication-fix-v1): the regression test fails after the first change, passes
     * after the second, fails again with the fix taken out (git stash … pop, the pop cut from the recorded command), and
     * the whole suite passes. Before 0.5.11 the run without the fix made it MIXED (orange) in three places.
     */
    private static List<ActivityStore.Step> r2Steps(boolean ctrlPasses) {
        return r2Steps(ctrlPasses, false);
    }

    /** REC-229: {@code revert}: the fix taken out with git checkout -- and copied back after the test (21 Dec 18:3x). */
    private static List<ActivityStore.Step> r2Steps(boolean ctrlPasses, boolean revert) {
        List<ActivityStore.Step> steps = new ArrayList<>(fixSteps(false));
        String one = "./mvnw -B -q -Dtest=OrderTest test";
        steps.add(new ActivityStore.Step("OTHER", "Edit BatchPricingService.java", "OK", List.of("Arguments:",
                "  file_path: C:\\demo\\src\\main\\java\\BatchPricingService.java", "  old_string: strip()", "  new_string: strip().toUpperCase()",
                "  replace_all: false", "Result:", "  filePath: C:\\demo\\src\\main\\java\\BatchPricingService.java",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"), 40, "2026-11-30T17:25:50Z", "2026-11-30T17:25:50Z"));
        steps.add(mavenRun(one, List.of("Passed: OrderTest.rate (1.0 s)"), 1, 0, "exit=0", "2026-11-30T17:26:00Z"));
        steps.add(mavenRun(revert ? "cd /c/demo && F=src/main/java/BatchPricingService.java && cp $F /tmp/fixed.java && git checkout -- $F && " + one + "; cp /tmp/fixed.java $F"
                : "cd /c/demo && git stash push -- src/main/java/BatchPricingService.java && " + one + " ... (46 more characters)",
                List.of(ctrlPasses ? "Passed: OrderTest.rate (1.0 s)" : "Failed: OrderTest.rate: expected 0.05"), ctrlPasses ? 1 : 0, ctrlPasses ? 0 : 1,
                "Dropped refs/stash@{0} (fc9e1cd)", "2026-11-30T17:26:10Z"));
        steps.add(mavenRun("./mvnw -B test", List.of("Passed: OrderTest.rate (1.0 s)", "Passed: AppTest.starts (0.5 s)"), 2, 0, "exit=0", "2026-11-30T17:26:20Z"));
        steps.add(new ActivityStore.Step("OTHER", "Shell: ./mvnw -B spring-boot:run", "OK", List.of("Arguments:", "  command: ./mvnw -B spring-boot:run",
                "  run_in_background: true", "Result:", "  backgroundTaskId: bg9", ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"), 300,
                "2026-11-30T17:26:30Z", "2026-11-30T17:26:30Z"));
        steps.add(shell("curl -s -X POST http://localhost:8081/api/orders -d {}", "HTTP/1.1 409", "OK", "2026-11-30T17:26:40Z"));
        // REC-231: stopping the program and asking its port is clean-up, not a check (BR-57 still counts 1 request)
        steps.add(shell("taskkill //PID 4242 //F; curl -s -o /dev/null -w \"port after stop: %{http_code}\" http://localhost:8081/api/demo/ready",
                "port after stop: 000", "OK", "2026-11-30T17:26:45Z"));
        return steps;
    }

    @Test
    @DisplayName("BR-57 (REC-223): the latest result per test, not per run name: a run without the fix (git stash … pop) is shown apart and expected to fail, "
            + "the whole suite counts for every test, the attempts are counted, a start from the shell is a start, the requests after the change are named; "
            + "the same result in the Overview, Changes & validation, the chip and the Markdown; a run that passes without the fix is a warning")
    void latestResultPerTest() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = answered("RECORDED", r2Steps(false), FIX_ANSWER, null);
        Page page = conclusion(problems, inv);
        try {
            assertTrue(((String) page.evaluate("() => document.querySelector('.chip.edc').innerText")).endsWith("AGENT\u2019S TESTS PASSED"));
            page.click(tab("Overview"));
            String ov = (String) page.evaluate("() => document.querySelector('.cvres').innerText.replace(/\\s+/g, ' ')");
            assertTrue(ov.startsWith("\u2713 The agent\u2019s tests passed after its last change")
                    && ov.contains("after 2 attempts at a fix") && ov.contains("also checked with 1 request to the program after the change"), ov);
            page.click(tab("Changes & validation"));
            assertEquals("The agent\u2019s tests passed after its last change", page.evaluate("() => document.querySelector('#cv .cvres b').innerText"));
            List<?> marks = (List<?>) page.evaluate("() => [...document.querySelectorAll('#cv .cvk')].map(e => e.className.replace('cvk ', '') + ' ' + e.innerText.slice(1))");
            for (String expected : List.of("ok Program started again after the change", "ok Tests after the last change: Maven test: OrderTest",
                    "ok Ran without the fix: Maven test: OrderTest \u00b7 without the fix: 0 passed, 1 failed \u00b7 as a regression test should"))
                assertTrue(marks.stream().anyMatch(m -> String.valueOf(m).startsWith(expected)), expected + " in " + marks);
        } finally {
            page.close();
        }
        String markdown = ActivityPage.markdown(inv, ZONE);
        assertTrue(markdown.contains("**Result:** PASSED (every test passed in its latest run after the last change, after 2 attempts at a fix); "
                + "also checked with 1 request to the program after the change (step ")
                && markdown.contains("without the fix: 0 passed, 1 failed \u00b7 as a regression test should"), markdown);
        Page warn = conclusion(problems, answered("RECORDED", r2Steps(true), FIX_ANSWER, null));
        try {
            warn.click(tab("Changes & validation"));
            assertTrue(((String) warn.evaluate("() => document.querySelector('#cv .cvres').innerText")).contains("a test also passed without the fix, so it may not catch the problem"));
            assertEquals("warn", warn.evaluate("() => [...document.querySelectorAll('#cv .cvk')].filter(e => /Ran without the fix/.test(e.innerText))[0].className.replace('cvk ', '')"));
        } finally {
            warn.close();
        }
        assertTrue(ActivityPage.markdown(answered("RECORDED", r2Steps(true), FIX_ANSWER, null), ZONE).contains("so it may not catch the problem"));
        // REC-229: the fix taken out with git checkout -- and copied back after the test is a run without the fix too
        ActivityStore.Investigation revert = answered("RECORDED", r2Steps(false, true), FIX_ANSWER, null);
        Page rv = conclusion(problems, revert);
        try {
            rv.click(tab("Changes & validation"));
            assertEquals(1L, ((Number) rv.evaluate("() => [...document.querySelectorAll('#cv .cvk')].filter(e => /^.Ran without the fix: .* as a regression test should/.test(e.innerText)).length")).longValue());
        } finally {
            rv.close();
        }
        assertTrue(ActivityPage.markdown(revert, ZONE).contains("without the fix: 0 passed, 1 failed \u00b7 as a regression test should"));
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-58 (REC-224): a click on a Timeline step opens its details: status, who reported it, why, the arguments with Copy, the result "
            + "(a long one folded behind Show all), a link to the Call Log; a click on a link in the row does not; Esc closes it")
    void timelineStepDetails() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = new ArrayList<>(r2Steps(false));
        StringBuilder longOut = new StringBuilder("line 1");
        for (int i = 2; i <= 25; i++) longOut.append("\n    line ").append(i);
        steps.add(mavenRun("./mvnw -B test -Dlong=1", List.of("Passed: OrderTest.rate (1.0 s)"), 1, 0, longOut.toString(), "2026-11-30T17:26:50Z"));
        Page page = conclusion(problems, answered("RECORDED", steps, FIX_ANSWER, null));
        try {
            page.click(tab("Timeline"));
            String key = (String) page.evaluate("() => [...document.querySelectorAll('#tcb tr[data-o]')].filter(r => /git stash/.test(r.innerText))[0].getAttribute('data-o')");
            page.click("#tcb tr[data-o='" + key + "'] td:nth-child(3)", new Page.ClickOptions().setPosition(4, 4));
            String pop = (String) page.evaluate("() => document.getElementById('pop').classList.contains('on') ? document.querySelector('#pop').textContent : ''");
            assertTrue(pop.contains("Step " + key.substring(1) + " \u00b7 Shell: cd /c/demo && git stash push") && pop.contains("AGENT") && pop.contains("OBSERVED")
                    && pop.contains("Arguments") && pop.contains("command: cd /c/demo && git stash push") && pop.contains("Result")
                    && pop.contains("Dropped refs/stash"), pop);
            assertEquals(1, ((Number) page.evaluate("() => document.querySelectorAll('#pop .tlcp').length")).intValue(), "Copy for the arguments");
            page.keyboard().press("Escape");
            assertEquals(Boolean.FALSE, page.evaluate("() => document.getElementById('pop').classList.contains('on')"), "Esc closes it");
            String longKey = (String) page.evaluate("() => [...document.querySelectorAll('#tcb tr[data-o]')].filter(r => /-Dlong=1/.test(r.innerText))[0].getAttribute('data-o')");
            page.click("#tcb tr[data-o='" + longKey + "'] td:nth-child(3)", new Page.ClickOptions().setPosition(4, 4));
            assertEquals("Show all (26 lines)", page.evaluate("() => document.querySelector('#pop details summary').innerText"), "a long result folded");
            page.keyboard().press("Escape");
            // a click on a link, a button or a fold inside the row keeps doing what it did
            assertEquals(Boolean.TRUE, page.evaluate("() => ['a', 'button', 'summary'].every(t => { const e = document.createElement(t); document.querySelector('#tcb tr[data-o] td:nth-child(3)').appendChild(e); "
                    + "const r = tlRowClick({target: e}, 1); e.remove(); return r === true && !document.getElementById('pop').classList.contains('on'); })"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-59 (REC-230): when the agent changed the code itself, its own before/after blocks are folded under the Suggested fix (the recorded change is shown below); without a recorded change they show as before")
    void appliedFixFoldsTheAgentsBlocks() {
        List<String> problems = new ArrayList<>();
        Page applied = conclusion(problems, answered("RECORDED", fixSteps(true), FIX_ANSWER, null));
        try {
            String fix = (String) applied.evaluate("() => document.querySelectorAll('.fv section.fvq')[1].querySelector('.fvp').innerText");
            assertTrue(fix.contains("Use tier.strip() before the lookup.") && !fix.contains("Before:"), fix);
            assertEquals(Boolean.FALSE, applied.evaluate("() => document.querySelector('.fv details.fvagcode').open"), "folded");
            assertTrue(((String) applied.evaluate("() => document.querySelector('.fv details.fvagcode summary').innerText"))
                    .startsWith("The agent (Claude)'s own before and after, as it wrote it"));
            assertEquals(Boolean.TRUE, applied.evaluate("() => !!document.getElementById('fvcode')"), "the recorded change below");
        } finally {
            applied.close();
        }
        Page suggested = conclusion(problems, answered("RECORDED", List.of(), FIX_ANSWER, null));
        try {
            assertEquals(0, ((Number) suggested.evaluate("() => document.querySelectorAll('.fv details.fvagcode').length")).intValue(), "a suggestion only: shown as before");
        } finally {
            suggested.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** REC-154: a fix as the skill asks for it: the regression test first (failing), the change, a build, the test again. */
    private static List<ActivityStore.Step> fixSteps(boolean passesAfter) {
        String obs = "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder";
        return List.of(
                new ActivityStore.Step("OTHER", "Write OrderTest.java", "OK", List.of("Arguments:",
                        "  file_path: C:\\demo\\src\\test\\java\\OrderTest.java", "  content:", "    class OrderTest {", "    }",
                        "Result:", "  filePath: C:\\demo\\src\\test\\java\\OrderTest.java", "  type: create", "  originalFile: null",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: Write"), 30, "2026-11-30T17:25:10Z", "2026-11-30T17:25:10Z"),
                new ActivityStore.Step("OTHER", "IntelliJ test run: OrderTest (0 passed, 1 failed)", "INFO", List.of(
                        "0 passed, 1 failed. Took 1.0 s.", "Failed: OrderTest.rate: expected 0.05", ReportFormat.TECHNICAL_DETAILS,
                        "Tests: passed=0 failed=1 skipped=0 stopped=false", obs), 1000, "2026-11-30T17:25:15Z", "2026-11-30T17:25:16Z"),
                new ActivityStore.Step("OTHER", "Edit BatchPricingService.java", "OK", List.of("Arguments:",
                        "  file_path: C:\\demo\\src\\main\\java\\BatchPricingService.java", "  old_string: RATES.get(order.tier())",
                        "  new_string: RATES.get(order.tier().strip())", "  replace_all: false", "Result:",
                        "  filePath: C:\\demo\\src\\main\\java\\BatchPricingService.java", "  originalFile:", "    package demo;", "    ",
                        "    class BatchPricingService {", "        double price(Order order) {",
                        "            double rate = RATES.get(order.tier());", "        }", "    }",
                        ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"), 40, "2026-11-30T17:25:30Z", "2026-11-30T17:25:30Z"),
                new ActivityStore.Step("OTHER", "Project build", "OK", List.of("Build finished without errors. Took 1 s.",
                        ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA run and build events, observed by Agent Debug Recorder"),
                        1000, "2026-11-30T17:25:35Z", "2026-11-30T17:25:36Z"),
                new ActivityStore.Step("OTHER", "IntelliJ test run: OrderTest (" + (passesAfter ? "1 passed, 0 failed" : "0 passed, 1 failed") + ")",
                        passesAfter ? "OK" : "INFO", List.of(passesAfter ? "1 passed, 0 failed. Took 1.0 s." : "0 passed, 1 failed. Took 1.0 s.",
                        ReportFormat.TECHNICAL_DETAILS, "Tests: passed=" + (passesAfter ? "1 failed=0" : "0 failed=1") + " skipped=0 stopped=false", obs),
                        1000, "2026-11-30T17:25:40Z", "2026-11-30T17:25:41Z"));
    }

    @Test
    @DisplayName("BR-37 (REC-154): Overview tab: Reproduce, Find the cause, Change the code, Validate, Result from the recording; the regression test written first reproduces, the code change is the change; PASSED from the test run after it")
    void overviewTab() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = answered("RECORDED", fixSteps(true), FIX_ANSWER, null);
        Page page = conclusion(problems, inv);
        try {
            assertEquals(List.of("Timeline", "Communication and Call Log", "Runtime Sequence", "Prompt",
                    "Changes & Validation", "Conclusion", "Overview"), page.evaluate("() => [...document.querySelectorAll('#avbar .avt')].map(b => b.childNodes[0].textContent)"));
            assertEquals("\u270e 2 FILES CHANGED \u00b7 AGENT\u2019S TESTS PASSED", page.evaluate("() => document.querySelector('.nowbar .chip.edc').textContent"),
                    "REC-192: says whose tests passed");
            page.click(tab("Overview"));
            String result = (String) page.evaluate("() => document.querySelector('#ov .cvres').innerText");
            assertTrue(result.startsWith("\u2713 The agent\u2019s tests passed after its last change") && result.contains("the recorder does not check the fix itself"), result);
            assertEquals(List.of("ok", "ok", "ok", "ok", "ok"), page.evaluate("() => [...document.querySelectorAll('#ov .cvstg')].map(e => e.className.replace('cvstg ', ''))"),
                    "every stage done: the failing test before the change, the pause, the change, the test after it, the result");
            assertEquals(List.of("Done", "Done", "Done", "Done", "Done"), page.evaluate("() => [...document.querySelectorAll('#ov .cvst')].map(e => e.textContent)"),
                    "each stage's state in words on the right (Ayan, 7 Dec 21:59)");
            String text = (String) page.evaluate("() => document.getElementById('ov').innerText");
            // the test written before the code change is not the change (Ayan, 7 Dec 17:34); written after the pause it is the regression test, under Change the code (22:53)
            assertTrue(text.contains("OrderTest \u00b7 0 passed, 1 failed \u00b7 failed: OrderTest.rate Timeline") && text.contains("Wrote the regression test OrderTest.java first")
                    && !text.contains("OrderTest.java TEST")
                    && text.contains("BatchPricingService.java CODE") && text.contains("Built after the change \u00b7 done")
                    && text.contains("1 pause \u00b7 BatchPricingService.price:11"), text);
            assertEquals(Boolean.TRUE, page.evaluate("() => getComputedStyle(document.getElementById('dbg')).display === 'none'"),
                    "only the Overview is shown on its tab");
            // Replayed to the failing test run before the change: Reproduce is going on, no code changed yet, no Changes tab
            page.evaluate("() => { var s = D.steps.filter(x => /^IntelliJ test run/.test(x.title))[0]; window.__T = s.start + 300; draw(window.__T); }");
            String early = (String) page.evaluate("() => document.getElementById('ov').innerText");
            assertTrue(early.contains("No code changed yet") && early.contains("Wrote the regression test OrderTest.java first"), early);
            assertEquals("3 \u00b7 Change the codewhat the agent (Claude) changed", page.evaluate("() => document.querySelector('#ov .cvstg.cur .cvt').innerText.replace(/\\n/g, '')"),
                    "a regression test written after the pause prepares the fix: the stages never go back (Ayan, 7 Dec 22:53)");
            assertEquals(Boolean.TRUE, page.evaluate("() => [...document.querySelectorAll('#avbar .avt')].some(b => /Changes/.test(b.textContent))"), "REC-295: always there");
            assertEquals("DEBUG", page.evaluate("() => document.querySelector('.nowbar .chip.kindc').textContent"),
                    "REC-160: a test written first is still debugging");
            // Replayed to the build after the change: the Validate stage is the one going on, the result not decided yet
            page.evaluate("() => { var s = D.steps.filter(x => x.title === 'Project build')[0]; window.__T = s.start + 500; draw(window.__T); }");
            assertEquals("4 \u00b7 Validatechecks after the change", page.evaluate("() => document.querySelector('#ov .cvstg.cur .cvt').innerText.replace(/\\n/g, '')"));
            assertTrue(((String) page.evaluate("() => document.querySelector('.nowbar .chip.edc').textContent")).endsWith("CHECKING"));
            assertNotNull(page.evaluate("() => document.querySelector('#ov .cvstg.cur .cvspin')"), "the step going on spins");
            String running = (String) page.evaluate("() => document.querySelector('#ov .cvstg.cur .cvnow').innerText");
            assertTrue(running.contains(" \u00b7 running "), "the running step's time counts up: " + running);
            assertEquals(List.of("Done", "Done", "Done", "Now", "Waiting"), page.evaluate("() => [...document.querySelectorAll('#ov .cvst')].map(e => e.textContent)"),
                    "Done, Now and Waiting while it validates");
            assertEquals("cvblink", page.evaluate("() => getComputedStyle(document.querySelector('#ov .cvstg.cur .cvm')).animationName"),
                    "the current stage's circle blinks (Ayan, 7 Dec 20:09)");
            assertEquals("cvrun", page.evaluate("() => getComputedStyle(document.querySelector('#ov .cvstg.cur .cvrl'), '::after').animationName"),
                    "the line below it runs");
            String banner = (String) page.evaluate("() => document.querySelector('#ov .cvres').innerText");
            assertTrue(banner.startsWith("Validating") && banner.contains("so far:") && banner.contains(" is running")
                    && !banner.contains("NOT VALIDATED"), "what was done so far, not a verdict while it runs (Ayan, 7 Dec 20:11): " + banner);
            assertEquals("FIX", page.evaluate("() => document.querySelector('.nowbar .chip.kindc').textContent"), "REC-160: after the code change");
            assertTrue(page.title().startsWith("Fix: BatchDiscountApp - "), page.title());
        } finally {
            page.close();
        }
        // Debugging only: the Overview says so; the Changes & Validation tab too (REC-295)
        Page none = conclusion(problems, answered("RECORDED", List.of(), FIX_ANSWER, null));
        try {
            assertEquals(Boolean.TRUE, none.evaluate("() => [...document.querySelectorAll('#avbar .avt')].some(b => /Changes/.test(b.textContent))"));
            assertTrue(none.title().startsWith("Debug: BatchDiscountApp - "), none.title());
            assertEquals("DEBUG", none.evaluate("() => document.querySelector('.nowbar .chip.kindc').textContent"));
            none.click(tab("Overview"));
            assertTrue(((String) none.evaluate("() => document.getElementById('ov').innerText")).contains("No code changed"));
        } finally {
            none.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-40 (REC-170): Validate grouped with a mark per outcome; a second change after a check makes attempts; an IntelliJ test run going on shows test by test; step links say \"step N\"")
    void attemptsAndLiveTests() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", fixSteps(true), FIX_ANSWER, null));
        try {
            page.click(tab("Overview"));
            assertEquals(List.of("Build", "Tests"), page.evaluate("() => [...document.querySelectorAll('#ov .cvgroups .cvgh')].map(e => e.firstChild.textContent.trim()).filter(t => t === 'Build' || t === 'Tests')"),
                    "the checks after the change, grouped by kind");
            assertTrue(((Number) page.evaluate("() => document.querySelectorAll('#ov .cvck.ok').length")).intValue() >= 2, "passed checks marked");
            assertEquals("Timeline \u203a", page.evaluate("() => document.querySelector('#ov a.fvstep').textContent"),
                    "in the Overview a link says where it goes, the step number in its tooltip (Ayan, 7 Dec 23:02)");
            assertTrue(((String) page.evaluate("() => document.querySelector('#ov a.fvstep').title")).matches("Steps? [\\d, ]+ in the Timeline.*"));
            // the code changed again after the test after the change, then checked again: two attempts
            List<?> attempts = (List<?>) page.evaluate("""
                    () => { var S=D.steps, e=S.filter(x => /^Edit /.test(x.title) && !/Test/.test(x.title)).pop(),
                        t=S.filter(x => /^IntelliJ test run: .* \\(/.test(x.title)).pop(), L=S[S.length-1];
                      var e2=JSON.parse(JSON.stringify(e)), t2=JSON.parse(JSON.stringify(t));
                      e2.n=S.length+1; e2.start=L.end+1000; e2.end=L.end+1100; S.push(e2);
                      t2.n=S.length+1; t2.start=L.end+2000; t2.end=L.end+3000; S.push(t2);
                      if (D.finish != null) D.finish = t2.end + 20;
                      CV_MEMO={k:null,v:null}; CV_NET={}; draw(t2.end+30);
                      return [...document.querySelectorAll('#ov .cvatt .cvath')].map(a => a.innerText.replace(/\\n/g, ' ')); }""");
            assertEquals(List.of("Attempt 1 Passed", "Attempt 2 Passed"), attempts);
            assertTrue(((String) page.evaluate("() => document.getElementById('ov').innerText")).contains("3 \u00b7 Fix and validate"));
            // a test run going on: the running test, passed and failed ones, the counts so far
            String live = (String) page.evaluate("""
                    () => { var S=D.steps, t=S.filter(x => /^IntelliJ test run: /.test(x.title)).pop(), L=S[S.length-1], r=JSON.parse(JSON.stringify(t));
                      r.n=S.length+1; r.start=L.end+5000; r.end=null; r.status='RUNNING'; r.title='IntelliJ test run: All tests';
                      r.reader=['2 done so far: 1 passed, 1 failed.','Running: A.third','Failed: A.second: expected: <72> but was: <144>','Passed: A.first (200 ms)'];
                      S.push(r); D.finish=null; CV_MEMO={k:null,v:null}; window.__T=r.start+3000; draw(window.__T);
                      var x=document.querySelector('#ov .cvtests'); return x ? x.innerText : ''; }""");
            assertTrue(live.contains("A.third") && live.contains("running") && live.contains("A.second") && live.contains("expected: <72> but was: <144>")
                    && live.contains("A.first"), "test by test while it runs (Ayan, 7 Dec 22:11): " + live);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-41 (REC-175, REC-187): Tabs open on the Timeline; the Overview is the last tab, open on its tab, and folds to one line with the stage marks and the result; One page puts it folded in the right column, above the Conclusion, with Changes & validation folded")
    void overviewFirstAndFoldable() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", fixSteps(true), FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertEquals(Boolean.TRUE, page.evaluate("() => document.body.classList.contains('av-tl')"), "opens on the Timeline (REC-187, Ayan 8 Dec 23:04)");
            page.click(tab("Overview"));
            assertEquals(Boolean.FALSE, page.evaluate("() => document.querySelector('#ov .cvbody') === null"), "open on its own tab");
            page.click("#ov > .phd");
            String folded = (String) page.evaluate("() => document.querySelector('#ov .ovsum').innerText");
            assertTrue(folded.contains("\u2713") && folded.contains("The agent\u2019s tests passed"), "one line: the stage marks and the result: " + folded);
            assertEquals(Boolean.TRUE, page.evaluate("() => document.querySelector('#ov .cvbody') === null"));
            page.click("#ov > .phd");
            assertEquals(Boolean.FALSE, page.evaluate("() => document.querySelector('#ov .cvbody') === null"), "opens again");
            page.click(ONE_PAGE);
            assertEquals(Boolean.TRUE, page.evaluate("() => { const o = document.getElementById('ov'), c = document.getElementById('cc'), v = document.getElementById('cv');"
                    + " return o.parentNode.classList.contains('rcol') && o.nextElementSibling === c && o.previousElementSibling === v; }"),
                    "REC-187: in the right column, after Changes & validation, just above the Conclusion");
            Page fresh = page(problems);
            try {
                fresh.setContent(ActivityApp.report(answered("RECORDED", fixSteps(true), FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
                fresh.click(ONE_PAGE);
                assertEquals(Boolean.TRUE, fresh.evaluate("() => document.querySelector('#ov .cvbody') === null && !!document.querySelector('#ov .ovsum')"),
                        "folded to one line in One page until clicked");
            } finally {
                fresh.close();
            }
            assertEquals(Boolean.TRUE, page.evaluate("() => document.getElementById('cv').classList.contains('folded') && document.querySelector('#cv .cvbody') === null"),
                    "Changes & validation folded in One page");
            page.click("#cv > .phd");
            assertEquals(Boolean.FALSE, page.evaluate("() => document.querySelector('#cv .cvbody') === null"), "one click opens it");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-42 (REC-190): breakpoints set before the prompt: the Timeline's first step is tagged ALREADY SET, the Overview has a callout naming each one and what the agent did there; none without them")
    void breakpointsAlreadySet() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = new ArrayList<>();
        steps.add(new ActivityStore.Step("BREAKPOINT", "Breakpoints at start: 1 active (1 line, 0 other; 1 disabled)", "INFO",
                List.of("Java Exception Breakpoints: Any exception (disabled)", "Line: BatchPricingService.java:11 if rate > 0",
                        ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0,
                "2026-11-30T17:24:59Z", "2026-11-30T17:24:59Z"));
        steps.addAll(fixSteps(true));
        Page page = conclusion(problems, answered("RECORDED", steps, FIX_ANSWER, null));
        try {
            page.click(tab("Timeline"));
            assertEquals("ALREADY SET \u00b7 not by the agent", page.evaluate("() => document.querySelector('.r4t').textContent"));
            page.click(tab("Overview"));
            String box = (String) page.evaluate("() => document.querySelector('#ov .r4c').innerText");
            assertTrue(box.startsWith("!") && box.contains("1 breakpoint was already set before your prompt, not by the agent (Claude)")
                    && box.contains("BatchPricingService.java:11") && box.contains("with a condition")
                    && box.contains("Remove them before a run you want to compare"), box);
        } finally {
            page.close();
        }
        Page none = conclusion(problems, answered("RECORDED", fixSteps(true), FIX_ANSWER, null));
        try {
            none.click(tab("Overview"));
            assertEquals(0, ((Number) none.evaluate("() => document.querySelectorAll('.r4c, .r4t').length")).intValue(), "nothing without them");
        } finally {
            none.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** A pause at BatchPricingService.price:11 with the variables IntelliJ's debugger reported (REC-195). */
    private static ActivityStore.Step pauseWithVars(String at, String customer) {
        return new ActivityStore.Step("STOP", "Paused at BatchPricingService.price:11", "OK",
                List.of("Thread: \"main\"@1", "Frames: demo.BatchPricingService.price:11 < demo.BatchDiscountApp.main:21",
                        "Variable  Type                 Value",
                        "this      BatchPricingService  BatchPricingService[rates=$Proxy12]",
                        "order     Order                Order[customerId=\"" + customer + "\", tier=GOLD]",
                        "Session: BatchDiscountApp", ReportFormat.TECHNICAL_DETAILS,
                        "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"), 0, at, at);
    }

    private static ActivityStore.Step resume(String at) {
        return new ActivityStore.Step("STEP", "Resume the program", "OK", List.of(ReportFormat.TECHNICAL_DETAILS,
                "Tool: xdebug_control_session"), 40, at, at);
    }

    private static ActivityStore.Step read(String title, String tool, String status, List<String> result, String at) {
        List<String> d = new ArrayList<>(result);
        d.add(ReportFormat.TECHNICAL_DETAILS);
        d.add("Tool: " + tool);
        return new ActivityStore.Step("INSPECT", title, status, d, 30, at, at);
    }

    /** Three pauses: values checked and the call stack read; another frame read only; nothing read. */
    private static final List<ActivityStore.Step> READS = List.of(
            evaluate("order.customerId() + \" / \" + order.tier()", "\"CUST-0427 / GOLD\"", "2026-11-30T17:25:02Z"),
            read("Read the call stack", "xdebug_get_stack", "OK", List.of("Arguments:", "  sessionId: 7", "Result:",
                    "  frames: [{\"presentation\":\"price:11, BatchPricingService (demo)\",\"index\":0}]", "  totalFrames: 2"), "2026-11-30T17:25:03Z"),
            read("Evaluate rate", "xdebug_evaluate_expression", "FAILED", List.of("Error: Evaluation failed: Cannot find local variable 'rate'",
                    "Arguments:", "  expression: rate"), "2026-11-30T17:25:03.500Z"),
            resume("2026-11-30T17:25:04Z"),
            pauseWithVars("2026-11-30T17:25:06Z", "CUST-0428"),
            read("Read the variables of frame 1", "xdebug_get_frame_values", "OK", List.of("Arguments:", "  frameIndex: 1",
                    "Result: \u251c\u2500 + this =  {BatchDiscountApp@1444}", "\u2514\u2500 + total = \"184.20\" {BigDecimal@1450}"), "2026-11-30T17:25:07Z"),
            resume("2026-11-30T17:25:08Z"),
            pauseWithVars("2026-11-30T17:25:09Z", "CUST-0429"),
            resume("2026-11-30T17:25:10Z"));

    @Test
    @DisplayName("BR-43 (REC-198): the Timeline's filter: a chip per tag with its count; a chip shows only its steps under the pause they happened at, with the same step numbers; the search keeps its focus and finds checked values; Show all goes back; messages leave the list; Eclipse recordings have none")
    void timelineFilter() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", READS, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String chips = (String) page.evaluate("() => [...document.querySelectorAll('#tlfc .tlfc')].map(b => b.innerText.replace(/\\s+/g, ' ')).join(' | ')");
            assertTrue(chips.startsWith("pause 3 | "), "pauses first, with their count: " + chips);
            int all = ((Number) page.evaluate("() => document.querySelectorAll('#p2b td.n').length")).intValue();
            page.click("#tlfc .tlfc:first-child");
            assertEquals(List.of("Pause 1 \u00b7 BatchPricingService.price:11", "Pause 2 \u00b7 BatchPricingService.price:11",
                    "Pause 3 \u00b7 BatchPricingService.price:11"), page.evaluate("() => [...document.querySelectorAll('#p2b .tlfg')].map(g => g.innerText)"),
                    "one heading per pause");
            List<?> rows = (List<?>) page.evaluate("() => [...document.querySelectorAll('#p2b td.n')].map(t => t.parentNode.children[2].innerText.split('\\n')[0])");
            assertEquals(3, rows.size(), "only the pauses: " + rows);
            assertTrue(rows.stream().allMatch(r -> r.toString().startsWith("Paused at ")), rows.toString());
            assertTrue(((String) page.evaluate("() => document.getElementById('tlfr').innerText")).startsWith("3 of "), "how many are shown");
            page.click("#tlfr .tlfx");
            assertEquals(all, ((Number) page.evaluate("() => document.querySelectorAll('#p2b td.n').length")).intValue(), "Show all: the story again");
            page.click("#tlfq");
            page.keyboard().type("CUST-0427");
            assertEquals("tlfq", page.evaluate("() => document.activeElement.id"), "typing keeps the search box's focus");
            String found = (String) page.evaluate("() => [...document.querySelectorAll('#p2b td.n')].map(t => t.textContent).join(',')");
            assertFalse(found.isEmpty(), "the pause whose checked value has CUST-0427");
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#p2b .msg').length")).intValue(), "messages leave the list");
            page.keyboard().type("-nothing-like-this");
            assertEquals("No step matches the filter.", page.evaluate("() => document.querySelector('#p2b .tlfe').innerText"));
            page.click("#tlfr .tlfx");
            assertEquals("", page.evaluate("() => document.getElementById('tlfq').value"), "Show all empties the search");
            page.setContent(ActivityApp.report(answered("NORMAL", CHECKS, FIX_ANSWER, null), 0, ZONE, "Agentic Debugger for Eclipse"));
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#tlfc .tlfc').length")).intValue(), "Eclipse recordings: no filter");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-44 (REC-195, REC-196, REC-197): each pause shows what was read there: the variables when it paused (open when the agent read nothing, folded under its checks otherwise, without this), the agent's other reads in order with refused ones and another frame's values open; their rows leave the list; a separator is no label")
    void readsAtPause() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", READS, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String checks = (String) page.evaluate("() => document.querySelector('.tlchk table').innerText.replace(/\\s+/g, ' ')");
            assertTrue(checks.contains("order.customerId() \u2192 CUST-0427") && checks.contains("order.tier() \u2192 GOLD") && !checks.contains("/"),
                    "REC-197: the parts without a stray separator: " + checks);
            List<?> boxes = (List<?>) page.evaluate("() => [...document.querySelectorAll('.tlrd')].map(b => b.innerText.replace(/\\s+/g, ' '))");
            assertEquals(2, boxes.size(), boxes.toString());
            String first = boxes.get(0).toString(), second = boxes.get(1).toString();
            assertTrue(first.startsWith("Also read here") && first.contains("Call stack \u2192 2 frames, top: price:11, BatchPricingService")
                    && first.contains("Evaluate: rate \u2192 refused: Evaluation failed: Cannot find local variable 'rate'")
                    && first.indexOf("Call stack") < first.indexOf("Evaluate: rate"), "in order, a refused one too: " + first);
            assertTrue(second.startsWith("Read while paused here") && second.contains("Variables of frame 1 \u2192 2 values")
                    && second.contains("this = (BatchDiscountApp)") && second.contains("total = \"184.20\""), "no checks: its own title; values shown: " + second);
            assertEquals(true, page.evaluate("() => document.querySelector('details.rdd').open"), "another frame's values open (Ayan, 9 Dec 02:17)");
            String rows = (String) page.evaluate("() => [...document.querySelectorAll('td.n')].map(t => t.parentNode.children[2].innerText.split('\\n')[0]).join(' | ')");
            assertFalse(rows.contains("Read the call stack") || rows.contains("Evaluate rate") || rows.contains("Read the variables of frame"),
                    "the reads leave the list: " + rows);
            assertTrue(rows.contains("2 values checked \u00b7 2 other reads") && rows.contains("\u00b7 1 read"), rows);
            List<?> vars = (List<?>) page.evaluate("() => [...document.querySelectorAll('.tlv')].map(v => (v.tagName + ' ' + v.textContent).replace(/\\s+/g, ' '))");
            assertEquals(2, vars.size(), "pauses 2 and 3: " + vars);
            assertTrue(vars.get(0).toString().startsWith("DETAILS ") && vars.get(0).toString().contains("Variables when it paused (1)"), "folded under the reads: " + vars);
            String open = vars.get(1).toString();
            assertTrue(open.startsWith("DIV ") && open.contains("the agent (Claude) read nothing here")
                    && open.contains("order = Order[customerId=\"CUST-0429\", tier=GOLD] (Order)") && !open.contains("this =") && !open.contains("Session"),
                    "shown when nothing was read, without this: " + open);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-45 (REC-199): the Runtime sequence shows the values at each pause: checked ones with a tick, else the variables when it paused, at most two with +N, all on hover; the legend says which is which")
    void runtimeSequenceValues() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", READS, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Runtime sequence"));
            List<?> vals = (List<?>) page.evaluate("() => [...document.querySelectorAll('#seqbox .rsv')].map(g => g.getAttribute('class') + ': ' + [...g.querySelectorAll('text')].map(t => t.textContent).join(' / '))");
            assertEquals(3, vals.size(), vals.toString());
            assertTrue(vals.get(0).toString().startsWith("rsv chk: \u2713 order.customerId() \u2192 CUST-0427"), vals.toString());
            assertTrue(vals.get(2).toString().startsWith("rsv var: order = Order[customerId=\"CUST-0429\""), vals.toString());
            assertTrue(((String) page.evaluate("() => document.querySelector('#seqbox .rsv title').textContent")).startsWith("Checked by the agent (Claude):"));
            String leg = (String) page.evaluate("() => document.querySelector('#seqbox .leg').innerText");
            assertTrue(leg.contains("checked by the agent (Claude)") && leg.contains("variables when it paused"), leg);
            page.setContent(ActivityApp.report(answered("NORMAL", CHECKS, FIX_ANSWER, null), 0, ZONE, "Agentic Debugger for Eclipse"));
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#seqbox .rsv').length")).intValue(), "Eclipse recordings as before");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-46 (REC-201): a logpoint's output that came back in a debugger call shows whole under that call, one row per line with its place, and the row says how many lines")
    void logpointOutput() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> extra = List.of(new ActivityStore.Step("OTHER", "Debug session: drain events", "OK", List.of("Arguments:",
                "  action: DRAIN_EVENTS", "Result:", "  status: running", "  logpoint output (2):",
                "    BatchPricingService.java:11 \u00b7 RATE CUST-0427 0.05", "    BatchPricingService.java:11 \u00b7 RATE CUST-0428 0.10",
                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_control_session"), 30, "2026-11-30T17:25:20Z", "2026-11-30T17:25:20Z"));
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", extra, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String box = (String) page.evaluate("() => document.querySelector('.tllo').innerText.replace(/\\s+/g, ' ')");
            assertTrue(box.startsWith("Logpoint output \u00b7 2 lines") && box.contains("BatchPricingService.java:11 \u00b7 RATE CUST-0427 0.05")
                    && box.contains("RATE CUST-0428 0.10"), box);
            String row = (String) page.evaluate("() => document.querySelector('.tllo').closest('td').innerText.split('\\n')[0]");
            assertTrue(row.contains("Debug session: drain events") && row.contains("2 logpoint lines"), row);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-49 (REC-209): logpoints. A call that set several logpoints is titled and tagged as logpoints from what IntelliJ reported; the hits IntelliJ reported during a call show under it with a logpoint chip, and the logpoint filter shows set, hits and removal; the Runtime sequence draws the hits as LOGGED boxes in time order, hits in a row at one line or taking turns in a loop as one box per line with their count, what differs in bold red, the gap between boxes, and a note where a logpoint was not hit again; Call path says logpoints have none")
    void logpointHits() {
        long t = java.time.Instant.parse("2026-11-30T17:25:21Z").toEpochMilli();
        String hits = "{\"hits\":["
                + "{\"t\":" + t + ",\"p\":\"CatalogController.java:30\",\"c\":\"CatalogController\",\"m\":\"products\",\"l\":30,\"x\":\"CATALOG region=east\"},"
                + "{\"t\":" + (t + 100) + ",\"p\":\"PricingService.java:34\",\"c\":\"PricingService\",\"m\":\"priceFor\",\"l\":34,\"x\":\"PRICE COMPUTED P-SPEAKER 2499.00\"},"
                + "{\"t\":" + (t + 140) + ",\"p\":\"PricingService.java:34\",\"c\":\"PricingService\",\"m\":\"priceFor\",\"l\":34,\"x\":\"PRICE COMPUTED P-MOUSE 899.00\"},"
                + "{\"t\":" + (t + 2000) + ",\"p\":\"CatalogController.java:30\",\"c\":\"CatalogController\",\"m\":\"products\",\"l\":30,\"x\":\"CATALOG region=west\"},"
                + "{\"t\":" + (t + 2100) + ",\"p\":\"PriceKey.java:31\",\"c\":\"PriceKey\",\"m\":\"equals\",\"l\":31,\"x\":\"EQUALS P-SPEAKER WEST\"},"
                + "{\"t\":" + (t + 2130) + ",\"p\":\"PriceKey.java:31\",\"c\":\"PriceKey\",\"m\":\"equals\",\"l\":31,\"x\":\"EQUALS P-MOUSE WEST\"}],\"notKept\":{}}";
        List<ActivityStore.Step> extra = List.of(
                new ActivityStore.Step("BREAKPOINT", "Set 3 breakpoints: PricingService.java:34, PriceKey.java:31, CatalogController.java:30", "OK",
                        List.of("Arguments:", "  breakpoints: [{\"filePath\":\"x\",\"line\":34,\"suspendPolicy\":\"NONE\"... (600 more characters)",
                                "Seen in the IntelliJ debugger:", "  Breakpoint added: PricingService.java:34", "  Breakpoint changed: PricingService.java:34 (doesn't pause)",
                                "  Breakpoint added: PriceKey.java:31 (doesn't pause)", "  Breakpoint added: CatalogController.java:30 (doesn't pause)",
                                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_set_breakpoints"), 80, "2026-11-30T17:25:19Z", "2026-11-30T17:25:19Z"),
                new ActivityStore.Step("OTHER", "Shell: fetch the catalog for East then West", "OK",
                        List.of("Arguments:", "  command: sh fetch-catalog.sh east west", "Logpoint hits seen in IntelliJ IDEA (6):",
                                "    CatalogController.java:30 \u00b7 CATALOG region=east", "    PricingService.java:34 \u00b7 PRICE COMPUTED P-SPEAKER 2499.00",
                                "    PricingService.java:34 \u00b7 PRICE COMPUTED P-MOUSE 899.00", "    CatalogController.java:30 \u00b7 CATALOG region=west",
                                "    PriceKey.java:31 \u00b7 EQUALS P-SPEAKER WEST", "    PriceKey.java:31 \u00b7 EQUALS P-MOUSE WEST",
                                ReportFormat.TECHNICAL_DETAILS, "Tool: Bash", "LogpointHits: " + hits), 3000, "2026-11-30T17:25:20Z", "2026-11-30T17:25:23Z"),
                new ActivityStore.Step("BREAKPOINT", "Remove breakpoints bp#1, bp#2, bp#3", "OK",
                        List.of("Seen in the IntelliJ debugger:", "  Breakpoint removed: PricingService.java:34 (doesn't pause)",
                                "  Breakpoint removed: PriceKey.java:31 (doesn't pause)", "  Breakpoint removed: CatalogController.java:30 (doesn't pause)",
                                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_remove_breakpoints"), 50, "2026-11-30T17:25:30Z", "2026-11-30T17:25:30Z"));
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", extra, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            String text = (String) page.evaluate("() => document.getElementById('tcb').innerText");
            assertTrue(text.contains("Set 3 logpoints: PricingService.java:34, PriceKey.java:31, CatalogController.java:30 (don't pause)"), "set: titled as logpoints");
            assertTrue(text.contains("Remove logpoints bp#1, bp#2, bp#3"), "removed: titled as logpoints");
            String row = (String) page.evaluate("() => document.querySelector('.tllo').closest('td').innerText.split('\\n')[0]");
            assertTrue(row.contains("fetch the catalog") && row.contains("\u25CB 6 logpoint lines"), row);
            String box = (String) page.evaluate("() => document.querySelector('.tllo').innerText.replace(/\\s+/g, ' ')");
            assertTrue(box.startsWith("Logpoint output \u00b7 6 lines") && box.contains("PriceKey.java:31 \u00b7 EQUALS P-MOUSE WEST"), box);
            String chips = (String) page.evaluate("() => document.getElementById('tlfc').innerText.replace(/\\s+/g, ' ')");
            assertTrue(chips.contains("\u25CB logpoint 3"), "the logpoint filter counts set, hits and removal: " + chips);
            page.click(tab("Runtime sequence"));
            String seq = (String) page.evaluate("() => document.getElementById('seqbox').textContent.replace(/\\s+/g, ' ')");
            assertTrue(seq.contains("LOGGED") && seq.contains("line 34 \u00d72") && seq.contains("line 31 \u00d72") && seq.contains("printed"), seq);
            assertTrue(seq.contains("line 34 still set:") && seq.contains("no hits from here"), "the note where line 34 was not hit again: " + seq);
            assertTrue(seq.indexOf("region=east") < seq.indexOf("P-SPEAKER 2499") && seq.indexOf("P-SPEAKER 2499") < seq.indexOf("region=west"), "in time order");
            assertTrue(((Number) page.evaluate("() => document.querySelectorAll('#seqbox .box.lg').length")).intValue() == 4, "four logged boxes");
            assertTrue(((Number) page.evaluate("() => document.querySelectorAll('#seqbox .rsv.lg .dif').length")).intValue() > 0, "what differs is marked");
            page.click("text=Call path");
            String cp = (String) page.evaluate("() => document.getElementById('seqbox').textContent");
            assertTrue(cp.contains("IntelliJ gives no call path for a logpoint hit"), cp);
            // a loop (line 33, line 29, line 33, line 29, ...): one box per place with its hits, taking turns (run of 10 Dec 11:36)
            String loop = (String) page.evaluate("() => { var h=[]; for (var i=0;i<8;i++) { h.push({t:T0+1000+i*20,p:'C.java:33',c:'C',m:'a',l:33,x:'EAST P'+i}); h.push({t:T0+1010+i*20,p:'P.java:29',c:'P',m:'b',l:29,x:'MISS P'+i}); }"
                    + " var E=lpItems({seen:[{args:{LogpointHits:JSON.stringify({hits:h,notKept:{}})}}],T:1e15,pauses:[]});"
                    + " return E.map(function(e){return e.line+'x'+e.hits.length+(e.loop?' turn'+e.loop.at+'/'+e.loop.r:'');}).join(', '); }");
            assertEquals("33x8 turn0/8, 29x8 turn1/8", loop);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-50 (REC-207): a command the agent started in the background and left running at its answer: a note at the top of the Conclusion with its command, description, start, step and port; a line in the Overview; a STILL RUNNING tag and a line on its Timeline step; its answer says so")
    void leftRunning() {
        String lr = "[{\"id\":\"bg7\",\"t\":" + java.time.Instant.parse("2026-11-30T17:25:20Z").toEpochMilli()
                + ",\"cmd\":\"./mvnw -pl shopflow spring-boot:run\",\"what\":\"Start ShopFlow normally on port 8081\",\"port\":\"8081\"}]";
        List<ActivityStore.Step> extra = List.of(
                new ActivityStore.Step("OTHER", "Shell: ./mvnw -pl shopflow spring-boot:run", "OK", List.of("Arguments:",
                        "  command: ./mvnw -pl shopflow spring-boot:run", "  run_in_background: true", "  description: Start ShopFlow normally on port 8081",
                        "Result:", "  stdout: ", "  backgroundTaskId: bg7", ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"), 300, "2026-11-30T17:25:20Z", "2026-11-30T17:25:20Z"),
                new ActivityStore.Step("OTHER", "Agent (Claude): Root cause: PriceKey ignores the region.", "INFO", List.of("Root cause: PriceKey ignores the region.",
                        ReportFormat.TECHNICAL_DETAILS, "Message: from agent (Claude), answer, waiting for you; 1 background command still running",
                        "Source: agent hook, sent by the agent (Claude)"), 0, "2026-11-30T17:25:30Z", "2026-11-30T17:25:30Z"),
                new ActivityStore.Step("OTHER", "When the agent (Claude) answered: program ended \u00b7 1 background command still running", "INFO",
                        List.of("Left running by the agent (Claude): ./mvnw -pl shopflow spring-boot:run", ReportFormat.TECHNICAL_DETAILS,
                                "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder", "LeftRunning: " + lr), 0, "2026-11-30T17:25:30Z", "2026-11-30T17:25:30Z"));
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", extra, FIX_ANSWER, null));
        try {
            String note = (String) page.evaluate("() => document.querySelector('.fvnote.lr').innerText.replace(/\\s+/g, ' ')");
            assertTrue(note.startsWith("\u26A0 Still running when the agent (Claude) answered: ./mvnw -pl shopflow spring-boot:run \u00b7 \u201cStart ShopFlow normally on port 8081\u201d"), note);
            assertTrue(note.contains("and still running at its answer. It keeps port 8081 busy until you stop it. Timeline \u203a")
                    && note.matches(".*\\(step \\d+\\).*"), note);
            page.click(tab("Overview"));
            String bar = (String) page.evaluate("() => document.querySelector('.cvres.lr').innerText.replace(/\\s+/g, ' ')");
            assertTrue(bar.contains("Still running when the agent (Claude) answered: 1 background command") && bar.contains("./mvnw -pl shopflow spring-boot:run") && bar.contains("port 8081"), bar);
            page.click(tab("Timeline"));
            String row = (String) page.evaluate("() => document.querySelector('.lrchip').closest('tr').innerText.replace(/\\s+/g, ' ')");
            assertTrue(row.contains("STILL RUNNING") && row.contains("Start ShopFlow normally on port 8081 \u00b7 started in the background, not stopped by the agent (Claude)"), row);
            String text = (String) page.evaluate("() => document.getElementById('tcb').innerText");
            assertTrue(text.contains("its answer \u00b7 1 background command still running"), "the answer says so");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-47 (PERF-2): live, a part that did not change is not written again; in Tabs only the tab shown is built, the next one when opened; nothing moves while live; hidden, the page stops its clock; each part can be switched off")
    void liveCostSavers() {
        for (boolean on : new boolean[]{true, false}) {
            List<String> problems = new ArrayList<>();
            Page page = page(problems);
            try {
                page.setContent(ActivityApp.shell(false));
                page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.adAction=function(){return '';};"
                        + (on ? "" : "window.AD_PERF={a:false,b:false,calm:false,hid:false};") + ActivityApp.update(investigation(false), 0, ZONE)));
                page.click(tab("Timeline"));
                assertEquals(on, page.evaluate("() => {const a=document.getElementById('tcb');draw(window.__T);return a===document.getElementById('tcb');}"),
                        on ? "the same Timeline is kept" : "off: written again, as before");
                assertEquals(on, page.evaluate("() => document.getElementById('seqbox').innerHTML===''"),
                        on ? "the Runtime sequence tab is not built while hidden" : "off: built while hidden");
                page.click(tab("Runtime sequence"));
                assertTrue(((Number) page.evaluate("() => document.querySelectorAll('#seqbox .map').length")).intValue() > 0, "built when opened");
                assertEquals(on, page.evaluate("() => document.body.classList.contains('calm')"), "calm animations");
                if (on) {
                    assertEquals("none", page.evaluate("() => {document.body.insertAdjacentHTML('beforeend','<span class=\"spin\" id=\"t47\"></span>');"
                            + "return getComputedStyle(document.getElementById('t47')).animationName;}"), "live: nothing moves, not even an '!important' animation");
                    page.evaluate("() => adShown(false)");
                    assertEquals("paused", page.evaluate("() => getComputedStyle(document.querySelector('#avbar')).animationPlayState"), "hidden: still");
                    page.evaluate("() => adShown(true)");
                    assertEquals(Boolean.FALSE, page.evaluate("() => document.body.classList.contains('adhid')"), "shown again");
                }
            } finally {
                page.close();
            }
            assertEquals(List.of(), problems, "no script error and no dialog");
        }
        // a report is drawn as before: every part built, nothing kept
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertEquals(Boolean.FALSE, page.evaluate("() => document.body.classList.contains('calm')"), "report: no PERF-2");
            assertEquals(Boolean.FALSE, page.evaluate("() => document.getElementById('seqbox').innerHTML===''"), "report: every part built");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-48 (PERF-3): a live view times its redraws; Live View Performance hands them to IntelliJ, nothing over the page; the minute's line for idea.log goes through adAction('perfLog'); a report counts nothing")
    void liveViewPerformance() {
        List<String> problems = new ArrayList<>();
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.shell(false));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.__sent=[];window.adAction=function(n,a){window.__sent.push(n+' '+a);return '';};"
                    + ActivityApp.update(investigation(false), 0, ZONE)));
            page.evaluate("() => draw(window.__T)");
            assertTrue(((Number) page.evaluate("() => LVS.n")).intValue() >= 1, "redraws counted");
            page.evaluate("() => adPerfShow()");
            String box = (String) page.evaluate("() => window.__sent.filter(s => s.startsWith('perfShow '))[0] || ''");
            assertTrue(box.startsWith("perfShow This recording (") && box.contains(" redraw") && box.contains("Last minute or less:")
                    && box.contains("redraw on change on, visible tab only on, still on, pause when hidden on"), box);
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#lvsp').length")).intValue(), "nothing over the page");
            page.evaluate("() => lvsLog()");
            String line = (String) page.evaluate("() => window.__sent.filter(s => s.startsWith('perfLog '))[0] || ''");
            assertTrue(line.startsWith("perfLog live view: last ") && line.contains("; this recording (") && line.contains("; view "), line);
            assertEquals(0, ((Number) page.evaluate("() => LVS.pn")).intValue(), "the minute starts again");
        } finally {
            page.close();
        }
        Page report = page(problems);
        try {
            report.setContent(ActivityApp.report(investigation(true), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            assertEquals(Boolean.TRUE, report.evaluate("() => lvsText().startsWith('Nothing measured yet')"), "a report counts nothing");
        } finally {
            report.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-38 (REC-154): Changes & validation tab: the result, the checklist, one net change per file, the same check before and after, every check after the change; FAILED when the test still fails; the Markdown section")
    void changesAndValidationTab() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = answered("RECORDED", fixSteps(true), FIX_ANSWER, null);
        Page page = conclusion(problems, inv);
        try {
            page.click(tab("Changes & validation"));
            assertEquals("The agent\u2019s tests passed after its last change", page.evaluate("() => document.querySelector('#cv .cvres b').innerText"),
                    "REC-192: whose tests passed");
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#cv .cvag').length")).intValue(),
                    "REC-192: no cut-off quote of the agent; the Conclusion has its words");
            List<?> marks = (List<?>) page.evaluate("() => [...document.querySelectorAll('#cv .cvk')].map(e => e.className.replace('cvk ', '') + ' ' + e.innerText.slice(1))");
            for (String expected : List.of("ok Problem reproduced before the change: OrderTest", "ok Cause seen in the debugger step 3",
                    "ok Built after the last change step 7", "todo The program started before the change was not started again; the tests ran the changed code",
                    "ok Tests after the last change: OrderTest", "todo No request sent after the change"))
                assertTrue(marks.stream().anyMatch(m -> String.valueOf(m).startsWith(expected)), expected + " in " + marks);
            assertEquals(List.of("cvdel:         double rate = RATES.get(order.tier());", "cvadd:         double rate = RATES.get(order.tier().strip());"),
                    page.evaluate("() => [...document.querySelectorAll('#cv span.cvdel, #cv span.cvadd')].filter(e => /rate/.test(e.innerText))"
                            + ".map(e => e.className + ': ' + e.innerText.replace(/^\\d*[\\u2212+]/, ''))"), "the net change, whole lines");
            assertEquals(List.of("OrderTest", "0 passed, 1 failed \u00b7 failed: OrderTest.rate step 5 \u203a", "1 passed, 0 failed step 8 \u203a", "differs"),
                    page.evaluate("() => [...document.querySelectorAll('#cv table.cvtab')[0].rows[1].cells].map(c => c.innerText)"));
            assertEquals(List.of("step 7 \u203a", "step 8 \u203a"), page.evaluate("() => [...document.querySelectorAll('#cv table.cvtab')[1].rows].slice(1).map(r => r.cells[0].innerText)"));
        } finally {
            page.close();
        }
        Page failed = conclusion(problems, answered("RECORDED", fixSteps(false), FIX_ANSWER, null));
        try {
            failed.click(tab("Changes & validation"));
            assertEquals("The agent\u2019s tests failed after its last change", failed.evaluate("() => document.querySelector('#cv .cvres b').innerText"));
            assertTrue(((String) failed.evaluate("() => document.querySelector('#cv .cvres').innerText")).contains("OrderTest still fails after the change"));
            assertTrue(((String) failed.evaluate("() => document.getElementById('cv').innerText")).contains("0 passed, 1 failed \u00b7 failed: OrderTest.rate step 5"),
                    "REC-161: the failed test by name");
        } finally {
            failed.close();
        }
        String markdown = ActivityPage.markdown(inv, ZONE);
        assertTrue(markdown.contains("## Changes and validation (recorded)") && markdown.contains("**Result:** PASSED")
                && markdown.contains("  - OrderTest: 0 passed, 1 failed \u00b7 failed: OrderTest.rate (step 5)")
                && markdown.contains("`BatchPricingService.java` CODE, 1 edit (step 6)"), markdown);
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-39 (REC-162, REC-189, REC-191; 0.5.4): tokens and cost at the top of the Overview under the Agent and Run lines, cost first and labelled as an estimate at API prices, then the numbers as Claude Code's /usage shows them, in total and per prompt; nothing without them")
    void tokensInOverview() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation i = answered("RECORDED", fixSteps(true), FIX_ANSWER, null);
        ActivityStore.Investigation inv = new ActivityStore.Investigation(i.id(), i.mode(), i.client(), i.request(), i.requestExact(),
                i.startedAt(), i.steps(), i.droppedSteps(), i.outcome(), i.conclusion(), i.cleanup(), i.reportFile(), i.finishedAt(),
                i.program(), i.programWhere(), i.lastActivity(), i.analysis(), i.skill(), i.model(), i.effort(), UsageTest.USAGE);
        Page page = conclusion(problems, inv);
        try {
            page.click(tab("Overview"));
            // at the top of the Overview (REC-189, Ayan 8 Dec 23:11), as tiles (REC-170); the per prompt lines stay
            String text = (String) page.evaluate("() => document.querySelector('#ov .ovtop').innerText");
            assertTrue(text.contains("AGENT") && text.contains("AS REPORTED") && text.contains("RUN") && text.contains("OBSERVED")
                    && text.contains("model claude-opus-5-5") && text.contains("Estimated cost")
                    && text.contains("at API prices; on a Claude subscription, this run counts toward your usage limits instead")
                    && text.contains("$0.02") && text.contains("Model calls") && text.contains("Input") && text.contains("Output")
                    && text.contains("Cache read") && text.contains("Cache write") && !text.contains("Input in all")
                    && text.contains("claude-opus-5-5: 130 input, 50 output, 30.0k cache read, 1.5k cache write ($0.0223)")
                    && text.contains("2 model calls \u00b7 95% of input tokens from cache")
                    && text.contains("Why does the order stay?: ") && text.contains("Now fix it: "), text);
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#ag').length")).intValue(), "no Agent details section of its own");
        } finally {
            page.close();
        }
        Page none = conclusion(problems, i);
        try {
            assertEquals(0, ((Number) none.evaluate("() => document.querySelectorAll('.cvtiles').length")).intValue());
        } finally {
            none.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-30 (REC-126): in the live view, the code place of a breakpoint row and a pause row opens the editor (File.java:line, class and line)")
    void timelineOpensCode() {
        List<String> problems = new ArrayList<>();
        String at = "2026-11-30T17:25:02Z";
        List<ActivityStore.Step> extra = List.of(new ActivityStore.Step("BREAKPOINT", "Set breakpoint BatchPricingService.java:11", "OK",
                List.of("Arguments:", "  line: 11", ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_set_breakpoint"), 60, at, at));
        Page live = liveView(problems, with(extra, false));
        try {
            live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
            live.click(tab("Timeline"));
            live.click("td a.srcl:has-text('BatchPricingService.java:11')");
            assertEquals(List.of("openSource", "BatchPricingService.java", "11"), live.evaluate("() => window.__calls[0]"));
            live.click("td a.srcl:has-text('BatchPricingService.price:11')");
            assertEquals(List.of("open", "BatchPricingService", "11"), live.evaluate("() => window.__calls[1]"));
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            live.close();
        }
    }

    @Test
    @DisplayName("BR-51 (0.5.5, Ayan 19 Dec 2026): an IntelliJ recording is replayed in its HTML report only: the IDE's view, finished, has Open report and no replay controls; the report has one replay (every call) and Follow, which keeps the current Timeline row and call-log row in view in Tabs; Tabs before One Page")
    void replayOnlyInTheReport() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation done = withReportFile(finishedWithTable(), "C:/reports/run.html");
        Page live = liveView(problems, done);
        try {
            String bar = (String) live.evaluate("() => document.querySelector('.nowbar').innerText");
            assertTrue(bar.contains("Open report"), bar);
            assertTrue(!bar.contains("Previous") && !bar.contains("Play") && !bar.contains("Restart"), bar);
            assertEquals("", live.evaluate("() => document.getElementById('scrub').innerHTML"), "no Drag to any moment in the IDE");
            live.evaluate("() => rplShow(0)");
            assertEquals(Boolean.FALSE, live.evaluate("() => RPL.on"), "a replay cannot start in the IDE");
        } finally {
            live.close();
        }
        Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1000, 420));
        page.onPageError(error -> problems.add("page error: " + error));
        try {
            page.setContent(ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            String bar = (String) page.evaluate("() => document.querySelector('.nowbar').innerText");
            assertTrue(bar.contains("Previous") && bar.contains("Play") && bar.contains("Follow") && !bar.contains("debugger events only")
                    && !bar.contains("Replay all calls"), bar);
            assertEquals(Boolean.TRUE, page.evaluate("() => document.getElementById('rplf').checked"), "Follow starts on");
            page.click(tab("Timeline"));
            page.evaluate("() => rplShow(rplRows().length-1)");
            String inView = "() => {const r=document.querySelector('#p2b tr.cur');if(!r)return 'no current row';"
                    + "const b=r.getBoundingClientRect();return b.bottom>0&&b.top<window.innerHeight?'ok':'out of view '+b.top;}";
            // the follow scroll is smooth and starts in the next frame: wait for it (up to 5 s on a slow CI runner)
            try {
                page.waitForFunction("() => (" + inView + ")() === 'ok'", null, new Page.WaitForFunctionOptions().setTimeout(5000));
            } catch (com.microsoft.playwright.TimeoutError timeout) {
                // reported by the assertion below, with where the row is
            }
            assertEquals("ok", page.evaluate(inView), "Follow: the current Timeline row is in view");
            // Follow in the call log: its current row in view inside the log's own box
            page.click(tab("Communication and Call Log"));
            page.evaluate("() => rplShow(rplRows().length-1)");
            String logInView = "() => {const b=document.getElementById('logsc'),r=b&&b.querySelector('li.cur');if(!r)return 'no current row';"
                    + "const x=b.getBoundingClientRect(),y=r.getBoundingClientRect();return y.bottom>x.top&&y.top<x.bottom?'ok':'out of the box';}";
            assertEquals("ok", page.evaluate(logInView), "Follow: the current call-log row is in view");
            // Tabs first, then One Page; tab names in title case
            assertEquals(List.of("Tabs", "One Page"), page.evaluate("() => [...document.querySelectorAll('#avbar .avsw button')].map(b => b.textContent)"));
            page.click(tab("Timeline"));
            // a tab change puts the page back where that tab was, now and once more in the next frame (avRestore):
            // let it finish before the page is moved to the top, so only Follow can move it afterwards
            page.evaluate("() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)))");
            page.evaluate("() => {document.getElementById('rplf').click();window.scrollTo(0,0);}");
            assertEquals(0, ((Number) page.evaluate("() => Math.round(window.scrollY)")).intValue(), "at the top before the replay steps");
            page.evaluate("() => {rplShow(0);rplShow(rplRows().length-1);}");
            page.waitForTimeout(700);
            assertEquals(0, ((Number) page.evaluate("() => Math.round(window.scrollY)")).intValue(), "Follow off: the page stays where it is");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BR-52 (0.5.5, Ayan 19 Dec 2026): a narrow view (the tool window next to the terminal) hides the Timeline's two time columns, the time stays in the tooltip of the step's number; a wide view (separate or maximized window) keeps them")
    void narrowTimelineDropsTimeColumns() {
        List<String> problems = new ArrayList<>();
        String report = ActivityApp.report(finishedWithTable(), 0, ZONE, "Agent Debug Recorder for IntelliJ");
        String shown = "() => {const t=document.querySelector('#p2b table.c td.t');return t?getComputedStyle(t).display:'no time cell';}";
        for (int[] size : new int[][]{{520, 600}, {1366, 700}}) {
            boolean narrow = size[0] <= 620;
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(size[0], size[1]));
            page.onPageError(error -> problems.add("page error: " + error));
            try {
                page.setContent(report);
                page.click(tab("Timeline"));
                assertEquals(narrow ? "none" : "table-cell", page.evaluate(shown), size[0] + " px wide");
                String tip = (String) page.evaluate("() => document.querySelector('#p2b table.c td.n').title");
                assertTrue(tip.matches("\\d+:\\d\\d.*"), "the start time in the number's tooltip: " + tip);
            } finally {
                page.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-53 (0.5.6, Ayan 19 Dec 2026): in the live view, an update that arrives while the mouse button is down waits, so the click is not lost; it is drawn right after; never more than 1.5 s, and losing the focus ends the wait")
    void updatesWaitForAPress() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation first = liveWith(null, "BatchDiscountApp");
        ActivityStore.Step extra = new ActivityStore.Step("OTHER", "Shell: echo one more", "OK", List.of(), 5,
                "2026-11-30T17:25:20Z", "2026-11-30T17:25:20.005Z");
        String next = ActivityApp.update(liveWith(extra, "BatchDiscountApp"), 0, ZONE);
        String count = "() => document.querySelector('#avbar .avt .avn').textContent";
        Page live = liveView(problems, first);
        try {
            String before = (String) live.evaluate(count);
            // press on the Prompt tab, an update arrives (the Timeline's count changes, which rebuilds the tab bar), release
            live.hover(tab("Prompt"));
            live.mouse().down();
            live.evaluate("() => { window.__btn = document.querySelector(\"#avbar .avt:nth-child(1)\"); }");
            live.addScriptTag(new Page.AddScriptTagOptions().setContent(next));
            assertEquals(before, live.evaluate(count), "the update waits while the button is down");
            assertEquals(Boolean.TRUE, live.evaluate("() => window.__btn.isConnected"), "the tabs were not rebuilt under the press");
            live.mouse().up();
            assertEquals(Boolean.TRUE, live.evaluate("() => document.body.classList.contains('av-pr')"), "the click on Prompt counted");
            live.waitForTimeout(100);
            assertEquals(String.valueOf(Integer.parseInt(before) + 1), live.evaluate(count), "the waiting update is drawn after the click");
        } finally {
            live.close();
        }
        // a press longer than 1.5 s (selecting text) lets updates through
        Page held = liveView(problems, first);
        try {
            String before = (String) held.evaluate(count);
            held.hover("#top");
            held.mouse().down();
            held.waitForTimeout(1600);
            held.addScriptTag(new Page.AddScriptTagOptions().setContent(next));
            assertEquals(String.valueOf(Integer.parseInt(before) + 1), held.evaluate(count), "after 1.5 s the update is drawn under the press");
            held.mouse().up();
        } finally {
            held.close();
        }
        // the button released outside the page: losing the focus ends the wait
        Page blurred = liveView(problems, first);
        try {
            String before = (String) blurred.evaluate(count);
            blurred.hover("#top");
            blurred.mouse().down();
            blurred.addScriptTag(new Page.AddScriptTagOptions().setContent(next));
            assertEquals(before, blurred.evaluate(count));
            blurred.evaluate("() => window.dispatchEvent(new Event('blur'))");
            blurred.waitForTimeout(100);
            assertEquals(String.valueOf(Integer.parseInt(before) + 1), blurred.evaluate(count), "drawn once the focus is gone");
        } finally {
            blurred.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-54 (0.5.7, Ayan 19 Dec 2026): in the live view the Timeline follows from the start: a long Timeline opens at the newest row, a draw that makes the page taller without a new row keeps it there; scrolled up, it stays; an investigation already finished when the page opens is not followed")
    void timelineFollowsFromTheStart() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        String bottom = "() => document.documentElement.scrollHeight - window.innerHeight";
        String taller = "() => { var d = document.createElement('div'); d.style.height = '600px'; document.body.appendChild(d); draw(window.__T); }";
        Page live = page(problems);
        try {
            live.setViewportSize(1000, 700);
            live.setContent(ActivityApp.shell(false));
            live.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(steps(40, now), 0, ZONE)));
            live.waitForTimeout(1200);
            assertEquals(Boolean.TRUE, live.evaluate("() => document.body.classList.contains('av-tl')"), "the live view opens on the Timeline");
            double end = ((Number) live.evaluate(bottom)).doubleValue();
            assertTrue(end > 400, "the Timeline is long enough to scroll (" + end + ")");
            assertEquals(end, ((Number) live.evaluate("() => window.scrollY")).doubleValue(), 2.0, "opened at the newest row, without scrolling by hand");
            // the page grows by 600 px without a new row (more than the 120 px of "at the bottom")
            live.evaluate(taller);
            live.waitForTimeout(1200);
            assertEquals(((Number) live.evaluate(bottom)).doubleValue(), ((Number) live.evaluate("() => window.scrollY")).doubleValue(), 2.0,
                    "still at the newest row after the page grew");
            // scrolled up to read: the page stays, also when it grows and when rows arrive
            live.evaluate("() => window.scrollTo(0, 200)");
            live.waitForTimeout(200);
            live.evaluate(taller);
            live.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(43, now), 0, ZONE)));
            live.waitForTimeout(1200);
            assertEquals(200, ((Number) live.evaluate("() => window.scrollY")).doubleValue(), 2.0, "scrolled up: the page stays");
            // back at the bottom: it follows again
            live.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
            live.waitForTimeout(200);
            live.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(46, now), 0, ZONE)));
            live.evaluate(taller);
            live.waitForTimeout(1200);
            assertEquals(((Number) live.evaluate(bottom)).doubleValue(), ((Number) live.evaluate("() => window.scrollY")).doubleValue(), 2.0,
                    "back at the bottom: it follows again");
        } finally {
            live.close();
        }
        Page done = page(problems);
        try {
            done.setViewportSize(1000, 700);
            done.setContent(ActivityApp.shell(false));
            done.addScriptTag(new Page.AddScriptTagOptions()
                    .setContent("window.adAction=function(){return '';};" + ActivityApp.update(steps(40, now, true), 0, ZONE)));
            done.waitForTimeout(1200);
            assertEquals(0, ((Number) done.evaluate("() => window.scrollY")).doubleValue(), 2.0, "a finished investigation opens where it did, at the top");
        } finally {
            done.close();
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("BR-55 (0.5.7, Ayan 19 Dec 2026 23:31): in One page the live Timeline follows its newest row, scrolled up it stays; in Tabs, Communication and Call Log follows only in a window wide enough to keep the diagram beside the log (1100 px)")
    void onePageAndCommunicationFollow() {
        List<String> problems = new ArrayList<>();
        java.time.Instant now = java.time.Instant.now();
        String end = "() => { var b = document.getElementById('p2b').getBoundingClientRect().bottom; return b; }";
        Page one = liveView(problems, steps(40, now));
        try {
            one.setViewportSize(1000, 700);
            one.evaluate("() => avSet('page', null)");
            one.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(43, now), 0, ZONE)));
            one.waitForTimeout(1200);
            double e = ((Number) one.evaluate(end)).doubleValue();
            assertTrue(e <= 700 && e > 100, "One page: the Timeline's newest row is in view (its end at " + e + ")");
            one.evaluate("() => window.scrollTo(0, 0)");
            one.waitForTimeout(200);
            one.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(46, now), 0, ZONE)));
            one.waitForTimeout(1200);
            assertEquals(0, ((Number) one.evaluate("() => window.scrollY")).doubleValue(), 2.0, "One page, scrolled up: the page stays");
        } finally {
            one.close();
        }
        String bottom = "() => document.documentElement.scrollHeight - window.innerHeight";
        for (int width : List.of(1300, 900)) {
            Page ad = liveView(problems, steps(40, now));
            try {
                ad.setViewportSize(width, 600);
                ad.evaluate("() => avSet('tabs', 'ad')");
                ad.waitForTimeout(200);
                ad.evaluate("() => window.scrollTo(0, 0)");
                ad.waitForTimeout(200);
                if (width == 1300) ad.evaluate("() => window.scrollTo(0, document.documentElement.scrollHeight)");
                ad.waitForTimeout(200);
                ad.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(steps(46, now), 0, ZONE)));
                ad.waitForTimeout(1200);
                double y = ((Number) ad.evaluate("() => window.scrollY")).doubleValue();
                if (width == 1300) assertEquals(((Number) ad.evaluate(bottom)).doubleValue(), y, 2.0, "wide: Communication follows to the newest entry");
                else assertEquals(0, y, 2.0, "narrow: Communication does not scroll, the diagram stays in view");
            } finally {
                ad.close();
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("BR-56 (0.5.9, Ayan 20 Dec 2026 01:43): in the live view the place of a logpoint output line (File.java:line) opens the editor; the saved report keeps it as text")
    void logpointOutputOpensCode() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> extra = List.of(new ActivityStore.Step("OTHER", "Debug session: drain events", "OK", List.of("Arguments:",
                "  action: DRAIN_EVENTS", "Result:", "  status: running", "  logpoint output (1):",
                "    InventoryService.java:25 \u00b7 reserve P-BACKPACK qty=1 stockBefore=25",
                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_control_session"), 30, "2026-11-30T17:25:20Z", "2026-11-30T17:25:20Z"));
        Page live = liveView(problems, with(extra, false));
        try {
            live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
            live.click(tab("Timeline"));
            live.click(".tllo a.srcl:has-text('InventoryService.java:25')");
            assertEquals(List.of("openSource", "InventoryService.java", "25"), live.evaluate("() => window.__calls[0]"));
        } finally {
            live.close();
        }
        Page page = page(problems);
        try {
            page.setContent(ActivityApp.report(answered("RECORDED", extra, FIX_ANSWER, null), 0, ZONE, "Agent Debug Recorder for IntelliJ"));
            page.click(tab("Timeline"));
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('.tllo a').length")).intValue(), "the report keeps the place as text");
            String box = (String) page.evaluate("() => document.querySelector('.tllo').innerText");
            assertTrue(box.contains("InventoryService.java:25"), box);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-60 (REC-232): Clear tells the plugin and drops the tabs and their counts; another view follows the plugin's word; "
            + "a view opened after Clear stays empty; Show the last one again tells the plugin and brings it back")
    void clearReachesEveryView() {
        List<String> problems = new ArrayList<>();
        Page one = page(problems);
        Page two = page(problems);
        Page later = page(problems);
        String id = investigation(true).id();
        String calls = "window.calls=[];window.adAction=function(n,a){calls.push(n+'|'+(a||''));return '';};";
        try {
            for (Page p : List.of(one, two)) {
                p.setContent(ActivityApp.shell(false));
                p.addScriptTag(new Page.AddScriptTagOptions().setContent(calls + ActivityApp.update(investigation(true), 0, ZONE)));
                assertEquals(1, ((Number) p.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "tabs before Clear");
            }
            one.evaluate("() => clearView()");
            assertEquals(List.of("viewCleared|" + id), one.evaluate("() => calls"), "the plugin is told which one was cleared");
            assertEquals(0, ((Number) one.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "no tabs, no 73");
            assertTrue(((String) one.evaluate("() => document.getElementById('top').innerText")).contains("Ready for the next investigation"));

            two.evaluate("() => { " + ActivityApp.clearedScript("someone-else") + " }");
            assertEquals(1, ((Number) two.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "another id: ignored");
            two.evaluate("() => { " + ActivityApp.clearedScript(id) + " }");
            assertEquals(0, ((Number) two.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "the plugin's word clears it");
            assertEquals(List.of(), two.evaluate("() => calls"), "and it does not tell the plugin again");
            two.addScriptTag(new Page.AddScriptTagOptions().setContent(ActivityApp.update(investigation(true), 0, ZONE)));
            assertEquals(0, ((Number) two.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "stays empty on updates");

            later.setContent(ActivityApp.shell(false));
            later.addScriptTag(new Page.AddScriptTagOptions().setContent(calls + ActivityApp.clearedScript(id)
                    + ActivityApp.update(investigation(true), 0, ZONE)));
            assertTrue(((String) later.evaluate("() => document.getElementById('top').innerText")).contains("Ready for the next investigation"),
                    "a view opened after Clear starts empty");

            one.evaluate("() => showLast()");
            assertEquals(List.of("viewCleared|" + id, "viewShown|" + id), one.evaluate("() => calls"));
            assertEquals(1, ((Number) one.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "back, with its tabs");
            two.evaluate("() => { " + ActivityApp.clearedScript(null) + " }");
            assertEquals(1, ((Number) two.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "the other view too");

            later.addScriptTag(new Page.AddScriptTagOptions().setContent(
                    ActivityApp.update(investigation(false), 0, ZONE).replace(id, "bbbb1111-2222-3333-4444-555566667777")));
            assertEquals(1, ((Number) later.evaluate("() => document.querySelectorAll('#avbar').length")).intValue(), "a new recording shows as usual");
            assertEquals(List.of(), problems, "no script error and no dialog");
        } finally {
            one.close();
            two.close();
            later.close();
        }
    }

    private static ActivityStore.Step edit(String old, String neu, String at) {
        return new ActivityStore.Step("OTHER", "Edit BatchPricingService.java", "OK", List.of("Arguments:",
                "  file_path: C:\\demo\\src\\main\\java\\BatchPricingService.java", "  old_string: " + old, "  new_string: " + neu,
                "  replace_all: false", "Result:", "  filePath: C:\\demo\\src\\main\\java\\BatchPricingService.java",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"), 40, at, at);
    }

    /** The run of 22 Dec 00:30: the fix taken out and put back with Edit; the program started and checked in one command of several lines. */
    private static List<ActivityStore.Step> undoSteps() {
        List<ActivityStore.Step> steps = new ArrayList<>(fixSteps(false));
        String one = "./mvnw -B -q -Dtest=OrderTest test";
        steps.add(edit("strip()", "strip().toUpperCase()", "2026-11-30T17:25:50Z"));
        steps.add(mavenRun(one, List.of("Passed: OrderTest.rate (1.0 s)"), 1, 0, "exit=0", "2026-11-30T17:26:00Z"));
        steps.add(edit("strip().toUpperCase()", "strip()", "2026-11-30T17:26:05Z"));   // the fix taken out
        steps.add(mavenRun(one, List.of("Failed: OrderTest.rate: expected 0.05"), 0, 1, "exit=1", "2026-11-30T17:26:10Z"));
        steps.add(edit("strip()", "strip().toUpperCase()", "2026-11-30T17:26:15Z"));   // and put back
        steps.add(mavenRun("./mvnw -B test", List.of("Passed: OrderTest.rate (1.0 s)", "Passed: AppTest.starts (0.5 s)"), 2, 0, "exit=0", "2026-11-30T17:26:20Z"));
        steps.add(new ActivityStore.Step("OTHER", "Shell: ./mvnw -B spring-boot:run > app.log 2>&1 &", "OK", List.of("Arguments:", "  command:",
                "    ./mvnw -B spring-boot:run > app.log 2>&1 &", "    sleep 20; grep -n Mapping src/main/java/OrderController.java",
                "    curl -s -X POST http://localhost:8081/api/orders -d {} -w \"HTTP %{http_code}\"",
                "Result:", "  stdout:", "    3:import org.springframework.web.bind.annotation.PostMapping;", "    HTTP 409",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"), 20_000, "2026-11-30T17:26:30Z", "2026-11-30T17:26:50Z"));   // before the answer (17:26:57)
        return steps;
    }

    @Test
    @DisplayName("BR-61 (REC-233): the fix taken out and put back with Edit: the test between is a run without the fix and the two edits are not attempts; "
            + "a command of several lines that starts the program and sends a request is a start and a request; grep -n output is not the request's answer")
    void undoneByEditAndOneCommandStartAndCheck() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation inv = answered("RECORDED", undoSteps(), FIX_ANSWER, null);
        Page page = conclusion(problems, inv);
        try {
            page.click(tab("Overview"));
            String ov = (String) page.evaluate("() => document.querySelector('.cvres').innerText.replace(/\\s+/g, ' ')");
            assertTrue(ov.contains("after 2 attempts at a fix") && ov.contains("also checked with 1 request to the program after the change"), ov);
            page.click(tab("Changes & validation"));
            List<?> marks = (List<?>) page.evaluate("() => [...document.querySelectorAll('#cv .cvk')].map(e => e.className.replace('cvk ', '') + ' ' + e.innerText.slice(1))");
            for (String expected : List.of("ok Program started again after the change",
                    "ok Ran without the fix: Maven test: OrderTest \u00b7 without the fix: 0 passed, 1 failed \u00b7 as a regression test should"))
                assertTrue(marks.stream().anyMatch(m -> String.valueOf(m).startsWith(expected)), expected + " in " + marks);
            assertTrue(marks.stream().anyMatch(m -> String.valueOf(m).contains("POST :8081/api/orders \u00b7 HTTP 409")), "the request after the change: " + marks);
            assertTrue(marks.stream().noneMatch(m -> String.valueOf(m).contains("3:import")), "not grep's output: " + marks);
        } finally {
            page.close();
        }
        String markdown = ActivityPage.markdown(inv, ZONE);
        assertTrue(markdown.contains("after 2 attempts at a fix") && markdown.contains("also checked with 1 request to the program after the change")
                && markdown.contains("without the fix: 0 passed, 1 failed \u00b7 as a regression test should") && !markdown.contains("3:import"), markdown);
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** REC-234: an answer whose "What happened" is a table: the same test, alone, in the full run and after the fix. */
    private static final String COMPARE_ANSWER = "## Root cause\n"
            + "1. **In short**: `Registry` holds the sales that are on. `SaleTest` starts a sale and never ends it (`SaleTest.java:4`).\n"
            + "2. **Deciding value**: the rate was still `0.20`.\n"
            + "\n"
            + "## What happened\n"
            + "| Case | Before it | Deciding value | Result |\n"
            + "|---|---|---|---|\n"
            + "| Price test alone | - | no sale is on | passes: `PriceTest.total` = `1200.00` |\n"
            + "| Full run | `SaleTest.start` never ends the sale | `Registry.bestRate()` = `0.20` | fails: `PriceTest.total` = `960.00`, expected `1200.00` |\n"
            + "| After the fix | `SaleTest` ends it in `@AfterEach` | `Registry.bestRate()` = `0` | passes: `PriceTest.total` = `1200.00` |\n"
            + "\n"
            + "## Fix\n"
            + "Applied in `SaleTest.java`.";

    /** The same bug told as steps; step 4 names a place the program did not reach. */
    private static final String PATH_ANSWER = "## Root cause\n"
            + "The sale is never ended (`SaleTest.java:4`).\n"
            + "\n"
            + "**What happened** (the full run):\n"
            + "1. `SaleTest.start` starts a sale (`SaleTest.java:4`).\n"
            + "2. `PriceTest.total` asks for the price (`PriceTest.java:17`).\n"
            + "3. The rate is read again (`Registry.java:9`).\n"
            + "4. The clean-up never runs `PriceCalculator.java:14` again.\n"
            + "\n"
            + "**Deciding value:** the rate was `0.20`.\n"
            + "\n"
            + "## Fix\n"
            + "End it.";

    /** The steps as a table, with the values read; the last one was read as 0.20, not as the agent wrote it. */
    private static final String STEPS_ANSWER = "## Root cause\n"
            + "The sale is never ended (`SaleTest.java:4`).\n"
            + "\n"
            + "## What happened\n"
            + "| Step | Place | What happens | Value read |\n"
            + "|---|---|---|---|\n"
            + "| 1 | `SaleTest.java:6` | starts a sale | `ACTIVE` = `{NEWYEAR20=0.20}` |\n"
            + "| 2 | `PriceTest.java:17` | asks for the price | - |\n"
            + "| 3 | `PriceCalculator.java:14` | takes the sale off | `Registry.bestRate()` = `0.30` |\n"
            + "\n"
            + "## Fix\n"
            + "End it.";

    /** The changed file's lines at the old line number, as read when the agent answered. */
    private static final String CHANGED_SOURCE = "{\"source\": {\"path\": \"demo/SaleTest.java\", \"from\": 1, \"highlightFrom\": 4, \"highlightTo\": 4, \"lines\": [\"package demo;\", \"\", \"class SaleTest {\", \"    @AfterEach void end() { sales.end(); }\", \"    void start() { sales.start(); }\"]}, \"refs\": {\"SaleTest.java:4\": \"    @AfterEach void end() { sales.end(); }\"}}";

    /** A sale one test starts and never ends: a pause in each test with a value read, the failed run, the fix, the run after it. */
    private static List<ActivityStore.Step> saleSteps() {
        return List.of(
                new ActivityStore.Step("STOP", "Paused at Registry.bestRate:9", "OK", List.of("Thread: main",
                        "Frames: demo.Registry.bestRate:9 < demo.SaleTest.start:6",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"),
                        100, "2026-11-30T17:25:10Z", "2026-11-30T17:25:10Z"),
                new ActivityStore.Step("INSPECT", "Evaluate ACTIVE.toString()", "OK", List.of("Arguments:",
                        "  expression: ACTIVE.toString()",
                        "Result: ACTIVE.toString() = \"{NEWYEAR20=0.20}\"",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Tool: xdebug_evaluate_expression"),
                        100, "2026-11-30T17:25:11Z", "2026-11-30T17:25:11Z"),
                new ActivityStore.Step("STOP", "Paused at PriceCalculator.priceOf:14", "OK", List.of("Thread: main",
                        "Frames: demo.PriceCalculator.priceOf:14 < demo.PriceTest.total:17",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"),
                        100, "2026-11-30T17:25:12Z", "2026-11-30T17:25:12Z"),
                new ActivityStore.Step("INSPECT", "Evaluate Registry.bestRate().toPlainString()", "OK", List.of("Arguments:",
                        "  expression: Registry.bestRate().toPlainString()",
                        "Result: Registry.bestRate().toPlainString() = \"0.20\"",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Tool: xdebug_evaluate_expression"),
                        100, "2026-11-30T17:25:13Z", "2026-11-30T17:25:13Z"),
                new ActivityStore.Step("OTHER", "IntelliJ test run: all (1 passed, 1 failed)", "INFO", List.of("1 passed, 1 failed. Took 1.0 s.",
                        "Passed: SaleTest.start() (0.1 s)",
                        "Failed: PriceTest.total(): expected 1200.00",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Tests: passed=1 failed=1 skipped=0 stopped=false",
                        "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"),
                        100, "2026-11-30T17:25:14Z", "2026-11-30T17:25:14Z"),
                new ActivityStore.Step("OTHER", "Edit SaleTest.java", "OK", List.of("Arguments:",
                        "  file_path: C:\\demo\\src\\test\\java\\SaleTest.java",
                        "  old_string: class SaleTest {",
                        "  new_string:",
                        "    class SaleTest {",
                        "        @AfterEach void end() { sales.end(); }",
                        "  replace_all: false",
                        "Result:",
                        "  originalFile:",
                        "    package demo;",
                        "    ",
                        "    class SaleTest {",
                        "        void start() { sales.start(); }",
                        "    }",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Tool: Edit"),
                        100, "2026-11-30T17:25:20Z", "2026-11-30T17:25:20Z"),
                new ActivityStore.Step("OTHER", "IntelliJ test run: all (2 passed, 0 failed)", "INFO", List.of("2 passed, 0 failed. Took 1.0 s.",
                        "Passed: SaleTest.start() (0.1 s)",
                        "Passed: PriceTest.total() (0.1 s)",
                        ReportFormat.TECHNICAL_DETAILS,
                        "Tests: passed=2 failed=0 skipped=0 stopped=false",
                        "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"),
                        100, "2026-11-30T17:25:25Z", "2026-11-30T17:25:25Z"));
    }

    /** What each box of the picture says about its source, spaces and step numbers left out ("-" for none). */
    private static final String SOURCES = "() => [...document.querySelectorAll('#pv .pvb')].map(e => { const f = e.querySelector('.pvf');"
            + " return f ? f.innerText.replace(/\\s+/g, ' ').replace(/ steps? [\\d, \u2013]+\u203a/, '').trim() : '-'; })";

    @Test
    @DisplayName("BR-62 (REC-234, REC-235): the table under What happened is drawn as a picture, one row per case; a box is OBSERVED only for what the "
            + "recording holds, before or after the change; Step by step; the code where it starts is the code before the change; names lead to the pause, in the live view to the code")
    void pictureOfCases() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), COMPARE_ANSWER, CHANGED_SOURCE));
        try {
            assertEquals(List.of("-", "AGENT", "AGENT",
                            "AGENT", "OBSERVED read in the debugger", "OBSERVED test failed",
                            "OBSERVED code change recorded", "AGENT", "OBSERVED test passed"), page.evaluate(SOURCES),
                    "the value after the fix was never read, so it stays the agent's");
            assertEquals(List.of("passes", "fails", "passes"),
                    page.evaluate("() => [...document.querySelectorAll('#pv .pvr')].map(e => e.innerText.replace(/^\\W+/, ''))"));
            assertEquals(1, ((Number) page.evaluate("() => document.querySelectorAll('#pv .pvhere').length")).intValue(), "one place it starts");
            assertEquals("void start() { sales.start(); }", ((String) page.evaluate("() => document.querySelector('.fv .src .hl').innerText"))
                    .replaceFirst("^\\d+\\s*", "").trim(), "not the line of the fix that has the same number now");
            assertTrue(((String) page.evaluate("() => document.querySelector('.fv .pvshort').innerText")).contains("holds the sales that are on"));
            assertEquals(Boolean.FALSE, page.evaluate("() => document.querySelector('.fv details.pvall').open"), "the agent's own text, folded");
            assertTrue(((String) page.evaluate("() => document.querySelector('.fv details.pvall').textContent")).contains("Price test alone"));
            String shown = "() => [...document.querySelectorAll('#pv .pvn')].filter(e => getComputedStyle(e).visibility === 'visible').length";
            for (int expected : new int[] {1, 2, 3}) {
                page.click("#pv .pvbtn button");
                assertEquals(expected, ((Number) page.evaluate(shown)).intValue(), "one row more for each click");
            }
        } finally {
            page.close();
        }
        List<ActivityStore.Step> open = new ArrayList<>(saleSteps());
        open.add(messageStep(true, COMPARE_ANSWER, "INFO", "answer, waiting for you", "2026-11-30T17:25:30Z"));
        Page live = liveView(problems, with(open, false));
        try {
            live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
            live.click(tab("Conclusion"));
            live.click("#pv .pvb.bad .pvc a.pvl:has-text('PriceTest')");
            assertEquals(List.of("openSource", "PriceTest.java", "member:total"), live.evaluate("() => window.__calls[0]"));
        } finally {
            live.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-63 (REC-234): the numbered list under What happened is drawn as steps; a place the program did not reach, or an earlier visit, is not \"paused here\"; "
            + "a table or list the picture cannot show safely stays text; typed text stays text")
    void pictureOfStepsAndNoPicture() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), PATH_ANSWER, CHANGED_SOURCE));
        try {
            assertEquals(List.of("AGENT", "OBSERVED paused here", "AGENT", "AGENT"), page.evaluate(SOURCES));
            assertFalse(((String) page.evaluate("() => document.querySelector('.fv .pvshort').innerText")).contains("the full run"), "the label's remark is not an opening line");
        } finally {
            page.close();
        }
        String[] noPicture = {
                COMPARE_ANSWER.replace("| Full run | ", "| Full run | one cell too many | "),
                COMPARE_ANSWER.replace("fails: ", "").replace("passes: ", ""),   // REC-258: no result says right or wrong
                "## Root cause\nThe order is wrong.\n1. First this.\n2. Then that.\n\n## Fix\nTurn it round."};
        for (String answer : noPicture) {
            Page p = conclusion(problems, answered("RECORDED", saleSteps(), answer, null));
            try {
                assertEquals(0, ((Number) p.evaluate("() => document.querySelectorAll('#pv').length")).intValue(), answer);
                assertTrue(((String) p.evaluate(BLOCK, 0)).toUpperCase().startsWith("ROOT CAUSE"), "as before");
            } finally {
                p.close();
            }
        }
        Page hostile = conclusion(problems, answered("RECORDED", saleSteps(),
                COMPARE_ANSWER.replace("Price test alone", HOSTILE.replace("|", "")).replace("`0.20`", "`" + HOSTILE.replace("|", "").replace("`", "") + "`"), null));
        try {
            assertNothingInjected(hostile, problems);
        } finally {
            hostile.close();
        }
    }

    @Test
    @DisplayName("BR-64 (REC-237): turned off, or when the drawing fails, the Conclusion shows the agent's text as before, without picture or name links; "
            + "the rest of the page is there; a redraw does not work the picture out again")
    void pictureOffFailingAndOnce() {
        List<String> problems = new ArrayList<>();
        Page off = conclusion(problems, answered("RECORDED", saleSteps(), COMPARE_ANSWER, "{\"picture\":false," + CHANGED_SOURCE.substring(1)));
        try {
            assertEquals(0, ((Number) off.evaluate("() => document.querySelectorAll('#pv, a.pvl, .pvall').length")).intValue());
            assertTrue(((String) off.evaluate(BLOCK, 0)).toUpperCase().startsWith("ROOT CAUSE"));
            assertEquals(4, ((Number) off.evaluate("() => document.querySelectorAll('.fv .fvp')[1].querySelectorAll('table tr').length")).intValue(), "the table as text");
        } finally {
            off.close();
        }
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), COMPARE_ANSWER, CHANGED_SOURCE));
        try {
            assertEquals(0, ((Number) page.evaluate("() => { const f = pvDraw; let n = 0; pvDraw = function () { n++; return f.apply(null, arguments); };"
                    + " draw(window.__T); draw(window.__T); pvDraw = f; return n; }")).intValue(), "drawn once, then reused");
            page.evaluate("() => { PV_MEMO = {}; pvDraw = function () { throw new Error('broken'); }; draw(window.__T); }");
            assertEquals(0, ((Number) page.evaluate("() => document.querySelectorAll('#pv, a.pvl').length")).intValue());
            assertTrue(((String) page.evaluate(BLOCK, 0)).toUpperCase().startsWith("ROOT CAUSE"), "the text instead");
            assertEquals(3, ((Number) page.evaluate("() => document.querySelectorAll('.fv section.fvq').length")).intValue(), "the rest of the Conclusion");
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-65 (REC-238): a table of steps under What happened is drawn as steps with the values read; a value the recording has differently stays the agent's; "
            + "a name read together with text counts; an own section that is no picture is shown as text")
    void pictureOfStepTable() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), STEPS_ANSWER, CHANGED_SOURCE));
        try {
            assertEquals(List.of("OBSERVED read in the debugger", "OBSERVED paused here", "OBSERVED paused here AGENT the value"), page.evaluate(SOURCES));
            assertEquals(Boolean.TRUE, page.evaluate("() => pvGives({e: 'Registry.bestRate() + \" active=\" + on', v: '\"0.20 active=true\"'}, 'Registry.bestRate()', '0.20')"));
            assertEquals(Boolean.FALSE, page.evaluate("() => pvGives({e: 'Registry.bestRate() + \" active=\" + on', v: '\"0.205 active=true\"'}, 'Registry.bestRate()', '0.20')"));
        } finally {
            page.close();
        }
        Page text = conclusion(problems, answered("RECORDED", saleSteps(), STEPS_ANSWER.replace("| Step | Place |", "| When | Who |"), null));
        try {
            assertEquals(0, ((Number) text.evaluate("() => document.querySelectorAll('#pv').length")).intValue());
            assertTrue(((String) text.evaluate(BLOCK, 1)).toUpperCase().startsWith("WHAT HAPPENED"), "nothing of the answer is lost");
        } finally {
            text.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-66 (REC-239): a value IntelliJ shows with its object counts as read; read only in another method than the result's, or with no test named, the box says where; "
            + "the code shown is the one on the \"Starts at\" line, which is not repeated in the opening")
    void valueWithItsObjectAndStartsAt() {
        List<String> problems = new ArrayList<>();
        String answer = COMPARE_ANSWER.replace("2. **Deciding value**: the rate", "2. **Starts at**: `SaleTest.java:4`\n3. **Deciding value**: at `Registry.java:9` the rate")
                .replace("ends it (`SaleTest.java:4`)", "ends it, read at `Registry.java:9`").replace("fails: `PriceTest.total` = ", "fails: ");
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), answer, CHANGED_SOURCE));
        try {
            assertEquals(Boolean.TRUE, page.evaluate("() => pvGives({e: 'Registry.bestRate()', v: '\"0.20\" {BigDecimal@2681}'}, 'bestRate()', '0.20')"));
            assertEquals(Boolean.FALSE, page.evaluate("() => pvGives({e: 'Registry.bestRate()', v: '\"0.20\" {BigDecimal@2681}'}, 'bestRate()', '0.2')"));
            assertTrue(((List<?>) page.evaluate(SOURCES)).contains("OBSERVED read in the debugger"), String.valueOf(page.evaluate(SOURCES)));
            assertTrue(((String) page.evaluate("() => document.querySelector('#pv').innerText")).contains("PriceCalculator.priceOf()"), "where it was read");
            assertTrue(((String) page.evaluate("() => document.querySelector('.fv .src .hl').innerText")).contains("void start()"));
            assertFalse(((String) page.evaluate("() => document.querySelector('.fv .pvshort').innerText")).toLowerCase(java.util.Locale.ROOT).contains("starts at"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-67 (REC-240): a value read only in a test that passed is not OBSERVED for the failing case; the box says where it was read, and is dashed; "
            + "a run of one class lists its tests without the class")
    void valueReadInAnotherTestThanTheCase() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = new ArrayList<>();
        for (ActivityStore.Step s : saleSteps()) {
            boolean run = s.title().equals("IntelliJ test run: all (1 passed, 1 failed)");
            steps.add(run ? new ActivityStore.Step("OTHER", "IntelliJ test run: SaleTest (1 passed, 0 failed)", "OK", List.of("1 passed, 0 failed. Took 1.0 s.",
                    "Passed: start() (0.1 s)",
                    ReportFormat.TECHNICAL_DETAILS,
                    "Tests: passed=1 failed=0 skipped=0 stopped=false",
                    "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"),
                    100, "2026-11-30T17:25:14Z", "2026-11-30T17:25:14Z") : s);
        }
        String answer = COMPARE_ANSWER.replace("| `Registry.bestRate()` = `0.20` |", "| `ACTIVE` = `{NEWYEAR20=0.20}` |");
        Page page = conclusion(problems, answered("RECORDED", steps, answer, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("AGENT read in SaleTest.start(), which passed"), sources);
            assertFalse(sources.contains("OBSERVED read in the debugger"), sources);
            assertEquals(Boolean.TRUE, page.evaluate("() => [...document.querySelectorAll('#pv .pvb')].some(e => e.classList.contains('dash') && e.innerText.includes('which passed'))"));
        } finally {
            page.close();
        }
        // REC-242: the agent says itself that it put the value in by hand
        page = conclusion(problems, answered("RECORDED", saleSteps(),
                COMPARE_ANSWER.replace("| `Registry.bestRate()` = `0.20` |", "| `Registry.bestRate()` = `0.20` (recreated, not read in the real run) |"), CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("AGENT its own words say it was not read in this case"), sources);
            assertFalse(sources.contains("OBSERVED read in the debugger"), sources);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-68 (REC-243, REC-244): a case whose value was not read says so and the picture is drawn; a test named by its method alone is found; "
            + "a case named \"after X (before the fix)\" is before it; a value read after the agent changed the program itself is not OBSERVED")
    void valueNotReadMethodAloneAndOwnChange() {
        List<String> problems = new ArrayList<>();
        String answer = COMPARE_ANSWER.replace("| no sale is on |", "| - |").replace("| Full run |", "| PriceTest after SaleTest (before the fix) |")
                .replace("fails: `PriceTest.total`", "fails: `total`");
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), answer, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertEquals(1, page.locator("#pv").count());
            assertTrue(((String) page.evaluate("() => document.querySelector('#pv').innerText")).contains("Not read"));
            assertTrue(sources.contains("OBSERVED read in the debugger") && sources.contains("OBSERVED test failed"), sources);
            assertEquals("[true,true,false,false,false]", page.evaluate("() => JSON.stringify(['new PromotionService().start(\"A\", x)', 'total = 5',"
                    + " 'a == b', 'ACTIVE.keySet().toString() + \" = \"', 'calculator.priceOf(new BigDecimal(\"1200.00\"))'].map(pvChanges))"));
        } finally {
            page.close();
        }
        List<ActivityStore.Step> steps = new ArrayList<>(saleSteps());
        steps.add(3, new ActivityStore.Step("INSPECT", "Evaluate sales.start()", "OK", List.of("Arguments:",
                "  expression: sales.start()",
                "Result: sales.start() = undefined",
                ReportFormat.TECHNICAL_DETAILS,
                "Tool: xdebug_evaluate_expression"),
                100, "2026-11-30T17:25:12Z", "2026-11-30T17:25:12Z"));
        page = conclusion(problems, answered("RECORDED", steps, COMPARE_ANSWER, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("AGENT read after the agent itself changed the program"), sources);
            assertFalse(sources.contains("OBSERVED read in the debugger"), sources);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-69 (REC-245, REC-246): values read together with text are found one by one; other values in the cell that were not read are the agent's; "
            + "a case named after its test finds that test's result and its own reads")
    void valuesReadTogetherAndCaseNamedAfterItsTest() {
        List<String> problems = new ArrayList<>();
        String answer = COMPARE_ANSWER.replace("| Full run |", "| `PriceTest.total` |").replace("fails: `PriceTest.total` = `960.00`, expected `1200.00`", "fails: 960.00, expected 1200.00")
                .replace("| `Registry.bestRate()` = `0.20` |", "| `Registry.bestRate()` = `0.20`, `size` = `3` |");
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), answer, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("OBSERVED test failed"), sources);
            assertTrue(sources.contains("AGENT the other values"), sources);
            assertEquals("[true,true,false,false,true]", page.evaluate("() => { const r = {e: '\"this.region=\" + this.region + \"  that.region=\" + that.region + \"  same \" + a.equals(b.id)',"
                    + " v: '\"this.region=WEST  that.region=EAST  same true\"'};"
                    + " return JSON.stringify([pvGives(r, 'this.region', 'WEST'), pvGives(r, 'that.region', 'EAST'), pvGives(r, 'this.region', 'EAST'), pvGives(r, 'region', 'EAST'),"
                    + " pvGives({e: 'bestRate() + \" | \"  + n', v: '\"0.20 | 1\"'}, 'bestRate()', '0.20')]); }"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-70 (REC-247): each box shows the code behind it with its class, method and line: where it starts, where the value was read, the failing check, "
            + "the lines the fix added; the place where it starts only in a box that speaks of it")
    void codeBehindTheBoxes() {
        List<String> problems = new ArrayList<>();
        String answer = COMPARE_ANSWER.replace("fails: `PriceTest.total` = `960.00`, expected `1200.00`", "fails: 960.00, expected 1200.00")
                .replace("| Full run |", "| `PriceTest.total` in the full run |").replace("| `Registry.bestRate()` = `0.20` |", "| `bestRate()` = `0.20` |")
                .replace("| `SaleTest` ends it in `@AfterEach` |", "| ends it in `@AfterEach` |");
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), answer, CHANGED_SOURCE));
        try {
            String code = String.valueOf(page.evaluate("() => [...document.querySelectorAll('#pv .pvb')].map(e => (e.querySelector('.pvw') || {innerText: '-'}).innerText.replace(/\\s+/g, ' ').trim())"));
            assertTrue(code.contains("void start() { sales.start(); }") && code.contains("SaleTest.java:4"), code);
            assertTrue(code.contains("PriceCalculator.priceOf() \u00b7 PriceCalculator.java:14"), code);
            assertTrue(code.contains("PriceTest.java:17"), code);
            assertTrue(code.contains("@AfterEach void end() { sales.end(); }"), code);
            assertTrue(((String) page.evaluate("() => document.querySelectorAll('#pv .pvb')[4].innerText")).contains("Registry"), "the class the value was read from");
            assertTrue(String.valueOf(page.evaluate(SOURCES)).contains("OBSERVED code change recorded"));
            assertEquals("good,bad,good", page.evaluate("() => [...document.querySelectorAll('#pv .pvlane')].map(e => e.classList.contains('bad') ? 'bad' : 'good').join()"),
                    "REC-248: a lane per case in the colour of its result");
        } finally {
            page.close();
        }
        page = conclusion(problems, answered("RECORDED", saleSteps(), answer.replace("| `SaleTest.start` never ends the sale |", "| something else ran |"), CHANGED_SOURCE));
        try {
            assertFalse(String.valueOf(page.evaluate("() => document.querySelectorAll('#pv .pvb')[3].innerText")).contains("SaleTest.java:4"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-71 (REC-249): a wrong result shows the actual and the expected value side by side, however the answer says it; without an expected value the cell stays as it is")
    void actualAndExpected() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), COMPARE_ANSWER, CHANGED_SOURCE));
        try {
            assertEquals("actual 960.00 expected 1200.00", page.evaluate("() => document.querySelector('#pv .pvx').innerText.replace(/\\s+/g, ' ').trim()"));
            assertEquals(1, page.locator("#pv .pvx").count(), "only the wrong case");
            assertEquals("960.00|1200.00|;960.00|1200.00|;960.00|1200.00|;2999.00|3149.00|for West;null|undefined|no price at all;null|undefined|expected a price",
                    page.evaluate("() => ['wrong: 960.00, expected 1200.00', 'fails: expected `1200.00` but was `960.00`', 'wrong: `customersPay` fails, expected 1200.00, was 960.00',"
                            + " 'wrong: `2999.00` instead of `3149.00` for West', 'wrong: no price at all', 'wrong: expected a price']"
                            + ".map(x => { const c = pvCell(x); pvExpect(c); return c.value + '|' + c.exp + '|' + c.text; }).join(';')"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-72 (REC-250): a case whose name holds the test's method alone finds that test: its result, the read inside it and the failing check; the lines of the fix also beside a class name")
    void caseNamedAfterTheMethodAlone() {
        List<String> problems = new ArrayList<>();
        String answer = COMPARE_ANSWER.replace("| Full run |", "| Full run, before fix: `total` |").replace("fails: `PriceTest.total` = `960.00`", "wrong: fails, `960.00`")
                .replace("| After the fix |", "| Full run, after fix: `total` |").replace("| `SaleTest` ends it in `@AfterEach` | `Registry.bestRate()` = `0` | passes: `PriceTest.total` = `1200.00` |",
                        "| `SaleTest` ends it in `@AfterEach` | - | passes: exit code 0 |");
        Page page = conclusion(problems, answered("RECORDED", saleSteps(), answer, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("OBSERVED test failed") && sources.contains("OBSERVED test passed"), sources);
            String text = (String) page.evaluate("() => document.querySelector('#pv').innerText");
            assertTrue(text.contains("PriceTest.java:17") && text.contains("@AfterEach void end()"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-73 (REC-251): a value read while another failing test ran than the one the case names says during which test; read inside the case's own test it does not")
    void valueReadDuringAnotherTest() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = new ArrayList<>();
        for (ActivityStore.Step s : saleSteps()) {
            boolean run = s.title().equals("IntelliJ test run: all (1 passed, 1 failed)");
            steps.add(run ? new ActivityStore.Step("OTHER", "IntelliJ test run: all (1 passed, 2 failed)", "INFO", List.of("1 passed, 2 failed. Took 1.0 s.",
                    "Passed: SaleTest.start() (0.1 s)",
                    "Failed: PriceTest.total(): expected 1200.00",
                    "Failed: PriceTest.member(): expected 1140.00",
                    ReportFormat.TECHNICAL_DETAILS,
                    "Tests: passed=1 failed=2 skipped=0 stopped=false",
                    "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"),
                    100, "2026-11-30T17:25:14Z", "2026-11-30T17:25:14Z") : s);
        }
        String other = COMPARE_ANSWER.replace("fails: `PriceTest.total` = `960.00`, expected `1200.00`", "fails: `PriceTest.member` = `912.00`, expected `1140.00`");
        Page page = conclusion(problems, answered("RECORDED", steps, other, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("OBSERVED read in the debugger, during PriceTest.total()"), sources);
        } finally {
            page.close();
        }
        page = conclusion(problems, answered("RECORDED", steps, COMPARE_ANSWER, CHANGED_SOURCE));
        try {
            String sources = String.valueOf(page.evaluate(SOURCES));
            assertTrue(sources.contains("OBSERVED read in the debugger") && !sources.contains(", during "), sources);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    // ---------------------------------------------------------------- 0.5.16 (REC-252 to REC-267)

    private static ActivityStore.Step at(String kind, String title, String status, int second, List<String> details) {
        String t = "2026-11-30T17:%02d:%02dZ".formatted(25 + second / 60, second % 60);
        return new ActivityStore.Step(kind, title, status, details, 100, t, t);
    }

    private static ActivityStore.Step command(int second, String command, String... stdout) {
        List<String> d = new ArrayList<>(List.of("Arguments:", "  command: " + command, "Result:", "  stdout:"));
        for (String l : stdout) d.add("    " + l);
        d.addAll(List.of(ReportFormat.TECHNICAL_DETAILS, "Tool: Bash", "Source: agent hook, reported by the agent"));
        return at("OTHER", "Shell: " + command, "OK", second, d);
    }

    private static ActivityStore.Step codeChange(int second) {
        return at("OTHER", "Edit OrderRepository.java", "OK", second, List.of("Arguments:",
                "  file_path: C:\\demo\\src\\main\\java\\OrderRepository.java", "  old_string: findTop40ByCreatedAt", "  new_string: findTop40ByCreatedAtDesc",
                "  replace_all: false", "Result:", "  originalFile:", "    interface OrderRepository {", "        List<Order> findTop40ByCreatedAt(String id);", "    }",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"));
    }

    private static ActivityStore.Step pauseAt(int second, String frames, String session, String... variables) {
        List<String> d = new ArrayList<>(List.of("Thread: http-1", "Frames: " + frames));
        if (variables.length > 0) d.add("Variable    Type     Value");
        d.addAll(List.of(variables));
        d.addAll(List.of("Session: " + session, ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder"));
        String top = frames.split(" < ")[0];
        return at("STOP", "Paused at " + top.replaceFirst("^(?:[a-z]\\w*\\.)+", ""), "OK", second, d);
    }

    private static final String ORDER_ANSWER = "## Root cause\n1. **In short**: The query keeps the 40 oldest orders, so a new one is cut.\n"
            + "2. **Starts at**: `OrderRepository.java:2`\n3. **Deciding value**: 40 orders, the newest missing.\n\n## What happened\n"
            + "| Case | Before it | Deciding value | Result |\n|---|---|---|---|\n"
            + "| passes: `ShopTest.orderOfRavi` | Ravi has 1 order | `findTop40ByCreatedAt(\"C-2\").size()` = `1` | passes |\n"
            + "| `ShopTest.orderOfAsha` | Asha has 40 orders | `findTop40ByCreatedAt(id).size()` = `40` | fails |\n"
            + "| After the fix | same data | newest 40 | both pass |\n\n"
            + "## Fix\nApplied in `OrderRepository.java`.\n\n**Before**: the query sorted oldest first\n**Now**: it sorts newest first\n**Should be**: the 40 newest, as the comment on `ordersOf` says\n\n"
            + "## How to check\nRun both tests.";

    /** Two reported browser tests, one stopped by a timeout at the breakpoint; another test fails with and without the change. */
    private static List<ActivityStore.Step> orderSteps() {
        String mvn = "./mvnw -Dtest='ShopTest#order*' test 2>&1 | grep Tests";
        return List.of(
                new ActivityStore.Step("OTHER", "IntelliJ test run: ShopTest.orderOfAsha (0 passed, 1 failed)", "INFO", List.of("0 passed, 1 failed. Took 32.0 s.",
                        "Failed: Asha's order appears: org.openqa.selenium.TimeoutException: Expected condition failed (tried for 20 second(s))", ReportFormat.TECHNICAL_DETAILS,
                        "Tests: passed=0 failed=1 skipped=0 stopped=false", "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"),
                        32_000, "2026-11-30T17:25:00Z", "2026-11-30T17:25:32Z"),
                pauseAt(5, "demo.OrderService.ordersOf:3 < (63 JDK and framework frames not shown)", "ShopTest.orderOfAsha"),
                evaluated(6, "repo.findTop40ByCreatedAt(\"C-2\").size()", "1"),
                evaluated(7, "repo.findTop40ByCreatedAt(id).size()", "40"),
                mavenRun(mvn, List.of("Failed: ShopTest.orderOfAsha: expected 41 in the list", "Passed: ShopTest.orderOfRavi (1.0 s)"), 1, 1, "x", "2026-11-30T17:25:40Z"),
                codeChange(50),
                command(55, "./mvnw -q -Dtest=ShopTest test 2>&1 | grep -E \"Tests run|ERROR\"", "[ERROR] Could not find the selected project in the reactor: shop"),
                mavenRun(mvn, List.of("Passed: ShopTest.orderOfAsha (1.0 s)", "Passed: ShopTest.orderOfRavi (1.0 s)"), 2, 0, "x", "2026-11-30T17:26:00Z"),
                mavenRun("./mvnw test 2>&1 | tail -5", List.of("Failed: ShopTest.westPrice: expected 3149 but was 2999", "Passed: ShopTest.orderOfAsha (1.0 s)",
                        "Passed: ShopTest.orderOfRavi (1.0 s)"), 2, 1, "x", "2026-11-30T17:26:10Z"),
                command(80, "git worktree add --detach /tmp/wt HEAD && cd /tmp/wt && ./mvnw -Dtest='ShopTest#westPrice' test 2>&1 | grep -E \"Tests run|FAILURE\"",
                        "[ERROR] demo.ShopTest.westPrice -- Time elapsed: 1.0 s <<< FAILURE!", "[ERROR] Tests run: 1, Failures: 1, Errors: 0, Skipped: 0"));
    }

    private static ActivityStore.Step evaluated(int second, String expression, String value) {
        return at("INSPECT", "Evaluate " + expression, "OK", second, List.of("Arguments:", "  expression: " + expression, "Result: " + expression + " = " + value,
                ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_evaluate_expression", "Source: agent hook, reported by the agent"));
    }

    /** The answered investigation with another prompt. */
    private static ActivityStore.Investigation asked(String prompt, List<ActivityStore.Step> steps, String answer) {
        ActivityStore.Investigation i = answered("RECORDED", steps, answer, null);
        return new ActivityStore.Investigation(i.id(), i.mode(), i.client(), prompt, i.requestExact(), i.startedAt(), i.steps(), i.droppedSteps(), i.outcome(), i.conclusion(),
                i.cleanup(), i.reportFile(), i.finishedAt(), i.program(), i.programWhere(), i.lastActivity(), i.analysis(), i.skill(), i.model(), i.effort());
    }

    @Test
    @DisplayName("BR-74 (REC-252, REC-253, REC-254): the tests the prompt names decide the headline; a test that fails without the change too is named as such; a build that failed is \"did not run\", "
            + "not passed; a timeout while the program was held at a breakpoint is no result; the same test counts whoever ran it")
    void reportedTestsFirst() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, asked("ShopTest.orderOfAsha fails, the same test for Ravi (orderOfRavi) passes. Why?", orderSteps(), ORDER_ANSWER));
        try {
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("The reported tests passed after the last change") && text.contains("Not part of this problem: ShopTest.westPrice fails without the change too"), text);
            assertTrue(text.contains("did not run: Could not find the selected project in the reactor"), text);
            assertTrue(text.contains("Not counted: ShopTest.orderOfAsha") && text.contains("held at a breakpoint: not a result"), text);
            assertTrue(text.contains("in a clean copy without the change: 0 passed, 1 failed"), text);
            assertEquals(List.of("ShopTest.orderOfAsha: failed > passed", "ShopTest.orderOfRavi: passed > passed"), page.evaluate("() => [...document.querySelectorAll('#cv table.cvtab')][0].innerText"
                    + ".split('\\n').filter(l => /^ShopTest/.test(l)).map(l => l.split('\\t')).map(c => c[0] + ': ' + c[1].split(' ')[0] + ' > ' + c[2].split(' ')[0])"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-75 (REC-258, REC-260, REC-261, REC-262): \"both pass\" is read and keeps the picture; its tests are looked up; a value read while another test ran is not OBSERVED for this one; "
            + "\"Starts here\" stands on the box that speaks of that line; the case's name does not repeat the result")
    void pictureOfTwoTests() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Investigation plain = asked("ShopTest.orderOfAsha fails", orderSteps(), ORDER_ANSWER);
        Page page = conclusion(problems, plain);
        try {
            assertEquals(List.of("AGENT", "AGENT read in ShopTest.orderOfAsha(), not in this case", "OBSERVED test passed", "AGENT", "OBSERVED read in the debugger", "OBSERVED test failed",
                    "AGENT", "AGENT", "OBSERVED tests passed"), page.evaluate(SOURCES));
            assertEquals("1. ShopTest.orderOfRavi", page.evaluate("() => document.querySelector('#pv .pvn b').textContent"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-76 (REC-263, REC-264, REC-265): the changed characters are marked in the changed line, once per file; Before, Now, Should be side by side; an applied fix is called so and says what its tests did")
    void changeExplained() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, asked("ShopTest.orderOfAsha fails", orderSteps(), ORDER_ANSWER));
        try {
            assertEquals(List.of("Desc"), page.evaluate("() => [...document.querySelectorAll('#fvcode mark')].map(e => e.textContent)"));
            assertEquals(List.of("Before: the query sorted oldest first", "Now: it sorts newest first", "Should be: the 40 newest, as the comment on ordersOf says"),
                    page.evaluate("() => [...document.querySelectorAll('.fvbn > div')].map(e => e.querySelector('b').textContent + ': ' + e.querySelector('span').textContent)"));
            String fix = (String) page.evaluate("() => document.querySelectorAll('.fv section.fvq')[1].textContent");
            assertTrue(fix.contains("Fix applied") && !fix.contains("Suggested fix") && !fix.contains("BNSET") && !fix.contains("**"), fix);
            assertTrue(fix.contains("ShopTest.orderOfAsha failed before the change step 8") && fix.contains("passed after it"), fix);
        } finally {
            page.close();
        }
        Page only = conclusion(problems, answered("RECORDED", List.of(), ORDER_ANSWER, null));
        try {
            assertTrue(((String) only.evaluate("() => document.querySelectorAll('.fv section.fvq')[1].textContent")).contains("Suggested fix"), "nothing was changed: a suggestion");
        } finally {
            only.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-77 (REC-266): the Overview begins with the problem in your words, the cause, the change and what was recorded before and after; the run's cost comes last; hostile text stays text")
    void overviewStory() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, asked("ShopTest.orderOfAsha fails. " + HOSTILE, orderSteps(), ORDER_ANSWER));
        try {
            page.click(tab("Overview"));
            assertEquals(List.of("Problem", "Cause", "Change", "Before and after"), page.evaluate("() => [...document.querySelectorAll('#ov .ovsl')].map(e => e.textContent)"));
            String story = (String) page.evaluate("() => document.querySelector('#ov .ovstory').innerText");
            assertTrue(story.contains("ShopTest.orderOfAsha fails.") && story.contains("The query keeps the 40 oldest orders") && story.contains("it sorts newest first")
                    && story.contains("failed") && story.contains("passed"), story);
            assertEquals(Boolean.TRUE, page.evaluate("() => { const b = document.querySelector('#ov .cvbody'); return b.firstElementChild.className === 'ovstory' && b.lastElementChild.className === 'ovtop'; }"));
            assertNothingInjected(page, problems);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BR-78 (REC-255, REC-256, REC-257, REC-267): what the program printed before and after the change is compared line by line; java -cp counts as started again; "
            + "a pause inside the JDK names the project's line that called it")
    void programOutputBeforeAndAfter() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = List.of(
                at("LAUNCH", "Debug session started: ImportApp", "OK", 1, List.of("Observed.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder")),
                pauseAt(2, "java.time.format.DateTimeFormatter.parse:2014 < demo.LineParser.parse:21 < demo.ImportApp.main:9", "ImportApp",
                        "text        String   \"2026-02-29\"", "ex          Error    java.time.DateTimeException: not a leap year"),
                command(4, "cat C:/tmp/ij_run__ImportApp_12.log | tail -20", "Import finished", "Read:     200", "Imported: 199", "Rejected: 0"),
                codeChange(10),
                command(20, "cd demo && java -cp target/classes demo.app.ImportApp 2>&1 | tail -12", "Import finished", "Read:     200", "Imported: 199", "Rejected: 1"));
        String answer = "## Root cause\nThe line is dropped (`LineParser.java:21`).\n\n## What happened\n| Case | Before it | Deciding value | Result |\n|---|---|---|---|\n"
                + "| The bad line | `LocalDate.parse` throws `DateTimeException` | `text` = `2026-02-29` | wrong: imported 199, rejected 0 |\n"
                + "| After the fix | - | not read | correct: imported 199, rejected 1 |\n\n## Fix\nDone.";
        Page page = conclusion(problems, asked("One line is lost", steps, answer));
        try {
            assertEquals(List.of("OBSERVED the program was paused on it", "OBSERVED shown at the pause", "OBSERVED printed by the program", "-", "AGENT", "OBSERVED printed by the program"),
                    page.evaluate(SOURCES));
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("Output of ImportApp") && text.contains("Rejected: 0") && text.contains("Rejected: 1") && !text.contains("Output of ImportApp\tRead"), text);
            assertTrue(text.contains("Program started again after the change") && text.contains("checked with the program started again, no test was run"), text);
            page.click(tab("Overview"));
            assertTrue(((String) page.evaluate("() => document.getElementById('ov').innerText")).contains("DateTimeFormatter.parse:2014, called from LineParser.parse:21"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-79 (REC-259): a method named without its arguments is the call that was read; values written with a unit show actual and expected; a chain of calls is one expression; "
            + "\"not all pass\" and \"2 of 4 pass\" are never read as passed")
    void namesUnitsAndWords() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", List.of(), null, null));
        try {
            assertEquals(List.of(true, true, false, true, false), page.evaluate("() => [['tierPercent', 'this.tierPercent(c.tier())'], ['tierPercent()', 'tierPercent(\\'GOLD\\')'],"
                    + " ['rate(1)', 'rate(2)'], ['Registry.rate', 'rate(x)'], ['size', 'rate(x)']].map(p => pvSame(p[0], p[1]))"));
            assertEquals(List.of("true", "true", "true", "false", "null", "null", "null"), page.evaluate("() => ['both pass', 'all 4 tests pass', 'now passes', 'both fail', 'not all pass', '2 of 4 pass', '0 pass']"
                    + ".map(t => String(pvCell(t).ok))"));
            assertEquals("2%|17%", page.evaluate("() => { const c = pvCell('wrong: discount 2%, INR 249.60, expected 17%'); pvExpect(c); return c.value + '|' + c.exp; }"));
            assertEquals("2026-08-28T19:02:54Z", page.evaluate("() => pvVal('\"2026-08-28T19:02:54.092343Z\" {Instant@21052}')"));
            assertEquals("  return findAt<mark>Desc</mark>(id);", page.evaluate("() => cvInline('  return findAt(id);', '  return findAtDesc(id);').add"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** REC-269 to REC-277: the shapes of the five runs of 27 Dec 2026 (02:02 to 02:37) that the page read wrongly. */
    @Test
    @DisplayName("BR-80 (REC-269, REC-270, REC-271, REC-273, REC-275): a call inside a call, three dots for arguments or in a value, any expression with its value; what follows the expected value is expected too; "
            + "lists inside lists; a wait for a port is no check; the problem without the orders to the agent")
    void shapesOfAnswers() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, answered("RECORDED", List.of(), null, null));
        try {
            assertEquals(List.of("tierPercent(c.tier())=0", "(int) t.charAt(4)=160", "ab(b(c()))=1", "=null"), page.evaluate("() => ['`tierPercent(c.tier())` = `0`', '`(int) t.charAt(4)` = `160`',"
                    + " '`ab(b(c()))` = `1`', 'the first of `x`'].map(t => pvCell(t)).map(c => c.name + '=' + c.value)"));
            assertEquals(List.of(true, true, false, false), page.evaluate("() => [['find(...).get(39).getId()', 'repo.find(customerId).get(39).getId()'], ['repo.find(...)', 'repo.find(a.b(), 1)'],"
                    + " ['find(...).get(39)', 'repo.find(id).get(3)'], ['find(...)', 'repo.refind(id)']].map(p => pvSame(p[0], p[1]))"));
            assertEquals(List.of(true, true, false, false), page.evaluate("() => [['1079 {Long@18219}', '1079'], ['\"Text: Invalid date \\'February 29\\' as \\'2026\\' is not a leap year\" {E@13}', \"Invalid date 'February 29'...not a leap year\"],"
                    + " ['abc', 'a...c'], ['Invalid date February 30', 'Invalid date...leap year']].map(p => pvEq(p[0], p[1]))"));
            assertEquals("2%|17%|INR 249.60, expected INR 2,121.60", page.evaluate("() => { const c = pvCell('wrong: 2%, INR 249.60, expected 17%, INR 2,121.60'); pvExpect(c); return c.value + '|' + c.exp + '|' + c.text; }"));
            assertEquals("<ol><li>one<ul><li>a</li><li>b</li></ul></li><li>two</li></ol><p>text</p><ol start=\"3\"><li>three</li></ol>",
                    page.evaluate("() => md('1. one\\n   - a\\n   - b\\n2. two\\n\\ntext\\n\\n3. three')"));
            assertEquals("<ul><li>a</li></ul><ol><li>b</li></ol>", page.evaluate("() => md('- a\\n1. b')"));
            assertEquals(List.of(true, true, false, false), page.evaluate("() => { const st = (t, out) => ({title: t, reader: ['Result:', '  stdout:', '    ' + out], args: {}}), g = 'curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8080/api/orders';"
                    + " return [cvProbe(st('Shell: wait until localhost:8080 answers (up to 15 checks)', 'READY'), 'while true; do ' + g + '; sleep 3; done'), cvProbe(st('Shell: x', '0008080 closed'), g + ' || echo \"8080 closed\"'),"
                    + " cvProbe(st('Shell: x', '500'), g), cvProbe(st('Shell: x', '000'), g + ' -X POST')]; }"));
            assertEquals(List.of("The import loses one line. A bad line should be rejected and reported, not lost.", "Debug it."),
                    page.evaluate("() => ['The import loses one line. Can you debug it and find out why? A bad line should be rejected and reported, not lost. Use an exception breakpoint. Then fix it.', 'Debug it.'].map(ovProblem)"));
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-81 (REC-270, REC-271, REC-272, REC-277): steps with places of several lines: paused there, printed values, Starts here on the line inside; a program run in the same command as the tests counts as started, its output is compared; "
            + "the regression test the agent wrote is the one spoken of")
    void stepsRangesAndOneCommand() {
        List<String> problems = new ArrayList<>();
        ActivityStore.Step test = at("OTHER", "Write ImportTest.java", "OK", 9, List.of("Arguments:", "  file_path: C:\\demo\\src\\test\\java\\ImportTest.java", "  content:", "    class ImportTest {",
                "        @Test", "        void badLineIsRejected() {", "        }", "    }", "Result:", "  type: create", ReportFormat.TECHNICAL_DETAILS, "Tool: Write"));
        List<ActivityStore.Step> steps = List.of(
                at("LAUNCH", "Debug session started: ImportApp", "OK", 1, List.of("Observed.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder")),
                pauseAt(2, "demo.LineParser.parse:26 < demo.ImportApp.main:9", "ImportApp", "line        String   \"TXN-0116,2026-02-29\""),
                command(4, "cat C:/tmp/ij_run__ImportApp_12.log | tail -20", "Import finished", "Read:     200", "Imported: 199", "Rejected: 0"),
                test, codeChange(10),
                mavenRun("./mvnw test 2>&1 | grep Tests; ./mvnw -q compile exec:java -Dexec.mainClass=demo.app.ImportApp | tail -8", List.of("Passed: ImportTest.badLineIsRejected (0.1 s)"), 1, 0,
                        "[INFO] Tests run: 1\n    Import finished\n    Read:     200\n    Imported: 199\n    Rejected: 1", "2026-11-30T17:25:20Z"));
        String answer = "## Root cause\nThe line is dropped (`LineParser.java:26`).\n\n## What happened\n| Step | Place | What happens | Value read |\n|---|---|---|---|\n"
                + "| 1 | `LineParser.java:25-28` | hides the exception | `line` = `TXN-0116,...-02-29` |\n"
                + "| 2 | `ImportApp.java:40-42` | skips the line | `read` = `200`, `imported` = `199`, `rejected` = `0` |\n\n## Fix\nDone.\n\n## Test\nI added `badLineIsRejected`.";
        Page page = conclusion(problems, asked("One line is lost", steps, answer));
        try {
            assertEquals(List.of("OBSERVED shown at the pause", "OBSERVED printed by the program"), page.evaluate(SOURCES));
            assertEquals(List.of("LineParser :25\u201328", "ImportApp :40\u201342"), page.evaluate("() => [...document.querySelectorAll('#pv .pvc')].map(e => e.innerText.replace(/^\\d+/, '').replace(/\\s+/g, ' ').trim())"));
            assertTrue(((String) page.evaluate("() => document.querySelectorAll('.fv section.fvq')[2].innerText")).contains("ImportTest.badLineIsRejected passed after the change"), "seen passing only");
            assertTrue(((String) page.evaluate("() => document.querySelectorAll('.fv section.fvq')[2].innerText")).contains("no run without the change in this recording"));
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("Program started again after the change") && text.contains("Rejected: 0") && text.contains("Rejected: 1"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-82 (REC-274): a test that fails with the change and without it (git stash) is not blamed on the change; an exit code without any test result is no failed test")
    void failsWithoutTheChangeToo() {
        List<String> problems = new ArrayList<>();
        String west = "Failed: ShopTest.westPrice: expected 3149 but was 2999";
        List<ActivityStore.Step> steps = List.of(
                command(1, "./mvnw -q test > before.log 2>&1; echo \"exit=$?\"; grep \"Tests run\" before.log", "exit=1"),
                mavenRun("./mvnw -Dtest=ShopTest#orderOfAsha test", List.of("Failed: ShopTest.orderOfAsha: expected 41"), 0, 1, "x", "2026-11-30T17:25:05Z"), codeChange(10),
                mavenRun("./mvnw test", List.of(west, "Passed: ShopTest.orderOfAsha (1.0 s)"), 1, 1, "x", "2026-11-30T17:25:20Z"),
                mavenRun("git stash push -- a.java && ./mvnw -Dtest=ShopTest#westPrice test; git stash pop", List.of(west), 0, 1, "x", "2026-11-30T17:25:30Z"));
        Page page = conclusion(problems, asked("ShopTest.orderOfAsha fails", steps, ORDER_ANSWER));
        try {
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("Not part of this problem: ShopTest.westPrice fails without the change too"), text);
            assertTrue(text.contains("it fails with the change too, so the change did not cause it") && !text.contains("as a regression test should"), text);
            assertTrue(!text.contains("failed (exit code 1)"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** REC-280 to REC-283: the runs of 27 Dec 2026 (03:04 to 03:45). */
    @Test
    @DisplayName("BR-83 (REC-280, REC-281, REC-282, REC-283): a run without a single test is no failed test; a test listed by its display name in a run of its class is the same test; a verdict said twice, words after the equals sign; "
            + "Reproduce names the session that was started")
    void oneTestTwoNamesAndNoTest() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = List.of(
                mavenRun("./mvnw test", List.of(), 0, 0, "x", "2026-11-30T17:25:01Z"),
                at("LAUNCH", "Debug session started: ShopTest.orderOfAsha", "OK", 3, List.of("Observed.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder")),
                ijRun(5, "ShopTest.orderOfAsha", 0, 1, "Failed: Asha's order appears: java.lang.AssertionError: expected 41 (list): x"),
                codeChange(10),
                ijRun(20, "ShopTest", 1, 1, "Failed: West shows West prices: java.lang.AssertionError: 3149", "Passed: Asha's order appears (1.2 s)"),
                at("LAUNCH", "Debug session started: ShopTest.westPrice", "OK", 25, List.of("Observed.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder")),
                ijRun(26, "ShopTest.westPrice", 0, 1, "Failed: West shows West prices: java.lang.AssertionError: 3149"));
        String answer = ORDER_ANSWER.replaceFirst("(?s)## What happened.*?(?=## Fix)", "## What happened\n| Case | Before it | Deciding value | Result |\n|---|---|---|---|\n"
                + "| Ravi passes | - | - | correct: he sees it |\n| Asha fails | 41 orders | `repo.find(id)` = ids `1040` to `1079` | wrong: fails `ShopTest.orderOfAsha` |\n\n");
        Page page = conclusion(problems, asked("ShopTest.orderOfAsha fails", steps, answer));
        try {
            assertEquals(List.of("1. Ravi", "2. Asha"), page.evaluate("() => [...document.querySelectorAll('#pv .pvn b')].map(e => e.textContent)"));
            assertEquals("OBSERVED test failed", page.evaluate("() => (" + SOURCES + ")().at(-1)"));
            assertEquals("ids 1040 to 1079", page.evaluate("() => [...document.querySelectorAll('#pv .pvb')].at(-2).querySelector('.pvt').textContent"));
            assertEquals("CUST-1 GOLD 7 years 2% > CUST-1 GOLD 7 years 17%", page.evaluate("() => cvOutDiff(['A 1 \\u00a0', 'CUST-1 GOLD\\u00a0  7 years 2%'], ['A 1 \\ufffd', 'CUST-1 GOLD\\ufffd  7 years 17%'])"
                    + ".map(d => d.join(' > ').replace(/\\ufffd/g, '')).join('; ')"));
            String check = (String) page.evaluate("() => document.querySelectorAll('.fv section.fvq')[2].textContent");
            assertTrue(check.contains("start BatchDiscountApp in debug mode") && !check.contains("start ShopTest.westPrice"), check);   // the fixture starts BatchDiscountApp first
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("Also failed: ShopTest.westPrice; the recording does not show whether it failed") && !text.contains("0 passed, 0 failed"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    private static ActivityStore.Step ijRun(int second, String name, int passed, int failed, String... lines) {
        List<String> d = new ArrayList<>(List.of(passed + " passed, " + failed + " failed. Took 1.0 s."));
        d.addAll(List.of(lines));
        d.addAll(List.of(ReportFormat.TECHNICAL_DETAILS, "Tests: passed=" + passed + " failed=" + failed + " skipped=0 stopped=false",
                "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder"));
        return at("OTHER", "IntelliJ test run: " + name + " (" + passed + " passed, " + failed + " failed)", failed == 0 ? "OK" : "INFO", second, d);
    }

    /** 28 Dec 2026: an order sent twice with one key, both pausing at the same line; read only the second time. */
    private static List<ActivityStore.Step> retrySteps(boolean firstPause) {
        List<ActivityStore.Step> l = new ArrayList<>();
        l.add(mavenRun("./mvnw -Dtest=RetryTest test", List.of("Failed: RetryTest.sameOrder: expected 1081 but was 1082"), 0, 1, "x", "2026-11-30T17:25:01Z"));
        if (firstPause) l.add(pauseAt(2, "demo.OrderService.placeOrder:59 < demo.OrderApi.post:26", "ShopApp"));
        l.add(pauseAt(3, "demo.FraudCheck.review:26 < demo.OrderService.placeOrder:80", "ShopApp", "orderTotal  String   \"17996.00\""));
        l.add(at("OTHER", "Wait for the program to pause", "OK", 4, List.of("Arguments:", "  action: WAIT_FOR_PAUSE", "Result:", "  status: paused",
                "  newPosition: {\"filePath\":\"file://C:/demo/FraudCheck.java\",\"line\":26}", "  frameValues:", "    \u2514\u2500 + orderTotal = \"17996.00\" {BigDecimal@13908}",
                "  message: Session 'ShopApp' is already paused.", ReportFormat.TECHNICAL_DETAILS, "Tool: xdebug_control_session")));
        l.add(pauseAt(5, "demo.OrderService.placeOrder:59 < demo.OrderApi.post:26", "ShopApp"));
        l.add(evaluated(6, "requests.orderFor(key)", "\"Optional.empty\" {Optional@18112}"));
        l.add(codeChange(10));
        l.add(command(20, "curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8080/api/ready; curl -s -X POST -m 3 http://localhost:8080/api/orders", "ready: 000", "curl exit 7"));
        return l;
    }

    @Test
    @DisplayName("BR-84 (REC-287, REC-289, REC-290): a request nobody answered is no check; a value shown by \"already paused\" belongs to the pause before; two boxes at the same line "
            + "with one read value: OBSERVED only for the pause it was read at")
    void sameLineTwice() {
        List<String> problems = new ArrayList<>();
        String answer = "## Root cause\nThe retry does not wait (`OrderService.java:59`).\n\n## What happened\n| Step | Place | What happens | Value read |\n|---|---|---|---|\n"
                + "| 1 | `OrderService.java:59` | first request | `requests.orderFor(key)` = `Optional.empty` |\n| 2 | `FraudCheck.java:26` | review | `orderTotal` = `17996.00` |\n"
                + "| 3 | `OrderService.java:59` | the retry | `requests.orderFor(key)` = `Optional.empty` |\n\n## Fix\nDone.";
        Page page = conclusion(problems, asked("Two orders", retrySteps(true), answer));
        try {
            assertEquals(List.of("OBSERVED paused here AGENT the value", "OBSERVED shown at the pause", "OBSERVED read in the debugger"), page.evaluate(SOURCES));
            assertEquals(1, page.evaluate("() => document.querySelectorAll('#pv .pvb')[1].querySelectorAll('.pvf a').length"), "one pause, not two");
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(text.contains("Requests after the change, none answered: ") && text.contains("000 (no answer)"), text);
        } finally {
            page.close();
        }
        page = conclusion(problems, asked("Two orders", retrySteps(false), answer));   // one pause for two boxes: not known which
        try {
            String first = (String) page.evaluate("() => document.querySelector('#pv .pvb .pvf').innerText.replace(/\\s+/g, ' ')");
            assertTrue(first.startsWith("AGENT read step") && first.endsWith("the recording does not show for which of these steps"), first);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-85 (REC-286, REC-288, REC-291): a run in IntelliJ without a test is no failed test; the step that shows a test passing is the agent's own run, not yours after its answer; "
            + "what a failing run printed is not OBSERVED for the case that passes")
    void theAgentsOwnRun() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = List.of(
                ijRun(1, "agent-debug-tests", 0, 0),
                ijRun(5, "PriceTest", 0, 1, "Failed: PriceTest.listPrice: expected 1200.00 but was 960.00"),
                codeChange(10),
                ijRun(20, "PriceTest", 1, 0, "Passed: PriceTest.listPrice (0.1 s)"),
                ijRun(25, "agent-debug-tests", 0, 0),
                at("OTHER", "When the agent (Claude) answered: no program running", "INFO", 30, List.of("Observed.", ReportFormat.TECHNICAL_DETAILS, "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder")),
                ijRun(60, "PriceTest", 1, 0, "Passed: PriceTest.listPrice (0.1 s)"));
        String answer = ORDER_ANSWER.replaceFirst("(?s)## What happened.*?(?=## Fix)", "## What happened\n| Case | Before it | Deciding value | Result |\n|---|---|---|---|\n"
                + "| `PriceTest.listPrice` alone | - | `rate` = `0` | passes |\n| `PriceTest.listPrice` in the full run | a sale | `rate` = `0.20` | fails |\n| After the fix | - | `rate` = `0` | both pass |\n\n");
        Page page = conclusion(problems, asked("PriceTest.listPrice fails", steps, answer));
        try {
            int before = ((Number) page.evaluate("() => D.steps.findIndex(s => /^Edit OrderRepository/.test(s.title)) + 1")).intValue();
            String last = (String) page.evaluate("() => [...document.querySelectorAll('#pv .pvb')].at(-1).querySelector('.pvf').innerText.replace(/\\s+/g, ' ')");
            assertTrue(last.contains("step " + (before + 1)), "the agent's run: " + last);
            assertEquals(List.of(true, false), page.evaluate("() => { const st = {seen: D.steps, done: () => true, fin: true}, o = {c: 'PriceTest', m: 'listPrice'};"
                    + " return [true, false].map(ok => pvOtherEnd({name: 'x', result: {name: 'PriceTest.listPrice', ok}}, o, st)); }"));
            page.click(tab("Changes"));
            String text = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(!text.contains("agent-debug-tests fails") && text.contains("no test ran"), text);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-86 (REC-292): a source file written by a shell command is among the changed files, the edits of the other files keep their lines, and tests run later in that command check the change")
    void writtenByAShellCommand() {
        List<String> problems = new ArrayList<>();
        String write = "cat > src/main/java/demo/Registry.java <<'EOF'\n    class Registry { }\n    EOF";
        for (boolean tests : new boolean[]{false, true}) {
            List<String> d = new ArrayList<>(tests ? List.of("Maven test run, from its JUnit reports:", "1 passed, 0 failed. Took 2.0 s.", "Passed: RetryTest.sameOrder (0.1 s)") : List.of());
            d.addAll(List.of("Arguments:", "  command:", "    " + write + (tests ? "\n    ./mvnw -Dtest=RetryTest test" : ""), "Result:", "  stdout: ok",
                    "Changed files (written by the command, read from its text): Registry.java", ReportFormat.TECHNICAL_DETAILS, "Tool: Bash", "Changed: Registry.java",
                    "Source: agent hook, reported by the agent"));
            if (tests) d.add("Tests: passed=1 failed=0 skipped=0 stopped=false");
            List<ActivityStore.Step> steps = List.of(
                    mavenRun("./mvnw -Dtest=RetryTest test", List.of("Failed: RetryTest.sameOrder: expected 1081 but was 1082"), 0, 1, "x", "2026-11-30T17:25:01Z"),
                    codeChange(10),
                    at("OTHER", "Shell: cat > Registry.java", "OK", 20, d.stream().flatMap(String::lines).toList()));
            Page page = conclusion(problems, asked("Two orders", steps, "## Root cause\nThe retry does not wait.\n\n## Fix\nDone."));
            try {
                String code = (String) page.evaluate("() => document.getElementById('fvcode').innerText");
                assertTrue(code.contains("Registry.java") && code.contains("Written by a shell command") && code.contains("OrderRepository.java") && code.contains("+"), code);
                page.click(tab("Changes"));
                String cv = (String) page.evaluate("() => document.getElementById('cv').innerText");
                assertTrue(cv.contains("Code changed: ") && cv.contains("Registry.java"), cv);
                assertEquals(!tests, cv.contains("NOT VALIDATED") || cv.contains("nothing was run or checked after the change"), cv);
            } finally {
                page.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-87 (REC-293): tests run after the change with ../mvnw count, also when their JUnit reports were not read")
    void wrapperInTheParentFolder() {
        List<String> problems = new ArrayList<>();
        List<ActivityStore.Step> steps = List.of(
                mavenRun("../mvnw -q -B test -Dtest=RetryTest", List.of("Failed: RetryTest.sameOrder: expected 1081 but was 1082"), 0, 1, "x", "2026-11-30T17:25:01Z"),
                codeChange(10),
                command(20, "cd shopflow && ../mvnw -B test 2>&1 | grep \"Tests run:\"", "[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0", "[INFO] BUILD SUCCESS"));
        Page page = conclusion(problems, asked("Two orders", steps, "## Root cause\nThe retry does not wait.\n\n## Fix\nDone."));
        try {
            page.click(tab("Changes"));
            String cv = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(!cv.contains("nothing was run or checked") && cv.contains("Maven test: RetryTest") && cv.contains("Maven: all tests"), cv);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-88 (REC-294): a command after the change that the report does not know is named, not 'nothing was run'; looking at files is nothing; Java and page agree")
    void unknownCommandAfterTheChange() {
        List<String> problems = new ArrayList<>();
        for (boolean unknown : new boolean[]{true, false}) {
            List<ActivityStore.Step> steps = List.of(codeChange(10), command(20, unknown ? "./run-tests.sh RetryTest" : "git diff --stat", "done"));
            Page page = conclusion(problems, asked("Two orders", steps, "## Root cause\nThe retry does not wait.\n\n## Fix\nDone."));
            try {
                page.click(tab("Changes"));
                String cv = (String) page.evaluate("() => document.getElementById('cv').innerText");
                assertEquals(!unknown, cv.contains("nothing was run or checked after the change"), cv);
                assertEquals(unknown, cv.contains("No test result recognized") && cv.contains("Tests after the last change: no test result recognized in step"), cv);
                for (String c : List.of("java -jar junit-console.jar -c demo.RetryTest", "cd shop && ./run-tests.sh > out.log", "npm test", "cat > T.txt <<EOF\nls\nEOF\nmake check", "C:/tools/ant.exe test | tail -3"))
                    assertEquals(Boolean.TRUE, page.evaluate("c => cvUnknown({title: 'Shell: x', end: 1, status: 'OK', args: {}, tool: 'Bash', reader: ['  command:'].concat(c.split('\\n').map(l => '    ' + l))}, null)", c), c);
                for (String c : List.of("git status --short && git diff", "cd shop && cat A.java | grep -n \"mvn test; make x\"", "for i in 1 2; do sleep 3; done", "S=/tmp/x; ls $S; head -3 $S/a.log", "curl -s http://localhost:8080/api/orders", "taskkill /F /PID 12", "cat > notes.txt <<'EOF'\nmake test\nEOF", "Get-Content a.log | Select-String x"))
                    assertEquals(Boolean.FALSE, page.evaluate("c => cvUnknown({title: 'Shell: x', end: 1, status: 'OK', args: {}, tool: 'Bash', reader: ['  command:'].concat(c.split('\\n').map(l => '    ' + l))}, null)", c), c);
            } finally {
                page.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-89 (REC-295): without a code change the Changes & Validation tab is there and says so")
    void noChangeSaysSo() {
        List<String> problems = new ArrayList<>();
        Page page = conclusion(problems, asked("Two orders", List.of(command(20, "git status", "clean")), "## Root cause\nThe retry does not wait."));
        try {
            page.click(tab("Changes"));
            String cv = (String) page.evaluate("() => document.getElementById('cv').innerText");
            assertTrue(cv.contains("No code changed") && cv.contains("nothing to validate"), cv);
        } finally {
            page.close();
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-90 (REC-296, REC-297, REC-299): a test run between git checkout -- file and the copy back in a later command ran without the fix; a change dropped for good did not; the same request before and after is named; logpoints before the change belong to the cause")
    void fixTakenOutAndPutBackLater() {
        List<String> problems = new ArrayList<>();
        for (boolean back : new boolean[]{true, false}) {
            String f = "src/main/java/OrderRepository.java", post = "curl -s -X POST http://localhost:8080/api/orders";
            ActivityStore.Step logged = command(5, post + "; echo sent", "first");
            List<String> d = new ArrayList<>(logged.details());
            d.add("LogpointHits: {\"hits\":[{\"t\":1,\"p\":\"OrderRepository.java:2\",\"c\":\"OrderRepository\",\"m\":\"find\",\"l\":2,\"x\":\"none\"}],\"notKept\":{}}");
            List<ActivityStore.Step> steps = List.of(new ActivityStore.Step(logged.kind(), logged.title(), logged.status(), d, 10, logged.startedAt(), logged.finishedAt()),
                    codeChange(10),
                    mavenRun("cp " + f + " /tmp/OrderRepository.fixed.java && git checkout -- " + f + " && mvn -q test -Dtest=RetryTest", List.of("Failed: RetryTest.sameOrder: expected 1081 but was 1082"), 0, 1, "x", "2026-11-30T17:25:20Z"),
                    mavenRun((back ? "cp /tmp/OrderRepository.fixed.java " + f + " && " : "") + "mvn -q test -Dtest=RetryTest", List.of("Passed: RetryTest.sameOrder (1 s)"), 1, 0, "x", "2026-11-30T17:25:30Z"),
                    command(40, post + " && curl -s http://localhost:8080/api/products", "second"));
            Page page = conclusion(problems, asked("Two orders", steps, "## Root cause\nThe retry does not wait.\n\n## Fix\nDone."));
            try {
                page.click(tab("Changes"));
                String cv = (String) page.evaluate("() => document.getElementById('cv').innerText");
                assertEquals(back, cv.contains("Ran without the fix") && cv.contains("without the fix: 0 passed, 1 failed"), cv);
                assertTrue(cv.contains("was sent before the change") && !cv.contains("No check was made both"), cv);
                assertTrue(cv.contains("Cause seen in the debugger") && cv.contains("logpoints step 4"), cv);
            } finally {
                page.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-91 (REC-298): the verdict written with the case (correct: / wrong:) and not with the result still gives the picture; without any verdict there is none")
    void verdictWithTheCase() {
        List<String> problems = new ArrayList<>();
        for (boolean verdict : new boolean[]{true, false}) {
            String answer = "## Root cause\nThe retry does not wait.\n\n## What happened\n| Case | Before it | Deciding value | Result |\n|---|---|---|---|\n"
                    + "| " + (verdict ? "correct: " : "") + "retry after the first | done | `r.orderFor(key)` = `Optional[1081]` | `placeOrder` returns 1081 |\n"
                    + "| " + (verdict ? "wrong: " : "") + "retry during the first | running | `r.orderFor(key)` = `Optional.empty` | `placeOrder` creates 1082 |\n\n## Fix\nDone.";
            Page page = conclusion(problems, asked("Two orders", List.of(codeChange(10)), answer));
            try {
                String text = (String) page.evaluate("() => document.querySelector('.fv').innerText");
                assertEquals(verdict, text.contains("\u2715 wrong") && text.contains("\u2713 correct"), text);
            } finally {
                page.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    /** The agent puts a lock around the lookup: two lines more above it, one deeper indentation, and the last line rewritten. */
    private static ActivityStore.Step lockAdded(int second) {
        return at("OTHER", "Edit OrderService.java", "OK", second, List.of("Arguments:", "  file_path: C:\\demo\\src\\main\\java\\shop\\OrderService.java",
                "  old_string:", "            var known = registry.orderFor(key);", "            registry.remember(key, 1);",
                "  new_string:", "            var lock = registry.lockFor(key);", "            synchronized (lock) {", "                var known = registry.orderFor(key);", "                registry.rememberOnce(key, 1);", "            }",
                "  replace_all: false", "Result:", "  originalFile:", "    class OrderService {", "        void place(String key) {",
                "            var known = registry.orderFor(key);", "            registry.remember(key, 1);", "        }", "    }",
                ReportFormat.TECHNICAL_DETAILS, "Tool: Edit"));
    }

    @Test
    @DisplayName("BR-92 (REC-300): a place recorded before the agent's change shows the line's number after it (Where it starts, its code, the evidence), a line that was rewritten says so, a number that is already the new one and the fix stay as written; "
            + "a click opens the new line with its text, from the Conclusion and from the pause in the Timeline; nothing is added without a change")
    void lineAfterTheChange() {
        List<String> problems = new ArrayList<>();
        String answer = "## Root cause\nThe retry finds nothing at `src/main/java/shop/OrderService.java:3`.\n\n## Fix\nA lock, see `OrderService.java:5`.\n\n"
                + "## Evidence\n- `OrderService.java:3`: `registry.orderFor(key)` was empty.\n- `OrderService.java:4`: `registry.remember(key, 1)` came later.\n"
                + "- `OrderService.java:5` (after the fix): `registry.orderFor(key)` finds the order.\n\n## How to check\nSend it twice.";
        ActivityStore.Step pause = pauseAt(5, "shop.OrderService.place:3", "App");
        for (boolean changed : new boolean[]{true, false}) {
            List<ActivityStore.Step> steps = changed ? List.of(pause, lockAdded(10)) : List.of(pause);
            Page saved = conclusion(problems, asked("Two orders", steps, answer));
            try {
                String text = (String) saved.evaluate("() => document.querySelector('.fv').innerText");
                assertEquals(changed, text.contains("OrderService.java:3 \u2192 line 5 after the change by the agent (Claude)"), text);
                assertEquals(changed, text.contains("now line 5: moved by the change of the agent (Claude)"), text);
                assertEquals(changed, text.contains("OrderService.java:4 \u2192 changed by the agent (Claude)"), text);
                assertFalse(text.contains("OrderService.java:5 \u2192"), text);
            } finally {
                saved.close();
            }
            List<ActivityStore.Step> open = new ArrayList<>(steps);
            open.add(messageStep(true, answer, "INFO", "answer, waiting for you"));
            Page live = liveView(problems, with(open, false));
            try {
                live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
                String line = changed ? "5|var known = registry.orderFor(key);" : "3";
                live.click(tab("Timeline"));
                live.click("a.srcl:has-text('OrderService.place:3')");
                assertEquals("open", live.evaluate("() => window.__calls[0][0]"));
                assertEquals(line, live.evaluate("() => window.__calls[0][2]"));
                live.click(tab("Conclusion"));
                live.click(".fv .fvw a.srcl");
                assertEquals(line, live.evaluate("() => window.__calls[1][2]"), "Where it starts");
                live.evaluate("() => [...document.querySelectorAll('.fv a.srcl')].filter(a => a.textContent.endsWith('.java:5')).forEach(a => a.click())");
                assertEquals(Boolean.TRUE, live.evaluate("() => window.__calls.length > 2 && window.__calls.slice(2).every(c => c[2] === '5')"), "already the new number");
                live.evaluate("() => { window.__calls = []; [...document.querySelectorAll('.fv a.srcl')].filter(a => a.textContent.startsWith('src/main')).forEach(a => a.click()); }");
                assertEquals(Boolean.TRUE, live.evaluate("w => window.__calls.length > 0 && window.__calls.every(c => c[2] === w)", line), "written with its folders");
            } finally {
                live.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }

    @Test
    @DisplayName("BR-93 (REC-301, REC-302): the same line in two boxes, each read at its own pause: each box names its own step; \"Starts here\" is on the box the agent's words about the line speak of, on none when they do not tell; "
            + "a click on a box's class and line opens that line (the new one after a change), a class name opens the class and not the first line of the file; code from before the change has the new number")
    void theBoxOfTheRetry() {
        List<String> problems = new ArrayList<>();
        for (boolean told : new boolean[]{true, false}) {
            List<ActivityStore.Step> steps = new ArrayList<>();
            for (int second : new int[]{2, 6}) {
                steps.add(pauseAt(second, "shop.OrderService.place:3", "App"));
                steps.add(evaluated(second + 1, "registry.orderFor(key)", "Optional.empty"));
            }
            steps.add(lockAdded(10));
            String answer = "## Root cause\n**Starts at:** `OrderService.java:3`.\n\n**Deciding value:** " + (told ? "while the retry was paused at line 3, `registry.orderFor(key)` was `Optional.empty`." : "`registry.orderFor(key)` was `Optional.empty`.")
                    + "\n\n## What happened\n| Step | Place | What happens | Value read |\n|---|---|---|---|\n| 1 | `OrderService.java:3` | first attempt looks up its key | `registry.orderFor(key)` = `Optional.empty` |\n"
                    + "| 2 | `OrderService.java:3` | retry looks up its key | `registry.orderFor(key)` = `Optional.empty` |\n| 3 | `OrderService.java:4` | the order is stored | - |\n\n## Fix\nA lock.";
            Page page = conclusion(problems, asked("Two orders", steps, answer));
            try {
                assertEquals(told ? 1 : -1, page.evaluate("() => [...document.querySelectorAll('#pv .pvb')].findIndex(b => b.querySelector('.pvhere'))"));
                String first = (String) page.evaluate("() => document.querySelectorAll('#pv .pvb')[0].querySelector('.pvf').innerText"), second = (String) page.evaluate("() => document.querySelectorAll('#pv .pvb')[1].querySelector('.pvf').innerText");
                assertTrue(first.contains("OBSERVED") && second.contains("OBSERVED") && !first.equals(second) && !first.contains("steps") && !second.contains("steps"), first + " / " + second);
            } finally {
                page.close();
            }
            List<ActivityStore.Step> open = new ArrayList<>(steps);
            open.add(messageStep(true, answer, "INFO", "answer, waiting for you"));
            Page live = liveView(problems, with(open, false));
            try {
                live.evaluate("() => { window.__calls = []; window.adAction = function (n, a, b) { window.__calls.push([n, a, b]); return ''; }; }");
                live.click(tab("Conclusion"));
                live.click("#pv .pvb .pvc a");
                assertEquals(List.of("openSource", "OrderService.java", "5|var known = registry.orderFor(key);"), live.evaluate("() => window.__calls[0]"));
                assertEquals(Boolean.TRUE, live.evaluate("() => pvLink('x', 'OrderService', pvKnown(window.__st)).includes('member:OrderService')"));
            } finally {
                live.close();
            }
        }
        assertEquals(List.of(), problems, "no script error and no dialog");
    }
}
