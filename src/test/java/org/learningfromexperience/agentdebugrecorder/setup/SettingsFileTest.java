package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Reading and replacing the settings file on a real temporary folder (SET-13 to SET-16 in docs/testing/testing.md). */
class SettingsFileTest {

    @TempDir
    Path project;

    private Path file() {
        return project.resolve(".claude").resolve("settings.local.json");
    }

    /** No temporary files left next to the settings file. */
    private void assertNoTempFiles() throws IOException {
        if (!Files.isDirectory(file().getParent())) return;
        try (Stream<Path> files = Files.list(file().getParent())) {
            assertEquals(0, files.filter(f -> f.getFileName().toString().endsWith(".tmp")).count());
        }
    }

    @Test
    @DisplayName("SET-13: a missing file and folder: created")
    void createsFileAndFolder() throws IOException {
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        assertFalse(snapshot.exists());
        assertNull(snapshot.text());
        SettingsFile.replace(snapshot, "{}\n");
        assertEquals("{}\n", Files.readString(file()));
        assertNoTempFiles();
    }

    @Test
    @DisplayName("SET-13: an unchanged file is replaced in one step")
    void replacesUnchangedFile() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{\"a\":1}");
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        assertEquals("{\"a\":1}", snapshot.text());
        SettingsFile.replace(snapshot, "{\"a\": 2}\n");
        assertEquals("{\"a\": 2}\n", Files.readString(file()));
        assertNoTempFiles();
    }

    @Test
    @DisplayName("SET-13: changed after the preview: nothing written, the other change kept")
    void refusesWhenChangedSinceRead() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{\"a\":1}");
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        Files.writeString(file(), "{\"a\":1,\"edited\":true}");
        assertThrows(SettingsFile.Changed.class, () -> SettingsFile.replace(snapshot, "{}"));
        assertEquals("{\"a\":1,\"edited\":true}", Files.readString(file()));
        assertNoTempFiles();
    }

    @Test
    @DisplayName("SET-15: created by someone else after the preview: not overwritten")
    void refusesWhenCreatedSinceRead() throws IOException {
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{\"theirs\":true}");
        assertThrows(SettingsFile.Changed.class, () -> SettingsFile.replace(snapshot, "{}"));
        assertEquals("{\"theirs\":true}", Files.readString(file()));
    }

    @Test
    @DisplayName("SET-15: deleted by someone else after the preview: not recreated behind their back")
    void refusesWhenDeletedSinceRead() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{}");
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        Files.delete(file());
        assertThrows(SettingsFile.Changed.class, () -> SettingsFile.replace(snapshot, "{}"));
        assertFalse(Files.exists(file()));
    }

    @Test
    @DisplayName("SET-16: larger than 1 MB: refused")
    void refusesLargeFile() throws IOException {
        Files.createDirectories(file().getParent());
        Files.write(file(), new byte[(int) SettingsFile.MAX_BYTES + 1]);
        assertThrows(SettingsFile.Refused.class, () -> SettingsFile.read(file()));
    }

    @Test
    @DisplayName("SET-16: not UTF-8: refused")
    void refusesInvalidUtf8() throws IOException {
        Files.createDirectories(file().getParent());
        Files.write(file(), new byte[]{'{', (byte) 0xC3, (byte) 0x28, '}'});
        assertThrows(SettingsFile.Refused.class, () -> SettingsFile.read(file()));
    }

    @Test
    @DisplayName("SET-16: UTF-8 text (non-ASCII) is read and written as UTF-8")
    void keepsUtf8() throws IOException {
        Files.createDirectories(file().getParent());
        Files.writeString(file(), "{\"city\":\"কলকাতা\"}", StandardCharsets.UTF_8);
        SettingsFile.Snapshot snapshot = SettingsFile.read(file());
        assertTrue(snapshot.text().contains("কলকাতা"));
        SettingsFile.replace(snapshot, snapshot.text());
        assertEquals(snapshot.text(), Files.readString(file(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("SET-16: a symbolic link is refused (where the system lets the test create one)")
    void refusesSymbolicLink() throws IOException {
        Path target = project.resolve("elsewhere.json");
        Files.writeString(target, "{}");
        Files.createDirectories(file().getParent());
        try {
            Files.createSymbolicLink(file(), target);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            assumeTrue(false, "this system doesn't let the test create symbolic links (Windows without developer mode)");
        }
        assertThrows(SettingsFile.Refused.class, () -> SettingsFile.read(file()));
    }
}
