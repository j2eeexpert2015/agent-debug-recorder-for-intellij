package org.learningfromexperience.agentdebug.report.activity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-154: the result rule of the Overview and the Changes & validation tab (agreed 7 Dec), as the Markdown applies it. */
class ChangeValidationTest {

    private static ChangeValidation.Check test(int n, String name, boolean ok) {
        return new ChangeValidation.Check(n, "test", name, ok, ok ? "passed" : "failed");
    }

    private static ChangeValidation.Check of(int n, String kind) {
        return new ChangeValidation.Check(n, kind, kind, null, "");
    }

    private static String label(List<ChangeValidation.Check> before, List<ChangeValidation.Check> after,
                                List<ChangeValidation.Check> sinceFirst) {
        return ChangeValidation.result(before, after, sinceFirst).label();
    }

    @Test
    @DisplayName("CV-1: the latest run of each test after the last change decides: PASSED, MIXED, FAILED")
    void fromTestResults() {
        List<ChangeValidation.Check> before = List.of(test(2, "OrderTest", false));
        // a failing run counts until the same test runs again and passes
        List<ChangeValidation.Check> after = List.of(test(8, "OrderTest", false), test(9, "OrderTest", true));
        assertEquals("PASSED", label(before, after, after));
        List<ChangeValidation.Check> mixed = List.of(test(8, "OrderTest", true), test(9, "AllTests", false));
        assertEquals("MIXED", label(before, mixed, mixed));
        assertTrue(ChangeValidation.result(before, mixed, mixed).why().endsWith("failed: AllTests"));
        List<ChangeValidation.Check> still = List.of(test(8, "OrderTest", false), test(9, "AllTests", true));
        assertEquals("FAILED", label(before, still, still), "a test that failed before still fails");
        List<ChangeValidation.Check> allFail = List.of(test(8, "AllTests", false));
        assertEquals("FAILED", label(List.of(), allFail, allFail));
    }

    @Test
    @DisplayName("CV-2: without a test after the change: NOT VALIDATED, CHANGED AGAIN AFTER THE LAST CHECK, CHECKED THE OLD PROGRAM, CHECKED WITH NO TEST RESULT")
    void withoutTests() {
        assertEquals("NOT VALIDATED", label(List.of(), List.of(of(7, "build")), List.of(of(7, "build"))), "a build is not a check");
        assertEquals("CHANGED AGAIN AFTER THE LAST CHECK", label(List.of(), List.of(), List.of(test(7, "OrderTest", true))));
        assertEquals("CHECKED THE OLD PROGRAM", label(List.of(of(1, "launch")), List.of(of(8, "req")), List.of(of(8, "req"))));
        assertEquals("CHECKED WITH NO TEST RESULT", label(List.of(of(1, "launch")), List.of(of(7, "launch"), of(8, "req"), of(9, "dbg")),
                List.of(of(7, "launch"), of(8, "req"), of(9, "dbg"))));
        assertTrue(ChangeValidation.result(List.of(), List.of(of(8, "req"), of(9, "dbg")), List.of(of(8, "req"), of(9, "dbg")))
                .why().contains("requests and the debugger"));
    }

    @Test
    @DisplayName("CV-3: test files: under src/test or named ...Test, ...Tests, ...IT")
    void testFiles() {
        assertTrue(ChangeValidation.isTestFile("C:\\demo\\shopflow\\src\\test\\java\\Anything.java"));
        assertTrue(ChangeValidation.isTestFile("CheckoutRollbackTest.java"));
        assertTrue(ChangeValidation.isTestFile("OrdersIT.java"));
        assertFalse(ChangeValidation.isTestFile("C:\\demo\\src\\main\\java\\TestDataLoader.java"));
        assertFalse(ChangeValidation.isTestFile("OrderService.java"));
    }
}
