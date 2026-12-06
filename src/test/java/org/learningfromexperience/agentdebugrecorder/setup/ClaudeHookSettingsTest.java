package org.learningfromexperience.agentdebugrecorder.setup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Set Up Agent Recording (Claude Code)'s merge rules, on text only (docs/design/research/agent-setup.md; test catalogue SET-xx in
 * docs/testing/testing.md). Fake port and token; never a real one.
 */
class ClaudeHookSettingsTest {

    private static final int PORT = 51234;
    private static final String TOKEN = "test-token-not-real";
    private static final Map<String, Map<String, Object>> WANTED = HookConfig.groups(PORT, TOKEN, "idea");

    private static Map<String, Object> parse(String text) throws StrictJson.Problem {
        return StrictJson.asObject(StrictJson.parse(text));
    }

    private static List<Object> event(Map<String, Object> root, String event) {
        return StrictJson.asArray(StrictJson.asObject(root.get("hooks")).get(event));
    }

    /** How many of the recorder's handlers the file holds, over all events. */
    private static int ours(Map<String, Object> root) {
        Map<String, Object> hooks = StrictJson.asObject(root.get("hooks"));
        if (hooks == null) return 0;
        int count = 0;
        for (Object list : hooks.values()) {
            for (Object group : StrictJson.asArray(list)) {
                for (Object handler : StrictJson.asArray(StrictJson.asObject(group).get("hooks"))) {
                    if (ClaudeHookSettings.isOurs(handler)) count++;
                }
            }
        }
        return count;
    }

    private static final String USER_FILE = """
            {
              "permissions": {"deny": ["Read(.env)"], "allow": ["Bash(npm test)"]},
              "env": {"BIG": 12345678901234567890, "RATE": 1.50},
              "customFutureSetting": {"x": [1, {"y": "✓"}]},
              "hooks": {
                "PreToolUse": [
                  {"matcher": "Bash", "hooks": [{"type": "command", "command": "existing-check"}]}
                ],
                "SessionStart": [
                  {"hooks": [{"type": "command", "command": "echo hi"}]}
                ]
              }
            }
            """;

    @Test
    @DisplayName("SET-01: no file: created with exactly the recorder hooks")
    void missingFile() throws StrictJson.Problem {
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(null, WANTED);
        assertEquals(ClaudeHookSettings.State.NOT_CONFIGURED, plan.before());
        assertTrue(plan.writes());
        Map<String, Object> root = parse(plan.newText());
        assertEquals(List.of("hooks"), List.copyOf(root.keySet()));
        assertEquals(HookConfig.EVENTS, List.copyOf(StrictJson.asObject(root.get("hooks")).keySet()));
        assertEquals(HookConfig.EVENTS.size(), ours(root));
        assertTrue(plan.changes().contains("Create the file."));
        // fix3c (course-run finding 11): Notification's matcher names notification types, not tools
        assertTrue(plan.changes().contains("Add a hook for Notification (for " + HookConfig.NOTIFICATION_MATCHER + ")."), plan.changes().toString());
        assertTrue(plan.changes().stream().noneMatch(c -> c.contains("tools matching permission_prompt")), plan.changes().toString());
    }

    @Test
    @DisplayName("SET-01: an empty or blank file counts as no settings")
    void blankFile() throws StrictJson.Problem {
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure("  \n", WANTED);
        assertTrue(plan.writes());
        assertEquals(HookConfig.EVENTS.size(), ours(parse(plan.newText())));
    }

    @Test
    @DisplayName("SET-02: everything else stays: permissions, env, unknown settings, other hooks, their order and values")
    void keepsEverythingElse() throws StrictJson.Problem {
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(USER_FILE, WANTED);
        Map<String, Object> before = parse(USER_FILE);
        Map<String, Object> after = parse(plan.newText());
        assertEquals(List.of("permissions", "env", "customFutureSetting", "hooks"), List.copyOf(after.keySet()));
        for (String key : List.of("permissions", "env", "customFutureSetting"))
            assertEquals(StrictJson.write(before.get(key)), StrictJson.write(after.get(key)), key);
        assertEquals("12345678901234567890", StrictJson.asObject(after.get("env")).get("BIG").toString());
        assertEquals("1.50", StrictJson.asObject(after.get("env")).get("RATE").toString());
        List<Object> pre = event(after, "PreToolUse");
        assertEquals(StrictJson.write(event(before, "PreToolUse").get(0)), StrictJson.write(pre.get(0)),
                "the user's Bash group first, unchanged");
        assertEquals(HookConfig.toolMatcher("idea"), StrictJson.asObject(pre.get(1)).get("matcher"), "ours appended after it");
        assertEquals(StrictJson.write(event(before, "SessionStart")), StrictJson.write(event(after, "SessionStart")));
    }

