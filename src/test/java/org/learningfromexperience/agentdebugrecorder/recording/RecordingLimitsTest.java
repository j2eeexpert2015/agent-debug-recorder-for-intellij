package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordingLimitsTest {

    @Test
    @DisplayName("U-28: the conclusion and messages are kept up to 20 000 characters (4000 until v0.3-38e); longer text is cut at a line end, never inside a code block, and says how much was cut")
    void conclusionLimit() {
        assertEquals(20_000, RecordingLimits.CONCLUSION_MAX_CHARS);
        assertNull(RecordingLimits.conclusion(null));
        assertNull(RecordingLimits.conclusion("  "));
        assertEquals("Found it.", RecordingLimits.conclusion("  Found it.\n"));
        String exact = "x".repeat(RecordingLimits.CONCLUSION_MAX_CHARS);
        assertEquals(exact, RecordingLimits.conclusion(exact));
        // one line longer than the limit: cut at the limit
        String cut = RecordingLimits.conclusion("y".repeat(RecordingLimits.CONCLUSION_MAX_CHARS + 25));
        assertTrue(cut.startsWith("y".repeat(RecordingLimits.CONCLUSION_MAX_CHARS)));
        assertTrue(cut.endsWith("(25 characters not shown)"));
        // lines: cut at the end of the last whole line, so a table row is never split
        String row = "| 1 | ConfirmationService.java | 31 | confirmed = true |\n";
        String table = row.repeat(RecordingLimits.CONCLUSION_MAX_CHARS / row.length() + 5);
        String t = RecordingLimits.conclusion(table);
        String kept = t.substring(0, t.indexOf("\n\n… ("));
        assertTrue(kept.endsWith("|") && kept.length() <= RecordingLimits.CONCLUSION_MAX_CHARS, "whole rows only");
        assertTrue(t.endsWith("(" + (table.strip().length() - kept.length()) + " characters not shown)"), t.substring(t.length() - 60));
        // a code block that would be left open is not started
        String text = "Root cause\n\n" + "a".repeat(100) + "\n```java\n" + "x();\n".repeat(RecordingLimits.CONCLUSION_MAX_CHARS / 5) + "```\nEnd";
        String c = RecordingLimits.conclusion(text);
        assertTrue(!c.contains("```"), "the open code block is left out");
        assertTrue(c.startsWith("Root cause\n\n" + "a".repeat(100) + "\n\n… ("), c.substring(0, 140));
    }
}
