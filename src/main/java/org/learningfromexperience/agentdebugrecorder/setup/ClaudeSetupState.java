package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.StoragePathMacros;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;

/**
 * What the user chose in Set Up Claude Code for this project: the name of IntelliJ IDEA's MCP server in Claude Code.
 * Kept in the project's workspace file (personal, not shared through version control).
 */
@Service(Service.Level.PROJECT)
@State(name = "AgentDebugRecorderClaudeSetup", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public final class ClaudeSetupState implements PersistentStateComponent<ClaudeSetupState.Settings> {

    /** What is kept. */
    public static final class Settings {
        public String serverName = HookConfig.DEFAULT_SERVER;
    }

    private Settings settings = new Settings();

    public static @NotNull ClaudeSetupState getInstance(@NotNull Project project) {
        return project.getService(ClaudeSetupState.class);
    }

    @Override
    public @NotNull Settings getState() {
        return settings;
    }

    @Override
    public void loadState(@NotNull Settings state) {
        settings = state;
    }

    /** The saved server name; the default when none is saved or the saved one is not valid. */
    public synchronized @NotNull String serverName() {
        String name = settings.serverName;
        return name != null && HookConfig.validServerName(name) ? name : HookConfig.DEFAULT_SERVER;
    }

    public synchronized void serverName(@NotNull String name) {
        if (HookConfig.validServerName(name)) settings.serverName = name;
    }
}
