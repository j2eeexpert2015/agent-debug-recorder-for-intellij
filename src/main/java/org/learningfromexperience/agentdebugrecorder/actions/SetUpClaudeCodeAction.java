package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupFlow;

/**
 * Writes the recorder's Claude Code hooks into this project's {@code .claude/settings.local.json} after showing exactly
 * what changes (research: {@code docs/design/research/agent-setup.md}; decided by Ayan, 1 Dec 2026).
 */
public final class SetUpClaudeCodeAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project != null) ClaudeSetupFlow.configure(project);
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
