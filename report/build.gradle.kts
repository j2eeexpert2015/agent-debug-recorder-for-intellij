// The investigation events, the live view page (activity-app.js) and the HTML report writer: a copy of the Eclipse
// Agentic Debugger's report module, kept here so this project builds on its own. Plain Java, no IntelliJ classes, no
// runtime dependencies. Where it came from and what was changed: ORIGIN.md.

plugins {
    `java-library`
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.14.1"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Browser tests (tag "browser"): the live view page and the report in headless Chromium, the engine JCEF is built
    // on. The first run downloads the browser once into the Playwright cache (docs/testing.md).
    testImplementation("com.microsoft.playwright:playwright:1.64.0")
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

// The browser tests, separate so the ordinary build never starts a browser (docs/testing.md).
tasks.register<Test>("browserTest") {
    description = "Runs the report module's browser tests in headless Chromium (Playwright)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("browser")
    }
}
