package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.execution.runners.ExecutionUtil;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderIcons;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import javax.swing.Icon;
import javax.swing.Timer;

/**
 * The tool window button shows whether this project is recording (Ayan, 2 Dec 15:35, v0.3-37): the card with the red
 * record dot always (a gray dot for "not recording" was too hard to find, Ayan 16:11, v0.3-37a); while recording, IntelliJ's
 * own green "running" badge on it, the one the Run and Debug buttons show while a program runs
 * ({@link ExecutionUtil#withLiveIndicator}, checked in the IntelliJ Platform source).
 *
 * <p>The recording state changes on the threads that receive the hooks; this looks at it once a second on the UI
 * thread, where a tool window may be changed, and changes the icon only when the state changed. Before the tool window
 * exists, nothing is changed; it gets the right icon on the next second. Each project has its own button and state.
 */
@Service(Service.Level.PROJECT)
public final class ToolWindowIcon implements Disposable {

    private final Project project;
    private @Nullable Timer timer;
    private @Nullable Boolean shown;
    private @Nullable ToolWindow shownOn;

    public ToolWindowIcon(@NotNull Project project) {
        this.project = project;
    }

    public static @NotNull ToolWindowIcon getInstance(@NotNull Project project) {
        return project.getService(ToolWindowIcon.class);
    }

    /** Starts following the recording state. Call on the UI thread; a second call does nothing. */
    public void start() {
        if (timer != null) return;
        timer = new Timer(1_000, e -> update());
        timer.start();
        update();
    }

    /** Recording means an investigation is open: started by your prompt and not yet ended. */
    static boolean recording(@Nullable ActivityStore.Investigation investigation) {
        return investigation != null && !investigation.finished();
    }

    private void update() {
        if (project.isDisposed()) return;
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(RecorderToolWindowFactory.ID);
        if (toolWindow == null) return;
        boolean recording = recording(RecorderService.getInstance(project).store().current());
        if (toolWindow == shownOn && Boolean.valueOf(recording).equals(shown)) return;
        toolWindow.setIcon(icon(recording));
        shown = recording;
        shownOn = toolWindow;
    }

    private static @NotNull Icon icon(boolean recording) {
        return recording ? ExecutionUtil.withLiveIndicator(AgentDebugRecorderIcons.TOOL_WINDOW) : AgentDebugRecorderIcons.TOOL_WINDOW;
    }

    @Override
    public void dispose() {
        if (timer != null) timer.stop();
    }
}
