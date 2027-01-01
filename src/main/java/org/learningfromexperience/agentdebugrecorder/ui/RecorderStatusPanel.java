package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityPage;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.ActionListener;
import java.nio.file.Path;
import java.util.List;

/**
 * The tool window's compact strip: whether a recording is running, where the program is, and a link to the full live
 * view in its editor tab. Plain Swing, so it needs no embedded browser. Updated once a second from the recording.
 * Below it, the newest reports of {@code debug-reports} (REC-7), each opened in the browser by a click; the folder is
 * read off the UI thread when a recording changes and every few seconds.
 */
final class RecorderStatusPanel implements Disposable {

    /** The report list is read again after this many one-second ticks even when nothing was recorded. */
    private static final int REPORTS_EVERY = 5;

    private final Project project;
    private final ActivityStore store;
    private final JPanel reports = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(8), 0));
    private List<Path> shownReports = List.of();
    private int ticks;
    private volatile boolean disposed;
    /** While the tool window shows a recording below the strip, the strip keeps to one line (no Recent reports). */
    private boolean compact;
    private final JPanel panel = new JPanel(new BorderLayout());
    private final JBLabel state = new JBLabel();
    private final JBLabel detail = new JBLabel();
    private final Timer timer;
    private long shownRevision = -1;
    /** Whether the strip shows recording on; it changes with the switch, not with the recording. */
    private @org.jetbrains.annotations.Nullable Boolean shownOn;
    /** REC-232: the cleared investigation the line was last drawn for. */
    private @org.jetbrains.annotations.Nullable String shownCleared;
    /** "Turn on", shown only while recording is turned off for this project (v0.3-40, REC-95). */
    private final ActionLink turnOn;

    RecorderStatusPanel(@NotNull Project project) {
        this.project = project;
        this.store = RecorderService.getInstance(project).store();
        state.setFont(state.getFont().deriveFont(java.awt.Font.BOLD));
        detail.setForeground(UIUtil.getContextHelpForeground());
        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        text.add(state);
        text.add(detail);
        JPanel links = new JPanel(new FlowLayout(FlowLayout.RIGHT, JBUI.scale(8), 0));
        links.setOpaque(false);
        // A typed variable picks the Java ActionListener constructor (ActionLink also has one taking a Kotlin function).
        ActionListener inEditor = e -> LiveView.getInstance(project).open();
        ActionListener inWindow = e -> LiveView.getInstance(project).openWindow();
        ActionListener switchOn = e -> {
            RecorderService.getInstance(project).recordingOn(true);
            refresh();
        };
        turnOn = new ActionLink(AgentDebugRecorderBundle.message("status.off.turn.on"), switchOn);
        turnOn.setVisible(false);
        links.add(turnOn);
        links.add(new ActionLink(AgentDebugRecorderBundle.message("liveview.open.editor.link"), inEditor));
        links.add(new ActionLink(AgentDebugRecorderBundle.message("liveview.open.window.link"), inWindow));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(text, BorderLayout.CENTER);
        top.add(links, BorderLayout.EAST);
        reports.setOpaque(false);
        reports.setBorder(JBUI.Borders.emptyTop(6));
        reports.setVisible(false);
        panel.add(top, BorderLayout.CENTER);
        panel.add(reports, BorderLayout.SOUTH);
        panel.setBorder(JBUI.Borders.empty(8, 12));
        refresh();
        loadReports();
        timer = new Timer(1_000, e -> tick());
        timer.start();
    }

    @NotNull JComponent component() {
        return panel;
    }

    /** One line only (a recording is shown below it), or the full home view with Recent reports. */
    void compact(boolean compact) {
        if (this.compact == compact) return;
        this.compact = compact;
        reports.setVisible(!compact && !shownReports.isEmpty());
        panel.setBorder(compact ? JBUI.Borders.empty(4, 12) : JBUI.Borders.empty(8, 12));
        panel.revalidate();
    }

    private void tick() {
        boolean changed = store.revision() != shownRevision;
        refresh();
        if (changed || ++ticks >= REPORTS_EVERY) loadReports();
    }

    /** Lists the report folder on a pooled thread, then shows the result on the UI thread. */
    private void loadReports() {
        ticks = 0;
        Path folder = RecorderService.getInstance(project).reportFolder();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            List<Path> newest = RecentReports.newest(folder, RecentReports.MAX);
            SwingUtilities.invokeLater(() -> showReports(newest));
        });
    }

    private void showReports(List<Path> newest) {
        if (disposed || newest.equals(shownReports)) return;
        shownReports = newest;
        reports.removeAll();
        if (!newest.isEmpty()) {
            JBLabel label = new JBLabel(AgentDebugRecorderBundle.message("status.recent.reports"));
            label.setForeground(UIUtil.getContextHelpForeground());
            reports.add(label);
            for (Path report : newest) {
                ActionListener browse = e -> BrowserUtil.browse(report.toUri().toString());
                ActionLink link = new ActionLink(report.getFileName().toString(), browse);
                link.setToolTipText(report.toString());
                reports.add(link);
            }
        }
        reports.setVisible(!newest.isEmpty() && !compact);
        reports.revalidate();
        reports.repaint();
    }

    private void refresh() {
        long revision = store.revision();
        boolean on = RecorderService.getInstance(project).recordingOn();
        String clearedId = LiveViewUpdates.getInstance(project).clearedId();
        if (revision == shownRevision && Boolean.valueOf(on).equals(shownOn) && java.util.Objects.equals(clearedId, shownCleared)) return;
        shownRevision = revision;
        shownOn = on;
        shownCleared = clearedId;
        turnOn.setVisible(!on);
        if (!on) {
            state.setText(AgentDebugRecorderBundle.message("status.off"));
            detail.setText(AgentDebugRecorderBundle.message("status.off.detail"));
            return;
        }
        ActivityStore.Investigation inv = store.current();
        if (inv == null || cleared(inv, clearedId)) {
            state.setText(AgentDebugRecorderBundle.message("status.not.recording"));
            detail.setText(AgentDebugRecorderBundle.message("status.not.recording.detail"));
            return;
        }
        String title = ActivityPage.title(inv);
        if (inv.finished()) {
            state.setText(AgentDebugRecorderBundle.message("status.finished", title));
            detail.setText(AgentDebugRecorderBundle.message("status.finished.detail", inv.steps().size()));
            return;
        }
        state.setText(AgentDebugRecorderBundle.message("status.recording", title));
        String program = inv.program();
        if (ActivityStore.PROGRAM_PAUSED.equals(program) && inv.programWhere() != null)
            detail.setText(AgentDebugRecorderBundle.message("status.paused", inv.programWhere(), inv.steps().size()));
        else if (ActivityStore.PROGRAM_RUNNING.equals(program))
            detail.setText(AgentDebugRecorderBundle.message("status.running", inv.steps().size()));
        else
            detail.setText(AgentDebugRecorderBundle.message("status.steps", inv.steps().size()));
    }

    @Override
    public void dispose() {
        disposed = true;
        timer.stop();
    }

    /**
     * REC-232: the line says "Not recording" for an investigation cleared in the live view, as when IntelliJ starts; only
     * a finished one (Clear is offered only then), so a running recording is never hidden.
     */
    static boolean cleared(@NotNull ActivityStore.Investigation inv, @org.jetbrains.annotations.Nullable String clearedId) {
        return inv.finished() && inv.id().equals(clearedId);
    }
}
