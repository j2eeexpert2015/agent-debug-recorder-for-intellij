package org.learningfromexperience.agentdebugrecorder.java;

import com.intellij.debugger.DebuggerManager;
import com.intellij.debugger.engine.DebugProcess;
import com.intellij.debugger.engine.DebugProcessListener;
import com.intellij.debugger.engine.SuspendContext;
import com.intellij.debugger.engine.evaluation.EvaluateException;
import com.intellij.debugger.engine.jdi.ThreadReferenceProxy;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.xdebugger.XDebugSession;
import com.sun.jdi.Location;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.debugger.DebugSessionWatcher;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * Reports the class, method and line the JVM paused in, for Java debug sessions. Uses only the Java plugin's public
 * debugger interface ({@code java/debugger/openapi}: {@code DebuggerManager}, {@code DebugProcess},
 * {@code DebugProcessListener}, {@code SuspendContext}, {@code ThreadReferenceProxy}, {@code StackFrameProxy}) and the
 * JDK's standard Java Debug Interface ({@code com.sun.jdi.Location}). Research and sources:
 * {@code docs/research/pause-method-name.md}.
 *
 * <p>{@code DebugProcessListener.paused} runs on the Java debugger's own thread, where JDI may be used. Only the top
 * frame's location is read (no evaluation, no change in the program); the result is handed to the recorder at once.
 * Any failure costs the method name, never the pause.
 */
public final class JvmPauseWatcher implements DebugSessionWatcher {

    private static final Logger LOG = Logger.getInstance(JvmPauseWatcher.class);

    @Override
    public void watch(@NotNull XDebugSession session, @NotNull Disposable whileRunning) {
        Project project = session.getProject();
        ProcessHandler handler = session.getDebugProcess().getProcessHandler();
        DebugProcess process = handler == null ? null : DebuggerManager.getInstance(project).getDebugProcess(handler);
        if (process == null) return; // not a Java debug session
        RecorderService recorder = RecorderService.getInstance(project);
        String name = session.getSessionName();
        recorder.jvmWatched(name);
        process.addDebugProcessListener(new DebugProcessListener() {
            @Override
            public void paused(@NotNull SuspendContext suspendContext) {
                try {
                    ThreadReferenceProxy thread = suspendContext.getThread();
                    if (thread == null || thread.frameCount() == 0) return;
                    Location location = thread.frame(0).location();
                    recorder.jvmPaused(name, location.declaringType().name(), location.method().name(),
                            location.lineNumber());
                } catch (EvaluateException | RuntimeException e) {
                    LOG.info("Agent Debug Recorder: the JVM's pause position could not be read: " + e);
                }
            }
        }, whileRunning);
    }
}
