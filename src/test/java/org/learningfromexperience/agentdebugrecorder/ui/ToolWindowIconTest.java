package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolWindowIconTest {

    private static ActivityStore.Investigation investigation(String finishedAt) {
        return new ActivityStore.Investigation("aaaa1111-2222-3333-4444-555566667777", "RECORDED", "Claude Code (hooks)",
                "Why?", true, "2026-12-02T10:00:00Z", List.of(), 0, finishedAt == null ? null : "FINISHED",
                finishedAt == null ? null : "Answer.", List.of(), null, finishedAt, null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("U-55: the tool window shows recording while an investigation is open, not before one starts or after it ended")
    void recordingState() {
        assertFalse(ToolWindowIcon.recording(null), "nothing recorded yet");
        assertTrue(ToolWindowIcon.recording(investigation(null)), "open investigation, also while the agent's answer waits for you");
        assertFalse(ToolWindowIcon.recording(investigation("2026-12-02T10:05:00Z")), "ended");
    }
}
