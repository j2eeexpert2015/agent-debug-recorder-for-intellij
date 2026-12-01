package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.format.Json;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cleans a raw Claude Code hook payload before it is kept in {@code debug-reports/capture} (REC-19). The capture is
 * for diagnosis and may be shared with the team, so it keeps what the recorder reads (event, tool, input, response,
 * error) and drops what only says where things live on this computer: the transcript and scratchpad paths, the
 * background tasks and the session crons. The user's home folder is written as {@code ~} everywhere.
 *
 * <p>A body that is not valid JSON is kept as a JSON string with the home folder replaced, so nothing is lost.
 *
 * @author Ayan Dutta
 */
public final class CaptureRedaction {

    /** Top-level fields that are dropped from the capture. */
    static final Set<String> DROPPED = Set.of("transcript_path", "scratchpad_dir", "background_tasks", "session_crons");

    private CaptureRedaction() {
    }

    /** The payload as one line of JSON, cleaned, with this computer's home folder. */
    public static @NotNull String redact(@NotNull String body) {
        return redact(body, System.getProperty("user.home", ""));
    }

    /** The payload as one line of JSON, cleaned; {@code home} is replaced with {@code ~}. */
    static @NotNull String redact(@NotNull String body, @NotNull String home) {
        Object parsed = Json.parse(body);
        if (parsed == null) return quote(home(body.replace('\r', ' ').replace('\n', ' '), home));
        if (parsed instanceof Map<?, ?> map) {
            Map<String, Object> kept = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!DROPPED.contains(String.valueOf(e.getKey()))) kept.put(String.valueOf(e.getKey()), e.getValue());
            }
            parsed = kept;
        }
        StringBuilder out = new StringBuilder();
        write(parsed, home, out);
        return out.toString();
    }

    private static void write(Object v, String home, StringBuilder out) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!first) out.append(',');
                first = false;
                out.append(quote(String.valueOf(e.getKey()))).append(':');
                write(e.getValue(), home, out);
            }
            out.append('}');
        } else if (v instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(',');
                write(list.get(i), home, out);
            }
            out.append(']');
        } else if (v instanceof Double || v instanceof Boolean) {
            out.append(Json.str(v));
        } else {
            out.append(quote(home(v.toString(), home)));
        }
    }

    /** Replaces the home folder, written with either slash and in any letter case on Windows, with {@code ~}. */
    static @NotNull String home(@NotNull String text, @NotNull String home) {
        if (home.length() < 2) return text;
        String result = text;
        for (String form : List.of(home, home.replace('\\', '/'), home.replace('/', '\\'))) {
            result = replaceIgnoreCase(result, form);
        }
        return result;
    }

    private static String replaceIgnoreCase(String text, String form) {
        String lower = text.toLowerCase(Locale.ROOT);
        String needle = form.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        int from = 0;
        int at;
        while ((at = lower.indexOf(needle, from)) >= 0) {
            out.append(text, from, at).append('~');
            from = at + needle.length();
        }
        return out.append(text.substring(from)).toString();
    }

    private static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }
}
