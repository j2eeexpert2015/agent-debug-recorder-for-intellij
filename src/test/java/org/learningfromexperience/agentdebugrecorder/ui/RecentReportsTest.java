package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link RecentReports}.
 *
 * @author Ayan Dutta
 */
class RecentReportsTest {

    @Test
    @DisplayName("UI-02: newest HTML reports first, only the folder itself, limited")
    void newestFirst(@TempDir Path folder) throws Exception {
        for (int i = 1; i <= 10; i++) {
            Path f = Files.writeString(folder.resolve("Report-" + i + ".html"), "x");
            Files.setLastModifiedTime(f, FileTime.fromMillis(1_000_000L * i));
        }
        Files.writeString(folder.resolve("notes.txt"), "x");
        Files.createDirectories(folder.resolve("capture"));
        Files.writeString(folder.resolve("capture").resolve("old.html"), "x");

        List<String> names = RecentReports.newest(folder, RecentReports.MAX).stream()
                .map(p -> p.getFileName().toString()).toList();
        assertEquals(8, names.size());
        assertEquals("Report-10.html", names.get(0));
        assertEquals("Report-3.html", names.get(7));
    }

    @Test
    @DisplayName("UI-03: a missing folder gives an empty list")
    void missingFolder(@TempDir Path folder) {
        assertEquals(List.of(), RecentReports.newest(folder.resolve("nothing"), 8));
    }
}
