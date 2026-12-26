package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.hooks.SkillReminder.Answer;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-268: when the receiver tells the agent that the debugging skill was not loaded, and when it says nothing. */
class SkillReminderTest {

    private static final String SKILL = "agent-debug-recorder", DEBUGGER = "mcp__idea__xdebug_set_breakpoints";
    private final SkillReminder reminder = new SkillReminder(SKILL);
    private long now = 10_000;

    private static HookEvent event(String name, String session, String tool, String id, Map<String, Object> input, String prompt) {
        return new HookEvent(name, session, null, "C:/demo", tool, id, input, null, prompt, null, false, -1, null, null, null, null, null, null);
    }

    private void prompt(String session, String text) {
        reminder.seen(event("UserPromptSubmit", session, null, null, Map.of(), text), now);
    }

    /** One call from start to end, the agent having thought before it; the answer to its start. */
    private Answer call(String session, String tool, String id, Map<String, Object> input) {
        now += 2_000;
        HookEvent pre = event("PreToolUse", session, tool, id, input, null);
        Answer answer = reminder.before(pre, now);
        if (answer == Answer.REFUSE) return answer;
        reminder.seen(pre, now);
        now += 50;
        reminder.seen(event("PostToolUse", session, tool, id, input, null), now);
        return answer;
    }

    @Test
    @DisplayName("H-20 (REC-268): with the skill loaded, by the agent or with /agent-debug-recorder, nothing is ever said")
    void loadedSaysNothing() {
        prompt("s1", "Debug it");
        assertEquals(Answer.NONE, call("s1", "Skill", "1", Map.of("skill", SKILL)));
        for (int i = 2; i < 6; i++) assertEquals(Answer.NONE, call("s1", DEBUGGER, "" + i, Map.of()));
        prompt("s1", "And the other test?");
        assertEquals(Answer.NONE, call("s1", DEBUGGER, "9", Map.of()), "loaded once stays loaded in the session");
        prompt("s2", "/agent-debug-recorder why does it fail?");
        assertEquals(Answer.NONE, call("s2", DEBUGGER, "1", Map.of()));
    }

    @Test
    @DisplayName("H-21 (REC-268): not loaded: a sentence with the first debugger call, then one call sent back, then never again")
    void remindOnceRefuseOnce() {
        prompt("s", "Debug it");
        assertEquals(Answer.NONE, call("s", "Read", "1", Map.of()), "only a debugger call");
        assertEquals(Answer.REMIND, call("s", DEBUGGER, "2", Map.of()));
        assertEquals(Answer.NONE, call("s", "Read", "3", Map.of()));
        assertEquals(Answer.REFUSE, call("s", DEBUGGER, "4", Map.of()));
        for (int i = 5; i < 9; i++) assertEquals(Answer.NONE, call("s", DEBUGGER, "" + i, Map.of()), "the agent never gets stuck");
        prompt("s", "Go on");
        assertEquals(Answer.NONE, call("s", DEBUGGER, "20", Map.of()));
    }

    @Test
    @DisplayName("H-22 (REC-268): the reminder is enough when the agent loads the skill then")
    void loadedAfterTheReminder() {
        prompt("s", "Debug it");
        assertEquals(Answer.REMIND, call("s", DEBUGGER, "1", Map.of()));
        call("s", "Skill", "2", Map.of("skill", "plugin:" + SKILL));
        assertEquals(Answer.NONE, call("s", DEBUGGER, "3", Map.of()));
    }

