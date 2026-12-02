package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * IntelliJ updating its indexes, dumb mode ({@code DumbService.DUMB_MODE}, registered in {@code plugin.xml}). A launch
 * of a configuration that is not dumb-aware waits for it to end ({@code ExecutionManagerImpl.doRun}); the recorder shows
 * it only while a launch is waiting.
 */
public final class IndexingListener implements DumbService.DumbModeListener {

    private final Project project;

    public IndexingListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void enteredDumbMode() {
        RecorderService.getInstance(project).indexing(true);
    }

    @Override
    public void exitDumbMode() {
        RecorderService.getInstance(project).indexing(false);
    }
}
