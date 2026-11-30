package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.DumbAwareAction;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;

import java.awt.datatransfer.StringSelection;

/**
 * Copies the Claude Code hook settings for this IDE to the clipboard. The user pastes them into the debugged project's
 * {@code .claude/settings.json} himself: the plugin never edits agent configuration files.
 */
public final class CopyClaudeHookConfigAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        HookServer server = HookServer.getInstance();
        server.ensureStarted();
        var group = NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder");
        if (!server.running()) {
            String why = server.problem() == null ? "" : server.problem();
            group.createNotification(AgentDebugRecorderBundle.message("notification.hooks.unavailable", why),
                    NotificationType.ERROR).notify(e.getProject());
            return;
        }
        CopyPasteManager.getInstance().setContents(new StringSelection(HookConfig.claudeCode(server.port(), server.token())));
        group.createNotification(AgentDebugRecorderBundle.message("notification.hooks.copied"), NotificationType.INFORMATION)
                .notify(e.getProject());
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }
}
