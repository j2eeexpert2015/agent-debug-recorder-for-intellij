package org.learningfromexperience.agentdebugrecorder.setup;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.hooks.HookProtocol;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Adds, checks and removes the recorder's hooks in the text of a Claude Code settings file, without touching anything
 * else in it. Pure (text in, text out), so every case is unit-tested without an IDE or a disk.
 *
 * <p><b>Which entries are ours.</b> A hook handler is the recorder's when it is an HTTP hook whose URL points at the
 * loopback address ({@code 127.0.0.1} or {@code localhost}) with the path {@value HookProtocol#PATH}, and whose headers
 * include {@value HookProtocol#TOKEN_HEADER}. Nothing else is ever changed or removed: other hooks, other products'
 * HTTP hooks (another host, another path), permissions and unknown settings stay as they are, in their order. Entries
 * pasted earlier with Copy Agent Recording Hooks (Claude Code) match too, so Set Up replaces them instead of doubling them.
 *
 * <p><b>Configure</b> removes our handlers wherever they are, drops matcher groups and event lists that only held
 * ours, then appends one group per event at the end of that event's list. When the file already holds exactly the
 * wanted groups, nothing changes and nothing is written. <b>Remove</b> takes our handlers out the same way and never
 * deletes the file.
 */
public final class ClaudeHookSettings {

    public enum State {
        /** No recorder hooks in the file (or no file). */
        NOT_CONFIGURED,
        /** Exactly the wanted recorder hooks. */
        CONFIGURED,
        /** Recorder hooks, but not the wanted ones (other port, token or server, or only some events). */
        NEEDS_UPDATE,
        /** The file can't be read as a Claude Code settings object; nothing will be written. */
        INVALID
    }

    /**
     * What an operation would do.
     *
     * @param before  the file's state before the operation
     * @param newText the text to write, or null when the file stays as it is
     * @param changes what changes, in plain words, without the token
     * @param problem why nothing can be done (with {@link State#INVALID}), or null
     */
    public record Plan(@NotNull State before, @Nullable String newText, @NotNull List<String> changes,
                       @Nullable String problem) {
        public boolean writes() {
            return newText != null;
        }
    }

    private ClaudeHookSettings() {
    }

    /** The state of the file's text ({@code null} when the file doesn't exist) against the wanted groups. */
    public static @NotNull State inspect(@Nullable String text, @NotNull Map<String, Map<String, Object>> wanted) {
        Plan plan = configure(text, wanted);
        return plan.before();
    }

    /** Adds the wanted groups (event name to group, as {@code HookConfig.groups} builds them). */
    public static @NotNull Plan configure(@Nullable String text, @NotNull Map<String, Map<String, Object>> wanted) {
        Parsed parsed;
        try {
            parsed = parse(text, wanted.keySet());
        } catch (StrictJson.Problem problem) {
            return invalid(problem.getMessage());
        }
        if (parsed.hooks != null && exactlyConfigured(parsed.hooks, wanted)) {
            return new Plan(State.CONFIGURED, null, List.of("Already set up: nothing to change."), null);
        }
        Map<String, Object> root = parsed.root;
        int removed = parsed.hooks == null ? 0 : removeOurs(parsed.hooks);
        Map<String, Object> hooks = parsed.hooks;
        if (hooks == null) {
            hooks = new LinkedHashMap<>();
            root.put("hooks", hooks);
        }
        List<String> changes = new ArrayList<>();
        if (text == null) changes.add("Create the file.");
        if (removed > 0) changes.add("Replace " + removed + " earlier Agent Debug Recorder hook"
                + (removed == 1 ? "" : "s") + ".");
        for (Map.Entry<String, Map<String, Object>> entry : wanted.entrySet()) {
            List<Object> list = StrictJson.asArray(hooks.get(entry.getKey()));
            if (list == null) {
                list = new ArrayList<>();
                hooks.put(entry.getKey(), list);
            }
            Map<String, Object> group = deepCopy(entry.getValue());
            list.add(group);
            Object matcher = group.get("matcher");
            // fix3c (course-run finding 11): Notification's matcher names notification types, not tools
            changes.add("Add a hook for " + entry.getKey() + (matcher instanceof String m
                    ? ("Notification".equals(entry.getKey()) ? " (for " : " (tools matching ") + m + ")" : "") + ".");
        }
        changes.add("Everything else in the file stays as it is.");
        return new Plan(removed > 0 ? State.NEEDS_UPDATE : State.NOT_CONFIGURED, StrictJson.write(root),
                List.copyOf(changes), null);
    }

    /** Removes every recorder hook; the file itself is never deleted. */
    public static @NotNull Plan remove(@Nullable String text) {
        if (text == null) return new Plan(State.NOT_CONFIGURED, null, List.of("There is no settings file: nothing to remove."), null);
        Parsed parsed;
        try {
            parsed = parse(text, List.of());
        } catch (StrictJson.Problem problem) {
            return invalid(problem.getMessage());
        }
        if (parsed.hooks == null || countOurs(parsed.hooks) == 0)
            return new Plan(State.NOT_CONFIGURED, null, List.of("No Agent Debug Recorder hooks: nothing to remove."), null);
        int removed = removeOurs(parsed.hooks);
        // A "hooks" object left empty only by removing ours goes too, so the file looks as before setup.
        if (parsed.hooks.isEmpty()) parsed.root.remove("hooks");
        List<String> changes = List.of("Remove " + removed + " Agent Debug Recorder hook" + (removed == 1 ? "" : "s") + ".",
                "Everything else in the file stays as it is.");
        return new Plan(State.NEEDS_UPDATE, StrictJson.write(parsed.root), changes, null);
    }

    /** Whether a hook handler is the recorder's (see the class comment). */
    static boolean isOurs(@Nullable Object handler) {
        Map<String, Object> h = StrictJson.asObject(handler);
        if (h == null || !"http".equals(h.get("type")) || !(h.get("url") instanceof String url)) return false;
        try {
            URI uri = new URI(url);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            if (!"http".equalsIgnoreCase(uri.getScheme())) return false;
            if (!host.equals(HookProtocol.HOST) && !host.equals("localhost")) return false;
            if (!HookProtocol.PATH.equals(uri.getPath())) return false;
        } catch (URISyntaxException e) {
            return false;
        }
        Map<String, Object> headers = StrictJson.asObject(h.get("headers"));
        if (headers == null) return false;
        for (String name : headers.keySet()) {
            if (name.equalsIgnoreCase(HookProtocol.TOKEN_HEADER)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- internals

    private record Parsed(Map<String, Object> root, @Nullable Map<String, Object> hooks) {
    }

    /**
     * The file as an object, with its {@code hooks} object (null when absent). Shapes the operation relies on are
     * checked: the top level must be an object, {@code hooks} an object, and the lists of the events we write lists.
     */
    private static Parsed parse(@Nullable String text, Iterable<String> eventsWeWrite) throws StrictJson.Problem {
        if (text == null || text.isBlank()) return new Parsed(new LinkedHashMap<>(), null);
        Object value = StrictJson.parse(text);
        Map<String, Object> root = StrictJson.asObject(value);
        if (root == null) throw new StrictJson.Problem("The top level of the file is not a JSON object");
        if (!root.containsKey("hooks")) return new Parsed(root, null);
        Map<String, Object> hooks = StrictJson.asObject(root.get("hooks"));
        if (hooks == null) throw new StrictJson.Problem("\"hooks\" is not a JSON object");
        for (String event : eventsWeWrite) {
            if (hooks.containsKey(event) && StrictJson.asArray(hooks.get(event)) == null)
                throw new StrictJson.Problem("\"hooks\" > \"" + event + "\" is not a list");
        }
        return new Parsed(root, hooks);
    }

    private static Plan invalid(String problem) {
        return new Plan(State.INVALID, null, List.of(), problem);
    }

    /**
     * True when every wanted event holds exactly one handler of ours, alone in a group equal to the wanted group, and
     * no other event holds one of ours.
     */
    private static boolean exactlyConfigured(Map<String, Object> hooks, Map<String, Map<String, Object>> wanted) {
        for (Map.Entry<String, Object> event : hooks.entrySet()) {
            List<Object> groups = StrictJson.asArray(event.getValue());
            if (groups == null) continue;
            Map<String, Object> wantedGroup = wanted.get(event.getKey());
            int ours = 0;
            boolean matches = false;
            for (Object g : groups) {
                Map<String, Object> group = StrictJson.asObject(g);
                List<Object> handlers = group == null ? null : StrictJson.asArray(group.get("hooks"));
                if (handlers == null) continue;
                for (Object handler : handlers) {
                    if (!isOurs(handler)) continue;
                    ours++;
                    if (wantedGroup != null && handlers.size() == 1 && same(group, wantedGroup)) matches = true;
                }
            }
            if (wantedGroup == null ? ours > 0 : ours != 1 || !matches) return false;
        }
        for (String event : wanted.keySet()) {
            if (StrictJson.asArray(hooks.get(event)) == null) return false;
        }
        return true;
    }

    /** Takes out every handler of ours; drops groups and event lists that held only ours. Returns how many. */
    private static int removeOurs(Map<String, Object> hooks) {
        int removed = 0;
        Iterator<Map.Entry<String, Object>> events = hooks.entrySet().iterator();
        while (events.hasNext()) {
            List<Object> groups = StrictJson.asArray(events.next().getValue());
            if (groups == null || groups.isEmpty()) continue;
            boolean touchedList = false;
            Iterator<Object> groupIt = groups.iterator();
            while (groupIt.hasNext()) {
                Map<String, Object> group = StrictJson.asObject(groupIt.next());
                List<Object> handlers = group == null ? null : StrictJson.asArray(group.get("hooks"));
                if (handlers == null || handlers.isEmpty()) continue;
                int before = handlers.size();
                handlers.removeIf(ClaudeHookSettings::isOurs);
                int gone = before - handlers.size();
                if (gone == 0) continue;
                removed += gone;
                touchedList = true;
                if (handlers.isEmpty()) groupIt.remove();
            }
            if (touchedList && groups.isEmpty()) events.remove();
        }
        return removed;
    }

    private static int countOurs(Map<String, Object> hooks) {
        int count = 0;
        for (Object value : hooks.values()) {
            List<Object> groups = StrictJson.asArray(value);
            if (groups == null) continue;
            for (Object g : groups) {
                Map<String, Object> group = StrictJson.asObject(g);
                List<Object> handlers = group == null ? null : StrictJson.asArray(group.get("hooks"));
                if (handlers == null) continue;
                for (Object handler : handlers) if (isOurs(handler)) count++;
            }
        }
        return count;
    }

    /** Equal as JSON, key order included (both sides are written by us or unchanged since). */
    private static boolean same(Object a, Object b) {
        return StrictJson.write(a).equals(StrictJson.write(b));
    }

    @SuppressWarnings("unchecked")
    private static <T> T deepCopy(T value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) copy.put(String.valueOf(e.getKey()), deepCopy(e.getValue()));
            return (T) copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) copy.add(deepCopy(item));
            return (T) copy;
        }
        return value;
    }
}
