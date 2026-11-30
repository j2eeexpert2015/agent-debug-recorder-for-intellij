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

    testImplementation("junit:junit:4.13.2")

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea("2026.2.5")
        testFramework(TestFrameworkType.Platform)
        // Since 2026.2 the embedded browser (JCEF) is a bundled plugin; the live view uses it.
        bundledPlugin("com.intellij.modules.jcef")
    }
}

// Name every deprecated API in the build output, so it can be replaced (JetBrains: avoid deprecated API).
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-Xlint:deprecation")
}
