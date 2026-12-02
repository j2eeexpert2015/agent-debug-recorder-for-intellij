package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.openapi.project.Project;
import com.intellij.task.ProjectTaskContext;
import com.intellij.task.ProjectTaskListener;
import com.intellij.task.ProjectTaskManager;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * IntelliJ's builds ({@code ProjectTaskListener.TOPIC}, registered in {@code plugin.xml}): IntelliJ's own builder and
 * builds delegated to Maven or Gradle go through the same project task manager. A Before launch build's context carries
 * the launch's execution id as session id and its run configuration ({@code CompileStepBeforeRun}, IntelliJ 2026.2).
 */
public final class BuildListener implements ProjectTaskListener {

    private final Project project;

    public BuildListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void started(@NotNull ProjectTaskContext context) {
        RunConfiguration configuration = context.getRunConfiguration();
        RecorderService.getInstance(project).buildStarted(context, context.getSessionId(),
                configuration == null ? null : configuration.getName());
    }

    @Override
    public void finished(@NotNull ProjectTaskManager.Result result) {
        RecorderService.getInstance(project).buildFinished(result.getContext(), result.isAborted(), result.hasErrors());
    }
}
