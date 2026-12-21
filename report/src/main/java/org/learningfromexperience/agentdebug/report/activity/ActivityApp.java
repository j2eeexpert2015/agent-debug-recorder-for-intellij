package org.learningfromexperience.agentdebug.report.activity;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.learningfromexperience.agentdebug.report.Redaction;
import org.learningfromexperience.agentdebug.report.ReportFiles;
import org.learningfromexperience.agentdebug.report.format.Json;

/**
 * The Agent Activity page and the HTML report drawn by one script (Ayan, 29 Nov 2026: "it would go as an activity as
 * well as HTML report"). The layout was settled in the live mockups of 29 Nov (docs/design/activity-layout.md):
 * the status line and the prompt at the top; on the left the Timeline (one block per stage, the current pause
 * blinking, the conclusion open at the end); on the right the agent diagram (Agent, MCP server, Eclipse plugin,
 * Target VM, live) with its call log beside it, and the Runtime sequence (Pauses / Call path) below them. A click on
 * a block, a box or a call-log row opens a movable, resizable popup with the details; a call-log row also marks its
 * Timeline block. After the finish, the call log's replay goes back through the run and moves the whole page.
 *
 * <p>Java only turns an {@link ActivityStore.Investigation} into a JSON model ({@link #model}); the page draws
 * everything from it ({@code activity-app.js}, {@code activity-app.css}, next to this class).
 * <ul>
 *   <li>Agent Activity view: {@link #shell} once, then {@link #update} ({@code adUpdate(model)}) on every change.
 *       The page calls back into Eclipse through {@code adAction} (open, openReport, stop, theme), as before.</li>
 *   <li>HTML report: {@link #report}, one self-contained file with the final model in it. Without a script (a mail
 *       preview), a {@code noscript} block shows the earlier report page ({@link ActivityPage#report}), so the
 *       report still reads and the trials' REPORT CHECK still finds the request, the conclusion and the cleanup.</li>
 * </ul>
 *
 * @author Ayan Dutta
 */
public final class ActivityApp {

    private ActivityApp() {
    }

    /** Inter (UI) and JetBrains Mono (code) as IntelliJ uses them, Latin subset, SIL Open Font License 1.1 (fonts/*-OFL.txt). */
    static final String[][] FONTS = { // declared before CSS: static fields are set in this order
            {"Inter", "400", "inter-400.woff2"}, {"Inter", "500", "inter-500.woff2"}, {"Inter", "600", "inter-600.woff2"},
            {"Inter", "700", "inter-700.woff2"}, {"JetBrains Mono", "400", "jetbrains-mono-400.woff2"},
            {"JetBrains Mono", "600", "jetbrains-mono-600.woff2"}, {"JetBrains Mono", "700", "jetbrains-mono-700.woff2"}};

    /**
     * The page's styles: the embedded fonts, the shared page (activity-app.css, as in the Eclipse plugin), then the
     * IntelliJ layer on top (activity-intellij.css: IntelliJ's backgrounds and fonts; Ayan, 2 Dec 2026).
     */
    private static final String CSS = fonts() + resource("activity-app.css") + resource("activity-intellij.css");
    private static final String SCRIPT = resource("activity-app.js");

