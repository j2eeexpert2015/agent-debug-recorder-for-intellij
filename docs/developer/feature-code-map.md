# Feature-to-code map

For each feature of [features.md](../user/features.md) (same IDs, same order): the classes and files, settings, tests,
design notes and what else must change with it. Read the feature's row here before changing its code. Java packages are
under `org.learningfromexperience.agentdebugrecorder` (plugin) and `org.learningfromexperience.agentdebug.report`
(report module); paths below drop those prefixes.

## 1. Architecture

```
 Claude Code ──MCP──► IntelliJ IDEA's MCP server ──► IntelliJ's debugger ──► your program
      │                                                     │
      │ hooks (HTTP, 127.0.0.1, token)                      │ listeners (session, pause, breakpoints, launch, build)
      ▼                                                     ▼
 hooks/HookServer ──► recording/RecorderService (one per project, one background thread) ◄── debugger/*, launch/*
                                   │  report events (ReportEvent)
                     ┌─────────────┴──────────────┐
                     ▼                            ▼
      report: ActivityStore ──► ui/ActivityPanel (JCEF)      report: HtmlReportWriter ──► debug-reports/*.html
              (live view: tool window, editor tab, window)
```

The plugin only listens (features G1, G6): listeners hand over and return; `RecorderService` does all work on its own
thread; failures are logged, never thrown back into IntelliJ.

| Module | Where | What |
|---|---|---|
| Plugin | `src/main/java`, `src/main/resources` | IntelliJ side: listeners, hook receiver, recorder, setup, UI, settings. Java only |
| Report | `report/` (Gradle subproject, plain Java 21) | Events, live view page (`activity-app.js`/`.css`), HTML report writer. **A copy of the Eclipse plugin's `report` module**; every local change is listed in `report/ORIGIN.md`, and fixes to shared parts should be offered back to Eclipse. Paths such as `docs/design/activity-layout.md` named in its comments are the Eclipse repository's |
| Tests | `src/test`, `report/src/test` | Unit (JUnit 5), platform (`BasePlatformTestCase`, Vintage), browser (Playwright, Chromium). [testing.md](../testing/testing.md) |
| Build and CI | `build.gradle.kts`, `.github/workflows/build.yml`, `.github/scripts/update_plugins_xml.py` | Gradle tasks, CI on Windows, pre-releases and releases. [releasing.md](../release/releasing.md) |

`plugin.xml` (`src/main/resources/META-INF`) declares every listener, service, action, extension and registry key named
below. Texts are in `messages/AgentDebugRecorderBundle.properties` (each key once, U-62).

## 2. Features

### A. Install, update, uninstall

| ID | Code and files | Tests | Also change |
|---|---|---|---|
| A1, A2 | `.github/workflows/build.yml` (input `release`), `.github/scripts/update_plugins_xml.py`, `gradle.properties` (`version`) | CI step "Write updatePlugins.xml" on every build | README Install, `docs/release/releasing.md` |
| A3 | `build.gradle.kts` (`changeNotes`, `changelog { }`), `CHANGELOG.md` | `gradlew getChangelog` | `docs/release/releasing.md` (`patchChangelog`) |
| A4 | `build.gradle.kts` (`sinceBuild = "262"`, no `untilBuild`), `runIde263` | Plugin Verifier (by hand on GitHub) | README Requirements |
| A5 | `actions/RemoveClaudeCodeSetupAction` | SET-08 | README Uninstall |

### B. Agent setup (Claude Code)

