package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.agentdebug.report.ReportEvent.StepStatus;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-152 (G1): a finished IntelliJ test run as a step. */
class TestResultsTest {

    @Test
    @DisplayName("TR-1: counts, the failed test with its message, and the technical counts line")
    void failedRun() {
        TestResults.Step step = TestResults.step(new TestResults.Run("CheckoutRollbackTest", List.of(
                new TestResults.Test("CheckoutRollbackTest.rollsBack", true, false, "expected: <0> but was:\n <1>"),
                new TestResults.Test("CheckoutRollbackTest.keepsStock", false, false, null),
                new TestResults.Test("CheckoutRollbackTest.later", false, true, null)), 4210L, false));
        assertEquals("IntelliJ test run: CheckoutRollbackTest (1 passed, 1 failed, 1 skipped)", step.title());
        assertEquals(StepStatus.INFO, step.status(), "a failing test is a result, not a refused call");
        assertEquals(List.of("1 passed, 1 failed, 1 skipped. Took 4.2 s.",
                "Failed: CheckoutRollbackTest.rollsBack: expected: <0> but was: <1>",
                "Passed: CheckoutRollbackTest.keepsStock",
                "Skipped: CheckoutRollbackTest.later",
                Steps.TECH,
                "Tests: passed=1 failed=1 skipped=1 stopped=false",
                TestResults.SOURCE), step.details());
    }

    @Test
    @DisplayName("TR-2: all passed is OK; failures, no tests or an early stop is INFO (never counted as refused)")
    void statuses() {
        assertEquals(StepStatus.OK, TestResults.step(new TestResults.Run("A", List.of(
                new TestResults.Test("A.b", false, false, null)), 300L, false)).status());
        TestResults.Step none = TestResults.step(new TestResults.Run("", List.of(), null, false));
        assertEquals("IntelliJ test run: tests (no tests ran)", none.title());
        assertEquals(StepStatus.INFO, none.status());
        assertEquals("No tests ran.", none.details().get(0));
        TestResults.Step stopped = TestResults.step(new TestResults.Run("A", List.of(
                new TestResults.Test("A.b", false, false, null)), null, true));
        assertEquals(StepStatus.INFO, stopped.status());
        assertTrue(stopped.details().contains("The run was stopped before all tests finished."));
    }

    @Test
    @DisplayName("TR-3: at most ten failed tests are named; the rest are counted")
    void manyFailures() {
        List<TestResults.Test> tests = new ArrayList<>();
        for (int i = 1; i <= 13; i++) tests.add(new TestResults.Test("T.t" + i, true, false, "x".repeat(400)));
        List<String> details = TestResults.step(new TestResults.Run("T", tests, 1000L, false)).details();
        assertEquals(10, details.stream().filter(l -> l.startsWith("Failed: ")).count());
        assertTrue(details.contains("... and 3 more failed tests."));
        assertTrue(details.get(1).endsWith("x".repeat(300) + "..."), "a long message is cut at 300 characters");
    }

    @Test
    @DisplayName("TR-4 (REC-170): while a run goes on: the counts so far, the test running now, failed tests first with their message, passed ones with their time")
    void progress() {
        List<String> lines = TestResults.progress(List.of(
                new TestResults.Test("A.first", false, false, null, 200L),
                new TestResults.Test("A.second", true, false, "expected: <72> but was: <144>", 1500L)), "A.third");
        assertEquals(List.of("2 done so far: 1 passed, 1 failed.",
                "Running: A.third",
                "Failed: A.second: expected: <72> but was: <144>",
                "Passed: A.first (200 ms)",
                Steps.TECH,
                "Tests: passed=1 failed=1 skipped=0 running=true",
                TestResults.SOURCE), lines);
        assertEquals("0 done so far: 0 passed, 0 failed.", TestResults.progress(List.of(), "A.first").get(0));
    }
}
