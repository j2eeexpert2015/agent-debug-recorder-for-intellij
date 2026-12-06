package org.learningfromexperience.agentdebug.report.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.format.ReportFormat;

/**
 * JUnit 5 unit tests for {@link SequencePage} (SQ-U1 to SQ-U6, OPEN-65, OPEN-66): lanes, the kind of each move, thinking time,
 * the root cause box, and the page parts. Steps are shaped like the MCP server writes them.
 *
 * @author Ayan Dutta
 */
class SequencePageTest {

    private static ActivityStore.Step step(String kind, String title, String start, String end, List<String> reader, String... tech) {
        List<String> details = new ArrayList<>(reader);
        details.add(ReportFormat.TECHNICAL_DETAILS);
        details.addAll(List.of(tech));
        return new ActivityStore.Step(kind, title, "OK", details, 1000, start, end);
    }

    private static ActivityStore.Step stop(String title, String frames, String start, String end, String... vars) {
        List<String> reader = new ArrayList<>(List.of("Thread: http-nio-exec-1 (index 4)", "Frames: " + frames, "",
                "Variable           Type            Value", "---------------    ------------    -----"));
        for (int i = 0; i < vars.length; i += 3) reader.add(String.format("%-15s    %-12s    %s", vars[i], vars[i + 1], vars[i + 2]));
        return step("STOP", title, start, end, reader, "Tool: wait_for_stop");
    }

    private static final List<ActivityStore.Step> RUN = List.of(
            step("BREAKPOINT", "Set breakpoint: OrderController, line 20", "2026-11-28T00:00:01Z", "2026-11-28T00:00:02Z", List.of()),
            step("LAUNCH", "Started JUnit test in debug mode: OrderApiIntegrationTest.quoteAppliesDiscount",
                    "2026-11-28T00:00:03Z", "2026-11-28T00:00:05Z", List.of()),
            stop("Stopped at breakpoint: OrderController.quote, line 20", "OrderController.quote:20  <  X.dispatch:1",
                    "2026-11-28T00:00:06Z", "2026-11-28T00:00:20Z", "quantity", "int", "2"),
            step("STEP", "Resumed", "2026-11-28T00:00:28Z", "2026-11-28T00:00:29Z", List.of(), "action: RESUME"),
            stop("Stopped at breakpoint: OrderService.quote, line 15", "OrderService.quote:15  <  OrderController.quote:21  <  X.dispatch:1",
                    "2026-11-28T00:00:29Z", "2026-11-28T00:00:30Z", "quantity", "int", "2"),
            step("STEP", "Resumed", "2026-11-28T00:00:35Z", "2026-11-28T00:00:36Z", List.of(), "action: RESUME"),
            stop("Stopped at breakpoint: OrderRepository.findDiscount, line 10",
                    "OrderRepository.findDiscount:10  <  OrderService.quote:22  <  OrderController.quote:21",
                    "2026-11-28T00:00:36Z", "2026-11-28T00:00:37Z", "requestedPercent", "int", "10"),
            step("STEP", "Stepped out (step return)", "2026-11-28T00:00:40Z", "2026-11-28T00:00:41Z", List.of(), "action: STEP_RETURN"),
            stop("Stopped after step: OrderService.quote, line 23", "OrderService.quote:23  <  OrderController.quote:21",
                    "2026-11-28T00:00:41Z", "2026-11-28T00:00:42Z", "percent", "int", "10"),
            step("STEP", "Stepped over", "2026-11-28T00:00:43Z", "2026-11-28T00:00:44Z", List.of(), "action: STEP_OVER"),
            stop("Stopped after step: OrderService.quote, line 24", "OrderService.quote:24  <  OrderController.quote:21",
                    "2026-11-28T00:00:44Z", "2026-11-28T00:00:45Z", "percent", "int", "10", "rate", "int", "0"));

    private static ActivityStore.Investigation inv(List<ActivityStore.Step> steps, boolean finished, String analysis) {
        return inv(steps, finished, analysis, finished ? ActivityStore.PROGRAM_ENDED : ActivityStore.PROGRAM_PAUSED);
    }

