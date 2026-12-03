package org.learningfromexperience.agentdebugrecorder;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/**
 * M0 check (docs/developer/architecture-review-dialogue.md 10.9, decision D10): does the Java runtime IntelliJ IDEA runs the
 * plugin's tests on include the JDK's own HTTP server ({@code jdk.httpserver})? If it does, it can replace the
 * hand-written request parser of the hook receiver. The runtime's name and version are printed in the test report, so
 * the result says which runtime was checked. A platform test on purpose: it runs where the plugin runs.
 */
public class RuntimeCheckTest extends BasePlatformTestCase {

    public void testJdkHttpServerIsInTheRuntime() {
        String runtime = System.getProperty("java.vm.vendor") + " " + System.getProperty("java.runtime.version")
                + " (" + System.getProperty("java.home") + ")";
        System.out.println("Agent Debug Recorder M0 check, runtime: " + runtime);
        boolean present = ModuleLayer.boot().findModule("jdk.httpserver").isPresent();
        System.out.println("Agent Debug Recorder M0 check, jdk.httpserver present: " + present);
        assertTrue("jdk.httpserver is not in this runtime: " + runtime, present);
    }
}
