package org.learningfromexperience.agentdebug.report.activity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.ActivityEvents;
import org.learningfromexperience.agentdebug.report.ReportEvent;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-162: the agent's model usage travels as an event, replaces the one before, and reaches the model and the Markdown. */
class UsageTest {

    static final String USAGE = "{\"calls\":2,\"input\":130,\"output\":50,\"cacheRead\":30000,\"cacheWrite\":1500,\"costUsd\":0.0223,"
            + "\"models\":[\"claude-opus-5-5\"],\"prompts\":[{\"prompt\":\"Why does the order stay?\",\"calls\":1,\"input\":120,"
            + "\"output\":45,\"cacheRead\":30000,\"cacheWrite\":1500,\"costUsd\":0.0213},{\"prompt\":\"Now fix it\","
            + "\"calls\":1,\"input\":10,\"output\":5,\"cacheRead\":0,\"cacheWrite\":0,\"costUsd\":0.0010}]}";

    @Test
    @DisplayName("US-1: the usage event sets the investigation's usage (the newest wins) without counting as its activity; the model and the Markdown carry it")
    void usageEvent() {
        ActivityStore store = new ActivityStore();
        Instant t = Instant.parse("2026-12-07T12:00:00Z");
        store.accept(ActivityEvents.encode(ActivityEvents.json(new ReportEvent.InvestigationStarted("i1", t, "RECORDED",
                "Claude Code (hooks)", "Why?", true))));
        ActivityStore.Investigation before = store.investigations().get(0);
        assertNull(before.usage());
        assertTrue(store.accept(ActivityEvents.encode(ActivityEvents.json(new ReportEvent.UsageRecorded("i1", t.plusSeconds(5),
                "{\"calls\":1}")))).contains("success"));
        assertTrue(store.accept(ActivityEvents.encode(ActivityEvents.json(new ReportEvent.UsageRecorded("i1", t.plusSeconds(9),
                USAGE)))).contains("success"));
        ActivityStore.Investigation inv = store.investigations().get(0);
        assertEquals(USAGE, inv.usage());
        assertEquals(before.lastActivity(), inv.lastActivity(), "telemetry arrives late: it is not the agent's activity");
        String model = ActivityApp.model(inv, 0, false, "demo");
        assertTrue(model.contains("\"usage\":{\"calls\":2,"), model);
        String md = ActivityPage.markdown(inv, ZoneId.of("UTC"));
        assertTrue(md.contains("**Tokens and cost** (from Claude Code's telemetry; the cost is estimated at API prices, on a Claude subscription the run counts toward your usage limits instead): "
                + "32k input (130 new, 30k read from cache, 1.5k written to cache) · 50 output · 2 model calls · about $0.02"), md);
        ActivityStore.Investigation none = new ActivityStore.Investigation("i2", "RECORDED", "c", "r", true, null, List.of(), 0,
                null, null, List.of(), null, null, null, null, null, null, null, null, null);
        assertFalse(ActivityPage.markdown(none, ZoneId.of("UTC")).contains("Tokens and cost"));
    }
}
