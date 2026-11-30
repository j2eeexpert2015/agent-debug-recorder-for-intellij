# Local commands (Windows, one line each)

Repository: `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`. JDK 25 on `JAVA_HOME`. Gradle comes with the
repository (`gradlew.bat`); nothing else to install. The project builds on its own: the `report` module is part of it
(`report/ORIGIN.md`). What each test suite covers: `docs/testing.md`.

## 1. Build and open a sandbox IntelliJ IDEA with the plugin

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat runIde`

The first run downloads Gradle and IntelliJ IDEA for the build (about 1–2 GB) and takes a while. The sandbox keeps its
own settings and projects under `.intellijPlatform\sandbox` (ignored by Git).

## 2. Fast tests (plain Java, seconds)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat fastTest :report:test`

## 3. All automatic tests (plugin, platform, report, browser)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat regressionTest`

The first run downloads Chromium for the browser tests once. Reports: `build\reports\tests\test\index.html`,
`report\build\reports\tests\test\index.html`, `report\build\reports\tests\browserTest\index.html`.

## 4. Before a merge: all tests, the Plugin Verifier and the zip

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat regressionTest verifyPlugin buildPlugin`

Verifier report: `build\reports\pluginVerifier`. Zip: `build\distributions\agent-debug-recorder-for-intellij-0.1.0.zip`
(install with Settings > Plugins > ⚙ > Install Plugin from Disk…).
