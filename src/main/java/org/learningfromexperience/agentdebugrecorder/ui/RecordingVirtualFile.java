package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.testFramework.LightVirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * The in-memory file behind the live view's editor tab: no file on disk, one per project ({@link LiveView}), so
 * opening it again brings the same tab to the front. Only {@link RecordingFileEditorProvider} opens it.
 * (Research: {@code docs/design/research/live-view-placement.md}.)
 */
public final class RecordingVirtualFile extends LightVirtualFile {

    RecordingVirtualFile(@NotNull String name) {
        super(name);
        setWritable(false);
    }
}
