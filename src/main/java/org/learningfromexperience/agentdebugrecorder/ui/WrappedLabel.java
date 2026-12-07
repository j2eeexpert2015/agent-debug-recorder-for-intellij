package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.util.text.StringUtil;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;

/**
 * Text that wraps at a fixed width instead of widening its dialog or settings page. Auto-wrapping (v0.3-33) did not wrap
 * in a form whose column takes the label's preferred width: the hint ran past the edge (Ayan, 2 Dec 13:37). An HTML
 * block with a width does.
 */
public final class WrappedLabel {
    /** Width of wrapped text, in the component's own pixels. */
    public static final int WIDTH = 560;

    private WrappedLabel() {
    }

    public static @NotNull JBLabel of(@NotNull String text, boolean small) {
        JBLabel label = new JBLabel(html(text));
        if (small) label.setComponentStyle(UIUtil.ComponentStyle.SMALL);
        return label;
    }

    /** The label text for {@code text}, also for a label whose text changes (REC-163). */
    public static @NotNull String html(@NotNull String text) {
        return "<html><div style='width:" + WIDTH + "px'>" + StringUtil.escapeXmlEntities(text) + "</div></html>";
    }
}
