package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * The provisional limits decided by Ayan on 1 Dec 2026 (decision log in {@code docs/architecture-review-dialogue.md},
 * Section 8, "Provisional values"; the same table is in {@code docs/handoff.md}). Change a value here and there, and
 * record the change in the decision log. Plain Java.
 */
public final class RecordingLimits {

    /**
     * A debug session that starts within this long after the agent's launch call failed is explained as that launch,
     * started late (D1; until v0.3-25 also the quiet period that ended a recording, which Claude's answer does now).
     */
    public static final Duration QUIET = Duration.ofMinutes(5);
    /** A tool call with no reply for this long is closed as "outcome unknown". */
    public static final Duration NO_REPLY = Duration.ofMinutes(5);
    /** The agent's conclusion is kept up to this many characters; longer text is cut with a visible marker. */
    public static final int CONCLUSION_MAX_CHARS = 4000;

    private RecordingLimits() {
    }

    /** The conclusion within {@link #CONCLUSION_MAX_CHARS}; cut text says how much was left out. Null stays null. */
    public static @Nullable String conclusion(@Nullable String text) {
        if (text == null || text.isBlank()) return null;
        String t = text.strip();
        if (t.length() <= CONCLUSION_MAX_CHARS) return t;
        return t.substring(0, CONCLUSION_MAX_CHARS) + "\n\n… (" + (t.length() - CONCLUSION_MAX_CHARS)
                + " characters not shown)";
    }
}
