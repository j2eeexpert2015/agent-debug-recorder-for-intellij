package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.format.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * REC-162 (Ayan, 7 Dec 18:11, option A): the agent's model usage from Claude Code's official OpenTelemetry events.
 * Claude Code sends one {@code api_request} event per model call, with {@code session.id}, {@code prompt.id},
 * {@code model}, {@code input_tokens}, {@code output_tokens}, {@code cache_read_tokens}, {@code cache_creation_tokens}
 * and {@code cost_usd} (its own estimate), as OTLP logs; Set Up for tokens points them at this IDE as OTLP/HTTP JSON.
 * {@link #calls} reads such a request body; {@link Tally} adds the calls of one investigation up, per prompt. Plain
 * Java, so it is unit-tested.
 */
public final class ModelUsage {

    /** One model call. */
    public record Call(@Nullable String sessionId, @Nullable String promptId, @Nullable String requestId,
                       @Nullable String model, long input, long output, long cacheRead, long cacheWrite, double costUsd) {
    }

    private ModelUsage() {
    }

    /** The {@code api_request} events of an OTLP/HTTP JSON logs request ({@code resourceLogs}); others are skipped. */
    public static @NotNull List<Call> calls(@NotNull String body) {
        List<Call> out = new ArrayList<>();
        Map<String, Object> root = Json.obj(Json.parse(body));
        for (Object rl : Json.arr(root.get("resourceLogs"))) {
            Map<String, Object> resource = attributes(Json.obj(Json.obj(rl).get("resource")).get("attributes"));
            for (Object sl : Json.arr(Json.obj(rl).get("scopeLogs"))) {
                for (Object lr : Json.arr(Json.obj(sl).get("logRecords"))) {
                    Map<String, Object> record = Json.obj(lr);
                    Map<String, Object> a = new LinkedHashMap<>(resource);
                    a.putAll(attributes(record.get("attributes")));
                    String event = text(a.get("event.name"));
                    String bodyText = text(Json.obj(record.get("body")).get("stringValue"));
                    if (!"api_request".equals(event) && !"claude_code.api_request".equals(event)
                            && !"claude_code.api_request".equals(bodyText)) continue;
                    out.add(new Call(text(a.get("session.id")), text(a.get("prompt.id")), first(text(a.get("request_id")),
                            text(a.get("client_request_id"))), text(a.get("model")), whole(a.get("input_tokens")),
                            whole(a.get("output_tokens")), whole(a.get("cache_read_tokens")),
                            whole(a.get("cache_creation_tokens")), decimal(a.get("cost_usd"))));
                }
            }
        }
        return out;
    }

    /** OTLP attributes ({@code [{key, value: {stringValue | intValue | doubleValue | boolValue}}]}) as plain values. */
    private static Map<String, Object> attributes(Object list) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Object o : Json.arr(list)) {
            Map<String, Object> kv = Json.obj(o);
            String key = text(kv.get("key"));
            Map<String, Object> v = Json.obj(kv.get("value"));
            if (key == null || v.isEmpty()) continue;
            Object value = v.containsKey("stringValue") ? v.get("stringValue") : v.containsKey("intValue") ? v.get("intValue")
                    : v.containsKey("doubleValue") ? v.get("doubleValue") : v.get("boolValue");
            out.put(key, value);
        }
        return out;
    }

    private static @Nullable String text(@Nullable Object o) {
        return o == null ? null : o instanceof Double d && d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(o);
    }

    /** OTLP JSON writes 64-bit integers as strings; numbers and numeric strings are read alike. */
    private static long whole(@Nullable Object o) {
        if (o instanceof Double d) return d.longValue();
        if (o instanceof String s) {
            try {
                return (long) Double.parseDouble(s.strip());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static double decimal(@Nullable Object o) {
        if (o instanceof Double d) return d;
        if (o instanceof String s) {
            try {
                return Double.parseDouble(s.strip());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static @Nullable String first(@Nullable String a, @Nullable String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    /** The calls of one investigation, added up in total and per prompt (in the order the prompts were sent). */
    public static final class Tally {
        private static final int MAX_PROMPT = 80;
        private final Map<String, long[]> perPrompt = new LinkedHashMap<>();
        private final Map<String, double[]> costPerPrompt = new LinkedHashMap<>();
        private final Map<String, String> promptText = new LinkedHashMap<>();
        private final Set<String> seen = new LinkedHashSet<>();
        private final Set<String> models = new LinkedHashSet<>();
        private final long[] total = new long[5];   // calls, input, output, cache read, cache write
        private double cost;
        /**
         * REC-225 (0.5.11; run of 21 Dec: every call under "a prompt not seen by the recorder"): the text of the latest
         * prompt the hook gave whose id no call has used yet, or that came without an id. Claude Code's hook and its
         * telemetry may not give the same prompt id; the first call under an id the recorder does not know takes it.
         */
        private @Nullable String unclaimed;

        /** The user's prompt with this id (from Claude Code's UserPromptSubmit hook), for the per-prompt lines. */
        public void prompt(@Nullable String promptId, @Nullable String text) {
            if (text == null || text.isBlank()) return;
            String one = text.strip().replaceAll("\\s+", " ");
            unclaimed = one.length() <= MAX_PROMPT ? one : one.substring(0, MAX_PROMPT) + "...";
            if (promptId == null) return;
            promptText.putIfAbsent(promptId, unclaimed);
            perPrompt.putIfAbsent(promptId, new long[5]);
            costPerPrompt.putIfAbsent(promptId, new double[1]);
        }

        /** Adds a call once (an exporter may send a batch again); false when it was already counted. */
        public boolean add(@NotNull Call c) {
            if (c.requestId() != null && !seen.add(c.requestId())) return false;
            String key = c.promptId() == null ? "" : c.promptId();
            if (promptText.containsKey(key) && perPrompt.getOrDefault(key, new long[1])[0] == 0 && unclaimed != null
                    && unclaimed.equals(promptText.get(key))) unclaimed = null;   // the hook's id and the call's agree
            else if (!key.isEmpty() && !promptText.containsKey(key) && unclaimed != null) {
                promptText.put(key, unclaimed);
                unclaimed = null;
            }
            long[] p = perPrompt.computeIfAbsent(key, k -> new long[5]);
            long[] values = {1, c.input(), c.output(), c.cacheRead(), c.cacheWrite()};
            for (int i = 0; i < 5; i++) {
                p[i] += values[i];
                total[i] += values[i];
            }
            costPerPrompt.computeIfAbsent(key, k -> new double[1])[0] += c.costUsd();
            cost += c.costUsd();
            if (c.model() != null) models.add(c.model());
            return true;
        }

        public long calls() {
            return total[0];
        }

        /** As the report keeps it: {@code {"calls":..,"input":..,"output":..,"cacheRead":..,"cacheWrite":..,"costUsd":..,"models":[..],"prompts":[..]}}. */
        public @NotNull String json() {
            StringBuilder o = new StringBuilder("{");
            numbers(o, total, cost);
            o.append(",\"models\":[");
            int i = 0;
            for (String m : models) o.append(i++ == 0 ? "" : ",").append(quote(m));
            o.append("],\"prompts\":[");
            i = 0;
            for (Map.Entry<String, long[]> e : perPrompt.entrySet()) {
                if (e.getValue()[0] == 0) continue;
                o.append(i++ == 0 ? "" : ",").append("{\"prompt\":")
                        .append(quote(promptText.getOrDefault(e.getKey(), e.getKey().isEmpty() ? "" : "a prompt not seen by the recorder")))
                        .append(',');
                numbers(o, e.getValue(), costPerPrompt.get(e.getKey())[0]);
                o.append('}');
            }
            return o.append("]}").toString();
        }

        private static void numbers(StringBuilder o, long[] v, double cost) {
            o.append("\"calls\":").append(v[0]).append(",\"input\":").append(v[1]).append(",\"output\":").append(v[2])
                    .append(",\"cacheRead\":").append(v[3]).append(",\"cacheWrite\":").append(v[4])
                    .append(",\"costUsd\":").append(String.format(Locale.ROOT, "%.4f", cost));
        }

        private static String quote(String s) {
            StringBuilder q = new StringBuilder("\"");
            for (char c : s.toCharArray()) {
                if (c == '"' || c == '\\') q.append('\\').append(c);
                else if (c < 0x20) q.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                else q.append(c);
            }
            return q.append('"').toString();
        }
    }
}
