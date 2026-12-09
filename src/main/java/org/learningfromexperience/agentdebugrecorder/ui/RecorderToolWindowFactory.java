package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Agent Debug Recorder" tool window at the bottom, like IntelliJ's Profiler: the recording itself in tabs, under a
 * one-line status strip; with nothing recorded yet, the strip and the Recent reports only ({@link ToolWindowView}).
 * The recorder's actions are in its title bar.
 *
 * @author Ayan Dutta
 */
public final class RecorderToolWindowFactory implements ToolWindowFactory, DumbAware {

    /** The tool window's ID in plugin.xml. */
    public static final String ID = "AgentDebugRecorder";

    private static final List<String> TITLE_ACTIONS = List.of(
            "AgentDebugRecorder.OpenInEditor", "AgentDebugRecorder.OpenInWindow", "AgentDebugRecorder.StopRecording",
            "AgentDebugRecorder.OpenReports",
            "AgentDebugRecorder.SetUpClaude", "AgentDebugRecorder.CheckClaudeSetup");

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ToolWindowView view = new ToolWindowView(project);
        Content content = ContentFactory.getInstance().createContent(view.component(), "", false);
        content.setDisposer(view);
        toolWindow.getContentManager().addContent(content);

        ActionManager actions = ActionManager.getInstance();
        List<AnAction> titleActions = new ArrayList<>();
        for (String id : TITLE_ACTIONS) {
            AnAction action = actions.getAction(id);
            if (action != null) titleActions.add(action);
        }
        toolWindow.setTitleActions(titleActions);
        // PERF-3: in the tool window's ⋮ menu
        AnAction performance = actions.getAction("AgentDebugRecorder.LiveViewPerformance");
        if (performance != null) toolWindow.setAdditionalGearActions(new DefaultActionGroup(performance));
    }
}
