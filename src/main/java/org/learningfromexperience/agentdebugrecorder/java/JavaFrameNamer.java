package org.learningfromexperience.agentdebugrecorder.java;

import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.debugger.FrameNamer;

/**
 * Names a Java pause from the code model: the method (or constructor, as {@code <init>}) that contains the first
 * code on the paused line, with its class. Registered only when the Java plugin is installed
 * ({@code agentDebugRecorder-java.xml}). Read-only, in a non-blocking read action (the replacement JetBrains gives
 * for the deprecated blocking read actions, 2026.1).
 */
public final class JavaFrameNamer implements FrameNamer {

    @Override
    public @Nullable String name(@NotNull Project project, @NotNull VirtualFile file, int line) {
        return ReadAction.nonBlocking(() -> compute(project, file, line)).executeSynchronously();
    }

    private static @Nullable String compute(Project project, VirtualFile file, int line) {
        if (project.isDisposed() || !file.isValid()) return null;
        PsiFile psi = PsiManager.getInstance(project).findFile(file);
        if (!(psi instanceof PsiJavaFile)) return null;
        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null || line >= document.getLineCount()) return null;
        int offset = document.getLineStartOffset(line);
        int end = document.getLineEndOffset(line);
        CharSequence text = document.getCharsSequence();
        while (offset < end && Character.isWhitespace(text.charAt(offset))) offset++;
        PsiElement element = psi.findElementAt(offset);
        if (element == null) return null;
        PsiMethod method = PsiTreeUtil.getParentOfType(element, PsiMethod.class, false);
        PsiClass owner = method != null ? method.getContainingClass() : PsiTreeUtil.getParentOfType(element, PsiClass.class, false);
        String className = className(owner);
        if (className == null) return null;
        if (method == null) return null;
        return className + "." + (method.isConstructor() ? "<init>" : method.getName());
    }

    /** The class's qualified name; for a local or anonymous class, the nearest named class around it. */
    private static @Nullable String className(@Nullable PsiClass cls) {
        PsiClass c = cls;
        while (c != null && c.getQualifiedName() == null) c = PsiTreeUtil.getParentOfType(c, PsiClass.class, true);
        return c == null ? null : c.getQualifiedName();
    }
}
