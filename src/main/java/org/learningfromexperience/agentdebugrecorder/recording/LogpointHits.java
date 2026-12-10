package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The hits of logpoints (breakpoints that don't pause) during the open recording, as IntelliJ reports each one
 * ({@code XBreakpointListener.breakpointLogMessage}, REC-209): kept under the agent's call that was running when they
 * happened, or, with no call running, collected for a "Program" step of their own. Not thread-safe: used on the
 * recorder's thread only.
 *
 * <p>A logpoint inside a loop can fire thousands of times, so the first {@link #KEEP_PER_LOGPOINT} hits of each
 * logpoint are kept for the whole recording and the rest only counted (Ayan, 10 Dec 10:41).
 */
public final class LogpointHits {

    /** Hits kept per logpoint (its place) in one recording; the rest are counted. */
    public static final int KEEP_PER_LOGPOINT = 200;
    /** The reader's heading for the hits of a step; the report finds them by it. */
    public static final String HEADING = "Logpoint hits seen in IntelliJ IDEA";
    /** The technical field with every kept hit as JSON, for the report's Runtime sequence. */
    public static final String FIELD = "LogpointHits";
    /** The longest logged text kept per hit. */
    static final int MAX_TEXT = 300;

    private static final Pattern REACHED_AT = Pattern.compile("^Breakpoint reached at .*\\(([^()]+:\\d+)\\)\\s*$");

    /**
     * One hit: when (epoch milliseconds), where ({@code PricingService.java:34}), the class and method there (method
     * empty when the code model could not tell), the 1-based line, the text it printed, and whether the logpoint was
     * already set when the recording started (yours, not the agent's).
     */
    public record Hit(long at, @NotNull String place, @NotNull String cls, @NotNull String method, int line,
                      @NotNull String text, boolean yours) {
    }

    /** The hits of one step: kept ones in order, and per place how many more were only counted. */
    public static final class Batch {
        private final List<Hit> hits = new ArrayList<>();
        private final Map<String, Integer> notKept = new LinkedHashMap<>();

        public @NotNull List<Hit> hits() {
            return hits;
        }

        public @NotNull Map<String, Integer> notKept() {
            return notKept;
        }

        public boolean isEmpty() {
            return hits.isEmpty() && notKept.isEmpty();
        }

        public int total() {
            int n = hits.size();
            for (int c : notKept.values()) n += c;
            return n;
        }

        public long firstAt() {
            return hits.isEmpty() ? -1 : hits.get(0).at();
        }

        public long lastAt() {
            return hits.isEmpty() ? -1 : hits.get(hits.size() - 1).at();
        }
    }

    private final Map<String, Integer> seen = new HashMap<>();
    private final Map<String, Batch> byCall = new HashMap<>();
    private Batch loose = new Batch();

    /** Adds a hit to the call's batch ({@code call} = the running call's key) or, with no call, to the loose batch. */
    public void add(@Nullable String call, @NotNull Hit hit) {
        Batch batch = call == null ? loose : byCall.computeIfAbsent(call, k -> new Batch());
        int n = seen.merge(hit.place(), 1, Integer::sum);
        if (n <= KEEP_PER_LOGPOINT) batch.hits.add(hit);
        else batch.notKept.merge(hit.place(), 1, Integer::sum);
    }

    /** The call's batch, removed; null when no hit happened during it. */
    public @Nullable Batch takeCall(@NotNull String call) {
        Batch b = byCall.remove(call);
        return b == null || b.isEmpty() ? null : b;
    }

    /** The call's batch so far, kept (for the live view while the call runs); null when none yet. */
    public @Nullable Batch peekCall(@NotNull String call) {
        Batch b = byCall.get(call);
        return b == null || b.isEmpty() ? null : b;
    }

    /** The hits with no call running, removed; null when there are none. */
    public @Nullable Batch takeLoose() {
        if (loose.isEmpty()) return null;
        Batch b = loose;
        loose = new Batch();
        return b;
    }

    public boolean hasLoose() {
        return !loose.isEmpty();
    }

    /** Forgets everything: a new recording starts counting from zero. */
    public void clear() {
        seen.clear();
        byCall.clear();
        loose = new Batch();
    }

    /**
     * The text a logpoint printed, on one line, without IntelliJ's "Breakpoint reached at Class.method(File.java:31)"
     * line (the place is known from the logpoint itself), at most {@link #MAX_TEXT} characters.
     */
    public static @NotNull String text(@NotNull String message) {
        String[] parts = message.replace("\r\n", "\n").strip().split("\n", 2);
        Matcher at = REACHED_AT.matcher(parts[0]);
        String text = at.matches() ? (parts.length > 1 ? parts[1] : "Breakpoint reached") : message;
        text = text.replace('\n', ' ').replaceAll("\\s+", " ").strip();
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT - 1) + "…" : text;
    }

    /** The step title for hits with no agent call running (Ayan, 10 Dec 10:41: their own "Program" row). */
    public static @NotNull String looseTitle(@NotNull Batch batch) {
        int n = batch.total();
        return "Program: logpoints printed " + n + " line" + (n == 1 ? "" : "s");
    }

    /**
     * Adds the batch to a step's details: the hits for the reader, before the technical details ("Logpoint hits seen
     * in IntelliJ IDEA (18):", then one line per hit), and every kept hit as JSON among the technical details.
     */
    public static void addTo(@NotNull List<String> details, @NotNull Batch batch) {
        List<String> lines = new ArrayList<>();
        lines.add(HEADING + " (" + batch.total() + "):");
        for (Hit h : batch.hits()) lines.add("    " + h.place() + " · " + (h.yours() ? "(yours) " : "") + h.text());
        for (Map.Entry<String, Integer> e : batch.notKept().entrySet()) {
            lines.add("    " + e.getKey() + " · " + e.getValue() + " more hit" + (e.getValue() == 1 ? "" : "s")
                    + " not kept (the first " + KEEP_PER_LOGPOINT + " of each logpoint are kept)");
        }
        int tech = details.indexOf(Steps.TECH);
        if (tech < 0) {
            details.addAll(lines);
            details.add(Steps.TECH);
        } else {
            details.addAll(tech, lines);
        }
        details.add(FIELD + ": " + json(batch));
    }

    /** {@code {"hits":[{"t":…,"p":…,"c":…,"m":…,"l":…,"x":…,"y":true}],"notKept":{"PricingService.java:34":12}}} */
    static @NotNull String json(@NotNull Batch batch) {
        List<Object> hits = new ArrayList<>();
        for (Hit h : batch.hits()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("t", h.at());
            m.put("p", h.place());
            m.put("c", h.cls());
            m.put("m", h.method());
            m.put("l", h.line());
            m.put("x", h.text());
            if (h.yours()) m.put("y", true);
            hits.add(m);
        }
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("hits", hits);
        all.put("notKept", new LinkedHashMap<>(batch.notKept()));
        return Steps.json(all);
    }
}
