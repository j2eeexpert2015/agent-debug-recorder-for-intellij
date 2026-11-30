package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * Set Up Claude Code for one project: reads the project's {@code .claude/settings.local.json}, plans the change, and
 * writes it after the user confirmed. File and process work only; it is called off the UI thread
 * ({@link ClaudeSetupFlow} runs it in background tasks). The decisions are in {@link ClaudeHookSettings},
 * {@link SettingsFile} and {@link GitExclude}, which are plain Java and unit-tested.
 *
 * <p>Claude Code reads {@code .claude/settings.local.json} from the folder it is started in, so the setup writes into
 * the project folder and the dialog says to start Claude Code there.
 */
@Service(Service.Level.PROJECT)
public final class ClaudeSetupService {

    public enum Operation { CONFIGURE, REMOVE }

    /**
     * What was read before the dialog.
     *
     * @param root     the project folder
     * @param file     {@code <root>/.claude/settings.local.json}
     * @param snapshot the file as read (to detect changes before writing)
     * @param port     the receiver's port when read
     * @param token    the receiver's token (never shown)
     * @param exclude  what happens with {@code .git/info/exclude}
     * @param problem  why the operation can't go ahead, or null
     */
    public record Preview(@NotNull Operation operation, @NotNull Path root, @NotNull Path file,
                          SettingsFile.@Nullable Snapshot snapshot, int port, @NotNull String token,
                          @NotNull GitExclude.Exclude exclude, @Nullable String problem) {

        /** The file's text, or null when there is no file (or it couldn't be read). */
        public @Nullable String text() {
            return snapshot == null ? null : snapshot.text();
        }
    }

    private final Project project;
    private volatile Instant lastHook;

    public ClaudeSetupService(@NotNull Project project) {
        this.project = project;
    }

    public static @NotNull ClaudeSetupService getInstance(@NotNull Project project) {
        return project.getService(ClaudeSetupService.class);
    }

    /** The project folder, or null for a project without one. */
    public @Nullable Path root() {
        String base = project.getBasePath();
        return base == null ? null : Path.of(base);
    }

    public static @NotNull Path settingsFile(@NotNull Path root) {
        return root.resolve(".claude").resolve("settings.local.json");
    }

    /** Reads the file and checks git. Off the UI thread. */
    public @NotNull Preview prepare(@NotNull Operation operation, @NotNull Path root, int port, @NotNull String token) {
        Path file = settingsFile(root);
        SettingsFile.Snapshot snapshot = null;
        String problem = null;
        try {
            snapshot = SettingsFile.read(file);
        } catch (IOException e) {
            problem = e.getMessage();
        }
        GitExclude.Exclude exclude;
        try {
            exclude = GitExclude.check(root);
        } catch (IOException e) {
            exclude = GitExclude.Exclude.CANNOT_ADD;
        }
        if (problem == null && operation == Operation.CONFIGURE && exclude != GitExclude.Exclude.NO_REPOSITORY
                && GitExclude.tracked(root) == GitExclude.Tracked.TRACKED) {
            problem = "Git tracks .claude/settings.local.json in this project, so the private token would end up in "
                    + "the repository. Remove the file from git (keeping it on disk), then try again.";
        }
        return new Preview(operation, root, file, snapshot, port, token, exclude, problem);
    }

    /** The change for the preview and the given server name. Pure; cheap enough for the dialog to call as you type. */
    public static @NotNull ClaudeHookSettings.Plan plan(@NotNull Preview preview, @NotNull String serverName) {
        if (preview.operation() == Operation.REMOVE) return ClaudeHookSettings.remove(preview.text());
        return ClaudeHookSettings.configure(preview.text(), HookConfig.groups(preview.port(), preview.token(), serverName));
    }

    /**
     * Writes the planned change: the git exclude line first (so the token never sits in a file git would pick up),
     * then the settings file, replaced in one step if it is unchanged since {@link #prepare}. Off the UI thread.
     *
     * @throws SettingsFile.Changed when the file changed since it was read; nothing was written
     */
    public void apply(@NotNull Preview preview, @NotNull ClaudeHookSettings.Plan plan, @NotNull String serverName)
            throws IOException {
        if (preview.snapshot() == null) throw new IOException("The settings file was not read");
        if (plan.newText() != null) {
            if (preview.operation() == Operation.CONFIGURE && preview.exclude() == GitExclude.Exclude.WILL_ADD)
                GitExclude.add(preview.root());
            SettingsFile.replace(preview.snapshot(), plan.newText());
            LocalFileSystem.getInstance().refreshIoFiles(List.of(preview.file().toFile()));
        }
        if (preview.operation() == Operation.CONFIGURE) ClaudeSetupState.getInstance(project).serverName(serverName);
    }

    /** The project's current state, for the startup check after a port change. Off the UI thread. */
    public @NotNull ClaudeHookSettings.State inspect(int port, @NotNull String token) {
        Path root = root();
        if (root == null) return ClaudeHookSettings.State.NOT_CONFIGURED;
        try {
            SettingsFile.Snapshot snapshot = SettingsFile.read(settingsFile(root));
            String server = ClaudeSetupState.getInstance(project).serverName();
            return ClaudeHookSettings.inspect(snapshot.text(), HookConfig.groups(port, token, server));
        } catch (IOException e) {
            return ClaudeHookSettings.State.INVALID;
        }
    }

    /** Called by the receiver for every accepted hook event of this project. */
    public void hookReceived() {
        lastHook = Instant.now();
    }

    /** When the last hook event from an agent arrived for this project since the IDE started, or null. */
    public @Nullable Instant lastHook() {
        return lastHook;
    }
}
