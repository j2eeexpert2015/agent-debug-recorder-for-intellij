package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * REC-151 (G4, D10, Ayan 7 Dec 15:54): which file an agent's edit changed, so IntelliJ IDEA can see the change before
 * the agent's next call. Claude Code's editing tools write the file on disk, outside IntelliJ; IntelliJ notices such a
 * change only at its next file system refresh, and until then a build compiles the old code and IntelliJ's tools cannot
 * find a new file (trial T4, 7 Dec: a refused test run 6 s after the test file was written; a 1 s build that compiled
 * nothing, so the next test run used the old class). Plain Java: no IntelliJ classes, so it is unit-tested.
 */
public final class EditedFiles {

    /** Claude Code's tools that write a file the agent names in {@code file_path}. */
    static final Set<String> EDIT_TOOLS = Set.of("Edit", "MultiEdit", "Write");

    private EditedFiles() {
    }

    /**
     * The file an agent's finished edit wrote: the {@code file_path} of a {@code PostToolUse} event of one of
     * {@link #EDIT_TOOLS}, when it lies inside one of the open projects; null for anything else (other events, other
     * tools, a failed edit, a file outside the projects).
     */
    public static @Nullable String changed(@NotNull HookEvent event, @NotNull List<String> projectBases) {
        if (!"PostToolUse".equals(event.event()) || event.toolName() == null || !EDIT_TOOLS.contains(event.toolName()))
            return null;
        if (!(event.toolInput().get("file_path") instanceof String path) || path.isBlank()) return null;
        return HookEvents.projectIndex(path, projectBases) < 0 ? null : path;
    }

    /** A cheap first look, before the body is parsed: only these can be an edit to refresh. */
    static boolean mayBeEdit(@NotNull String body) {
        return body.contains("PostToolUse") && (body.contains("\"Edit\"") || body.contains("\"Write\"")
                || body.contains("\"MultiEdit\""));
    }
}
