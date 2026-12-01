package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.format.Json;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads Claude Code hook payloads (field names as documented for Claude Code hooks and seen in the Test B captures:
 * {@code hook_event_name}, {@code session_id}, {@code prompt_id}, {@code cwd}, {@code tool_name}, {@code tool_use_id},
 * {@code tool_input}, {@code tool_response}, {@code prompt}, {@code error}, {@code is_interrupt}, {@code duration_ms},
 * {@code last_assistant_message}, {@code effort.level}) and finds the project an event belongs to. Plain Java:
 * unit-tested without an IDE.
 */
public final class HookEvents {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    private HookEvents() {
    }

    /** Parses one payload; throws {@link RuntimeException} only when the text is not a JSON object at all. */
    public static @NotNull HookEvent parse(@NotNull String json) {
        Object parsed = Json.parse(json);
        if (!(parsed instanceof Map<?, ?>)) throw new IllegalArgumentException("Hook payload is not a JSON object");
        Map<String, Object> m = Json.obj(parsed);
        String event = string(m.get("hook_event_name"));
        Object duration = m.get("duration_ms");
        return new HookEvent(event == null ? "" : event, string(m.get("session_id")), string(m.get("prompt_id")),
                string(m.get("cwd")), string(m.get("tool_name")), string(m.get("tool_use_id")),
                Json.obj(m.get("tool_input")), m.get("tool_response"), string(m.get("prompt")), string(m.get("error")),
                Boolean.TRUE.equals(m.get("is_interrupt")),
                duration instanceof Number n && n.doubleValue() >= 0 ? n.longValue() : -1,
                string(m.get("last_assistant_message")), string(Json.obj(m.get("effort")).get("level")),
                string(m.get("reason")), text(m.get("error_details")), string(m.get("notification_type")),
                string(m.get("message")));
    }

    /**
     * The index of the project the agent works in: the one whose base folder contains {@code cwd} (the deepest one
     * when folders are nested); -1 when none does. An agent working in a folder that is not open in this IDE is never
     * routed to some other project (decision D2, 1 Dec 2026: before, the only open project took it). Folder names are
     * compared without regard to slash direction, and without regard to case on Windows only.
     */
    public static int projectIndex(@Nullable String cwd, @NotNull List<String> basePaths) {
        return projectIndex(cwd, basePaths, WINDOWS);
    }

    static int projectIndex(@Nullable String cwd, @NotNull List<String> basePaths, boolean ignoreCase) {
        int best = -1;
        int bestLength = -1;
        if (cwd != null && !cwd.isBlank()) {
            String folder = normal(cwd, ignoreCase);
            for (int i = 0; i < basePaths.size(); i++) {
                String base = basePaths.get(i) == null ? null : normal(basePaths.get(i), ignoreCase);
                if (base == null || base.isEmpty()) continue;
                boolean inside = folder.equals(base) || folder.startsWith(base + "/");
                if (inside && base.length() > bestLength) {
                    best = i;
                    bestLength = base.length();
                }
            }
        }
        return best;
    }

    private static String normal(String path, boolean ignoreCase) {
        String p = path.strip().replace('\\', '/');
        if (ignoreCase) p = p.toLowerCase(Locale.ROOT);
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    private static String string(Object value) {
        return value instanceof String s ? s : null;
    }

    /** A string as it is; anything else (an object of error details) as compact JSON-ish text; null when missing. */
    private static String text(Object value) {
        if (value == null) return null;
        return value instanceof String s ? s : String.valueOf(value);
    }
}
