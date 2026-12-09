package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.Disposable;
import com.intellij.ide.ui.LafManagerListener;
import com.intellij.openapi.application.ApplicationManager;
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

/**
 * The live view: the Eclipse plugin's Agent Activity page ({@code activity-app.js} from the shared report module) in
 * an embedded browser. Loaded once, then given the newest update script once a second when it changed. The script is
 * built by {@link LiveViewUpdates}, once per change, on a background thread, for all open views (REC-120). A view
 * that isn't showing (tool window hidden, editor tab in the background) does nothing and catches up when shown.
 *
 * <p>The page's buttons reach IntelliJ through {@code window.adAction(name, a, b)} (v0.3-38), a {@link JBCefJSQuery}:
 * "stopRecording" (Stop Recording; "endInvestigation" until v0.3-40), "openReport" (Open report: this investigation's HTML report in the browser),
 * "copyReportPath", and since REC-121 "openSource" (a {@code File.java:line} the agent named, opened in the editor) and
 * "copyText" (the Fix and verify section's Copy buttons). The Eclipse page's stop and clean up is not offered here.
 * The call does not wait for IntelliJ; the page shows the result with its next update.
 */
final class ActivityPanel implements Disposable {

    private static final int TICK_MS = 1_000;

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
        String start = "<script>" + bridge + perf() + update() + "</script>";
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
                if (file != null) BrowserUtil.browse(file.toFile());
            }
            case "copyReportPath" -> {
                Path file = report();
                if (file != null) CopyPasteManager.getInstance().setContents(new StringSelection(file.toString()));
            }
            case "openSource" -> {
                if (parts.length > 2) SourceOpener.open(project, parts[1], parts[2]);
            }
            case "copyText" -> {
                if (parts.length > 1) CopyPasteManager.getInstance().setContents(new StringSelection(parts[1]));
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

    @Override
    public void dispose() {
        timer.stop();
    }
}
