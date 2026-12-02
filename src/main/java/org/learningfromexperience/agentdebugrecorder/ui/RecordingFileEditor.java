package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorState;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.UserDataHolderBase;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.jcef.JBCefApp;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.JComponent;
import javax.swing.SwingConstants;
import java.beans.PropertyChangeListener;

/**
 * The live view in an editor tab: the full page ({@link ActivityPanel}). It keeps no state of its own; everything
 * comes from the project's recording ({@code ActivityStore}), so when IntelliJ re-creates the editor (the tab dragged
 * to another split or window) the new one shows the current state at once.
 */
final class RecordingFileEditor extends UserDataHolderBase implements FileEditor {

    private final RecordingVirtualFile file;
    private final JComponent component;

    RecordingFileEditor(@NotNull Project project, @NotNull RecordingVirtualFile file) {
        this.file = file;
        if (JBCefApp.isSupported()) {
            ActivityPanel panel = new ActivityPanel(RecorderService.getInstance(project).store());
            Disposer.register(this, panel);
            component = panel.component();
        } else {
            component = new JBLabel(AgentDebugRecorderBundle.message("toolwindow.no.jcef"), SwingConstants.CENTER);
        }
    }

    @Override
    public @NotNull JComponent getComponent() {
        return component;
    }

    @Override
    public @Nullable JComponent getPreferredFocusedComponent() {
        return component;
    }

    @Override
    public @NotNull String getName() {
        return AgentDebugRecorderBundle.message("liveview.editor.name");
    }

    @Override
    public @NotNull VirtualFile getFile() {
        return file;
    }

    @Override
    public void setState(@NotNull FileEditorState state) {
    }

    @Override
    public boolean isModified() {
        return false;
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public void addPropertyChangeListener(@NotNull PropertyChangeListener listener) {
    }

    @Override
    public void removePropertyChangeListener(@NotNull PropertyChangeListener listener) {
    }

    @Override
    public void dispose() {
    }
}
