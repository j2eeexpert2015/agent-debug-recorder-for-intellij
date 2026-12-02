package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;
import org.learningfromexperience.agentdebugrecorder.recording.LaunchActivityTracker.Change;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * IntelliJ's launch pipeline as steps (v0.3-31, Ayan 2 Dec 09:51), with fixed times: no clock, no IntelliJ. The events
 * come in the order IntelliJ 2026.2 sends them (ExecutionManagerImpl: scheduled, Before launch build, starting, started
 * or not started), and also late, twice, out of order, or for builds that belong to no launch.
 */
class LaunchActivityTrackerTest {

    private static final Instant T0 = Instant.parse("2026-12-02T10:00:00Z");

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static Change only(List<Change> changes) {
        assertEquals(1, changes.size(), changes.toString());
        return changes.get(0);
    }

    @Test
    @DisplayName("U-38: launch with its Before launch build, linked by execution id: steps open and close with measured times")
    void launchWithBuild() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object(), ctx = new Object();
        Change open = only(t.scheduled(env, () -> 7L, "App", "Debug", at(0), true));
        assertTrue(open.open());
        assertEquals("IntelliJ launch: App (Debug)", open.title());
        Change build = only(t.buildStarted(ctx, 7L, "App", at(1), true));
        assertEquals("Build before launch: App", build.title());
        Change built = only(t.buildFinished(ctx, false, false, at(219)));
        assertEquals(StepStatus.OK, built.status());
        assertEquals("Build before launch: App", built.title(), "the end finds its start by title");
        assertEquals(List.of("Build finished without errors. Took 3 min 38 s.", "Linked to the launch by IntelliJ's execution id.",
                "IntelliJ reports no progress or error counts for this build here."), built.lines());
        assertEquals(218_000, built.durationMs());
        t.starting(env, at(220));
        Change started = only(t.started(env, at(223)));
        assertEquals(StepStatus.OK, started.status());
        assertEquals(List.of("IntelliJ started it 3 min 43 s after scheduling it.",
                "Before launch work (from scheduled to starting): 3 min 40 s.",
                "Its build: build finished without errors after 3 min 38 s."), started.lines());
        assertTrue(t.stillRunningAt(at(224)).isEmpty());
    }

    @Test
    @DisplayName("U-39: a failed build and IntelliJ not starting the launch: both shown as failed, with IntelliJ's reason")
    void failedBuildNotStarted() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object(), ctx = new Object();
        t.scheduled(env, () -> 3L, "App", "Debug", at(0), true);
        t.buildStarted(ctx, 3L, "App", at(1), true);
        Change built = only(t.buildFinished(ctx, false, true, at(20)));
        assertEquals(StepStatus.FAILED, built.status());
        assertEquals("Build finished with errors. Took 19 s.", built.lines().get(0));
        Change failed = only(t.notStarted(env, "Compilation  failed\n see the Build window", at(21)));
        assertEquals(StepStatus.FAILED, failed.status());
        assertEquals(List.of("IntelliJ did not start it (21 s after scheduling it).",
                "Reason IntelliJ gave: Compilation failed see the Build window",
                "Its build: build finished with errors after 19 s."), failed.lines());
    }

    @Test
    @DisplayName("U-40: a cancelled build is INFO, not a failure")
    void cancelledBuild() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object(), ctx = new Object();
        t.scheduled(env, () -> 3L, "App", "Debug", at(0), true);
        t.buildStarted(ctx, 3L, null, at(1), true);
        Change built = only(t.buildFinished(ctx, true, false, at(5)));
        assertEquals(StepStatus.INFO, built.status());
        assertEquals("Build cancelled. Took 4 s.", built.lines().get(0));
    }

    @Test
    @DisplayName("U-41: what IntelliJ was still doing when Claude's launch call ended (timeout, then the late launch)")
    void stillRunningWhenTheCallEnded() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object(), ctx = new Object();
        t.scheduled(env, () -> 9L, "App", "Debug", at(0), true);
        t.buildStarted(ctx, 9L, "App", at(2), true);
        t.indexingStarted(at(10), true, true);
        assertEquals(List.of("When this call ended, IntelliJ was still launching App (scheduled 1 min 2 s earlier); its build had been running for 1 min 0 s.",
                "When this call ended, IntelliJ was updating its indexes (for 52 s)."), t.stillRunningAt(at(62)));
        t.indexingFinished(at(70));
        t.buildFinished(ctx, false, false, at(280));
        assertEquals("IntelliJ started it 4 min 45 s after scheduling it.", only(t.started(env, at(285))).lines().get(0));
    }

    @Test
    @DisplayName("U-42: builds that are not a launch's: a project build, or 'observed during a launch' without an id, never attributed")
    void unrelatedBuilds() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        assertEquals("Project build", only(t.buildStarted(new Object(), null, null, at(0), true)).title());
        Object env = new Object();
        t.scheduled(env, () -> 5L, "App", "Debug", at(1), true);
        Object other = new Object();
        assertEquals("Project build observed during a launch", only(t.buildStarted(other, 99L, "Other", at(2), true)).title());
        Change end = only(t.buildFinished(other, false, false, at(4)));
        assertTrue(end.lines().contains("Not linked to the launch: IntelliJ gave no matching execution id."));
        assertEquals(List.of("IntelliJ started it 9 s after scheduling it."), only(t.started(env, at(10))).lines(),
                "the unrelated build is not the launch's build");
    }

    @Test
    @DisplayName("U-43: linked by name only when one launch of that name waits; two of the same name: no guess, separate titles")
    void byNameAndConcurrentLaunches() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object a = new Object(), b = new Object();
        t.scheduled(a, () -> 1L, "App", "Debug", at(0), true);
        Object ctx = new Object();
        Change byName = only(t.buildStarted(ctx, null, "App", at(1), true));
        assertEquals("Build before launch: App", byName.title());
        assertTrue(only(t.buildFinished(ctx, false, false, at(2))).lines()
                .contains("Linked to the launch by the run configuration's name only (no execution id)."));
        assertEquals("IntelliJ launch: App (Debug) (2)", only(t.scheduled(b, () -> 2L, "App", "Debug", at(3), true)).title(),
                "a second open launch of the same name gets its own title");
        assertEquals("Project build observed during a launch", only(t.buildStarted(new Object(), null, "App", at(4), true)).title(),
                "two launches named App: a build without an id is linked to neither");
        Object ctxB = new Object();
        assertEquals("Build before launch: App", only(t.buildStarted(ctxB, 2L, "App", at(5), true)).title(), "by id it is b's");
        assertEquals("IntelliJ launch: App (Debug) (2)", only(t.started(b, at(9))).title());
        assertEquals("IntelliJ launch: App (Debug)", only(t.started(a, at(10))).title());
    }

    @Test
    @DisplayName("U-44: missing, repeated and out-of-order events: nothing invented, nothing doubled")
    void missingDuplicateOutOfOrder() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object();
        assertTrue(t.started(env, at(0)).isEmpty(), "started without scheduled");
        assertTrue(t.notStarted(env, "x", at(0)).isEmpty());
        assertTrue(t.buildFinished(new Object(), false, false, at(0)).isEmpty(), "finished without started");
        assertTrue(t.indexingFinished(at(0)).isEmpty());
        assertEquals(1, t.scheduled(env, () -> 1L, "App", "Debug", at(1), true).size());
        assertTrue(t.scheduled(env, () -> 1L, "App", "Debug", at(2), true).isEmpty(), "reported twice");
        assertEquals(1, t.started(env, at(3)).size());
        assertTrue(t.started(env, at(4)).isEmpty(), "started twice");
    }

    @Test
    @DisplayName("U-45: nothing shown while no investigation is open; indexing only while a launch waits; open steps closed at the end")
    void recordingGateAndEnd() {
        LaunchActivityTracker t = new LaunchActivityTracker();
        Object env = new Object();
        assertTrue(t.scheduled(env, () -> 1L, "App", "Debug", at(0), false).isEmpty());
        assertTrue(t.started(env, at(1)).isEmpty(), "never shown, so never closed");
        assertTrue(t.indexingStarted(at(2), true, false).isEmpty(), "no launch waiting: indexing is not shown");
        t.indexingFinished(at(3));
        assertEquals(1, t.indexingStarted(at(4), true, true).size(), "Claude's launch call waits");
        Object env2 = new Object(), ctx = new Object();
        t.scheduled(env2, () -> 2L, "App", "Debug", at(5), true);
        t.buildStarted(ctx, 2L, "App", at(6), true);
        List<Change> end = t.closeShown(at(30));
        assertEquals(3, end.size());
        for (Change c : end) {
            assertEquals(StepStatus.INFO, c.status());
            assertEquals(List.of("Still in progress when the investigation ended."), c.lines());
        }
        assertTrue(t.buildFinished(ctx, false, false, at(40)).isEmpty(), "already closed in this investigation");
        assertTrue(t.launchWaiting(), "still tracked for later events");
        assertTrue(t.started(env2, at(41)).isEmpty());
    }

    @Test
    @DisplayName("U-46: the timeout Claude's launch call asked for and how long it took, kept apart (no conclusion drawn)")
    void launchTimeoutLines() {
        assertEquals(List.of("Timeout asked for: none (IntelliJ's documented default for this tool is 60 s); the call ended after 1 min 2 s."),
                Steps.launchTimeoutLines("xdebug_start_debugger_session", java.util.Map.of("configurationName", "App"), 62_311));
        assertEquals(List.of("Timeout asked for: 3 min 0 s; the call ended after 1 min 10 s, before the timeout it asked IntelliJ for."),
                Steps.launchTimeoutLines("xdebug_start_debugger_session", java.util.Map.of("timeout", 180000), 69_508));
        assertEquals(List.of("Timeout asked for: 1 min 0 s; the call ended after 1 min 0 s."),
                Steps.launchTimeoutLines("xdebug_start_debugger_session", java.util.Map.of("timeout", "60000"), 60_100));
        assertTrue(Steps.launchTimeoutLines("execute_run_configuration", java.util.Map.of(), 1000).isEmpty());
    }
}
