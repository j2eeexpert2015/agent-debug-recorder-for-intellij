package org.learningfromexperience.agentdebugrecorder;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plugin's own icon files: every size the IntelliJ Platform SDK asks for (Plugin Logo; Icons), light and dark, in its
 * colours (v0.3-36); since the docs and branding brief, step 5, the Agent Debug Recorder mark (option C, Ayan 3 Dec
 * 2026), and every dark file is its light file with the dark colours.
 */
class IconFilesTest {

    private static final Map<String, String> TOOL_DARK = Map.of("#6C707E", "#CED0D6", "#E55765", "#DB5C5C");
    private static final Map<String, String> CLASSIC_DARK = Map.of("#6E6E6E", "#AFB1B3", "#E55765", "#DB5C5C");
    private static final Map<String, String> LOGO_DARK = Map.of("#ffffff", "#152238", "#d5dfea", "#2d3b50",
            "#2563eb", "#60a5fa", "#7c3aed", "#a78bfa", "#e11d48", "#fb7185");

    /** light file, dark file, size in px, light-to-dark colours. */
    private record Pair(String light, String dark, int size, Map<String, String> colours) {}

    private static final List<Pair> PAIRS = List.of(
            new Pair("/META-INF/pluginIcon.svg", "/META-INF/pluginIcon_dark.svg", 40, LOGO_DARK),
            new Pair("/icons/expui/toolwindow/recorder@20x20.svg", "/icons/expui/toolwindow/recorder@20x20_dark.svg", 20, TOOL_DARK),
            new Pair("/icons/expui/toolwindow/recorder.svg", "/icons/expui/toolwindow/recorder_dark.svg", 16, TOOL_DARK),
            new Pair("/icons/recorderFile.svg", "/icons/recorderFile_dark.svg", 16, TOOL_DARK),
            new Pair("/icons/recorder.svg", "/icons/recorder_dark.svg", 13, CLASSIC_DARK));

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

    private static final Pattern COLOUR = Pattern.compile("#[0-9A-Fa-f]{6}");

    private static String read(String path) throws IOException {
        try (InputStream in = IconFilesTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            // Line endings do not matter (a checkout on Windows may have CRLF).
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private static Set<String> colours(String svg) {
        Set<String> found = new TreeSet<>();
        Matcher m = COLOUR.matcher(svg);
        while (m.find()) found.add(m.group());
        return found;
    }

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

    @Test
    @DisplayName("U-63: every icon has its size, and each dark file is its light file with the dark colours")
    void sizesAndDarkVariants() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Pair p : PAIRS) {
            String light = read(p.light()), dark = read(p.dark());
            String size = "width=\"" + p.size() + "\" height=\"" + p.size() + "\"";
            if (!light.contains(size)) problems.add(p.light() + ": not " + p.size() + " px");
            if (!dark.contains(size)) problems.add(p.dark() + ": not " + p.size() + " px");
            String expected = light;
            for (var c : p.colours().entrySet()) expected = expected.replace(c.getKey(), c.getValue());
            if (!expected.equals(dark)) problems.add(p.dark() + ": not the light file with the dark colours");
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("U-64: the tool window and tab icons use JetBrains' greys and only the red record dot as colour")
    void toolWindowColours() throws IOException {
        for (Pair p : PAIRS) {
            if (p.colours() == LOGO_DARK) continue;
            for (String path : List.of(p.light(), p.dark())) {
                Set<String> allowed = new TreeSet<>(p.colours().keySet());
                allowed.addAll(p.colours().values());
                Set<String> used = colours(read(path));
                assertTrue(allowed.containsAll(used), path + " uses " + used + ", allowed " + allowed);
            }
        }
    }

    @Test
    @DisplayName("U-66: the Tools menu entry Agent Debug Recorder shows the mark (16 px, with a dark variant)")
    void toolsMenuIcon() throws IOException {
        String xml = read("/META-INF/plugin.xml");
        assertTrue(xml.contains("<group id=\"AgentDebugRecorder.ToolsMenu\" popup=\"true\" icon=\"/icons/recorderFile.svg\">"),
                "the Tools menu group names its icon");
        assertTrue(read("/icons/recorderFile.svg").contains("width=\"16\" height=\"16\""), "a 16 px menu icon");
        read("/icons/recorderFile_dark.svg");
    }

    @Test
    @DisplayName("U-65: the plugin logo is small (the SDK: ideally under 2-3 kB) and keeps its 4 px transparent border")
    void pluginLogo() throws IOException {
        for (String path : List.of("/META-INF/pluginIcon.svg", "/META-INF/pluginIcon_dark.svg")) {
            String svg = read(path);
            assertTrue(svg.getBytes(StandardCharsets.UTF_8).length < 3000, path + " is under 3 kB");
            assertTrue(svg.toLowerCase(Locale.ROOT).contains("<rect x=\"4\" y=\"4\" width=\"32\" height=\"32\""),
                    path + ": the tile is the 32 px square inside the 40 px logo");
        }
    }
}
