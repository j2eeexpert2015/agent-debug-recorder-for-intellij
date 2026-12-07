package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * REC-152 (G1, Ayan 7 Dec 15:54): one finished test run in IntelliJ IDEA as a step, with its counts and failures, so
 * the report shows what a validation run found without the agent searching IntelliJ's logs (trial T4: the run tool
 * returned only an exit code and about 58 lines of output). The counts come from IntelliJ's own test tree, the one
 * shown in its Run window. Plain Java: the listener ({@code launch.TestRunListener}) hands in plain values, so this is
 * unit-tested.
 */
public final class TestResults {

    /** The step's title begins with this; the page and the Markdown report find test runs by it. */
    public static final String TITLE = "IntelliJ test run: ";
    /** Technical line with the counts, read by the "Changes & validation" tab: {@code Tests: passed=2 failed=1 ...}. */
    public static final String COUNTS = "Tests: ";
    public static final String SOURCE =
            "Source: IntelliJ IDEA test results (its Run window's test tree), observed by Agent Debug Recorder";
    /** Failed tests listed by name at most; the rest are counted. */
    static final int MAX_FAILURES = 10;
    private static final int MAX_MESSAGE = 300;

    /** Every test listed by name at most, passed ones too (REC-170: the report lists the run test by test). */
    static final int MAX_LISTED = 200;
    /** While a run goes on: the line for the test running now. */
    public static final String RUNNING = "Running: ";
    public static final String PASSED = "Passed: ";
    public static final String FAILED = "Failed: ";
    public static final String SKIPPED = "Skipped: ";

    /**
     * One test: its name (class.method where known), whether it failed or was skipped, its failure message, and how long
     * it took (null when IntelliJ does not say).
     */
    public record Test(@NotNull String name, boolean failed, boolean ignored, @Nullable String message, @Nullable Long durationMs) {
        public Test(@NotNull String name, boolean failed, boolean ignored, @Nullable String message) {
            this(name, failed, ignored, message, null);
        }
    }

    /** A finished run: its run configuration's name, its tests, how long it took and whether it was stopped early. */
    public record Run(@NotNull String name, @NotNull List<Test> tests, @Nullable Long durationMs, boolean stopped) {
    }

    /** The step for a run: title, status, the reader's lines and the technical lines. */
    public record Step(@NotNull String title, @NotNull StepStatus status, @NotNull List<String> details) {
    }

    private TestResults() {
    }

    public static @NotNull Step step(@NotNull Run run) {
        int failed = 0, ignored = 0;
        List<Test> failures = new ArrayList<>();
        for (Test t : run.tests()) {
            if (t.failed()) {
                failed++;
                failures.add(t);
            } else if (t.ignored()) ignored++;
        }
        int passed = run.tests().size() - failed - ignored;
        String counts = run.tests().isEmpty() ? "no tests ran"
                : passed + " passed, " + failed + " failed" + (ignored > 0 ? ", " + ignored + " skipped" : "");
        String name = run.name().isBlank() ? "tests" : run.name();
        List<String> lines = new ArrayList<>();
        lines.add(cap(counts) + "." + (run.durationMs() == null ? "" : " Took " + seconds(run.durationMs()) + "."));
        if (run.stopped()) lines.add("The run was stopped before all tests finished.");
        for (int i = 0; i < failures.size() && i < MAX_FAILURES; i++) {
            Test t = failures.get(i);
            String message = t.message() == null || t.message().isBlank() ? "" : ": " + cut(t.message());
            lines.add("Failed: " + t.name() + message);
        }
        if (failures.size() > MAX_FAILURES)
            lines.add("... and " + (failures.size() - MAX_FAILURES) + " more failed tests.");
        // REC-170: every test in the order it ran, so the report can show the run test by test
        int listed = 0;
        for (Test t : run.tests()) {
            if (t.failed()) continue;   // listed above with its message
            if (listed++ == MAX_LISTED) {
                lines.add("... and more tests.");
                break;
            }
            lines.add(testLine(t));
        }
        lines.add(Steps.TECH);
        lines.add(COUNTS + "passed=" + passed + " failed=" + failed + " skipped=" + ignored
                + " stopped=" + run.stopped());
        lines.add(SOURCE);
        // Failing tests are a result, not a refused call: FAILED would count the step among the calls IntelliJ refused.
        StepStatus status = failed > 0 || run.stopped() || run.tests().isEmpty() ? StepStatus.INFO : StepStatus.OK;
        return new Step(TITLE + name + " (" + counts + ")", status, List.copyOf(lines));
    }

    /**
     * REC-170: the details of a run still going on, for the live view: the counts so far, the test running now, and
     * every finished test, failed ones first. The finished run's step replaces them.
     */
    public static @NotNull List<String> progress(@NotNull List<Test> finished, @Nullable String running) {
        int failed = 0, ignored = 0;
        for (Test t : finished) {
            if (t.failed()) failed++;
            else if (t.ignored()) ignored++;
        }
        int passed = finished.size() - failed - ignored;
        List<String> lines = new ArrayList<>();
        lines.add(finished.size() + " done so far: " + passed + " passed, " + failed + " failed"
                + (ignored > 0 ? ", " + ignored + " skipped" : "") + ".");
        if (running != null) lines.add(RUNNING + running);
        int n = 0;
        for (Test t : finished) if (t.failed() && n++ < MAX_FAILURES) lines.add(testLine(t));
        n = 0;
        for (Test t : finished) if (!t.failed() && n++ < MAX_LISTED) lines.add(testLine(t));
        lines.add(Steps.TECH);
        lines.add(COUNTS + "passed=" + passed + " failed=" + failed + " skipped=" + ignored + " running=" + (running != null));
        lines.add(SOURCE);
        return List.copyOf(lines);
    }

    private static String testLine(Test t) {
        if (t.failed()) return FAILED + t.name() + (t.message() == null || t.message().isBlank() ? "" : ": " + cut(t.message()));
        String took = t.durationMs() == null ? "" : " (" + seconds(t.durationMs()) + ")";
        return (t.ignored() ? SKIPPED : PASSED) + t.name() + took;
    }

    private static String cap(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String seconds(long ms) {
        return ms < 1000 ? ms + " ms" : String.format(java.util.Locale.ROOT, "%.1f s", ms / 1000.0);
    }

    private static String cut(String text) {
        String one = text.strip().replaceAll("\\s+", " ");
        return one.length() <= MAX_MESSAGE ? one : one.substring(0, MAX_MESSAGE) + "...";
    }
}
