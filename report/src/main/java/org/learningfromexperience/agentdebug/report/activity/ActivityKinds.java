package org.learningfromexperience.agentdebug.report.activity;

import java.util.List;
import java.util.regex.Pattern;

import org.learningfromexperience.agentdebug.report.format.ReportFormat;

/**
 * REC-115 (Ayan, 5 Dec 2026): who did what, for recordings of the IntelliJ plugin (mode {@code RECORDED}). Each step gets
 * a kind, shown as a coloured left bar and a label, and a title that names its source: "Agent (Claude) ran: ...",
 * "Agent (Claude) read: ...", "IntelliJ: ...". Breakpoints in IntelliJ's red (Ayan chose option A, 11:19): set, logpoint
 * (doesn't pause; dashed), removed (pale). Only what was recorded: the tool's name, its arguments and the step's
 * source line. The page's script does the same ({@code akind}, {@code dtitle} in {@code activity-app.js}); keep both
 * alike. Eclipse recordings (other modes) are left as they are.
 */
final class ActivityKinds {

    static final String DEBUGGER = "dbg", BREAKPOINT = "bp", LOGPOINT = "lp", REMOVED = "bpx", PAUSE = "ps",
            COMMAND = "cmd", CODE = "rd", INTELLIJ = "ob", EDIT = "ed";
    private static final Pattern SHELL = Pattern.compile("^(Shell|PowerShell|Monitor)(: | command$)");
    private static final Pattern READING = Pattern.compile("^(Read|Grep|Glob|LSP|read_file|search_text|search_file"
            + "|search_in_files_by_text|find_files_by_name_keyword|get_file_text_by_path|list_directory_tree|get_file_problems)$");
    /** REC-111: the agent's editing tools (Claude Code's and IntelliJ MCP's). */
    private static final Pattern EDITING = Pattern.compile("^(Edit|Write|MultiEdit|NotebookEdit|replace_text_in_file"
            + "|create_new_file|apply_patch|rename_refactoring|reformat_file)$");
    /** REC-241: the run configuration the agent writes for itself and deletes again: a tool of its debugging, not a code change. */
    private static final Pattern OWN_RUN = Pattern.compile("(^|[\\s\\\\/])agent-debug-tests\\.run\\.xml$");
    private static final Pattern NO_PAUSE = Pattern.compile("^\\s*(suspendPolicy: NONE|logExpression: .*)$");

    private ActivityKinds() {
    }

    static boolean applies(ActivityStore.Investigation inv) {
        return inv != null && ActivityPage.RECORDED.equals(inv.mode());
    }

    /** "Agent (Claude)" for Claude Code, "Agent" otherwise. */
    static String agent(ActivityStore.Investigation inv) {
        return inv != null && inv.client() != null && inv.client().contains("Claude") ? "Agent (Claude)" : "Agent";
    }

    /** The step's kind, or "" for steps that keep their look (messages, the recorder's own notes). */
    static String kind(ActivityStore.Step step) {
        ReportFormat.Details d = ReportFormat.split(step.details());
        String tool = line(d.technical(), "Tool: "), source = line(d.technical(), "Source: ");
        String title = step.title() == null ? "" : step.title();
        if (line(d.technical(), "Message: ") != null || title.startsWith("When the agent")) return "";
        if ("STOP".equals(step.kind()) && ActivityPage.isStop(step)) return PAUSE;
        if (tool != null && tool.contains("breakpoint")) {
            if (tool.contains("remove")) return REMOVED;
            if (tool.contains("list")) return DEBUGGER;
            for (String r : d.reader()) if (r != null && NO_PAUSE.matcher(r).matches()) return LOGPOINT;
            return BREAKPOINT;
        }
        if ("BREAKPOINT".equals(step.kind()) && title.startsWith("Breakpoint "))
            return title.startsWith("Breakpoint removed") ? REMOVED : title.contains("(doesn't pause)") ? LOGPOINT : BREAKPOINT;
        String changed = line(d.technical(), "Changed: ");
        boolean ownRun = OWN_RUN.matcher((changed != null ? changed : title).trim()).find();
        if (ownRun && changed != null) return COMMAND;
        if (ownRun && tool != null && EDITING.matcher(tool).matches()) return DEBUGGER;
        if (tool != null && EDITING.matcher(tool).matches()) return EDIT;
        if (line(d.technical(), "Changed: ") != null) return EDIT;   // a command that changed files (REC-111)
        if (SHELL.matcher(title).find()) return COMMAND;
        if (tool != null && READING.matcher(tool).matches()) return CODE;
        if (source != null && source.contains("observed by")) return INTELLIJ;
        if (tool != null) return DEBUGGER;
        return "";
    }

    /** The title with its source named; unchanged for the kinds that need no prefix. */
    static String title(ActivityStore.Step step, String agent) {
        String t = step.title() == null ? "" : step.title();
        String tool = line(ReportFormat.split(step.details()).technical(), "Tool: ");
        String k = kind(step);
        if (EDIT.equals(k)) {
            String changed = line(ReportFormat.split(step.details()).technical(), "Changed: ");
            if (changed != null) return agent + " changed " + changed + " with a command: " + SHELL.matcher(t).replaceFirst("");
            return agent + " changed code: " + t;
        }
        if (COMMAND.equals(k)) {
            String command = SHELL.matcher(t).replaceFirst("");
            return command.isEmpty() ? agent + " ran a command" : agent + " ran: " + command;
        }
        if ("Read".equals(tool)) return agent + " read: " + t.replaceFirst("^Read ", "");
        if ("Grep".equals(tool)) return agent + " searched: " + t.replaceFirst("^Search for ", "");
        if ("Glob".equals(tool)) return agent + " found files: " + t.replaceFirst("^Find files ", "");
        if ("LSP".equals(tool)) return agent + " used the language server: " + t.replaceFirst("^LSP ?", "");
        if (LOGPOINT.equals(k) && t.startsWith("Set breakpoint"))
            return t.replaceFirst("^Set breakpoint", "Set logpoint") + (t.contains("(doesn't pause)") ? "" : " (doesn't pause)");
        if (INTELLIJ.equals(k) && !t.startsWith("IntelliJ")) return "IntelliJ: " + t;
        return t;
    }

