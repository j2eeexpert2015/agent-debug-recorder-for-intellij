package org.learningfromexperience.agentdebugrecorder.debugger;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.SimpleColoredText;
import com.intellij.xdebugger.XDebugProcess;
import com.intellij.xdebugger.XDebugSession;
import com.intellij.xdebugger.XDebugSessionListener;
import com.intellij.xdebugger.XDebuggerManagerListener;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.frame.XExecutionStack;
import com.intellij.xdebugger.frame.XStackFrame;
import com.intellij.xdebugger.frame.XSuspendContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Watches the project's debug sessions (registered in {@code plugin.xml} as a project listener). It only reads what the
 * debugger reports: it never steps, resumes, evaluates or changes anything. Whoever drives the debugger, a person or
 * an agent through IntelliJ's MCP debugger tools, is recorded the same way.
 */
public final class DebugSessionTracker implements XDebuggerManagerListener {

    private static final Logger LOG = Logger.getInstance(DebugSessionTracker.class);

    private final Project project;
    private final Map<XDebugProcess, Disposable> listening = new ConcurrentHashMap<>();

    public DebugSessionTracker(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void processStarted(@NotNull XDebugProcess debugProcess) {
        XDebugSession session = debugProcess.getSession();
        String name = session.getSessionName();
        RecorderService recorder = RecorderService.getInstance(project);
        recorder.sessionStarted(name);
        Disposable whileRunning = Disposer.newDisposable(recorder, "Agent Debug Recorder: " + name);
        listening.put(debugProcess, whileRunning);
        session.addSessionListener(new SessionListener(session, name, recorder), whileRunning);
        for (DebugSessionWatcher watcher : DebugSessionWatcher.EP_NAME.getExtensionList()) {
            try {
                watcher.watch(session, whileRunning);
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: " + watcher.getClass().getSimpleName() + " could not watch " + name, e);
            }
        }
    }

    @Override
    public void processStopped(@NotNull XDebugProcess debugProcess) {
        Disposable whileRunning = listening.remove(debugProcess);
        if (whileRunning != null) Disposer.dispose(whileRunning);
        RecorderService.getInstance(project).sessionStopped(debugProcess.getSession().getSessionName());
    }

    /** Pauses and resumes of one session. */
    private record SessionListener(XDebugSession session, String name, RecorderService recorder)
            implements XDebugSessionListener {

        @Override
        public void sessionPaused() {
            try {
                // Only what the debugger already has is read here: file and line. The method comes from the JVM
                // (JvmPauseWatcher) or, failing that, from the source code (FrameNamer), on the recorder's thread.
                XSourcePosition position = session.getCurrentPosition();
                VirtualFile file = position == null ? null : position.getFile();
                int line = position == null ? 0 : position.getLine() + 1;
                recorder.paused(name, file, line, presentation(session.getCurrentStackFrame()), thread(session));
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: could not read the pause", e);
            }
        }

        @Override
        public void sessionResumed() {
            recorder.resumed(name);
        }

        private static @Nullable String presentation(@Nullable XStackFrame frame) {
            if (frame == null) return null;
            try {
                SimpleColoredText text = new SimpleColoredText();
                frame.customizePresentation(text);
                return String.join("", text.getTexts());
            } catch (RuntimeException e) {
                return null;
            }
        }

        private static @NotNull String thread(XDebugSession session) {
            XSuspendContext context = session.getSuspendContext();
            XExecutionStack stack = context == null ? null : context.getActiveExecutionStack();
            return stack == null ? "" : stack.getDisplayName();
        }
    }
}
