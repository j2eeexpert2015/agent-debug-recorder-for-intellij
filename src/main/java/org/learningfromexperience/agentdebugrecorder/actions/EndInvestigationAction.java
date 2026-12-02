package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * End Investigation (was Mark as Finished, renamed in v0.3-38: Ayan, 2 Dec 16:56, the outcome may be finished or not):
 * ends the open investigation now and writes its report one last time, FINISHED if the agent answered, ENDED if not.
 * Only you know when you are done: the agent sends the same signal whether it asks you something or wraps up. Never
 * touches the agent, the program or the debugger. Also offered as a button inside the live view.
 */
public final class EndInvestigationAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) RecorderService.getInstance(project).endInvestigation();
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        ActivityStore.Investigation open = project == null ? null : RecorderService.getInstance(project).store().current();
        e.getPresentation().setEnabled(open != null && !open.finished());
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }
}
