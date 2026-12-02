package org.learningfromexperience.agentdebugrecorder;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The recorder's icon files (v0.3-36): every size the IntelliJ Platform SDK asks for, light and dark, in its colors. */
class IconFilesTest {

    /** File, size, outline color. The red record dot: #E55765 light, #DB5C5C dark. */
    private static final Map<String, Object[]> FILES = Map.ofEntries(
            Map.entry("/icons/recorder.svg", new Object[] {13, "#6E6E6E", "#E55765"}),
            Map.entry("/icons/recorder_dark.svg", new Object[] {13, "#AFB1B3", "#DB5C5C"}),
            Map.entry("/icons/expui/toolwindow/recorder.svg", new Object[] {16, "#6C707E", "#E55765"}),
            Map.entry("/icons/expui/toolwindow/recorder_dark.svg", new Object[] {16, "#CED0D6", "#DB5C5C"}),
            Map.entry("/icons/expui/toolwindow/recorder@20x20.svg", new Object[] {20, "#6C707E", "#E55765"}),
            Map.entry("/icons/expui/toolwindow/recorder@20x20_dark.svg", new Object[] {20, "#CED0D6", "#DB5C5C"}),
            Map.entry("/icons/recorderFile.svg", new Object[] {16, "#6C707E", "#E55765"}),
            Map.entry("/icons/recorderFile_dark.svg", new Object[] {16, "#CED0D6", "#DB5C5C"}));

    @Test
    @DisplayName("U-54: the icon files: Classic 13 px, New UI 16 and 20 px, editor tab 16 px, each light and dark, gray outline and red dot; the New UI mapping names them")
    void iconFiles() throws IOException {
        for (Map.Entry<String, Object[]> e : FILES.entrySet()) {
            String svg = read(e.getKey());
            int size = (Integer) e.getValue()[0];
            assertTrue(svg.contains("width=\"" + size + "\" height=\"" + size + "\""), e.getKey() + " is " + size + " px");
            assertTrue(svg.contains("stroke=\"" + e.getValue()[1] + "\""), e.getKey() + " outline");
            assertTrue(svg.contains("fill=\"" + e.getValue()[2] + "\""), e.getKey() + " record dot");
        }
        String mapping = read("/AgentDebugRecorderIconMappings.json");
        assertTrue(mapping.contains("\"toolwindow\"") && mapping.contains("\"recorder.svg\": \"icons/recorder.svg\""), mapping);
        assertTrue(!mapping.contains("recorderIdle"), "no gray-dot icon (v0.3-37a)");
        String pluginXml = read("/META-INF/plugin.xml");
        assertTrue(pluginXml.contains("icon=\"/icons/recorder.svg\"") && !pluginXml.contains("AllIcons.Actions.StartDebugger"),
                "the tool window uses our red-dot icon, not IntelliJ's Debug icon");
        // the test reads plugin.xml as Gradle's patchPluginXml rewrote it, so only the parts are checked, not the layout
        assertTrue(pluginXml.contains("<iconMapper") && pluginXml.contains("mappingFile=\"AgentDebugRecorderIconMappings.json\""),
                "the New UI icon mapping is registered");
    }

    private static String read(String path) throws IOException {
        try (InputStream in = IconFilesTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
