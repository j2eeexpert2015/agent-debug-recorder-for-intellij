package org.learningfromexperience.agentdebugrecorder;

import com.intellij.openapi.util.IconLoader;

import javax.swing.Icon;

/**
 * The recorder's own icons (Ayan, 2 Dec 14:01, v0.3-36): a recording card, the outline in IntelliJ's icon gray, the
 * record dot in IntelliJ's red; the same picture as the plugin icon. Until v0.3-35 the tool window used IntelliJ's
 * Debug icon, which made it look like the Debug tool window. IntelliJ picks the {@code _dark} files in a dark theme and,
 * in the New UI, the tool window icons in {@code icons/expui/toolwindow} (mapped in AgentDebugRecorderIconMappings.json).
 */
public final class AgentDebugRecorderIcons {
    /**
     * Tool window button, always with the red record dot, which is what makes it findable among IntelliJ's gray buttons
     * (Ayan, 2 Dec 16:11: a gray-dot "not recording" icon was "dull, colorless"). While recording, ToolWindowIcon adds
     * IntelliJ's green "running" badge, as the Run button does. 13x13 in the Classic UI; 16x16 and 20x20 in the New UI
     * through the icon mapping.
     */
    public static final Icon TOOL_WINDOW = IconLoader.getIcon("/icons/recorder.svg", AgentDebugRecorderIcons.class);
    /** The live view's editor tab, 16x16. */
    public static final Icon LIVE_VIEW = IconLoader.getIcon("/icons/recorderFile.svg", AgentDebugRecorderIcons.class);

    private AgentDebugRecorderIcons() {
    }
}
