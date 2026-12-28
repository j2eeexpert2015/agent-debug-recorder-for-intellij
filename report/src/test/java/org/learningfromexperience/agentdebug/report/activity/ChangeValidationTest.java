package org.learningfromexperience.agentdebug.report.activity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.learningfromexperience.agentdebug.report.format.ReportFormat;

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

    private static ChangeValidation.Check run(int n, String name, boolean ok, List<String> passed, List<String> failed, boolean suite, boolean ctrl) {
        return new ChangeValidation.Check(n, "test", name, ok, "", passed, failed, suite, ctrl, false);
    }

    @Test
    @DisplayName("CV-4 (REC-223): the latest result per test, not per run name; a passing whole-suite run counts for every test; "
            + "a run without the fix is left out; a rerun without names counts for the tests its earlier run named; attempts")
    void perTest() {
        List<ChangeValidation.Check> before = List.of(run(2, "Maven test: OrderTest", false, List.of(), List.of("OrderTest.rate"), false, false));
        // 21 Dec: the single test passed, failed with the fix taken out, then the whole suite passed: PASSED, not MIXED
        List<ChangeValidation.Check> after = List.of(
                run(8, "Maven test: OrderTest", true, List.of("OrderTest.rate"), List.of(), false, false),
                run(9, "Maven test: OrderTest", true, List.of(), List.of("OrderTest.rate"), false, true),
                run(10, "Maven: all tests", true, List.of("OrderTest.rate", "AppTest.starts"), List.of(), true, false));
        ChangeValidation.Result r = ChangeValidation.result(before, after, after, 2);
        assertEquals("PASSED", r.label());
        assertTrue(r.why().contains("after 2 attempts at a fix"), r.why());
        // a failing test is superseded by a later whole-suite run that passed
        List<ChangeValidation.Check> suite = List.of(run(8, "Maven test: OrderTest", false, List.of(), List.of("OrderTest.rate"), false, false),
                run(9, "Maven: all tests", true, List.of(), List.of(), true, false));
        assertEquals("PASSED", label(List.of(), suite, suite));
        // a rerun of the same run that lists no names counts for the test its earlier run named
        List<ChangeValidation.Check> rerun = List.of(run(8, "OrderTest", false, List.of(), List.of("OrderTest.rate"), false, false),
                run(9, "OrderTest", true, List.of(), List.of(), false, false));
        assertEquals("PASSED", label(List.of(), rerun, rerun));
        // still failing at the end stays FAILED (red)
        List<ChangeValidation.Check> still = List.of(run(8, "Maven: all tests", true, List.of(), List.of(), true, false),
                run(9, "Maven test: OrderTest", false, List.of(), List.of("OrderTest.rate"), false, false));
        assertEquals("FAILED", label(before, still, still));
        assertEquals(2, ChangeValidation.attempts(List.of(4, 7), List.of(test(5, "OrderTest", false))));
        assertEquals(1, ChangeValidation.attempts(List.of(4, 7), List.of(of(5, "build"))), "a build between two edits is not a check");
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

    @Test
    @DisplayName("CV-5 (REC-229): a run without the fix: git stash … pop, or git checkout -- / git restore with the fixed file copied back after the test, in one command; not a backup copy alone or a checkout that stays")
    void withoutFix() {
        String f = "shopflow/src/main/java/demo/OrderService.java";
        assertTrue(ChangeValidation.withoutFix("cd /c/p && F=" + f + " && cp $F /tmp/fixed.java && git checkout -- $F && ./mvnw -q test -Dtest=T; cp /tmp/fixed.java $F", ""),
                "the run of 21 Dec 18:3x");
        assertTrue(ChangeValidation.withoutFix("git restore " + f + " && mvn -q test -Dtest=T; mv /tmp/fixed.java " + f, ""));
        assertTrue(ChangeValidation.withoutFix("git stash push -- " + f + " && ./mvnw test; git stash pop", ""));
        assertFalse(ChangeValidation.withoutFix("cp " + f + " /tmp/fixed.java && git checkout -- " + f + " && ./mvnw test", ""),
                "the backup copy before the test does not put the fix back: the old code stays");
        assertFalse(ChangeValidation.withoutFix("./mvnw test && git checkout -- " + f, ""), "taken out after the test");
        assertFalse(ChangeValidation.withoutFix("./mvnw -q test -Dtest=T", ""));
    }

    @Test
    @DisplayName("CV-6 (REC-231, REC-233): of several requests in one command, the one that changes something and is not preparation (reset, login, readiness), else one that changes something, else not preparation, else the first, with how many others")
    void pickRequest() {
        String run = "for i in $(seq 1 30); do code=$(curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8080/api/demo/ready); done; "
                + "curl -s http://localhost:8080/api/customers/C-1002/orders; curl -s -w \"HTTP %{http_code}\" -X POST http://localhost:8080/api/orders -d '{}'";
        assertEquals(List.of("POST", "http://localhost:8080/api/orders", "2"), List.of(ChangeValidation.pickRequest(run)));
        assertEquals(List.of("GET", "http://localhost:8080/api/products", "1"),
                List.of(ChangeValidation.pickRequest("curl -s http://localhost:8080/api/demo/ready; curl -s http://localhost:8080/api/products")));
        assertEquals(List.of("GET", "http://localhost:8080/api/demo/ready", "0"), List.of(ChangeValidation.pickRequest("curl -s http://localhost:8080/api/demo/ready")));
        assertEquals(null, ChangeValidation.pickRequest("B=http://localhost:8081; curl -s $B/api/demo/ready"), "no URL in the request itself: the old naming");
        // REC-233: a reset of the demo data before the checkout is preparation
        assertEquals(List.of("POST", "http://localhost:8080/api/orders", "2"), List.of(ChangeValidation.pickRequest(
                "curl -s -X POST http://localhost:8080/api/demo/reset; curl -s http://localhost:8080/api/products; curl -s -X POST http://localhost:8080/api/orders -d '{}'")));
        assertEquals(List.of("POST", "http://localhost:8080/api/demo/reset", "1"), List.of(ChangeValidation.pickRequest(
                "curl -s -X POST http://localhost:8080/api/demo/reset; curl -s http://localhost:8080/api/products")), "only a reset changes something: still that");
    }

    @Test
    @DisplayName("CV-7 (REC-233): an Edit that undoes an earlier one exactly and a later Edit that puts it back are a pair; an undo that stays, or a different edit, is not")
    void undoneByEdit() {
        List<String[]> edits = List.of(new String[]{"A.java", "x()", "@T x()", "5"}, new String[]{"A.java", "@T x()", "x()", "8"},
                new String[]{"A.java", "x()", "@T x()", "11"});
        assertEquals(List.of("8-11"), ChangeValidation.undone(edits).stream().map(w -> w[0] + "-" + w[1]).toList());
        assertEquals(List.of(), ChangeValidation.undone(edits.subList(0, 2)), "taken out and not put back: a real change");
        assertEquals(List.of(), ChangeValidation.undone(List.of(edits.get(0), new String[]{"B.java", "@T x()", "x()", "8"}, edits.get(2))),
                "another file");
        ChangeValidation.Check failed = new ChangeValidation.Check(9, "test", "OrderTest", false, "0 passed, 1 failed \u00b7 failed: OrderTest.rate");
        ChangeValidation.Check ctrl = ChangeValidation.withoutTheFix(failed);
        assertTrue(ctrl.ctrl() && Boolean.TRUE.equals(ctrl.ok()) && !ctrl.ctrlWarn(), "a failure without the fix is what a regression test should do");
        assertEquals("without the fix: 0 passed, 1 failed \u00b7 as a regression test should", ctrl.out());
    }

    private static ActivityStore.Step shell(String command, String stdout) {
        return new ActivityStore.Step("OTHER", "Shell: " + command, "OK", List.of("Arguments:", "  command: " + command, "Result:", "  stdout:", "    " + stdout,
                "--- technical details ---", "Tool: Bash", "Source: agent hook, reported by the agent"), 1000, "2026-12-27T00:00:00Z", "2026-12-27T00:00:01Z");
    }

    @Test
    @DisplayName("CV-8 (REC-252, REC-253, REC-255): tests that did not run are no result; a run in another working tree is a run without the change; java -cp starts the program")
    void didNotRunCleanCopyAndMainClass() {
        ChangeValidation.Check none = ChangeValidation.check(3, shell("./mvnw -q test -Dtest=OrderTest 2>&1 | grep -E \"Tests run|ERROR\"",
                "[ERROR] /C:/demo/OrderTest.java:[7,59] package x does not exist"), true);
        assertEquals("notest", none.kind());
        assertTrue(none.out().startsWith("did not run: "), none.out());
        assertEquals("no test result recorded", ChangeValidation.check(3, shell("./mvnw -q test | tail -5", "Downloading"), true).out());
        assertEquals("passed", ChangeValidation.check(3, shell("./mvnw -q test", ""), true).out(), "Maven's own status, nothing behind it");
        ChangeValidation.Check clean = ChangeValidation.check(4, shell("git worktree add --detach /tmp/wt HEAD && cd /tmp/wt && ./mvnw test", "Tests run: 1, Failures: 1"), true);
        assertTrue(clean.ctrl() && clean.out().startsWith("in a clean copy without the change"), clean.out());
        assertEquals("launch", ChangeValidation.check(5, shell("cd demo && java -cp target/classes org.example.batch.OrderBatch 2>&1 | tail -12", "done"), true).kind());
        assertEquals(null, ChangeValidation.check(5, shell("java -version", "21"), true));
        assertEquals("NOT VALIDATED", ChangeValidation.result(List.of(), List.of(none), List.of(none)).label());
    }

    @Test
    @DisplayName("CV-9 (REC-253): the tests the prompt names decide; another failing test is named after them")
    void reportedTestsDecide() {
        List<ChangeValidation.Check> before = List.of(run(2, "Maven test: ShopTest", false, List.of(), List.of("ShopTest.orderAppears"), false, false));
        List<ChangeValidation.Check> after = List.of(run(8, "Maven: all tests", false, List.of("ShopTest.orderAppears"), List.of("ShopTest.westPrice"), true, false));
        ChangeValidation.Result r = ChangeValidation.result(before, after, after, 1, "ShopTest.orderAppears fails. Why?");
        assertEquals("REPORTED TESTS PASSED", r.label());
        assertTrue(r.why().contains("ShopTest.orderAppears passed") && r.why().endsWith("also failed: ShopTest.westPrice"), r.why());
        assertEquals("MIXED", ChangeValidation.result(before, after, after, 1, "The shop is broken").label(), "no test named: as before");
        assertEquals("FAILED", ChangeValidation.result(List.of(), after, after, 1, "westPrice is wrong").label());
    }

    @Test
    @DisplayName("CV-10 (REC-272, REC-273, REC-274): the class a command starts, also beside tests; a wait for a port is no check; an exit code alone is no failed test; a test that fails without the change too is said so")
    void programBesideTestsProbesAndExitCodes() {
        assertEquals("ImportApp", ChangeValidation.mainOf("./mvnw test | tail; ./mvnw -q compile exec:java -Dexec.mainClass=demo.app.ImportApp | tail -8"));
        assertEquals("OrderBatch", ChangeValidation.mainOf("mvn test; java -cp target/classes org.example.OrderBatch"));
        assertEquals(null, ChangeValidation.mainOf("./mvnw test"));
        String get = "curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8080/api/orders";
        assertTrue(ChangeValidation.probe("Shell: wait until localhost:8080 answers (up to 15 checks)", "for i in 1 2; do " + get + "; sleep 3; done", "READY"));
        assertEquals(null, ChangeValidation.check(9, shell(get + " || echo \"8080 closed\"", "0008080 closed"), true));
        assertEquals("req", ChangeValidation.check(9, shell(get, "500"), true).kind(), "an answer of the program is a check");
        ChangeValidation.Check exit = ChangeValidation.check(3, shell("./mvnw -q test > a.log; echo \"exit=$?\"; grep Tests a.log", "exit=1"), true);
        assertEquals("notest: no test result recorded (exit code 1)", exit.kind() + ": " + exit.out());
        List<ChangeValidation.Check> after = List.of(run(8, "all", false, List.of("ShopTest.orderAppears"), List.of("ShopTest.westPrice"), true, false)),
                since = List.of(after.get(0), run(9, "west", true, List.of(), List.of("ShopTest.westPrice"), false, true));
        assertTrue(ChangeValidation.result(List.of(), after, since, 1, "ShopTest.orderAppears fails").why().endsWith("also failed: ShopTest.westPrice, without the change too"));
    }

    @Test
    @DisplayName("CV-11 (REC-280): a build in which no test ran (every test excluded or skipped) is no test result")
    void noTestRan() {
        ActivityStore.Step s = new ActivityStore.Step("OTHER", "Shell: ./mvnw test", "OK", List.of("Arguments:", "  command: ./mvnw test", "Result:", "  stdout:",
                "    [INFO] Tests run: 0", ReportFormat.TECHNICAL_DETAILS, "Tool: Bash", "Tests: passed=0 failed=0 skipped=0 stopped=false"), 10,
                "2026-11-30T17:25:00Z", "2026-11-30T17:25:01Z");
        ChangeValidation.Check c = ChangeValidation.check(3, s, true);
        assertEquals("notest: no test ran", c.kind() + ": " + c.out());
    }

    @Test
    @DisplayName("CV-12 (REC-286, REC-287): a run in IntelliJ in which no test ran is no failed test; a request that got status 000 and nothing else was not answered")
    void noTestInIntelliJAndNoAnswer() {
        ActivityStore.Step s = new ActivityStore.Step("OTHER", "IntelliJ test run: agent-debug-tests (no tests ran)", "INFO", List.of("No tests ran.",
                ReportFormat.TECHNICAL_DETAILS, "Tests: passed=0 failed=0 skipped=0 stopped=false"), 10, "2026-11-30T17:25:00Z", "2026-11-30T17:25:01Z");
        ChangeValidation.Check c = ChangeValidation.check(3, s, true);
        assertEquals("notest: no test ran", c.kind() + ": " + c.out());
        String cmd = "curl -s -w \"%{http_code}\" http://localhost:8080/api/ready";
        assertTrue(ChangeValidation.unanswered(cmd, "ready: 000", "ready: 000\ncurl exit 7"));
        assertFalse(ChangeValidation.unanswered(cmd, "000", "000\n000\n200"), "a loop that waits until the program answers");
        assertFalse(ChangeValidation.unanswered(cmd, "000", "000\n{\"orderId\":1081}"), "the browser gave up, the retry was answered");
        assertFalse(ChangeValidation.unanswered("cat a.log", "000", "000"));
        List<ChangeValidation.Check> sent = List.of(new ChangeValidation.Check(9, "req", "POST /api/orders", false, "ready: 000 (no answer)"));
        assertEquals("checked with requests that failed, no test was run", ChangeValidation.result(List.of(), sent, sent, 1, "Two orders").why());
    }

    @Test
    @DisplayName("CV-13 (REC-292): tests that a shell command runs after writing the file check that change; tests before it do not")
    void testsInTheCommandThatWrote() {
        assertTrue(ChangeValidation.testsAfterWriting("cat > src/A.java <<'EOF'\nx\nEOF\n./mvnw -q test", "A.java"));
        assertFalse(ChangeValidation.testsAfterWriting("./mvnw -q test; sed -i s/a/b/ src/A.java", "A.java"));
        assertFalse(ChangeValidation.testsAfterWriting("sed -i s/a/b/ src/A.java", "A.java"));
        assertFalse(ChangeValidation.testsAfterWriting(null, "A.java"));
    }

    @Test
    @DisplayName("CV-14 (REC-293): a test run with ../mvnw is a test run")
    void wrapperInTheParentFolder() {
        assertTrue(ChangeValidation.testsAfterWriting("sed -i s/a/b/ src/A.java && ../mvnw -q test", "A.java"));
        assertFalse(ChangeValidation.testsAfterWriting("sed -i s/a/b/ src/A.java && ls ../mvnw ../src/test", "A.java"));
    }

    @Test
    @DisplayName("CV-15 (REC-294): which commands the Markdown report calls not recognized; the same list as the page's in BR-88")
    void unknownCommands() {
        for (String c : List.of("java -jar junit-console.jar -c demo.RetryTest", "cd shop && ./run-tests.sh > out.log", "npm test", "cat > T.txt <<EOF\nls\nEOF\nmake check", "C:/tools/ant.exe test | tail -3")) assertTrue(unknown(c), c);
        for (String c : List.of("git status --short && git diff", "cd shop && cat A.java | grep -n \"mvn test; make x\"", "for i in 1 2; do sleep 3; done", "S=/tmp/x; ls $S; head -3 $S/a.log", "curl -s http://localhost:8080/api/orders", "taskkill /F /PID 12", "cat > notes.txt <<'EOF'\nmake test\nEOF", "Get-Content a.log | Select-String x")) assertFalse(unknown(c), c);
    }

    private static boolean unknown(String command) {
        List<String> d = new java.util.ArrayList<>(List.of("Arguments:", "  command:"));
        for (String l : command.split("\n")) d.add("    " + l);
        d.addAll(List.of("Result:", "  stdout: x", ReportFormat.TECHNICAL_DETAILS, "Tool: Bash"));
        return ChangeValidation.unknown(new ActivityStore.Step("OTHER", "Shell: x", "OK", d, 10, "2026-11-30T17:25:00Z", "2026-11-30T17:25:01Z"), null);
    }

    @Test
    @DisplayName("CV-16 (REC-296): the fix taken out in one command and put back in a later one; not when it is dropped, edited again between, or another file is copied")
    void takenOutAndPutBackLater() {
        String f = "src/main/java/A.java", out = "cp " + f + " $S/A.fixed.java && git checkout -- " + f + " && mvn -q test", in = "cp $S/A.fixed.java " + f + " && mvn -q test";
        java.util.Map<String, List<Integer>> files = java.util.Map.of("A.java", List.of(2));
        List<int[]> p = ChangeValidation.parked(new java.util.TreeMap<>(java.util.Map.of(3, out, 4, "mvn test", 5, in)), files);
        assertEquals(1, p.size());
        assertTrue(ChangeValidation.whileParked(p, 3, out) && ChangeValidation.whileParked(p, 4, "mvn test"));
        assertFalse(ChangeValidation.whileParked(p, 5, in) || ChangeValidation.whileParked(p, 6, "mvn test"));
        assertTrue(ChangeValidation.parked(new java.util.TreeMap<>(java.util.Map.of(3, out)), files).isEmpty(), "dropped for good");
        assertTrue(ChangeValidation.parked(new java.util.TreeMap<>(java.util.Map.of(3, out, 5, in)), java.util.Map.of("A.java", List.of(2, 4))).isEmpty(), "edited between");
        assertTrue(ChangeValidation.parked(new java.util.TreeMap<>(java.util.Map.of(3, out, 5, "cp x.txt src/B.java")), files).isEmpty(), "another file");
        assertTrue(ChangeValidation.parked(new java.util.TreeMap<>(java.util.Map.of(3, out + "; cp $S/A.fixed.java " + f, 5, in)), files).isEmpty(), "put back in the same command: REC-229");
    }
}
