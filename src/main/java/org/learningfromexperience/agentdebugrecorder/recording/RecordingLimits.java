package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * The provisional limits decided by Ayan on 1 Dec 2026 (decision log in {@code docs/developer/architecture-review-dialogue.md},
 * Section 8, "Provisional values"; the same table is in {@code docs/developer/handoff.md}). Change a value here and there, and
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
    /**
     * The agent's conclusion, and every message (your prompts, its answers), is kept up to this many characters; longer
     * text is cut with a visible marker. 4000 until v0.3-38e; 20 000 since (Ayan, 2 Dec 21:18: a detailed answer of
     * about 6000 characters lost its end). About 3000 words: room for detailed answers, still a bound on the report.
     */
    public static final int CONCLUSION_MAX_CHARS = 20_000;

    private RecordingLimits() {
    }

    /**
     * The conclusion within {@link #CONCLUSION_MAX_CHARS}; cut text says how much was left out. Null stays null.
     * Since v0.3-38e the cut is clean, so the Markdown before it still reads: at the end of a line (never inside a word
     * or a table row), and before a code block that would be left open; a single line longer than the limit is cut at
     * the limit.
     */
    public static @Nullable String conclusion(@Nullable String text) {
        if (text == null || text.isBlank()) return null;
        String t = text.strip();
        if (t.length() <= CONCLUSION_MAX_CHARS) return t;
        int cut = t.lastIndexOf('\n', CONCLUSION_MAX_CHARS);
        if (cut <= 0) cut = CONCLUSION_MAX_CHARS;
        int fence = openFence(t, cut);
        if (fence > 0) cut = fence;
        String kept = t.substring(0, cut).stripTrailing();
        return kept + "\n\n… (" + (t.length() - kept.length()) + " characters not shown)";
    }

    /** Where a ``` code block that is still open at {@code end} begins (its line), or -1 when none is open. */
    private static int openFence(String t, int end) {
        int open = -1;
        int i = 0;
        while (i < end) {
            int lineEnd = t.indexOf('\n', i);
            if (lineEnd < 0 || lineEnd > end) lineEnd = end;
            if (t.substring(i, lineEnd).strip().startsWith("```")) open = open < 0 ? i : -1;
            i = lineEnd + 1;
        }
        return open;
    }
}
