package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.execution.runners.ExecutionUtil;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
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
 * ({@link ExecutionUtil#withLiveIndicator}, checked in the IntelliJ Platform source). With recording turned off for the
 * project (v0.3-40), the whole icon is gray.
 *
 * <p>The recording state changes on the threads that receive the hooks; this looks at it once a second on the UI
 * thread, where a tool window may be changed, and changes the icon only when the state changed. Before the tool window
 * exists, nothing is changed; it gets the right icon on the next second. Each project has its own button and state.
 */
@Service(Service.Level.PROJECT)
public final class ToolWindowIcon implements Disposable {

    private final Project project;
    private @Nullable Timer timer;
    private @Nullable State shown;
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

    /** What the button shows: recording turned off for the project (gray, v0.3-40), waiting for a prompt, or recording. */
    enum State { OFF, IDLE, RECORDING }

    static @NotNull State state(boolean on, @Nullable ActivityStore.Investigation investigation) {
        return !on ? State.OFF : recording(investigation) ? State.RECORDING : State.IDLE;
    }

    /** Recording means an investigation is open: started by your prompt and not yet ended. */
    public static boolean recording(@Nullable ActivityStore.Investigation investigation) {
        return investigation != null && !investigation.finished();
    }

    private void update() {
        if (project.isDisposed()) return;
        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow(RecorderToolWindowFactory.ID);
        if (toolWindow == null) return;
        RecorderService recorder = RecorderService.getInstance(project);
        State state = state(recorder.recordingOn(), recorder.store().current());
        if (toolWindow == shownOn && state == shown) return;
        toolWindow.setIcon(icon(state));
        shown = state;
        shownOn = toolWindow;
    }

    /** Off: IntelliJ's own gray version of the icon, the look of something switched off (no record dot in color). */
    private static @NotNull Icon icon(@NotNull State state) {
        return switch (state) {
            case OFF -> IconLoader.getDisabledIcon(AgentDebugRecorderIcons.TOOL_WINDOW);
            case IDLE -> AgentDebugRecorderIcons.TOOL_WINDOW;
            case RECORDING -> ExecutionUtil.withLiveIndicator(AgentDebugRecorderIcons.TOOL_WINDOW);
        };
    }

    @Override
    public void dispose() {
        if (timer != null) timer.stop();
    }
}
