package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;

/**
 * Where the live view opens: the bottom tool window (shown by itself when a recording starts, like the Profiler), the
 * editor tab (Open in Editor, always the same one per project) and a separate window (Open in Separate Window, one per
 * project). Research and decisions: {@code docs/design/research/live-view-placement.md}, {@code docs/design/research/live-view-window.md}.
 */
@Service(Service.Level.PROJECT)
public final class LiveView {

    /** Registry key: also open the editor tab by itself when an investigation starts (off since v0.3-14). */
    public static final String OPEN_ON_START_KEY = "agent.debug.recorder.open.on.start";
    /** Registry key: show the bottom tool window by itself when an investigation starts (on by default). */
    public static final String SHOW_ON_START_KEY = "agent.debug.recorder.show.tool.window.on.start";

    private final Project project;
    private final RecordingVirtualFile file;
    private LiveViewWindow window;

    public LiveView(@NotNull Project project) {
        this.project = project;
        this.file = new RecordingVirtualFile(AgentDebugRecorderBundle.message("liveview.editor.name"));
    }

    public static @NotNull LiveView getInstance(@NotNull Project project) {
        return project.getService(LiveView.class);
    }

    @NotNull RecordingVirtualFile file() {
        return file;
    }

    /** Opens the tab, or brings it to the front, and gives it the keyboard focus (the user asked for it). On the UI thread. */
    public void open() {
        FileEditorManager.getInstance(project).openFile(file, true);
    }

    /**
     * PERF-3: Live View Performance: the first view of this project that is showing sends its own redraw times, which
     * appear as a notification. False when none is showing. On the UI thread.
     */
    public boolean showPerformance() {
        return ActivityPanel.askPerformance(project);
    }

    /** Opens the separate window, or brings it to the front. On the UI thread. */
    public void openWindow() {
        if (window != null && window.isOpen()) {
            window.bringToFront();
            return;
        }
        window = new LiveViewWindow(project);
        window.show();
    }

    /**
     * When an investigation starts: shows the bottom tool window without taking the keyboard focus from where the user
     * is typing, and opens the editor tab too if the registry says so. From any thread. Not in tests.
     */
    public void openOnStart() {
        if (ApplicationManager.getApplication().isUnitTestMode()) return;
        ApplicationManager.getApplication().invokeLater(() -> {
            if (Registry.is(SHOW_ON_START_KEY, true)) {
                ToolWindow tool = ToolWindowManager.getInstance(project).getToolWindow(RecorderToolWindowFactory.ID);
                if (tool != null && !tool.isVisible()) tool.show(null);
            }
            if (Registry.is(OPEN_ON_START_KEY, false)) {
                FileEditorManager editors = FileEditorManager.getInstance(project);
                if (!editors.isFileOpen(file)) editors.openFile(file, false);
            }
        }, ModalityState.nonModal(), project.getDisposed());
    }
}