    private static ActivityStore.Investigation inv(List<ActivityStore.Step> steps, boolean finished, String analysis, String program) {
        return new ActivityStore.Investigation("inv-sq", "NORMAL", "copilot", "Why 120.00?", true, "2026-11-28T00:00:00Z",
                steps, 0, finished ? "FINISHED" : null, null, List.of(), null, finished ? "2026-11-28T00:01:00Z" : null,
                program, null, "2026-11-28T00:00:45Z", analysis, null, null, null);
    }

    @Test @DisplayName("SQ-U1 one lane per class in order of appearance; the kind of every move from the call stacks")
    void sqU1() {
        SequencePage.Model m = SequencePage.model(inv(RUN, false, null));
        assertEquals(List.of("OrderController", "OrderService", "OrderRepository"), m.lanes());
        assertEquals(5, m.stops().size());
        assertEquals(List.of(SequencePage.Move.ENTRY, SequencePage.Move.CALL, SequencePage.Move.CALL,
                SequencePage.Move.RETURN, SequencePage.Move.STEP), m.edges().stream().map(SequencePage.Edge::move).toList());
        assertEquals("line 23 → 24", m.edges().get(4).label());
        assertEquals("Stepped over", m.edges().get(4).command(), "the agent's command before the stop");
        assertEquals("new: rate = 0", SequencePage.newValues(m, m.stops().get(4)), "a local that appeared since line 23");
        assertEquals("", SequencePage.newValues(m, m.stops().get(1)), "first stop in a method: nothing called new");
    }

    @Test @DisplayName("SQ-U2 thinking time before a move is the sum of the gaps between calls")
    void sqU2() {
        SequencePage.Model m = SequencePage.model(inv(RUN, false, null));
        assertEquals(8_000, m.edges().get(1).thinkingMs(), "20 s -> 28 s");
        assertEquals(5_000, m.edges().get(2).thinkingMs(), "30 s -> 35 s");
    }

    @Test @DisplayName("SQ-U3 the root cause box only at the finish, at the agent's location")
    void sqU3() {
        String analysis = "{\"rootCause\":{\"file\":\"OrderService.java\",\"lines\":\"23\",\"explanation\":\"int division\"}}";
        assertEquals(3, SequencePage.model(inv(RUN, true, analysis)).rootStop());
        assertTrue(SequencePage.live(inv(RUN, true, analysis)).contains("ROOT CAUSE"));
        assertFalse(SequencePage.live(inv(RUN, false, analysis)).contains("ROOT CAUSE"), "not while it runs");
    }

    @Test @DisplayName("SQ-U4 the page parts: boxes, clickable lines and classes, a block per stop, line, class and step, thinking rows; a message before the first stop")
    void sqU4() {
        String html = SequencePage.live(inv(RUN, false, null));
        assertTrue(html.contains("adSq('s4')") && html.contains("adSq('e3')") && html.contains("adSq('c2')"), "clickable");
        assertTrue(html.contains("data-b=\"s0\"") && html.contains("data-b=\"e3\"") && html.contains("data-b=\"c1\"")
                && html.contains("data-b=\"t0\""), "a block per selection");
        assertTrue(html.contains("INFERRED"), "back in the caller is marked inferred");
        assertTrue(html.contains("Agent thinking · 8.0 s") || html.contains("Agent thinking · 8 s"), html);
        assertTrue(html.contains("sqbox cur"), "the paused stop glows");
        assertTrue(html.contains("return sqGo(-1)") && html.contains("return sqGo(1)") && html.contains("return sqReplay()")
                && SequencePage.SCRIPT.contains("function sqKeys"), "Previous, Next and Replay, as in Program flow (29 Nov)");
        assertTrue(SequencePage.live(inv(RUN.subList(0, 2), false, null)).contains("No pause yet"));
    }

