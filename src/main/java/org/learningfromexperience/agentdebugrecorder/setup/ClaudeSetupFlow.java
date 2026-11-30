package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The steps of Set Up Claude Code and Remove Claude Code Setup: read in the background, ask on the UI thread, write in
 * the background, then tell the user. Nothing is written before the user confirms.
 */
public final class ClaudeSetupFlow {

    private static final String GROUP = "Agent Debug Recorder";

    private ClaudeSetupFlow() {
    }

    /** Set Up Claude Code: preview, confirm, write. */
    public static void configure(@NotNull Project project) {
        start(project, ClaudeSetupService.Operation.CONFIGURE);
    }

    /** Remove Claude Code Setup: confirm, then take only the recorder's hooks out. */
    public static void remove(@NotNull Project project) {
        start(project, ClaudeSetupService.Operation.REMOVE);
    }

    private static void start(Project project, ClaudeSetupService.Operation operation) {
        ClaudeSetupService service = ClaudeSetupService.getInstance(project);
        Path root = service.root();
        if (root == null) {
            Messages.showErrorDialog(project, AgentDebugRecorderBundle.message("setup.no.folder"),
                    AgentDebugRecorderBundle.message("setup.dialog.title"));
            return;
        }
        new Task.Backgroundable(project, AgentDebugRecorderBundle.message("setup.progress.read"), true) {
            private ClaudeSetupService.Preview preview;
            private String receiverProblem;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                HookServer server = HookServer.getInstance();
                server.ensureStarted();
                if (operation == ClaudeSetupService.Operation.CONFIGURE && !server.running()) {
                    receiverProblem = server.problem() == null ? "" : server.problem();
                    return;
                }
                preview = service.prepare(operation, root, server.port(), server.token());
            }

            @Override
            public void onSuccess() {
                if (project.isDisposed()) return;
                if (receiverProblem != null) {
                    error(project, AgentDebugRecorderBundle.message("notification.hooks.unavailable", receiverProblem));
                    return;
                }
                if (preview.problem() != null) {
                    error(project, preview.problem());
                    return;
                }
                if (operation == ClaudeSetupService.Operation.CONFIGURE) confirmConfigure(project, preview);
                else confirmRemove(project, preview);
            }
        }.queue();
    }

    private static void confirmConfigure(Project project, ClaudeSetupService.Preview preview) {
        ClaudeSetupService service = ClaudeSetupService.getInstance(project);
        String serverName = ClaudeSetupState.getInstance(project).serverName();
        ClaudeHookSettings.Plan first = ClaudeSetupService.plan(preview, serverName);
        if (first.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", first.problem()));
            return;
        }
        ClaudeSetupDialog dialog = new ClaudeSetupDialog(project, preview, serverName, service.lastHook());
        if (!dialog.showAndGet()) return;
        String chosen = dialog.serverName();
        ClaudeHookSettings.Plan plan = dialog.plan();
        if (plan.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", plan.problem()));
            return;
        }
        write(project, preview, plan, chosen);
    }

    private static void confirmRemove(Project project, ClaudeSetupService.Preview preview) {
        ClaudeHookSettings.Plan plan = ClaudeSetupService.plan(preview, ClaudeSetupState.getInstance(project).serverName());
        if (plan.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", plan.problem()));
            return;
        }
        if (!plan.writes()) {
            Messages.showInfoMessage(project, AgentDebugRecorderBundle.message("setup.remove.nothing"),
                    AgentDebugRecorderBundle.message("setup.remove.title"));
            return;
        }
        int answer = Messages.showOkCancelDialog(project,
                AgentDebugRecorderBundle.message("setup.remove.confirm", preview.file().toString()),
                AgentDebugRecorderBundle.message("setup.remove.title"),
                AgentDebugRecorderBundle.message("setup.remove.ok"), Messages.getCancelButton(),
                Messages.getQuestionIcon());
        if (answer != Messages.OK) return;
        write(project, preview, plan, ClaudeSetupState.getInstance(project).serverName());
    }

    /** Writes after one more check on the UI thread: the file must not be open with unsaved changes. */
    private static void write(Project project, ClaudeSetupService.Preview preview, ClaudeHookSettings.Plan plan,
                              String serverName) {
        if (!plan.writes()) {
            if (preview.operation() == ClaudeSetupService.Operation.CONFIGURE)
                ClaudeSetupState.getInstance(project).serverName(serverName);
            show(project, AgentDebugRecorderBundle.message("setup.done.unchanged", preview.root().toString()),
                    NotificationType.INFORMATION);
            return;
        }
        VirtualFile open = LocalFileSystem.getInstance().findFileByNioFile(preview.file());
        if (open != null && FileDocumentManager.getInstance().isFileModified(open)) {
            error(project, AgentDebugRecorderBundle.message("setup.unsaved"));
            return;
        }
        new Task.Backgroundable(project, AgentDebugRecorderBundle.message("setup.progress.write"), false) {
            private String failure;
            private boolean changed;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                HookServer server = HookServer.getInstance();
                if (preview.operation() == ClaudeSetupService.Operation.CONFIGURE
                        && (server.port() != preview.port() || !server.token().equals(preview.token()))) {
                    changed = true;
                    return;
                }
                try {
                    ClaudeSetupService.getInstance(project).apply(preview, plan, serverName);
                } catch (SettingsFile.Changed e) {
                    changed = true;
                } catch (IOException e) {
                    failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
            }

            @Override
            public void onSuccess() {
                if (project.isDisposed()) return;
                if (changed) {
                    error(project, AgentDebugRecorderBundle.message("setup.changed"));
                } else if (failure != null) {
                    error(project, AgentDebugRecorderBundle.message("setup.failed", failure));
                } else if (preview.operation() == ClaudeSetupService.Operation.CONFIGURE) {
                    show(project, AgentDebugRecorderBundle.message("setup.done", preview.root().toString()),
                            NotificationType.INFORMATION);
                } else {
                    show(project, AgentDebugRecorderBundle.message("setup.removed"), NotificationType.INFORMATION);
                }
            }
        }.queue();
    }

    private static void error(Project project, String message) {
        show(project, message, NotificationType.ERROR);
    }

    private static void show(Project project, String message, NotificationType type) {
        NotificationGroupManager.getInstance().getNotificationGroup(GROUP).createNotification(message, type).notify(project);
    }
}
