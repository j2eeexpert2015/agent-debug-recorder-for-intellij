// The investigation events, the live view page (activity-app.js) and the HTML report writer: a copy of the Eclipse
// Agentic Debugger's report module, kept here so this project builds on its own. Plain Java, no IntelliJ classes, no
// runtime dependencies. Where it came from and what was changed: ORIGIN.md.

plugins {
    `java-library`
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.14.5"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Browser tests (tag "browser"): the live view page and the report in headless Chromium, the engine JCEF is built
    // on. installChromium downloads Chromium once into the Playwright cache (docs/testing/testing.md).
    testImplementation("com.microsoft.playwright:playwright:1.65.2")
}

tasks.withType<JavaCompile>().configureEach {
    // Same as the Eclipse module (maven.compiler.release 21); runs unchanged in the IDE's Java 25.
    options.release = 21
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnitPlatform {
        excludeTags("browser")
    }
}

// Installs only Chromium into the Playwright cache (the tests use nothing else). Playwright's own first start would
// download Chromium, Firefox and WebKit; the browser tests skip that (PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD) and depend on
// this task instead. A browser already in the cache is not downloaded again.
val installChromium = tasks.register<JavaExec>("installChromium") {
    description = "Installs Playwright's Chromium (only) for the browser tests."
    group = "verification"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "com.microsoft.playwright.CLI"
    args("install", "chromium")
}

// The browser tests, separate so the ordinary build never starts a browser (docs/testing/testing.md).
tasks.register<Test>("browserTest") {
    dependsOn(installChromium)
    environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
    description = "Runs the report module's browser tests in headless Chromium (Playwright)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("browser")
    }
    // the whole failure message in the console, not just "AssertionFailedError at line 268"
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
