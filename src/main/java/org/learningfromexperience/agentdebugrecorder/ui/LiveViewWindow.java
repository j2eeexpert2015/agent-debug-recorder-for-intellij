package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.FrameWrapper;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.WindowState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;

import javax.swing.JFrame;
import java.awt.Frame;
import java.awt.Window;

/**
 * The live view in a window of its own (Open in Separate Window), for example on a second monitor: the same page as
 * the tool window, the editor tab and the report.
 *
 * <p>A normal window since v0.3-38 (Ayan, 2 Dec 17:01: it "is not taking full screen" and "not allowing us to
 * minimize"): IntelliJ's {@link FrameWrapper}, a public class that other plugins use too, which makes a frame with
 * minimize and maximize buttons and a button of its own on the taskbar. Until v0.3-37 it was a non-modal
 * {@code DialogWrapper}, which on Windows has only a close button. The first time it opens maximized; after that
 * IntelliJ remembers its size and place (maximized too, and on a second monitor) under {@link #DIMENSION_KEY}. It
 * closes with the project. Editor-tab APIs that open a file in a new window are internal
 * (docs/design/research/live-view-window.md).
 *
 * @author Ayan Dutta
 */
final class LiveViewWindow extends FrameWrapper {

    /** Where IntelliJ keeps the window's size and place; new in v0.3-38, so the old dialog size is not used. */
    static final String DIMENSION_KEY = "AgentDebugRecorder.LiveViewFrame";

    LiveViewWindow(@NotNull Project project) {
        super(project, DIMENSION_KEY, false, AgentDebugRecorderBundle.message("liveview.window.title", project.getName()));
        ActivityPanel page = new ActivityPanel(project);
        Disposer.register(this, page);
        setComponent(page.component());
    }

    /** No size and place remembered yet: open maximized (the whole screen, with the title bar and its buttons). */
    @Override
    protected void loadFrameState(@Nullable WindowState state) {
        super.loadFrameState(state);
        Window frame = getFrame();
        if (state == null && frame instanceof JFrame jFrame) jFrame.setExtendedState(Frame.MAXIMIZED_BOTH);
    }

    /** Shown and not closed. */
    boolean isOpen() {
        return !isDisposed() && getFrame().isShowing();
    }

    /** Not closed yet (shown or minimized); 0.5.6, for {@link LiveView}'s count of views open outside the tool window. */
    boolean isAlive() {
        return !isDisposed();
    }

    /** Brings the window back, also from the taskbar when it was minimized. */
    void bringToFront() {
        Window frame = getFrame();
        if (frame instanceof JFrame jFrame && (jFrame.getExtendedState() & Frame.ICONIFIED) != 0)
            jFrame.setExtendedState(jFrame.getExtendedState() & ~Frame.ICONIFIED);
        frame.toFront();
        frame.requestFocus();
    }
}