| ID | Code and files | Settings | Tests | Design notes |
|---|---|---|---|---|
| B1 | `actions/SetUpClaudeCodeAction`, `setup/ClaudeSetupFlow` (background work, dialog), `setup/ClaudeSetupDialog` (with `ui/WrappedLabel`; its summary from `setup/SetupSummary`, pure), `setup/ClaudeHookSettings` (merge rules), `setup/SettingsFile` (read, write in one step), `setup/StrictJson`, `hooks/HookConfig` (the wanted entries: events, matcher `^(mcp__idea__.*\|Bash)$`) | `ClaudeSetupState.serverName` | SET-01…SET-21 (`ClaudeHookSettingsTest`, `SettingsFileTest`, `StrictJsonTest`), SET-29…SET-31 (`SetupSummaryTest`) | `docs/design/research/agent-setup.md` |
| B2 | `setup/GitExclude` | | SET-17 (`GitExcludeTest`) | same |
| B3 | `setup/DebugSkill`, template `src/main/resources/claude/agent-debug-recorder/SKILL.md`, `hooks/SkillReminder`, `hooks/HookServer.skillAnswer`, `RecorderService.skillAsked` | `installSkill`, `launchWaitMinutes`, `readyWaitMinutes`, `buildFirst` | U-47…U-49, U-53, U-67 (`DebugSkillTest`) | `docs/design/research/launch-timeout.md`, `router-mode.md` |
| B4 | `actions/RemoveClaudeCodeSetupAction`, same `setup/*` | | SET-08 | |
| B5 | `actions/CopyClaudeHookConfigAction`, `hooks/HookConfig` | | via B1's entries | |
| B6 | `startup/RecorderStartupActivity` (hooks, and since REC-124 an older skill: `ClaudeSetupService.skillState`), `hooks/HookServer` (saved port taken) | | SET-24, SET-26 | `docs/design/research/agent-lifecycle.md` |
| B8 | `actions/CheckClaudeSetupAction`, `setup/ClaudeSetupFlow.check`, `setup/ClaudeSetupService.check`, `setup/SetupCheck` (the verdict and lines, pure), `setup/SetupCheckDialog` | | SET-25…SET-28 | STATUS REC-124 |
| B7 | `recording/SilenceHints` (when), `RecorderService.hintIfNothingFromAgent`, `hintIfNoDebuggerCalls`; `ClaudeSetupService.lastHook`, `inspect`; bundle keys `hint.*` | | U-69, R-30 | `claude/intellij-setup-review.md` (Project), point 3 |

### C. What is recorded

