package org.learningfromexperience.agentdebugrecorder.debugger;

import com.intellij.openapi.project.Project;
import com.intellij.xdebugger.XDebugSession;
import com.intellij.xdebugger.XExpression;
import com.intellij.xdebugger.breakpoints.SuspendPolicy;
import com.intellij.xdebugger.breakpoints.XBreakpoint;
import com.intellij.xdebugger.breakpoints.XBreakpointListener;
import com.intellij.xdebugger.breakpoints.XBreakpointType;
import com.intellij.xdebugger.breakpoints.XLineBreakpoint;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.recording.Steps;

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

    /**
     * A logpoint printed something (REC-209): IntelliJ calls this for every hit of a breakpoint that logs (Java debugger
     * only; marked experimental in IntelliJ's API, present since 2026.1). The place and text go to the recorder, which
     * keeps them only while it records.
     */
    @Override
    public void breakpointLogMessage(@NotNull XBreakpoint<?> breakpoint, @NotNull XDebugSession session, @NotNull String message) {
        String place;
        String url = null;
        int line = 0;
        if (breakpoint instanceof XLineBreakpoint<?> lb) {
            url = lb.getFileUrl();
            line = lb.getLine() + 1;
            place = url.substring(url.lastIndexOf('/') + 1) + ":" + line;
        } else {
            place = breakpoint.getType().getTitle();
        }
        RecorderService.getInstance(project).logpointHit(place, url, line, message);
    }

    /** {@code OrderService.java:24 if qty > 10} (plus " (doesn't pause)" for a logpoint), or the breakpoint type's title for non-line breakpoints. */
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
        // REC-115: a breakpoint that doesn't suspend (a logpoint) says so, so the report can show it apart from one that pauses.
        if (breakpoint.getSuspendPolicy() == SuspendPolicy.NONE) text += " (doesn't pause)";
        return breakpoint.isEnabled() ? text : text + " (disabled)";
    }

    /**
     * The breakpoint for the "Breakpoints at start" list: kind ("Line", or the type's title such as "Java Exception
     * Breakpoints"), what it is ({@code Order.java:24 if qty > 10}, or the type's own text such as "Any exception"),
     * and whether it is enabled.
     */
    public static @NotNull Steps.BreakpointAtStart atStart(@NotNull XBreakpoint<?> breakpoint) {
        boolean line = breakpoint instanceof XLineBreakpoint<?>;
        String text;
        if (line) {
            String d = describe(breakpoint);
            text = d.endsWith(" (disabled)") ? d.substring(0, d.length() - " (disabled)".length()) : d;
        } else {
            text = displayText(breakpoint);
            XExpression condition = breakpoint.getConditionExpression();
            if (condition != null && !condition.getExpression().isBlank()) text += " if " + condition.getExpression();
        }
        return new Steps.BreakpointAtStart(line ? "Line" : breakpoint.getType().getTitle(), text, breakpoint.isEnabled(), line);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String displayText(XBreakpoint<?> breakpoint) {
        try {
            String text = ((XBreakpointType) breakpoint.getType()).getDisplayText(breakpoint);
            return text == null || text.isBlank() ? breakpoint.getType().getTitle() : text;
        } catch (RuntimeException e) {
            return breakpoint.getType().getTitle();
        }
    }
}
