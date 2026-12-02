package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvent;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link AgentLifecycle}: Claude Code's SessionEnd, StopFailure and Notification payloads as the
 * hooks reference describes them.
 *
 * @author Ayan Dutta
 */
class AgentLifecycleTest {

    private static HookEvent event(String json) {
        return HookEvents.parse(json);
    }

    @Test
    @DisplayName("L-01: SessionEnd with each documented reason; the turn is over")
    void sessionEnd() {
        AgentLifecycle.Change c = new AgentLifecycle().on(event("{\"hook_event_name\":\"SessionEnd\",\"reason\":\"clear\"}"));
        assertNotNull(c);
        assertEquals(AgentLifecycle.Kind.SESSION_ENDED, c.kind());
        assertEquals("Agent session ended (/clear)", c.title());
        assertTrue(c.endsTurn());
        assertFalse(c.failed());
        assertEquals("Agent session ended (exited)", AgentLifecycle.sessionEnded("prompt_input_exit").title());
        assertEquals("Agent session ended (/resume)", AgentLifecycle.sessionEnded("resume").title());
        assertEquals("Agent session ended (logged out)", AgentLifecycle.sessionEnded("logout").title());
        assertEquals("Agent session ended (other)", AgentLifecycle.sessionEnded("other").title());
        assertEquals("Agent session ended", AgentLifecycle.sessionEnded(null).title());
        assertTrue(AgentLifecycle.sessionEnded(null).details().contains("The agent (Claude) did not say why."));
    }

    @Test
    @DisplayName("L-02: StopFailure: a failed step with the error, its details and the last message")
    void stopFailure() {
        AgentLifecycle.Change c = new AgentLifecycle().on(event("{\"hook_event_name\":\"StopFailure\",\"error\":\"rate_limit\","
                + "\"error_details\":\"429 Too Many Requests\",\"last_assistant_message\":\"I was checking the tier\"}"));
        assertNotNull(c);
        assertEquals("Agent turn failed: rate_limit", c.title());
        assertTrue(c.failed());
        assertTrue(c.endsTurn());
        assertTrue(c.details().contains("Details: 429 Too Many Requests"));
        assertTrue(c.details().contains("The agent's last message: I was checking the tier"));
        assertEquals("Agent turn failed: unknown", AgentLifecycle.turnFailed(null, null, null).title());
    }

    @Test
    @DisplayName("L-03: Notification: permission and idle prompts are steps; other notifications are not")
    void notifications() {
        AgentLifecycle life = new AgentLifecycle();
        AgentLifecycle.Change p = life.on(event("{\"hook_event_name\":\"Notification\",\"notification_type\":\"permission_prompt\","
                + "\"message\":\"Claude needs your permission to use Bash\"}"));
        assertNotNull(p);
        assertEquals("Waiting for your permission", p.title());
        assertEquals("Claude needs your permission to use Bash", p.details().get(0));
        assertFalse(p.endsTurn());
        AgentLifecycle.Change i = life.on(event("{\"hook_event_name\":\"Notification\",\"notification_type\":\"idle_prompt\"}"));
        assertNotNull(i);
        assertEquals("Waiting for your input", i.title());
        assertNull(life.on(event("{\"hook_event_name\":\"Notification\",\"notification_type\":\"auth_success\"}")));
        assertNull(life.on(event("{\"hook_event_name\":\"Notification\"}")));
    }

    @Test
    @DisplayName("L-04: a repeated event is shown once per turn; other events are not lifecycle events")
    void duplicates() {
        AgentLifecycle life = new AgentLifecycle();
        String waiting = "{\"hook_event_name\":\"Notification\",\"notification_type\":\"permission_prompt\"}";
        assertNotNull(life.on(event(waiting)));
        assertNull(life.on(event(waiting)), "the same notification again");
        life.newTurn();
        assertNotNull(life.on(event(waiting)), "a new turn may wait again");
        assertNull(life.on(event("{\"hook_event_name\":\"Stop\",\"last_assistant_message\":\"done\"}")));
        assertNull(life.on(event("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"mcp__idea__x\"}")));
    }
}