    @Test @DisplayName("SQ-U5 OPEN-66: 'paused' wording, a colour per class, a colour per kind of line, and the waiting period")
    void sqU5() {
        ActivityStore.Step timedOut = step("STOP", "Waiting for a breakpoint: none reached yet (program running)",
                "2026-11-28T00:00:05Z", "2026-11-28T00:00:05Z", List.of("No stop: TIMEOUT"), "Tool: wait_for_stop");
        // Before the first pause: the program runs, a wait ran out; the whole diagram is the waiting box.
        List<ActivityStore.Step> before = new ArrayList<>(RUN.subList(0, 2));
        before.add(timedOut);
        String waiting = SequencePage.live(inv(before, false, null, ActivityStore.PROGRAM_RUNNING));
        assertTrue(waiting.contains("Waiting for the first breakpoint"), waiting);
        assertTrue(waiting.contains("class=\"sqev wait now\""), "the timed-out wait is an amber row, the newest one");

        // The new titles ("Paused ..."), the wait before the first pause, then resumed: waiting for the next pause.
        List<ActivityStore.Step> run = new ArrayList<>();
        for (ActivityStore.Step st : RUN)
            run.add(new ActivityStore.Step(st.kind(), st.title().replace("Stopped", "Paused"), st.status(), st.details(),
                    st.durationMs(), st.startedAt(), st.finishedAt()));
        run.add(2, timedOut);
        String html = SequencePage.live(inv(run, false, null, ActivityStore.PROGRAM_RUNNING));
        assertEquals(5, SequencePage.model(inv(run, false, null)).stops().size(), "'Paused at breakpoint' is a pause");
        assertTrue(html.contains("Where the program paused") && html.contains("data-t=\"Pause 1 of 5\""), "paused, not stopped");
        assertFalse(html.contains(">Stop ") || html.contains("program stopped"), "no 'stop' for a pause");
        assertTrue(html.contains("--cc:#2563eb") && html.contains("--cc:#db2777") && html.contains("--cc:#d97706"),
                "a colour per class: columns, boxes, timeline rows");
        assertTrue(html.contains("class=\"sqev stop\" style=\"--cc:#db2777"), "a pause row in its class colour");
        assertTrue(html.contains("url(#sqas)") && html.contains("url(#sqar)") && html.contains("url(#sqae)")
                && html.contains("url(#sqa)"), "an arrowhead per kind of line");
        assertTrue(html.contains("first pause") && html.contains("class=\"sqleg\""), "legend in the line colours");
        assertTrue(html.contains("for the first pause"), "how long it waited before the first pause");
        assertTrue(html.contains("waiting for the next pause or the end"), "resumed: running until the next pause");
        assertFalse(SequencePage.live(inv(run, false, null)).contains("waiting for the next pause"), "not while paused");
        assertEquals(SequencePage.colour(0), SequencePage.colour(SequencePage.CLASS_COLOURS.length), "colours repeat");
    }

    @Test @DisplayName("SQ-U6 the HTML report has the Sequence view too, like Agent Activity: its button, its diagram and its script")
    void sqU6() {
        String html = ActivityPage.report(inv(RUN, true, null), 0, java.time.ZoneId.of("Asia/Kolkata"), "Agentic Debugger");
        assertTrue(html.contains("id=\"vflow\"") && html.contains("id=\"vseq\"") && html.contains("id=\"vall\""),
                "three views: Program flow, Sequence, All steps");
        assertTrue(html.contains("<div id=\"seq\"><h2 class=\"seqh\">Sequence</h2><div class=\"sq\">"), "the Sequence part");
        assertTrue(html.contains("adSq('s4')") && html.contains("data-b=\"e3\""), "clickable boxes and lines, a block each");
        assertTrue(html.contains("function adSqApply") && html.contains("flInit();adSqApply();"), "its script, started");
        assertTrue(html.indexOf("<main class=\"fl\">") < html.indexOf("<div id=\"seq\">")
                && html.indexOf("<div id=\"seq\">") < html.indexOf("<div id=\"all\">"), "in the order of the buttons");
        assertTrue(html.contains("querySelectorAll('.fdetail .fd')") && html.contains("body.js #seq .fd{display:block}"),
                "the flow's steps counted without the Sequence blocks, and those blocks shown");
        assertFalse(html.contains(" src=\""), "nothing loaded from outside");
    }

