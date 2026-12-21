package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-162: Claude Code's OpenTelemetry api_request events (OTLP/HTTP JSON) and their totals per investigation. */
class ModelUsageTest {

    private static String attr(String key, String value) {
        return "{\"key\":\"" + key + "\",\"value\":" + value + "}";
    }

    private static final String BODY = "{\"resourceLogs\":[{\"resource\":{\"attributes\":["
            + attr("service.name", "{\"stringValue\":\"claude-code\"}") + "," + attr("session.id", "{\"stringValue\":\"s1\"}")
            + "]},\"scopeLogs\":[{\"logRecords\":["
            + "{\"body\":{\"stringValue\":\"claude_code.api_request\"},\"attributes\":[" + attr("event.name", "{\"stringValue\":\"api_request\"}")
            + "," + attr("prompt.id", "{\"stringValue\":\"p1\"}") + "," + attr("request_id", "{\"stringValue\":\"r1\"}")
            + "," + attr("model", "{\"stringValue\":\"claude-opus-5-5\"}") + "," + attr("input_tokens", "{\"intValue\":\"120\"}")
            + "," + attr("output_tokens", "{\"intValue\":45}") + "," + attr("cache_read_tokens", "{\"intValue\":\"30000\"}")
            + "," + attr("cache_creation_tokens", "{\"intValue\":\"1500\"}") + "," + attr("cost_usd", "{\"doubleValue\":0.0213}") + "]},"
            + "{\"body\":{\"stringValue\":\"claude_code.tool_result\"},\"attributes\":[" + attr("event.name", "{\"stringValue\":\"tool_result\"}") + "]},"
            + "{\"attributes\":[" + attr("event.name", "{\"stringValue\":\"api_request\"}") + "," + attr("prompt.id", "{\"stringValue\":\"p2\"}")
            + "," + attr("request_id", "{\"stringValue\":\"r2\"}") + "," + attr("input_tokens", "{\"intValue\":\"10\"}")
            + "," + attr("output_tokens", "{\"intValue\":\"5\"}") + "," + attr("cost_usd", "{\"stringValue\":\"0.001\"}") + "]}"
            + "]}]}]}";

    @Test
    @DisplayName("MU-1: the api_request events of an OTLP logs body, the session from the resource, numbers as strings or numbers; other events skipped")
    void calls() {
        List<ModelUsage.Call> calls = ModelUsage.calls(BODY);
        assertEquals(2, calls.size());
        assertEquals(new ModelUsage.Call("s1", "p1", "r1", "claude-opus-5-5", 120, 45, 30000, 1500, 0.0213), calls.get(0));
        assertEquals(new ModelUsage.Call("s1", "p2", "r2", null, 10, 5, 0, 0, 0.001), calls.get(1));
        assertTrue(ModelUsage.calls("{\"resourceLogs\":[]}").isEmpty());
    }

    @Test
    @DisplayName("MU-2: totals and per prompt (the prompt's text, shortened), a call sent again counted once")
    void tally() {
        ModelUsage.Tally t = new ModelUsage.Tally();
        t.prompt("p1", "Why does   the order\nstay?");
        List<ModelUsage.Call> calls = ModelUsage.calls(BODY);
        assertTrue(t.add(calls.get(0)) && t.add(calls.get(1)));
        assertFalse(t.add(calls.get(0)), "an exporter may send a batch again");
        assertEquals(2, t.calls());
        assertEquals("{\"calls\":2,\"input\":130,\"output\":50,\"cacheRead\":30000,\"cacheWrite\":1500,\"costUsd\":0.0223,"
                + "\"models\":[\"claude-opus-5-5\"],\"prompts\":[{\"prompt\":\"Why does the order stay?\",\"calls\":1,\"input\":120,"
                + "\"output\":45,\"cacheRead\":30000,\"cacheWrite\":1500,\"costUsd\":0.0213},{\"prompt\":\"a prompt not seen by the recorder\","
                + "\"calls\":1,\"input\":10,\"output\":5,\"cacheRead\":0,\"cacheWrite\":0,\"costUsd\":0.0010}]}", t.json());
    }

    @Test
    @DisplayName("MU-3 (REC-225): a prompt whose id the telemetry does not use, or that came without an id, names the calls under the first id the recorder does not know")
    void promptIdsDiffer() {
        List<ModelUsage.Call> calls = ModelUsage.calls(BODY);
        ModelUsage.Tally t = new ModelUsage.Tally();
        t.prompt("hook-id", "Find why the failed checkout keeps the order");
        t.add(calls.get(0));
        assertTrue(t.json().contains("{\"prompt\":\"Find why the failed checkout keeps the order\",\"calls\":1"), t.json());
        assertFalse(t.json().contains("not seen by the recorder"), t.json());
        ModelUsage.Tally none = new ModelUsage.Tally();
        none.prompt(null, "Fix it");
        none.add(calls.get(0));
        none.add(calls.get(1));
        assertTrue(none.json().contains("{\"prompt\":\"Fix it\",\"calls\":1") && none.json().contains("a prompt not seen by the recorder"),
                "only the first unknown id takes the prompt: " + none.json());
    }
}
