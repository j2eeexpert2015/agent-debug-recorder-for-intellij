package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * U-70: when the shared live view update is built again ({@link LiveViewUpdates#stale}).
 *
 * @author Ayan Dutta
 */
class LiveViewUpdatesTest {

    private static final Path REPORT = Path.of("debug-reports", "ShopFlow-v5.html");

    @Test
    @DisplayName("U-70 a new build only when needed: first time, a change, a new report, or an open recording's build older than 5 s")
    void staleOnlyWhenNeeded() {
        long t = 1_000_000;
        LiveViewUpdates.Built built = new LiveViewUpdates.Built(7, null, t, "adUpdate({});");

        assertTrue(LiveViewUpdates.stale(null, 0, null, false, t), "nothing built yet");
        assertTrue(LiveViewUpdates.stale(built, 8, null, false, t + 10), "the recording changed");
        assertTrue(LiveViewUpdates.stale(built, 7, REPORT, false, t + 10), "the report was written (not in the revision)");
        assertFalse(LiveViewUpdates.stale(built, 7, null, true, t + 4_999), "open recording, no change, built 5 s ago at most");
        assertTrue(LiveViewUpdates.stale(built, 7, null, true, t + LiveViewUpdates.REBUILD_MS), "open recording: once every 5 s");
        assertFalse(LiveViewUpdates.stale(built, 7, null, false, t + 60_000), "nothing recorded and no change: no work");
    }
}
