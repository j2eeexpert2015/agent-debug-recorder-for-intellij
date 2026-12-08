package org.learningfromexperience.agentdebugrecorder.changes;

import com.intellij.diff.comparison.ComparisonManager;
import com.intellij.diff.comparison.ComparisonPolicy;
import com.intellij.diff.comparison.DiffTooBigException;
import com.intellij.diff.fragments.LineFragment;
import com.intellij.history.ByteContent;
import com.intellij.history.Label;
import com.intellij.history.LocalHistory;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationInfo;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.DumbProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent;
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * TEMPORARY SPIKE for the "Code changes" feature (docs: claude.ai Project, {@code claude/recorder-future-plans.md},
 * plan 2). Off by default; turned on with the Registry key {@link #KEY}. Removed or replaced before the branch is merged.
 *
 * <p>Answers three questions on a real machine, before any design is built on them:
 * <ol>
 *   <li>Does a Local History label put at the start of a recording give a file's content <i>as it was then</i>
 *       ({@link Label#getByteContent(String)}), also when the agent (Claude) changed the file directly on disk, and for
 *       new, deleted and renamed files?</li>
 *   <li>Does IntelliJ's file watcher report those changes by itself (VFS events from refresh), and how late?</li>
 *   <li>Does a line diff ({@link ComparisonManager#compareLines}) of before and after give the expected +/- counts?</li>
 * </ol>
 *
 * <p>At each answer of the agent the result is written to {@code debug-reports/probe/code-changes-<recording>.txt}.
 * Nothing is shown in the live view or the report; nothing in the project is changed except Local History's own label.
 */
public final class CodeChangeProbe {

    private static final Logger LOG = Logger.getInstance(CodeChangeProbe.class);

    /** Registry key: run the spike (off by default). */
    public static final String KEY = "agent.debug.recorder.probe.code.changes";
    /** Folders that are never project source; shown in the probe output as "skipped (path)". */
    private static final List<String> SKIPPED_FOLDERS = List.of("/.git/", "/.idea/", "/debug-reports/", "/target/",
            "/build/", "/out/", "/.gradle/", "/.intellijPlatform/", "/node_modules/");
    private static final int SAMPLE_LINES = 30;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /** One VFS event as heard: kept cheap, because the listener runs inside IntelliJ's write action. */
    private record Heard(Instant at, String kind, String path, @Nullable String oldPath, boolean fromRefresh) {
    }

    private final Project project;
    private final ConcurrentLinkedQueue<Heard> heard = new ConcurrentLinkedQueue<>();
    private volatile boolean active;
    private @Nullable Label label;
    private @Nullable String labelError;
    private @Nullable String recording;
    private @Nullable Instant startedAt;

    public CodeChangeProbe(@NotNull Project project, @NotNull Disposable parent) {
        this.project = project;
        project.getMessageBus().connect(parent).subscribe(VirtualFileManager.VFS_CHANGES, new BulkFileListener() {
            @Override
            public void after(@NotNull List<? extends @NotNull VFileEvent> events) {
                if (!active) return;
                Instant now = Instant.now();
                for (VFileEvent event : events) {
                    try {
                        hear(event, now);
                    } catch (RuntimeException e) {
                        LOG.warn("Agent Debug Recorder probe: could not note a file event", e);
                    }
                }
            }
        });
    }

    public static boolean enabled() {
        return Registry.is(KEY, false);
    }

    /** At the start of a recording: the Local History label, and listening from now on. Recorder thread. */
    public void start(@NotNull String recordingId) {
        heard.clear();
        recording = recordingId;
        startedAt = Instant.now();
        label = null;
        labelError = null;
        try {
            label = LocalHistory.getInstance().putSystemLabel(project, "Agent Debug Recorder: " + recordingId);
        } catch (RuntimeException e) {
            labelError = e.toString();
            LOG.warn("Agent Debug Recorder probe: could not put the Local History label", e);
        }
        active = true;
    }

    /** At the end of a recording. */
    public void stop() {
        active = false;
    }

    public boolean active() {
        return active;
    }

    private void hear(VFileEvent event, Instant now) {
        String base = project.getBasePath();
        if (base == null) return;
        String kind;
        String path = event.getPath();
        String oldPath = null;
        if (event instanceof VFileContentChangeEvent) kind = "changed";
        else if (event instanceof VFileCreateEvent) kind = "created";
        else if (event instanceof VFileDeleteEvent) kind = "deleted";
        else if (event instanceof VFileCopyEvent) kind = "copied";
        else if (event instanceof VFileMoveEvent move) {
            kind = "moved";
            oldPath = move.getOldPath();
            path = move.getNewPath();
        } else if (event instanceof VFilePropertyChangeEvent property && property.isRename()) {
            kind = "renamed";
            oldPath = property.getOldPath();
            path = property.getNewPath();
        } else return;
        if (!under(base, path) && (oldPath == null || !under(base, oldPath))) return;
        heard.add(new Heard(now, kind, path, oldPath, event.isFromRefresh()));
    }

    private static boolean under(String base, String path) {
        return path.equals(base) || path.startsWith(base + "/");
    }

    /**
     * Writes what the probe found so far. Recorder thread (a background thread, as {@link Label#getByteContent} needs).
     * Never throws: anything that fails goes into the file as text.
     */
    public void write(@NotNull Path reportFolder) {
        if (!active || recording == null) return;
        List<String> out = new ArrayList<>();
        Instant written = Instant.now();
        out.add("Agent Debug Recorder - code changes probe (temporary spike)");
        out.add("Recording: " + recording);
        out.add("Started:   " + stamp(startedAt) + "   written: " + stamp(written));
        out.add("IntelliJ:  " + ApplicationInfo.getInstance().getFullVersion()
                + "  build " + ApplicationInfo.getInstance().getBuild().asString());
        LocalHistory history = LocalHistory.getInstance();
        out.add("Local History enabled: " + history.isEnabled());
        out.add("Label: " + (label == null ? "none (" + labelError + ")"
                : label == Label.NULL_INSTANCE ? "NULL_INSTANCE (Local History unavailable)" : "id " + label.getId()));
        out.add("");

        // 1. What IntelliJ's file watcher reported by itself.
        Map<String, List<Heard>> byPath = group(List.copyOf(heard));
        out.add("== 1. Heard by itself (before any forced refresh): " + byPath.size() + " path(s)");
        for (Map.Entry<String, List<Heard>> entry : byPath.entrySet()) out.add("  " + entry.getKey() + "  " + describe(entry.getValue()));

        // 2. A forced refresh of the project folder: anything new here was missed (or not yet seen) by the watcher.
        String base = project.getBasePath();
        Set<String> before = new TreeSet<>(byPath.keySet());
        long refreshMs = -1;
        String refreshError = null;
        if (base != null) {
            VirtualFile root = LocalFileSystem.getInstance().findFileByPath(base);
            if (root != null) {
                long t0 = System.nanoTime();
                try {
                    VfsUtil.markDirtyAndRefresh(false, true, true, root);
                } catch (RuntimeException e) {
                    refreshError = e.toString();
                }
                refreshMs = (System.nanoTime() - t0) / 1_000_000;
            }
        }
        byPath = group(List.copyOf(heard));
        out.add("");
        out.add("== 2. Forced refresh of the project folder: " + refreshMs + " ms" + (refreshError == null ? "" : ", error " + refreshError));
        int missed = 0;
        for (Map.Entry<String, List<Heard>> entry : byPath.entrySet()) {
            if (before.contains(entry.getKey())) continue;
            missed++;
            out.add("  only after the refresh: " + entry.getKey() + "  " + describe(entry.getValue()));
        }
        if (missed == 0) out.add("  nothing new: the watcher had reported every change by itself");

        // 3. Before (label) vs after (disk) per path.
        out.add("");
        out.add("== 3. Before (Local History at the label) vs after (file on disk now)");
        for (Map.Entry<String, List<Heard>> entry : byPath.entrySet()) {
            String path = entry.getKey();
            out.add("");
            out.add("-- " + path);
            out.add("   events: " + describe(entry.getValue()));
            String skipped = skippedFolder(path);
            if (skipped != null) {
                out.add("   skipped folder " + skipped + " (not compared)");
                continue;
            }
            try {
                compare(path, entry.getValue(), out);
            } catch (ProcessCanceledException e) {
                out.add("   cancelled (" + e.getClass().getSimpleName() + ")");
            } catch (Throwable e) {
                out.add("   ERROR " + e);
                LOG.warn("Agent Debug Recorder probe: compare failed for " + path, e);
            }
        }

        try {
            Path folder = Files.createDirectories(reportFolder.resolve("probe"));
            Files.write(folder.resolve("code-changes-" + recording + ".txt"), out, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Agent Debug Recorder probe: could not write the probe file", e);
        }
    }

    private void compare(String path, List<Heard> events, List<String> out) {
        VirtualFile file = LocalFileSystem.getInstance().findFileByPath(path);
        Boolean inContent = file == null ? null : ReadAction.compute(() -> {
            ProjectFileIndex index = ProjectFileIndex.getInstance(project);
            return index.isInContent(file) && !index.isExcluded(file);
        });
        Boolean tracked = file == null ? null : LocalHistory.getInstance().isUnderControl(file);
        out.add("   in project content (not excluded): " + (inContent == null ? "n/a (file gone)" : inContent)
                + "   Local History tracks it: " + (tracked == null ? "n/a (file gone)" : tracked));

        // A renamed or moved file: its content before is under its old path.
        String oldPath = null;
        for (Heard h : events) if (h.oldPath() != null) oldPath = h.oldPath();
        String beforePath = oldPath != null ? oldPath : path;
        byte[] beforeBytes = null;
        String beforeNote;
        if (label == null || label == Label.NULL_INSTANCE) {
            beforeNote = "no label";
        } else {
            ByteContent content = label.getByteContent(beforePath);
            if (content == null) beforeNote = "null (not known to Local History at the label: a new file?)";
            else if (content.isDirectory()) beforeNote = "a directory";
            else if (content.getBytes() == null) beforeNote = "no bytes (file did not exist at the label?)";
            else {
                beforeBytes = content.getBytes();
                beforeNote = beforeBytes.length + " bytes" + (oldPath != null ? " (from old path " + oldPath + ")" : "");
            }
        }
        byte[] afterBytes = null;
        String afterNote;
        Path onDisk = Path.of(path);
        try {
            if (Files.isRegularFile(onDisk)) {
                afterBytes = Files.readAllBytes(onDisk);
                long modified = Files.getLastModifiedTime(onDisk).toMillis();
                long firstHeard = events.get(0).at().toEpochMilli();
                afterNote = afterBytes.length + " bytes, modified " + stamp(Instant.ofEpochMilli(modified))
                        + ", first heard " + (firstHeard - modified) + " ms after the file's time";
            } else afterNote = Files.exists(onDisk) ? "not a regular file" : "gone (deleted)";
        } catch (IOException e) {
            afterNote = "unreadable: " + e;
        }
        out.add("   before: " + beforeNote);
        out.add("   after:  " + afterNote);
        if (beforeBytes == null && afterBytes == null) return;
        String beforeText = beforeBytes == null ? "" : new String(beforeBytes, StandardCharsets.UTF_8);
        String afterText = afterBytes == null ? "" : new String(afterBytes, StandardCharsets.UTF_8);
        if (beforeText.equals(afterText)) {
            out.add("   identical: no net change");
            return;
        }
        List<LineFragment> fragments;
        try {
            fragments = ComparisonManager.getInstance()
                    .compareLines(beforeText, afterText, ComparisonPolicy.DEFAULT, DumbProgressIndicator.INSTANCE);
        } catch (DiffTooBigException e) {
            out.add("   diff: too big to compare (IntelliJ's DiffTooBigException)");
            return;
        }
        int added = 0;
        int removed = 0;
        for (LineFragment f : fragments) {
            removed += f.getEndLine1() - f.getStartLine1();
            added += f.getEndLine2() - f.getStartLine2();
        }
        out.add("   diff: +" + added + " -" + removed + " in " + fragments.size() + " block(s)");
        String[] left = beforeText.split("\n", -1);
        String[] right = afterText.split("\n", -1);
        int shown = 0;
        for (LineFragment f : fragments) {
            out.add("   @@ before lines " + (f.getStartLine1() + 1) + "-" + f.getEndLine1()
                    + ", after lines " + (f.getStartLine2() + 1) + "-" + f.getEndLine2());
            for (int i = f.getStartLine1(); i < f.getEndLine1() && i < left.length && shown < SAMPLE_LINES; i++, shown++)
                out.add("   - " + left[i].stripTrailing());
            for (int i = f.getStartLine2(); i < f.getEndLine2() && i < right.length && shown < SAMPLE_LINES; i++, shown++)
                out.add("   + " + right[i].stripTrailing());
            if (shown >= SAMPLE_LINES) {
                out.add("   ... (sample cut at " + SAMPLE_LINES + " lines)");
                break;
            }
        }
    }

    private static @Nullable String skippedFolder(String path) {
        for (String folder : SKIPPED_FOLDERS) if (path.contains(folder)) return folder;
        return null;
    }

    private Map<String, List<Heard>> group(List<Heard> all) {
        Map<String, List<Heard>> byPath = new LinkedHashMap<>();
        for (Heard h : all) byPath.computeIfAbsent(h.path(), p -> new ArrayList<>()).add(h);
        return byPath;
    }

    private String describe(List<Heard> events) {
        List<String> parts = new ArrayList<>();
        for (Heard h : events) {
            long offset = startedAt == null ? 0 : h.at().toEpochMilli() - startedAt.toEpochMilli();
            parts.add(h.kind() + (h.oldPath() != null ? " from " + h.oldPath() : "") + " @" + offset / 1000.0 + "s"
                    + (h.fromRefresh() ? " (refresh)" : " (IDE)"));
        }
        return String.join(", ", parts);
    }

    private static String stamp(@Nullable Instant at) {
        return at == null ? "-" : STAMP.format(LocalDateTime.ofInstant(at, ZoneId.systemDefault()));
    }
}
