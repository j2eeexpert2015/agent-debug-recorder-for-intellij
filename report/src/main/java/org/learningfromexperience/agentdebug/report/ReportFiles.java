package org.learningfromexperience.agentdebug.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Names of report files (OPEN-30): one HTML file per investigation, named so a person recognizes it,
 * {@code <application>-v<n>.html}, for example {@code OrdersApplication-v3.html} (Ayan, 29 Nov: a version number
 * instead of the date and time, which made long names that were hard to tell apart).
 *
 * <p>The application is what the investigation launched (main class, or test class and method); without a launch it
 * is {@value #NO_TARGET}. The version is one more than the highest already in the folder for that application: the
 * first report is {@code -v1}; with {@code -v1} and {@code -v2} there, the next is {@code -v3}; a deleted version is
 * not reused while a higher one exists. Files named the old way ({@code OrdersApplication_2026-11-24_10-39-31.html})
 * are left alone and do not count. The date and time are in the report itself.
 *
 * <p>REC-160 (Ayan, 7 Dec 17:47): recordings of the IntelliJ plugin also say what kind of work they hold,
 * {@code <application>-debug-v<n>.html} when no code was changed and {@code <application>-fix-v<n>.html} when the agent
 * changed code; each kind has its own versions. Eclipse reports keep the plain name.
 *
 * <p>Part of the event model on purpose: the MCP server decides the path, so it can print it and tell the agent,
 * and the writer only writes there (ADR-009, the model knows nothing about any writer).
 *
 * @author Ayan Dutta
 */
public final class ReportFiles {

    public static final String NO_TARGET = "Investigation";
    public static final String EXTENSION = ".html";
    private static final String VERSION = "-v";
    private static final int MAX_TARGET_LENGTH = 80;

    private ReportFiles() { }

    /** REC-160: the two kinds of report, in their file names. */
    public static final String DEBUG = "debug", FIX = "fix";

    /** {@code OrdersApplication-v3.html}. */
    public static String fileName(String target, int version) {
        return fileName(target, null, version);
    }

    /** {@code ShopFlow-debug-v1.html}, {@code ShopFlow-fix-v2.html}; without a kind as {@link #fileName(String, int)}. */
    public static String fileName(String target, String kind, int version) {
        return stem(target, kind) + version + EXTENSION;
    }

    private static String stem(String target, String kind) {
        return safe(target) + (kind == null ? "" : "-" + kind) + VERSION;
    }

    /** The kind in a report's file name ({@value #DEBUG} or {@value #FIX}), or null for a plain name. */
    public static String kindOf(Path file) {
        String name = file == null || file.getFileName() == null ? "" : file.getFileName().toString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i).*-(debug|fix)-v[0-9]{1,9}\\.html$").matcher(name);
        return m.matches() ? m.group(1).toLowerCase(java.util.Locale.ROOT) : null;
    }

    /**
     * The next version's file in {@code folder} for {@code target}: one more than the highest version there or in
     * {@code taken} (reports chosen but not written yet), never an existing file. The chosen path is added to
     * {@code taken}. {@code start} and {@code zone} are no longer part of the name (29 Nov); kept so callers stay as
     * they are.
     */
    public static Path reserve(Path folder, String target, Instant start, ZoneId zone, Set<Path> taken) {
        return reserve(folder, target, null, taken);
    }

    /** As above, with the kind in the name (REC-160); null: the plain name. */
    public static Path reserve(Path folder, String target, String kind, Set<Path> taken) {
        int version = highestVersion(folder, target, kind, taken) + 1;
        Path candidate = folder.resolve(fileName(target, kind, version)).toAbsolutePath().normalize();
        while (Files.exists(candidate) || taken.contains(candidate))
            candidate = folder.resolve(fileName(target, kind, ++version)).toAbsolutePath().normalize();
        taken.add(candidate);
        return candidate;
    }

    /** The highest {@code n} of {@code <target>-v<n>.html} in the folder and in {@code taken}; 0 when none. */
    static int highestVersion(Path folder, String target, Set<Path> taken) {
        return highestVersion(folder, target, null, taken);
    }

    static int highestVersion(Path folder, String target, String kind, Set<Path> taken) {
        String stem = stem(target, kind);
        int highest = 0;
        List<String> names = new ArrayList<>();
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                files.forEach(f -> names.add(f.getFileName().toString()));
            } catch (IOException | RuntimeException unreadable) {
                // An unreadable folder: start at v1; reserve() still never picks an existing file.
            }
        }
        for (Path t : taken) if (t.getFileName() != null) names.add(t.getFileName().toString());
        for (String name : names) {
            // Windows file names ignore case, so "ordersapplication-v2.html" counts too.
            if (name.length() <= stem.length() + EXTENSION.length() || !name.regionMatches(true, 0, stem, 0, stem.length())
                    || !name.regionMatches(true, name.length() - EXTENSION.length(), EXTENSION, 0, EXTENSION.length()))
                continue;
            String digits = name.substring(stem.length(), name.length() - EXTENSION.length());
            if (!digits.matches("[0-9]{1,9}")) continue;
            highest = Math.max(highest, Integer.parseInt(digits));
        }
        return highest;
    }

    /** Keeps letters, digits, '.', '-' and '_'; anything else becomes '-'. Blank gives {@value #NO_TARGET}. */
    static String safe(String target) {
        if (target == null || target.isBlank()) return NO_TARGET;
        StringBuilder out = new StringBuilder();
        for (char c : target.strip().toCharArray())
            out.append(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_' ? c : '-');
        String cleaned = out.toString().replaceAll("-{2,}", "-").replaceAll("^[-.]+|[-.]+$", "");
        if (cleaned.isEmpty()) return NO_TARGET;
        return cleaned.length() > MAX_TARGET_LENGTH ? cleaned.substring(0, MAX_TARGET_LENGTH) : cleaned;
    }
}
