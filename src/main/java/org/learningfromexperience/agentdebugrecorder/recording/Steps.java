package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.Redaction;
import org.learningfromexperience.agentdebug.report.ReportEvent;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns what the plugin observed into the step titles and detail lines of the shared report format, so the live view
 * and the HTML report ({@code activity-app.js} from the Eclipse project's {@code report} module) draw them exactly like
 * the Eclipse plugin's steps:
 * <ul>
 *   <li>a pause is a {@code STOP} step titled "Paused at Class.method:line" with {@code Thread:} and {@code Frames:}
 *       lines (frames as {@code package.Class.method:line}, separated by {@code <});</li>
 *   <li>a debug session start is a {@code LAUNCH} step whose title ends with ": name" (the report's title and file
 *       name come from it);</li>
 *   <li>the lines after {@link ReportEvent#TECHNICAL_DETAILS} are "Key: value" pairs; {@code Tool:} names the call.</li>
 * </ul>
 * Plain Java, no IntelliJ classes: unit-tested without an IDE.
 */
public final class Steps {

    public static final String TECH = ReportEvent.TECHNICAL_DETAILS;
    public static final String OBSERVED = "Source: IntelliJ IDEA debugger, observed by Agent Debug Recorder";

    /** IntelliJ's Java stack frame text: {@code quote:24, OrderService (com.example.orders)}; the package is optional. */
    private static final Pattern JAVA_FRAME =
            Pattern.compile("^([\\w$<>]+):(\\d+), ([\\w$]+)(?: \\(([\\w$.]+)\\))?.*$");
    private static final int MAX_TITLE_ARGUMENT = 40;
    private static final int TITLE_ARGUMENTS = 2;

    private Steps() {
    }

    /**
     * A frame as {@code package.Class.method:line}, from the debugger's frame text; when that text is not a Java
     * frame, from the source file and line ({@code OrderService.unknown:24}). Angle brackets are removed from method
     * names ({@code <init>} becomes {@code init}) because the report separates frames with {@code <}.
     *
     * @param line the 1-based line number
     */
    public static @NotNull String frame(@Nullable String presentation, @Nullable String fileName, int line) {
        if (presentation != null) {
            Matcher m = JAVA_FRAME.matcher(presentation.strip());
            if (m.matches()) {
                String pkg = m.group(4);
                String method = m.group(1).replace("<", "").replace(">", "");
                return (pkg == null || pkg.isBlank() ? "" : pkg + ".") + m.group(3) + "." + method + ":" + m.group(2);
            }
        }
        String cls = fileName == null || fileName.isBlank() ? "Unknown" : withoutExtension(fileName);
        return cls + ".unknown:" + line;
    }

    /** {@code com.example.OrderService.quote:24} becomes {@code OrderService.quote:24}. */
    public static @NotNull String shortWhere(@NotNull String frame) {
        int colon = frame.lastIndexOf(':');
        String head = colon < 0 ? frame : frame.substring(0, colon);
        int methodDot = head.lastIndexOf('.');
        int classDot = methodDot <= 0 ? -1 : head.lastIndexOf('.', methodDot - 1);
        return classDot < 0 ? frame : frame.substring(classDot + 1);
    }

    /** The detail lines of a pause, in the order the report reads them. */
    public static @NotNull List<String> pauseDetails(@NotNull String thread, @NotNull String frame,
                                                     @NotNull String session) {
        return List.of("Thread: " + thread, "Frames: " + frame, "Session: " + session, TECH, OBSERVED);
    }

    /** Detail lines of a step the debugger reported (session started, resumed, ended, breakpoint). */
    public static @NotNull List<String> observedDetails(@NotNull List<String> lines) {
        List<String> details = new ArrayList<>(lines);
        details.add(TECH);
        details.add(OBSERVED);
        return List.copyOf(details);
    }

    /** The kind of step a tool call is, from its name; unknown names are {@code OTHER}, never an error. */
    public static @NotNull StepKind kind(@NotNull String tool) {
        String t = tool.toLowerCase(Locale.ROOT);
        if (t.contains("breakpoint")) return StepKind.BREAKPOINT;
        if (t.contains("evaluate") || t.contains("variable") || t.contains("frame") || t.contains("stack")
                || t.contains("thread") || t.contains("value") || t.contains("inspect")) return StepKind.INSPECT;
        if (t.contains("step") || t.contains("resume") || t.contains("pause") || t.contains("continue")
                || t.contains("run_to")) return StepKind.STEP;
        if (t.contains("start") || t.contains("launch") || t.contains("run")) return StepKind.LAUNCH;
        return StepKind.OTHER;
    }

    /** One line: the tool and its first arguments, for example {@code xdebug_set_breakpoint file=Order.java, line=24}. */
    public static @NotNull String toolTitle(@NotNull ToolName name, @NotNull Map<String, Object> input) {
        StringBuilder title = new StringBuilder(name.tool());
        int shown = 0;
        for (Map.Entry<String, Object> argument : input.entrySet()) {
            if (shown == TITLE_ARGUMENTS) break;
            title.append(shown == 0 ? " " : ", ").append(argument.getKey()).append('=')
                    .append(cut(Redaction.value(argument.getKey(), text(argument.getValue())), MAX_TITLE_ARGUMENT));
            shown++;
        }
        return title.toString();
    }

    /** The detail lines of a tool call: arguments and result for the reader, then the technical lines. */
    public static @NotNull List<String> toolDetails(@NotNull ToolName name, @NotNull Map<String, Object> input,
                                                    @Nullable Object response, @NotNull String agent) {
        List<String> details = new ArrayList<>();
        if (!input.isEmpty()) {
            details.add("Arguments:");
            for (Map.Entry<String, Object> argument : input.entrySet())
                details.add("  " + argument.getKey() + ": " + Redaction.value(argument.getKey(), text(argument.getValue())));
        }
        if (response != null) details.add("Result: " + Redaction.shorten(responseText(response)));
        details.add(TECH);
        details.add("Tool: " + name.tool());
        if (name.server() != null) details.add("Server: " + name.server());
        details.add("Agent: " + agent);
        details.add("Source: agent hook, reported by the agent");
        return List.copyOf(details);
    }

    /** Whether the agent reported the tool result as an error ({@code isError} in an MCP result). */
    public static boolean failed(@Nullable Object response) {
        return response instanceof Map<?, ?> m
                && (Boolean.TRUE.equals(m.get("isError")) || Boolean.TRUE.equals(m.get("is_error")));
    }

    /** The readable text of an MCP result: the text blocks of its content, otherwise compact JSON. */
    public static @NotNull String responseText(@Nullable Object response) {
        if (response == null) return "";
        if (response instanceof String s) return s;
        if (response instanceof List<?> blocks) {
            StringBuilder text = new StringBuilder();
            for (Object block : blocks) {
                if (block instanceof Map<?, ?> m && m.get("text") instanceof String t) {
                    if (!text.isEmpty()) text.append('\n');
                    text.append(t);
                }
            }
            return text.isEmpty() ? json(response) : text.toString();
        }
        if (response instanceof Map<?, ?> m && m.get("content") instanceof List<?> content) return responseText(content);
        return json(response);
    }

    /** A value as one line of text: strings as they are, anything else as compact JSON. */
    public static @NotNull String text(@Nullable Object value) {
        return value instanceof String s ? s : json(value);
    }

    /** Compact JSON of a parsed value (maps, lists, strings, numbers, booleans, null). */
    public static @NotNull String json(@Nullable Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    private static void write(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String s) {
            quote(out, s);
        } else if (value instanceof Double d && d == Math.rint(d) && !d.isInfinite() && Math.abs(d) < 1e15) {
            out.append(d.longValue());
        } else if (value instanceof Number || value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Map<?, ?> m) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) out.append(',');
                first = false;
                quote(out, String.valueOf(e.getKey()));
                out.append(':');
                write(out, e.getValue());
            }
            out.append('}');
        } else if (value instanceof List<?> l) {
            out.append('[');
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) out.append(',');
                write(out, l.get(i));
            }
            out.append(']');
        } else {
            quote(out, String.valueOf(value));
        }
    }

    static void quote(StringBuilder out, String s) {
        out.append('"');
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
        out.append('"');
    }

    private static String cut(String text, int max) {
        String oneLine = text.replace('\n', ' ').replace('\r', ' ');
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max - 1) + "…";
    }

    private static String withoutExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
