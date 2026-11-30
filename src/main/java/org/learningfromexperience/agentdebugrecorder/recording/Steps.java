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
    private static final Pattern QUOTED_NAME = Pattern.compile("\"([^\"]+)\"");
    private static final int MAX_TITLE_ARGUMENT = 40;
    /** Results longer than this are cut in the report (marked); the agent's variables fit easily. */
    static final int MAX_RESULT = 3000;
    private static final int TITLE_ARGUMENTS = 2;

    private Steps() {
    }

    /**
     * A frame as {@code package.Class.method:line}. In order of trust:
     * <ol>
     *   <li>{@code resolved}: {@code package.Class.method} read from the source at the paused line (the Java plugin's
     *       code model, see {@code debugger.FrameNamer}); the line is the debugger's, which is authoritative;</li>
     *   <li>the debugger's frame text, when it has the Java form {@code quote:24, OrderService (com.example)};</li>
     *   <li>the source file and line ({@code OrderService.unknown:24}), when neither is available.</li>
     * </ol>
     * Angle brackets are removed from method names ({@code <init>} becomes {@code init}) because the report separates
     * frames with {@code <}.
     *
     * @param line the 1-based line number
     */
    public static @NotNull String frame(@Nullable String resolved, @Nullable String presentation,
                                        @Nullable String fileName, int line) {
        if (resolved != null && !resolved.isBlank()) return resolved.replace("<", "").replace(">", "") + ":" + line;
        return frame(presentation, fileName, line);
    }

    /** {@link #frame(String, String, String, int)} without a resolved name. */
    public static @NotNull String frame(@Nullable String presentation, @Nullable String fileName, int line) {
        String parsed = parsedFrame(presentation);
        if (parsed != null) return parsed;
        String cls = fileName == null || fileName.isBlank() ? "Unknown" : withoutExtension(fileName);
        return cls + ".unknown:" + line;
    }

    /** The frame named by the debugger's frame text in the Java form, or null when the text has another form. */
    public static @Nullable String parsedFrame(@Nullable String presentation) {
        if (presentation == null) return null;
        Matcher m = JAVA_FRAME.matcher(presentation.strip());
        if (!m.matches()) return null;
        String pkg = m.group(4);
        String method = m.group(1).replace("<", "").replace(">", "");
        return (pkg == null || pkg.isBlank() ? "" : pkg + ".") + m.group(3) + "." + method + ":" + m.group(2);
    }

    /** {@code lambda$price$0} (the JVM's name for a lambda in {@code price}). */
    private static final Pattern LAMBDA = Pattern.compile("^lambda\\$(.+?)\\$\\d+$");

    /**
     * A frame from what the running JVM reported: {@code com.example.BatchPricingService} and {@code price} become
     * {@code com.example.BatchPricingService.price:12}. A lambda is shown as the method it is written in, an inner
     * class with {@code .} instead of {@code $}, a constructor as {@code init}.
     */
    public static @NotNull String jvmFrame(@NotNull String className, @NotNull String method, int line) {
        Matcher lambda = LAMBDA.matcher(method);
        String m = lambda.matches() ? lambda.group(1) : method;
        return className.replace('$', '.') + "." + m.replace("<", "").replace(">", "") + ":" + line;
    }

    /** The JVM's method name in words: {@code price}, "a lambda in price", "the constructor". */
    public static @NotNull String methodWords(@NotNull String method) {
        Matcher lambda = LAMBDA.matcher(method);
        if (lambda.matches()) return "a lambda in " + lambda.group(1);
        if (method.equals("<init>")) return "the constructor";
        if (method.equals("<clinit>")) return "the static initializer";
        return method;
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
        return pauseDetails(thread, frame, session, null);
    }

    /**
     * The detail lines of a pause; {@code frameText}, the debugger's own text for the top frame, goes into the
     * technical lines (it shows which frame format a new IntelliJ version uses).
     */
    public static @NotNull List<String> pauseDetails(@NotNull String thread, @NotNull String frame,
                                                     @NotNull String session, @Nullable String frameText) {
        return pauseDetails(thread, frame, null, session, frameText);
    }

    /**
     * The detail lines of a pause with {@code methodLine}, which says where the method name came from (the running
     * program, the source code, the frame text) or why it was not found.
     */
    public static @NotNull List<String> pauseDetails(@NotNull String thread, @NotNull String frame,
                                                     @Nullable String methodLine, @NotNull String session,
                                                     @Nullable String frameText) {
        List<String> details = new ArrayList<>(List.of("Thread: " + threadName(thread), "Frames: " + frame));
        if (methodLine != null) details.add(methodLine);
        details.addAll(List.of("Session: " + session, TECH, OBSERVED));
        if (frameText != null && !frameText.isBlank()) details.add("Frame text: " + cut(frameText, 200));
        return List.copyOf(details);
    }

    /**
     * The thread's name without the Java thread state: IntelliJ shows a thread stopped at a breakpoint as
     * {@code "main"@1 in group "main": RUNNING} (the JVM's state, not the debugger's), which read as if the program
     * were running. {@code main} is kept.
     */
    public static @NotNull String threadName(@Nullable String display) {
        if (display == null || display.isBlank()) return "";
        Matcher quoted = QUOTED_NAME.matcher(display.strip());
        if (quoted.lookingAt()) return quoted.group(1);
        String d = display.strip();
        int state = d.lastIndexOf(": ");
        return state > 0 ? d.substring(0, state) : d;
    }

    /** Detail lines of a step the debugger reported (session started, resumed, ended, breakpoint). */
    public static @NotNull List<String> observedDetails(@NotNull List<String> lines) {
        List<String> details = new ArrayList<>(lines);
        details.add(TECH);
        details.add(OBSERVED);
        return List.copyOf(details);
    }

    /**
     * The kind of step an IntelliJ MCP tool call is (tools seen in Test B, 30 Nov and 1 Dec 2026). The session control
     * tool is told apart by its {@code action}: resuming and stepping are {@code STEP}; waiting for a pause and
     * stopping are {@code OTHER}, because the pause and the end are recorded from the debugger itself. Reading
     * settings, files or the build is {@code OTHER}, never a launch. Unknown tools fall back to {@link #kind(String)}.
     */
    public static @NotNull StepKind kind(@NotNull String tool, @NotNull Map<String, Object> input) {
        String action = String.valueOf(input.getOrDefault("action", "")).toUpperCase(Locale.ROOT);
        return switch (tool) {
            case "xdebug_set_breakpoint", "xdebug_remove_breakpoint", "xdebug_list_breakpoints" -> StepKind.BREAKPOINT;
            case "xdebug_start_debugger_session" -> StepKind.LAUNCH;
            case "xdebug_control_session" -> action.startsWith("STEP") || action.equals("RESUME")
                    || action.startsWith("RUN_TO") || action.equals("FORCE_STEP_INTO") ? StepKind.STEP : StepKind.OTHER;
            case "xdebug_evaluate_expression", "xdebug_get_debugger_status", "xdebug_get_frames",
                 "xdebug_get_stack_frames", "xdebug_get_variables", "xdebug_get_frame_variables",
                 "xdebug_get_threads" -> StepKind.INSPECT;
            case "get_run_configurations", "build_project", "read_file", "search_text", "search_in_files_by_text",
                 "find_files_by_name_keyword", "get_file_text_by_path", "list_directory_tree", "get_project_modules",
                 "get_file_problems", "execute_run_configuration", "execute_tool" -> StepKind.OTHER;
            default -> tool.startsWith("xdebug_") ? kind(tool) : StepKind.OTHER;
        };
    }

    /** The kind of step a tool call is, from its name alone; unknown names are {@code OTHER}, never an error. */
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

    /**
     * One line saying what the call does, in plain words for the IntelliJ tools seen so far ("Set breakpoint
     * BatchPricingService.java:12 if ...", "Start debugging BatchDiscountApp", "Wait for the program to pause");
     * otherwise the tool and its first arguments. Computed from the arguments only, so the start and the end of a call
     * get the same title (the live view pairs them by title).
     */
    public static @NotNull String toolTitle(@NotNull ToolName name, @NotNull Map<String, Object> input) {
        String plain = plainTitle(name.tool(), input);
        return plain != null ? plain : rawTitle(name, input);
    }

    private static @Nullable String plainTitle(String tool, Map<String, Object> input) {
        String file = baseName(string(input.get("filePath"), string(input.get("file_path"), null)));
        String line = input.get("line") == null ? null : text(input.get("line"));
        String where = file == null ? null : line == null ? file : file + ":" + line;
        return switch (tool) {
            case "xdebug_set_breakpoint" -> {
                String condition = string(input.get("condition"), null);
                yield "Set breakpoint" + (where == null ? "" : " " + where)
                        + (condition == null || condition.isBlank() ? "" : " if " + cut(condition, 60));
            }
            case "xdebug_remove_breakpoint" -> "agent".equals(input.get("owner")) ? "Remove the agent's breakpoints"
                    : "Remove breakpoint" + (where == null ? "s" : " " + where);
            case "xdebug_list_breakpoints" -> "List breakpoints";
            case "xdebug_start_debugger_session" -> {
                String config = string(input.get("configurationName"), null);
                yield "Start debugging " + (config != null ? config : where != null ? where : "");
            }
            case "xdebug_control_session" -> switch (String.valueOf(input.getOrDefault("action", "")).toUpperCase(Locale.ROOT)) {
                case "WAIT_FOR_PAUSE" -> "Wait for the program to pause";
                case "RESUME" -> "Resume the program";
                case "STEP_OVER" -> "Step over";
                case "STEP_INTO" -> "Step into";
                case "FORCE_STEP_INTO" -> "Force step into";
                case "STEP_OUT" -> "Step out";
                case "PAUSE" -> "Pause the program";
                case "STOP" -> "Stop the debug session";
                case "" -> "Control the debug session";
                default -> "Debug session: " + String.valueOf(input.get("action")).toLowerCase(Locale.ROOT).replace('_', ' ');
            };
            case "xdebug_evaluate_expression" -> "Evaluate " + cut(string(input.get("expression"), ""), 60);
            case "xdebug_get_debugger_status" -> "Check the debugger status";
            case "get_run_configurations" -> "List run configurations";
            case "build_project" -> "Build the project";
            case "read_file", "get_file_text_by_path" -> where == null ? "Read a file" : "Read " + where;
            case "search_text", "search_in_files_by_text" -> "Search for " + cut(string(input.get("q"),
                    string(input.get("searchText"), "")), 40);
            default -> null;
        };
    }

    /** The tool and its first arguments, for example {@code xdebug_get_frames session=App, depth=5}. */
    static @NotNull String rawTitle(@NotNull ToolName name, @NotNull Map<String, Object> input) {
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
        return toolDetails(name, input, response, null, false, agent);
    }

    /**
     * The detail lines of a tool call, also for a failed one: {@code error} (what the agent's client reported) is
     * shown as "Error: ...", an interrupted call says so. A result that is a JSON object is shown one field per line,
     * with multi-line fields (the variables IntelliJ returns with a pause) kept as lines.
     */
    public static @NotNull List<String> toolDetails(@NotNull ToolName name, @NotNull Map<String, Object> input,
                                                    @Nullable Object response, @Nullable String error,
                                                    boolean interrupted, @NotNull String agent) {
        List<String> details = new ArrayList<>();
        if (interrupted) details.add("Interrupted by the user.");
        if (error != null && !error.isBlank()) details.add("Error: " + cut(error.strip(), 1000));
        if (!input.isEmpty()) {
            details.add("Arguments:");
            for (Map.Entry<String, Object> argument : input.entrySet())
                details.add("  " + argument.getKey() + ": " + Redaction.value(argument.getKey(), text(argument.getValue())));
        }
        if (response != null) details.addAll(resultLines(responseText(response)));
        details.add(TECH);
        details.add("Tool: " + name.tool());
        if (name.server() != null) details.add("Server: " + name.server());
        details.add("Agent: " + agent);
        details.add("Source: agent hook, reported by the agent");
        return List.copyOf(details);
    }

    /**
     * The result as reader lines: "Result: text" for plain text; for a JSON object, "Result:" and then one
     * "  key: value" line per field, multi-line values indented under their key. Cut at {@link #MAX_RESULT} characters.
     */
    static @NotNull List<String> resultLines(@NotNull String text) {
        String t = text.strip();
        List<String> lines = new ArrayList<>();
        Object parsed = t.startsWith("{") ? org.learningfromexperience.agentdebug.report.format.Json.parse(t) : null;
        if (parsed instanceof Map<?, ?> fields && !fields.isEmpty()) {
            lines.add("Result:");
            int used = 0;
            for (Map.Entry<?, ?> field : fields.entrySet()) {
                if (used > MAX_RESULT) {
                    lines.add("  ... (more fields not shown)");
                    break;
                }
                String value = field.getValue() instanceof String s ? s : json(field.getValue());
                String key = String.valueOf(field.getKey());
                if (value.contains("\n")) {
                    lines.add("  " + key + ":");
                    for (String part : value.strip().split("\n")) {
                        lines.add("    " + part);
                        used += part.length();
                    }
                } else {
                    String shown = Redaction.value(key, cut(value, 400));
                    lines.add("  " + key + ": " + shown);
                    used += shown.length();
                }
            }
            return lines;
        }
        lines.add("Result: " + (t.length() > MAX_RESULT ? t.substring(0, MAX_RESULT) + "... ("
                + (t.length() - MAX_RESULT) + " more characters)" : t));
        return lines;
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

    private static @Nullable String string(@Nullable Object value, @Nullable String fallback) {
        return value instanceof String s && !s.isBlank() ? s : fallback;
    }

    private static @Nullable String baseName(@Nullable String path) {
        if (path == null) return null;
        String p = path.replace('\\', '/');
        return p.substring(p.lastIndexOf('/') + 1);
    }

    private static String withoutExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