    private static final String AGENT_HOOK = "Source: agent hook, sent by the agent (Claude)";
    private static final String OBSERVED = "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder";

    private static ActivityStore.Step message(boolean fromClaude, String kind, String at) {
        return step("OTHER", (fromClaude ? "Agent (Claude): " : "You: ") + kind, at, at, List.of(kind),
                "Message: " + (fromClaude ? "from agent (Claude), " : "from you, ") + kind, AGENT_HOOK);
    }

    @Test @DisplayName("SQ-U7 REC-112/113: after the agent's answer the gap is 'Waiting for you', not thinking; the program's end is not a wait; 'took' leaves out your time")
    void sqU7() {
        // As in the Discount batch run of 5 Dec: answer at 1:17, Stop Recording at 18:27, the program's end before.
        List<ActivityStore.Step> run = new ArrayList<>(RUN);
        run.add(step("STOP", "Program ended: App", "2026-11-28T00:00:50Z", "2026-11-28T00:00:50Z", List.of("Session: App"), OBSERVED));
        run.add(message(true, "answer, waiting for you", "2026-11-28T00:01:17Z"));
        run.add(step("OTHER", "When the agent (Claude) answered: program ended", "2026-11-28T00:01:17Z", "2026-11-28T00:01:17Z",
                List.of(), OBSERVED));
        run.add(step("OTHER", "Recording stopped (from recorder - Stop Recording)", "2026-11-28T00:18:27Z", "2026-11-28T00:18:27Z",
                List.of("You clicked Stop Recording."), "Source: Agent Debug Recorder"));
        ActivityStore.Investigation inv = inv(run, true, null);
        String html = SequencePage.live(inv);
        assertTrue(html.contains("Waiting for you · 17 min 10 s"), html);
        assertFalse(html.contains("Agent thinking · 17 min"), "your time is not the agent's");
        assertTrue(html.contains("Agent thinking · 8.0 s") || html.contains("Agent thinking · 8 s"), "the agent's own gaps stay");
        assertTrue(html.contains("Agent thinking · 27.0 s") || html.contains("Agent thinking · 27 s"),
                "from the program's end to the answer the agent was still working");
        assertFalse(html.contains("sqev wait"), "IntelliJ's \"Program ended: App\" is not drawn as a wait for a pause");

        long start = java.time.Instant.parse("2026-11-28T00:00:00Z").toEpochMilli();
        assertEquals("1 min 17 s · recording 18 min 27 s", ActivityPage.took(inv, start, start + 1_107_000, true));
        assertEquals("1 min 00 s", ActivityPage.took(inv(RUN, true, null), start, start + 60_000, true),
                "nothing waited for you (and the Eclipse plugin's recordings): as before");

        // A reply between two pauses: the 5 minutes before it are not the thinking shown on the move to the next pause.
        List<ActivityStore.Step> reply = new ArrayList<>(RUN.subList(0, 3));   // breakpoint, launch, first pause (ends 0:20)
        reply.add(message(true, "answer, waiting for you", "2026-11-28T00:00:21Z"));
        reply.add(message(false, "your reply", "2026-11-28T00:05:21Z"));
        reply.add(step("STEP", "Resumed", "2026-11-28T00:05:25Z", "2026-11-28T00:05:26Z", List.of(), "action: RESUME"));
        reply.add(stop("Stopped at breakpoint: OrderService.quote, line 15", "OrderService.quote:15  <  OrderController.quote:21",
                "2026-11-28T00:05:26Z", "2026-11-28T00:05:27Z", "quantity", "int", "2"));
        SequencePage.Model m = SequencePage.model(inv(reply, false, null));
        assertEquals(5_000, m.edges().get(1).thinkingMs(), "1 s before the answer + 4 s after your reply, not your 300 s");
        assertEquals(300_000, ActivityPage.waitingForYouMs(reply), "the 300 s were yours");
    }

