package org.learningfromexperience.agentdebugrecorder.ui;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The newest HTML reports in the {@code debug-reports} folder, for the tool window's "Recent reports" list. Only the
 * folder itself is read (not {@code capture} or other sub folders). Plain Java, no IntelliJ classes.
 *
 * @author Ayan Dutta
 */
final class RecentReports {

    /** How many reports the list shows. */
    static final int MAX = 8;

    private RecentReports() {
    }

    /** Up to {@code max} {@code .html} files of {@code folder}, newest first; empty when the folder is missing. */
    static @NotNull List<Path> newest(@NotNull Path folder, int max) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".html"))
                    .sorted(Comparator.comparing(RecentReports::modified).reversed()
                            .thenComparing(p -> p.getFileName().toString(), Comparator.reverseOrder()))
                    .limit(Math.max(0, max))
                    .toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    private static FileTime modified(Path p) {
        try {
            return Files.getLastModifiedTime(p);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }
}
