package org.learningfromexperience.agentdebugrecorder.recording;

import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The code the report's Fix and verify section shows (REC-121, Ayan, 5 Dec 19:19 and 22:57), read from the project when
 * the agent answers: the lines around the first {@code File.java:line} named under "## Root cause" (else anywhere),
 * "Where it starts", and the one line at every place the answer names, shown under the pause or heading that names
 * it in "How the agent knows". Only what the files say at that moment; a place whose file is not found exactly once in
 * the project (folders the agent wrote in front narrow it) is left out, and nothing is read while IntelliJ is indexing.
 * Carried to the report as {@code analysis.source} (the shape the report already shows for Eclipse) and
 * {@code analysis.refs}.
 */
public final class CauseSource {

    /** Lines shown before and after the named line. */
    static final int AROUND = 5;
    /** Places read at most from one answer. */
    static final int MAX_REFS = 40;
    private static final Pattern REF = Pattern.compile("(?<![\\w$./\\\\-])((?:[\\w.-]+[/\\\\])*)([A-Za-z_][\\w$]*\\.(?:java|kt)):(\\d{1,6})\\b");
    /** "**Starts at**: `OrderService.java:82`", as the skill asks (REC-239); the page has the same (PV_AT). */
    private static final Pattern STARTS_AT = Pattern.compile("(?im)^\\s*(?:\\d+[.)]\\s*|[-*]\\s+)?(?:\\*\\*|__)?\\s*starts at\\b.*$");
    private static final Pattern HEADING = Pattern.compile("(?m)^#{1,3}\\s*(.+?)\\s*$");

    private CauseSource() {
    }

    /**
     * A place the agent named: the folders written before the file name ("" if none, else ending with "/"), the file
     * name and the 1-based line.
     */
    public record Ref(@NotNull String folders, @NotNull String file, int line) {
    }

    /**
     * The one file a place means: the only file of that name, or, when the agent wrote folders, the only one whose path
     * ends with them. Null when none or still more than one: never a guess.
     */
    public static @Nullable VirtualFile pick(@NotNull Collection<VirtualFile> found, @NotNull String folders, @NotNull String file) {
        List<VirtualFile> files = new ArrayList<>(found);
        int i = pickIndex(files.stream().map(VirtualFile::getPath).toList(), folders, file);
        return i < 0 ? null : files.get(i);
    }

    /** {@link #pick} on plain paths: the index of the one path meant, or -1. */
    static int pickIndex(@NotNull List<String> paths, @NotNull String folders, @NotNull String file) {
        String tail = "/" + folders.replace('\\', '/') + file;
        int hit = -1;
        for (int i = 0; i < paths.size(); i++) {
            if (!folders.isEmpty() && !("/" + paths.get(i).replace('\\', '/')).endsWith(tail)) continue;
            if (hit >= 0) return -1;   // still more than one: never a guess
            hit = i;
        }
        return hit;
    }

    /** The place on the "Starts at" line under "Root cause", else the first place there, else the first anywhere; null if the answer names none. */
    public static @Nullable Ref firstRef(@Nullable String answer) {
        if (answer == null || answer.isBlank()) return null;
        String cause = section(answer, "root cause");
        Matcher at = STARTS_AT.matcher(cause == null ? "" : cause);
        Ref named = at.find() ? first(at.group()) : null;   // REC-239: the line of the answer that names it
        if (named != null) return named;
        Ref inCause = first(cause);
        return inCause != null ? inCause : first(answer);
    }

    /** The text under the first heading that starts with {@code name} (any case), up to the next heading. */
    static @Nullable String section(@NotNull String answer, @NotNull String name) {
        Matcher h = HEADING.matcher(answer);
        int start = -1;
        while (h.find()) {
            if (start >= 0) return answer.substring(start, h.start());
            if (h.group(1).toLowerCase().startsWith(name)) start = h.end();
        }
        return start >= 0 ? answer.substring(start) : null;
    }

    private static @Nullable Ref first(@Nullable String text) {
        if (text == null) return null;
        Matcher m = REF.matcher(text);
        return m.find() ? new Ref(m.group(1).replace('\\', '/'), m.group(2), Integer.parseInt(m.group(3))) : null;
    }

    /** Every place the answer names, in order, each once; at most {@link #MAX_REFS}. */
    public static @NotNull List<Ref> allRefs(@Nullable String answer) {
        List<Ref> all = new ArrayList<>();
        if (answer == null) return all;
        Matcher m = REF.matcher(answer);
        while (m.find() && all.size() < MAX_REFS) {
            Ref r = new Ref(m.group(1).replace('\\', '/'), m.group(2), Integer.parseInt(m.group(3)));
            if (!all.contains(r)) all.add(r);
        }
        return all;
    }