    /** The view's page, loaded once; light unless the user chose dark. Filled by {@link #update}. */
    public static String shell(boolean dark) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>" + CSS + "</style></head><body"
                + (dark ? "" : " class=\"light\"") + ">" + body() + "<script>" + SCRIPT + "</script></body></html>";
    }

    /**
     * REC-232: the script that tells a live view that the investigation with this id was cleared in another view, or,
     * with null, that it was shown again. A view showing another investigation ignores it.
     */
    public static String clearedScript(String id) {
        if (id == null) return "window.adShowLast&&adShowLast();";
        StringBuilder o = new StringBuilder("window.adCleared&&adCleared(");
        string(o, id);
        return o.append(");").toString();
    }

    /** The script call that shows this state of the investigation (no investigation yet: a waiting page). */
    public static String update(ActivityStore.Investigation inv, long droppedEvents, ZoneId zone) {
        return "adUpdate(" + model(inv, droppedEvents, true, null) + ");";
    }

    /**
     * The debugging session report: one file, nothing loaded from anywhere. Light, with a Dark button.
     *
     * @param product shown next to "Debugging session report" (the report setting's project name)
     */
    public static String report(ActivityStore.Investigation inv, long droppedEvents, ZoneId zone, String product) {
        return report(inv, droppedEvents, zone, product, false);
    }

    /**
     * The debugging session report in the IDE's look (1 Dec 2026, Ayan: the report follows Eclipse's theme): dark when
     * {@code dark}, light otherwise; its button switches it either way.
     */
    public static String report(ActivityStore.Investigation inv, long droppedEvents, ZoneId zone, String product,
                                boolean dark) {
        boolean ij = ActivityKinds.applies(inv);
        String home = System.getProperty("user.home");
        String page = report0(inv, droppedEvents, zone, product, dark, ij ? home : null);
        // REC-226: an IntelliJ recording's report does not show the user's home folder (it holds the user name)
        return ij ? Redaction.hideHome(page, home) : page;
    }

    /** REC-229: the user name is written as %USERNAME% (or $USER) in what was recorded only, never in the page's own code. */
    private static String report0(ActivityStore.Investigation inv, long droppedEvents, ZoneId zone, String product,
                                  boolean dark, String home) {
        String legacy = ActivityPage.report(inv, droppedEvents, zone, product);
        String title = between(legacy, "<title>", "</title>");
        // REC-160: IntelliJ recordings say their kind first: "Debug: ShopFlow - ..." or "Fix: ShopFlow - ..."
        String kind = ActivityPage.reportKind(inv);
        if (kind != null) title = (ReportFiles.FIX.equals(kind) ? "Fix: " : "Debug: ") + title.replaceFirst("^Debugging ", "");
        String legacyCss = between(legacy, "<style>", "</style>");
        int bodyStart = legacy.indexOf('>', legacy.indexOf("<body")) + 1;
        String legacyBody = legacy.substring(bodyStart, legacy.lastIndexOf("</body>"))
                .replaceAll("(?s)<script>.*?</script>", "");
        return "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>" + hide(title, home) + "</title>"
                + "<style>" + CSS + "</style></head><body" + (dark ? "" : " class=\"light\"") + ">" + body()
                + "<noscript><style>" + legacyCss + "</style><div class=\"report dark\">" + hide(legacyBody, home) + "</div></noscript>"
                + "<script>window.AD_MODEL=" + hide(model(inv, droppedEvents, false, product), home) + ";" + SCRIPT + "</script>"
                + "</body></html>";
    }

    /** REC-226, REC-229: the home folder first (as %USERPROFILE%), then the user name left elsewhere. */
    private static String hide(String text, String home) {
        return home == null ? text : Redaction.hideUser(Redaction.hideHome(text, home), home);
    }

    private static String body() {
        return "<div id=\"top\"></div><main id=\"app\"></main><div id=\"pop\" role=\"dialog\"></div>";
    }

    /**
     * The page's model, as JSON (every {@code <} written as {@code <}, so it is safe inside a script):
     * the investigation's identity, the agent's details, its steps (kind, title, status, details lines, start and
     * end as epoch milliseconds; a step still running has no end), the outcome, conclusion, cleanup and the agent's
     * structured findings, and what Eclipse sees of the program now.
     */
    static String model(ActivityStore.Investigation inv, long droppedEvents, boolean live, String product) {
        StringBuilder o = new StringBuilder("{");
        field(o, "live", live);
        field(o, "dropped", droppedEvents);
        if (product != null) field(o, "product", product);
        if (inv == null) {
            field(o, "none", true);
            return close(o);
        }
        field(o, "id", inv.id());
        field(o, "mode", inv.mode());
        field(o, "client", inv.client());
        field(o, "request", inv.request());
        field(o, "requestExact", inv.requestExact());
        field(o, "skill", inv.skill());
        field(o, "model", inv.model());
        field(o, "effort", inv.effort());
        // REC-162: the agent's model usage, from Claude Code's telemetry (a JSON object), when the recording has it
        if (inv.usage() != null) {
            try {
                field(o, "usage", Json.parse(inv.usage()));
            } catch (RuntimeException unreadable) {
                // not shown
            }
        }
        field(o, "title", ActivityPage.title(inv));
        field(o, "startedAt", epoch(inv.startedAt()));
        if (inv.finished()) field(o, "finishedAt", Math.max(epoch(inv.finishedAt()), epoch(inv.startedAt())));
        field(o, "outcome", inv.outcome());
        field(o, "conclusion", inv.conclusion());
        o.append("\"cleanup\":");
        value(o, inv.cleanup() == null ? List.of() : inv.cleanup());
        o.append(',');
        if (inv.analysis() != null) {
            Object analysis;
            try {
                analysis = Json.parse(inv.analysis());
            } catch (RuntimeException unreadable) {
                analysis = null;
            }
            if (analysis != null) {
                o.append("\"analysis\":");
                value(o, analysis);
                o.append(',');
            }
        }
        field(o, "program", inv.program());
        field(o, "programWhere", inv.programWhere());
        // When the last event arrived: only for the live view (a report rebuilt from its events must come out the same).
        if (live) field(o, "lastActivity", epoch(inv.lastActivity()));
        field(o, "hasReport", live && inv.reportFile() != null);
        // The report file, for the end notice's Open and Copy path (activity-app-24); only live, never inside a report.
        if (live && inv.reportFile() != null) field(o, "reportPath", inv.reportFile());
        field(o, "droppedSteps", inv.droppedSteps());
        // fix3c: REC-133 and REC-135 for the drawn report and the live view (before, only the no-script fallback and the
        // Markdown had them): how the agent reached IntelliJ's MCP server and why calls were refused, from the recorded calls
        ActivityPage.McpMode mcp = ActivityPage.mcpMode(inv.steps());
        if (mcp != null) {
            field(o, "mcpMode", mcp.mode());
            field(o, "mcpFirstStep", mcp.firstStep());
            field(o, "mcpRouter", mcp.router());
            field(o, "mcpDirect", mcp.direct());
        }
        long refused = inv.steps().stream().filter(s -> "FAILED".equals(s.status())).count();
        if (refused > 0) {
            field(o, "refusedCount", refused);
            field(o, "refusedCauses", ActivityPage.refusalSummary(inv.steps()));
            // REC-153 (P9): each refused call for the chip's list (step number, cause, meaning; title from the step)
            List<Object> list = new ArrayList<>();
            for (ActivityPage.Refusal f : ActivityPage.refusals(inv.steps()))
                list.add(Map.of("n", f.n(), "cause", f.cause(), "meaning", f.meaning()));
            field(o, "refusals", list);
        }
        o.append("\"steps\":[");
        boolean first = true;
        for (ActivityStore.Step s : inv.steps()) {
            if (!first) o.append(',');
            first = false;
            StringBuilder step = new StringBuilder("{");
            field(step, "kind", s.kind());
            field(step, "title", s.title());
            field(step, "status", s.status());
            field(step, "ms", s.durationMs());
            field(step, "start", epoch(s.startedAt()));
            if (!s.running()) field(step, "end", epoch(s.finishedAt()));
            step.append("\"details\":");
            value(step, s.details() == null ? List.of() : s.details());
            o.append(step).append('}');
        }
        o.append("],");
        return close(o);
    }

    private static String close(StringBuilder o) {
        if (o.charAt(o.length() - 1) == ',') o.setLength(o.length() - 1);
        return o.append('}').toString();
    }

    private static void field(StringBuilder o, String name, Object v) {
        if (v == null) return;
        string(o, name);
        o.append(':');
        value(o, v);
        o.append(',');
    }

    private static void value(StringBuilder o, Object v) {
        if (v == null) o.append("null");
        else if (v instanceof Boolean || v instanceof Integer || v instanceof Long) o.append(v);
        else if (v instanceof Number n) {
            double d = n.doubleValue();
            o.append(Double.isFinite(d) ? (d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d)) : "null");
        } else if (v instanceof Map<?, ?> m) {
            o.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) o.append(',');
                first = false;
                string(o, String.valueOf(e.getKey()));
                o.append(':');
                value(o, e.getValue());
            }
            o.append('}');
        } else if (v instanceof List<?> l) {
            o.append('[');
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) o.append(',');
                value(o, l.get(i));
            }
            o.append(']');
        } else string(o, String.valueOf(v));
    }

    /** A JSON string that is also safe in an HTML script element: {@code <}, {@code >}, {@code &} and the line separators escaped. */
    static void string(StringBuilder o, String text) {
        o.append('"');
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> o.append("\\\"");
                case '\\' -> o.append("\\\\");
                case '\n' -> o.append("\\n");
                case '\r' -> o.append("\\r");
                case '\t' -> o.append("\\t");
                case '<' -> o.append("\\u003c");
                case '>' -> o.append("\\u003e");
                case '&' -> o.append("\\u0026");
                case ' ' -> o.append("\\u2028");
                case ' ' -> o.append("\\u2029");
                default -> {
                    if (c < 0x20) o.append(String.format("\\u%04x", (int) c));
                    else o.append(c);
                }
            }
        }
        o.append('"');
    }

    private static long epoch(String isoInstant) {
        try {
            return isoInstant == null ? 0 : Instant.parse(isoInstant).toEpochMilli();
        } catch (RuntimeException unparsable) {
            return 0;
        }
    }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        int b = a < 0 ? -1 : text.indexOf(to, a + from.length());
        return a < 0 || b < 0 ? "" : text.substring(a + from.length(), b);
    }

    /** The fonts inside the page, so the live view and every report file show them with nothing installed or downloaded. */
    private static String fonts() {
        StringBuilder css = new StringBuilder();
        for (String[] f : FONTS)
            css.append("@font-face{font-family:'").append(f[0]).append("';font-style:normal;font-weight:").append(f[1])
                    .append(";font-display:block;src:url(data:font/woff2;base64,")
                    .append(java.util.Base64.getEncoder().encodeToString(bytes("fonts/" + f[2]))).append(") format('woff2')}\n");
        return css.toString();
    }

    private static byte[] bytes(String name) {
        try (InputStream in = ActivityApp.class.getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("Missing resource " + name + " next to " + ActivityApp.class.getName());
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String resource(String name) {
        try (InputStream in = ActivityApp.class.getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("Missing resource " + name + " next to " + ActivityApp.class.getName());
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
