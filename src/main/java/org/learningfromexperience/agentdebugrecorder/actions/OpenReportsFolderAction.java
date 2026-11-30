package org.learningfromexperience.agentdebugrecorder.actions;

import com.intellij.ide.actions.RevealFileAction;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opens the project's {@code debug-reports} folder in the system file manager. */
public final class OpenReportsFolderAction extends DumbAwareAction {

    private static final Logger LOG = Logger.getInstance(OpenReportsFolderAction.class);

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        Path folder = RecorderService.getInstance(project).reportFolder();
        try {
            Files.createDirectories(folder);
        } catch (IOException ex) {
            LOG.warn("Agent Debug Recorder: could not create " + folder, ex);
            return;
        }
        RevealFileAction.openDirectory(folder.toFile());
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
