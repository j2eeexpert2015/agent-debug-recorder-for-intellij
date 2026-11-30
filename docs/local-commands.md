# Local commands (Windows, one line each)

Repository: `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`. JDK 25 on `JAVA_HOME`. Gradle comes with the
repository (`gradlew.bat`); nothing else to install. The project builds on its own: the `report` module is part of it
(`report/ORIGIN.md`).

## 1. Build and open a sandbox IntelliJ IDEA with the plugin (normal check of a delivery, no tests)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat runIde`

The first run downloads Gradle and IntelliJ IDEA for the build (about 1–2 GB) and takes a while. The sandbox keeps its
own settings and projects under `.intellijPlatform\sandbox` (ignored by Git).

## 2. All tests and the Plugin Verifier (before a merge)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat check verifyPlugin`

Reports: `build\reports\tests\test\index.html`, `report\build\reports\tests\test\index.html` and
`build\reports\pluginVerifier`.

## 3. Only the report module's tests

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat :report:test`

## 4. Build the installable zip

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat buildPlugin`

Result: `build\distributions\agent-debug-recorder-for-intellij-0.1.0.zip` (install with Settings > Plugins > ⚙ >
Install Plugin from Disk…).
