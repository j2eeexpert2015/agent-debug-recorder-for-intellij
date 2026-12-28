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
import java.util.Set;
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
    /**
     * REC-150 (D11, Ayan 7 Dec 15:54): Claude Code's editing tools. Their texts are kept uncut up to these limits, so the
     * report can show whole lines and one net change per file; the rest of a call stays within the live view's event
     * limit ({@code ActivityStore.MAX_EVENT_CHARS}).
     */
    static final Set<String> EDIT_TOOLS = Set.of("Edit", "MultiEdit", "Write");
    /** An edit's own text ({@code old_string}, {@code new_string}, {@code content}, {@code edits}). */
    static final int MAX_EDIT_TEXT = 20_000;
    /**
     * REC-229 (0.5.13): a shell command is kept to this length, not cut at 300 like other arguments: the end of a
     * command can say what it does (21 Dec: the fixed file copied back after a test run without the fix).
     */
    static final int MAX_COMMAND = 2_000;
    /** The whole file before an edit, as Claude Code returns it ({@code originalFile}). */
    // with two texts of 20 000, escaped and Base64-encoded, still under the live view's event limit
    static final int MAX_ORIGINAL_FILE = 30_000;
    private static final Set<String> EDIT_TEXT_KEYS = Set.of("old_string", "new_string", "content", "edits");
    /** Result fields of an editing tool that repeat the arguments or are not used; left out to keep the step small. */
    private static final Set<String> EDIT_RESULT_KEPT = Set.of("filePath", "type", "originalFile");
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
        return javaName(className) + "." + m.replace("<", "").replace(">", "") + ":" + line;
    }

    /**
     * A JVM class name as written in Java: an inner class {@code Outer$Inner} becomes {@code Outer.Inner}. Names the
     * compiler or a framework generated keep their {@code $}: {@code $Proxy122}, {@code AuditService$$SpringCGLIB$$0},
     * {@code TransactionInterceptor$$Lambda/0x...}.
     */
    public static @NotNull String javaName(@NotNull String className) {
        if (className.contains("$$") || className.contains(".$") || className.startsWith("$")) return className;
        return className.replace('$', '.');
    }

    /** Packages of the JDK and of common frameworks; their frames are folded in a pause's call stack. */
    private static final List<String> FRAMEWORK_PACKAGES = List.of("java.", "javax.", "jdk.", "sun.", "com.sun.",
            "jakarta.", "org.springframework.", "org.apache.", "org.hibernate.", "org.eclipse.jetty.", "io.netty.",
            "io.micrometer.", "reactor.", "kotlin.", "kotlinx.", "org.junit.", "com.zaxxer.", "org.glassfish.",
            "io.undertow.", "com.fasterxml.");

    /**
     * Whether a frame belongs to the JDK or a framework rather than to the program: by package, or a class the
     * framework generated (a proxy, a lambda form: {@code $$} or {@code $Proxy} in its name).
     */
    public static boolean framework(@NotNull String className) {
        if (className.contains("$$") || className.contains("$Proxy")) return true;
        for (String p : FRAMEWORK_PACKAGES) if (className.startsWith(p)) return true;
        return false;
    }

    /**
     * The call stack for the "Frames:" line, top first: the program's own frames, with the JDK and framework frames
     * between them left out and counted at the end. The top frame is always kept (the pause may be in a library).
     * At most {@code max} frames are listed.
     *
     * @param classNames the JVM class name of each frame read, top first
     * @param formatted  the same frames as {@link #jvmFrame} wrote them
     * @param total      how many frames the thread has (may be more than were read)
     */
    public static @NotNull List<String> foldFrames(@NotNull List<String> classNames, @NotNull List<String> formatted,
                                                   int total, int max) {
        List<String> out = new ArrayList<>();
        int hidden = 0;
        int more = Math.max(0, total - formatted.size());
        for (int i = 0; i < formatted.size(); i++) {
            if (i > 0 && framework(classNames.get(i))) hidden++;
            else if (out.size() < max) out.add(formatted.get(i));
            else more++;
        }
        if (hidden > 0) out.add("(" + hidden + " JDK and framework frame" + (hidden == 1 ? "" : "s") + " not shown)");
        if (more > 0) out.add("(" + more + " more)");
        return out;
    }

    /**
     * The conclusion of an investigation with several agent turns: every reply in the order the agent gave it, each
     * under what it answered ("After your request:", "After your follow-up \u201cdone\u201d:"), so a short last
     * reply ("I stopped the session") never replaces the analysis and nothing is picked or left out. A single reply
     * stands alone, without a heading.
     *
     * @param turns per finished turn: what it answered in words (null for the request), and the agent's reply
     */
    public static @Nullable String conclusion(@NotNull List<String[]> turns) {
        List<String[]> said = turns.stream().filter(t -> t[1] != null && !t[1].isBlank()).toList();
        if (said.isEmpty()) return null;
        if (said.size() == 1) return said.get(0)[1].strip();
        StringBuilder out = new StringBuilder();
        for (String[] turn : said) {
            if (!out.isEmpty()) out.append("\n\n");
            out.append("**After ").append(turn[0] == null ? "your request" : turn[0]).append(":**\n\n")
                    .append(turn[1].strip());
        }
        return out.toString();
    }

    /**
     * Claude Code's own message when a background task (a shell command it left running) ends: it arrives as a
     * prompt, {@code <task-notification>...<status>completed</status><summary>...</summary>}, but nobody typed it.
     * Returns a line saying so, or null when the prompt is an ordinary one.
     */
    public static @Nullable String backgroundTask(@Nullable String prompt) {
        if (prompt == null || !prompt.strip().startsWith("<task-notification>")) return null;
        String status = tag(prompt, "status");
        String summary = tag(prompt, "summary");
        return "Background task " + (status == null ? "finished" : status)
                + (summary == null ? "" : ": " + cut(summary.strip(), 200));
    }

    /**
     * REC-132: the ID of the background task Claude Code's task notification says has ended: the {@code <task-id>}
     * when it carries one, "" when it ended without one; null when the prompt is not a task notification or the task
     * goes on (a Monitor's event line: status "running", or a summary that names an event, not the end).
     */
    public static @Nullable String endedTaskId(@Nullable String prompt) {
        if (prompt == null || !prompt.strip().startsWith("<task-notification>")) return null;
        String status = tag(prompt, "status");
        String summary = tag(prompt, "summary");
        String s = status == null ? "" : status.strip().toLowerCase(Locale.ROOT);
        String w = summary == null ? "" : summary.toLowerCase(Locale.ROOT);
        boolean ended = !s.isEmpty() ? !s.equals("running") && !s.equals("event")
                : !w.contains("event") || w.contains("ended") || w.contains("completed") || w.contains("exited");
        if (!ended) return null;
        String id = tag(prompt, "task-id");
        return id == null ? "" : id.strip();
    }

    /**
     * REC-132: the task ID of a call that left something running in the background (Claude Code's {@code Monitor}, or a
     * shell command with {@code run_in_background}), from its result ({@code taskId}, {@code backgroundTaskId},
     * {@code shellId}); the tool's name when the result names none; null for any other call.
     */
    public static @Nullable String backgroundTaskId(@NotNull String tool, @NotNull Map<String, Object> input,
                                                    @Nullable Object response) {
        boolean background = "Monitor".equals(tool) || "true".equalsIgnoreCase(String.valueOf(input.get("run_in_background")));
        if (!background) return null;
        if (response != null) {
            String text = responseText(response).strip();
            Object parsed = text.startsWith("{") ? org.learningfromexperience.agentdebug.report.format.Json.parse(text) : null;
            if (parsed instanceof Map<?, ?> fields)
                for (String key : List.of("taskId", "backgroundTaskId", "task_id", "shellId", "bash_id")) {
                    Object id = fields.get(key);
                    if (id != null && !String.valueOf(id).isBlank()) return String.valueOf(id).strip();
                }
        }
        return tool;
    }

    /** REC-134: "Waiting for your permission: ..." on one line, cut as a message title. */
    public static @NotNull String permissionTitle(@NotNull String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        if (line.length() > MESSAGE_TITLE_CHARS) line = line.substring(0, MESSAGE_TITLE_CHARS) + "\u2026";
        return PERMISSION_TITLE + ": " + line;
    }

    private static @Nullable String tag(String text, String name) {
        int a = text.indexOf("<" + name + ">");
        int b = text.indexOf("</" + name + ">");
        return a < 0 || b < a ? null : text.substring(a + name.length() + 2, b);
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
        return pauseDetails(thread, List.of(frame), List.of(), methodLine, session, frameText);
    }

    /**
     * The detail lines of a pause with the call stack (top first; the page reads them from the "Frames:" line, joined
     * by {@code <}) and the variables of the top frame as a table the page shows ("Variable  Type  Value").
     */
    public static @NotNull List<String> pauseDetails(@NotNull String thread, @NotNull List<String> frames,
                                                     @NotNull List<String[]> variables, @Nullable String methodLine,
                                                     @NotNull String session, @Nullable String frameText) {
        List<String> details = new ArrayList<>(List.of("Thread: " + threadName(thread), "Frames: " + String.join(" < ", frames)));
        if (methodLine != null) details.add(methodLine);
        details.addAll(variableTable(variables));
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

    /** Variables as the page's table: a header, then one row per variable, columns aligned with two spaces at least. */
    static @NotNull List<String> variableTable(@NotNull List<String[]> rows) {
        if (rows.isEmpty()) return List.of();
        int name = "Variable".length(), type = "Type".length();
        for (String[] r : rows) {
            name = Math.max(name, r[0].length());
            type = Math.max(type, r[1].isEmpty() ? 1 : r[1].length());
        }
        List<String> out = new ArrayList<>();
        out.add(pad("Variable", name) + "  " + pad("Type", type) + "  Value");
        for (String[] r : rows) out.add(pad(r[0], name) + "  " + pad(r[1].isEmpty() ? "-" : r[1], type) + "  " + r[2]);
        return out;
    }

    private static String pad(String text, int width) {
        return text + " ".repeat(Math.max(0, width - text.length()));
    }

    /** Detail lines of a step the debugger reported (session started, resumed, ended, breakpoint). */
    /**
     * The client whose hooks the recorder receives; the only one so far. The recording never names the agent bare: it
     * says "agent (Claude)", so another agent later reads "agent (its name)" (Ayan, 2 Dec 2026).
     */
    public static final String HOOK_CLIENT = "Claude Code";
    /** "agent (Claude)": the agent as the recording names it in a sentence. */
    public static final String AGENT = "agent (" + agentName(HOOK_CLIENT) + ")";
    /** "Agent (Claude)": the same at the start of a title or sentence. */
    public static final String AGENT_TITLE = "Agent (" + agentName(HOOK_CLIENT) + ")";

    /** The agent's short name from its client: "Claude Code" -> "Claude"; any other client as it is named. */
    public static @NotNull String agentName(@org.jetbrains.annotations.Nullable String client) {
        String name = client == null || client.isBlank() ? "unknown" : client.strip();
        return name.equals("Claude Code") || name.startsWith("Claude Code ") ? "Claude" : name;
    }

    /**
     * The conversation between you and Claude (Ayan, 1 Dec 2026): each message is a step whose technical part has a
     * {@code Message:} line saying which one it is; the page draws these as messages (Claude's in red, yours in blue),
     * apart from the tool calls and the debugger's events.
     */
    public static final String MESSAGE_PROMPT = "your prompt";
    public static final String MESSAGE_REPLY = "your reply";
    public static final String MESSAGE_ANSWER = "answer, waiting for you";
    public static final String MESSAGE_PERMISSION = "asks for your permission";
    /**
     * REC-132: the agent ended its turn while a background task it waits for (a Monitor, a subagent) was still going:
     * an update, not its answer (a shell command left running does not count since REC-207: see answerLeftRunning). The debugging time does not end here and the time after it is not
     * "Waiting for you".
     */
    public static final String MESSAGE_INTERIM = "update, its background task is still running";

    /**
     * REC-207: the agent's answer while a shell command it started in the background ({@code run_in_background}) still
     * runs, a server it started and did not stop: its answer, not an update (only a Monitor or another background task
     * the agent waits for makes it an update). "answer, waiting for you; 1 background command still running".
     */
    public static @NotNull String answerLeftRunning(int commands) {
        return MESSAGE_ANSWER + "; " + leftRunningWords(commands);
    }

    /** REC-207: "1 background command still running", "2 background commands still running". */
    public static @NotNull String leftRunningWords(int commands) {
        return commands + " background command" + (commands == 1 ? "" : "s") + " still running";
    }

    /** REC-207: technical field of the answered step with the commands left running, as JSON for the report. */
    public static final String LEFT_RUNNING = "LeftRunning";

    private static final Pattern PORT = Pattern.compile(
            "(?i)\\bport\\s*[=:]?\\s*(\\d{2,5})\\b|server\\.port=(\\d{2,5})\\b|--port[= ](\\d{2,5})\\b");

    /**
     * REC-207: the port a background command says it uses, from its description or command ("on port 8081",
     * {@code --server.port=8081}, {@code --port 3000}); null when neither names one. Only what the agent wrote, nothing
     * guessed from the program.
     */
    public static @Nullable String portNamed(@Nullable String description, @Nullable String command) {
        for (String text : new String[] {description, command}) {
            if (text == null) continue;
            Matcher m = PORT.matcher(text);
            if (m.find()) for (int g = 1; g <= m.groupCount(); g++) if (m.group(g) != null) return m.group(g);
        }
        return null;
    }
    private static final Pattern STOP_COMMAND = Pattern.compile("(^|[\\s;&|({])(taskkill|Stop-Process|pkill|kill(?!\\s+-0)|fuser\\s+-k)\\s");
    private static final Pattern STILL_THERE = Pattern.compile("(?i)\\bstill\\s+(listening|running|in use|busy|up)\\b|\\bdenied\\b");
    private static final Pattern PKILL = Pattern.compile("(^|[\\s;&|({])pkill\\s+(?:-\\w+\\s+)*(?:\"([^\"]+)\"|'([^']+)'|([^\\s;&|)}]+))");

    /**
     * REC-285: whether a shell command that succeeded stopped a command the agent had left running in the background:
     * it stops a process ({@code taskkill}, {@code Stop-Process}, {@code kill}, ...), it or its description names the
     * port that command keeps, or its {@code pkill} pattern is in that command, and its output does not say that the
     * program is still there. Only text the recording already has; nothing is asked of the system.
     */
    static boolean stopsBackground(@NotNull String command, @NotNull String description, @NotNull String output,
                                   @NotNull String backgroundCommand, @Nullable String port) {
        if (!STOP_COMMAND.matcher(command).find() || STILL_THERE.matcher(output).find()) return false;
        if (port != null && Pattern.compile("(?<!\\d)" + port + "(?!\\d)").matcher(command + "\n" + description).find()) return true;
        Matcher m = PKILL.matcher(command);
        while (m.find()) {
            String what = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            if (what.length() > 3 && backgroundCommand.contains(what)) return true;
        }
        return false;
    }

    /** REC-134: the title of the agent's permission request, so it reads as a wait for you, not as the agent's words. */
    public static final String PERMISSION_TITLE = "Waiting for your permission";
    /** REC-134: technical line with the measured wait for your permission inside a tool call, in milliseconds. */
    public static final String PERMISSION_WAIT = "PermissionWaitMs: ";
    /** REC-111: technical line on a command that changed files, so the report shows it as a code change. */
    public static final String CHANGED_CODE = "Changed: ";
    public static final String MESSAGE_FAILED = "turn failed";
    static final String MESSAGE_SOURCE = "Source: agent hook, sent by the " + AGENT;
    /** The last step of an investigation that is known to be over: "Investigation ended (SessionEnd - clear)" when
     * Claude Code ended it, "Recording stopped (from recorder - Stop Recording)" when you did (v0.3-40). The page shows
     * FINISHED or ENDED only after it, "agent answered" before (Ayan, 1 Dec 22:57 and 23:30). Older reports say
     * "Investigation ended (from recorder - End Investigation)" or "(... Mark as Finished)". */
    public static final String ENDED_TITLE = "Investigation ended (";
    public static final String STOPPED_TITLE = "Recording stopped (";
    /** Why the recording stopped when you clicked Stop Recording (End Investigation until v0.3-40, Ayan 3 Dec 15:35). */
    public static final String STOP_RECORDING = "from recorder - Stop Recording";
    /** Why the recording stopped when you turned recording off for the project (REC-95, v0.3-40). */
    public static final String RECORDING_OFF = "from recorder - recording turned off";
    /** The start of every reason the recorder itself gives ("from recorder - Stop Recording"). */
    public static final String FROM_RECORDER = "from recorder";

    /**
     * "Investigation ended (SessionEnd - clear)": the reason exactly as Claude Code sent it; "Recording stopped (from
     * recorder - Stop Recording)" when the recorder stopped (you clicked Stop Recording, or turned recording off): the
     * agent's investigation may go on, only the recording ended.
     */
    public static String endedTitle(String why) {
        return (why.startsWith(FROM_RECORDER) ? STOPPED_TITLE : ENDED_TITLE) + why + ")";
    }

    /** The reason of Claude Code's SessionEnd in words, for the step's first line; an unknown value as sent. */
    public static String sessionEndInWords(@org.jetbrains.annotations.Nullable String reason) {
        String what = reason == null ? null : switch (reason) {
            case "clear" -> "/clear";
            case "resume" -> "/resume to another conversation";
            case "logout" -> "logout";
            case "prompt_input_exit" -> "exit from the prompt (/exit, Ctrl+C twice)";
            case "other" -> "another reason";
            default -> null;
        };
        return "The " + AGENT + " sent SessionEnd with reason " + (reason == null ? "(none)" : reason)
                + (what == null ? "." : " (" + what + ").");
    }
    static final String RECORDER_SOURCE = "Source: Agent Debug Recorder";
    private static final int MESSAGE_TITLE_CHARS = 160;

    /** "You: ..." or "Agent (Claude): ...", on one line, cut at {@value #MESSAGE_TITLE_CHARS} characters. */
    public static @NotNull String messageTitle(boolean fromClaude, @NotNull String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        if (line.length() > MESSAGE_TITLE_CHARS) line = line.substring(0, MESSAGE_TITLE_CHARS) + "\u2026";
        return (fromClaude ? AGENT_TITLE + ": " : "You: ") + line;
    }

    /** The message's whole text, then the technical lines: which message it is and where it came from. */
    public static @NotNull List<String> messageDetails(boolean fromClaude, @NotNull String text, @NotNull String kind) {
        return List.of(text.strip(), TECH, "Message: " + (fromClaude ? "from " + AGENT + ", " : "from you, ") + kind, MESSAGE_SOURCE);
    }

    /**
     * For an agent's launch call that failed: the timeout it asked IntelliJ for and how long the call took, both as
     * measured (Ayan, 2 Dec 09:51: keep the two timeouts apart). IntelliJ's MCP documentation gives
     * {@code xdebug_start_debugger_session} a default of 60000 ms; Claude Code has its own limit per request. A call that
     * ends before the timeout it asked for did not end on that timeout; the line says only what was measured.
     */
    public static @NotNull List<String> launchTimeoutLines(@NotNull String tool, @Nullable Map<String, Object> input,
                                                           long durationMs) {
        if (!"xdebug_start_debugger_session".equals(tool)) return List.of();
        Object asked = input == null ? null : input.get("timeout");
        long askedMs = -1;
        if (asked instanceof Number n) askedMs = n.longValue();
        else if (asked != null) try { askedMs = Long.parseLong(asked.toString().trim()); } catch (NumberFormatException ignored) { }
        String took = durationMs >= 0 ? "; the call ended after " + seconds(durationMs) : "";
        if (askedMs <= 0) return List.of("Timeout asked for: none (IntelliJ's documented default for this tool is 60 s)" + took + ".");
        String line = "Timeout asked for: " + seconds(askedMs) + took;
        if (durationMs >= 0 && durationMs + 1000 < askedMs) line += ", before the timeout it asked IntelliJ for";
        return List.of(line + ".");
    }

    static String seconds(long ms) {
        long s = Math.round(ms / 1000.0);
        return s < 60 ? s + " s" : s / 60 + " min " + s % 60 + " s";
    }

    private static final Pattern PASTE_TAG = Pattern.compile("</?pasted_content\\b[^>]*>");

    /**
     * Your prompt without Claude Code's paste markers: text pasted into Claude Code reaches the hook wrapped in
     * {@code <pasted_content id="f459">...</pasted_content>} (Ayan's run, 2 Dec 2026). The text inside is kept as it is.
     */
    public static @Nullable String withoutPasteTags(@Nullable String prompt) {
        if (prompt == null || !prompt.contains("pasted_content")) return prompt;
        String clean = PASTE_TAG.matcher(prompt).replaceAll("").strip();
        return clean.isEmpty() ? prompt : clean;
    }

    /** REC-268: what Agent Debug Recorder itself told the agent about the debugging skill, in the words of the reader. */
    public static @NotNull List<String> skillAskedDetails(boolean callSentBack, @NotNull String skill) {
        return List.of(callSentBack
                        ? "Agent Debug Recorder sent one debugger call back and asked the " + AGENT + " to load the skill " + skill + " first. The same call goes through when it is made again."
                        : "Agent Debug Recorder told the " + AGENT + " that this project has the skill " + skill + " and that it was not loaded. The debugger call itself ran as always.",
                "The report's picture and its three questions are drawn from the answer this skill describes.",
                "To turn this off: Registry, agent.debug.recorder.skill.reminder.",
                TECH, "Source: Agent Debug Recorder");
    }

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
            // REC-185: IntelliJ IDEA 2026.3 sets and removes breakpoints as lists, and has jvm_debug_ tools
            case "xdebug_set_breakpoint", "xdebug_remove_breakpoint", "xdebug_list_breakpoints",
                 "xdebug_set_breakpoints", "xdebug_remove_breakpoints",
                 "jvm_debug_set_exception_breakpoint", "jvm_debug_list_exception_breakpoints" -> StepKind.BREAKPOINT;
            case "xdebug_start_debugger_session" -> StepKind.LAUNCH;
            case "xdebug_control_session" -> action.startsWith("STEP") || action.equals("RESUME")
                    || action.startsWith("RUN_TO") || action.equals("FORCE_STEP_INTO") ? StepKind.STEP : StepKind.OTHER;
            case "xdebug_evaluate_expression", "xdebug_get_debugger_status", "xdebug_get_frames",
                 "xdebug_get_stack_frames", "xdebug_get_variables", "xdebug_get_frame_variables",
                 "xdebug_get_threads", "xdebug_get_frame_values", "xdebug_get_stack",
                 "xdebug_get_value_by_path" -> StepKind.INSPECT;
            case "xdebug_run_to_line" -> StepKind.STEP;
            case "xdebug_set_variable" -> StepKind.OTHER;
            case "get_run_configurations", "build_project", "read_file", "search_text", "search_in_files_by_text",
                 "find_files_by_name_keyword", "get_file_text_by_path", "list_directory_tree", "get_project_modules",
                 "get_file_problems", "execute_run_configuration", "execute_tool" -> StepKind.OTHER;
            default -> tool.startsWith("xdebug_") || tool.startsWith("jvm_debug_") ? kind(tool) : StepKind.OTHER;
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
            // Claude Code's shell tool (v0.3-33): the command itself, on one line
            case "Bash" -> {
                String command = string(input.get("command"), "").strip().replaceAll("\\s+", " ");
                String wait = waitTitle(command);
                yield command.isEmpty() ? "Shell command" : wait != null ? "Shell: " + wait
                        : "Shell: " + (command.length() > 90 ? command.substring(0, 90) + "\u2026" : command);
            }
            // REC-114: Claude Code's other own tools (inputs as its tools reference and hooks reference document them;
            // PowerShell's command is in tool_input.command, as Bash's). Monitor and LSP inputs are not documented: the
            // command when there is one, otherwise the tool and its first arguments (rawTitle).
            case "PowerShell" -> {
                String command = string(input.get("command"), "").strip().replaceAll("\\s+", " ");
                String wait = waitTitle(command);
                yield command.isEmpty() ? "PowerShell command" : "PowerShell: " + (wait != null ? wait : cut(command, 90));
            }
            case "Monitor" -> {
                String command = string(input.get("command"), "").strip().replaceAll("\\s+", " ");
                yield command.isEmpty() ? null : "Monitor: " + cut(command, 90);
            }
            case "Read" -> file == null ? null : "Read " + file;
            // REC-179: Claude Code's Skill tool (its input names the skill)
            case "Skill" -> {
                String skill = string(input.get("skill"), "").strip();
                yield skill.isEmpty() ? "Load a skill" : "Load skill " + skill;
            }
            // REC-111: Claude Code's editing tools (file_path, or notebook_path for NotebookEdit)
            case "Edit" -> file == null ? "Edit a file" : "Edit " + file;
            case "MultiEdit" -> {
                int edits = input.get("edits") instanceof List<?> l ? l.size() : 0;
                yield (file == null ? "Edit a file" : "Edit " + file) + (edits > 1 ? " (" + edits + " changes)" : "");
            }
            case "Write" -> file == null ? "Write a file" : "Write " + file;
            case "NotebookEdit" -> {
                String notebook = baseName(string(input.get("notebook_path"), null));
                yield notebook == null ? "Edit a notebook" : "Edit " + notebook;
            }
            case "Grep" -> {
                String pattern = string(input.get("pattern"), null);
                String scope = string(input.get("glob"), baseName(string(input.get("path"), null)));
                yield pattern == null ? null : "Search for " + cut(pattern, 60) + (scope == null ? "" : " in " + cut(scope, 40));
            }
            case "Glob" -> {
                String pattern = string(input.get("pattern"), null);
                yield pattern == null ? null : "Find files " + cut(pattern, 80);
            }
            case "xdebug_set_breakpoint" -> {
                String condition = string(input.get("condition"), null);
                yield "Set breakpoint" + (where == null ? "" : " " + where)
                        + (condition == null || condition.isBlank() ? "" : " if " + cut(condition, 60));
            }
            case "xdebug_remove_breakpoint" -> {
                if ("agent".equals(input.get("owner"))) yield "Remove the agent's breakpoints";
                String at = where != null ? where : breakpointWhere(string(input.get("breakpointId"), null));
                yield "Remove breakpoint" + (at == null ? "s" : " " + at);
            }
            case "xdebug_list_breakpoints" -> "List breakpoints";
            // REC-185: IntelliJ IDEA 2026.3's list forms (8 Dec 2026 runs): breakpoints=[{filePath, line, condition}],
            // breakpoints=[{breakpointId}] or breakpointIds=[...]; in router mode the list arrives as JSON text
            case "xdebug_set_breakpoints" -> {
                List<Map<String, Object>> entries = entries(input.get("breakpoints"));
                if (entries.isEmpty()) {   // the refused form with filePath and line at the top
                    String condition = string(input.get("condition"), null);
                    yield "Set breakpoint" + (where == null ? "" : " " + where)
                            + (condition == null || condition.isBlank() ? "" : " if " + cut(condition, 60));
                }
                if (entries.size() == 1) {
                    Map<String, Object> e = entries.get(0);
                    String at = entryWhere(e);
                    String condition = string(e.get("condition"), null);
                    yield "Set breakpoint" + (at == null ? "" : " " + at)
                            + (condition == null || condition.isBlank() ? "" : " if " + cut(condition, 60));
                }
                List<String> at = new ArrayList<>();
                for (Map<String, Object> e : entries) {
                    String w = entryWhere(e);
                    if (w != null) at.add(w);
                }
                yield "Set " + entries.size() + " breakpoints" + (at.isEmpty() ? "" : ": " + cut(String.join(", ", at), 80));
            }
            case "xdebug_remove_breakpoints" -> {
                List<String> ids = new ArrayList<>();
                for (Map<String, Object> e : entries(input.get("breakpoints"))) {
                    String id = string(e.get("breakpointId"), null);
                    if (id != null) ids.add(id);
                }
                for (Object id : listOf(input.get("breakpointIds"))) {
                    if (id != null) ids.add(String.valueOf(id));
                }
                yield ids.isEmpty() ? "Remove breakpoints"
                        : "Remove breakpoint" + (ids.size() == 1 ? " " : "s ") + cut(String.join(", ", ids), 60);
            }
            case "jvm_debug_set_exception_breakpoint" -> {
                String exception = string(input.get("exceptionClass"), null);
                String simple = exception == null ? null : exception.substring(exception.lastIndexOf('.') + 1);
                boolean caught = Boolean.parseBoolean(String.valueOf(input.get("notifyCaught")));
                boolean uncaught = Boolean.parseBoolean(String.valueOf(input.get("notifyUncaught")));
                String when = caught && uncaught ? " (caught and uncaught)" : caught ? " (caught)" : uncaught ? " (uncaught)" : "";
                yield "Set exception breakpoint" + (simple == null || simple.isBlank() ? "" : " " + simple) + when;
            }
            case "jvm_debug_list_exception_breakpoints" -> "List exception breakpoints";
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
            case "xdebug_get_frame_values" -> {
                String frame = input.get("frameIndex") == null ? "0" : text(input.get("frameIndex"));
                yield "Read the variables" + ("0".equals(frame) ? "" : " of frame " + frame);
            }
            case "xdebug_get_stack" -> "Read the call stack";
            case "xdebug_get_threads" -> "List threads";
            // REC-211 (Ayan, 10 Dec): the program's console output (System.out, logpoint lines) as IntelliJ's Console shows it
            case "xdebug_get_process_output" -> "Read the program's console output";
            case "xdebug_get_value_by_path" -> "Read " + cut(valuePath(input.get("path")), 60);
            case "xdebug_run_to_line" -> "Run to " + (where == null ? "a line" : where);
            case "xdebug_set_variable" -> {
                String variable = string(input.get("name"), string(input.get("variable"), valuePath(input.get("path"))));
                String value = string(input.get("value"), string(input.get("newValue"), null));
                yield "Set " + cut(variable, 40) + (value == null ? "" : " = " + cut(value, 40));
            }
            case "get_run_configurations" -> "List run configurations";
            case "build_project" -> "Build the project";
            case "read_file", "get_file_text_by_path" -> where == null ? "Read a file" : "Read " + where;
            case "search_text", "search_in_files_by_text" -> "Search for " + cut(string(input.get("q"),
                    string(input.get("searchText"), "")), 40);
            // the other IntelliJ MCP tools of 2026.2 (intellij-community toolsets, read 3 Dec 2026), v0.3-39a
            case "search_file", "find_files_by_name_keyword" -> "Find files " + cut(string(input.get("q"),
                    string(input.get("nameKeyword"), "")), 50);
            case "search_regex" -> "Search for /" + cut(string(input.get("q"), ""), 40) + "/";
            case "search_symbol" -> "Find symbol " + cut(string(input.get("q"), ""), 50);
            case "list_directory_tree" -> "List folder " + cut(string(input.get("directoryPath"), "."), 60);
            case "get_symbol_info" -> "Symbol info" + (where == null ? "" : " at " + where);
            case "get_file_problems" -> "Check problems" + (file == null ? "" : " in " + file);
            case "lint_files" -> "Check problems in " + files(input.get("files"));
            case "reformat_file" -> "Reformat " + files(input.get("files"));
            case "rename_refactoring" -> "Rename " + cut(string(input.get("symbolName"), "a symbol"), 40)
                    + " to " + cut(string(input.get("newName"), "?"), 40);
            case "open_file_in_editor" -> file == null ? "Open a file in the editor" : "Open " + file + " in the editor";
            case "create_new_file" -> {
                String created = baseName(string(input.get("pathInProject"), null));
                yield created == null ? "Create a file" : "Create " + created;
            }
            case "apply_patch" -> "Apply a patch";
            case "replace_text_in_file" -> {
                String changed = baseName(string(input.get("pathInProject"), null));
                yield changed == null ? "Change a file" : "Change " + changed;
            }
            case "execute_run_configuration" -> {
                String config = string(input.get("configurationName"), null);
                yield "Run " + (config != null ? config : where != null ? where : "a run configuration");
            }
            case "analyze_calls" -> "Call hierarchy of " + cut(lastPart(string(input.get("symbolFqn"), "a symbol")), 50);
            case "get_project_dependencies" -> "List project dependencies";
            case "get_project_modules" -> "List project modules";
            case "get_all_open_file_paths" -> "List open files";
            default -> null;
        };
    }

    /**
     * Where a breakpoint ID points, as "File.java:29": IntelliJ's line-breakpoint IDs end in the file URL and the line
     * counted from 0 ({@code line|file://C:/p/ConfirmationService.java|28}); null for any other ID.
     */
    /** REC-185: a list argument, as a list or (router mode) as JSON text; maps only. */
    static @NotNull List<Map<String, Object>> entries(@Nullable Object value) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : listOf(value)) {
            if (o instanceof Map<?, ?>) out.add(org.learningfromexperience.agentdebug.report.format.Json.obj(o));
        }
        return out;
    }

    /** A list argument as a list: a list as it is, JSON text parsed, anything else empty. */
    static @NotNull List<Object> listOf(@Nullable Object value) {
        if (value instanceof List<?>) return org.learningfromexperience.agentdebug.report.format.Json.arr(value);
        if (value instanceof String s && s.strip().startsWith("["))
            return org.learningfromexperience.agentdebug.report.format.Json.arr(org.learningfromexperience.agentdebug.report.format.Json.parse(s));
        return List.of();
    }

    /** "Order.java:31" from a list entry's filePath and line. */
    private static @Nullable String entryWhere(@NotNull Map<String, Object> e) {
        String file = baseName(string(e.get("filePath"), string(e.get("file_path"), null)));
        String line = e.get("line") == null ? null : text(e.get("line"));
        return file == null ? null : line == null ? file : file + ":" + line;
    }

    static @Nullable String breakpointWhere(@Nullable String id) {
        if (id == null) return null;
        int last = id.lastIndexOf('|');
        if (last <= 0 || last == id.length() - 1) return null;
        String file = baseName(id.substring(id.lastIndexOf('|', last - 1) + 1, last));
        try {
            int line = Integer.parseInt(id.substring(last + 1).strip()) + 1;
            return file == null || file.isBlank() || line < 1 ? null : file + ":" + line;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "Order.java" for one file, "3 files" for several, "files" when the list is missing. */
    private static String files(@Nullable Object list) {
        if (!(list instanceof List<?> l) || l.isEmpty()) return list instanceof String one ? baseName(one) : "files";
        return l.size() == 1 ? baseName(String.valueOf(l.get(0))) : l.size() + " files";
    }

    /** The last part of a qualified name ({@code com.acme.Order#total} gives {@code Order#total}). */
    private static String lastPart(String fqn) {
        int dot = fqn.lastIndexOf('.', Math.max(0, fqn.indexOf('#') < 0 ? fqn.length() - 1 : fqn.indexOf('#')));
        return dot < 0 ? fqn : fqn.substring(dot + 1);
    }

    /** A value path as the tool takes it ({@code ["items", "[0]", "name"]}) written as {@code items[0].name}. */
    static @NotNull String valuePath(@Nullable Object path) {
        if (!(path instanceof List<?> parts)) return path == null ? "a value" : String.valueOf(path);
        StringBuilder b = new StringBuilder();
        for (Object part : parts) {
            String p = String.valueOf(part);
            if (b.length() > 0 && !p.startsWith("[")) b.append('.');
            b.append(p);
        }
        return b.length() == 0 ? "a value" : b.toString();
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
        boolean edit = name.server() == null && EDIT_TOOLS.contains(name.tool());
        if (!input.isEmpty()) {
            details.add("Arguments:");
            for (Map.Entry<String, Object> argument : input.entrySet()) {
                String key = argument.getKey();
                String value = text(argument.getValue());
                if (edit && EDIT_TEXT_KEYS.contains(key) && !Redaction.secretName(key)) details.addAll(block(key, keep(value, MAX_EDIT_TEXT)));
                // REC-233: a command of several lines is kept as a block (its lines indented under it), like an
                // edit's text, so the report reads all of it, not only its first line
                else if ("command".equals(key) && !Redaction.secretName(key)) details.addAll(block(key, Redaction.shorten(value, MAX_COMMAND)));
                else details.add("  " + key + ": " + Redaction.value(key, value));
            }
        }
        List<String> runLog = name.server() == null && "Read".equals(name.tool()) ? runLogLines(input.get("file_path"), response) : null;
        if (runLog != null) details.addAll(runLog);
        else if (response != null) details.addAll(edit ? editResultLines(response) : resultLines(responseText(response)));
        List<String> changed = response == null ? List.of() : changedByCommand(responseText(response));
        if (!changed.isEmpty())
            details.add("Changed files (Claude Code's note on the command): " + String.join(", ", changed));
        // REC-292: a source file the command writes, from its own text; the note above names only files read before
        if (changed.isEmpty() && response != null && name.server() == null && ("Bash".equals(name.tool()) || "PowerShell".equals(name.tool()))
                && error == null && !failed(response) && input.get("command") instanceof String command) {
            changed = ShellWrites.files(command);
            if (!changed.isEmpty()) details.add("Changed files (written by the command, read from its text): " + String.join(", ", changed));
        }
        details.add(TECH);
        details.add("Tool: " + name.tool());
        if (!changed.isEmpty()) details.add(CHANGED_CODE + String.join(", ", changed));
        if (name.server() != null) details.add("Server: " + name.server());
        details.add("Agent: " + agent);
        details.add("Source: agent hook, reported by the agent");
        return List.copyOf(details);
    }

    /** The log IntelliJ keeps of a run it started for an agent: {@code ij_run__OrderBatchApplication_1234.log}. */
    private static final Pattern RUN_LOG = Pattern.compile("(^|[\\\\/])ij_run__[^\\\\/]+_\\d+\\.log$");

    /**
     * REC-256: the agent read a run's output from IntelliJ's log with its Read tool. Claude Code wraps the text in an
     * object, which was kept as one line cut at 400 characters; the output is kept in lines like any other output (up to
     * {@link #MAX_RESULT} characters, start and end), so the report can compare what the program printed before the change
     * and after it. Null when it is another file or the answer has another shape.
     */
    static @Nullable List<String> runLogLines(@Nullable Object path, @Nullable Object response) {
        if (!(path instanceof String p) || !RUN_LOG.matcher(p).find()) return null;
        if (!(response instanceof Map<?, ?> r) || !(r.get("file") instanceof Map<?, ?> f) || !(f.get("content") instanceof String text)) return null;
        String t = text.replace("\r\n", "\n").strip();
        if (!t.contains("\n")) return null;
        List<String> lines = new ArrayList<>(List.of("Result:", "  content:"));
        for (String part : headAndTail(List.of(t.split("\n")), MAX_RESULT)) lines.add("    " + part);
        return lines;
    }

    private static final Pattern MODIFIED = Pattern.compile(
            "This command modified \\d+ files? you've previously read: (.+?)\\. Call Read");

    /**
     * REC-111: the files a shell command changed, as Claude Code notes them in the command's result
     * ({@code staleReadFileStateHint: [This command modified 1 file you've previously read: src\...\Order.java. Call Read
     * before editing.]}), file names only; empty when there is no such note. Claude Code notes only files the agent had
     * read before, so a command can change others without a note.
     */
    static @NotNull List<String> changedByCommand(@Nullable String result) {
        if (result == null) return List.of();
        Matcher m = MODIFIED.matcher(result);
        List<String> files = new ArrayList<>();
        while (m.find())
            for (String path : m.group(1).split(",\\s*")) {
                String file = baseName(path.strip());
                if (file != null && !file.isBlank() && !files.contains(file)) files.add(file);
            }
        return List.copyOf(files);
    }

    /**
     * A call that came through IntelliJ's router tool (router mode, REC-87): two technical lines after "Tool: ...",
     * so the call log says how the agent called it and shows the command as written.
     */
    public static void addRoutedLines(@NotNull List<String> details, @NotNull ToolName name, @NotNull String command) {
        int tool = details.indexOf("Tool: " + name.tool());
        int at = tool >= 0 ? tool + 1 : details.size();
        details.add(at, "Command: " + Redaction.value("command", command.strip().replaceAll("\\s+", " ")));
        details.add(at, "Called through: " + RouterCall.TOOL + " (IntelliJ IDEA's router mode)");
    }

    /**
     * REC-150: an editing tool's result with only the fields the report uses ({@link #EDIT_RESULT_KEPT}); the whole file
     * before the edit is kept up to {@link #MAX_ORIGINAL_FILE} characters, so the report can place the change in whole
     * lines and add up the changes to one file.
     */
    static @NotNull List<String> editResultLines(@NotNull Object response) {
        if (!(response instanceof Map<?, ?> fields)) return resultLines(responseText(response));
        List<String> lines = new ArrayList<>();
        lines.add("Result:");
        for (Map.Entry<?, ?> field : fields.entrySet()) {
            String key = String.valueOf(field.getKey());
            if (!EDIT_RESULT_KEPT.contains(key) || field.getValue() == null) continue;
            String value = text(field.getValue());
            if ("originalFile".equals(key)) {
                lines.addAll(block(key, keep(value, MAX_ORIGINAL_FILE)));
            } else {
                lines.add("  " + key + ": " + Redaction.value(key, value));
            }
        }
        return lines.size() == 1 ? List.of() : lines;
    }

    /**
     * A named text as reader lines: {@code "  name: text"} when it is one line, otherwise {@code "  name:"} and each line
     * indented under it, so its lines (and their own indentation) can be read back whole.
     */
    static @NotNull List<String> block(@NotNull String name, @NotNull String text) {
        String t = text.replace("\r\n", "\n");
        if (!t.contains("\n")) return List.of("  " + name + ": " + t);
        List<String> lines = new ArrayList<>();
        lines.add("  " + name + ":");
        for (String part : t.split("\n", -1)) lines.add("    " + part);
        return lines;
    }

    /** The text up to {@code max} characters, longer text cut with the marker the report already knows. */
    static @NotNull String keep(@NotNull String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "... (" + (text.length() - max) + " more characters)";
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
                String key = String.valueOf(field.getKey());
                // REC-201: a logpoint's output (IntelliJ's tracepoint events) is evidence the agent reads and cites: one
                // line per output, with the place it came from, instead of one JSON line cut at 300 characters
                if (field.getValue() instanceof List<?> outputs && !outputs.isEmpty() && LOGPOINT_OUTPUTS.equals(key)) {
                    List<String> out = logpointOutput(outputs);
                    lines.add("  " + LOGPOINT_LINES + " (" + out.size() + "):");
                    for (String line : out) {
                        if (used > MAX_RESULT) {
                            lines.add("    ... (more output not shown)");
                            break;
                        }
                        lines.add("    " + line);
                        used += line.length();
                    }
                    continue;
                }
                String value = field.getValue() instanceof String s ? s : json(field.getValue());
                if (value.contains("\n")) {
                    lines.add("  " + key + ":");
                    // REC-114: a long multi-line value (a command's output, a file read with Read) is cut too; since
                    // REC-128 its end is kept as well, where a build or test run says how it went (Tests run, BUILD SUCCESS)
                    for (String part : headAndTail(List.of(value.strip().split("\n")), MAX_RESULT - used)) {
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
        lines.add("Result: " + (t.length() > MAX_RESULT ? t.substring(0, MAX_RESULT / 3) + " ... ("
                + (t.length() - MAX_RESULT) + " characters not shown) ... " + t.substring(t.length() - (MAX_RESULT - MAX_RESULT / 3)) : t));
        return lines;
    }

    /** IntelliJ's field for a logpoint's output in a debugger tool's result, and the reader's heading for it (REC-201). */
    static final String LOGPOINT_OUTPUTS = "tracepointOutputsTail", LOGPOINT_LINES = "logpoint output";
    private static final Pattern REACHED_AT = Pattern.compile("^Breakpoint reached at .*\\(([^()]+:\\d+)\\)\\s*$");

    /**
     * One line per logpoint output: "PricingService.java:31 · PRICE COMPUTED key=…". IntelliJ's message starts with
     * "Breakpoint reached at Class.method(File.java:31)" and then the logged text; the text is kept up to 300 characters.
     */
    static @NotNull List<String> logpointOutput(@NotNull List<?> outputs) {
        List<String> lines = new ArrayList<>();
        for (Object o : outputs) {
            String message = o instanceof Map<?, ?> m ? String.valueOf(m.get("message")) : String.valueOf(o);
            String[] parts = message.replace("\r\n", "\n").strip().split("\n", 2);
            Matcher at = REACHED_AT.matcher(parts[0]);
            String place = at.matches() ? at.group(1) : null;
            String text = place != null ? (parts.length > 1 ? parts[1] : "") : message;
            text = Redaction.shorten(text.replace('\n', ' ').strip());
            lines.add(place == null ? text : place + " \u00b7 " + text);
        }
        return lines;
    }

    /**
     * The lines within {@code budget} characters: all of them when they fit; otherwise the first lines (a third of the
     * budget, at least one line) and the last lines (the rest), with one line saying how many were left out between
     * (REC-128, Ayan 6 Dec 2026: a Maven run's summary is at its end, and the report showed only its start).
     */
    static @NotNull List<String> headAndTail(@NotNull List<String> all, int budget) {
        int total = 0;
        for (String l : all) total += l.length();
        if (total <= budget) return all;
        if (budget <= 0) return List.of("... (more lines not shown)");
        int head = 0, headChars = 0;
        while (head < all.size() && (head == 0 || headChars + all.get(head).length() <= budget / 3)) headChars += all.get(head++).length();
        int tail = 0, tailChars = 0;
        while (tail < all.size() - head && tailChars + all.get(all.size() - 1 - tail).length() <= budget - budget / 3)
            tailChars += all.get(all.size() - 1 - tail++).length();
        List<String> out = new ArrayList<>(all.subList(0, head));
        int skipped = all.size() - head - tail;
        if (skipped > 0) out.add("... (" + skipped + " line" + (skipped == 1 ? "" : "s") + " not shown)");
        out.addAll(all.subList(all.size() - tail, all.size()));
        return out;
    }

    /**
     * The title of a finished call when its result changes what the call did; otherwise {@code title}. Today one case:
     * {@code xdebug_set_breakpoint} with an existing {@code breakpointId} moves that breakpoint, and IntelliJ says so
     * ("Relocated line breakpoint to new file/line."). The title then uses IntelliJ's words:
     * {@code Relocated line breakpoint to OrderFileReader.java:24 (was 26) if cond}.
     */
    public static @NotNull String resultTitle(@NotNull ToolName name, @NotNull Map<String, Object> input,
                                              @Nullable Object response, @NotNull String title) {
        if (!"xdebug_set_breakpoint".equals(name.tool())) return title;
        Map<String, Object> result = org.learningfromexperience.agentdebug.report.format.Json.obj(
                org.learningfromexperience.agentdebug.report.format.Json.parse(responseText(response).strip()));
        String message = string(result.get("message"), "");
        if (!message.startsWith("Relocated")) return title;
        String file = baseName(string(input.get("filePath"), string(input.get("file_path"), null)));
        String line = input.get("line") == null ? null : text(input.get("line"));
        String where = file == null ? "" : line == null ? " " + file : " " + file + ":" + line;
        String[] was = breakpointLocation(string(result.get("previousBreakpointId"), string(input.get("breakpointId"), null)));
        String from = was == null ? "" : was[0].equals(file) ? " (was " + was[1] + ")" : " (was " + was[0] + ":" + was[1] + ")";
        String condition = string(input.get("condition"), null);
        return "Relocated line breakpoint to" + where + from
                + (condition == null || condition.isBlank() ? "" : " if " + cut(condition, 60));
    }

    /**
     * File name and line (from 1) of an IntelliJ breakpoint ID such as
     * {@code line|file://C:/p/OrderFileReader.java|25} (the ID's line counts from 0); null for any other ID.
     */
    static @Nullable String[] breakpointLocation(@Nullable String id) {
        if (id == null) return null;
        String[] parts = id.split("\\|");
        if (parts.length < 3 || !"line".equals(parts[0])) return null;
        try {
            int line = Integer.parseInt(parts[parts.length - 1].trim()) + 1;
            String file = baseName(parts[parts.length - 2]);
            return file == null ? null : new String[]{file, Integer.toString(line)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The "Breakpoints at start" step: the title counts the active breakpoints (the ones that can pause the program;
     * the live view reads this number), the details list every breakpoint by kind, disabled ones marked.
     *
     * @param breakpoints kind ("Line", or IntelliJ's type title such as "Java Exception Breakpoints"), description,
     *                    whether enabled
     */
    public static @NotNull String breakpointsAtStartTitle(@NotNull List<BreakpointAtStart> breakpoints) {
        long active = breakpoints.stream().filter(BreakpointAtStart::enabled).count();
        long activeLine = breakpoints.stream().filter(b -> b.enabled() && b.line()).count();
        long disabled = breakpoints.size() - active;
        if (breakpoints.isEmpty()) return "Breakpoints at start: 0";
        StringBuilder t = new StringBuilder("Breakpoints at start: " + active + " active");
        List<String> parts = new ArrayList<>();
        if (active > 0) parts.add(activeLine + " line, " + (active - activeLine) + " other");
        if (disabled > 0) parts.add(disabled + " disabled");
        if (!parts.isEmpty()) t.append(" (").append(String.join("; ", parts)).append(')');
        return t.toString();
    }

    /** One line per breakpoint: {@code Line: Order.java:24 if qty > 10}, {@code Java Exception Breakpoints: Any exception (disabled)}. */
    public static @NotNull List<String> breakpointsAtStartLines(@NotNull List<BreakpointAtStart> breakpoints) {
        List<String> lines = new ArrayList<>();
        for (BreakpointAtStart b : breakpoints)
            lines.add(b.kind() + ": " + b.description() + (b.enabled() ? "" : " (disabled)"));
        return lines;
    }

    /** A breakpoint as found when a recording starts. */
    public record BreakpointAtStart(@NotNull String kind, @NotNull String description, boolean enabled, boolean line) {
    }

    /** Whether the agent reported the tool result as an error ({@code isError} in an MCP result). */
    /** REC-174: IntelliJ answered a breakpoint removal with "removed": false (no matching breakpoint). */
    public static boolean nothingRemoved(@Nullable String tool, @Nullable Object response) {
        return "xdebug_remove_breakpoint".equals(tool)
                && responseText(response).replaceAll("\\s+", "").matches("(?s).*\"?removed\"?:false.*");
    }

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

    // B10 (Ayan 8 Dec 2026 00:19): a loop that asks a web address until it answers, with a pause between the tries, is
    // titled by what it does ("wait until localhost:8081 answers (up to 20 checks)") instead of its first 90
    // characters; the command itself stays in the step's arguments. A loop that sends data (POST, -d, -Body) is not a
    // wait and keeps its command as the title.
    private static final Pattern WAIT_LOOP = Pattern.compile(
            "(^|[\\s;&|(])(for|while|until)\\s|(^|[\\s;{}])(while|for|foreach)\\s*\\(|(^|[\\s;}])do\\s*\\{", Pattern.CASE_INSENSITIVE);
    private static final Pattern WAIT_ASK = Pattern.compile("\\b(curl|wget|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WAIT_PAUSE = Pattern.compile("\\b(sleep|Start-Sleep)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WAIT_SENDS = Pattern.compile(
            "(-X\\s*(POST|PUT|PATCH|DELETE)\\b|\\s(-d|--data[\\w-]*|-F|--form|-Body|-InFile)\\s|-Method\\s+(Post|Put|Patch|Delete)\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern WAIT_HOST = Pattern.compile("https?://([^/\\s\"'`$)]+)");
    private static final Pattern WAIT_SEQ = Pattern.compile("\\bseq\\s+(\\d+)(?:\\s+(\\d+))?");
    private static final Pattern WAIT_RANGE = Pattern.compile("\\{(\\d+)\\.\\.(\\d+)}");
    private static final Pattern WAIT_PS = Pattern.compile("-(lt|le)\\s+(\\d+)", Pattern.CASE_INSENSITIVE);
    // REC-181 (8 Dec, run v2 #13): a written-out list ("for i in 1 2 3 ... 12") counts too, and requests after the loop
    private static final Pattern WAIT_LIST = Pattern.compile("\\bfor\\s+\\w+\\s+in\\s+((?:\\d+\\s+)*\\d+)\\s*;?\\s*do\\b");
    private static final Pattern WAIT_DONE = Pattern.compile("\\bdone\\b");

    /** "wait until host:port answers (up to N checks)" for a readiness loop, otherwise null. */
    static @Nullable String waitTitle(@NotNull String command) {
        if (!WAIT_LOOP.matcher(command).find() || !WAIT_ASK.matcher(command).find() || !WAIT_PAUSE.matcher(command).find()
                || WAIT_SENDS.matcher(command).find()) return null;
        Matcher host = WAIT_HOST.matcher(command);
        if (!host.find()) return null;
        String checks = null;
        Matcher m = WAIT_SEQ.matcher(command);
        if (m.find()) checks = m.group(2) == null ? m.group(1)
                : Long.toString(Long.parseLong(m.group(2)) - Long.parseLong(m.group(1)) + 1);
        else if ((m = WAIT_RANGE.matcher(command)).find())
            checks = Long.toString(Long.parseLong(m.group(2)) - Long.parseLong(m.group(1)) + 1);
        else if ((m = WAIT_LIST.matcher(command)).find()) checks = Integer.toString(m.group(1).trim().split("\\s+").length);
        else if ((m = WAIT_PS.matcher(command)).find()) checks = m.group(2);
        String what = "wait until " + host.group(1) + " answers";
        if (checks != null && !checks.startsWith("-") && !checks.equals("0"))
            what += " (up to " + checks + (checks.equals("1") ? " check)" : " checks)");
        // requests after the loop's last "done" (shell): said, so the title does not hide them
        Matcher done = WAIT_DONE.matcher(command);
        int end = -1;
        while (done.find()) end = done.end();
        if (end > 0) {
            Matcher more = WAIT_ASK.matcher(command.substring(end));
            int n = 0;
            while (more.find()) n++;
            if (n > 0) what += ", then " + n + (n == 1 ? " more request" : " more requests");
        }
        return what;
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
