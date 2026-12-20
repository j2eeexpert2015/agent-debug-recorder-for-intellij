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
import org.learningfromexperience.agentdebugrecorder.hooks.HookProtocol;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The steps of Set Up Agent Recording (Claude Code) and Remove Agent Recording Setup (Claude Code): read in the background, ask on the UI thread, write in
 * the background, then tell the user. Nothing is written before the user confirms.
 */
public final class ClaudeSetupFlow {

    private static final String GROUP = "Agent Debug Recorder";

    private ClaudeSetupFlow() {
    }

    /** Set Up Agent Recording (Claude Code): preview, confirm, write. */
    public static void configure(@NotNull Project project) {
        start(project, ClaudeSetupService.Operation.CONFIGURE);
    }

    /** Remove Agent Recording Setup (Claude Code): confirm, then take only the recorder's hooks out. */
    public static void remove(@NotNull Project project) {
        start(project, ClaudeSetupService.Operation.REMOVE);
    }

    /**
     * Check Agent Recording Setup (Claude Code) (REC-124): read in the background, show what was found; nothing is
     * written. Its Update button goes on to Set Up, which shows the change before writing.
     */
    public static void check(@NotNull Project project) {
        ClaudeSetupService service = ClaudeSetupService.getInstance(project);
        Path root = service.root();
        if (root == null) {
            Messages.showErrorDialog(project, AgentDebugRecorderBundle.message("setup.no.folder"),
                    AgentDebugRecorderBundle.message("check.dialog.title"));
            return;
        }
        new Task.Backgroundable(project, AgentDebugRecorderBundle.message("check.progress"), true) {
            private SetupCheck.Result result;
            private String receiverProblem;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                HookServer server = HookServer.getInstance();
                server.ensureStarted();
                if (!server.running()) {
                    receiverProblem = server.problem() == null ? "" : server.problem();
                    return;
                }
                result = service.check(server.port(), server.token(), server.portChanged());
            }

            @Override
            public void onSuccess() {
                if (project.isDisposed()) return;
                if (receiverProblem != null) {
                    error(project, AgentDebugRecorderBundle.message("notification.hooks.unavailable", receiverProblem));
                    return;
                }
                if (result == null) return;
                SetupCheckDialog dialog = new SetupCheckDialog(project, result, root);
                dialog.show();
                if (dialog.wantsUpdate()) configure(project);
            }
        }.queue();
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
            private TelemetrySettings.State telemetry;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                HookServer server = HookServer.getInstance();
                server.ensureStarted();
                if (operation == ClaudeSetupService.Operation.CONFIGURE && !server.running()) {
                    receiverProblem = server.problem() == null ? "" : server.problem();
                    return;
                }
                preview = service.prepare(operation, root, server.port(), server.token());
                if (operation == ClaudeSetupService.Operation.CONFIGURE) telemetry = TelemetrySettings.read();   // REC-163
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
                if (operation == ClaudeSetupService.Operation.CONFIGURE) confirmConfigure(project, preview, telemetry);
                else confirmRemove(project, preview);
            }
        }.queue();
    }

    private static void confirmConfigure(Project project, ClaudeSetupService.Preview preview, TelemetrySettings.State telemetry) {
        ClaudeSetupService service = ClaudeSetupService.getInstance(project);
        String serverName = ClaudeSetupState.getInstance(project).serverName();
        ClaudeSetupState saved = ClaudeSetupState.getInstance(project);
        ClaudeHookSettings.Plan first = ClaudeSetupService.plan(preview, serverName, LeanContext.Wanted.NOTHING, saved.leanPrior());
        if (first.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", first.problem()));
            return;
        }
        ClaudeSetupDialog dialog = new ClaudeSetupDialog(project, preview, serverName, service.lastHook(), telemetry);
        if (!dialog.showAndGet()) return;
        String chosen = dialog.serverName();
        ClaudeHookSettings.Plan plan = dialog.plan();
        if (plan.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", plan.problem()));
            return;
        }
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        state.installSkill(dialog.installSkill());
        state.launchWaitMinutes(dialog.launchWaitMinutes());
        state.readyWaitMinutes(dialog.readyWaitMinutes());
        // REC-179: what is written now, so only that is taken out again
        LeanContext.Wanted lean = dialog.leanWanted();
        LeanContext.Result context = LeanContext.apply(preview.text(), lean, state.leanPrior());
        state.lean(lean, dialog.leanKept(), context.owned());
        write(project, preview, plan, dialog.skillPlan(), chosen);
        applyTelemetry(project, preview, telemetry, dialog.showTokens());
    }

    /**
     * REC-163 (Ayan, 7 Dec 18:31): Set Up's "Show tokens and cost" box: turns Claude Code's telemetry to this IDE on,
     * keeps it up to date, or turns it off, in the user settings, in the background; says so only when it changed.
     */
    private static void applyTelemetry(Project project, ClaudeSetupService.Preview preview, TelemetrySettings.State telemetry,
                                       boolean wanted) {
        if (telemetry == null || telemetry.unavailable() != null || (!wanted && !telemetry.on())) return;
        new Task.Backgroundable(project, AgentDebugRecorderBundle.message("setup.progress.write"), false) {
            private String failure;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                failure = TelemetrySettings.apply(telemetry, wanted, HookProtocol.otelLogsUrl(preview.port()),
                        HookProtocol.TOKEN_HEADER, preview.token());
            }

            @Override
            public void onSuccess() {
                if (project.isDisposed()) return;
                if (failure != null) error(project, AgentDebugRecorderBundle.message("tokens.failed",
                        telemetry.file().toString(), failure));
                else if (wanted != telemetry.on())
                    show(project, AgentDebugRecorderBundle.message(wanted ? "tokens.on.done" : "tokens.off.done"),
                            NotificationType.INFORMATION);
            }
        }.queue();
    }

    private static void confirmRemove(Project project, ClaudeSetupService.Preview preview) {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        ClaudeHookSettings.Plan plan = ClaudeSetupService.plan(preview, state.serverName(), LeanContext.Wanted.NOTHING, state.leanPrior());
        if (plan.problem() != null) {
            error(project, AgentDebugRecorderBundle.message("setup.dialog.file.invalid", plan.problem()));
            return;
        }
        DebugSkill.Plan skill = ClaudeSetupService.skillPlan(preview, false, "");
        // REC-220: an edited skill of ours is kept unless you choose to delete it too
        boolean edited = preview.skill() != null && DebugSkill.found(preview.skillText()) == DebugSkill.Found.OURS_EDITED;
        if (!plan.writes() && !skill.writes() && !edited) {
            Messages.showInfoMessage(project, AgentDebugRecorderBundle.message("setup.remove.nothing"),
                    AgentDebugRecorderBundle.message("setup.remove.title"));
            return;
        }
        String confirm = AgentDebugRecorderBundle.message("setup.remove.confirm", preview.file().toString());
        if (edited) {
            int choice = Messages.showYesNoCancelDialog(project,
                    confirm + "\n\n" + AgentDebugRecorderBundle.message("setup.remove.edited.question"),
                    AgentDebugRecorderBundle.message("setup.remove.title"),
                    AgentDebugRecorderBundle.message("setup.remove.edited.keep"),
                    AgentDebugRecorderBundle.message("setup.remove.edited.delete"),
                    Messages.getCancelButton(), Messages.getQuestionIcon());
            if (choice == Messages.CANCEL) return;
            if (choice == Messages.NO) {
                DebugSkill.Plan delete = DebugSkill.removeEdited(preview.skillText());
                skill = new DebugSkill.Plan(delete.newText(), delete.delete(), delete.change(), skill.removeOld());   // REC-222
            }
            if (!plan.writes() && !skill.writes()) {
                Messages.showInfoMessage(project, AgentDebugRecorderBundle.message("setup.remove.nothing"),
                        AgentDebugRecorderBundle.message("setup.remove.title"));
                return;
            }
        } else {
            int answer = Messages.showOkCancelDialog(project, confirm + "\n\n" + skill.change(),
                    AgentDebugRecorderBundle.message("setup.remove.title"),
                    AgentDebugRecorderBundle.message("setup.remove.ok"), Messages.getCancelButton(),
                    Messages.getQuestionIcon());
            if (answer != Messages.OK) return;
        }
        state.lean(LeanContext.Wanted.NOTHING, state.leanKept(), java.util.List.of());   // REC-179: nothing of ours left
        write(project, preview, plan, skill, state.serverName());
    }

    /** Writes after one more check on the UI thread: the file must not be open with unsaved changes. */
    private static void write(Project project, ClaudeSetupService.Preview preview, ClaudeHookSettings.Plan plan,
                              DebugSkill.Plan skill, String serverName) {
        if (!plan.writes() && !skill.writes()) {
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
                    ClaudeSetupService.getInstance(project).applySkill(preview, skill);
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
                    RecordingSkillSync.syncLater(project);   // REC-219: recording off keeps the skill off after Set Up too
                    show(project, AgentDebugRecorderBundle.message("setup.done", preview.root().toString()),
                            NotificationType.INFORMATION);
                } else {
                    RecordingSkillSync.releaseLater(project);   // REC-219: nothing of ours left
                    show(project, AgentDebugRecorderBundle.message("setup.removed"), NotificationType.INFORMATION);
                }
            }
        }.queue();
    }

    /** After the settings page changed: rewrites our unedited skill with the new settings, in the background. */
    public static void refreshSkill(@NotNull Project project) {
        new Task.Backgroundable(project, AgentDebugRecorderBundle.message("setup.progress.write"), false) {
            private String result;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    result = ClaudeSetupService.getInstance(project).refreshSkill();
                } catch (IOException e) {
                    result = AgentDebugRecorderBundle.message("setup.failed", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
            }

            @Override
            public void onSuccess() {
                if (!project.isDisposed()) show(project, result, NotificationType.INFORMATION);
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
