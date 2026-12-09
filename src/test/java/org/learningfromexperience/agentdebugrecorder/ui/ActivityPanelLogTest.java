package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-96: the live view's own redraw times reach idea.log as one clean line ({@link ActivityPanel#logLine}, PERF-3).
 *
 * @author Ayan Dutta
 */
class ActivityPanelLogTest {

    @Test
    @DisplayName("U-96 the page's line for idea.log: one line, no control characters, at most 500 characters")
    void logLine() {
        assertEquals("live view: last 1 min 0 s: 12 redraws", ActivityPanel.logLine("live view: last 1 min 0 s: 12 redraws"));
        assertEquals("a b  [31m", ActivityPanel.logLine("a\nb\r\u001b[31m"), "line breaks and escape codes become spaces");
        assertTrue(!ActivityPanel.logLine("a\nb\tc").contains("\n"), "never two lines in the log");
        String longLine = ActivityPanel.logLine("x".repeat(800));
        assertEquals(501, longLine.length(), "cut at 500 characters");
        assertTrue(longLine.endsWith("…"));
    }
}
