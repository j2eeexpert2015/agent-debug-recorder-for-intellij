import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

rootProject.name = "agent-debug-recorder-for-intellij"

pluginManagement {
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.21"
        id("org.jetbrains.changelog") version "2.5.0"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.20.1"
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    // Configure all projects' repositories
    repositories {
        mavenCentral()

        // The shared report module of the Eclipse project (org.learningfromexperience:agentic-debugger-report), installed
        // with "mvn -f report\pom.xml install" until it is published to Maven Central. Only this group comes from here.
        mavenLocal {
            content {
                includeGroup("org.learningfromexperience")
            }
        }

        // IntelliJ Platform Gradle Plugin Repositories Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-repositories-extension.html
        intellijPlatform {
            defaultRepositories()
        }
    }
}