    @Test @DisplayName("SQ-U8 REC-115: IntelliJ recordings name who did what and colour it; a gap says the agent was working, from 10 s on that no call was recorded; Eclipse as before")
    void sqU8() {
        List<ActivityStore.Step> run = new ArrayList<>();
        run.add(step("BREAKPOINT", "Set breakpoint: OrderService.java, line 15", "2026-11-28T00:00:01Z", "2026-11-28T00:00:02Z",
                List.of(), "Tool: xdebug_set_breakpoint"));
        run.add(step("BREAKPOINT", "Set breakpoint: OrderService.java, line 20", "2026-11-28T00:00:07Z", "2026-11-28T00:00:08Z",
                List.of("  suspendPolicy: NONE"), "Tool: xdebug_set_breakpoint"));
        run.add(step("OTHER", "PowerShell: mvn -q test", "2026-11-28T00:00:09Z", "2026-11-28T00:00:11Z", List.of(),
                "Tool: PowerShell", AGENT_HOOK));
        run.add(step("OTHER", "Read OrderService.java", "2026-11-28T00:00:29Z", "2026-11-28T00:00:30Z", List.of(), "Tool: Read", AGENT_HOOK));
        run.add(step("STOP", "Program ended: App", "2026-11-28T00:00:31Z", "2026-11-28T00:00:31Z", List.of("Session: App"), OBSERVED));
        ActivityStore.Investigation recorded = new ActivityStore.Investigation("inv-sq", "RECORDED", "Claude Code (hooks)", "Why 120.00?",
                true, "2026-11-28T00:00:00Z", run, 0, null, null, List.of(), null, null, ActivityStore.PROGRAM_RUNNING, null,
                "2026-11-28T00:00:31Z", null, null, null, null);
        String html = SequencePage.live(recorded);
        assertTrue(html.contains("sqev x ak ak-bp") && html.contains("&#9679; breakpoint"), "a breakpoint in IntelliJ red, with its label");
        assertTrue(html.contains("ak ak-lp") && html.contains("Set logpoint: OrderService.java, line 20 (doesn&#39;t pause)"),
                "a logpoint says it doesn't pause");
        assertTrue(html.contains("ak ak-cmd") && html.contains("Agent (Claude) ran: mvn -q test"), "the agent's command, named");
        assertTrue(html.contains("ak ak-rd") && html.contains("Agent (Claude) read: OrderService.java"));
        assertTrue(html.contains("ak ak-ob") && html.contains("IntelliJ: Program ended: App"), "what IntelliJ did, named");
        assertTrue(html.contains("Agent (Claude) working · 5"), "a short gap: working, nothing more claimed");
        assertTrue(html.contains("Agent (Claude) working, no recorded call · 18"), "10 s or more: no call of the agent was recorded");
        assertFalse(html.contains("Agent thinking"), "IntelliJ recordings don't claim thinking");

        // ShopFlow-v4: the agent's readiness loop ran on past IntelliJ's "Debug session started"; the gap after it starts
        // when the loop ended (1:40), not at the observed step (1:00).
        List<ActivityStore.Step> overlap = List.of(
                step("OTHER", "PowerShell: Invoke-WebRequest http://localhost:8081/api/demo/ready", "2026-11-28T00:00:40Z",
                        "2026-11-28T00:01:40Z", List.of(), "Tool: PowerShell", AGENT_HOOK),
                step("LAUNCH", "Debug session started: ShopFlow", "2026-11-28T00:01:00Z", "2026-11-28T00:01:00Z", List.of(), OBSERVED),
                step("INSPECT", "Check the debugger status", "2026-11-28T00:01:45Z", "2026-11-28T00:01:46Z", List.of(),
                        "Tool: xdebug_get_debugger_status"));
        String o = SequencePage.live(new ActivityStore.Investigation("inv-sq", "RECORDED", "Claude Code (hooks)", "Why?", true,
                "2026-11-28T00:00:00Z", overlap, 0, null, null, List.of(), null, null, ActivityStore.PROGRAM_RUNNING, null,
                "2026-11-28T00:01:46Z", null, null, null, null));
        assertTrue(o.contains("Agent (Claude) working · 5"), "5 s after the command ended: " + o);
        assertFalse(o.contains("no recorded call · 45"), "not from the observed step, while the command was still running");

        String eclipse = SequencePage.live(inv(RUN, false, null));
        assertFalse(eclipse.contains(" ak ak-") || eclipse.contains("class=\"akl\""), "Eclipse recordings keep their look");
        assertTrue(eclipse.contains("Agent thinking"), eclipse);
    }

