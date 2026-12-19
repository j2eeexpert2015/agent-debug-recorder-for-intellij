package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.FileEditorManagerListener;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * 0.5.6 (Ayan, 19 Dec 2026): the live view's editor tab opened or closed, however that happened (Open in Editor, the
 * tab's close button, Close All Tabs): {@link LiveView#placementChanged} hides or shows the tool window. Declared in
 * plugin.xml as a project listener, so it is loaded and unloaded with the plugin. Other files are ignored.
 *
 * @author Ayan Dutta
 */
public final class LiveViewEditorListener implements FileEditorManagerListener {

    private final Project project;

    public LiveViewEditorListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void fileOpened(@NotNull FileEditorManager source, @NotNull VirtualFile file) {
        changed(file);
    }

    @Override
    public void fileClosed(@NotNull FileEditorManager source, @NotNull VirtualFile file) {
        changed(file);
    }

    /** Checked after the editor manager has finished, so the tab counts as open or closed. */
    private void changed(@NotNull VirtualFile file) {
        if (!(file instanceof RecordingVirtualFile) || project.isDisposed()) return;
        ApplicationManager.getApplication().invokeLater(() -> {
            LiveView view = LiveView.getInstance(project);
            if (file.equals(view.file())) view.placementChanged();
        }, ModalityState.nonModal(), project.getDisposed());
    }
}
