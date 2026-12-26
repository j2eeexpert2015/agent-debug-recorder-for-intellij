package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.ui.dsl.listCellRenderer.BuilderKt;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.CauseSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens a {@code File.java:line} the agent named, from the live view (REC-121): the file of that name in the project at
 * that line, with IntelliJ's {@link OpenFileDescriptor}. Several files of that name: a short list to pick from. None, or
 * IntelliJ still indexing: an information note. The line is opened as the file is now; it may have moved since the
 * recording. Since REC-236 also a class or a method the agent named ({@code member:priceOf}): the file at the line that
 * declares it, or at its start when none is found.
 */
final class SourceOpener {

    private SourceOpener() {
    }

    /** What the page sends instead of a line number for a method or field of the file's class (REC-236). */
    static final String MEMBER = "member:";

    /**
     * On the UI thread. {@code reference} is a file name, or folders and a file name ("checkout/OrderService.java");
     * {@code lineText} a line number, or {@link #MEMBER} and a name.
     */
    static void open(@NotNull Project project, @NotNull String reference, @NotNull String lineText) {
        String ref = reference.replace('\\', '/');
        int slash = ref.lastIndexOf('/');
        String folders = slash < 0 ? "" : ref.substring(0, slash + 1), fileName = ref.substring(slash + 1);
        String member = lineText.startsWith(MEMBER) ? lineText.substring(MEMBER.length()).trim() : null;
        int line = 1;
        if (member == null) {
            try {
                line = Math.max(1, Integer.parseInt(lineText.trim()));
            } catch (NumberFormatException e) {
                return;
            }
        }
        if (DumbService.isDumb(project)) {
            note(project, AgentDebugRecorderBundle.message("source.open.indexing", fileName));
            return;
        }
        List<VirtualFile> found = new ArrayList<>(FilenameIndex.getVirtualFilesByName(fileName, GlobalSearchScope.projectScope(project)));
        VirtualFile one = CauseSource.pick(found, folders, fileName);
        if (one != null) {
            navigate(project, one, line, member);
            return;
        }
        if (!folders.isEmpty()) {   // the folders narrow the list when they match some of the files
            List<VirtualFile> narrowed = new ArrayList<>(found);
            narrowed.removeIf(f -> !("/" + f.getPath()).endsWith("/" + folders + fileName));
            if (!narrowed.isEmpty()) found = narrowed;
        }
        if (found.isEmpty()) {
            note(project, AgentDebugRecorderBundle.message("source.open.not.found", fileName));
            return;
        }
        int at = line;
        VirtualFile base = ProjectUtil.guessProjectDir(project);
        found.sort(Comparator.comparing(VirtualFile::getPath));
        JBPopupFactory.getInstance().createPopupChooserBuilder(found)
                .setTitle(AgentDebugRecorderBundle.message("source.open.choose", fileName))
                .setRenderer(BuilderKt.textListCellRenderer((VirtualFile file) ->
                        base != null && VfsUtilCore.isAncestor(base, file, false) ? VfsUtilCore.getRelativePath(file, base, '/') : file.getPath()))
                .setItemChosenCallback(file -> navigate(project, file, at, member))
                .createPopup()
                .showCenteredInCurrentWindow(project);
    }

    /**
     * 0.5.8 (Ayan, 20 Dec 2026 00:50): a pause names its place by class ({@code Class.method:line}); the page asks
     * {@code "open"} with the class's full name. Its file, for {@link #open}: the package as folders and the top-level
     * class as the file name ({@code com.shopflow.order.OrderService$Line} is {@code com/shopflow/order/OrderService.java}).
     */
    static @NotNull String classFile(@NotNull String className) {
        String c = className.trim();
        int inner = c.indexOf('$');
        if (inner >= 0) c = c.substring(0, inner);
        return c.replace('.', '/') + ".java";
    }

    private static void navigate(Project project, VirtualFile file, int line, @Nullable String member) {
        int at = line;
        if (member != null) {
            Document text = FileDocumentManager.getInstance().getDocument(file);
            if (text != null) at = declarationLine(text.getImmutableCharSequence(), member);
        }
        new OpenFileDescriptor(project, file, at - 1, 0).navigate(true);
    }

    /**
     * REC-236: the 1-based line that declares {@code name} in a Java or Kotlin file, read from the text (no index, no
     * Java plugin needed): a method first, else a field; 1 when neither is found. A line that only uses the name (a call,
     * a return, a comment) is not a declaration.
     */
    static int declarationLine(@NotNull CharSequence text, @NotNull String name) {
        String n = Pattern.quote(name);
        // a type or a keyword before the name, on a line that is not a comment, a return, a throw or a "new"
        String start = "(?m)^[ \\t]*(?!//|\\*|/\\*|return\\b|throw\\b|new\\b|else\\b|case\\b)(?:@[\\w.]+(?:\\([^)\\n]*\\))?[ \\t]+)*";
        for (Pattern p : List.of(Pattern.compile(start + "(?:[\\w$.<>\\[\\],?&]+[ \\t]+)+" + n + "[ \\t]*\\("),
                Pattern.compile(start + "(?:[\\w$.<>\\[\\],?&]+[ \\t]+)+" + n + "[ \\t]*(?:=|;|:|$)"))) {
            Matcher m = p.matcher(text);
            if (m.find()) return 1 + (int) text.subSequence(0, m.end()).chars().filter(c -> c == '\n').count();
        }
        return 1;
    }

    private static void note(Project project, String text) {
        NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(text, NotificationType.INFORMATION).notify(project);
    }
}
