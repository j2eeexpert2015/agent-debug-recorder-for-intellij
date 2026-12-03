# Local commands (Windows, one line each)

Repository: `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`. JDK 25 on `JAVA_HOME`. Gradle comes with the
repository (`gradlew.bat`); nothing else to install. The project builds on its own: the `report` module is part of it
(`report/ORIGIN.md`). What each test suite covers: `docs/testing/testing.md`.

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

Verifier report: `build\reports\pluginVerifier`. Zip: `build\distributions\agent-debug-recorder-for-intellij-<version>.zip`
(install with Settings > Plugins > ⚙ > Install Plugin from Disk…).

## 5. The plugin zip for your own IntelliJ IDEA (no tests)

Closes the sandbox first (both would use the hook port), then opens the folder with the zip:

`cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij & taskkill /f /im cef_server.exe 2>nul & powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -match 'idea-sandbox|Gradle Test Executor' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }" & call gradlew --stop & call gradlew buildPlugin && start "" build\distributions`

## 6. GitHub (`.github/workflows/build.yml`)

| When | Where | What |
|---|---|---|
| Push to a `work/<what>` branch | Windows | `regressionTest`, then the plugin zip `<version>-work.<run>` under the run's Artifacts |
| Push to `main` (a merged pull request) | Windows | The same, then a pre-release `v<version>-build.<run>` on the Releases page with the zip |
| By hand: Actions > Build > Run workflow | Windows, Linux or macOS; optionally the Plugin Verifier (Linux) | The same tests; the Verifier report under Artifacts |

Nothing goes to JetBrains Marketplace. The version in `gradle.properties` is the base; GitHub adds the run number. A
release (by hand, `main` only, Run workflow > release) keeps the plain version: docs/release/releasing.md.