    @Test
    @DisplayName("SET-03: set up twice: the second time nothing is written")
    void idempotent() {
        String once = ClaudeHookSettings.configure(USER_FILE, WANTED).newText();
        ClaudeHookSettings.Plan again = ClaudeHookSettings.configure(once, WANTED);
        assertEquals(ClaudeHookSettings.State.CONFIGURED, again.before());
        assertFalse(again.writes());
        assertEquals(ClaudeHookSettings.State.CONFIGURED, ClaudeHookSettings.inspect(once, WANTED));
    }

    @Test
    @DisplayName("SET-04: a group with our handler and someone else's: only ours goes, theirs stays in place")
    void mixedGroup() throws StrictJson.Problem {
        String mixed = """
                {"hooks": {"PostToolUse": [{"matcher": "^mcp__idea__.*", "hooks": [
                  {"type": "command", "command": "audit-log"},
                  {"type": "http", "url": "http://127.0.0.1:40000/agent-debug-recorder/hook",
                   "headers": {"X-Agent-Debug-Recorder-Token": "old"}, "timeout": 2}
                ]}]}}
                """;
        Map<String, Object> after = parse(ClaudeHookSettings.configure(mixed, WANTED).newText());
        List<Object> post = event(after, "PostToolUse");
        assertEquals(2, post.size(), "their group kept, ours added");
        List<Object> theirs = StrictJson.asArray(StrictJson.asObject(post.get(0)).get("hooks"));
        assertEquals(1, theirs.size());
        assertEquals("audit-log", StrictJson.asObject(theirs.get(0)).get("command"));
        assertEquals(HookConfig.EVENTS.size(), ours(after));

        Map<String, Object> removed = parse(ClaudeHookSettings.remove(ClaudeHookSettings.configure(mixed, WANTED).newText()).newText());
        assertEquals(0, ours(removed));
        assertEquals("audit-log", StrictJson.asObject(StrictJson.asArray(StrictJson.asObject(
                event(removed, "PostToolUse").get(0)).get("hooks")).get(0)).get("command"));
    }

    @Test
    @DisplayName("SET-05/06: after a port change: NEEDS_UPDATE, and the update replaces ours only, without doubling")
    void portChanged() throws StrictJson.Problem {
        String old = ClaudeHookSettings.configure(USER_FILE, HookConfig.groups(40000, TOKEN, "idea")).newText();
        assertEquals(ClaudeHookSettings.State.NEEDS_UPDATE, ClaudeHookSettings.inspect(old, WANTED));
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(old, WANTED);
        assertEquals(ClaudeHookSettings.State.NEEDS_UPDATE, plan.before());
        Map<String, Object> after = parse(plan.newText());
        assertEquals(HookConfig.EVENTS.size(), ours(after));
        assertFalse(plan.newText().contains(":40000/"), "old port gone");
        assertTrue(plan.newText().contains(":" + PORT + "/"));
        assertEquals(2, event(after, "PreToolUse").size(), "user's Bash group plus ours");
    }

    @Test
    @DisplayName("SET-07: a new token replaces ours; the token never appears in the change list")
    void tokenChangedAndNeverShown() {
        String old = ClaudeHookSettings.configure(null, HookConfig.groups(PORT, "older-token", "idea")).newText();
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(old, WANTED);
        assertTrue(plan.writes());
        assertFalse(plan.newText().contains("older-token"));
        for (String change : plan.changes()) assertFalse(change.contains(TOKEN) || change.contains("older-token"), change);
    }

    @Test
    @DisplayName("SET-19: a new server name moves the tool matcher; entries pasted earlier with mcp__.* are replaced")
    void serverNameAndLegacyPaste() throws StrictJson.Problem {
        String legacy = """
                {"hooks": {"PreToolUse": [{"matcher": "mcp__.*", "hooks": [{"type": "http",
                  "url": "http://127.0.0.1:51234/agent-debug-recorder/hook",
                  "headers": {"X-Agent-Debug-Recorder-Token": "test-token-not-real"}, "timeout": 2}]}]}}
                """;
        assertEquals(ClaudeHookSettings.State.NEEDS_UPDATE, ClaudeHookSettings.inspect(legacy, WANTED));
        Map<String, Object> after = parse(ClaudeHookSettings.configure(legacy, HookConfig.groups(PORT, TOKEN, "intellij")).newText());
        assertEquals(1, event(after, "PreToolUse").size(), "the old broad group replaced, not kept beside");
        assertEquals(HookConfig.toolMatcher("intellij"), StrictJson.asObject(event(after, "PreToolUse").get(0)).get("matcher"));
    }

    @Test
    @DisplayName("SET-08: remove takes ours out, leaves the rest as before, and a second remove changes nothing")
    void removeIsIdempotent() throws StrictJson.Problem {
        String configured = ClaudeHookSettings.configure(USER_FILE, WANTED).newText();
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.remove(configured);
        assertTrue(plan.writes());
        assertEquals(StrictJson.write(parse(USER_FILE)), plan.newText(), "the same file again, as JSON");
        ClaudeHookSettings.Plan again = ClaudeHookSettings.remove(plan.newText());
        assertFalse(again.writes());
        assertNull(again.problem());
        assertFalse(ClaudeHookSettings.remove(null).writes());
    }

