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
 * What the user chose in Set Up Agent Recording (Claude Code) and in Settings | Tools | Agent Debug Recorder for this project: the name
 * of IntelliJ IDEA's MCP server in Claude Code, and the debugging skill's settings (v0.3-32): whether Set Up installs
 * it, how long Claude keeps checking for a slow debug launch and for the started program to be ready (REC-116), and
 * whether it builds first; and whether this project records
 * at all (v0.3-40). Every value has its default
 * here; kept in the project's workspace file (personal, not shared through version control).
 */
@Service(Service.Level.PROJECT)
@State(name = "AgentDebugRecorderClaudeSetup", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public final class ClaudeSetupState implements PersistentStateComponent<ClaudeSetupState.Settings> {

    /** What is kept. */
    public static final class Settings {
        public String serverName = HookConfig.DEFAULT_SERVER;
        public boolean installSkill = DebugSkill.DEFAULT_INSTALL;
        public int launchWaitMinutes = DebugSkill.DEFAULT_MINUTES;
        /** Minutes Claude keeps checking that the started program is ready (REC-116). */
        public int readyWaitMinutes = DebugSkill.DEFAULT_READY_MINUTES;
        public boolean buildFirst = DebugSkill.DEFAULT_BUILD_FIRST;
        /** Recording on for this project (REC-95, v0.3-40); off, the agent still debugs and nothing is recorded. */
        public boolean recording = true;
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

    public synchronized boolean installSkill() {
        return settings.installSkill;
    }

    public synchronized void installSkill(boolean install) {
        settings.installSkill = install;
    }

    /** Minutes Claude keeps checking for a slow debug launch, within {@link DebugSkill#MIN_MINUTES}..{@link DebugSkill#MAX_MINUTES}. */
    public synchronized int launchWaitMinutes() {
        return DebugSkill.clamp(settings.launchWaitMinutes);
    }

    public synchronized void launchWaitMinutes(int minutes) {
        settings.launchWaitMinutes = DebugSkill.clamp(minutes);
    }

    /** Minutes Claude keeps checking that the started program is ready, within {@link DebugSkill#MIN_READY_MINUTES}..{@link DebugSkill#MAX_READY_MINUTES}. */
    public synchronized int readyWaitMinutes() {
        return DebugSkill.clampReady(settings.readyWaitMinutes);
    }

    public synchronized void readyWaitMinutes(int minutes) {
        settings.readyWaitMinutes = DebugSkill.clampReady(minutes);
    }

    /** Whether this project records the agent's debugging (on unless you turned it off). */
    public synchronized boolean recording() {
        return settings.recording;
    }

    public synchronized void recording(boolean on) {
        settings.recording = on;
    }

    public synchronized boolean buildFirst() {
        return settings.buildFirst;
    }

    public synchronized void buildFirst(boolean build) {
        settings.buildFirst = build;
    }

    /** The skill's text for the current settings and the given server name. */
    public @NotNull String skillText(@NotNull String serverName) {
        return DebugSkill.render(launchWaitMinutes(), readyWaitMinutes(), buildFirst(), serverName);
    }
}
