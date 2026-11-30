package org.learningfromexperience.agentdebugrecorder.debugger;

import com.intellij.openapi.project.Project;
import com.intellij.xdebugger.XExpression;
import com.intellij.xdebugger.breakpoints.XBreakpoint;
import com.intellij.xdebugger.breakpoints.XBreakpointListener;
import com.intellij.xdebugger.breakpoints.XLineBreakpoint;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

/**
 * Watches breakpoint changes (registered in {@code plugin.xml} as a project listener). Only reads; the recorder keeps
 * them only while an investigation is open, so ordinary editing outside a recording leaves no trace.
 */
public final class BreakpointTracker implements XBreakpointListener<XBreakpoint<?>> {

    private final Project project;

    public BreakpointTracker(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void breakpointAdded(@NotNull XBreakpoint<?> breakpoint) {
        RecorderService.getInstance(project).breakpoint("added", describe(breakpoint));
    }

    @Override
    public void breakpointRemoved(@NotNull XBreakpoint<?> breakpoint) {
        RecorderService.getInstance(project).breakpoint("removed", describe(breakpoint));
    }

    @Override
    public void breakpointChanged(@NotNull XBreakpoint<?> breakpoint) {
        RecorderService.getInstance(project).breakpoint("changed", describe(breakpoint));
    }

    /** {@code OrderService.java:24 if qty > 10}, or the breakpoint type's title for non-line breakpoints. */
    public static @NotNull String describe(@NotNull XBreakpoint<?> breakpoint) {
        String where;
        if (breakpoint instanceof XLineBreakpoint<?> line) {
            String url = line.getFileUrl();
            where = url.substring(url.lastIndexOf('/') + 1) + ":" + (line.getLine() + 1);
        } else {
            where = breakpoint.getType().getTitle();
        }
        XExpression condition = breakpoint.getConditionExpression();
        String text = condition == null || condition.getExpression().isBlank() ? where
                : where + " if " + condition.getExpression();
        return breakpoint.isEnabled() ? text : text + " (disabled)";
    }
}
