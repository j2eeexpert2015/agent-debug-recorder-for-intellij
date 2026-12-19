package org.learningfromexperience.agentdebugrecorder.ui;

/**
 * When the bottom tool window makes way for the live view opened elsewhere (0.5.6, Ayan 19 Dec 2026). Open in Separate
 * Window and Open in Editor show the same page as the tool window; with both showing, each draws every update, and on a
 * small machine the extra work made clicks in the live view go unanswered. So opening the view elsewhere moves it
 * there, as IntelliJ's own Terminal "Move to Editor" does: the tool window hides, and it comes back when the last of
 * those views closes, if it was this class that hid it.
 *
 * <p>Only the change counts, not the state: the tool window is hidden when a new view opens elsewhere, not on every
 * check, so a tool window you show again yourself stays shown. No IntelliJ classes here, so the rules have plain unit
 * tests ({@code LiveViewPlacementTest}). Used on the UI thread only.
 *
 * @author Ayan Dutta
 */
final class LiveViewPlacement {

    /** What to do with the tool window. */
    enum Act { HIDE, SHOW, NOTHING }

    /** How many views were open elsewhere at the last check. */
    private int before;
    /** The tool window was hidden by this class and not shown again since. */
    private boolean hiddenByUs;

    /**
     * Called whenever a view elsewhere opens or closes.
     *
     * @param elsewhere   how many views are open now outside the tool window (the separate window, the editor tab)
     * @param toolVisible whether the tool window is visible now
     */
    Act next(int elsewhere, boolean toolVisible) {
        int was = before;
        before = elsewhere;
        if (elsewhere > was) {
            if (!toolVisible) return Act.NOTHING;
            hiddenByUs = true;
            return Act.HIDE;
        }
        if (elsewhere == 0 && was > 0 && hiddenByUs) {
            hiddenByUs = false;
            return toolVisible ? Act.NOTHING : Act.SHOW;
        }
        return Act.NOTHING;
    }

    /** Whether a new recording may show the tool window by itself: not while the live view is open elsewhere. */
    static boolean showOnStart(int elsewhere) {
        return elsewhere == 0;
    }
}
