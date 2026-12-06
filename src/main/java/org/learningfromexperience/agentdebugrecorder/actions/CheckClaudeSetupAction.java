package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupFlow;

/**
 * Check Agent Recording Setup (Claude Code) (REC-124, Ayan 6 Dec 2026): says whether this project's setup is fine,
 * without changing anything, so Set Up need not be run again just to find out.
 */
public final class CheckClaudeSetupAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) ClaudeSetupFlow.check(project);
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        e.getPresentation().setEnabled(e.getProject() != null);
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }
}
