package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * Reads an agent settings file and replaces it safely. Plain Java (java.nio), unit-tested on real temporary folders.
 *
 * <ul>
 *     <li>Reading refuses symbolic links, files over {@link #MAX_BYTES} and text that is not valid UTF-8.</li>
 *     <li>Replacing first reads the file again: if it changed since the snapshot (or appeared, or disappeared), nothing
 *     is written ({@link Changed}). Then it writes a temporary file in the same folder and moves it over the target in
 *     one step ({@code ATOMIC_MOVE}), so the file is never half-written. Where the folder doesn't support that, nothing
 *     is written. The temporary file is always cleaned up.</li>
 * </ul>
 *
 * <p>Known limit: between the second read and the move, another program could still write the file; the window is
 * milliseconds. No locking scheme can rule this out across programs that don't share it.
 */
public final class SettingsFile {

    /** Larger settings files are refused (Claude Code settings are a few kilobytes). */
    public static final long MAX_BYTES = 1024 * 1024;

    /** The file as read: whether it existed, its text and a digest of its bytes. */
    public record Snapshot(@NotNull Path path, boolean exists, @Nullable String text, byte @NotNull [] digest) {
    }

    /** The file changed since it was read; read it again and show the user a fresh preview. */
    public static final class Changed extends IOException {
        public Changed() {
            super("The settings file changed since it was read");
        }
    }

    /** The file can't be used: a link, too large or not UTF-8. The message says which. */
    public static final class Refused extends IOException {
        public Refused(@NotNull String message) {
            super(message);
        }
    }

    private SettingsFile() {
    }

    public static @NotNull Snapshot read(@NotNull Path path) throws IOException {
        Path parent = path.getParent();
        if (parent != null && Files.isSymbolicLink(parent))
            throw new Refused("The folder " + parent.getFileName() + " is a symbolic link; set up by hand instead");
        if (Files.isSymbolicLink(path))
            throw new Refused("The settings file is a symbolic link; set up by hand instead");
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return new Snapshot(path, false, null, new byte[0]);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new Refused("The settings path is not a file");
        if (Files.size(path) > MAX_BYTES) throw new Refused("The settings file is larger than 1 MB");
        byte[] bytes = Files.readAllBytes(path);
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new Refused("The settings file is not valid UTF-8 text");
        }
        return new Snapshot(path, true, text, digest(bytes));
    }

    /** Writes {@code newText} if the file is still as in {@code expected}; see the class comment. */
    public static void replace(@NotNull Snapshot expected, @NotNull String newText) throws IOException {
        Path path = expected.path();
        Snapshot now = read(path);
        if (now.exists() != expected.exists() || !Arrays.equals(now.digest(), expected.digest())) throw new Changed();
        Path folder = path.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temp = Files.createTempFile(folder, path.getFileName() + ".", ".tmp");
        try {
            Files.writeString(temp, newText, StandardCharsets.UTF_8);
            if (!expected.exists() && Files.exists(path, LinkOption.NOFOLLOW_LINKS)) throw new Changed();
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                throw new Refused("This folder doesn't support replacing a file in one step; set up by hand instead");
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Deletes the file if it is still as in {@code expected} (it must have existed); otherwise {@link Changed}. */
    public static void delete(@NotNull Snapshot expected) throws IOException {
        Snapshot now = read(expected.path());
        if (!expected.exists() || !now.exists() || !Arrays.equals(now.digest(), expected.digest())) throw new Changed();
        Files.delete(expected.path());
    }

    static byte @NotNull [] digest(byte @NotNull [] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