    /** The label beside the title: words, so the kind reads without colour too. */
    static String label(String kind, ActivityStore.Step step) {
        String tool = line(ReportFormat.split(step.details()).technical(), "Tool: ");
        return switch (kind) {
            case DEBUGGER -> tool != null && tool.startsWith("xdebug_") ? "debugger" : "IntelliJ tool";
            case BREAKPOINT -> "● breakpoint";
            case LOGPOINT -> "○ logpoint";
            case REMOVED -> "● removed";
            case PAUSE -> "pause";
            case COMMAND -> "command";
            case CODE -> "code";
            case EDIT -> "code change";
            case INTELLIJ -> "IntelliJ";
            default -> "";
        };
    }

    /**
     * REC-146 (R2): the code the agent changed, for the Markdown report, like the block the page draws in the Conclusion:
     * per change the file and line, the step and the tool, then the lines before ("- ") and after ("+ ") as recorded from
     * Claude Code's Edit call (its argument and the file before the change); "" when the agent changed nothing.
     */
    static String codeChangesMarkdown(ActivityStore.Investigation inv) {
        if (!applies(inv)) return "";
        StringBuilder out = new StringBuilder();
        int n = inv.droppedSteps();
        for (ActivityStore.Step step : inv.steps()) {
            n++;
            if (!EDIT.equals(kind(step)) || !"OK".equals(step.status())) continue;
            ReportFormat.Details d = ReportFormat.split(step.details());
            String tool = line(d.technical(), "Tool: "), changed = line(d.technical(), "Changed: ");
            String path = block(d.reader(), "file_path"), file = path != null ? path.replaceAll("^.*[\\\\/]", "")
                    : changed != null ? changed : step.title();
            String how = changed != null ? "by a shell command" : tool == null ? "" : EDITING_CLAUDE.matcher(tool).matches() ? tool + " tool" : tool;
            String old = block(d.reader(), "old_string"), neu = block(d.reader(), "new_string"),
                    orig = block(d.reader(), "originalFile");
            List<String> before = null, after = null;
            int lineNo = 0;
            if ("Edit".equals(tool) && old != null && neu != null) {
                int i = orig != null && !old.isEmpty() ? orig.indexOf(old) : -1;
                if (i >= 0) {
                    int ls = orig.lastIndexOf('\n', i - 1) + 1, le = orig.indexOf('\n', i + old.length());
                    if (le < 0) le = orig.length();
                    lineNo = orig.substring(0, i).split("\n", -1).length;
                    before = List.of(orig.substring(ls, le).split("\n", -1));
                    after = List.of((orig.substring(ls, i) + neu + orig.substring(i + old.length(), le)).split("\n", -1));
                } else {
                    before = List.of(old.split("\n", -1));
                    after = List.of(neu.split("\n", -1));
                }
            }
            out.append("- `").append(file).append(lineNo > 0 ? ":" + lineNo : "").append("` · step ").append(n)
                    .append(how.isEmpty() ? "" : " · " + how).append('\n');
            if (before != null) {
                out.append("\n  ```diff\n");
                for (String l : before) out.append("  - ").append(l).append('\n');
                for (String l : after) out.append("  + ").append(l).append('\n');
                out.append("  ```\n\n");
            } else {
                out.append("  The lines before and after were not recorded.\n");
            }
        }
        return out.length() == 0 ? "" : "\n## Code changed during this investigation (recorded)\n\n"
                + "What the agent actually changed, in order, as recorded from its edits (not what it suggested).\n\n" + out;
    }

    /** Claude Code's own editing tools, named "Edit tool" and so on; IntelliJ's keep their tool name. */
    private static final Pattern EDITING_CLAUDE = Pattern.compile("^(Edit|Write|MultiEdit|NotebookEdit)$");

    /** A recorded argument or result value, with the lines after "  name:" that are indented further. */
    static String block(List<String> lines, String name) {
        Pattern key = Pattern.compile("^(\\s+)" + Pattern.quote(name) + ":(?: (.*))?$");
        for (int i = 0; i < lines.size(); i++) {
            String l0 = lines.get(i);
            java.util.regex.Matcher m = l0 == null ? null : key.matcher(l0);
            if (m == null || !m.matches()) continue;
            int ind = m.group(1).length();
            List<String> out = new java.util.ArrayList<>();
            if (m.group(2) != null) out.add(m.group(2));
            for (int j = i + 1; j < lines.size(); j++) {
                String l = lines.get(j) == null ? "" : lines.get(j);
                int li = l.length() - l.stripLeading().length();
                if (l.isBlank()) {
                    out.add("");
                    continue;
                }
                if (li <= ind) break;
                out.add(l.substring(Math.min(li, ind + 2)));
            }
            while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
            return String.join("\n", out);
        }
        return null;
    }

    static String line(List<String> lines, String prefix) {
        for (String l : lines) if (l != null && l.startsWith(prefix)) return l.substring(prefix.length()).strip();
        return null;
    }
}
