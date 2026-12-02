package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.Disposable;
import com.intellij.ide.ui.LafManagerListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.ui.JBColor;
import com.intellij.ui.jcef.JBCefBrowser;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityApp;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.time.ZoneId;

/**
 * The live view: the Eclipse plugin's Agent Activity page ({@code activity-app.js} from the shared report module) in
 * an embedded browser. Loaded once, then given the current model whenever the recording changes; every few seconds
 * also without a change, so a missed update is caught up.
 */
final class ActivityPanel implements Disposable {

    private static final int TICK_MS = 1_000;
    private static final int REFRESH_TICKS = 5;

    private final ActivityStore store;
    private final JBCefBrowser browser;
    private final Timer timer;
    private long shownRevision = -1;
    private int ticks;

    ActivityPanel(@NotNull ActivityStore store) {
        this.store = store;
        this.browser = JBCefBrowser.createBuilder().build();
        Disposer.register(this, browser);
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

    /** The page with its first model; actions of the Eclipse view (stop, open source) are not offered here yet. */
    private String page() {
        String html = ActivityApp.shell(!JBColor.isBright());
        String start = "<script>window.adAction=function(){return '';};" + update() + "</script>";
        int end = html.lastIndexOf("</body>");
        return end < 0 ? html + start : html.substring(0, end) + start + html.substring(end);
    }

    private String update() {
        return ActivityApp.update(store.current(), store.droppedEvents(), ZoneId.systemDefault());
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
