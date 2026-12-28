package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * REC-292: the source files a shell command writes, read from the command's own text: a redirection ({@code cat > A.java
 * <<'EOF'}), {@code tee}, {@code sed -i}, {@code perl -i}, {@code Set-Content}, {@code Add-Content} and {@code Out-File}.
 * Claude Code notes only files the agent had read with its Read tool ({@link Steps#changedByCommand}), so a file it had
 * read with {@code cat} was changed without a word in the report.
 *
 * <p>Careful rather than complete: only source files by their extension, never a file in a temp folder or one named through
 * a variable; text in quotes and the text of a here-document are not read as commands. Plain Java, one pass over the text.
 */
final class ShellWrites {

    private static final Pattern SOURCE = Pattern.compile(
            "(?i).*[^\\\\/]\\.(java|kt|kts|groovy|scala|gradle|xml|properties|ya?ml|sql|jsx?|tsx?|css|py)$");
    /** Temp and build folders, and a place only the shell knows. */
    private static final Pattern ELSEWHERE = Pattern.compile("(?i)(^|[\\\\/])(te?mp|scratchpad|target|build)[\\\\/]|[~$%*]");

    /** Puts an older version back, usually for a run without the fix and undone at once: not a change of its own. */
    private static final Pattern PUTS_BACK = Pattern.compile("\\bgit\\b[^|;&\\n]*\\b(show|stash|checkout|restore)\\b");

    private ShellWrites() {
    }

    /** The names of the files, without their folders, each once, in order; empty when the command writes none. */
    static @NotNull List<String> files(@NotNull String command) {
        if (command.indexOf('>') < 0 && !command.contains("tee ") && !command.contains(" -i") && !command.contains("perl ")
                && !command.toLowerCase(Locale.ROOT).contains("-content") && !command.toLowerCase(Locale.ROOT).contains("out-file"))
            return List.of();   // most commands
        if (PUTS_BACK.matcher(command).find()) return List.of();
        List<String> files = new ArrayList<>(), words = new ArrayList<>(), hereDocs = new ArrayList<>();
        StringBuilder word = null;   // null: between words
        boolean target = false;      // the next word is where the output goes
        String folder = "";
        int n = command.length();
        for (int i = 0; i <= n; i++) {
            char c = i < n ? command.charAt(i) : '\n';
            if (c == '\'' || c == '"') {
                if (word == null) word = new StringBuilder();
                int end = i + 1;
                while (end < n && command.charAt(end) != c) end += c == '"' && command.charAt(end) == '\\' && end + 1 < n
                        && command.charAt(end + 1) == '"' ? 2 : 1;
                word.append(command, i + 1, Math.min(end, n));
                i = end;
                continue;
            }
            boolean space = c == ' ' || c == '\t' || c == '\r', stop = c == '\n' || c == ';' || c == '|' || c == '&' || c == '(' || c == ')';
            if (!space && !stop && c != '>' && c != '<') {
                (word == null ? word = new StringBuilder() : word).append(c);
                continue;
            }
            if (word != null) {
                if (target) add(files, folder, word.toString());
                else words.add(word.toString());
                word = null;
                target = false;
            }
            if (c == '>') {
                if (i + 1 < n && command.charAt(i + 1) == '>') i++;
                if (i + 1 < n && command.charAt(i + 1) == '&') i++;   // 2>&1: no file
                else target = true;
            } else if (c == '<' && command.startsWith("<<", i) && !command.startsWith("<<<", i)) {
                int from = i + 2;
                while (from < n && "- '\"\\".indexOf(command.charAt(from)) >= 0) from++;
                int to = from;
                while (to < n && (Character.isLetterOrDigit(command.charAt(to)) || command.charAt(to) == '_')) to++;
                if (to > from) hereDocs.add(command.substring(from, to));
                while (to < n && "'\"".indexOf(command.charAt(to)) >= 0) to++;
                i = to - 1;
            } else if (stop) {
                if (words.size() > 1 && ("cd".equals(words.get(0)) || "pushd".equals(words.get(0)))) folder = whole(words.get(1)) ? words.get(1) : folder + "/" + words.get(1);
                else if (writes(words)) for (String w : words.subList(1, words.size())) if (!w.startsWith("-")) add(files, folder, w);
                words.clear();
                target = false;
                if (c == '\n' && !hereDocs.isEmpty()) {   // the text of the here-documents that began on this line
                    for (String end : hereDocs) i = afterHereDoc(command, i + 1, end);
                    hereDocs.clear();
                }
            }
        }
        return List.copyOf(files);
    }

    private static boolean whole(String path) {
        return path.startsWith("/") || path.startsWith("\\") || path.startsWith("~") || path.matches("^[A-Za-z]:.*");
    }

    /** A command that writes the files it names. */
    private static boolean writes(List<String> words) {
        if (words.size() < 2) return false;
        return switch (words.get(0).toLowerCase(Locale.ROOT)) {
            case "tee", "set-content", "add-content", "out-file" -> true;
            case "sed" -> words.stream().anyMatch(w -> w.startsWith("-i") || w.startsWith("--in-place"));
            case "perl" -> words.stream().anyMatch(w -> w.matches("-[a-z0-9]*i.*"));
            default -> false;
        };
    }

    private static void add(List<String> files, String folder, String path) {
        if (!SOURCE.matcher(path).matches() || ELSEWHERE.matcher(whole(path) ? path : folder + "/" + path).find()) return;
        String name = path.replaceAll("^.*[\\\\/]", "");
        if (!files.contains(name)) files.add(name);
    }

    /** The end of the line that closes a here-document, or the end of the command. */
    private static int afterHereDoc(String command, int from, String end) {
        int n = command.length();
        while (from < n) {
            int eol = command.indexOf('\n', from);
            if (eol < 0) eol = n;
            if (command.substring(from, eol).strip().equals(end)) return eol;
            from = eol + 1;
        }
        return n;
    }
}
