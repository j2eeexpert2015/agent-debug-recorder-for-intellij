import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    // Investigation events, live view page (activity-app.js) and HTML report writer: the report subproject, a copy of
    // the Eclipse Agentic Debugger's report module (report/ORIGIN.md).
    implementation(project(":report"))

    // Tests (docs/testing.md): JUnit 5 for plain Java tests; the IntelliJ test framework's tests (JUnit 3/4 style,
    // BasePlatformTestCase) run on the same JUnit Platform through the Vintage engine.
    testImplementation(platform("org.junit:junit-bom:5.14.1"))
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
        // Optional at runtime (plugin.xml): names a pause's method from the Java code.
        bundledPlugin("com.intellij.java")
    }
}

// Name every deprecated API in the build output, so it can be replaced (JetBrains: avoid deprecated API).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:deprecation")
}

// ---------------------------------------------------------------- tests (docs/testing.md)

// All tests of the plugin: plain Java (JUnit 5) and IntelliJ platform tests (Vintage engine).
tasks.test {
    useJUnitPlatform()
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
