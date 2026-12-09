package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.ui.LiveView;

/**
 * PERF-3 (Ayan, 9 Dec 18:18; a notification since 19:03): how often the live view redrew itself during this recording
 * and in the last minute, how long that took, and which cost-saving parts are on, as an IntelliJ notification (also kept
 * in the Notifications list). While a recording runs, the page also writes the same numbers to idea.log once a minute ("live view:").
 */
public final class LiveViewPerformanceAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || LiveView.getInstance(project).showPerformance()) return;
        NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(AgentDebugRecorderBundle.message("perf.not.showing"), NotificationType.INFORMATION)
                .notify(project);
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
