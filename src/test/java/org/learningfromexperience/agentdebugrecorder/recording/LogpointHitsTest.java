package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogpointHitsTest {

    private static LogpointHits.Hit hit(long at, String place, String text) {
        return new LogpointHits.Hit(at, place, "PricingService", "priceFor", 34, text, false);
    }

    @Test
    @DisplayName("U-98 (REC-209): a logpoint hit is kept with the agent's call running at the time, or apart when none runs; the first 200 hits of each logpoint in a recording are kept, the rest counted; a new recording counts from zero; the hits so far can be read while the call runs")
    void keepsAndCounts() {
        LogpointHits hits = new LogpointHits();
        hits.add("call-1", hit(1, "PricingService.java:34", "a"));
        hits.add(null, hit(2, "PriceKey.java:31", "b"));
        assertEquals(1, hits.peekCall("call-1").hits().size(), "seen while the call runs (live view), kept");
        LogpointHits.Batch call = hits.takeCall("call-1");
        assertNotNull(call);
        assertEquals(1, call.hits().size());
        assertNull(hits.takeCall("call-1"), "taken once");
        assertNull(hits.takeCall("call-2"), "no hit during it");
        assertTrue(hits.hasLoose());
        assertEquals("b", hits.takeLoose().hits().get(0).text());
        assertNull(hits.takeLoose());

        for (int i = 0; i < LogpointHits.KEEP_PER_LOGPOINT + 12; i++) hits.add("loop", hit(10 + i, "Loop.java:5", "i=" + i));
        LogpointHits.Batch loop = hits.takeCall("loop");
        assertEquals(LogpointHits.KEEP_PER_LOGPOINT, loop.hits().size());
        assertEquals(12, loop.notKept().get("Loop.java:5"));
        assertEquals(LogpointHits.KEEP_PER_LOGPOINT + 12, loop.total());
        hits.add("later", hit(500, "Loop.java:5", "more"));
        assertEquals(1, hits.takeCall("later").notKept().get("Loop.java:5"), "the limit is per recording, not per call");
        hits.clear();
        hits.add("next", hit(600, "Loop.java:5", "again"));
        assertEquals(1, hits.takeCall("next").hits().size(), "a new recording counts from zero");
    }

    @Test
    @DisplayName("U-99 (REC-209): what a logpoint printed is one line without IntelliJ's 'Breakpoint reached at' line, at most 300 characters; a step gets the hits for the reader before its technical details and all of them as JSON among them")
    void textAndDetails() {
        assertEquals("PRICE COMPUTED PriceKey[P-SPEAKER, EAST]", LogpointHits.text(
                "Breakpoint reached at org.x.PricingService.priceFor(PricingService.java:34)\nPRICE COMPUTED PriceKey[P-SPEAKER, EAST]\n"));
        assertEquals("Breakpoint reached", LogpointHits.text("Breakpoint reached at org.x.A.b(A.java:3)"));
        assertEquals("plain  text".replaceAll("\\s+", " "), LogpointHits.text("plain\n text"));
        assertEquals(LogpointHits.MAX_TEXT, LogpointHits.text("x".repeat(500)).length());

        LogpointHits hits = new LogpointHits();
        hits.add("c", new LogpointHits.Hit(1000, "PricingService.java:34", "PricingService", "priceFor", 34, "PRICE \"A\"", true));
        LogpointHits.Batch batch = hits.takeCall("c");
        List<String> details = new ArrayList<>(List.of("Arguments:", Steps.TECH, "Tool: Bash"));
        LogpointHits.addTo(details, batch);
        assertEquals(List.of("Arguments:", "Logpoint hits seen in IntelliJ IDEA (1):",
                "    PricingService.java:34 · (yours) PRICE \"A\"", Steps.TECH, "Tool: Bash",
                "LogpointHits: {\"hits\":[{\"t\":1000,\"p\":\"PricingService.java:34\",\"c\":\"PricingService\",\"m\":\"priceFor\",\"l\":34,"
                        + "\"x\":\"PRICE \\\"A\\\"\",\"y\":true}],\"notKept\":{}}"), details);
        assertEquals("Program: logpoints printed 1 line", LogpointHits.looseTitle(batch));
    }
}
