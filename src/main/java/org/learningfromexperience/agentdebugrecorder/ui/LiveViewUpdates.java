package org.learningfromexperience.agentdebugrecorder.ui;

import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.util.concurrency.AppExecutorUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.activity.ActivityApp;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The live view's update script, built once per change on a background thread and shared by every open view (the
 * tool window, the editor tab, the separate window). Before, each view built the whole recording as text on IntelliJ's
 * UI thread, every second when something changed and every 5 s anyway (REC-120, Ayan, 5 Dec 17:11).
 *
 * <p>Safe off the UI thread: {@link ActivityStore#current()} is synchronized and returns an immutable snapshot, and the
 * recorder's report path is volatile.
 */
@Service(Service.Level.PROJECT)
public final class LiveViewUpdates {

    private static final Logger LOG = Logger.getInstance(LiveViewUpdates.class);
    /** While a recording is open, the script is built again after this long even without a change: catches what the
     * store's revision doesn't count (the report written at the agent's answer). Was each view's 5 s refresh. */
    static final long REBUILD_MS = 5_000;

    /** One built script, with what it was built from. */
    record Built(long revision, @Nullable Path report, long builtAt, @NotNull String script) {
    }

    private final Project project;
    private final AtomicBoolean building = new AtomicBoolean();
    private volatile @Nullable Built latest;
    /**
     * REC-232: the investigation emptied with the page's Clear, for every view of the project and the status line;
     * null when none, or after Show the last one again. Not kept over a restart (the recording isn't either).
     */
    private volatile @Nullable String clearedId;

    public LiveViewUpdates(@NotNull Project project) {
        this.project = project;
    }

    public static @NotNull LiveViewUpdates getInstance(@NotNull Project project) {
        return project.getService(LiveViewUpdates.class);
    }

    /** REC-232: the investigation cleared in the live view, or null. Any thread. */
    @Nullable String clearedId() {
        return clearedId;
    }

    /** REC-232: Clear (an id) or Show the last one again (null). Any thread. */
    void cleared(@Nullable String id) {
        clearedId = id;
    }

    /** The newest script built, or null before the first one. Any thread. */
    @Nullable Built latest() {
        return latest;
    }

    /**
     * Starts a build on a background thread when the recording changed since the last one, or when a recording is open
     * and the last build is older than {@link #REBUILD_MS}. Never more than one build at a time. Any thread.
     */
    void requestIfStale() {
        if (project.isDisposed()) return;
        RecorderService recorder = RecorderService.getInstance(project);
        ActivityStore store = recorder.store();
        Built last = latest;
        if (!stale(last, store.revision(), recorder.currentReport(), open(store.current()), System.currentTimeMillis())) return;
        if (!building.compareAndSet(false, true)) return;
        AppExecutorUtil.getAppExecutorService().execute(() -> {
            try {
                if (!project.isDisposed()) latest = build(recorder, store);
            }
            catch (RuntimeException e) {
                LOG.warn("Live view update could not be built", e);
            }
            finally {
                building.set(false);
            }
        });
    }

    /** Builds the script now, on the calling thread (a view's first page). */
    @NotNull String buildNow() {
        RecorderService recorder = RecorderService.getInstance(project);
        Built built = build(recorder, recorder.store());
        latest = built;
        return built.script();
    }

    private static Built build(RecorderService recorder, ActivityStore store) {
        long revision = store.revision();   // read first: a change during the build makes the next check rebuild
        Path report = recorder.currentReport();
        ActivityStore.Investigation inv = ActivityPanel.withReport(store.current(), reportOf(store.current(), report));
        String script = ActivityApp.update(inv, store.droppedEvents(), ZoneId.systemDefault());
        return new Built(revision, report, System.currentTimeMillis(), script);
    }

    private static @Nullable Path reportOf(@Nullable ActivityStore.Investigation inv, @Nullable Path current) {
        if (inv != null && inv.reportFile() != null) return Path.of(inv.reportFile());
        return inv == null ? null : current;
    }

    private static boolean open(@Nullable ActivityStore.Investigation inv) {
        return inv != null && !inv.finished();
    }

    /** A new build is due: nothing built yet, the recording or its report changed, or an open recording's build is old. */
    static boolean stale(@Nullable Built last, long revision, @Nullable Path report, boolean recordingOpen, long now) {
        if (last == null) return true;
        if (last.revision() != revision || !Objects.equals(last.report(), report)) return true;
        return recordingOpen && now - last.builtAt() >= REBUILD_MS;
    }
}
