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

    /** One test: its name (class.method where known), whether it failed or was skipped, and its failure message. */
    public record Test(@NotNull String name, boolean failed, boolean ignored, @Nullable String message) {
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
        lines.add(Steps.TECH);
        lines.add(COUNTS + "passed=" + passed + " failed=" + failed + " skipped=" + ignored
                + " stopped=" + run.stopped());
        lines.add(SOURCE);
        // Failing tests are a result, not a refused call: FAILED would count the step among the calls IntelliJ refused.
        StepStatus status = failed > 0 || run.stopped() || run.tests().isEmpty() ? StepStatus.INFO : StepStatus.OK;
        return new Step(TITLE + name + " (" + counts + ")", status, List.copyOf(lines));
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
