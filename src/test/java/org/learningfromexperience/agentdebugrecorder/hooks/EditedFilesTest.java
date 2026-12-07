package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-151 (G4): which agent edits are refreshed in IntelliJ IDEA before the hook is answered. */
class EditedFilesTest {

    private static final List<String> BASES = List.of("C:/work/shop");
    private static final String FILE = "C:\\work\\shop\\src\\main\\java\\OrderService.java";

    private static HookEvent event(String name, String tool, String path) {
        return HookEvents.parse("{\"hook_event_name\":\"" + name + "\",\"tool_name\":\"" + tool + "\","
                + "\"tool_input\":{\"file_path\":" + (path == null ? "null" : "\"" + path.replace("\\", "\\\\") + "\"")
                + "}}");
    }

    @Test
    @DisplayName("G4-1: a finished Edit, MultiEdit or Write of a project file is refreshed")
    void editsInsideProject() {
        for (String tool : List.of("Edit", "MultiEdit", "Write"))
            assertEquals(FILE, EditedFiles.changed(event("PostToolUse", tool, FILE), BASES), tool);
    }

    @Test
    @DisplayName("G4-2: other events, other tools, files outside the projects and missing paths are left alone")
    void othersLeftAlone() {
        assertNull(EditedFiles.changed(event("PreToolUse", "Edit", FILE), BASES), "before the edit");
        assertNull(EditedFiles.changed(event("PostToolUseFailure", "Edit", FILE), BASES), "a failed edit");
        assertNull(EditedFiles.changed(event("PostToolUse", "Read", FILE), BASES), "not an edit");
        assertNull(EditedFiles.changed(event("PostToolUse", "mcp__idea__Edit", FILE), BASES), "an MCP tool");
        assertNull(EditedFiles.changed(event("PostToolUse", "Write", "C:\\other\\Notes.md"), BASES), "outside");
        assertNull(EditedFiles.changed(event("PostToolUse", "Write", "C:\\work\\shopping\\A.java"), BASES),
                "a sibling folder whose name starts the same");
        assertNull(EditedFiles.changed(event("PostToolUse", "Write", null), BASES), "no path");
        assertNull(EditedFiles.changed(event("PostToolUse", "Write", FILE), List.of()), "no open project");
    }

    @Test
    @DisplayName("G4-3: the cheap first look lets every edit through and skips most other events")
    void firstLook() {
        assertTrue(EditedFiles.mayBeEdit("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"Write\"}"));
        assertTrue(EditedFiles.mayBeEdit("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"MultiEdit\"}"));
        assertFalse(EditedFiles.mayBeEdit("{\"hook_event_name\":\"PreToolUse\",\"tool_name\":\"Edit\"}"));
        assertFalse(EditedFiles.mayBeEdit("{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"Read\"}"));
    }
}
