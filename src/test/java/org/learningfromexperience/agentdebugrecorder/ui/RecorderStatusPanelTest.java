package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-109: the status line above the live view after the page's Clear ({@link RecorderStatusPanel#cleared}).
 *
 * @author Ayan Dutta
 */
class RecorderStatusPanelTest {

    private static ActivityStore.Investigation investigation(String id, boolean finished) {
        return new ActivityStore.Investigation(id, "RECORDED", "Claude Code (hooks)", "Why?", true, "2026-12-21T17:35:47Z",
                List.of(), 0, finished ? "FINISHED" : null, null, List.of(), null, finished ? "2026-12-21T17:41:23Z" : null,
                null, null, "2026-12-21T17:41:23Z", null, null, null, null);
    }

    @Test
    @DisplayName("U-109 (REC-232): after Clear the line says Not recording for that finished investigation only; a running one and a newer one are still shown")
    void clearedOnlyWhenFinishedAndTheSame() {
        assertTrue(RecorderStatusPanel.cleared(investigation("a", true), "a"), "the cleared one, finished: Not recording");
        assertFalse(RecorderStatusPanel.cleared(investigation("b", true), "a"), "a newer one: shown");
        assertFalse(RecorderStatusPanel.cleared(investigation("a", false), "a"), "still running: never hidden");
        assertFalse(RecorderStatusPanel.cleared(investigation("a", true), null), "nothing cleared, or shown again");
    }
}
