package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.Disposable;
import com.intellij.ide.ui.LafManagerListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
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
import java.time.ZoneId;

/**
 * The live view: the Eclipse plugin's Agent Activity page ({@code activity-app.js} from the shared report module) in
 * an embedded browser. Loaded once, then given the current model whenever the recording changes; every few seconds
 * also without a change, so a missed update is caught up.
 *
 * <p>The page's buttons reach IntelliJ through {@code window.adAction(name, a, b)} (v0.3-38), a {@link JBCefJSQuery}:
 * "stopRecording" (Stop Recording; "endInvestigation" until v0.3-40), "openReport" (Open report: this investigation's HTML report in the browser)
 * and "copyReportPath". The Eclipse page's other actions (stop and clean up, open a source line) are not offered here.
 * The call does not wait for IntelliJ; the page shows the result with its next update.
 */
final class ActivityPanel implements Disposable {

    private static final int TICK_MS = 1_000;
    private static final int REFRESH_TICKS = 5;

    /** Separates the action's name and its two arguments in the one string a JS query passes. */
    private static final String SEP = "\u0001";

    private final Project project;
    private final ActivityStore store;
    private final JBCefBrowser browser;
    private final JBCefJSQuery query;
    private final Timer timer;
    private long shownRevision = -1;
    private int ticks;

    ActivityPanel(@NotNull Project project) {
        this.project = project;
        this.store = RecorderService.getInstance(project).store();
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
                        "adLook(" + !JBColor.isBright() + ")", browser.getCefBrowser().getURL(), 0));
    }

    @NotNull JComponent component() {
        return browser.getComponent();
    }

    /** The page with its first model and {@code window.adAction}, which hands a button's action to {@link #action}. */
    private String page() {
        String html = ActivityApp.shell(!JBColor.isBright());
        String bridge = "window.adAction=function(n,a,b){var r=String(n)+'" + SEP + "'+String(a||'')+'" + SEP + "'+String(b||'');"
                + query.inject("r") + "return '';};";
        String start = "<script>" + bridge + update() + "</script>";
        int end = html.lastIndexOf("</body>");
        return end < 0 ? html + start : html.substring(0, end) + start + html.substring(end);
    }

    private String update() {
        return ActivityApp.update(withReport(store.current(), report()), store.droppedEvents(), ZoneId.systemDefault());
    }

    /** One of the page's actions, on the UI thread. Unknown names (the Eclipse page's own) do nothing. */
    private void action(@NotNull String request) {
        if (project.isDisposed()) return;
        String name = request.split(SEP, -1)[0];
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
                inv.skill(), inv.model(), inv.effort());
    }

    private void refresh() {
        long revision = store.revision();
        ticks++;
        if (revision == shownRevision && ticks % REFRESH_TICKS != 0) return;
        shownRevision = revision;
        browser.getCefBrowser().executeJavaScript(update(), browser.getCefBrowser().getURL(), 0);
    }

    @Override
    public void dispose() {
        timer.stop();
    }
}
