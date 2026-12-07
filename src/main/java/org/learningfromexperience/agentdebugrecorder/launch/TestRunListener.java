package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.execution.configurations.RunProfile;
import com.intellij.execution.testframework.TestConsoleProperties;
import com.intellij.execution.testframework.sm.runner.SMTRunnerEventsAdapter;
import com.intellij.execution.testframework.sm.runner.SMTestProxy;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.recording.TestResults;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * REC-152 (G1): IntelliJ IDEA's test runs ({@code SMTRunnerEventsListener.TEST_STATUS}, registered in
 * {@code plugin.xml}), the same results its Run window shows: JUnit and TestNG runs, and Maven or Gradle test runs that
 * IntelliJ shows as a test tree. Observed only; a run started by the agent or by hand is recorded alike.
 *
 * <p>REC-170 (Ayan, 7 Dec 22:11): the run is also followed test by test while it goes on ({@code onTestingStarted},
 * {@code onTestStarted}, {@code onTestFinished}, {@code onTestFailed}, {@code onTestIgnored}), so the live view shows
 * which test is running and which have passed or failed. Updates are sent at most every {@link #EVERY_MS} ms; the
 * finished run's step carries every result.
 */
public final class TestRunListener extends SMTRunnerEventsAdapter {

    static final long EVERY_MS = 500;

    private final Project project;
    /** The runs going on, by their root: the tests finished so far, the one running, and when the last update went. */
    private final Map<SMTestProxy.SMRootTestProxy, Live> live = new ConcurrentHashMap<>();

    private static final class Live {
        final String name;
        final List<TestResults.Test> finished = new ArrayList<>();
        String running;
        long sentAt;

        Live(String name) {
            this.name = name;
        }
    }

    public TestRunListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void onTestingStarted(@NotNull SMTestProxy.SMRootTestProxy root) {
        try {
            String name = name(root);
            live.put(root, new Live(name));
            RecorderService.getInstance(project).testsStarted(name);
        } catch (RuntimeException e) {
            // observed only
        }
    }

    @Override
    public void onTestStarted(@NotNull SMTestProxy test) {
        Live run = run(test);
        if (run == null) return;
        synchronized (run) {
            run.running = testName(test);
        }
        send(run, false);
    }

    @Override
    public void onTestFinished(@NotNull SMTestProxy test) {
        finished(test);
    }

    @Override
    public void onTestIgnored(@NotNull SMTestProxy test) {
        finished(test);
    }

    @Override
    public void onTestingFinished(@NotNull SMTestProxy.SMRootTestProxy root) {
        live.remove(root);
        try {
            List<TestResults.Test> tests = new ArrayList<>();
            for (SMTestProxy t : root.getAllTests()) {
                // the tests, and suites that failed as a whole
                if (t == root || !t.isLeaf() || (t.isSuite() && !t.isDefect())) continue;
                tests.add(result(t));
            }
            RecorderService.getInstance(project).testsFinished(new TestResults.Run(name(root), tests,
                    root.getDuration(), root.wasTerminated() || root.isInterrupted()));
        } catch (RuntimeException e) {
            // observed only: a test tree the recorder cannot read is not recorded
        }
    }

    /** A test that finished (passed, failed or skipped; IntelliJ also calls onTestFinished after onTestFailed). */
    private void finished(SMTestProxy test) {
        Live run = run(test);
        if (run == null || !test.isLeaf()) return;
        TestResults.Test result = result(test);
        synchronized (run) {
            run.finished.removeIf(t -> t.name().equals(result.name()));
            run.finished.add(result);
            if (result.name().equals(run.running)) run.running = null;
        }
        send(run, result.failed());
    }

    /** At most one update every {@link #EVERY_MS} ms, except for a failure, which shows at once. */
    private void send(Live run, boolean now) {
        List<String> details;
        synchronized (run) {
            long t = System.currentTimeMillis();
            if (!now && t - run.sentAt < EVERY_MS) return;
            run.sentAt = t;
            details = TestResults.progress(List.copyOf(run.finished), run.running);
        }
        try {
            RecorderService.getInstance(project).testsProgress(run.name, details);
        } catch (RuntimeException e) {
            // observed only
        }
    }

    private @Nullable Live run(SMTestProxy test) {
        SMTestProxy p = test;
        while (p != null && !(p instanceof SMTestProxy.SMRootTestProxy)) p = p.getParent();
        return p == null ? null : live.get(p);
    }

    private static TestResults.Test result(SMTestProxy t) {
        boolean ignored = t.isIgnored();
        return new TestResults.Test(testName(t), t.isDefect() && !ignored, ignored, t.getErrorMessage(), t.getDuration());
    }

    private static String testName(SMTestProxy t) {
        SMTestProxy parent = t.getParent();
        return parent == null || parent instanceof SMTestProxy.SMRootTestProxy ? t.getName() : parent.getName() + "." + t.getName();
    }

    private static String name(SMTestProxy.SMRootTestProxy root) {
        TestConsoleProperties properties = root.getTestConsoleProperties();
        RunProfile profile = properties == null ? null : properties.getConfiguration();
        return profile != null ? profile.getName() : root.getPresentableName();
    }
}