    @Test @DisplayName("SQ-U9 REC-131: debugged from the start to the agent's first answer, the recording's length in brackets; no answer: as before")
    void sqU9() {
        // As in SQ-U7: started 0:00, the agent answered at 1:17, Stop Recording at 18:27.
        List<ActivityStore.Step> run = new ArrayList<>(RUN);
        run.add(message(true, "answer, waiting for you", "2026-11-28T00:01:17Z"));
        run.add(step("OTHER", "When the agent (Claude) answered: program ended", "2026-11-28T00:01:17Z", "2026-11-28T00:01:17Z",
                List.of(), OBSERVED));
        run.add(step("OTHER", "Recording stopped (from recorder - Stop Recording)", "2026-11-28T00:18:27Z", "2026-11-28T00:18:27Z",
                List.of("You clicked Stop Recording."), "Source: Agent Debug Recorder"));
        java.time.ZoneId utc = java.time.ZoneId.of("UTC");
        ActivityStore.Investigation stopped = new ActivityStore.Investigation("inv-sq", "RECORDED", "claude", "Why?", true,
                "2026-11-28T00:00:00Z", run, 0, "FINISHED", "Found it.", List.of(), null, "2026-11-28T00:18:27Z",
                ActivityStore.PROGRAM_ENDED, null, "2026-11-28T00:18:27Z", null, null, null, null);
        ActivityPage.Debugged d = ActivityPage.debugged(stopped, utc);
        assertEquals("1 min 17 s", d.took());
        assertEquals("00:00:00 → 00:01:17; recording ran 18 min 27 s", d.span(" → "));
        assertTrue(ActivityPage.markdown(stopped, utc).contains("debugged in 1 min 17 s (00:00:00 to 00:01:17; recording ran 18 min 27 s)"));
        assertTrue(ActivityPage.markdown(stopped, utc).contains("**Debugging finished:** 00:01:17 · **Recording ended:** 00:18:27"));
        String report = ActivityPage.report(stopped, 0, utc, "demo");
        assertTrue(report.contains("Debugged in <span id=\"timer\">1 min 17 s</span> <span class=\"rec\">(00:00:00 &#8594; 00:01:17; recording ran 18 min 27 s)</span>"),
                "the banner (the arrow written as &#8594;, like every character past ASCII in the report)");

        // Written at the answer: nothing after it yet, so no recording length.
        ActivityStore.Investigation atAnswer = new ActivityStore.Investigation("inv-sq", "RECORDED", "claude", "Why?", true,
                "2026-11-28T00:00:00Z", run.subList(0, run.size() - 1), 0, "FINISHED", "Found it.", List.of(), null,
                "2026-11-28T00:01:17Z", ActivityStore.PROGRAM_ENDED, null, "2026-11-28T00:01:17Z", null, null, null, null);
        assertEquals("00:00:00 → 00:01:17", ActivityPage.debugged(atAnswer, utc).span(" → "));

        assertEquals(null, ActivityPage.debugged(inv(RUN, true, null), utc), "no answer (and the Eclipse plugin's recordings): as before");
    }
}
