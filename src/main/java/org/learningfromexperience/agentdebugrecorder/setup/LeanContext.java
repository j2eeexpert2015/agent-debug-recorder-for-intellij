package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * REC-179 (Ayan 8 Dec 2026 01:21-01:30, mockup lean-context-setup-today-vs-proposed): "Keep the agent's context small"
 * in Set Up. Every model call carries the descriptions of all the connectors and skills Claude Code loads, used or not
 * (Ayan's /context in the demo project: 15.7k tokens of connector tools, 1.7k of their instructions and 7k of skills
 * out of 52.7k before any work). Ticked, Set Up writes three documented Claude Code settings into the project's
 * {@code .claude/settings.local.json}:
 * <ul>
 *   <li>{@code "disableClaudeAiConnectors": true}: no claude.ai connectors in this project;</li>
 *   <li>{@code "disableBundledSkills": true}: no built-in skills (unless the user keeps them);</li>
 *   <li>{@code "skillOverrides"}: {@code "off"} for each skill found that the user did not tick to keep, and
 *       {@code "on"} for {@value #OURS}, so this project keeps it.</li>
 * </ul>
 * IntelliJ IDEA's MCP server is never touched. Only what the recorder wrote is taken out again (the names it wrote are
 * kept in {@link ClaudeSetupState}); entries the user wrote stay. Pure apart from {@link #find}, so it is unit-tested.
 * <p>REC-183 (Ayan, 8 Dec 2026 22:51: "as a tool we have to make sure that it's not blocked if used"): IntelliJ's own
 * debugger skill {@value #IJ} is never offered for turning off and never written {@code "off"}, like ours; an
 * {@code "off"} an older Set Up wrote for it is taken out on the next Set Up. A user's own {@code "off"} stays.
 */
public final class LeanContext {

    public static final String CONNECTORS = "disableClaudeAiConnectors";
    public static final String BUILT_IN = "disableBundledSkills";
    public static final String OVERRIDES = "skillOverrides";
    public static final String OURS = DebugSkill.NAME;
    /**
     * REC-222: the skill's name before 0.5.10. Never offered for turning off; an {@code "on"} an older Set Up wrote for it
     * is taken out by Set Up and Remove (the skill itself is renamed by Set Up, see {@link DebugSkill#oldFile}).
     */
    public static final String OLD = DebugSkill.OLD_NAME;
    /** IntelliJ IDEA's own debugger skill (Settings > AI > Skills, installed for Claude Code as "Claude Agent (Global)"). */
    public static final String IJ = "ij-debugger";
    /** How the dialog's Exact changes name these lines. */
    public static final String PREFIX = "Agent context (settings.local.json): ";

    /**
     * A skill found on this machine, and where: {@code user} (~/.claude/skills), {@code claude.ai} (synced from the
     * user's claude.ai account, in ~/.claude/skills/synced/&lt;account&gt;/; seen 8 Dec on Ayan's machine) or {@code project}.
     */
    public record Skill(@NotNull String name, @NotNull String where) {
    }

    /**
     * What the recorder wrote before (from {@link ClaudeSetupState}).
     *
     * @param on      whether it turned the context small
     * @param builtIn whether it wrote {@value #BUILT_IN}
     * @param off     the skills it turned off
     */
    public record Prior(boolean on, boolean builtIn, @NotNull List<String> off) {
        public static final Prior NONE = new Prior(false, false, List.of());
    }

    /**
     * What is wanted now.
     *
     * @param on          keep the context small
     * @param keepBuiltIn keep Claude Code's built-in skills
     * @param off         the skills to turn off ({@value #OURS} and {@value #IJ} are never among them)
     */
    public record Wanted(boolean on, boolean keepBuiltIn, @NotNull List<String> off) {
        public static final Wanted NOTHING = new Wanted(false, false, List.of());

        public Wanted {
            off = off.stream().filter(n -> !alwaysKept(n)).distinct().toList();
        }
    }

    /**
     * The result: the new text (null when nothing changes), what changes for Exact changes, one line for "Set Up will:"
     * (empty when nothing changes), or why the file can't be changed; {@code owned}: the skills turned off by the
     * recorder afterwards (those it wrote now or before), so a user's own {@code "off"} is never taken out.
     */
    public record Result(@Nullable String text, @NotNull List<String> changes, @NotNull String summary,
                         @Nullable String problem, @NotNull List<String> owned) {
    }

    private LeanContext() {
    }

    /** The skills Claude Code would load from the user's and the project's skill folders, without ours. Off the UI thread. */
    public static @NotNull List<Skill> find(@NotNull Path userSkills, @NotNull Path projectSkills) {
        List<Skill> found = new ArrayList<>();
        List<Skill> synced = new ArrayList<>();
        Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Object[] place : new Object[][]{{userSkills, "user"}, {projectSkills, "project"}}) {
            Path dir = (Path) place[0];
            if (!Files.isDirectory(dir)) continue;
            List<Skill> here = new ArrayList<>();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
                for (Path entry : entries) {
                    String folder = entry.getFileName().toString();
                    if (folder.startsWith(".")) continue;   // .trash and the like
                    if (place[1].equals("user") && folder.equals("synced") && !Files.isRegularFile(entry.resolve("SKILL.md"))) {
                        synced.addAll(syncedSkills(entry, seen));
                        continue;
                    }
                    if (!Files.isRegularFile(entry.resolve("SKILL.md"))) continue;
                    String name = name(entry.resolve("SKILL.md"), folder);
                    if (alwaysKept(name) || !seen.add(name)) continue;
                    here.add(new Skill(name, (String) place[1]));
                }
            } catch (IOException e) {
                // a folder that can't be listed adds nothing
            }
            here.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
            found.addAll(here);
            if (!synced.isEmpty()) {
                synced.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
                found.addAll(synced);
                synced.clear();
            }
        }
        return List.copyOf(found);
    }

    /** The claude.ai skills in {@code synced/<account>/<skill>/SKILL.md}. */
    private static List<Skill> syncedSkills(Path synced, Set<String> seen) {
        List<Skill> skills = new ArrayList<>();
        try (DirectoryStream<Path> accounts = Files.newDirectoryStream(synced)) {
            for (Path account : accounts) {
                if (!Files.isDirectory(account) || account.getFileName().toString().startsWith(".")) continue;
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(account)) {
                    for (Path entry : entries) {
                        String folder = entry.getFileName().toString();
                        if (folder.startsWith(".") || !Files.isRegularFile(entry.resolve("SKILL.md"))) continue;
                        String name = name(entry.resolve("SKILL.md"), folder);
                        if (alwaysKept(name) || !seen.add(name)) continue;
                        skills.add(new Skill(name, "claude.ai"));
                    }
                }
            }
        } catch (IOException e) {
            // a folder that can't be listed adds nothing
        }
        return skills;
    }

    /** Ours and IntelliJ's debugger skill: never offered for turning off (REC-183). */
    static boolean alwaysKept(@NotNull String name) {
        return name.equalsIgnoreCase(OURS) || name.equalsIgnoreCase(OLD) || name.equalsIgnoreCase(IJ);
    }

    /** Whether IntelliJ's debugger skill is installed for Claude Code, in the user's or the project's skill folder. */
    public static boolean ijInstalled(@NotNull Path userSkills, @NotNull Path projectSkills) {
        return Files.isRegularFile(userSkills.resolve(IJ).resolve("SKILL.md"))
                || Files.isRegularFile(projectSkills.resolve(IJ).resolve("SKILL.md"));
    }

    /** What a settings text sets for {@value #IJ} in {@value #OVERRIDES}, or null. */
    public static @Nullable String ijSetting(@Nullable String text) {
        Map<String, Object> overrides = overrides(text);
        return overrides != null && overrides.get(IJ) instanceof String v ? v : null;
    }

    /**
     * Check Setup's information line for IntelliJ's debugger skill (REC-183): never a problem, since our skill works
     * without it.
     *
     * @param installed whether it is installed for Claude Code
     * @param offHere   whether this project's or the user's settings turn it off
     */
    static @NotNull SetupCheck.Row ijRow(boolean installed, boolean offHere) {
        String name = "IntelliJ's debugger skill";
        if (!installed) return new SetupCheck.Row(SetupCheck.Level.INFO, name,
                "Not installed for Claude Code (optional: " + OURS + " covers the tools)");
        return offHere
                ? new SetupCheck.Row(SetupCheck.Level.INFO, name, IJ + " is installed, but your settings turn it off")
                : new SetupCheck.Row(SetupCheck.Level.OK, name, IJ + " is installed and on");
    }

    /** {@code ~/.claude/skills}, or {@code $CLAUDE_CONFIG_DIR/skills} when Claude Code's config folder is moved. */
    public static @NotNull Path userSkills() {
        String config = System.getenv("CLAUDE_CONFIG_DIR");
        Path base = config != null && !config.isBlank() ? Path.of(config) : Path.of(System.getProperty("user.home"), ".claude");
        return base.resolve("skills");
    }

    /** The skill's name from its front matter ({@code name:}), else its folder's name. */
    static @NotNull String name(@NotNull Path skillFile, @NotNull String folder) {
        try {
            List<String> lines = Files.readAllLines(skillFile, StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.get(0).strip().equals("---")) return folder;
            for (int i = 1; i < Math.min(lines.size(), 40); i++) {
                String line = lines.get(i).strip();
                if (line.equals("---")) break;
                if (line.startsWith("name:")) {
                    String n = line.substring(5).strip().replaceAll("^[\"']|[\"']$", "");
                    return n.isEmpty() ? folder : n;
                }
            }
        } catch (IOException | RuntimeException e) {
            // unreadable: the folder's name
        }
        return folder;
    }

    /** Applies the wanted state to the settings text ({@code null}: no file yet), taking out only what the recorder wrote. */
    public static @NotNull Result apply(@Nullable String text, @NotNull Wanted wanted, @NotNull Prior prior) {
        Map<String, Object> root;
        try {
            Object value = text == null || text.isBlank() ? new LinkedHashMap<String, Object>() : StrictJson.parse(text);
            root = StrictJson.asObject(value);
            if (root == null) return problem("The top level of the file is not a JSON object");
        } catch (StrictJson.Problem p) {
            return problem(p.getMessage());
        }
        Object rawOverrides = root.get(OVERRIDES);
        Map<String, Object> overrides = rawOverrides == null ? null : StrictJson.asObject(rawOverrides);
        if (rawOverrides != null && overrides == null) return problem("\"" + OVERRIDES + "\" is not a JSON object");

        List<String> changes = new ArrayList<>();
        List<String> owned = new ArrayList<>();
        int backOn = 0;
        if (wanted.on()) {
            if (!Boolean.TRUE.equals(root.get(CONNECTORS))) {
                root.put(CONNECTORS, true);
                changes.add(PREFIX + "turn off claude.ai connectors in this project.");
            }
            if (!wanted.keepBuiltIn() && !Boolean.TRUE.equals(root.get(BUILT_IN))) {
                root.put(BUILT_IN, true);
                changes.add(PREFIX + "turn off Claude Code's built-in skills in this project.");
            } else if (wanted.keepBuiltIn() && prior.builtIn() && Boolean.TRUE.equals(root.get(BUILT_IN))) {
                root.remove(BUILT_IN);
                changes.add(PREFIX + "turn Claude Code's built-in skills back on.");
            }
            if (overrides == null) {
                overrides = new LinkedHashMap<>();
                root.put(OVERRIDES, overrides);
            }
            if (!"on".equals(overrides.get(OURS))) {
                overrides.put(OURS, "on");
                changes.add(PREFIX + "keep " + OURS + " on.");
            }
            if ("on".equals(overrides.get(OLD))) {   // REC-222: the old name's entry, written by an older Set Up
                overrides.remove(OLD);
                changes.add(PREFIX + "take out the entry for the old name " + OLD + ".");
            }
            List<String> offNow = new ArrayList<>();
            for (String name : wanted.off()) {
                if ("off".equals(overrides.get(name))) {
                    if (containsIgnoreCase(prior.off(), name)) owned.add(name);
                    continue;
                }
                owned.add(name);
                overrides.put(name, "off");
                offNow.add(name);
            }
            if (!offNow.isEmpty()) changes.add(PREFIX + "turn off " + count(offNow.size(), "skill") + ": " + list(offNow) + ".");
            List<String> onAgain = new ArrayList<>();
            for (String name : prior.off()) {
                if (containsIgnoreCase(wanted.off(), name) || !"off".equals(overrides.get(name))) continue;
                overrides.remove(name);
                onAgain.add(name);
            }
            if (!onAgain.isEmpty()) changes.add(PREFIX + "turn " + count(onAgain.size(), "skill") + " back on: " + list(onAgain) + ".");
        } else if (prior.on()) {
            boolean any = false;
            if (Boolean.TRUE.equals(root.get(CONNECTORS))) {
                root.remove(CONNECTORS);
                any = true;
            }
            if (prior.builtIn() && Boolean.TRUE.equals(root.get(BUILT_IN))) {
                root.remove(BUILT_IN);
                any = true;
            }
            if (overrides != null) {
                for (String name : prior.off()) {
                    if ("off".equals(overrides.get(name))) {
                        overrides.remove(name);
                        backOn++;
                    }
                }
                if ("on".equals(overrides.get(OURS))) {
                    overrides.remove(OURS);
                    any = true;
                }
                if ("on".equals(overrides.get(OLD))) {   // REC-222
                    overrides.remove(OLD);
                    any = true;
                }
                if (overrides.isEmpty()) root.remove(OVERRIDES);
            }
            if (any || backOn > 0)
                changes.add(PREFIX + "turn connectors and skills back on (take out what Set Up wrote).");
        }
        if (overrides != null && overrides.isEmpty() && root.get(OVERRIDES) == overrides) root.remove(OVERRIDES);
        if (changes.isEmpty()) return new Result(null, List.of(), "", null, List.copyOf(owned));
        String summary = wanted.on() ? "Turn off connectors and " + skillsPhrase(wanted) + " in this project"
                : "Turn connectors and skills back on in this project";
        return new Result(StrictJson.write(root), List.copyOf(changes), summary, null, List.copyOf(owned));
    }

    /** What the project's settings say now, for Check Setup. */
    public enum State { SMALL, NOT_CHOSEN, NEW_SKILLS, OURS_OFF }

    /**
     * Check Setup: the project's local settings text against the skills found now, and whether the user settings turn
     * {@value #OURS} off.
     *
     * @param newSkills set by this method's caller from {@link #newSkills}
     */
    public static @NotNull State state(boolean chosen, boolean oursOffElsewhere, @NotNull List<String> newSkills) {
        if (oursOffElsewhere) return State.OURS_OFF;
        if (!chosen) return State.NOT_CHOSEN;
        return newSkills.isEmpty() ? State.SMALL : State.NEW_SKILLS;
    }

    /** Skills found now that the settings neither turn off nor the user chose to keep. */
    public static @NotNull List<String> newSkills(@Nullable String localText, @NotNull List<Skill> found, @NotNull List<String> kept) {
        Map<String, Object> overrides = overrides(localText);
        List<String> fresh = new ArrayList<>();
        for (Skill s : found) {
            if (containsIgnoreCase(kept, s.name())) continue;
            if (overrides == null || !overrides.containsKey(s.name())) fresh.add(s.name());
        }
        return fresh;
    }

    /** Whether a settings text turns {@value #OURS} off ({@code "off"}). */
    public static boolean turnsOursOff(@Nullable String text) {
        return "off".equals(oursSetting(text));
    }

    /** What a settings text sets for {@value #OURS} in {@value #OVERRIDES}, or null. */
    public static @Nullable String oursSetting(@Nullable String text) {
        Map<String, Object> overrides = overrides(text);
        return overrides != null && overrides.get(OURS) instanceof String v ? v : null;
    }

    /** The line in Check Setup. */
    static @NotNull SetupCheck.Row row(@NotNull State state, @NotNull List<String> newSkills) {
        String name = "Agent context";
        return switch (state) {
            case SMALL -> new SetupCheck.Row(SetupCheck.Level.OK, name, "Small: only " + OURS + " and IntelliJ's tools");
            case NOT_CHOSEN -> new SetupCheck.Row(SetupCheck.Level.INFO, name, "Not kept small (your choice)");
            case NEW_SKILLS -> new SetupCheck.Row(SetupCheck.Level.WARN, name,
                    count(newSkills.size(), "new skill") + (newSkills.size() == 1 ? " is" : " are") + " on again: Update");
            case OURS_OFF -> new SetupCheck.Row(SetupCheck.Level.BAD, name, OURS + " is off in your user settings");
        };
    }

    // ---------------------------------------------------------------- internals

    private static @Nullable Map<String, Object> overrides(@Nullable String text) {
        if (text == null || text.isBlank()) return null;
        try {
            Map<String, Object> root = StrictJson.asObject(StrictJson.parse(text));
            return root == null ? null : StrictJson.asObject(root.get(OVERRIDES));
        } catch (StrictJson.Problem e) {
            return null;
        }
    }

    private static String skillsPhrase(Wanted w) {
        int n = w.off().size();
        if (w.keepBuiltIn()) return count(n, "skill");
        return n == 0 ? "built-in skills" : "built-in and " + count(n, "other skill");
    }

    private static Result problem(String message) {
        return new Result(null, List.of(), "", message, List.of());
    }

    private static boolean containsIgnoreCase(List<String> names, String name) {
        for (String n : names) if (n.equalsIgnoreCase(name)) return true;
        return false;
    }

    static String count(int n, String one) {
        return n + " " + one + (n == 1 ? "" : "s");
    }

    /** At most five names, then "and N more". */
    private static String list(List<String> names) {
        if (names.size() <= 5) return String.join(", ", names);
        return String.join(", ", names.subList(0, 5)) + " and " + (names.size() - 5) + " more";
    }
}
