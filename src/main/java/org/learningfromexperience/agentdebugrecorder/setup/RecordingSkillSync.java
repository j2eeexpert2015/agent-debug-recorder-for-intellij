package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * REC-219: keeps the debugging skill in step with the recording switch ({@link RecordingSkill}): off with recording off,
 * back as it was with recording on; Remove Agent Recording Setup takes out what this wrote. Runs in the background, one
 * run at a time (switching off and on quickly can't mix them up); a file that changed while it was read is read again
 * once. With recording off, nothing is written when our skill is not in the project (there is nothing to turn off);
 * Set Up runs this again after it installs the skill. When the file can't be changed, you are told, because the status
 * then says something that is not true.
 */
public final class RecordingSkillSync {

    private static final Logger LOG = Logger.getInstance(RecordingSkillSync.class);
    private static final Object ONE_AT_A_TIME = new Object();

    private RecordingSkillSync() {
    }

    /** After the recording switch changed, or after Set Up: off when recording is off, back when it is on. */
    public static void syncLater(@NotNull Project project) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> run(project, false));
    }

    /** After Remove Agent Recording Setup: takes out the recorder's {@code "off"}, whatever the switch says. */
    public static void releaseLater(@NotNull Project project) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> run(project, true));
    }

    private static void run(Project project, boolean remove) {
        synchronized (ONE_AT_A_TIME) {
            try {
                String failure = sync(project, remove);
                if (failure != null && !project.isDisposed()) {
                    LOG.warn("Agent Debug Recorder: the debugging skill's setting was not changed: " + failure);
                    boolean off = !remove && !ClaudeSetupState.getInstance(project).recording();
                    NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                            .createNotification(AgentDebugRecorderBundle.message(off ? "skill.sync.off.failed" : "skill.sync.on.failed",
                                    failure), NotificationType.WARNING)
                            .notify(project);
                }
            } catch (RuntimeException e) {
                if (!project.isDisposed()) LOG.warn("Agent Debug Recorder: the debugging skill's setting was not changed", e);
            }
        }
    }

    /** Null when done (or nothing to do), else why not. */
    private static String sync(Project project, boolean remove) {
        if (project.isDisposed()) return null;
        Path root = ClaudeSetupService.getInstance(project).root();
        if (root == null) return null;
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        Path file = ClaudeSetupService.settingsFile(root);
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                SettingsFile.Snapshot snapshot = SettingsFile.read(file);
                RecordingSkill.Result result;
                if (remove || state.recording()) {
                    result = RecordingSkill.restore(snapshot.text(), state.skillBeforeOff(), remove);
                } else {
                    if (!Files.isRegularFile(DebugSkill.file(root))) return null;
                    result = RecordingSkill.off(snapshot.text(), state.skillBeforeOff());
                }
                if (result.problem() != null) return result.problem() + " (" + file + ")";
                if (result.text() != null) {
                    SettingsFile.replace(snapshot, result.text());
                    LocalFileSystem.getInstance().refreshIoFiles(List.of(file.toFile()));
                }
                state.skillBeforeOff(result.before());
                return null;
            } catch (SettingsFile.Changed changed) {
                // written by someone else meanwhile: read it again once
            } catch (IOException e) {
                return (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + " (" + file + ")";
            }
        }
        return "the file kept changing (" + file + ")";
    }
}
