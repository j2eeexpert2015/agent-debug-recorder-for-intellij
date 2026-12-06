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

    private static String line(List<String> lines, String prefix) {
        for (String l : lines) if (l != null && l.startsWith(prefix)) return l.substring(prefix.length()).strip();
        return null;
    }
}
