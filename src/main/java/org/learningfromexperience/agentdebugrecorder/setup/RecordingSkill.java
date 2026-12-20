package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * REC-219 (Ayan, 20 Dec 2026 13:02: "disable means whole disable, not only the tool, as well as its influence"): with
 * recording turned off for a project, the debugging skill {@value LeanContext#OURS} is turned off too, so the agent debugs
 * as it would without this plugin. It is done with Claude Code's own setting {@code "skillOverrides"} in the project's
 * {@code .claude/settings.local.json} ({@code "off"}: hidden from Claude and from the / menu; the same file Claude Code's
 * own /skills menu writes): the skill's file is never moved, deleted or edited, so a skill you edited is kept as it is.
 * <p>What was there before is remembered ({@link ClaudeSetupState}), and only that is put back when recording is turned on
 * again; an {@code "off"} you wrote yourself is never taken out, and if you change the entry while recording is off, your
 * change stays. Pure (text in, text out), so it is unit-tested.
 */
public final class RecordingSkill {

    /**
     * Remembered when there was no entry for our skill before it was turned off. Not an empty string: IntelliJ keeps it
     * in the workspace file, where an empty value is easy to lose; and never one of Claude Code's own values (on,
     * name-only, user-invocable-only, off).
     */
    public static final String NONE = "none";

    /**
     * The result.
     *
     * @param text    the new text, or null when nothing changes
     * @param before  what to remember now: the entry before our {@code "off"} ({@link #NONE}: there was none), or null
     *                when the recorder has nothing of its own in the file
     * @param problem why the file can't be changed, or null
     */
    public record Result(@Nullable String text, @Nullable String before, @Nullable String problem) {
    }

    private RecordingSkill() {
    }

    /**
     * Recording off: our skill {@code "off"}. {@code remembered}: what an earlier call remembered (null: nothing).
     * Already {@code "off"}: nothing changes; it stays ours only if it was ours before.
     */
    public static @NotNull Result off(@Nullable String text, @Nullable String remembered) {
        Parsed p = parse(text);
        if (p.problem != null) return new Result(null, remembered, p.problem);
        Object current = p.overrides == null ? null : p.overrides.get(LeanContext.OURS);
        if (current != null && !(current instanceof String))
            return new Result(null, remembered, "\"" + LeanContext.OVERRIDES + "\" has a value for " + LeanContext.OURS + " that is not text");
        if ("off".equals(current)) return new Result(null, remembered, null);
        Map<String, Object> overrides = p.overrides;
        if (overrides == null) {
            overrides = new LinkedHashMap<>();
            p.root.put(LeanContext.OVERRIDES, overrides);
        }
        overrides.put(LeanContext.OURS, "off");
        return new Result(StrictJson.write(p.root), current == null ? NONE : (String) current, null);
    }

    /**
     * Recording on again, or Remove: puts back what was there before our {@code "off"}, only if the entry is still
     * {@code "off"} (if you changed it meanwhile, your change stays and nothing is remembered any more).
     *
     * @param forRemove Remove Agent Recording Setup: an {@code "on"} remembered (Set Up's "keep it on") is taken out too,
     *                  like the rest of what the recorder wrote; without an entry the skill is on anyway
     */
    public static @NotNull Result restore(@Nullable String text, @Nullable String remembered, boolean forRemove) {
        if (remembered == null) return new Result(null, null, null);
        Parsed p = parse(text);
        if (p.problem != null) return new Result(null, remembered, p.problem);
        Object current = p.overrides == null ? null : p.overrides.get(LeanContext.OURS);
        if (!"off".equals(current)) return new Result(null, null, null);
        if (remembered.equals(NONE) || (forRemove && remembered.equals("on"))) {
            p.overrides.remove(LeanContext.OURS);
            if (p.overrides.isEmpty()) p.root.remove(LeanContext.OVERRIDES);
        } else {
            p.overrides.put(LeanContext.OURS, remembered);
        }
        return new Result(StrictJson.write(p.root), null, null);
    }

    // ---------------------------------------------------------------- internals

    private static final class Parsed {
        Map<String, Object> root;
        Map<String, Object> overrides;
        String problem;
    }

    private static Parsed parse(@Nullable String text) {
        Parsed p = new Parsed();
        try {
            Object value = text == null || text.isBlank() ? new LinkedHashMap<String, Object>() : StrictJson.parse(text);
            p.root = StrictJson.asObject(value);
            if (p.root == null) {
                p.problem = "The top level of the file is not a JSON object";
                return p;
            }
        } catch (StrictJson.Problem e) {
            p.problem = e.getMessage();
            return p;
        }
        Object raw = p.root.get(LeanContext.OVERRIDES);
        p.overrides = raw == null ? null : StrictJson.asObject(raw);
        if (raw != null && p.overrides == null) p.problem = "\"" + LeanContext.OVERRIDES + "\" is not a JSON object";
        return p;
    }
}
