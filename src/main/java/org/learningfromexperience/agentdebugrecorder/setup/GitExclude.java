package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Keeps the personal Claude Code settings file, which holds the recorder's token, out of git. Plain Java.
 *
 * <p>Claude Code adds {@code .claude/settings.local.json} to the user's global git excludes only when Claude Code itself
 * creates the file. When the recorder creates it, the recorder adds the file to the repository's own
 * {@code .git/info/exclude}: git's standard per-clone ignore list, never committed, so {@code .gitignore} and the
 * user's global git settings stay untouched. The setup dialog shows this before anything is written.
 *
 * <p>A file that git already tracks is never given a token: {@link #tracked} asks git, when git is installed.
 */
public final class GitExclude {

    /** The line added to {@code .git/info/exclude}, relative to the repository root. */
    static final String ENTRY = "/.claude/settings.local.json";
    private static final List<String> SAME_ENTRY = List.of(ENTRY, ".claude/settings.local.json",
            "**/.claude/settings.local.json", "/.claude/", ".claude/", "/.claude", ".claude");

    public enum Exclude {
        /** The project folder is not the root of a git repository with a {@code .git} folder. */
        NO_REPOSITORY,
        /** {@code .git/info/exclude} already lists the file. */
        ALREADY_LISTED,
        /** The line will be added to {@code .git/info/exclude}. */
        WILL_ADD,
        /** {@code .git} is a file (a worktree or submodule): the user is told to exclude the file himself. */
        CANNOT_ADD
    }

    public enum Tracked { TRACKED, NOT_TRACKED, UNKNOWN }

    private GitExclude() {
    }

    public static @NotNull Exclude check(@NotNull Path root) throws IOException {
        Path git = root.resolve(".git");
        if (!Files.exists(git, LinkOption.NOFOLLOW_LINKS)) return Exclude.NO_REPOSITORY;
        if (!Files.isDirectory(git, LinkOption.NOFOLLOW_LINKS)) return Exclude.CANNOT_ADD;
        Path exclude = git.resolve("info").resolve("exclude");
        if (Files.exists(exclude) && listed(Files.readString(exclude, StandardCharsets.UTF_8)))
            return Exclude.ALREADY_LISTED;
        return Exclude.WILL_ADD;
    }

    /** Appends the entry to {@code .git/info/exclude} unless it is already there. */
    public static void add(@NotNull Path root) throws IOException {
        if (check(root) != Exclude.WILL_ADD) return;
        Path info = root.resolve(".git").resolve("info");
        Files.createDirectories(info);
        Path exclude = info.resolve("exclude");
        String existing = Files.exists(exclude) ? Files.readString(exclude, StandardCharsets.UTF_8) : "";
        String separator = existing.isEmpty() || existing.endsWith("\n") ? "" : "\n";
        String lines = separator + "# Agent Debug Recorder: personal Claude Code settings (private token)\n" + ENTRY + "\n";
        Files.writeString(exclude, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static boolean listed(@NotNull String excludeFileText) {
        for (String line : excludeFileText.split("\\R")) {
            if (SAME_ENTRY.contains(line.strip())) return true;
        }
        return false;
    }

    /**
     * Whether git tracks (or has staged) the settings file. Runs {@code git ls-files --error-unmatch}; UNKNOWN when git
     * is not installed, the folder is not a repository, or git doesn't answer within five seconds. Call off the UI
     * thread.
     */
    public static @NotNull Tracked tracked(@NotNull Path root) {
        Process process = null;
        try {
            process = new ProcessBuilder("git", "-C", root.toString(), "ls-files", "--error-unmatch", "--",
                    ".claude/settings.local.json")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            process.getOutputStream().close();
            if (!process.waitFor(5, TimeUnit.SECONDS)) return Tracked.UNKNOWN;
            return switch (process.exitValue()) {
                case 0 -> Tracked.TRACKED;
                case 1 -> Tracked.NOT_TRACKED;
                default -> Tracked.UNKNOWN;
            };
        } catch (IOException e) {
            return Tracked.UNKNOWN;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Tracked.UNKNOWN;
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
    }
}
