package org.learningfromexperience.agentdebugrecorder.debugger;

import com.intellij.openapi.extensions.ExtensionPointName;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the method a pause is in, from the source code at the paused line: {@code package.Class.method}. One
 * implementation per language plugin, registered only when that plugin is installed (the Java one in
 * {@code agentDebugRecorder-java.xml}, an optional dependency on the Java plugin). The debugger's own frame text is
 * not used for this: its format is not part of any API and differs between IntelliJ versions (Test B, 1 Dec 2026:
 * every pause showed as {@code unknown}).
 *
 * <p>Called on the recorder's background thread, never on the UI thread; implementations read the code model in a
 * non-blocking read action and return null when they can't tell.
 */
public interface FrameNamer {

    ExtensionPointName<FrameNamer> EP_NAME = ExtensionPointName.create("org.learningfromexperience.agentdebugrecorder.frameNamer");

    /**
     * @param line 0-based line of the pause
     * @return {@code package.Class.method}, or null when this namer doesn't know the file's language or the line
     */
    @Nullable String name(@NotNull Project project, @NotNull VirtualFile file, int line);

    /** The first name any installed namer gives; null when none does (or none is installed). */
    static @Nullable String nameOf(@NotNull Project project, @Nullable VirtualFile file, int line) {
        if (file == null || line < 0) return null;
        for (FrameNamer namer : EP_NAME.getExtensionList()) {
            try {
                String name = namer.name(project, file, line);
                if (name != null && !name.isBlank()) return name;
            } catch (RuntimeException e) {
                // A namer that fails (or whose read action is cancelled) costs the method name, never the recording;
                // the recorder thread is not a cancellable progress, so there is nothing to pass the cancellation to.
            }
        }
        return null;
    }
}
