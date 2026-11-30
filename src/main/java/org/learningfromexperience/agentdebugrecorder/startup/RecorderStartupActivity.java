package org.learningfromexperience.agentdebugrecorder.startup;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.ProjectActivity;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.hooks.HookServer;

/**
 * Starts the hook receiver when a project opens, so agent hook events are received from the start.
 *
 * <p>{@link ProjectActivity} is the platform's current startup API. It is declared as a Kotlin suspend function, which
 * Java implements as a method with a {@link Continuation} parameter; the work here is quick and never suspends, so it
 * returns {@link Unit#INSTANCE} at once.
 */
public final class RecorderStartupActivity implements ProjectActivity {

    @Override
    public @Nullable Object execute(@NotNull Project project, @NotNull Continuation<? super Unit> continuation) {
        HookServer.getInstance().ensureStarted();
        return Unit.INSTANCE;
    }
}
