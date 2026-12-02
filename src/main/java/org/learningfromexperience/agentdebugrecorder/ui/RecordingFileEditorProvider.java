package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.fileEditor.FileEditorProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the live view in an editor tab (registered as {@code fileEditorProvider}). It accepts only the recorder's own
 * {@link RecordingVirtualFile}, so it never takes over a user's file, and hides the default text editor for it.
 */
public final class RecordingFileEditorProvider implements FileEditorProvider, DumbAware {

    static final String TYPE_ID = "agent-debug-recorder-live-view";

    @Override
    public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
        return file instanceof RecordingVirtualFile;
    }

    @Override
    public boolean acceptRequiresReadAction() {
        return false;
    }

    @Override
    public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
        return new RecordingFileEditor(project, (RecordingVirtualFile) file);
    }

    @Override
    public @NotNull String getEditorTypeId() {
        return TYPE_ID;
    }

    @Override
    public @NotNull FileEditorPolicy getPolicy() {
        return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
    }
}
