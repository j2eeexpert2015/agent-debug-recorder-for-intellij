package org.learningfromexperience.agentdebug.report;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prepares values before they become report events: masks values whose name suggests a secret and shortens long
 * values, so the report (a file the user may share) and the event queue never hold large or sensitive payloads.
 *
 * @author Ayan Dutta
 */
public final class Redaction {

    /** Longest value kept in a report line; longer values keep their start and say how much was left out. */
    public static final int MAX_VALUE_LENGTH = 300;
    public static final String MASK = "******";

    private static final Set<String> SECRET_WORDS = Set.of("password", "passwd", "pwd", "secret", "token",
            "apikey", "api_key", "credential", "authorization", "privatekey", "private_key");

    private Redaction() { }

    /** True when the name (variable, field, header, argument) suggests a secret, ignoring case. */
    public static boolean secretName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String word : SECRET_WORDS) if (lower.contains(word)) return true;
        return false;
    }

    /** The value as it may appear in a report: masked for a secret name, otherwise shortened. */
    public static String value(String name, String value) {
        if (value == null) return "null";
        if (secretName(name)) return MASK;
        return shorten(value);
    }

    /** Keeps the first {@link #MAX_VALUE_LENGTH} characters and states how many were left out. */
    public static String shorten(String text) {
        return shorten(text, MAX_VALUE_LENGTH);
    }

    /** Keeps the first {@code max} characters and states how many were left out. */
    public static String shorten(String text, int max) {
        if (text == null || text.length() <= max) return text;
        return text.substring(0, max) + "... (" + (text.length() - max) + " more characters)";
    }

    /**
     * REC-226 (0.5.11; Ayan, 21 Dec): the user's home folder written as {@code %USERPROFILE%} (Windows) or {@code ~},
     * so a report the user shares does not hold their user name. Every way it is written in a report: with
     * backslashes, as a JSON string (each backslash doubled), with forward slashes, and as Git Bash writes it
     * ({@code /c/Users/name}). Case is ignored; a longer folder name ({@code C:\Users\name2}) is left as it is.
     */
    public static String hideHome(String text, String home) {
        if (text == null || home == null || home.isBlank()) return text;
        String h = home.strip().replaceAll("[\\\\/]+$", "");
        if (h.length() < 3) return text;
        String out = hideCutHome(text, h);
        if (h.matches("(?i)[a-z]:[\\\\/].*")) {
            String win = h.replace('/', '\\');
            String rest = win.substring(3).replace('\\', '/');
            out = replace(out, win.replace("\\", "\\\\"), "%USERPROFILE%");
            out = replace(out, win, "%USERPROFILE%");
            out = replace(out, win.replace('\\', '/'), "%USERPROFILE%");
            out = replace(out, "/" + Character.toLowerCase(win.charAt(0)) + "/" + rest, "~");
        } else out = replace(out, h, "~");
        return out;
    }

    /**
     * REC-278 (run of 27 Dec 2026 02:21): a title or a value is shortened when it is recorded, so the home folder can
     * end in the middle of the user name ({@code C:/Users/nam…}). The start of the name before a cut is hidden too.
     */
    private static String hideCutHome(String text, String h) {
        int slash = Math.max(h.lastIndexOf('/'), h.lastIndexOf('\\'));
        if (slash < 1 || slash == h.length() - 1) return text;
        String parent = h.substring(0, slash), name = h.substring(slash + 1);
        boolean windows = h.matches("(?i)[a-z]:[\\\\/].*");
        StringBuilder start = new StringBuilder();   // n(?:a(?:m(?:e)?)?)? : any start of the name, the longest first
        for (int i = 0; i < name.length(); i++) start.append(i == 0 ? "" : "(?:").append(Pattern.quote(name.substring(i, i + 1)));
        start.append(")?".repeat(name.length() - 1));
        String sep = "(?:\\\\{1,2}|/)", dir = Pattern.compile("[\\\\/]+").splitAsStream(windows ? parent.substring(2) : parent)
                .filter(x -> !x.isEmpty()).map(Pattern::quote).reduce("", (a, b) -> a + sep + b);
        String root = windows ? "(?:" + parent.charAt(0) + ":|/" + parent.charAt(0) + ")" : "";
        Matcher m = Pattern.compile(root + dir + sep + start + "(?=\u2026|\\\\u2026|\\.\\.\\.)", Pattern.CASE_INSENSITIVE).matcher(text);
        return m.replaceAll(Matcher.quoteReplacement(windows ? "%USERPROFILE%" : "~"));
    }

    private static String replace(String text, String what, String with) {
        Matcher m = Pattern.compile(Pattern.quote(what) + "(?![A-Za-z0-9_.-])", Pattern.CASE_INSENSITIVE).matcher(text);
        return m.replaceAll(Matcher.quoteReplacement(with));
    }

    /** Names too common to replace wherever they stand as a word (an account called "admin" or "test"). */
    private static final Set<String> COMMON_NAMES = Set.of("admin", "administrator", "user", "users", "test", "guest",
            "root", "owner", "default", "public", "java", "home", "demo", "dev", "build", "runner", "ubuntu");

    /**
     * REC-229 (0.5.13; Ayan, 21 Dec: the report has no need for it): the user name, the last part of the home folder,
     * written as {@code %USERNAME%} (Windows) or {@code $USER} wherever it stands as a word in recorded text, such as
     * Spring's "started by name" or the owner column of {@code ls -l}. Only for names of 4 characters or more that are
     * not a common word, so ordinary text is not changed. Use it on recorded text only, never on the page's code.
     */
    public static String hideUser(String text, String home) {
        if (text == null || home == null || home.isBlank()) return text;
        String h = home.strip().replaceAll("[\\\\/]+$", "");
        String name = h.replaceAll("^.*[\\\\/]", "");
        if (name.length() < 4 || !name.matches("[A-Za-z0-9._-]+") || COMMON_NAMES.contains(name.toLowerCase(Locale.ROOT))) return text;
        String with = h.matches("(?i)[a-z]:[\\\\/].*") ? "%USERNAME%" : "$USER";
        Matcher m = Pattern.compile("(?<![A-Za-z0-9_.-])" + Pattern.quote(name) + "(?![A-Za-z0-9_-])", Pattern.CASE_INSENSITIVE).matcher(text);
        return m.replaceAll(Matcher.quoteReplacement(with));
    }
}
