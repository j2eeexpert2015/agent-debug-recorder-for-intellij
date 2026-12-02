package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.ide.FileIconProvider;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderIcons;

import javax.swing.Icon;

/**
 * The recorder's icon on the live view's editor tab (v0.3-36), instead of the plain-text icon its in-memory file got
 * from its name.
 */
public final class RecordingFileIconProvider implements FileIconProvider {
    @Override
    public @Nullable Icon getIcon(@NotNull VirtualFile file, int flags, @Nullable Project project) {
        return file instanceof RecordingVirtualFile ? AgentDebugRecorderIcons.LIVE_VIEW : null;
    }
}
