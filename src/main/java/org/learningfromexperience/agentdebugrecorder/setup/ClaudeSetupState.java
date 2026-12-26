package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.StoragePathMacros;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;

import java.util.ArrayList;
import java.util.List;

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
        /** REC-227: attempts at a fix before the agent stops and reports. */
        public int fixAttempts = DebugSkill.DEFAULT_FIX_ATTEMPTS;
        public boolean buildFirst = DebugSkill.DEFAULT_BUILD_FIRST;
        /** REC-237: the picture of what happened in the Conclusion, and the skill's text for it. */
        public boolean conclusionPicture = DebugSkill.DEFAULT_PICTURE;
        /** Recording on for this project (REC-95, v0.3-40); off, the agent still debugs and nothing is recorded. */
        public boolean recording = true;
        /** REC-179: "Keep the agent's context small" chosen in Set Up (off by default). */
        public boolean leanContext = false;
        /** REC-179: keep Claude Code's built-in skills although the context is kept small. */
        public boolean leanKeepBuiltIn = false;
        /** REC-179: the skills the user ticked to keep. */
        public List<String> leanKept = new ArrayList<>();
        /** REC-179: what Set Up wrote, so only that is taken out again: the skills turned off, and the built-in setting. */
        public List<String> leanWrittenOff = new ArrayList<>();
        public boolean leanWroteBuiltIn = false;
        public boolean leanWrote = false;
        /**
         * REC-219: what our skill's entry in skillOverrides was before recording off turned it "off" ({@link RecordingSkill#NONE}: none), so only
         * that is put back; null when the recorder has no "off" of its own there.
         */
        public String skillBeforeOff = null;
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

    /** REC-227: attempts at a fix before the agent stops, within {@link DebugSkill#MIN_FIX_ATTEMPTS}..{@link DebugSkill#MAX_FIX_ATTEMPTS}. */
    public synchronized int fixAttempts() {
        return DebugSkill.clampFix(settings.fixAttempts);
    }

    public synchronized void fixAttempts(int attempts) {
        settings.fixAttempts = DebugSkill.clampFix(attempts);
    }

    /** REC-237: whether the Conclusion shows the picture of what happened, for answers from now on. */
    public synchronized boolean conclusionPicture() {
        return settings.conclusionPicture;
    }

    public synchronized void conclusionPicture(boolean on) {
        settings.conclusionPicture = on;
    }

    /** Whether this project records the agent's debugging (on unless you turned it off). */
    public synchronized boolean recording() {
        return settings.recording;
    }

    public synchronized void recording(boolean on) {
        settings.recording = on;
    }

    /** REC-219: see {@link Settings#skillBeforeOff}. */
    public synchronized @org.jetbrains.annotations.Nullable String skillBeforeOff() {
        return settings.skillBeforeOff;
    }

    public synchronized void skillBeforeOff(@org.jetbrains.annotations.Nullable String before) {
        settings.skillBeforeOff = before;
    }

    public synchronized boolean buildFirst() {
        return settings.buildFirst;
    }

    public synchronized void buildFirst(boolean build) {
        settings.buildFirst = build;
    }

    /** REC-179: whether "Keep the agent's context small" is chosen. */
    public synchronized boolean leanContext() {
        return settings.leanContext;
    }

    public synchronized boolean leanKeepBuiltIn() {
        return settings.leanKeepBuiltIn;
    }

    public synchronized @NotNull List<String> leanKept() {
        return settings.leanKept == null ? List.of() : List.copyOf(settings.leanKept);
    }

    /** What Set Up wrote before, so only that is taken out again. */
    public synchronized @NotNull LeanContext.Prior leanPrior() {
        return new LeanContext.Prior(settings.leanWrote, settings.leanWroteBuiltIn,
                settings.leanWrittenOff == null ? List.of() : List.copyOf(settings.leanWrittenOff));
    }

    /** After Set Up or Remove wrote the file: the choice, and what is now written. */
    public synchronized void lean(@NotNull LeanContext.Wanted wanted, @NotNull List<String> kept, @NotNull List<String> owned) {
        settings.leanContext = wanted.on();
        settings.leanKeepBuiltIn = wanted.keepBuiltIn();
        settings.leanKept = new ArrayList<>(kept);
        settings.leanWrote = wanted.on();
        settings.leanWroteBuiltIn = wanted.on() && !wanted.keepBuiltIn();
        settings.leanWrittenOff = new ArrayList<>(wanted.on() ? owned : List.of());
    }

    /** The skill's text for the current settings and the given server name. */
    public @NotNull String skillText(@NotNull String serverName) {
        return DebugSkill.render(launchWaitMinutes(), readyWaitMinutes(), fixAttempts(), buildFirst(), conclusionPicture(), serverName);
    }
}
