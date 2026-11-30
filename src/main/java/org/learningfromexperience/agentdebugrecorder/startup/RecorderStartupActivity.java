package org.learningfromexperience.agentdebugrecorder.startup;

import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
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
        if (server.running() && server.portChanged()
                && ClaudeSetupService.getInstance(project).inspect(server.port(), server.token())
                == ClaudeHookSettings.State.NEEDS_UPDATE) {
            NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                    .createNotification(AgentDebugRecorderBundle.message("setup.port.changed"), NotificationType.WARNING)
                    .addAction(NotificationAction.createSimpleExpiring(
                            AgentDebugRecorderBundle.message("setup.port.changed.action"),
                            () -> ClaudeSetupFlow.configure(project)))
                    .notify(project);
        }
        return Unit.INSTANCE;
    }
}
