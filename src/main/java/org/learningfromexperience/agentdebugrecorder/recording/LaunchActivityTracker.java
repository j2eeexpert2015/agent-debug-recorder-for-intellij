package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * What IntelliJ does between a launch request and the debug session (Ayan, 2 Dec 2026: "the user must never be left
 * looking at an apparently frozen recording while IntelliJ builds or the agent waits"). Plain Java, no IntelliJ classes,
 * one thread (the recorder's): the IntelliJ listeners ({@code launch} package) pass only names, ids and times.
 *
 * <p>It turns IntelliJ's events into steps that open when something starts and close when it ends: the launch
 * ("IntelliJ launch: App (Debug)", from scheduled to started or not started), a build ("Build before launch: App") and
 * indexing. Only what IntelliJ reported is said; nothing is estimated, and nothing here controls IntelliJ.
 *
 * <p>Which build belongs to which launch: IntelliJ's Before launch build carries the launch's execution id
 * ({@code ProjectTaskContext.getSessionId()} = {@code ExecutionEnvironment.getExecutionId()}, IntelliJ 2026.2
 * {@code CompileStepBeforeRun}). A match on that id is "Build before launch"; a build with no id but the run
 * configuration's name, when exactly one launch of that name is waiting, is linked by name and says so; anything else is
 * a project build, "observed during a launch" when one is waiting, never attributed to it.
 */
public final class LaunchActivityTracker {

    /** Steps of this tracker carry this technical line; the page finds them by it ("Activity: launch", ...). */
    public static final String ACTIVITY = "Activity: ";
    public static final String SOURCE = "Source: IntelliJ IDEA run and build events, observed by Agent Debug Recorder";
    /** Launches and builds kept at most, so an IDE that never reports an end cannot fill memory. */
    static final int MAX_TRACKED = 20;
    private static final int CAUSE_CHARS = 300;

    /** A step to open (start) or close (record). {@code status}, {@code lines} and {@code start} only for a close. */
    public record Change(boolean open, @NotNull String title, @NotNull StepStatus status, @NotNull List<String> lines,
                         @NotNull Instant start, @NotNull Instant at) {
        public long durationMs() {
            return Math.max(0, Duration.between(start, at).toMillis());
        }
    }

    private static final class Launch {
        final LongSupplier executionId;
        final String config;
        final String executor;
        final Instant scheduled;
        @Nullable Instant starting;
        @Nullable String title;     // when shown as a step
        @Nullable String buildResult;

        Launch(LongSupplier executionId, String config, String executor, Instant scheduled) {
            this.executionId = executionId;
            this.config = config;
            this.executor = executor;
            this.scheduled = scheduled;
        }
    }

    private static final class Build {
        final Instant started;
        final @Nullable Object launch;     // the launch's key, when linked
        final @Nullable String title;      // when shown as a step
        final @Nullable String link;

        Build(Instant started, @Nullable Object launch, @Nullable String title, @Nullable String link) {
            this.started = started;
            this.launch = launch;
            this.title = title;
            this.link = link;
        }
    }

    private final Map<Object, Launch> launches = new LinkedHashMap<>();
    private final Map<Object, Build> builds = new LinkedHashMap<>();
    private @Nullable Instant indexingSince;
    private @Nullable String indexingTitle;

    // ---------------------------------------------------------------- the launch (ExecutionListener)

    /** IntelliJ scheduled a run or debug of {@code config} ({@code processStartScheduled}); the Before launch tasks come next. */
    public @NotNull List<Change> scheduled(@NotNull Object key, @NotNull LongSupplier executionId, @NotNull String config,
                                           @NotNull String executor, @NotNull Instant at, boolean recording) {
        if (launches.containsKey(key)) return List.of();   // reported twice
        Launch launch = new Launch(executionId, config, executor, at);
        trim(launches);
        launches.put(key, launch);
        if (!recording) return List.of();
        launch.title = unique("IntelliJ launch: " + config + " (" + executor + ")");
        return List.of(open(launch.title, at));
    }

    /** The Before launch tasks are done and IntelliJ starts the process ({@code processStarting}). */
    public void starting(@NotNull Object key, @NotNull Instant at) {
        Launch launch = launches.get(key);
        if (launch != null && launch.starting == null) launch.starting = at;
    }

    /** The process is running ({@code processStarted}). */
    public @NotNull List<Change> started(@NotNull Object key, @NotNull Instant at) {
        Launch launch = launches.remove(key);
        if (launch == null || launch.title == null) return List.of();
        List<String> lines = new ArrayList<>();
        lines.add("IntelliJ started it " + secs(launch.scheduled, at) + " after scheduling it.");
        if (launch.starting != null)
            lines.add("Before launch work (from scheduled to starting): " + secs(launch.scheduled, launch.starting) + ".");
        if (launch.buildResult != null) lines.add(launch.buildResult);
        return List.of(close(launch.title, StepStatus.OK, lines, launch.scheduled, at));
    }

    /** IntelliJ did not start it ({@code processNotStarted}): a failed or cancelled Before launch task, an error. */
    public @NotNull List<Change> notStarted(@NotNull Object key, @Nullable String cause, @NotNull Instant at) {
        Launch launch = launches.remove(key);
        if (launch == null || launch.title == null) return List.of();
        List<String> lines = new ArrayList<>();
        lines.add("IntelliJ did not start it (" + secs(launch.scheduled, at) + " after scheduling it).");
        if (cause != null && !cause.isBlank()) lines.add("Reason IntelliJ gave: " + cut(cause.strip()));
        if (launch.buildResult != null) lines.add(launch.buildResult);
        return List.of(close(launch.title, StepStatus.FAILED, lines, launch.scheduled, at));
    }

    // ---------------------------------------------------------------- builds (ProjectTaskListener)

    /**
     * A build started. {@code sessionId}: the context's session id (a launch's execution id for a Before launch build);
     * {@code config}: the context's run configuration name, if any.
     */
    public @NotNull List<Change> buildStarted(@NotNull Object key, @Nullable Object sessionId, @Nullable String config,
                                              @NotNull Instant at, boolean recording) {
        if (builds.containsKey(key)) return List.of();
        Object linked = null;
        String link = null;
        String title;
        Object byId = sessionId instanceof Long id && id != 0 ? launchWithId(id) : null;
        Object byName = byId == null && sessionId == null && config != null ? onlyLaunchNamed(config) : null;
        if (byId != null) {
            linked = byId;
            title = "Build before launch: " + launches.get(byId).config;
            link = "Linked to the launch by IntelliJ's execution id.";
        } else if (byName != null) {
            linked = byName;
            title = "Build before launch: " + config;
            link = "Linked to the launch by the run configuration's name only (no execution id).";
        } else {
            title = launches.isEmpty() ? "Project build" : "Project build observed during a launch";
            link = launches.isEmpty() ? null : "Not linked to the launch: IntelliJ gave no matching execution id.";
        }
        trim(builds);
        String shown = recording ? unique(title) : null;
        builds.put(key, new Build(at, linked, shown, link));
        return shown == null ? List.of() : List.of(open(shown, at));
    }

    /** The build ended: cancelled ({@code aborted}), with errors, or without. IntelliJ gives no counts here. */
    public @NotNull List<Change> buildFinished(@NotNull Object key, boolean aborted, boolean errors, @NotNull Instant at) {
        Build build = builds.remove(key);
        if (build == null) return List.of();
        String result = aborted ? "Build cancelled." : errors ? "Build finished with errors." : "Build finished without errors.";
        StepStatus status = aborted ? StepStatus.INFO : errors ? StepStatus.FAILED : StepStatus.OK;
        Launch launch = build.launch == null ? null : launches.get(build.launch);
        if (launch != null) launch.buildResult = "Its build: " + result.substring(0, 1).toLowerCase(java.util.Locale.ROOT)
                + result.substring(1, result.length() - 1) + " after " + secs(build.started, at) + ".";
        if (build.title == null) return List.of();
        List<String> lines = new ArrayList<>();
        lines.add(result + " Took " + secs(build.started, at) + ".");
        if (build.link != null) lines.add(build.link);
        lines.add("IntelliJ reports no progress or error counts for this build here.");
        return List.of(close(build.title, status, lines, build.started, at));
    }

    // ---------------------------------------------------------------- indexing (DumbService.DUMB_MODE)

    /**
     * IntelliJ started updating its indexes (dumb mode). Shown only while a launch is waiting ({@code launchWaiting}:
     * Claude's launch call is open, or IntelliJ has a launch scheduled), not every time IntelliJ indexes.
     */
    public @NotNull List<Change> indexingStarted(@NotNull Instant at, boolean recording, boolean launchWaiting) {
        if (indexingSince != null) return List.of();
        indexingSince = at;
        if (!recording || !(launchWaiting || !launches.isEmpty())) return List.of();
        indexingTitle = unique("Indexing (IntelliJ updating its indexes)");
        return List.of(open(indexingTitle, at));
    }

    public @NotNull List<Change> indexingFinished(@NotNull Instant at) {
        Instant since = indexingSince;
        String title = indexingTitle;
        indexingSince = null;
        indexingTitle = null;
        if (since == null || title == null) return List.of();
        return List.of(close(title, StepStatus.INFO, List.of("Indexing finished after " + secs(since, at) + "."), since, at));
    }

    // ---------------------------------------------------------------- for the recorder

    /** Whether IntelliJ has a launch scheduled that has not started or failed yet. */
    public boolean launchWaiting() {
        return !launches.isEmpty();
    }

    /**
     * Lines for an agent's launch call that just ended without a session: what IntelliJ was still doing at that moment,
     * as observed ("When this call ended, IntelliJ was still launching App (scheduled 58 s earlier); its build had been
     * running for 56 s."). Empty when nothing was waiting.
     */
    public @NotNull List<String> stillRunningAt(@NotNull Instant at) {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<Object, Launch> e : launches.entrySet()) {
            Launch launch = e.getValue();
            String line = "When this call ended, IntelliJ was still launching " + launch.config + " (scheduled "
                    + secs(launch.scheduled, at) + " earlier)";
            for (Build build : builds.values())
                if (e.getKey().equals(build.launch)) line += "; its build had been running for " + secs(build.started, at);
            lines.add(line + ".");
        }
        if (launches.isEmpty() && !builds.isEmpty()) lines.add("When this call ended, a project build was running.");
        if (indexingSince != null) lines.add("When this call ended, IntelliJ was updating its indexes (for "
                + secs(indexingSince, at) + ").");
        return lines;
    }

    /**
     * The investigation ends: every step still open is closed as still in progress (the tracking goes on, unshown, so
     * later events still find their launch).
     */
    public @NotNull List<Change> closeShown(@NotNull Instant at) {
        List<Change> out = new ArrayList<>();
        String why = "Still in progress when the investigation ended.";
        for (Launch launch : launches.values()) {
            if (launch.title == null) continue;
            out.add(close(launch.title, StepStatus.INFO, List.of(why), launch.scheduled, at));
            launch.title = null;
        }
        for (Map.Entry<Object, Build> e : builds.entrySet()) {
            Build build = e.getValue();
            if (build.title == null) continue;
            out.add(close(build.title, StepStatus.INFO, List.of(why), build.started, at));
            e.setValue(new Build(build.started, build.launch, null, build.link));
        }
        if (indexingTitle != null && indexingSince != null) {
            out.add(close(indexingTitle, StepStatus.INFO, List.of(why), indexingSince, at));
            indexingTitle = null;
        }
        return out;
    }

    /** Forgets everything (tests). */
    public void clear() {
        launches.clear();
        builds.clear();
        indexingSince = null;
        indexingTitle = null;
    }

    /** The "Activity: ..." value of a step of this tracker, from its title: launch, build or indexing. */
    public static @NotNull String activityOf(@NotNull String title) {
        if (title.startsWith("IntelliJ launch")) return "launch";
        if (title.startsWith("Indexing")) return "indexing";
        return "build";
    }

    // ---------------------------------------------------------------- helpers

    private @Nullable Object launchWithId(long id) {
        for (Map.Entry<Object, Launch> e : launches.entrySet())
            if (e.getValue().executionId.getAsLong() == id) return e.getKey();
        return null;
    }

    private @Nullable Object onlyLaunchNamed(String config) {
        Object found = null;
        for (Map.Entry<Object, Launch> e : launches.entrySet()) {
            if (!e.getValue().config.equals(config)) continue;
            if (found != null) return null;   // two launches of that name: no guess
            found = e.getKey();
        }
        return found;
    }

    /** A title no open step has, so a step's end finds its own start ("..." then "... (2)"). */
    private String unique(String title) {
        List<String> open = new ArrayList<>();
        for (Launch l : launches.values()) if (l.title != null) open.add(l.title);
        for (Build b : builds.values()) if (b.title != null) open.add(b.title);
        if (indexingTitle != null) open.add(indexingTitle);
        String candidate = title;
        for (int n = 2; open.contains(candidate); n++) candidate = title + " (" + n + ")";
        return candidate;
    }

    private static <V> void trim(Map<Object, V> map) {
        Iterator<Object> it = map.keySet().iterator();
        while (map.size() >= MAX_TRACKED && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private static Change open(String title, Instant at) {
        return new Change(true, title, StepStatus.INFO, List.of(), at, at);
    }

    private static Change close(String title, StepStatus status, List<String> lines, Instant start, Instant at) {
        return new Change(false, title, status, List.copyOf(lines), start, at);
    }

    static String secs(Instant from, Instant to) {
        long s = Math.max(0, Duration.between(from, to).toSeconds());
        return s < 60 ? s + " s" : s / 60 + " min " + s % 60 + " s";
    }

    private static String cut(String text) {
        String one = text.replaceAll("\\s+", " ");
        return one.length() <= CAUSE_CHARS ? one : one.substring(0, CAUSE_CHARS) + "...";
    }
}