    @Test
    @DisplayName("SET-08: removing from a file that only held ours leaves an empty object, never deletes the file")
    void removeOnlyOurs() {
        String configured = ClaudeHookSettings.configure(null, WANTED).newText();
        assertEquals("{}\n", ClaudeHookSettings.remove(configured).newText());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"hooks\": {\"PreToolUse\": [],}}",
            "{\"a\": 1, \"a\": 2}",
            "[]",
            "\"text\"",
            "{\"hooks\": []}",
            "{\"hooks\": null}",
            "{\"hooks\": {\"PreToolUse\": {\"matcher\": \"x\"}}}"
    })
    @DisplayName("SET-09/10: broken JSON or shapes we can't merge into: INVALID, a reason, nothing written")
    void refusesWhatItCannotMergeSafely(String text) {
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(text, WANTED);
        assertEquals(ClaudeHookSettings.State.INVALID, plan.before());
        assertFalse(plan.writes());
        assertNotNull(plan.problem());
        assertFalse(ClaudeHookSettings.remove(text).writes());
    }

    @Test
    @DisplayName("SET-10: odd entries in events we don't write are left alone")
    void leavesOddEntriesAlone() throws StrictJson.Problem {
        // v0.3-16: Notification and SessionEnd are ours now, so two events the recorder still doesn't write
        String odd = "{\"hooks\": {\"PreCompact\": \"not a list\", \"SubagentStop\": [42, {\"hooks\": \"x\"}]}}";
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(odd, WANTED);
        assertTrue(plan.writes());
        Map<String, Object> hooks = StrictJson.asObject(parse(plan.newText()).get("hooks"));
        assertEquals("not a list", hooks.get("PreCompact"));
        assertEquals("[\n  42,\n  {\n    \"hooks\": \"x\"\n  }\n]\n", StrictJson.write(hooks.get("SubagentStop")));
    }

    @Test
    @DisplayName("SET-04: other products' HTTP hooks are never taken for ours")
    void othersAreNotOurs() {
        assertTrue(ClaudeHookSettings.isOurs(Map.of("type", "http", "url", "http://localhost:9/agent-debug-recorder/hook",
                "headers", Map.of("x-agent-debug-recorder-token", "t"))), "localhost and header case don't matter");
        assertFalse(ClaudeHookSettings.isOurs(Map.of("type", "http", "url", "http://example.com:9/agent-debug-recorder/hook",
                "headers", Map.of("X-Agent-Debug-Recorder-Token", "t"))), "another host");
        assertFalse(ClaudeHookSettings.isOurs(Map.of("type", "http", "url", "http://127.0.0.1:9/other/hook",
                "headers", Map.of("X-Agent-Debug-Recorder-Token", "t"))), "another path");
        assertFalse(ClaudeHookSettings.isOurs(Map.of("type", "http", "url", "http://127.0.0.1:9/agent-debug-recorder/hook")),
                "no token header");
        assertFalse(ClaudeHookSettings.isOurs(Map.of("type", "command", "command", "curl http://127.0.0.1/agent-debug-recorder/hook")));
        assertFalse(ClaudeHookSettings.isOurs("text"));
    }

    /** A file set up by v0.3-15 or earlier: the five events of then, nothing for SessionEnd, StopFailure, Notification. */
    private static String fiveEventSetup() {
        Map<String, Map<String, Object>> old = new java.util.LinkedHashMap<>(WANTED);
        old.keySet().retainAll(List.of("UserPromptSubmit", "PreToolUse", "PostToolUse", "PostToolUseFailure", "Stop"));
        return ClaudeHookSettings.configure(USER_FILE, old).newText();
    }

    @Test
    @DisplayName("SET-24 (v0.3-16): a setup from before the lifecycle hooks needs an update; it adds them once, keeps the rest")
    void upgradeAddsLifecycleHooks() throws StrictJson.Problem {
        String old = fiveEventSetup();
        assertEquals(ClaudeHookSettings.State.NEEDS_UPDATE, ClaudeHookSettings.inspect(old, WANTED));
        ClaudeHookSettings.Plan plan = ClaudeHookSettings.configure(old, WANTED);
        Map<String, Object> after = parse(plan.newText());
        assertEquals(HookConfig.EVENTS.size(), ours(after));
        assertEquals(ClaudeHookSettings.State.CONFIGURED, ClaudeHookSettings.inspect(plan.newText(), WANTED));
        assertFalse(ClaudeHookSettings.configure(plan.newText(), WANTED).writes(), "a second run changes nothing");
        assertEquals(StrictJson.write(parse(USER_FILE).get("permissions")), StrictJson.write(after.get("permissions")));
        assertEquals(1, event(after, "SessionStart").size(), "the user's own SessionStart hook stays as it was");
        assertEquals(1, event(after, "SessionEnd").size());
        assertEquals(HookConfig.NOTIFICATION_MATCHER, StrictJson.asObject(event(after, "Notification").get(0)).get("matcher"));
    }
}
