package org.learningfromexperience.agentdebugrecorder;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * REC-304: what JetBrains Marketplace checks in plugin.xml at an upload (Approval Guidelines 1.2 to 1.4; Common errors and
 * warnings), so a mistake shows here and not at the upload. Reads the source file: the IDE's own jars have a plugin.xml too.
 */
class MarketplaceDescriptorTest {

    private static Element root;

    @BeforeAll
    static void read() throws Exception {
        root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(Path.of("src", "main", "resources", "META-INF", "plugin.xml").toFile()).getDocumentElement();
    }

    private static String text(String tag) {
        return root.getElementsByTagName(tag).item(0).getTextContent().strip();
    }

    @Test
    @DisplayName("MP-1: name and id: at most 30 characters, without plugin, IntelliJ or JetBrains; vendor with email and https site")
    void nameAndVendor() {
        String name = text("name");
        assertTrue(name.length() <= 30, name);
        for (String word : new String[] {"plugin", "intellij", "jetbrains"}) {
            assertFalse(name.toLowerCase(Locale.ROOT).contains(word), name);
            assertFalse(text("id").toLowerCase(Locale.ROOT).contains(word), text("id"));
        }
        Element vendor = (Element) root.getElementsByTagName("vendor").item(0);
        assertTrue(vendor.getAttribute("email").contains("@") && vendor.getAttribute("url").startsWith("https://"));
    }

    @Test
    @DisplayName("MP-2: description: English letters only, a first line of 40 to 170 characters, https links only")
    void description() {
        String html = text("description");
        assertTrue(html.chars().allMatch(c -> c < 128), "only plain Latin characters");
        assertFalse(html.contains("http://"), "https links only");
        String first = html.substring(0, html.indexOf("</p>")).replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").strip();
        assertTrue(first.length() >= 40 && first.length() <= 170, first.length() + ": " + first);
    }

    @Test
    @DisplayName("MP-3: Java is required, so the plugin is not offered for IDEs it is not tried in; nothing is declared twice")
    void javaIsRequired() {
        NodeList depends = root.getElementsByTagName("depends");
        Map<String, String> optional = new HashMap<>();
        for (int i = 0; i < depends.getLength(); i++) {
            Element d = (Element) depends.item(i);
            optional.put(d.getTextContent().strip(), d.getAttribute("optional"));
        }
        assertEquals(depends.getLength(), optional.size(), "declared twice");
        assertEquals("", optional.get("com.intellij.java"));
    }
}
