package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.format.Json;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * IntelliJ IDEA's router mode (2026.2 and later, REC-87): the MCP server lists one tool, {@code execute_tool}, and the
 * debugger tools are reached only through it. Claude Code's hooks then carry {@code mcp__idea__execute_tool} with
 * {@code tool_input = {"command": "xdebug_set_breakpoint --filePath src/Order.java --line 31"}}. This class reads
 * such a call as the tool it runs ({@code mcp__idea__xdebug_set_breakpoint}, {@code filePath}, {@code line}), so router
 * mode gets the same steps, titles, kinds, launch handling and diagram as direct calls, and the call log says it went
 * through {@code execute_tool}.
 *
 * <p>The command format is IntelliJ's own (intellij-community, {@code UniversalToolset.execute_tool}, read on
 * 3 Dec 2026): the first word is the tool name, then {@code --name value} pairs; words are split like a command line
 * ({@code ParametersListUtil.parse(command, false, true)}: blanks separate, "double" or 'single' quotes group, a
 * backslash before a quote makes it a plain quote, other backslashes stay, so Windows paths are kept). IntelliJ converts
 * each value by the tool's parameter types; the recorder does not know them and converts by the value's look:
 * {@code true}/{@code false}, whole numbers, and JSON arrays or objects; everything else stays text. A failed routed
 * call's error reads "Tool execution failed: [error]: ..."; {@link #error} keeps only IntelliJ's message.
 *
 * <p>Plain Java, unit-tested without an IDE. Anything it cannot read leaves the event as it came: a recording never
 * loses a call because of this class.
 */
public final class RouterCall {

    /** The router tool's own name. */
    public static final String TOOL = "execute_tool";
    private static final String FLAG = "--";
    private static final Pattern WHOLE_NUMBER = Pattern.compile("-?\\d{1,18}");
    private static final String FAILED_PREFIX = "Tool execution failed: ";
    private static final String ERROR_PREFIX = "[error]: ";

    /**
     * A hook event read as the call it routes, and the command as the agent wrote it (for the call log); command is null
     * when the event was not a routed call.
     */
    public record Read(@NotNull HookEvent event, @Nullable String command) {
    }

    private RouterCall() {
    }

    /** The event as the tool it routes when it is an {@code execute_tool} call with a readable command; otherwise as it came. */
    public static @NotNull Read read(@NotNull HookEvent event) {
        ToolName name = ToolName.of(event.toolName());
        if (!TOOL.equals(name.tool()) || !(event.toolInput().get("command") instanceof String command)) return new Read(event, null);
        List<String> words = words(command);
        if (words.isEmpty() || words.get(0).startsWith(FLAG)) return new Read(event, null);
        String tool = words.get(0);
        Map<String, Object> input = new LinkedHashMap<>(arguments(words.subList(1, words.size())));
        // execute_tool's own projectPath, when the agent passed it beside the command, belongs to the routed tool too
        for (Map.Entry<String, Object> e : event.toolInput().entrySet())
            if (!"command".equals(e.getKey())) input.putIfAbsent(e.getKey(), e.getValue());
        String routed = name.server() != null ? "mcp__" + name.server() + "__" + tool : tool;
        HookEvent read = new HookEvent(event.event(), event.sessionId(), event.promptId(), event.cwd(), routed,
                event.toolUseId(), input, event.toolResponse(), event.prompt(), error(event.error()), event.interrupted(),
                event.durationMs(), event.lastMessage(), event.effort(), event.reason(), event.errorDetails(),
                event.notificationType(), event.message());
        return new Read(read, command);
    }

    /** The words of a command, split as IntelliJ splits it (quotes taken off). */
    static @NotNull List<String> words(@NotNull String command) {
        String s = command.trim();
        List<String> words = new ArrayList<>();
        if (s.isEmpty()) return words;
        StringBuilder word = new StringBuilder();
        boolean inQuotes = false;
        boolean escapedQuote = false;
        boolean quoted = false;   // a word given as "" is still a word
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inQuotes ? ch == quote : ch == '"' || ch == '\'') {
                if (!escapedQuote) {
                    inQuotes = !inQuotes;
                    quote = ch;
                    quoted = true;
                    continue;
                }
                escapedQuote = false;
            } else if (Character.isWhitespace(ch)) {
                if (!inQuotes) {
                    if (!word.isEmpty() || quoted) {
                        words.add(word.toString());
                        word.setLength(0);
                        quoted = false;
                    }
                    continue;
                }
            } else if (ch == '\\' && i < s.length() - 1) {
                char next = s.charAt(i + 1);
                if (inQuotes ? next == quote : next == '"' || next == '\'') {
                    escapedQuote = true;
                    continue;
                }
            }
            word.append(ch);
        }
        if (!word.isEmpty() || quoted) words.add(word.toString());
        return words;
    }

    /** {@code --name value} pairs; reading stops at the first word that is not one (IntelliJ refuses such a call). */
    static @NotNull Map<String, Object> arguments(@NotNull List<String> words) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (int i = 0; i + 1 < words.size(); i += 2) {
            String flag = words.get(i);
            if (!flag.startsWith(FLAG) || flag.length() == FLAG.length()) break;
            args.put(flag.substring(FLAG.length()), value(words.get(i + 1)));
        }
        return args;
    }

    /** A value by its look: true/false, a whole number, a JSON array or object; otherwise the text. */
    static @NotNull Object value(@NotNull String word) {
        if (word.equals("true") || word.equals("false")) return Boolean.valueOf(word);
        if (WHOLE_NUMBER.matcher(word).matches()) return Long.parseLong(word);
        String t = word.strip();
        if (t.startsWith("[") || t.startsWith("{")) {
            try {
                Object parsed = Json.parse(t);
                if (parsed instanceof List<?> || parsed instanceof Map<?, ?>) return parsed;
            } catch (RuntimeException ignored) {
                // not JSON after all: kept as text
            }
        }
        return word;
    }

    /** IntelliJ's message of a failed routed call, without the router's "Tool execution failed: [error]: " in front. */
    static @Nullable String error(@Nullable String error) {
        if (error == null) return null;
        String e = error;
        int at = e.indexOf(FAILED_PREFIX);
        if (at >= 0) e = e.substring(at + FAILED_PREFIX.length());
        if (e.startsWith(ERROR_PREFIX)) e = e.substring(ERROR_PREFIX.length());
        return e;
    }
}
