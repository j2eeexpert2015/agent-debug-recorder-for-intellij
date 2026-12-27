package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.setup.StrictJson;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * REC-268 (Ayan, 27 Dec 2026 00:16: "we will ensure that the skill is loaded, that is final"). The agent decides by a
 * skill's description whether to load it; in 1 of 18 runs it debugged without it, and the report then had no picture and
 * no three questions. So the receiver speaks up, in as few words as possible and only when it is needed:
 * <ol>
 *   <li>At the first debugger call of a session in which the skill was not loaded, the call runs as always and the answer
 *       to its hook carries one factual sentence ({@code additionalContext}).</li>
 *   <li>Only if the agent then goes on debugging without the skill, one later debugger call is refused with the reason.
 *       Once: the same call made again goes through, whether the skill was loaded or not, so the agent never gets stuck.</li>
 * </ol>
 * Nothing else is answered. A session whose beginning this IDE did not see is left alone, because the skill may have been
 * loaded before. Calls the agent sent together with the first one are not "going on": the refusal waits until no call is
 * open and the agent had time to read the answer ({@link #THINKING_MS}).
 * <p>Plain Java without IntelliJ classes; the caller says whether the skill is in the project and recording is on.
 */
public final class SkillReminder {

    /** What to answer to a {@code PreToolUse} hook. */
    public enum Answer { NONE, REMIND, REFUSE }

    /** A model needs longer than this between a call's result and its next call; calls sent together follow at once. */
    static final long THINKING_MS = 700;
    /** Sessions kept; the oldest is forgotten first. */
    private static final int MAX_SESSIONS = 50;
    private static final Pattern DEBUGGER_TOOL = Pattern.compile("(^|[^\\w])(xdebug|jvm_debug)_\\w+");

    private static final class Session {
        boolean loaded, reminded, refused;
        @Nullable String remindedCall;
        boolean reminderRead;
        int open;
        long lastEnd;
    }

    private final String skill;
    private final Map<String, Session> sessions = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Session> eldest) {
            return size() > MAX_SESSIONS;
        }
    };

    public SkillReminder(@NotNull String skill) {
        this.skill = skill;
    }

    /** True for the text of a hook request that may need an answer, so that no other request is read before it is answered. */
    public static boolean mayNeedAnswer(@NotNull String body) {
        return body.contains("\"PreToolUse\"") && (body.contains("xdebug_") || body.contains("jvm_debug_"));
    }

    /** Is this a call to IntelliJ's debugger tools, directly or through its router tool? */
    static boolean debuggerCall(@NotNull HookEvent e) {
        String tool = e.toolName();
        if (tool == null || !tool.startsWith("mcp__")) return false;
        String name = tool.substring(tool.lastIndexOf("__") + 2);
        if (name.startsWith("xdebug_") || name.startsWith("jvm_debug_")) return true;
        return name.equals("execute_tool") && e.toolInput().values().stream()
                .anyMatch(v -> v instanceof String s && DEBUGGER_TOOL.matcher(s).find());
    }

    /** Whether anything may still have to be said in this event's session: the caller looks at the project only then. */
    public synchronized boolean undecided(@NotNull HookEvent e) {
        Session s = e.sessionId() == null ? null : sessions.get(e.sessionId());
        return s != null && !s.loaded && !s.refused && debuggerCall(e);
    }

    /** The answer to a debugger call that is about to run. {@code now} in milliseconds. */
    public synchronized @NotNull Answer before(@NotNull HookEvent e, long now) {
        if (!"PreToolUse".equals(e.event()) || !debuggerCall(e)) return Answer.NONE;
        Session s = e.sessionId() == null ? null : sessions.get(e.sessionId());
        if (s == null || s.loaded || s.refused) return Answer.NONE;
        if (!s.reminded) {
            s.reminded = true;
            s.remindedCall = e.toolUseId();
            return Answer.REMIND;
        }
        if (!s.reminderRead || s.open > 0 || now - s.lastEnd < THINKING_MS) return Answer.NONE;
        s.refused = true;
        return Answer.REFUSE;
    }

    /** Every hook event of a session, after it was answered; a refused call is not told here. */
    public synchronized void seen(@NotNull HookEvent e, long now) {
        if (e.sessionId() == null) return;
        Session s = sessions.get(e.sessionId());
        if (s == null) {
            if (!"UserPromptSubmit".equals(e.event())) return;   // its beginning was not seen: the skill may be loaded
            sessions.put(e.sessionId(), s = new Session());
        }
        switch (e.event()) {
            case "UserPromptSubmit" -> {
                s.open = 0;   // a call still open was interrupted
                String p = e.prompt() == null ? "" : e.prompt().strip();
                if (p.equals("/" + skill) || p.startsWith("/" + skill + " ")) s.loaded = true;   // the user loaded it
            }
            case "PreToolUse" -> {
                s.open++;
                if (loads(e)) s.loaded = true;
            }
            case "PostToolUse", "PostToolUseFailure" -> {
                s.open = Math.max(0, s.open - 1);
                s.lastEnd = now;
                if (loads(e) && e.event().equals("PostToolUseFailure")) {
                    s.loaded = false;
                    s.reminded = s.refused = true;   // it cannot be loaded here: say nothing more
                }
                if (s.reminded && (s.remindedCall == null || s.remindedCall.equals(e.toolUseId()))) s.reminderRead = true;
            }
            case "SessionEnd" -> sessions.remove(e.sessionId());
            default -> { }
        }
    }

    private boolean loads(HookEvent e) {
        if (!"Skill".equals(e.toolName()) || !(e.toolInput().get("skill") instanceof String name)) return false;
        return name.strip().equals(skill) || name.strip().endsWith(":" + skill);
    }

    /** The hook's answer as Claude Code reads it (hooks reference, PreToolUse), or null when there is nothing to say. */
    public @Nullable String json(@NotNull Answer answer) {
        if (answer == Answer.NONE) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hookEventName", "PreToolUse");
        if (answer == Answer.REMIND) {
            out.put("additionalContext", "This project has a skill for debugging with IntelliJ IDEA's debugger tools, " + skill
                    + ": how to wait for a launch, and how to write the final answer that the report is drawn from. It has not been loaded in this session.");
        } else {
            out.put("permissionDecision", "deny");
            out.put("permissionDecisionReason", "Load the skill " + skill + " with the Skill tool first, then make this call again. "
                    + "The report is drawn from the final answer the skill describes. This is asked only once: if the skill is already "
                    + "loaded or cannot be loaded, make the call again and carry on.");
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("hookSpecificOutput", out);
        return StrictJson.write(root);
    }
}
