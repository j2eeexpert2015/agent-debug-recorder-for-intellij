package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Keeping the settings file (with its token) out of git: SET-17 in docs/testing/testing.md. */
class GitExcludeTest {

    @TempDir
    Path project;

    private Path exclude() {
        return project.resolve(".git").resolve("info").resolve("exclude");
    }

    @Test
    @DisplayName("SET-17: no .git folder: nothing to do")
    void noRepository() throws IOException {
        assertEquals(GitExclude.Exclude.NO_REPOSITORY, GitExclude.check(project));
        GitExclude.add(project);
        assertFalse(Files.exists(project.resolve(".git")));
    }

    @Test
    @DisplayName("SET-17: the line is added once to .git/info/exclude, after what is there, nowhere else")
    void addsOnce() throws IOException {
        Files.createDirectories(exclude().getParent());
        Files.writeString(exclude(), "# git ls-files --others --exclude-from=.git/info/exclude\n*.log");
        assertEquals(GitExclude.Exclude.WILL_ADD, GitExclude.check(project));
        GitExclude.add(project);
        GitExclude.add(project);
        String text = Files.readString(exclude());
        assertTrue(text.startsWith("# git ls-files --others --exclude-from=.git/info/exclude\n*.log\n"), text);
        assertEquals(1, text.lines().filter(GitExclude.ENTRY::equals).count(), text);
        assertEquals(GitExclude.Exclude.ALREADY_LISTED, GitExclude.check(project));
        assertFalse(Files.exists(project.resolve(".gitignore")), ".gitignore untouched");
    }

    @Test
    @DisplayName("SET-17: a .git folder without info/exclude: created")
    void createsExcludeFile() throws IOException {
        Files.createDirectories(project.resolve(".git"));
        GitExclude.add(project);
        assertTrue(Files.readString(exclude()).contains(GitExclude.ENTRY));
    }

    @Test
    @DisplayName("SET-17: the usual ways of writing the same rule count as listed")
    void recognisesSameRule() {
        for (String line : List.of("/.claude/settings.local.json", ".claude/settings.local.json",
                "**/.claude/settings.local.json", ".claude/", "  /.claude  "))
            assertTrue(GitExclude.listed("x\n" + line + "\ny"), line);
        assertFalse(GitExclude.listed("settings.local.json\n#/.claude/settings.local.json"));
    }

    @Test
    @DisplayName("SET-17: .git is a file (worktree or submodule): the user is asked to exclude it himself")
    void worktree() throws IOException {
        Files.writeString(project.resolve(".git"), "gitdir: ../main/.git/worktrees/x\n");
        assertEquals(GitExclude.Exclude.CANNOT_ADD, GitExclude.check(project));
    }

    @Test
    @DisplayName("SET-17: git says whether the file is tracked (skipped when git isn't installed)")
    void trackedByGit() throws Exception {
        assumeTrue(git(project.getParent(), "--version") == 0, "git is not installed");
        assertEquals(0, git(project, "init", "-q"));
        Files.createDirectories(project.resolve(".claude"));
        Files.writeString(project.resolve(".claude").resolve("settings.local.json"), "{}");
        assertEquals(GitExclude.Tracked.NOT_TRACKED, GitExclude.tracked(project));
        assertEquals(0, git(project, "add", "-f", ".claude/settings.local.json"));
        assertEquals(GitExclude.Tracked.TRACKED, GitExclude.tracked(project));
    }

    @Test
    @DisplayName("SET-17: not a repository: UNKNOWN, never TRACKED")
    void notARepository() {
        GitExclude.Tracked tracked = GitExclude.tracked(project);
        assertTrue(tracked == GitExclude.Tracked.UNKNOWN || tracked == GitExclude.Tracked.NOT_TRACKED, tracked.name());
    }

    private static int git(Path folder, String... args) {
        try {
            String[] command = new String[args.length + 3];
            command[0] = "git";
            command[1] = "-C";
            command[2] = folder.toString();
            System.arraycopy(args, 0, command, 3, args.length);
            Process process = new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return -1;
            }
            return process.exitValue();
        } catch (IOException e) {
            return -1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }
}
