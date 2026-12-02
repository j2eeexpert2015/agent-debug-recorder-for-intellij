package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupState;

import java.awt.datatransfer.StringSelection;

/**
 * Copies the Claude Code hook settings for this IDE to the clipboard: the manual fallback to Set Up Agent Recording (Claude Code), for
 * when the user prefers to edit the settings file himself. Same entries as the setup writes.
 */
public final class CopyClaudeHookConfigAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        HookServer server = HookServer.getInstance();
        server.ensureStarted();
        var group = NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder");
        if (!server.running()) {
            String why = server.problem() == null ? "" : server.problem();
            group.createNotification(AgentDebugRecorderBundle.message("notification.hooks.unavailable", why),
                    NotificationType.ERROR).notify(project);
            return;
        }
        String serverName = project == null ? HookConfig.DEFAULT_SERVER : ClaudeSetupState.getInstance(project).serverName();
        CopyPasteManager.getInstance().setContents(
                new StringSelection(HookConfig.claudeCode(server.port(), server.token(), serverName)));
        group.createNotification(AgentDebugRecorderBundle.message("notification.hooks.copied"), NotificationType.INFORMATION)
                .notify(project);
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }
}
