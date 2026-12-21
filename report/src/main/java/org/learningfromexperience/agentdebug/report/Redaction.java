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
        if (text == null || text.length() <= MAX_VALUE_LENGTH) return text;
        return text.substring(0, MAX_VALUE_LENGTH) + "... (" + (text.length() - MAX_VALUE_LENGTH) + " more characters)";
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
        String out = text;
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

    private static String replace(String text, String what, String with) {
        Matcher m = Pattern.compile(Pattern.quote(what) + "(?![A-Za-z0-9_.-])", Pattern.CASE_INSENSITIVE).matcher(text);
        return m.replaceAll(Matcher.quoteReplacement(with));
    }
}
