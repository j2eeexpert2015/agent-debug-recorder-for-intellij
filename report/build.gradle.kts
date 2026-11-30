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
}

tasks.withType<JavaCompile>().configureEach {
    // Same as the Eclipse module (maven.compiler.release 21); runs unchanged in the IDE's Java 25.
    options.release = 21
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnitPlatform()
}