| ID | Code and files | Tests | Design notes |
|---|---|---|---|
| C1 | `recording/RecorderService` (`hook()`, investigations by `session_id`), `hooks/HookServer` (routing by `cwd`), `hooks/HookEvents`, `hooks/HookEvent`, `hooks/HookProtocol` | R-06, U-14 | `docs/design/research/claude-code-hook-payloads.md` |
| C2 | `recording/Steps` (titles, kinds of IntelliJ's MCP tools), `recording/ToolName`, `RecorderService` (PreToolUse opens, PostToolUse completes) | U-23…U-27, U-30, U-60, R-02 (`StepsTest`, `RecorderServiceTest`, fixture in `src/test/resources/fixtures`) | |
| C3 | `recording/RouterCall` | U-56…U-59, R-28 | `docs/design/research/router-mode.md` |
| C4, C4a | `hooks/HookConfig.AGENT_TOOLS` (matcher), `RecorderService` (tool hooks), `Steps.plainTitle` (Bash, PowerShell, Monitor, Read, Grep, Glob); report `activity-app.js` `isShell`, `isLocal` | U-51, U-68, SET-19, R-26; browser BR-14, BR-24 | |
| C4b | `hooks/HookConfig.AGENT_TOOLS` (Edit, Write, MultiEdit, NotebookEdit), `Steps.plainTitle` (editing tools, `replace_text_in_file`), `Steps.changedByCommand` (Claude Code's note in a command's result, technical line `Changed:`); report `ActivityKinds.EDIT`, `activity-app.js` `AK_EDIT`, `akind` 'ed', `.ak-ed` | U-74, SET-19; CF-01 | `claude/recorder-findings-from-course-runs.md` (Project) |
| C5 | `debugger/DebugSessionTracker`, `debugger/DebugSessionWatcher` (extension point), `java/JvmPauseWatcher`, `java/JavaFrameNamer`, `debugger/FrameNamer` | R-01, R-07…R-09, U-20…U-22, U-29 | `docs/design/research/pause-method-name.md` |
| C6 | `java/JvmPauseWatcher` (stack, variables through JDI), `java/KnownValues` | J-01…J-03, U-31, U-34, U-35 | same |
| C7 | `debugger/BreakpointTracker`, `RecorderService` (merge into the agent's call) | U-32, U-33, R-04, R-10, R-12; browser BR-05 | |
| C8 | `launch/LaunchListener`, `launch/BuildListener`, `launch/IndexingListener`, `recording/LaunchActivityTracker` | R-11, R-23…R-25 | `docs/design/research/launch-timeout.md` |
| C9 | `RecorderService` (Stop hook's `last_assistant_message`), `recording/RecordingLimits` (20 000 characters) | U-28, U-36, R-13, R-14, R-27 | |
| C10 | `recording/AgentLifecycle` (reducer), `RecorderService.agentLifecycle()`, page status line in `activity-app.js` | U-37; BR-08, BR-13, BR-14 | `docs/design/research/agent-lifecycle.md` |
| C11 | `RecorderService` (`close()`, `stopRecording()`, SessionEnd, 5-minute open calls), `Steps` (`STOP_RECORDING`, `RECORDING_OFF`, `endedTitle`) | R-05, R-21, R-22, R-29 | |

### D. Live view

| ID | Code and files | Settings | Tests |
|---|---|---|---|
| D1 | `ui/RecorderToolWindowFactory`, `ui/ToolWindowView`, `ui/RecorderStatusPanel` (strip, Recent reports, Turn on), `ui/ActivityPanel` (JCEF, `ActivityApp.shell/update`, `window.adAction` → `JBCefJSQuery`) | registry `agent.debug.recorder.show.tool.window.on.start` (true) | UI-01 |
| D2 | `ui/LiveView`, `actions/OpenInEditorAction`, `ui/RecordingVirtualFile`, `ui/RecordingFileEditor`, `ui/RecordingFileEditorProvider`, `ui/RecordingFileIconProvider`; `actions/OpenInSeparateWindowAction`, `ui/LiveViewWindow` (`FrameWrapper`) | registry `agent.debug.recorder.open.on.start` (false) | UI-01; `docs/design/research/live-view-placement.md`, `live-view-window.md` |
| D3, D4, D6, D7, D9 | report: `activity/ActivityApp` (page shell, fonts), `activity/ActivityStore`, `activity/ActivityPage`, `activity/FlowPage`, `activity/SequencePage`, resources `activity-app.js`, `activity-app.css` | | BR-04, BR-06, BR-09, BR-10, BR-16…BR-20, BR-22 (`ActivityBrowserTest`) |
| D5 | report: `IdeLook`, `activity-intellij.css` (IntelliJ-only styling, loaded after the shared CSS), `activity/fonts/` | | BR-12, `IdeLookTest` |
| D8 | `AgentDebugRecorderIcons`, `ui/ToolWindowIcon`, `src/main/resources/icons/**`, `AgentDebugRecorderIconMappings.json`, `META-INF/pluginIcon*.svg`, the Tools menu group's `icon` in `plugin.xml` | | U-54, U-55, U-61, U-63…U-66 (`IconFilesTest`, `ToolWindowIconTest`); `docs/design/branding.md` |
| D10 | `ui/LiveViewUpdates` (built once, background thread, `stale`), `ui/ActivityPanel.refresh` (hidden: nothing; hands over only), `SCRIPT_URL` (no `getURL()`) | | U-70 | |
| D11 | report: `activity-app.js` `tlTitle`, `tlOpen`, `srcLink` (in `callRow`); `ui/ActivityPanel.action` ("openSource", "open") | | BR-30 | STATUS REC-126 |
| D12 | `recording/RecorderService.close`, `leave` (the end event carries the report file) | | R-01, R-06 | STATUS REC-127 |

### E. HTML report

| ID | Code and files | Tests |
|---|---|---|
| E1 | report: `HtmlReportWriter`, `ReportFiles`, `AsyncReportRecorder`, `CompositeReportRecorder`; `RecorderService` (writes at each answer and at the end) | R-01, R-03, `HtmlReportWriterTest`, `ReportFilesTest` |
| E2 | report: `ReportReplay`, `activity-app.js` (replay controls) | HW-U6 |
| E3 | `ui/RecentReports`, `actions/OpenReportsFolderAction`, notification in `RecorderService` | UI-02, UI-03 (`RecentReportsTest`) |
| E4 | `RecorderService` | R-03 |
| E5 | report: `ActivityPage` (mode `RECORDED`), `activity-app.js` | BR-03, BR-15 |
| E6 | report: `ActivityPage.waitingForYou`, `took`; `SequencePage.timeline`, `model`; `activity-app.js` `waitedForYou` | SQ-U7, BR-23 |
| E7 | report: `activity/ActivityKinds` (kind, title, label), `SequencePage.timeline` (rows, gap text, `NO_CALL_SHOWN_SECONDS`); `activity-app.js` `akind`, `dtitle`, `akLabel`, `callRow`, `rows` (gap rows); `activity-app.css` (`.ak-*`, `.akl`); `debugger/BreakpointTracker.describe` ("(doesn't pause)") | SQ-U8, AK-U1, BR-25 |
| E8 | `src/main/resources/claude/agent-debug-recorder/SKILL.md` ("Your final answer"), `recording/CauseSource` (`firstRef`, `pick`/`pickIndex`, `allRefs`, `analysis`: lines at the root-cause place as `analysis.source`, the line at each place named as `analysis.refs`), `RecorderService.answered` (`answerAnalysis`), `ui/ActivityPanel.action` ("openSource", "copyText"), `ui/SourceOpener`; report: `activity-app.js` `fixVerify`, `fvParts`, `fvWithLines`, `fvFix`, `fvWhat`, `fvWords`, `fvReqs`, `fvBgAnswer`, `fvNamed`, `fvChecked`, `fvCmdItem`, `tlReq` (Timeline rows, `callRow`), `fvRepro`, `fvLinks`, `fvGo`, `fvCopy`; `activity-app.css` `.fv*`, `pre.fvdiff`, `.fvreq`, `.fvm*`, `.fvbody`, `a.srcl` | | U-71, U-72, BR-26, BR-27, BR-28 | `claude/fix-and-verify-design.md` (Project) |
| E27 | `src/main/resources/claude/agent-debug-recorder/SKILL.md` ("Your final answer", In short and What happened), `ui/SourceOpener` (`member:`, `declarationLine`); report: `activity-app.js` `pvPicture`, `pvSplit` (`pvCompare`, `pvSteps`, `pvPath`), `pvDraw`, `pvValueTag`, `pvTestTag`, `pvChangeTag`, `pvKnown`, `fvNames`, `pvSource` and `pvRefs` (code before the change); `activity-intellij.css` (`.pv…`). The table's column names are in the skill, `pvCompare` and U-113: change them together |
| E9 | report: `activity-app.js` `tlChecks`, `tlEval`, `tlParts`, `tlOperands`, `tlShort`, `tlChecksBox` (in `callRow`); `activity-app.css` `.tlchk` | | BR-29 | STATUS REC-125 |
| E10 | report: `ActivityPage.debugged`, `Debugged`, `firstAnswer`, `finishTimes` (banner in `report`, `markdown`, Agent details in `head`); `activity-app.js` `firstAnswer`, `waitedForYou(upTo)`, `endNotice` | | SQ-U9, BR-31 | STATUS REC-131 |
| E11 | `RecorderService` (`backgroundTasks`, `backgroundEnded`, `agentStopped`, `answered(at, interim)`), `Steps.backgroundTaskId`, `Steps.endedTaskId`, `Steps.MESSAGE_INTERIM`; report: `ActivityPage.firstAnswer`, `waitingForTask`, `SequencePage` (gap label); `activity-app.js` `firstAnswer`, `msgOf` (`interim`), `msgRow` | | U-75, R-31, CF-02 | STATUS REC-132 |
| E12 | report: `ActivityPage.mcpMode`, `McpMode`, `banner`, `debuggedBy` (chip "IntelliJ MCP", line); plugin: `Steps.addRoutedLines` (the `Called through:` line it reads) | | CF-03 | STATUS REC-133 |
| E13 | `RecorderService.agentLifecycle` (`permissionAskedAt`), `RecorderService.permissionWaitMs`, `Steps.permissionTitle`, `Steps.PERMISSION_WAIT`; report: `ActivityPage.permissionWaitMs` (in `took`, `debugged`), `activity-app.js` `waitedForYou` | | U-76, R-18, R-32, CF-04 | STATUS REC-134 |
| E14 | report: `ActivityPage.refusalCause`, `refusalSummary`, `banner` (tooltip), `debuggedBy` | | CF-05 | STATUS REC-135 |

### F. Control

| ID | Code and files | Settings | Tests |
|---|---|---|---|
| F1 | `actions/StopRecordingAction`, `ui/ActivityPanel` (`stopRecording`), `RecorderService.stopRecording()`, `activity-app.js` (`ijTools`, `recStopped`) | | R-21, BR-18, BR-22 |
| F2 | `ClaudeSetupState.recording`, `RecorderService.recordingOn(boolean)` (the `hook()` gate), `ui/RecorderStatusPanel` (Turn on), `ui/ToolWindowIcon` (OFF) | `recording` (true) | R-29, U-61 |
| F3 | `settings/RecorderSettingsConfigurable` (`TitledSeparator` sections, wrapping comments) | all of `ClaudeSetupState` | manual |

### G. Safety and privacy

| ID | Code and files | Settings | Tests |
|---|---|---|---|
| G1, G6 | All listeners (`debugger/*`, `launch/*`), `RecorderService` (single thread) | | all R tests |
| G2 | `hooks/HookServer` (JDK `HttpServer`, 127.0.0.1, token, body limit) | port and token in `agentDebugRecorder.xml` (not roaming) | H-01, H-02, U-14 (`HookServerTest`) |
| G3 | report: `Redaction` | | `AsyncReportRecorderTest` |
| G4 | `hooks/CaptureRedaction` | registry `agent.debug.recorder.capture.hooks` (false) | C-01…C-03 |
| G5 | `hooks/HookServer` | registry `agent.debug.recorder.receiver.enabled` (true) | `RuntimeCheckTest` |

## 3. Recipes

**A new IntelliJ MCP tool gets a title.** `recording/Steps` (title and kind, by tool name and input); the router form
works by itself through `RouterCall`. Tests in `StepsTest` (U-24 style); if the tool launches or waits, also the launch
handling in `RecorderService` and an R test. Update features C2.

**A change to the live view or the report page.** The page is the report module's (`activity-app.js`, `.css`). First
check whether the Eclipse plugin has the same code (`report/ORIGIN.md`): a change to a shared part goes into
`ORIGIN.md` with its reason; IntelliJ-only styling goes into `activity-intellij.css`. Mockup first (old vs new) for
anything visible. Browser test in `ActivityBrowserTest` (BR-xx); check the editor-tab sizes of BR-04.

**A new setting.** A field in `ClaudeSetupState.Settings` (per project, workspace file) with a default; a control and
a short comment in `RecorderSettingsConfigurable` (texts in the bundle); Reset to Defaults; features F3 and the table
below; README if users need to know.

**A new hook event from Claude Code.** `hooks/HookConfig` (the wanted entries; old setups are offered an update, B6),
`hooks/HookEvents`/`HookEvent` (parsing, U-27 style), `RecorderService.hook()`; research note first under
`docs/design/research/` with the payload as Claude Code documents it.

**A new action.** A class in `actions/` (`DumbAwareAction`, `ActionUpdateThread.BGT`), its entry in `plugin.xml`
(group and icon), texts `action.<id>.text/description` in the bundle, an icon pair under `icons/` with `_dark`
(IconFilesTest checks the pairs).

## 4. Settings and files

| What | Where | Default | Feature |
|---|---|---|---|
| Record agent debugging in this project | `ClaudeSetupState.recording` (`.idea/workspace.xml`, component `AgentDebugRecorderClaudeSetup`) | on | F2 |
| Install the debugging skill | `ClaudeSetupState.installSkill` | on | B3 |
| Wait for a slow debug launch (minutes) | `ClaudeSetupState.launchWaitMinutes` (1–15) | 5 (3 before REC-116) | B3 |
| Wait for the program to be ready (minutes) | `ClaudeSetupState.readyWaitMinutes` (1–30) | 5 | B3 |
| Fix attempts before the agent stops | `ClaudeSetupState.fixAttempts` (1–5), the skill's `{{FIX_ATTEMPTS}}` (REC-227) | 3 | B3 |
| Show a picture of what happened in the Conclusion | `ClaudeSetupState.conclusionPicture`, the skill's `{{#PICTURE}}` and `{{^PICTURE}}` parts, `CauseSource.withPicture` (analysis `picture:false`), page `pvParts` (REC-237) | on | B3 |
| Build the project before debugging | `ClaudeSetupState.buildFirst` | off | B3 |
| MCP server name | `ClaudeSetupState.serverName` | `idea` | B1 |
| Hook receiver port and token | `agentDebugRecorder.xml` (application, not roaming), `HookServer` | free port, random token | G2 |
| Hook receiver on | registry `agent.debug.recorder.receiver.enabled` (restart) | true | G5 |
| Capture files | registry `agent.debug.recorder.capture.hooks` → `debug-reports/capture/claude-hooks-<date>.jsonl` | false | G4 |
| Open the editor tab when a recording starts | registry `agent.debug.recorder.open.on.start` | false | D2 |
| Show the tool window when a recording starts | registry `agent.debug.recorder.show.tool.window.on.start` | true | D1 |
| Hooks | `<project>/.claude/settings.local.json` (personal, excluded from git) | written by Set Up | B1, B2 |
| Debugging skill | `<project>/.claude/skills/agent-debug-recorder/SKILL.md` (`intellij-debugging` before 0.5.10) | written by Set Up | B3 |
| Reports | `<project>/debug-reports/*.html` | | E1 |
| Limits (open call 5 min, message 20 000 characters, …) | `recording/RecordingLimits` | | C9, C11 |
