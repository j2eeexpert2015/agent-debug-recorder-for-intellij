package org.learningfromexperience.agentdebugrecorder;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** The plugin's texts (AgentDebugRecorderBundle.properties). */
class BundleKeysTest {

    @Test
    @DisplayName("U-62: every text key is defined once (a second definition silently replaces the first)")
    void noKeyTwice() throws IOException {
        List<String> twice = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (InputStream in = BundleKeysTest.class.getResourceAsStream("/messages/AgentDebugRecorderBundle.properties")) {
            assertNotNull(in, "the bundle is on the classpath");
            String previous = "";
            for (String line : new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).split("\\R")) {
                boolean continued = previous.endsWith("\\");
                previous = line;
                String t = line.strip();
                if (continued || t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue;
                int end = 0;
                while (end < t.length() && "=: \t".indexOf(t.charAt(end)) < 0) end++;
                String key = t.substring(0, end);
                if (!seen.add(key)) twice.add(key);
            }
        }
        assertEquals(List.of(), twice, "keys defined more than once (v0.3-40: status.paused showed \"Paused at {0}\")");
    }
}
