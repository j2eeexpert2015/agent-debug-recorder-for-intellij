package org.learningfromexperience.agentdebugrecorder.debugger;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.extensions.ExtensionPointName;
import com.intellij.xdebugger.XDebugSession;
import org.jetbrains.annotations.NotNull;

/**
 * Watches one debug session for details the platform's debugger interface does not give, through a language's own
 * debugger interface. One implementation per language plugin, registered only when that plugin is installed: the Java
 * one ({@code java.JvmPauseWatcher}, in {@code agentDebugRecorder-java.xml}) reports the method the JVM paused in.
 * Research: {@code docs/design/research/pause-method-name.md}.
 *
 * <p>Like the rest of the plugin it only listens: it never steps, resumes, evaluates or changes anything.
 */
public interface DebugSessionWatcher {

    ExtensionPointName<DebugSessionWatcher> EP_NAME =
            ExtensionPointName.create("org.learningfromexperience.agentdebugrecorder.debugSessionWatcher");

    /**
     * Called when a debug session starts. Does nothing for sessions of another language.
     *
     * @param whileRunning disposed when the session ends; listeners are registered with it
     */
    void watch(@NotNull XDebugSession session, @NotNull Disposable whileRunning);
}
