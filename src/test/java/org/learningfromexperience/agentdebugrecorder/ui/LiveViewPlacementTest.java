package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.learningfromexperience.agentdebugrecorder.ui.LiveViewPlacement.Act.HIDE;
import static org.learningfromexperience.agentdebugrecorder.ui.LiveViewPlacement.Act.NOTHING;
import static org.learningfromexperience.agentdebugrecorder.ui.LiveViewPlacement.Act.SHOW;

/** 0.5.6 (Ayan, 19 Dec 2026): when the tool window makes way for the live view opened elsewhere, and when it comes back. */
class LiveViewPlacementTest {

    @Test
    @DisplayName("U-101: Open in Separate Window hides the visible tool window; closing the window shows it again")
    void separateWindow() {
        LiveViewPlacement p = new LiveViewPlacement();
        assertEquals(HIDE, p.next(1, true));
        assertEquals(SHOW, p.next(0, false));
    }

    @Test
    @DisplayName("U-102: with the window and the editor tab open, the tool window comes back only when the last of them closes")
    void lastOneCloses() {
        LiveViewPlacement p = new LiveViewPlacement();
        assertEquals(HIDE, p.next(1, true));        // separate window
        assertEquals(NOTHING, p.next(2, false));    // editor tab too, tool window already hidden
        assertEquals(NOTHING, p.next(1, false));    // the window closes, the tab is still open
        assertEquals(SHOW, p.next(0, false));       // the tab closes
    }

    @Test
    @DisplayName("U-103: a tool window you hid yourself stays hidden when the window closes")
    void hiddenByYou() {
        LiveViewPlacement p = new LiveViewPlacement();
        assertEquals(NOTHING, p.next(1, false));
        assertEquals(NOTHING, p.next(0, false));
    }

    @Test
    @DisplayName("U-104: a tool window you show again yourself stays shown; nothing is done twice when it is already back")
    void shownByYou() {
        LiveViewPlacement p = new LiveViewPlacement();
        assertEquals(HIDE, p.next(1, true));
        assertEquals(NOTHING, p.next(1, true), "the same views open: not hidden again");
        assertEquals(NOTHING, p.next(0, true), "already visible when the window closes");
        assertEquals(NOTHING, p.next(0, false), "and not shown later by a stale decision");
    }

    @Test
    @DisplayName("U-105: a new recording shows the tool window by itself only while the live view is open nowhere else")
    void showOnStart() {
        assertTrue(LiveViewPlacement.showOnStart(0));
        assertFalse(LiveViewPlacement.showOnStart(1));
        assertFalse(LiveViewPlacement.showOnStart(2));
    }
}
