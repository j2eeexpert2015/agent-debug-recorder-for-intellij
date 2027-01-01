package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * REC-162 (Ayan, 7 Dec 18:11, option A): Claude Code's official OpenTelemetry settings that send its {@code api_request}
 * events (tokens and its cost estimate per model call) to this IDE. Claude Code reads the exporter variables only from
 * the environment, managed settings or the user settings {@code ~/.claude/settings.json} ({@code env}), not from a
 * project's settings, so they go into the user settings, on request only. Only the logs signal is sent; metrics are set
 * to {@code none} unless the user has chosen otherwise. Telemetry the user has already set up for another destination is
 * never changed. A marker variable says that the recorder wrote the entries, so turning it off takes out only those.
 * Plain Java (the file is read and written by {@link SettingsFile}), so it is unit-tested.
 */
public final class TelemetrySettings {

    /** Marks the entries as the recorder's own. */
    static final String MARKER = "AGENT_DEBUG_RECORDER_TELEMETRY";
    static final String ENABLE = "CLAUDE_CODE_ENABLE_TELEMETRY";
    static final String LOGS_EXPORTER = "OTEL_LOGS_EXPORTER";
    static final String LOGS_PROTOCOL = "OTEL_EXPORTER_OTLP_LOGS_PROTOCOL";
    static final String LOGS_ENDPOINT = "OTEL_EXPORTER_OTLP_LOGS_ENDPOINT";
    static final String LOGS_HEADERS = "OTEL_EXPORTER_OTLP_LOGS_HEADERS";
    static final String LOGS_INTERVAL = "OTEL_LOGS_EXPORT_INTERVAL";
    static final String METRICS_EXPORTER = "OTEL_METRICS_EXPORTER";
    /** Telemetry variables that, set by the user to something else, mean telemetry is already in use elsewhere. */
    private static final List<String> THEIRS = List.of(LOGS_EXPORTER, LOGS_PROTOCOL, LOGS_ENDPOINT, LOGS_HEADERS,
            "OTEL_EXPORTER_OTLP_ENDPOINT", "OTEL_EXPORTER_OTLP_PROTOCOL", "OTEL_EXPORTER_OTLP_HEADERS");

    /**
     * The user settings as Set Up finds them (REC-163): whether tokens and cost are on, or why they can't be turned on
     * ({@code unavailable}: the user's own telemetry, or a file that can't be read).
     */
    public record State(@NotNull Path file, @Nullable SettingsFile.Snapshot snapshot, boolean on, @Nullable String unavailable) {

        /**
         * REC-304: whether Set Up's box starts ticked: only when the user has turned tokens and cost on before. It changes
         * the user's settings for all projects, so it is never chosen for them (Marketplace guideline 2.2: explicit permission).
         */
        public boolean ticked() {
            return unavailable == null && on;
        }
    }

