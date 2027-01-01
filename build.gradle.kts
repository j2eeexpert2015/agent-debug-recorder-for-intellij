import org.jetbrains.changelog.Changelog
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import java.time.Duration

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    // Investigation events, live view page (activity-app.js) and HTML report writer: the report subproject, a copy of
    // the Eclipse Agentic Debugger's report module (report/ORIGIN.md).
    implementation(project(":report"))

    // Tests (docs/testing/testing.md): JUnit 5 for plain Java tests; the IntelliJ test framework's tests (JUnit 3/4 style,
    // BasePlatformTestCase) run on the same JUnit Platform through the Vintage engine.
    testImplementation(platform("org.junit:junit-bom:5.14.5"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Documented workaround: the IntelliJ test framework needs opentest4j at run time (Gradle plugin FAQ).
    testImplementation("org.opentest4j:opentest4j:1.3.0")

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea("2026.2.5")
        testFramework(TestFrameworkType.Platform)
        // Since 2026.2 the embedded browser (JCEF) is a bundled plugin; the live view uses it.
        bundledPlugin("com.intellij.modules.jcef")
        // Required (plugin.xml, REC-304): names a pause's method from the running JVM or the Java code.
        bundledPlugin("com.intellij.java")
        // REC-152 (G1): IntelliJ's test results (SMTRunnerEventsListener) are in the platform module
        // intellij.platform.smRunner, which is not on the compile classpath by itself (fv-2a build, 7 Dec)
        bundledModule("intellij.platform.smRunner")
        // For verifyPlugin (GitHub, by hand): the IntelliJ Plugin Verifier itself
        pluginVerifier()
    }
}

// GitHub builds add a suffix to the version (BUILD_SUFFIX: "build.12" on main, "work.12" on a work branch), so every
// build installs as a newer version of the plugin; a local build keeps the version in gradle.properties.
providers.environmentVariable("BUILD_SUFFIX").orNull?.takeIf { it.isNotBlank() }?.let { version = "$version-$it" }

intellijPlatform {
    pluginConfiguration {
        // "What's New" in Settings > Plugins and in IntelliJ's update offer: the CHANGELOG.md section of this version
        // (the version in gradle.properties, without a build suffix), or [Unreleased] while that version has none yet.
        // As in the JetBrains plugin template (docs/release/releasing.md).
        val changelog = project.changelog // a local value, for the configuration cache
        changeNotes = providers.gradleProperty("version").map { pluginVersion ->
            with(changelog) {
                renderItem(
                    (getOrNull(pluginVersion) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }
        ideaVersion {
            // 2026.2 (build 262) or later, with no upper limit, so the zip also installs in newer IntelliJ versions
            // (the default would be 262.* only). The Plugin Verifier (GitHub, by hand) reports what newer ones break.
            sinceBuild = "262"
            untilBuild = provider { null }
        }
    }
    pluginVerification {
        ides {
            recommended()
        }
    }
}

// CHANGELOG.md (Keep a Changelog). "gradlew patchChangelog" turns [Unreleased] into the version in gradle.properties
// with today's date, when a release is prepared (docs/release/releasing.md). No fixed groups: a section has only the
// headings it needs (Added, Changed, Fixed, Known issues).
changelog {
    groups.empty()
    repositoryUrl = "https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij"
}

// A second sandbox on IntelliJ IDEA 2026.3 (v0.3-38, Ayan 2 Dec 17:33): the plugin is built against 2026.2.5 and installs
// in later versions too (no until-build), so it is tried on the newest one as well. "gradlew runIde263" opens it, with
// a sandbox of its own (its settings, trusted projects and MCP server setup are separate from runIde's). The product
// code IU is IntelliJ IDEA's, also for the unified distribution.
intellijPlatformTesting.runIde.register("runIde263") {
    type = IntelliJPlatformType.IntellijIdeaUltimate
    version = "2026.3"
}

// Name every deprecated API in the build output, so it can be replaced (JetBrains: avoid deprecated API).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:deprecation")
}

// ---------------------------------------------------------------- tests (docs/testing/testing.md)

// All tests of the plugin: plain Java (JUnit 5) and IntelliJ platform tests (Vintage engine).
tasks.test {
    useJUnitPlatform()
    // No embedded browser (JCEF) in the plugin's tests: disposing a browser that is still being created can leave the
    // test IDE unable to shut down (1 Dec 2026: all 129 tests passed, then :test hung). The page itself is tested in
    // Chromium by :report:browserTest; the editor test then checks the editor with its "no JCEF" label.
    systemProperty("ide.browser.jcef.enabled", "false")
    // A hang fails the build with a message instead of waiting for ever; a normal run takes a few minutes.
    timeout.set(Duration.ofMinutes(15))
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Fast feedback: only the plain Java tests (JUnit 5 engine). No IntelliJ test application is started.
tasks.register<Test>("fastTest") {
    description = "Runs the plugin's plain Java tests only (no IntelliJ platform tests)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeEngines("junit-jupiter")
    }
}

// Every automatic, deterministic test of both projects: plugin tests, report tests and the report's browser tests.
// No paid agent and no sandbox IDE. Run before handing a delivery back and before a merge.
tasks.register("regressionTest") {
    description = "Runs all deterministic tests: plugin, report module and browser tests."
    group = "verification"
    dependsOn(tasks.test, ":report:test", ":report:browserTest")
}
