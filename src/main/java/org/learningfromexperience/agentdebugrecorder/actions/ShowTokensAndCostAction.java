package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookProtocol;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;
import org.learningfromexperience.agentdebugrecorder.setup.SettingsFile;
import org.learningfromexperience.agentdebugrecorder.setup.StrictJson;
import org.learningfromexperience.agentdebugrecorder.setup.TelemetrySettings;

import java.io.IOException;
import java.nio.file.Path;

/**
 * REC-162 (Ayan, 7 Dec 18:11, option A): turns the agent's tokens and cost in the recording on or off. On: after asking,
 * Claude Code's telemetry is set up in the user settings (the only place Claude Code takes it from, besides the
 * environment) to send its model-call events to this IDE; off: those entries are taken out again. The token is written
 * to the file but never shown.
 */
public final class ShowTokensAndCostAction extends DumbAwareAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        var group = NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder");
        HookServer server = HookServer.getInstance();
        server.ensureStarted();
        if (!server.running()) {
            group.createNotification(AgentDebugRecorderBundle.message("notification.hooks.unavailable",
                    server.problem() == null ? "" : server.problem()), NotificationType.ERROR).notify(project);
            return;
        }
        Path file = TelemetrySettings.userSettings();
        try {
            SettingsFile.Snapshot snapshot = SettingsFile.read(file);
            boolean on = TelemetrySettings.isOn(snapshot.text());
            int answer = Messages.showYesNoDialog(project,
                    AgentDebugRecorderBundle.message(on ? "tokens.off.question" : "tokens.on.question", file.toString()),
                    AgentDebugRecorderBundle.message("tokens.title"),
                    AgentDebugRecorderBundle.message(on ? "tokens.off.ok" : "tokens.on.ok"), Messages.getCancelButton(),
                    Messages.getQuestionIcon());
            if (answer != Messages.YES) return;
            TelemetrySettings.Plan plan = on ? TelemetrySettings.turnOff(snapshot.text())
                    : TelemetrySettings.turnOn(snapshot.text(), HookProtocol.otelLogsUrl(server.port()),
                    HookProtocol.TOKEN_HEADER, server.token());
            if (plan.refused() != null) {
                Messages.showInfoMessage(project, plan.refused(), AgentDebugRecorderBundle.message("tokens.title"));
                return;
            }
            if (plan.newText() != null) SettingsFile.replace(snapshot, plan.newText());
            group.createNotification(AgentDebugRecorderBundle.message(on ? "tokens.off.done" : "tokens.on.done"),
                    NotificationType.INFORMATION).notify(project);
        } catch (StrictJson.Problem | IOException problem) {
            Messages.showErrorDialog(project, AgentDebugRecorderBundle.message("tokens.failed", file.toString(),
                    problem.getMessage() == null ? problem.getClass().getSimpleName() : problem.getMessage()),
                    AgentDebugRecorderBundle.message("tokens.title"));
        }
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }
}
