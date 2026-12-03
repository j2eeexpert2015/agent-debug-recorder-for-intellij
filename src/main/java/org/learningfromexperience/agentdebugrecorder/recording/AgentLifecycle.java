package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The agent's own lifecycle, apart from the debugger's and the recording's (v0.3-16, docs/design/research/agent-lifecycle.md):
 * from Claude Code's SessionEnd, StopFailure and Notification hooks, what to show as a step and whether the turn or
 * the session is over. A plain reducer: no IDE, no thread, no clock; {@link RecorderService} calls it on its executor
 * and decides what that means for the recording. It never controls the agent.
 *
 * <p>What it can't know: Claude Code sends no hook when you press Esc (Stop "does not run if the stoppage occurred due
 * to a user interrupt"), so an interrupted turn shows as no activity in the live view, never as "interrupted".
 *
 * @author Ayan Dutta
 */
final class AgentLifecycle {

    /** What one lifecycle event means. */
    enum Kind { SESSION_ENDED, TURN_FAILED, WAITING_FOR_PERMISSION, WAITING_FOR_INPUT }

    /**
     * A step for the recording.
     *
     * @param kind       what happened
     * @param title      the step's title; the live view's status line reads it ("Agent session ended (/clear)")
     * @param failed     shown as FAILED (an API error), otherwise as information
     * @param details    the step's lines
     * @param endsTurn   the agent will not answer this turn any more
     */
    record Change(@NotNull Kind kind, @NotNull String title, boolean failed, @NotNull List<String> details,
                  boolean endsTurn) {
    }

    /** Titles start with these; activity-app.js reads them for the status line. */
    static final String SESSION_ENDED = "Agent session ended";
    static final String TURN_FAILED = "Agent turn failed";
    static final String WAITING_PERMISSION = "Waiting for your permission";
    static final String WAITING_INPUT = "Waiting for your input";

    private static final Map<String, String> REASONS = Map.of(
            "clear", "/clear", "resume", "/resume", "logout", "logged out", "prompt_input_exit", "exited");

    private String last;

    /**
     * The change one hook event makes, or null when it is not a lifecycle event, or repeats the one before it (Claude
     * Code may send the same notification again).
     */
    @Nullable Change on(@NotNull HookEvent event) {
        Change change = switch (event.event()) {
            case "SessionEnd" -> sessionEnded(event.reason());
            case "StopFailure" -> turnFailed(event.error(), event.errorDetails(), event.lastMessage());
            case "Notification" -> notified(event.notificationType(), event.message());
            default -> null;
        };
        if (change == null) return null;
        if (change.title().equals(last)) return null;
        last = change.title();
        return change;
    }

    /** A new prompt starts a new turn: the same notification may be shown again. */
    void newTurn() {
        last = null;
    }

    static @NotNull Change sessionEnded(@Nullable String reason) {
        String why = reason == null || reason.isBlank() ? null : REASONS.getOrDefault(reason, reason.replace('_', ' '));
        String title = SESSION_ENDED + (why == null ? "" : " (" + why + ")");
        List<String> details = new ArrayList<>();
        details.add(why == null ? "The " + Steps.AGENT + " did not say why." : "Reason from the " + Steps.AGENT + ": " + reason + ".");
        details.add("The recorder only listens: the program being debugged, if any, keeps running.");
        return new Change(Kind.SESSION_ENDED, title, false, List.copyOf(details), true);
    }

    static @NotNull Change turnFailed(@Nullable String error, @Nullable String details, @Nullable String lastMessage) {
        String what = error == null || error.isBlank() ? "unknown" : error;
        List<String> lines = new ArrayList<>();
        lines.add("The agent's turn ended with an API error: " + what + ".");
        if (details != null && !details.isBlank()) lines.add("Details: " + cut(details));
        if (lastMessage != null && !lastMessage.isBlank()) lines.add("The agent's last message: " + cut(lastMessage));
        return new Change(Kind.TURN_FAILED, TURN_FAILED + ": " + what, true, List.copyOf(lines), true);
    }

    static @Nullable Change notified(@Nullable String type, @Nullable String message) {
        if (type == null) return null;
        String text = message == null || message.isBlank() ? null : cut(message);
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "permission_prompt" -> new Change(Kind.WAITING_FOR_PERMISSION, WAITING_PERMISSION, false,
                    text == null ? List.of("The " + Steps.AGENT + " is asking you before a tool call.") : List.of(text), false);
            case "idle_prompt" -> new Change(Kind.WAITING_FOR_INPUT, WAITING_INPUT, false,
                    text == null ? List.of("The agent finished about a minute ago and is waiting for you.") : List.of(text),
                    false);
            default -> null;
        };
    }

    private static String cut(String text) {
        String t = text.strip().replace('\n', ' ');
        return t.length() > 300 ? t.substring(0, 300) + "…" : t;
    }
}
