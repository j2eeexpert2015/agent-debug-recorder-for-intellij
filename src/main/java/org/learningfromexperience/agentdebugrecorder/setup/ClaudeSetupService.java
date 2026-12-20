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
 * Set Up Agent Recording (Claude Code) for one project: reads the project's {@code .claude/settings.local.json}, plans the change, and
 * writes it after the user confirmed. File and process work only; it is called off the UI thread
 * ({@link ClaudeSetupFlow} runs it in background tasks). The decisions are in {@link ClaudeHookSettings},
 * {@link SettingsFile} and {@link GitExclude}, which are plain Java and unit-tested.
 *
 * <p>Claude Code reads {@code .claude/settings.local.json} from the folder it is started in, so the setup writes into
 * the project folder and the dialog says to start Claude Code there. Since v0.3-32 it also writes the debugging skill,
 * {@code .claude/skills/agent-debug-recorder/SKILL.md} ({@link DebugSkill}), and Remove takes it out again, when unedited.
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
     * @param skill    the debugging skill's file as read, or null when it couldn't be read
     * @param skills   the other skills Claude Code would load in this project (REC-179), without ours and IntelliJ's
     * @param ij       whether IntelliJ's debugger skill is installed for Claude Code (REC-183): shown as always kept
     * @param oldSkill the skill under its name before 0.5.10 ({@link DebugSkill#oldFile}), or null (REC-222)
     */
    public record Preview(@NotNull Operation operation, @NotNull Path root, @NotNull Path file,
                          SettingsFile.@Nullable Snapshot snapshot, int port, @NotNull String token,
                          @NotNull GitExclude.Exclude exclude, @Nullable String problem,
                          SettingsFile.@Nullable Snapshot skill, @NotNull List<LeanContext.Skill> skills, boolean ij,
                          SettingsFile.@Nullable Snapshot oldSkill) {

        /** The skill file's text, or null when there is none (or it couldn't be read). */
        public @Nullable String skillText() {
            return skill == null ? null : skill.text();
        }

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
        SettingsFile.Snapshot skill = null;
        try {
            skill = SettingsFile.read(DebugSkill.file(root));
        } catch (IOException e) {
            // a skill that can't be read (a link, too large, not UTF-8) is left alone: no plan for it
        }
        List<LeanContext.Skill> skills = LeanContext.find(LeanContext.userSkills(), root.resolve(".claude").resolve("skills"));
        boolean ij = LeanContext.ijInstalled(LeanContext.userSkills(), root.resolve(".claude").resolve("skills"));
        SettingsFile.Snapshot oldSkill = null;
        try {
            oldSkill = SettingsFile.read(DebugSkill.oldFile(root));
        } catch (IOException e) {
            // an old skill that can't be read is left alone
        }
        return new Preview(operation, root, file, snapshot, port, token, exclude, problem, skill, skills, ij, oldSkill);
    }

    /**
     * The change for the preview, the given server name and the agent context (REC-179: what is wanted now, and what Set
     * Up wrote before; Remove passes {@link LeanContext.Wanted#NOTHING}). Pure; cheap enough for the dialog to call as
     * you type.
     */
    public static @NotNull ClaudeHookSettings.Plan plan(@NotNull Preview preview, @NotNull String serverName,
                                                        @NotNull LeanContext.Wanted lean, @NotNull LeanContext.Prior prior) {
        ClaudeHookSettings.Plan hooks = preview.operation() == Operation.REMOVE ? ClaudeHookSettings.remove(preview.text())
                : ClaudeHookSettings.configure(preview.text(), HookConfig.groups(preview.port(), preview.token(), serverName));
        if (hooks.problem() != null) return hooks;
        LeanContext.Result context = LeanContext.apply(hooks.newText() != null ? hooks.newText() : preview.text(), lean, prior);
        if (context.problem() != null)
            return new ClaudeHookSettings.Plan(ClaudeHookSettings.State.INVALID, null, List.of(), context.problem());
        if (context.text() == null) return hooks;
        List<String> changes = new java.util.ArrayList<>();
        for (String c : hooks.changes())
            if (!c.startsWith("Already set up") && !c.startsWith("No Agent Debug Recorder hooks") && !c.startsWith("There is no settings file")
                    && !c.startsWith("Everything else")) changes.add(c);
        if (preview.text() == null && hooks.newText() == null) changes.add("Create the file.");
        changes.addAll(context.changes());
        changes.add("Everything else in the file stays as it is.");
        return new ClaudeHookSettings.Plan(hooks.before(), context.text(), List.copyOf(changes), null);
    }

    /**
     * What happens with the debugging skill: written or updated (Set Up, when installing it is chosen), removed (Remove,
     * when unedited), or left alone. Pure.
     */
    public static @NotNull DebugSkill.Plan skillPlan(@NotNull Preview preview, boolean install, @NotNull String skillText) {
        DebugSkill.Plan plan = newSkillPlan(preview, install, skillText);
        // REC-222: the skill under its old name, written by an earlier version and unedited, goes (Set Up: replaced by
        // the new one; Remove: taken out); an edited one stays and is named
        if (preview.oldSkill() == null || (preview.operation() != Operation.REMOVE && !install)) return plan;
        DebugSkill.Found old = DebugSkill.found(preview.oldSkill().text());
        if (old == DebugSkill.Found.OURS)
            return new DebugSkill.Plan(plan.newText(), plan.delete(), plan.change() + ". The skill's old name "
                    + DebugSkill.OLD_NAME + ": its folder .claude/skills/" + DebugSkill.OLD_NAME + " is removed", true);
        if (old == DebugSkill.Found.OURS_EDITED)
            return new DebugSkill.Plan(plan.newText(), plan.delete(), plan.change() + ". The skill under its old name ("
                    + ".claude/skills/" + DebugSkill.OLD_NAME + ") was edited by hand: kept; delete it yourself if you no longer need it",
                    plan.removeOld());
        return plan;
    }

    private static @NotNull DebugSkill.Plan newSkillPlan(@NotNull Preview preview, boolean install, @NotNull String skillText) {
        if (preview.skill() == null) return new DebugSkill.Plan(null, false, "The debugging skill's file can't be read: left as it is");
        if (preview.operation() == Operation.REMOVE) return DebugSkill.remove(preview.skillText());
        // fix4 (Ayan's screenshot, 6 Dec 16:06): unticked, Set Up never removes a skill that is there (Remove does);
        // it says so instead of "not installed", which was wrong when the file exists
        if (!install) return new DebugSkill.Plan(null, false, DebugSkill.found(preview.skillText()) == DebugSkill.Found.NONE
                ? "The debugging skill is not installed (your choice)"
                : "The debugging skill is left as it is, not updated (your choice); Remove Agent Recording Setup removes it");
        return DebugSkill.configure(preview.skillText(), skillText);
    }

    /** Writes or removes the skill as planned, if its file is unchanged since {@link #prepare}. Off the UI thread. */
    public void applySkill(@NotNull Preview preview, @NotNull DebugSkill.Plan plan) throws IOException {
        if (!plan.writes()) return;
        if (preview.skill() != null && (plan.delete() || plan.newText() != null)) {
            Path file = DebugSkill.file(preview.root());
            if (plan.delete()) deleteSkill(preview.skill(), file);
            else SettingsFile.replace(preview.skill(), plan.newText());
            LocalFileSystem.getInstance().refreshIoFiles(List.of(file.toFile()));
        }
        if (plan.removeOld() && preview.oldSkill() != null)   // REC-222
            deleteSkill(preview.oldSkill(), DebugSkill.oldFile(preview.root()));
    }

    /** Deletes a skill file if unchanged since read, and its folder when that is then empty. */
    private static void deleteSkill(@NotNull SettingsFile.Snapshot skill, @NotNull Path file) throws IOException {
        SettingsFile.delete(skill);
        try {
            java.nio.file.Files.deleteIfExists(file.getParent());   // only when empty
        } catch (java.nio.file.DirectoryNotEmptyException ignored) {
            // something else is in the folder: it stays
        }
        LocalFileSystem.getInstance().refreshIoFiles(List.of(file.toFile()));
    }

    /**
     * Rewrites our skill with the current settings, when it is there and unedited (after the settings page changed).
     * Returns what happened, in one line. Off the UI thread.
     */
    public @NotNull String refreshSkill() throws IOException {
        Path root = root();
        if (root == null) return "This project has no folder.";
        SettingsFile.Snapshot skill = SettingsFile.read(DebugSkill.file(root));
        DebugSkill.Found found = DebugSkill.found(skill.text());
        if (found != DebugSkill.Found.OURS) return switch (found) {
            case NONE -> "The debugging skill is not in this project yet: Set Up Agent Recording (Claude Code) adds it.";
            case OURS_EDITED -> "The debugging skill was edited by hand, so it was not changed.";
            default -> "A skill named agent-debug-recorder that the recorder did not write is there; it was not changed.";
        };
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        DebugSkill.Plan plan = DebugSkill.configure(skill.text(), state.skillText(state.serverName()));
        if (plan.newText() == null) return "The debugging skill is already up to date.";
        SettingsFile.replace(skill, plan.newText());
        LocalFileSystem.getInstance().refreshIoFiles(List.of(DebugSkill.file(root).toFile()));
        return "The debugging skill was updated.";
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

    /**
     * REC-221: the settings text with everything the recorder wrote taken out, as Remove does: its hooks, the agent
     * context settings Set Up wrote, and its "off" for the skill (REC-219). Pure.
     *
     * @param newText the new text, or null when nothing changes
     * @param problem why the file can't be changed, or null
     */
    public record Uninstall(@Nullable String newText, @Nullable String problem) {
    }

    static @NotNull Uninstall uninstallText(@Nullable String text, @NotNull LeanContext.Prior prior, @Nullable String skillBeforeOff) {
        ClaudeHookSettings.Plan hooks = ClaudeHookSettings.remove(text);
        if (hooks.problem() != null) return new Uninstall(null, hooks.problem());
        String after = hooks.newText() != null ? hooks.newText() : text;
        LeanContext.Result lean = LeanContext.apply(after, LeanContext.Wanted.NOTHING, prior);
        if (lean.problem() != null) return new Uninstall(null, lean.problem());
        if (lean.text() != null) after = lean.text();
        RecordingSkill.Result skill = RecordingSkill.restore(after, skillBeforeOff, true);
        if (skill.problem() != null) return new Uninstall(null, skill.problem());
        if (skill.text() != null) after = skill.text();
        return new Uninstall(after == text ? null : after, null);
    }

    /**
     * REC-221: on uninstall, for this project, without asking: what Remove takes out ({@link #uninstallText}), and the
     * debugging skill when unedited; an edited skill stays. Returns whether anything changed. Small files only.
     */
    public boolean removeForUninstall() throws IOException {
        Path root = root();
        if (root == null) return false;
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        boolean changed = false;
        Path file = settingsFile(root);
        SettingsFile.Snapshot snapshot = SettingsFile.read(file);
        Uninstall u = uninstallText(snapshot.text(), state.leanPrior(), state.skillBeforeOff());
        if (u.problem() != null) throw new IOException(u.problem());
        if (u.newText() != null) {
            SettingsFile.replace(snapshot, u.newText());
            LocalFileSystem.getInstance().refreshIoFiles(List.of(file.toFile()));
            changed = true;
        }
        for (Path skillFile : List.of(DebugSkill.file(root), DebugSkill.oldFile(root))) {   // REC-222: the old name too
            SettingsFile.Snapshot skill = SettingsFile.read(skillFile);
            if (DebugSkill.remove(skill.text()).delete()) {
                deleteSkill(skill, skillFile);
                changed = true;
            }
        }
        state.lean(LeanContext.Wanted.NOTHING, state.leanKept(), List.of());
        state.skillBeforeOff(null);
        return changed;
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

    /**
     * Check Agent Recording Setup (Claude Code): reads the hooks, the skill and git, changes nothing. Off the UI thread
     * (git is asked whether it tracks the settings file). Null for a project without a folder.
     */
    public @Nullable SetupCheck.Result check(int port, @NotNull String token, boolean portChanged) {
        Path root = root();
        if (root == null) return null;
        ClaudeHookSettings.State hooks = inspect(port, token);
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        SetupCheck.Skill skill = skillState(root, state);
        GitExclude.Exclude exclude;
        try {
            exclude = GitExclude.check(root);
        } catch (IOException e) {
            exclude = GitExclude.Exclude.CANNOT_ADD;
        }
        GitExclude.Tracked tracked = exclude == GitExclude.Exclude.NO_REPOSITORY ? GitExclude.Tracked.NOT_TRACKED : GitExclude.tracked(root);
        String server = state.serverName();
        SetupCheck.Row mcp = McpCheck.row(McpCheck.run(root, server), server);   // B9: may take some seconds
        return SetupCheck.evaluate(hooks, port, portChanged, skill, exclude, tracked, lastHook, Instant.now(), mcp,
                leanRow(root, state), ijRow(root));
    }

    /** REC-183: whether IntelliJ's debugger skill is installed for Claude Code, and whether settings turn it off. */
    private static SetupCheck.Row ijRow(Path root) {
        Path projectSkills = root.resolve(".claude").resolve("skills");
        boolean installed = LeanContext.ijInstalled(LeanContext.userSkills(), projectSkills);
        boolean off = "off".equals(LeanContext.ijSetting(textOrNull(settingsFile(root))))
                || "off".equals(LeanContext.ijSetting(textOrNull(root.resolve(".claude").resolve("settings.json"))))
                || "off".equals(LeanContext.ijSetting(textOrNull(LeanContext.userSkills().getParent().resolve("settings.json"))));
        return LeanContext.ijRow(installed, off);
    }

    /** REC-179: the agent-context line of Check Setup, from the settings files and the skills found now. */
    private static SetupCheck.Row leanRow(Path root, ClaudeSetupState state) {
        String local = textOrNull(settingsFile(root));
        if (!state.recording() && state.skillBeforeOff() != null && "off".equals(LeanContext.oursSetting(local)))
            return new SetupCheck.Row(SetupCheck.Level.INFO, "Debugging skill",
                    "Off while recording is off in this project; turning recording on turns it back on");   // REC-219
        boolean localOn = "on".equals(LeanContext.oursSetting(local));
        boolean offElsewhere = !localOn && (LeanContext.turnsOursOff(textOrNull(LeanContext.userSkills().getParent().resolve("settings.json")))
                || LeanContext.turnsOursOff(textOrNull(root.resolve(".claude").resolve("settings.json")))
                || LeanContext.turnsOursOff(local));
        List<String> fresh = state.leanContext()
                ? LeanContext.newSkills(local, LeanContext.find(LeanContext.userSkills(), root.resolve(".claude").resolve("skills")), state.leanKept())
                : List.of();
        return LeanContext.row(LeanContext.state(state.leanContext(), offElsewhere, fresh), fresh);
    }

    private static @Nullable String textOrNull(Path file) {
        try {
            return SettingsFile.read(file).text();
        } catch (IOException e) {
            return null;
        }
    }

    /** The debugging skill against the one Set Up would write now. Off the UI thread. */
    public @NotNull SetupCheck.Skill skillState() {
        Path root = root();
        return root == null ? SetupCheck.Skill.MISSING : skillState(root, ClaudeSetupState.getInstance(project));
    }

    private static SetupCheck.Skill skillState(Path root, ClaudeSetupState state) {
        try {
            SettingsFile.Snapshot skill = SettingsFile.read(DebugSkill.file(root));
            SetupCheck.Skill found = SetupCheck.skill(skill.text(), true, state.skillText(state.serverName()));
            if (found == SetupCheck.Skill.MISSING && state.installSkill()
                    && java.nio.file.Files.isRegularFile(DebugSkill.oldFile(root))) return SetupCheck.Skill.OLDER;   // REC-222: Update renames it
            return found == SetupCheck.Skill.MISSING && !state.installSkill() ? SetupCheck.Skill.NOT_WANTED : found;
        } catch (IOException e) {
            return SetupCheck.skill(null, false, "");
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
