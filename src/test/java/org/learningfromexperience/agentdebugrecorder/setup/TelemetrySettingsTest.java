package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-162: Claude Code's telemetry entries in the user settings, added and taken out again, never over the user's own. */
class TelemetrySettingsTest {

    private static final String URL = "http://127.0.0.1:5555/agent-debug-recorder/otel/v1/logs";

    @Test
    @DisplayName("TS-1: on: the logs to this IDE as OTLP/HTTP JSON with the token header, metrics off, other settings kept; off: only ours out")
    void onAndOff() throws Exception {
        String before = "{\n  \"permissions\": {\"allow\": []}\n}";
        TelemetrySettings.Plan on = TelemetrySettings.turnOn(before, URL, "X-Agent-Debug-Recorder-Token", "TOK");
        assertNull(on.refused());
        String text = on.newText();
        assertTrue(text.contains("\"permissions\"") && text.contains("\"CLAUDE_CODE_ENABLE_TELEMETRY\": \"1\"")
                && text.contains("\"OTEL_LOGS_EXPORTER\": \"otlp\"") && text.contains("\"OTEL_EXPORTER_OTLP_LOGS_PROTOCOL\": \"http/json\"")
                && text.contains("\"OTEL_EXPORTER_OTLP_LOGS_ENDPOINT\": \"" + URL + "\"")
                && text.contains("\"OTEL_EXPORTER_OTLP_LOGS_HEADERS\": \"X-Agent-Debug-Recorder-Token=TOK\"")
                && text.contains("\"OTEL_METRICS_EXPORTER\": \"none\""), text);
        assertTrue(TelemetrySettings.isOn(text));
        // on again (another port): brought up to date
        String moved = TelemetrySettings.turnOn(text, URL.replace("5555", "6666"), "X-Agent-Debug-Recorder-Token", "TOK").newText();
        assertTrue(moved.contains("127.0.0.1:6666") && !moved.contains("127.0.0.1:5555"));
        String off = TelemetrySettings.turnOff(moved).newText();
        assertFalse(off.contains("OTEL") || off.contains("TELEMETRY"), off);
        assertTrue(off.contains("\"permissions\""));
        assertFalse(TelemetrySettings.isOn(off));
    }

    @Test
    @DisplayName("TS-2: telemetry the user set up elsewhere, or switched off, is left alone; off without ours changes nothing")
    void leavesTheirsAlone() throws Exception {
        assertTrue(TelemetrySettings.turnOn("{\"env\":{\"OTEL_EXPORTER_OTLP_ENDPOINT\":\"https://collector.example:4317\"}}", URL, "H", "T")
                .refused().contains("OTEL_EXPORTER_OTLP_ENDPOINT"));
        assertTrue(TelemetrySettings.turnOn("{\"env\":{\"CLAUDE_CODE_ENABLE_TELEMETRY\":\"0\"}}", URL, "H", "T").refused() != null);
        assertNull(TelemetrySettings.turnOff("{\"env\":{\"OTEL_METRICS_EXPORTER\":\"prometheus\"}}").newText());
        String on = TelemetrySettings.turnOn("{\"env\":{\"OTEL_METRICS_EXPORTER\":\"prometheus\"}}", URL, "H", "T").newText();
        assertTrue(on.contains("\"OTEL_METRICS_EXPORTER\": \"prometheus\""), "the user's metrics choice is kept");
        assertTrue(TelemetrySettings.turnOff(on).newText().contains("\"OTEL_METRICS_EXPORTER\": \"prometheus\""));
        assertEquals("{}", TelemetrySettings.turnOff(TelemetrySettings.turnOn(null, URL, "H", "T").newText()).newText().strip());
    }
}
