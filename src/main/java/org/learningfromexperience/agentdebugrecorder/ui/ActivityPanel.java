package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.Disposable;
import com.intellij.ide.ui.LafManagerListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.util.text.StringUtil;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.ui.JBColor;
import com.intellij.ui.jcef.JBCefBrowser;
import com.intellij.ui.jcef.JBCefBrowserBase;
import com.intellij.ui.jcef.JBCefJSQuery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.activity.ActivityApp;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The live view: the Eclipse plugin's Agent Activity page ({@code activity-app.js} from the shared report module) in
 * an embedded browser. Loaded once, then given the newest update script once a second when it changed. The script is
 * built by {@link LiveViewUpdates}, once per change, on a background thread, for all open views (REC-120). A view
 * that isn't showing (tool window hidden, editor tab in the background) does nothing and catches up when shown.
 *
 * <p>The page's buttons reach IntelliJ through {@code window.adAction(name, a, b)} (v0.3-38), a {@link JBCefJSQuery}:
 * "stopRecording" (Stop Recording; "endInvestigation" until v0.3-40), "openReport" (Open report: this investigation's HTML report in the browser),
 * "copyReportPath", and since REC-121 "openSource" (a {@code File.java:line} the agent named, opened in the editor), since
 * 0.5.8 "open" (a pause's {@code Class.method:line}: the class's file at that line) and
 * "copyText" (the Fix and verify section's Copy buttons), and since 0.5.14 (REC-232) "viewCleared" and "viewShown" (Clear and
 * Show the last one again: every other view of the project follows, and so does the status line above). The Eclipse page's stop and clean up is not offered here.
 * The call does not wait for IntelliJ; the page shows the result with its next update.
 */
final class ActivityPanel implements Disposable {

    private static final int TICK_MS = 1_000;

    private static final Logger LOG = Logger.getInstance(ActivityPanel.class);

    /** The open views, for "Live view performance" (PERF-3). */
    private static final List<ActivityPanel> OPEN = new CopyOnWriteArrayList<>();

    /** Separates the action's name and its two arguments in the one string a JS query passes. */
    private static final String SEP = "\u0001";

    private final Project project;
    private final ActivityStore store;
    private final JBCefBrowser browser;
    private final JBCefJSQuery query;
    private final Timer timer;
    private final LiveViewUpdates updates;
    /**
     * PERF-2 (Ayan, 9 Dec 16:13; docs/testing/performance.md): the page's cost-saving parts, each with a registry key that
     * is on by default. Read when the view opens: a change applies to a view opened afterwards.
     */
    static final String PERF_REDRAW_KEY = "agent.debug.recorder.perf.redraw.on.change";
    static final String PERF_TABS_KEY = "agent.debug.recorder.perf.visible.tab.only";
    static final String PERF_CALM_KEY = "agent.debug.recorder.perf.calm.animations";
    static final String PERF_HIDDEN_KEY = "agent.debug.recorder.perf.pause.hidden";

    /** Whether the view was showing at the last tick; the page is told when this changes (PERF-2 hid). */
    private boolean showing = true;
    /** The update this view shows; null until the first one is sent after the page. */
    private @Nullable LiveViewUpdates.Built shown;

    ActivityPanel(@NotNull Project project) {
        this.project = project;
        this.store = RecorderService.getInstance(project).store();
        this.updates = LiveViewUpdates.getInstance(project);
        this.browser = JBCefBrowser.createBuilder().build();
        Disposer.register(this, browser);
        // created before the page is loaded, so the page's script can call it from the start
        this.query = JBCefJSQuery.create((JBCefBrowserBase) browser);
        Disposer.register(this, query);
        query.addHandler(request -> {
            ApplicationManager.getApplication().invokeLater(() -> action(request), project.getDisposed());
            return null;
        });
        browser.loadHTML(page());
        timer = new Timer(TICK_MS, e -> refresh());
        timer.start();
        OPEN.add(this);
        // The page follows IntelliJ's theme when you change it, without loading again (adLook, taken over from Eclipse).
        ApplicationManager.getApplication().getMessageBus().connect(this).subscribe(LafManagerListener.TOPIC,
                (LafManagerListener) source -> browser.getCefBrowser().executeJavaScript(
                        "adLook(" + !JBColor.isBright() + ")", SCRIPT_URL, 0));
    }

    @NotNull JComponent component() {
        return browser.getComponent();
    }

    /** The page with its first model and {@code window.adAction}, which hands a button's action to {@link #action}. */
    private String page() {
        String html = ActivityApp.shell(!JBColor.isBright());
        String bridge = "window.adAction=function(n,a,b){var r=String(n)+'" + SEP + "'+String(a||'')+'" + SEP + "'+String(b||'');"
                + query.inject("r") + "return '';};";
        // REC-232: a view opened after Clear stays empty for the cleared investigation, like the others
        String cleared = updates.clearedId();
        String start = "<script>" + bridge + perf() + (cleared != null ? ActivityApp.clearedScript(cleared) : "") + update() + "</script>";
        int end = html.lastIndexOf("</body>");
        return end < 0 ? html + start : html.substring(0, end) + start + html.substring(end);
    }

    /** {@code window.AD_PERF}: which of the page's cost-saving parts are on (PERF-2). */
    static String perf() {
        return "window.AD_PERF={a:" + Registry.is(PERF_REDRAW_KEY, true) + ",b:" + Registry.is(PERF_TABS_KEY, true)
                + ",calm:" + Registry.is(PERF_CALM_KEY, true) + ",hid:" + Registry.is(PERF_HIDDEN_KEY, true) + "};";
    }

    /** The page's first model: the newest shared update when there is one (the timer catches up within a second). */
    private String update() {
        LiveViewUpdates.Built built = updates.latest();
        return built != null ? built.script() : updates.buildNow();
    }

    /** One of the page's actions, on the UI thread. Unknown names (the Eclipse page's own) do nothing. */
    private void action(@NotNull String request) {
        if (project.isDisposed()) return;
        String[] parts = request.split(SEP, -1);
        String name = parts[0];
        RecorderService recorder = RecorderService.getInstance(project);
        switch (name) {
            case "stopRecording" -> recorder.stopRecording();
            case "openReport" -> {
                Path file = report();
                if (file != null) BrowserUtil.browse(file.toUri().toString());
            }
            case "copyReportPath" -> {
                Path file = report();
                if (file != null) CopyPasteManager.getInstance().setContents(new StringSelection(file.toString()));
            }
            case "openSource" -> {
                if (parts.length > 2) SourceOpener.open(project, parts[1], parts[2]);
            }
            // 0.5.8: a pause's Class.method:line asks "open" with the class name (the page's name for it, shared with
            // Eclipse); until now nothing answered it, so the link showed a hand and did nothing
            case "open" -> {
                if (parts.length > 2 && !parts[1].isBlank()) SourceOpener.open(project, SourceOpener.classFile(parts[1]), parts[2]);
            }
            // PERF-3: the page's own redraw times, once a minute while a recording runs, for idea.log
            case "perfLog" -> {
                if (parts.length > 1) LOG.info(logLine(parts[1]));
            }
            // PERF-3: Live View Performance, shown by IntelliJ, outside the page (Ayan, 9 Dec 19:03)
            case "perfShow" -> {
                if (parts.length > 1) showPerformance(project, parts[1]);
            }
            case "copyText" -> {
                if (parts.length > 1) CopyPasteManager.getInstance().setContents(new StringSelection(parts[1]));
            }
            // REC-232: Clear in one view empties all of them; Show the last one again brings it back in all of them
            case "viewCleared" -> {
                if (parts.length > 1 && !parts[1].isBlank()) {
                    updates.cleared(parts[1]);
                    others(ActivityApp.clearedScript(parts[1]));
                }
            }
            case "viewShown" -> {
                if (parts.length > 1 && parts[1].equals(updates.clearedId())) {
                    updates.cleared(null);
                    others(ActivityApp.clearedScript(null));
                }
            }
            default -> { }
        }
    }

    /**
     * The report of the investigation shown: the store has it once the investigation ended; while it is open, the
     * recorder knows the file it wrote at the agent's answer (v0.3-38: Open report as soon as there is one).
     */
    private @Nullable Path report() {
        ActivityStore.Investigation inv = store.current();
        if (inv != null && inv.reportFile() != null) return Path.of(inv.reportFile());
        return inv == null ? null : RecorderService.getInstance(project).currentReport();
    }

    /** The investigation with its report file filled in when the store does not have it yet. */
    static @Nullable ActivityStore.Investigation withReport(@Nullable ActivityStore.Investigation inv, @Nullable Path report) {
        if (inv == null || inv.reportFile() != null || report == null) return inv;
        return new ActivityStore.Investigation(inv.id(), inv.mode(), inv.client(), inv.request(), inv.requestExact(),
                inv.startedAt(), inv.steps(), inv.droppedSteps(), inv.outcome(), inv.conclusion(), inv.cleanup(),
                report.toString(), inv.finishedAt(), inv.program(), inv.programWhere(), inv.lastActivity(), inv.analysis(),
                inv.skill(), inv.model(), inv.effort(), inv.usage());
    }

    /**
     * The name script errors are reported under. Not {@code getCefBrowser().getURL()}: with the browser in its own
     * process (IntelliJ 2026), that is a blocking call to that process, and done on every refresh it froze IntelliJ's
     * UI thread for 8-9 s while the browser process was busy (freeze dumps of 4 Dec 23:38 and 23:39).
     */
    private static final String SCRIPT_URL = "agent-debug-recorder-live-view";

    /**
     * Once a second, on the UI thread: only hands over a script built elsewhere. Hidden: no work at all. The same text
     * as shown already: not sent again.
     */
    private void refresh() {
        boolean now = browser.getComponent().isShowing();
        if (now != showing) {
            showing = now;
            // PERF-2 hid: hidden, the page stops its clock and animations; shown again, it catches up at once
            browser.getCefBrowser().executeJavaScript("window.adShown&&adShown(" + now + ")", SCRIPT_URL, 0);
        }
        if (!now) return;
        updates.requestIfStale();
        LiveViewUpdates.Built built = updates.latest();
        if (built == null || built == shown) return;
        boolean same = shown != null && built.script().equals(shown.script());
        shown = built;
        if (!same) browser.getCefBrowser().executeJavaScript(built.script(), SCRIPT_URL, 0);
    }

    /** REC-232: runs a script in the project's other open views; one that is hidden runs it too, so it is right when shown. */
    private void others(@NotNull String script) {
        for (ActivityPanel panel : OPEN)
            if (panel != this && panel.project == project) panel.browser.getCefBrowser().executeJavaScript(script, SCRIPT_URL, 0);
    }

    /** The page's line for the log: one line, printable characters only, at most 500 of them. */
    static @NotNull String logLine(@NotNull String text) {
        String line = text.replaceAll("[\\p{Cntrl}]", " ").strip();
        return line.length() > 500 ? line.substring(0, 500) + "\u2026" : line;
    }

    /**
     * PERF-3: asks the first of the project's views that is showing for its numbers; the page answers with "perfShow".
     * False when none is showing.
     */
    static boolean askPerformance(@NotNull Project project) {
        for (ActivityPanel panel : OPEN) {
            if (panel.project != project || !panel.browser.getComponent().isShowing()) continue;
            panel.browser.getCefBrowser().executeJavaScript("window.adPerfShow&&adPerfShow()", SCRIPT_URL, 0);
            return true;
        }
        return false;
    }

    /** The page's numbers as a notification: kept in IntelliJ's Notifications list, where they can be read again. */
    private static void showPerformance(@NotNull Project project, @NotNull String text) {
        String body = StringUtil.escapeXmlEntities(text.length() > 1_000 ? text.substring(0, 1_000) : text).replace("\n", "<br>");
        NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(AgentDebugRecorderBundle.message("perf.title"), body, NotificationType.INFORMATION)
                .notify(project);
    }

    @Override
    public void dispose() {
        OPEN.remove(this);
        timer.stop();
    }
}
