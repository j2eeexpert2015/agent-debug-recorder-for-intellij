package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * Mark as Finished (Ayan, 1 Dec 2026 23:10): ends the open investigation now and writes its report one last time, as
 * finished. Only you know when you are done: Claude sends the same signal whether it asks you something or wraps up.
 * Never touches the program or the debugger.
 */
public final class MarkFinishedAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) RecorderService.getInstance(project).markFinished();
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
