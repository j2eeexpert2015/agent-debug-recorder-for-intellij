package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordingLimitsTest {

    @Test
    @DisplayName("U-28: the conclusion is kept up to 4000 characters, longer text says how much was cut")
    void conclusionLimit() {
        assertNull(RecordingLimits.conclusion(null));
        assertNull(RecordingLimits.conclusion("  "));
        assertEquals("Found it.", RecordingLimits.conclusion("  Found it.\n"));
        String exact = "x".repeat(RecordingLimits.CONCLUSION_MAX_CHARS);
        assertEquals(exact, RecordingLimits.conclusion(exact));
        String cut = RecordingLimits.conclusion("y".repeat(RecordingLimits.CONCLUSION_MAX_CHARS + 25));
        assertTrue(cut.startsWith("y".repeat(RecordingLimits.CONCLUSION_MAX_CHARS)));
        assertTrue(cut.endsWith("(25 characters not shown)"));
    }
}
