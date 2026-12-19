package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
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
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.recording.CauseSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Opens a {@code File.java:line} the agent named, from the live view (REC-121): the file of that name in the project at
 * that line, with IntelliJ's {@link OpenFileDescriptor}. Several files of that name: a short list to pick from. None, or
 * IntelliJ still indexing: an information note. The line is opened as the file is now; it may have moved since the
 * recording.
 */
final class SourceOpener {

    private SourceOpener() {
    }

    /** On the UI thread. {@code reference} is a file name, or folders and a file name ("checkout/OrderService.java"). */
    static void open(@NotNull Project project, @NotNull String reference, @NotNull String lineText) {
        String ref = reference.replace('\\', '/');
        int slash = ref.lastIndexOf('/');
        String folders = slash < 0 ? "" : ref.substring(0, slash + 1), fileName = ref.substring(slash + 1);
        int line;
        try {
            line = Math.max(1, Integer.parseInt(lineText.trim()));
        } catch (NumberFormatException e) {
            return;
        }
        if (DumbService.isDumb(project)) {
            note(project, AgentDebugRecorderBundle.message("source.open.indexing", fileName));
            return;
        }
        List<VirtualFile> found = new ArrayList<>(FilenameIndex.getVirtualFilesByName(fileName, GlobalSearchScope.projectScope(project)));
        VirtualFile one = CauseSource.pick(found, folders, fileName);
        if (one != null) {
            navigate(project, one, line);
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
                .setItemChosenCallback(file -> navigate(project, file, at))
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

    private static void navigate(Project project, VirtualFile file, int line) {
        new OpenFileDescriptor(project, file, line - 1, 0).navigate(true);
    }

    private static void note(Project project, String text) {
        NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                .createNotification(text, NotificationType.INFORMATION).notify(project);
    }
}