    @Test
    @DisplayName("H-23 (REC-268): calls sent together with the first one, side by side or one after the other, are not sent back")
    void callsSentTogether() {
        prompt("s", "Debug it");
        HookEvent a = event("PreToolUse", "s", DEBUGGER, "a", Map.of(), null), b = event("PreToolUse", "s", DEBUGGER, "b", Map.of(), null),
                c = event("PreToolUse", "s", DEBUGGER, "c", Map.of(), null);
        assertEquals(Answer.REMIND, reminder.before(a, now));
        reminder.seen(a, now);
        assertEquals(Answer.NONE, reminder.before(b, now + 5), "side by side: the first has not ended");
        reminder.seen(b, now + 5);
        reminder.seen(event("PostToolUse", "s", DEBUGGER, "a", Map.of(), null), now + 1_000);
        assertEquals(Answer.NONE, reminder.before(c, now + 2_000), "another call is still open");
        reminder.seen(event("PostToolUse", "s", DEBUGGER, "b", Map.of(), null), now + 3_000);
        assertEquals(Answer.NONE, reminder.before(c, now + 3_050), "at once after the last one: sent with it, not after reading");
        assertEquals(Answer.REFUSE, reminder.before(c, now + 5_000));
    }

    @Test
    @DisplayName("H-24 (REC-268): a session whose beginning was not seen, and a skill that cannot be loaded, are left alone; /clear starts anew")
    void leftAlone() {
        assertEquals(Answer.NONE, call("old", DEBUGGER, "1", Map.of()), "the IDE was started in the middle: the skill may be loaded");
        prompt("s", "Debug it");
        HookEvent skill = event("PreToolUse", "s", "Skill", "1", Map.of("skill", SKILL), null);
        reminder.seen(skill, now);
        reminder.seen(event("PostToolUseFailure", "s", "Skill", "1", Map.of("skill", SKILL), null), now + 10);
        assertEquals(Answer.NONE, call("s", DEBUGGER, "2", Map.of()));
        prompt("t", "Debug it");
        assertEquals(Answer.REMIND, call("t", DEBUGGER, "1", Map.of()));
        reminder.seen(event("SessionEnd", "t", null, null, Map.of(), null), now);
        prompt("u", "Debug it");
        assertEquals(Answer.REMIND, call("u", DEBUGGER, "1", Map.of()));
    }

    @Test
    @DisplayName("H-25 (REC-268): router mode counts too; other tools of IntelliJ do not; other requests are not read before they are answered")
    void whichCalls() {
        assertTrue(SkillReminder.debuggerCall(event("PreToolUse", "s", "mcp__idea__execute_tool", "1", Map.of("command", "xdebug_get_debugger_status --projectPath C:/demo"), null)));
        assertTrue(SkillReminder.debuggerCall(event("PreToolUse", "s", "mcp__idea__jvm_debug_set_exception_breakpoint", "1", Map.of(), null)));
        assertFalse(SkillReminder.debuggerCall(event("PreToolUse", "s", "mcp__idea__execute_tool", "1", Map.of("command", "get_run_configurations"), null)));
        assertFalse(SkillReminder.debuggerCall(event("PreToolUse", "s", "Bash", "1", Map.of("command", "echo xdebug_x"), null)));
        assertTrue(SkillReminder.mayNeedAnswer("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__xdebug_get_stack\"}"));
        assertFalse(SkillReminder.mayNeedAnswer("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_get_stack\"}"));
        assertFalse(SkillReminder.mayNeedAnswer("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"Read\"}"));
    }

    @Test
    @DisplayName("H-26 (REC-268): the answers as Claude Code reads them: a fact beside the result, or the call sent back with the reason; nothing else is decided")
    void json() {
        assertNull(reminder.json(Answer.NONE));
        String remind = reminder.json(Answer.REMIND), refuse = reminder.json(Answer.REFUSE);
        assertTrue(remind.contains("\"hookEventName\"") && remind.contains("\"additionalContext\"") && remind.contains(SKILL), remind);
        assertFalse(remind.contains("permissionDecision"), "the reminder neither allows nor refuses the call");
        assertTrue(refuse.contains("\"permissionDecision\"") && refuse.contains("\"deny\"") && refuse.contains("only once") && refuse.contains("make the call again"), refuse);
    }
}