    /**
     * What the report shows of the code, or null: {@code source}, the lines around the root-cause place ("Where it
     * starts"), and {@code refs}, the one line at each place the answer names ("How the agent knows"), keyed
     * {@code File.java:line}. Read when the agent answers, on the recorder's thread, in a non-blocking read action (the
     * platform's choice for background threads); only IntelliJ's cancellation is thrown on.
     */
    public static @Nullable String analysis(@NotNull Project project, @Nullable String answer) {
        Ref cause = firstRef(answer);
        List<Ref> named = allRefs(answer);
        if (named.isEmpty() || project.isDisposed() || DumbService.isDumb(project)) return null;
        try {
            return ReadAction.nonBlocking(() -> {
                Map<String, VirtualFile> files = new HashMap<>();
                Function<Ref, Document> doc = r -> {
                    VirtualFile f = files.computeIfAbsent(r.folders() + r.file(), k -> pick(
                            FilenameIndex.getVirtualFilesByName(r.file(), GlobalSearchScope.projectScope(project)), r.folders(), r.file()));
                    return f == null ? null : FileDocumentManager.getInstance().getDocument(f);
                };
                String source = null;
                if (cause != null) {
                    Document d = doc.apply(cause);
                    if (d != null && cause.line() >= 1 && cause.line() <= d.getLineCount()) {
                        int from = Math.max(1, cause.line() - AROUND), to = Math.min(d.getLineCount(), cause.line() + AROUND);
                        List<String> lines = new ArrayList<>();
                        for (int n = from; n <= to; n++) lines.add(line(d, n));
                        VirtualFile file = files.get(cause.folders() + cause.file());
                        VirtualFile base = ProjectUtil.guessProjectDir(project);
                        String path = base != null && VfsUtilCore.isAncestor(base, file, false)
                                ? VfsUtilCore.getRelativePath(file, base, '/') : file.getName();
                        source = source(path, from, lines, cause.line());
                    }
                }
                Map<String, String> refs = new LinkedHashMap<>();
                for (Ref r : named) {
                    Document d = doc.apply(r);
                    if (d != null && r.line() >= 1 && r.line() <= d.getLineCount()) refs.putIfAbsent(r.file() + ":" + r.line(), line(d, r.line()));
                }
                return analysisJson(source, refs);
            }).executeSynchronously();
        } catch (ProcessCanceledException e) {
            throw e;   // IntelliJ's cancellation is never swallowed
        } catch (RuntimeException e) {
            return null;   // index not ready or a file gone: the section shows the places without their code
        }
    }

    private static String line(Document d, int n) {
        return d.getText(new TextRange(d.getLineStartOffset(n - 1), d.getLineEndOffset(n - 1)));
    }

    /** The {@code source} object: path, first line number, the lines, the line to highlight. */
    static @NotNull String source(@NotNull String path, int from, @NotNull List<String> lines, int highlight) {
        StringBuilder o = new StringBuilder("{\"path\":").append(quote(path)).append(",\"from\":").append(from)
                .append(",\"highlightFrom\":").append(highlight).append(",\"highlightTo\":").append(highlight).append(",\"lines\":[");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) o.append(',');
            o.append(quote(lines.get(i)));
        }
        return o.append("]}").toString();
    }

    /** The analysis JSON with what was read; null when nothing was. */
    static @Nullable String analysisJson(@Nullable String source, @NotNull Map<String, String> refs) {
        if (source == null && refs.isEmpty()) return null;
        StringBuilder o = new StringBuilder("{");
        if (source != null) o.append("\"source\":").append(source);
        if (!refs.isEmpty()) {
            if (source != null) o.append(',');
            o.append("\"refs\":{");
            int i = 0;
            for (Map.Entry<String, String> e : refs.entrySet()) {
                if (i++ > 0) o.append(',');
                o.append(quote(e.getKey())).append(':').append(quote(e.getValue()));
            }
            o.append('}');
        }
        return o.append('}').toString();
    }

    /**
     * REC-237: the picture in the Conclusion turned off in Settings goes with the answer as {@code picture: false}, so the
     * live view and the saved report show it the same way. On, the analysis is left as it is.
     */
    static @Nullable String withPicture(@Nullable String analysis, boolean on) {
        if (on) return analysis;
        return analysis == null ? "{\"picture\":false}" : "{\"picture\":false," + analysis.substring(1);
    }

    private static String quote(String s) {
        StringBuilder o = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> o.append("\\\"");
                case '\\' -> o.append("\\\\");
                case '\n' -> o.append("\\n");
                case '\r' -> o.append("\\r");
                case '\t' -> o.append("\\t");
                default -> {
                    if (c < 0x20) o.append(String.format("\\u%04x", (int) c));
                    else o.append(c);
                }
            }
        }
        return o.append('"').toString();
    }
}
