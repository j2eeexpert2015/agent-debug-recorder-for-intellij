# Local commands (Windows, one line each)

Repository: `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`. Eclipse project (for the shared `report` module):
`C:\All_GitHub_Desktop\agentic-debugger-for-eclipse`. JDK 25 on `JAVA_HOME`. Gradle comes with the repository
(`gradlew.bat`); nothing to install.

## 1. Put the shared report module into the local Maven repository (once, and after it changes)

`cd /d C:\All_GitHub_Desktop\agentic-debugger-for-eclipse && call mvn -q -f report\pom.xml install -DskipTests`

## 2. Build and open a sandbox IntelliJ IDEA with the plugin (normal check of a delivery, no tests)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat runIde`

The first run downloads IntelliJ IDEA for the build (about 1–2 GB) and takes a while. The sandbox keeps its own
settings and projects under `.intellijPlatform\sandbox` (ignored by Git).

## 3. All tests and the Plugin Verifier (before a merge)

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat check verifyPlugin`

Reports: `build\reports\tests\test\index.html` and `build\reports\pluginVerifier`.

## 4. Build the installable zip

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && call gradlew.bat buildPlugin`

Result: `build\distributions\agent-debug-recorder-for-intellij-0.1.0.zip` (install with Settings > Plugins > ⚙ >
Install Plugin from Disk…).
