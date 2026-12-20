package org.learningfromexperience.agentdebugrecorder.startup;

import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.ProjectActivity;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeHookSettings;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupFlow;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupService;
import org.learningfromexperience.agentdebugrecorder.setup.SetupCheck;
import org.learningfromexperience.agentdebugrecorder.ui.ToolWindowIcon;

/**
 * Starts the hook receiver when a project opens, so agent hook events are received from the start. When the receiver
 * had to take a new port (the saved one was taken), and this project's Claude Code setup points at the old one, the
 * user is offered to update the setup. The file is never rewritten without asking.
 *
 * <p>{@link ProjectActivity} is the platform's current startup API. It is declared as a Kotlin suspend function, which
 * Java implements as a method with a {@link Continuation} parameter; the work here is quick (a small file read) and
 * never suspends, so it returns {@link Unit#INSTANCE}. It runs off the UI thread.
 */
public final class RecorderStartupActivity implements ProjectActivity {

    @Override
    public @Nullable Object execute(@NotNull Project project, @NotNull Continuation<? super Unit> continuation) {
        HookServer server = HookServer.getInstance();
        server.ensureStarted();
        org.learningfromexperience.agentdebugrecorder.setup.UninstallCleanup.getInstance();   // REC-221: listens for uninstall
        // the tool window button follows the recording state (v0.3-37); it changes on the UI thread only
        ApplicationManager.getApplication().invokeLater(() -> ToolWindowIcon.getInstance(project).start(), project.getDisposed());
        // A setup that points at an old port, or lacks hooks a newer version uses (v0.3-16: SessionEnd, StopFailure,
        // Notification), is offered an update; the file is never rewritten without asking.
        // REC-124: also when only the debugging skill is ours, unedited and older than the one Set Up writes now.
        if (!server.running()) return Unit.INSTANCE;
        ClaudeSetupService setup = ClaudeSetupService.getInstance(project);
        ClaudeHookSettings.State hooks = setup.inspect(server.port(), server.token());
        String message = null;
        if (hooks == ClaudeHookSettings.State.NEEDS_UPDATE)
            message = AgentDebugRecorderBundle.message(server.portChanged() ? "setup.port.changed" : "setup.hooks.outdated");
        else if (hooks == ClaudeHookSettings.State.CONFIGURED && setup.skillState() == SetupCheck.Skill.OLDER)
            message = AgentDebugRecorderBundle.message("setup.skill.outdated");
        if (message != null) {
            NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                    .createNotification(message, NotificationType.WARNING)
                    .addAction(NotificationAction.createSimpleExpiring(
                            AgentDebugRecorderBundle.message("setup.port.changed.action"),
                            () -> ClaudeSetupFlow.configure(project)))
                    .addAction(NotificationAction.createSimple(
                            AgentDebugRecorderBundle.message("setup.check.action"),
                            () -> ClaudeSetupFlow.check(project)))
                    .notify(project);
        }
        return Unit.INSTANCE;
    }
}
