package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** REC-173: tests the agent ran with Maven or Gradle in the shell, read from their JUnit reports. */
class ShellTestResultsTest {

    private static final String REPORT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <testsuite name="org.x.CheckoutTest" tests="3" failures="1" errors="0" skipped="1" time="1.5">
              <testcase name="rollsBack" classname="org.x.CheckoutTest" time="1.204">
                <failure message="expected: &lt;41&gt; but was: &lt;42&gt;" type="org.opentest4j.AssertionFailedError">trace</failure>
              </testcase>
              <testcase name="keepsStock" classname="org.x.CheckoutTest" time="0.3"/>
              <testcase name="later" classname="org.x.CheckoutTest" time="0"><skipped/></testcase>
            </testsuite>
            """;

    @Test
    @DisplayName("ST-1: which shell commands run tests, and the run's name from -Dtest, -pl or --tests")
    void commands() {
        String cmd = "cd \"C:/x\" && ./mvnw -q -pl shopflow -am test -Dtest=OrderServiceCheckoutTest > \"$TEMP/r.txt\" 2>&1";
        assertEquals("Maven", ShellTestResults.tool(cmd));
        assertEquals("OrderServiceCheckoutTest", ShellTestResults.runName(cmd));
        assertEquals("all tests of shopflow", ShellTestResults.runName("./mvnw -pl shopflow -am test"));
        assertEquals("Gradle", ShellTestResults.tool("./gradlew test --tests OrderTest"));
        assertEquals("OrderTest", ShellTestResults.runName("./gradlew test --tests OrderTest"));
        assertNull(ShellTestResults.tool("ls -la && grep -rn test src"));
        assertNull(ShellTestResults.tool(null));
    }

    @Test
    @DisplayName("ST-2: the reports written during the command are read, older ones are not; failed, passed and skipped tests as for an IntelliJ run")
    void reports(@TempDir Path root) throws IOException {
        Path dir = Files.createDirectories(root.resolve("shopflow/target/surefire-reports"));
        Path report = Files.writeString(dir.resolve("TEST-org.x.CheckoutTest.xml"), REPORT);
        Path old = Files.writeString(dir.resolve("TEST-org.x.OldTest.xml"), REPORT);
        Instant since = Instant.now().minusSeconds(30);
        Files.setLastModifiedTime(old, FileTime.from(since.minusSeconds(600)));
        Files.setLastModifiedTime(report, FileTime.from(since.plusSeconds(5)));
        List<TestResults.Test> tests = ShellTestResults.read(root, since);
        assertEquals(3, tests.size(), "only the report written during the command: " + tests);
        assertEquals(new TestResults.Test("CheckoutTest.rollsBack", true, false, "expected: <41> but was: <42>", 1204L), tests.get(0));
        assertTrue(tests.get(2).ignored());
        ShellTestResults.Lines lines = ShellTestResults.lines("Maven", "./mvnw test -Dtest=CheckoutTest", tests, 4000L);
        assertEquals(List.of("Maven test run, from its JUnit reports:", "1 passed, 1 failed, 1 skipped. Took 4.0 s.",
                "Failed: CheckoutTest.rollsBack: expected: <41> but was: <42>", "Passed: CheckoutTest.keepsStock (300 ms)",
                "Skipped: CheckoutTest.later (0 ms)"), lines.reader());
        assertEquals(List.of("Tests: passed=1 failed=1 skipped=1 stopped=false", ShellTestResults.SOURCE_MAVEN), lines.technical());
        assertNull(ShellTestResults.lines("Maven", "./mvnw test", List.of(), null), "no report written: nothing added");
    }

    @Test
    @DisplayName("ST-3: a report with a DOCTYPE is not read (no external entities); a breakpoint removal that removed nothing is recognized")
    void safeAndNothingRemoved(@TempDir Path root) throws IOException {
        Path dir = Files.createDirectories(root.resolve("target/surefire-reports"));
        Files.writeString(dir.resolve("TEST-x.xml"), "<?xml version=\"1.0\"?><!DOCTYPE t [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<testsuite><testcase name=\"&e;\" classname=\"x\"/></testsuite>");
        assertTrue(ShellTestResults.read(root, Instant.now().minusSeconds(60)).isEmpty());
        assertTrue(Steps.nothingRemoved("xdebug_remove_breakpoint", "{\"removed\": false, \"removedCount\": 0}"));
        assertTrue(Steps.nothingRemoved("xdebug_remove_breakpoint", Map.of("content", List.of(Map.of("type", "text", "text", "removed: false")))) ||
                Steps.nothingRemoved("xdebug_remove_breakpoint", "removed: false"));
        assertFalse(Steps.nothingRemoved("xdebug_remove_breakpoint", "{\"removed\": true, \"removedCount\": 1}"));
        assertFalse(Steps.nothingRemoved("xdebug_set_breakpoint", "{\"removed\": false}"));
    }

    @Test
    @DisplayName("ST-4 (REC-293): the build tool may be called with any folder in front, at the start of a command; naming its file in another command runs no tests")
    void withAFolderInFront() {
        for (String c : List.of("cd \"C:/x/shopflow\" && ../mvnw -q -B test -Dtest=RetryTest 2>&1", "../../mvnw verify", "..\\mvnw.cmd test", "/c/tools/maven/bin/mvn test",
                "JAVA_HOME=/c/jdk ../mvnw test", "& \"C:\\x\\mvnw.cmd\" test", "cd x\n../mvnw test"))
            assertEquals("Maven", ShellTestResults.tool(c), c);
        assertEquals("Gradle", ShellTestResults.tool("cd app; ../gradlew check"));
        for (String c : List.of("ls ../mvnw ../src/test", "cat ../mvnw; ls test", "grep -n test ../mvnw", "head -3 ../gradlew test/x"))
            assertNull(ShellTestResults.tool(c), c);
    }
}
