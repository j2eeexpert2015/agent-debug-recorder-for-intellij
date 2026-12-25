package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Claude Code skill Set Up Agent Recording (Claude Code) writes into the project (Ayan, 2 Dec 2026, 11:02-11:07):
 * {@code .claude/skills/agent-debug-recorder/SKILL.md} (named intellij-debugging before 0.5.10, REC-222). It tells Claude how to start a debug session with IntelliJ's
 * debugger tools and how to wait for a slow launch: after a timeout, check the debugger status every 15 to 20 s for up
 * to N minutes, never launch a second time. N comes from the project's setting (Settings | Tools | Agent Debug
 * Recorder, or the Set Up dialog), {@link #DEFAULT_MINUTES} when never set. Since REC-116 also how long to wait for the
 * started program to be ready (M minutes, {@link #DEFAULT_READY_MINUTES} when never set). Plain Java, text in and text
 * out.
 *
 * <p>Ours or yours: the last line of the file is a marker with a digest of everything above it. A file with the marker
 * and a matching digest is ours, as we wrote it, and may be updated or removed. A file whose digest no longer matches
 * was edited by hand and is left alone; a file without the marker is someone else's skill and is left alone too.
 */
public final class DebugSkill {

    /** Minutes to keep checking for a slow debug launch (5 since REC-116, Ayan 5 Dec 2026 10:07; 3 before). */
    public static final int DEFAULT_MINUTES = 5, MIN_MINUTES = 1, MAX_MINUTES = 15;
    /** Minutes to keep checking that the program is ready after the session started (REC-116, Ayan 5 Dec 2026). */
    public static final int DEFAULT_READY_MINUTES = 5, MIN_READY_MINUTES = 1, MAX_READY_MINUTES = 30;
    /** REC-227 (0.5.11; Ayan, 21 Dec): attempts at a fix before the agent stops and reports what it tried. */
    public static final int DEFAULT_FIX_ATTEMPTS = 3, MIN_FIX_ATTEMPTS = 1, MAX_FIX_ATTEMPTS = 5;
    public static final boolean DEFAULT_BUILD_FIRST = false;
    public static final boolean DEFAULT_INSTALL = true;
    /** REC-237: the picture in the Conclusion, and what the skill asks of the answer for it. */
    public static final boolean DEFAULT_PICTURE = true;
    private static final Pattern WITH_PICTURE = Pattern.compile("(?s)\\{\\{#PICTURE}}\\n(.*?)\\{\\{/PICTURE}}\\n"),
            WITHOUT_PICTURE = Pattern.compile("(?s)\\{\\{\\^PICTURE}}\\n(.*?)\\{\\{/PICTURE}}\\n");
    static final String MARKER_START = "<!-- Written by Agent Debug Recorder for IntelliJ (Set Up Agent Recording). Edits are kept; sha256=";
    /** Ours as written since v0.3-35, or as v0.3-32..34 wrote it ("(Set Up Claude Code)"), so an older skill is still ours. */
    private static final Pattern MARKER = Pattern.compile("\\n<!-- Written by Agent Debug Recorder for IntelliJ \\(Set Up (?:Agent Recording|Claude Code)\\)\\. Edits are kept; sha256=([0-9a-f]{64}) -->");
    private static final String TEMPLATE = template();

    /** What is in the skill's place now. */
    public enum Found { NONE, OURS, OURS_EDITED, OTHER }

    /**
     * What Set Up or Remove does with the skill.
     *
     * @param newText the text to write, or null
     * @param delete  remove the file (ours, unedited)
     * @param change    one line for the dialog, saying what happens
     * @param removeOld also remove the skill under its name before 0.5.10 (ours, unedited; REC-222)
     */
    public record Plan(@Nullable String newText, boolean delete, @NotNull String change, boolean removeOld) {
        /** Nothing about the old skill (REC-222). */
        public Plan(@Nullable String newText, boolean delete, @NotNull String change) {
            this(newText, delete, change, false);
        }

        public boolean writes() {
            return newText != null || delete || removeOld;
        }
    }

    private DebugSkill() {
    }

    /**
     * REC-222 (Ayan, 20 Dec 2026 13:48: keep clear of IntelliJ's own ij-debugger and of the IntelliJ name): the skill's
     * name, its folder and the {@code name:} in its front matter.
     */
    public static final String NAME = "agent-debug-recorder";
    /** The name before 0.5.10: Set Up replaces such a skill (unedited) with the new one; Remove and uninstall take it out. */
    public static final String OLD_NAME = "intellij-debugging";

    public static @NotNull Path file(@NotNull Path root) {
        return root.resolve(".claude").resolve("skills").resolve(NAME).resolve("SKILL.md");
    }

    /** Where the skill was before 0.5.10 (REC-222). */
    public static @NotNull Path oldFile(@NotNull Path root) {
        return root.resolve(".claude").resolve("skills").resolve(OLD_NAME).resolve("SKILL.md");
    }

    public static int clamp(int minutes) {
        return Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, minutes));
    }

    public static int clampReady(int minutes) {
        return Math.max(MIN_READY_MINUTES, Math.min(MAX_READY_MINUTES, minutes));
    }

    public static int clampFix(int attempts) {
        return Math.max(MIN_FIX_ATTEMPTS, Math.min(MAX_FIX_ATTEMPTS, attempts));
    }

    /** The skill for these settings, with its marker; the program's ready wait at its default. */
    public static @NotNull String render(int minutes, boolean buildFirst, @NotNull String serverName) {
        return render(minutes, DEFAULT_READY_MINUTES, buildFirst, serverName);
    }

    /** The skill for these settings, with its marker; the fix attempts at their default. */
    public static @NotNull String render(int minutes, int readyMinutes, boolean buildFirst, @NotNull String serverName) {
        return render(minutes, readyMinutes, DEFAULT_FIX_ATTEMPTS, buildFirst, serverName);
    }

    /** The skill for these settings, with its marker; with the picture, as by default. */
    public static @NotNull String render(int minutes, int readyMinutes, int fixAttempts, boolean buildFirst, @NotNull String serverName) {
        return render(minutes, readyMinutes, fixAttempts, buildFirst, DEFAULT_PICTURE, serverName);
    }

    /** The skill for these settings, with its marker. Without the picture its text is the one from before REC-234. */
    public static @NotNull String render(int minutes, int readyMinutes, int fixAttempts, boolean buildFirst, boolean picture, @NotNull String serverName) {
        String body = WITH_PICTURE.matcher(WITHOUT_PICTURE.matcher(TEMPLATE).replaceAll(picture ? "" : "$1")).replaceAll(picture ? "$1" : "")
                .replace("{{BUILD_FIRST}}", buildFirst
                        ? "- Build the project first with `mcp__{{SERVER}}__build_project` and wait for it to finish.\n" : "")
                .replace("{{SERVER}}", serverName)
                .replace("{{READY_MINUTES}}", Integer.toString(clampReady(readyMinutes)))
                .replace("{{FIX_ATTEMPTS}}", clampFix(fixAttempts) + (clampFix(fixAttempts) == 1 ? " attempt" : " attempts"))
                .replace("{{MINUTES}}", Integer.toString(clamp(minutes)));
        if (!body.endsWith("\n")) body += "\n";
        return body + MARKER_START + digest(body) + " -->\n";
    }

    /** The same skill, marked, under another name: how an older version wrote it (tests, REC-222). */
    static @NotNull String named(@NotNull String skill, @NotNull String name) {
        String body = skill.substring(0, skill.indexOf(MARKER_START)).replace("name: " + NAME + "\n", "name: " + name + "\n");
        return body + MARKER_START + digest(body) + " -->\n";
    }

    public static @NotNull Found found(@Nullable String text) {
        if (text == null) return Found.NONE;
        String normal = text.replace("\r\n", "\n");
        Matcher m = MARKER.matcher(normal);
        if (!m.find()) return Found.OTHER;
        String body = normal.substring(0, m.start() + 1);
        boolean nothingAfter = normal.substring(m.end()).isBlank();   // text added below the marker is an edit too
        return nothingAfter && digest(body).equals(m.group(1)) ? Found.OURS : Found.OURS_EDITED;
    }

    /** Set Up: write ours (new, or updated when unedited); leave an edited one or someone else's alone. */
    public static @NotNull Plan configure(@Nullable String current, @NotNull String wanted) {
        return switch (found(current)) {
            case NONE -> new Plan(wanted, false, "Add the debugging skill .claude/skills/agent-debug-recorder/SKILL.md");
            case OURS -> wanted.equals(current.replace("\r\n", "\n"))
                    ? new Plan(null, false, "The debugging skill is already up to date")
                    : body(wanted).equals(body(current))
                    ? new Plan(wanted, false, "Update the debugging skill (written by an older Agent Debug Recorder)")
                    : new Plan(wanted, false, "Update the debugging skill (newer text or changed settings)");
            case OURS_EDITED -> new Plan(null, false, "The debugging skill was edited by hand: left as it is");
            case OTHER -> new Plan(null, false, "A skill named agent-debug-recorder that the recorder did not write is there: left as it is");
        };
    }

    /** Remove: delete ours when unedited; leave an edited one or someone else's. */
    /**
     * REC-220 (Ayan, 20 Dec 2026 13:27): Remove, when you chose "delete the edited skill too": our skill goes even if you
     * edited it. A skill named agent-debug-recorder that the recorder did not write is never removed.
     */
    public static @NotNull Plan removeEdited(@Nullable String current) {
        return found(current) == Found.OURS_EDITED
                ? new Plan(null, true, "Remove the debugging skill .claude/skills/agent-debug-recorder/SKILL.md, although it was edited (your choice)")
                : remove(current);
    }

    public static @NotNull Plan remove(@Nullable String current) {
        return switch (found(current)) {
            case NONE -> new Plan(null, false, "No debugging skill to remove");
            case OURS -> new Plan(null, true, "Remove the debugging skill .claude/skills/agent-debug-recorder/SKILL.md");
            case OURS_EDITED -> new Plan(null, false, "The debugging skill was edited by hand: kept (delete it yourself if you like)");
            case OTHER -> new Plan(null, false, "A skill named agent-debug-recorder that the recorder did not write is there: kept");
        };
    }

    /**
     * The skill without its marker: the same body under another marker is the same skill written by an older version
     * (the marker changed in v0.3-35), so Set Up says that instead of "new settings" (Ayan, 2 Dec 13:51).
     */
    private static @NotNull String body(@NotNull String text) {
        String normal = text.replace("\r\n", "\n");
        Matcher m = MARKER.matcher(normal);
        return m.find() ? normal.substring(0, m.start() + 1) : normal;
    }

    static @NotNull String digest(@NotNull String body) {
        return HexFormat.of().formatHex(SettingsFile.digest(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static String template() {
        try (InputStream in = DebugSkill.class.getResourceAsStream("/claude/agent-debug-recorder/SKILL.md")) {
            if (in == null) throw new IllegalStateException("Missing resource /claude/agent-debug-recorder/SKILL.md");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