    /** Reads the user settings for Set Up; never throws. */
    public static @NotNull State read() {
        Path file = userSettings();
        try {
            SettingsFile.Snapshot snapshot = SettingsFile.read(file);
            boolean on = isOn(snapshot.text());
            String refused = on ? null : turnOn(snapshot.text(), "u", "h", "t").refused();
            return new State(file, snapshot, on, refused);
        } catch (StrictJson.Problem | java.io.IOException e) {
            return new State(file, null, false, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    /** What Set Up does with the box ticked ({@code wanted}) or not: a line for Exact changes, "" for nothing. */
    public static @NotNull String change(@NotNull State state, boolean wanted) {
        if (state.unavailable() != null) return "";
        if (wanted) return state.on() ? "Tokens and cost (user settings): already on; brought up to date"
                : "Tokens and cost (user settings " + state.file() + "): turn on Claude Code's telemetry, sent only to this IntelliJ IDEA";
        return state.on() ? "Tokens and cost (user settings " + state.file() + "): turn off; only the recorder's entries are taken out" : "";
    }

    /** Applies the choice: on, brought up to date, or off. Returns null, or why the file was not changed. */
    public static @Nullable String apply(@NotNull State state, boolean wanted, @NotNull String url, @NotNull String header,
                                         @NotNull String token) {
        if (state.unavailable() != null || state.snapshot() == null || (!wanted && !state.on())) return null;
        try {
            Plan plan = wanted ? turnOn(state.snapshot().text(), url, header, token) : turnOff(state.snapshot().text());
            if (plan.refused() != null) return plan.refused();
            if (plan.newText() != null) SettingsFile.replace(state.snapshot(), plan.newText());
            return null;
        } catch (StrictJson.Problem | java.io.IOException e) {
            return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
    }

    /** What to do: the new file text, or why nothing is changed. */
    public record Plan(@Nullable String newText, @Nullable String refused, boolean on) {
    }

    private TelemetrySettings() {
    }

    /** The user settings file Claude Code reads: {@code $CLAUDE_CONFIG_DIR/settings.json}, else {@code ~/.claude/settings.json}. */
    public static @NotNull Path userSettings() {
        String dir = System.getenv("CLAUDE_CONFIG_DIR");
        Path base = dir != null && !dir.isBlank() ? Path.of(dir) : Path.of(System.getProperty("user.home"), ".claude");
        return base.resolve("settings.json");
    }

    /** Whether the user settings text has the recorder's telemetry entries. */
    public static boolean isOn(@Nullable String text) throws StrictJson.Problem {
        Map<String, Object> env = env(root(text), false);
        return env != null && "1".equals(env.get(MARKER));
    }

    /** Turns the recorder's telemetry on: the entries for {@code url} with the hook token, added or brought up to date. */
    public static @NotNull Plan turnOn(@Nullable String text, @NotNull String url, @NotNull String headerName,
                                       @NotNull String token) throws StrictJson.Problem {
        Map<String, Object> root = root(text);
        Map<String, Object> env = env(root, true);
        boolean ours = "1".equals(env.get(MARKER));
        if (!ours) {
            for (String key : THEIRS) {
                Object value = env.get(key);
                if (value != null && !value.toString().isBlank())
                    return new Plan(null, "Claude Code's telemetry is already set up in your user settings (" + key
                            + "); the recorder leaves it as it is.", false);
            }
            if (env.containsKey(ENABLE) && !"1".equals(String.valueOf(env.get(ENABLE))))
                return new Plan(null, "Your user settings switch Claude Code's telemetry off (" + ENABLE
                        + "); the recorder leaves that as it is.", false);
        }
        env.put(MARKER, "1");
        env.put(ENABLE, "1");
        env.put(LOGS_EXPORTER, "otlp");
        env.put(LOGS_PROTOCOL, "http/json");
        env.put(LOGS_ENDPOINT, url);
        env.put(LOGS_HEADERS, headerName + "=" + token);
        env.put(LOGS_INTERVAL, "1000");
        env.putIfAbsent(METRICS_EXPORTER, "none");
        return new Plan(StrictJson.write(root), null, true);
    }

    /** Takes the recorder's entries out again; entries the user had before stay. Nothing to do: {@code newText} null. */
    public static @NotNull Plan turnOff(@Nullable String text) throws StrictJson.Problem {
        Map<String, Object> root = root(text);
        Map<String, Object> env = env(root, false);
        if (env == null || !"1".equals(env.get(MARKER))) return new Plan(null, null, false);
        env.remove(MARKER);
        for (String key : List.of(ENABLE, LOGS_EXPORTER, LOGS_PROTOCOL, LOGS_ENDPOINT, LOGS_HEADERS, LOGS_INTERVAL))
            env.remove(key);
        if ("none".equals(env.get(METRICS_EXPORTER))) env.remove(METRICS_EXPORTER);
        if (env.isEmpty()) root.remove("env");
        return new Plan(StrictJson.write(root), null, false);
    }

    private static Map<String, Object> root(@Nullable String text) throws StrictJson.Problem {
        if (text == null || text.isBlank()) return new LinkedHashMap<>();
        Map<String, Object> root = StrictJson.asObject(StrictJson.parse(text));
        if (root == null) throw new StrictJson.Problem("The user settings file is not a JSON object");
        return root;
    }

    private static @Nullable Map<String, Object> env(Map<String, Object> root, boolean create) throws StrictJson.Problem {
        Object env = root.get("env");
        if (env == null) {
            if (!create) return null;
            Map<String, Object> made = new LinkedHashMap<>();
            root.put("env", made);
            return made;
        }
        Map<String, Object> map = StrictJson.asObject(env);
        if (map == null) throw new StrictJson.Problem("\"env\" in the user settings is not a JSON object");
        return map;
    }
}
