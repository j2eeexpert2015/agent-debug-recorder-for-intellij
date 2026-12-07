package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.execution.configurations.RunProfile;
import com.intellij.execution.testframework.TestConsoleProperties;
import com.intellij.execution.testframework.sm.runner.SMTRunnerEventsAdapter;
import com.intellij.execution.testframework.sm.runner.SMTestProxy;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.recording.TestResults;

import java.util.ArrayList;
import java.util.List;

/**
 * REC-152 (G1): IntelliJ IDEA's finished test runs ({@code SMTRunnerEventsListener.TEST_STATUS}, registered in
 * {@code plugin.xml}), the same results its Run window shows: JUnit and TestNG runs, and Maven or Gradle test runs that
 * IntelliJ shows as a test tree. Observed only; a run started by the agent or by hand is recorded alike.
 */
public final class TestRunListener extends SMTRunnerEventsAdapter {

    private final Project project;

    public TestRunListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void onTestingFinished(@NotNull SMTestProxy.SMRootTestProxy root) {
        try {
            List<TestResults.Test> tests = new ArrayList<>();
            for (SMTestProxy t : root.getAllTests()) {
                // the tests, and suites that failed as a whole
                if (t == root || !t.isLeaf() || (t.isSuite() && !t.isDefect())) continue;
                SMTestProxy parent = t.getParent();
                String name = parent == null || parent == root ? t.getName() : parent.getName() + "." + t.getName();
                boolean ignored = t.isIgnored();
                tests.add(new TestResults.Test(name, t.isDefect() && !ignored, ignored, t.getErrorMessage()));
            }
            RecorderService.getInstance(project).testsFinished(new TestResults.Run(name(root), tests,
                    root.getDuration(), root.wasTerminated() || root.isInterrupted()));
        } catch (RuntimeException e) {
            // observed only: a test tree the recorder cannot read is not recorded
        }
    }

    private static String name(SMTestProxy.SMRootTestProxy root) {
        TestConsoleProperties properties = root.getTestConsoleProperties();
        RunProfile profile = properties == null ? null : properties.getConfiguration();
        return profile != null ? profile.getName() : root.getPresentableName();
    }
}
