package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.execution.ExecutionListener;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * IntelliJ's run and debug launches ({@code ExecutionManager.EXECUTION_TOPIC}, registered in {@code plugin.xml} as a
 * project listener). IntelliJ 2026.2 calls {@code processStartScheduled}, runs the Before launch tasks (the build) on a
 * pooled thread, then {@code processStarting} and {@code processStarted}, or {@code processNotStarted} when a task fails
 * or is cancelled ({@code ExecutionManagerImpl}). Only names, ids and times are passed on; nothing is changed.
 */
public final class LaunchListener implements ExecutionListener {

    private final Project project;

    public LaunchListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void processStartScheduled(@NotNull String executorId, @NotNull ExecutionEnvironment env) {
        // The execution id is read later too: IntelliJ may assign it after this call (compileAndRun).
        RecorderService.getInstance(project).launchScheduled(env, env::getExecutionId, env.getRunProfile().getName(), executorId);
    }

    @Override
    public void processStarting(@NotNull String executorId, @NotNull ExecutionEnvironment env) {
        RecorderService.getInstance(project).launchStarting(env);
    }

    @Override
    public void processStarted(@NotNull String executorId, @NotNull ExecutionEnvironment env, @NotNull ProcessHandler handler) {
        RecorderService.getInstance(project).launchStarted(env);
    }

    @Override
    public void processNotStarted(@NotNull String executorId, @NotNull ExecutionEnvironment env, Throwable cause) {
        String reason = cause == null ? null : cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
        RecorderService.getInstance(project).launchNotStarted(env, reason);
    }
}
