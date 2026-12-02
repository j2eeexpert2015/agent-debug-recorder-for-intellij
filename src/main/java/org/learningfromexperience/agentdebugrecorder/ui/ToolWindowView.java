package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BorderLayout;

/**
 * What the bottom tool window shows (1 Dec 2026, Ayan: "like the Profiler"). Nothing recorded yet: the status strip
 * with the Recent reports, as a home view. From the first recording on: the strip on one line and, below it, the
 * recording itself in tabs ({@link ActivityPanel}, the same page as the editor tab, the separate window and the
 * report). The embedded browser is created only when it is first needed.
 *
 * @author Ayan Dutta
 */
final class ToolWindowView implements Disposable {

    private final Project project;
    private final ActivityStore store;
    private final RecorderStatusPanel strip;
    private final JPanel root = new JPanel(new BorderLayout());
    private final Timer timer;
    private ActivityPanel page;

    ToolWindowView(@NotNull Project project) {
        this.project = project;
        this.store = RecorderService.getInstance(project).store();
        this.strip = new RecorderStatusPanel(project);
        Disposer.register(this, strip);
        root.add(strip.component(), BorderLayout.NORTH);
        refresh();
        timer = new Timer(1_000, e -> refresh());
        timer.start();
    }

    @NotNull JComponent component() {
        return root;
    }

    /** Shows the recording once there is one; until then the home view. On the UI thread. */
    private void refresh() {
        boolean recording = store.current() != null;
        if (recording && page == null) {
            page = new ActivityPanel(project);
            Disposer.register(this, page);
            root.add(page.component(), BorderLayout.CENTER);
            root.revalidate();
        }
        strip.compact(recording);
    }

    @Override
    public void dispose() {
        timer.stop();
    }
}
