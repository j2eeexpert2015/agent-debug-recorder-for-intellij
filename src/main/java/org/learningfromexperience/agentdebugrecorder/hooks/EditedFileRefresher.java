package org.learningfromexperience.agentdebugrecorder.hooks;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * REC-151 (G4): makes IntelliJ IDEA see a file the agent has just written, before the hook is answered, so the agent's
 * next call (a build, a test run) works on the new code. Official API only: {@link LocalFileSystem} and
 * {@link VfsUtil#markDirtyAndRefresh}. Precautions (Ayan, 7 Dec 15:51):
 * <ul>
 *   <li>at most {@link #WAIT_MS} of waiting, well within the hook's own timeout; after that the hook is answered anyway
 *       and the refresh finishes on its own, so at worst the agent works as it did before;</li>
 *   <li>a file with unsaved changes in an editor is left alone: IntelliJ handles that conflict as before;</li>
 *   <li>only files inside an open project ({@link EditedFiles#changed});</li>
 *   <li>a registry key turns it off ({@link #ENABLED_KEY}).</li>
 * </ul>
 * Never throws.
 */
final class EditedFileRefresher {

    private static final Logger LOG = Logger.getInstance(EditedFileRefresher.class);
    /** Registry key: refresh the agent's edited files before answering its hook (on by default). */
    static final String ENABLED_KEY = "agent.debug.recorder.refresh.edited.files";
    /** The longest the hook's answer waits for the refresh. */
    static final long WAIT_MS = 1000;

    private EditedFileRefresher() {
    }

    static void refresh(@NotNull String path) {
        if (!Registry.is(ENABLED_KEY, true)) return;
        Path file;
        try {
            file = Path.of(path);
        } catch (InvalidPathException e) {
            return;
        }
        Future<?> done = ApplicationManager.getApplication().executeOnPooledThread(() -> refreshNow(file));
        try {
            done.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            LOG.info("Agent Debug Recorder: refreshing " + file.getFileName() + " took longer than " + WAIT_MS + " ms");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOG.info("Agent Debug Recorder: could not refresh " + file.getFileName() + ": " + e);
        }
    }

    private static void refreshNow(Path file) {
        LocalFileSystem fs = LocalFileSystem.getInstance();
        VirtualFile known = fs.findFileByNioFile(file);
        if (known == null) {
            fs.refreshAndFindFileByNioFile(file);        // a new file: IntelliJ finds it and its folder
            return;
        }
        boolean unsaved = ReadAction.nonBlocking(() -> FileDocumentManager.getInstance().isFileModified(known))
                .executeSynchronously();
        if (unsaved) return;
        VfsUtil.markDirtyAndRefresh(false, false, false, known);
    }
}
