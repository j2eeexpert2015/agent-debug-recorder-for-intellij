package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * Stop Recording (End Investigation until v0.3-40, Mark as Finished until v0.3-37; Ayan 3 Dec 15:35: the button ends
 * the recording, the agent's investigation goes on). Ends the recording now and writes its report one last time,
 * FINISHED if the agent answered, ENDED if not, with a last step "Recording stopped (from recorder - Stop Recording)".
 * Never touches the agent, the program or the debugger. The same red stop button, with the same name, is in the live
 * view (Ayan, 15:36: "button must look same"); only enabled while something is being recorded.
 */
public final class StopRecordingAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) RecorderService.getInstance(project).stopRecording();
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
