package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.Disposer;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.Action;
import javax.swing.JComponent;

/**
 * The live view in a window of its own (Open in Separate Window), for example on a second monitor: the same page as
 * the tool window, the editor tab and the report. A non-modal IntelliJ dialog without buttons, the documented way for
 * a plugin to show its own window; IntelliJ remembers its size and place. Editor-tab APIs that open a file in a new
 * window are internal (docs/research/live-view-window.md).
 *
 * @author Ayan Dutta
 */
final class LiveViewWindow extends DialogWrapper {

    private final ActivityPanel page;

    LiveViewWindow(@NotNull Project project) {
        super(project, true, IdeModalityType.MODELESS);
        page = new ActivityPanel(RecorderService.getInstance(project).store());
        Disposer.register(getDisposable(), page);
        setTitle(AgentDebugRecorderBundle.message("liveview.window.title", project.getName()));
        setModal(false);
        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JComponent component = page.component();
        component.setPreferredSize(JBUI.size(1200, 760));
        return component;
    }

    /** No OK or Cancel: the window closes with its title bar. */
    @Override
    protected Action @NotNull [] createActions() {
        return new Action[0];
    }

    @Override
    protected @Nullable JComponent createSouthPanel() {
        return null;
    }

    @Override
    protected @NotNull String getDimensionServiceKey() {
        return "AgentDebugRecorder.LiveViewWindow";
    }
}
