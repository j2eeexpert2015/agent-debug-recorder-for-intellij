package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.ui.jcef.JBCefApp;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.SwingConstants;
import java.util.ArrayList;
import java.util.List;

/** The "Agent Debug Recorder" tool window: the live view, and the recorder's actions in its title bar. */
public final class RecorderToolWindowFactory implements ToolWindowFactory, DumbAware {

    private static final List<String> TITLE_ACTIONS = List.of(
            "AgentDebugRecorder.Start", "AgentDebugRecorder.Finish",
            "AgentDebugRecorder.OpenReports", "AgentDebugRecorder.CopyClaudeHooks");

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        Content content;
        if (JBCefApp.isSupported()) {
            ActivityPanel panel = new ActivityPanel(RecorderService.getInstance(project).store());
            content = ContentFactory.getInstance().createContent(panel.component(), "", false);
            content.setDisposer(panel);
        } else {
            JBLabel message = new JBLabel(AgentDebugRecorderBundle.message("toolwindow.no.jcef"), SwingConstants.CENTER);
            content = ContentFactory.getInstance().createContent(message, "", false);
        }
        toolWindow.getContentManager().addContent(content);

        ActionManager actions = ActionManager.getInstance();
        List<AnAction> titleActions = new ArrayList<>();
        for (String id : TITLE_ACTIONS) {
            AnAction action = actions.getAction(id);
            if (action != null) titleActions.add(action);
        }
        toolWindow.setTitleActions(titleActions);
    }
}
