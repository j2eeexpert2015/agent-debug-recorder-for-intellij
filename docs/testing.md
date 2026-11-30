# Testing

How the project is tested, which command runs what, and what is still checked by hand. Plan and catalogue:
`docs/architecture-review-dialogue.md` Section 10 (decisions in Section 8). Commands: `docs/local-commands.md`.

## Suites

| Suite | What | Command (from the repository folder) | Runs in | When |
|---|---|---|---|---|
| Fast | Plain Java tests of the plugin (JUnit 5): setup merge rules, settings file, git exclude, hook parsing, routing, steps | `gradlew.bat fastTest` | Seconds, no IDE | During work, every delivery |
| Plugin, all | Fast tests **plus** the IntelliJ platform tests (`BasePlatformTestCase`, JUnit Vintage engine) | `gradlew.bat test` | About a minute; starts a headless IntelliJ test application | Every delivery |
| Report | The `report` module's own tests (JUnit 5), Eclipse recordings included | `gradlew.bat :report:test` | Seconds | Every delivery |
| Browser | The live view page and the HTML report in headless Chromium (Playwright for Java, tag `browser`) | `gradlew.bat :report:browserTest` | About a minute; the first run downloads Chromium once (about 150 MB, Playwright cache in the user folder) | Every delivery, before a merge |
| Regression | All of the above | `gradlew.bat regressionTest` | A few minutes | Before handing a delivery back, before a merge |
| UI (planned) | IntelliJ Starter + Driver: the sandbox IDE with the plugin, end to end (decision D8: test code in Kotlin) | `gradlew.bat testUi` (not yet) | Minutes | Before a release |
| Packaging | Plugin zip and Plugin Verifier | `gradlew.bat buildPlugin verifyPlugin` | Minutes | Before a merge |

`gradlew.bat check` (the template's task, used by GitHub's Build workflow) runs `test` and `:report:test`, not the
browser tests.

A failed or missing browser makes `:report:browserTest` fail; nothing is skipped silently. The only test skipped on
purpose is `SettingsFileTest.refusesSymbolicLink` on Windows machines that don't allow creating symbolic links, and
`GitExcludeTest.trackedByGit` when git is not installed; JUnit reports both as skipped with the reason.

## Test catalogue for Set Up Claude Code

All with a fake port and token. Classes in `src/test/java/.../setup` and `.../hooks`.

| ID | Behaviour | Test |
|---|---|---|
| SET-01 | No file (or a blank one): created with the five recorder hooks | `ClaudeHookSettingsTest.missingFile`, `blankFile` |
| SET-02 | Everything else stays: permissions, env, unknown settings, big numbers, other hooks, their order | `ClaudeHookSettingsTest.keepsEverythingElse` |
| SET-03 | Set up twice: nothing written the second time | `ClaudeHookSettingsTest.idempotent` |
| SET-04 | A group shared with someone else's handler: only ours goes; other products' HTTP hooks are never ours | `mixedGroup`, `othersAreNotOurs` |
| SET-05/06 | Port changed: NEEDS_UPDATE; update replaces ours only, no doubles | `portChanged` |
| SET-07 | Token changed: replaced; never shown in the change list | `tokenChangedAndNeverShown` |
| SET-08 | Remove: only ours, file never deleted, second remove changes nothing | `removeIsIdempotent`, `removeOnlyOurs` |
| SET-09/10 | Broken JSON or shapes we can't merge into: nothing written, a reason given; odd entries elsewhere left alone | `refusesWhatItCannotMergeSafely`, `leavesOddEntriesAlone`, `StrictJsonTest.*` |
| SET-11 | Numbers, Unicode and key order survive | `StrictJsonTest.keepsEverything` |
| SET-13 | Write in one step; changed after the preview: nothing written | `SettingsFileTest.replacesUnchangedFile`, `refusesWhenChangedSinceRead` |
| SET-15 | Created or deleted by someone else after the preview: left alone | `refusesWhenCreatedSinceRead`, `refusesWhenDeletedSinceRead` |
| SET-16 | Too large, not UTF-8, symbolic link: refused | `refusesLargeFile`, `refusesInvalidUtf8`, `refusesSymbolicLink` |
| SET-17 | Kept out of git through `.git/info/exclude`, added once; tracked file detected | `GitExcludeTest.*` |
| SET-19 | Only IntelliJ's MCP server's tools; old `mcp__.*` paste replaced | `HookConfigTest.*`, `serverNameAndLegacyPaste` |
| SET-21 | Server names that would need escaping are refused | `HookConfigTest.serverNamesAreChecked` |
| U-14 | Hooks from a folder not open in the IDE are never given to another project (D2) | `HookEventsTest.*` |
| BR-01/02 | Report and live view render in Chromium without errors; typed text never becomes HTML or script | `ActivityBrowserTest` |
| BR-03 | A recorded (IntelliJ) investigation shows no "Eclipse" text in the report or the live view | `ActivityBrowserTest.recordedModeSaysNothingAboutEclipse` |

## Test catalogue for recording (drop 2)

| ID | Behaviour | Test |
|---|---|---|
| R-01 | A pause is named from the Java code (not `unknown`); thread by name; capture off by default | `RecorderServiceTest.testDebuggerAndHookEventsBecomeOneInvestigationWithReport` |
| R-02 | Replay of the 1 Dec capture (sanitized fixture): conclusion, Finished, effort, call order, kinds, error text, duration | `RecorderServiceTest.testReplayOfTestBGivesTheAgentsConclusionAndTheCallsInOrder` |
| R-03 | Nothing debugged: no report, the live view says so | `testNoReportWithoutDebugging` |
| R-04 | The same breakpoint change twice is one step; started by you is always reported | `testRepeatedBreakpointChangeIsOneStep` |
| R-05 | Quiet period ends the recording; a call with no reply is closed as outcome unknown | `testQuietPeriodEndsTheRecording` |
| R-07 | In a Java session the method comes from the running program (JVM); the step says so | `testMethodFromTheRunningProgram` |
| R-08 | The JVM's report arriving just after the pause is still used (short wait) | `testPauseWaitsBrieflyForTheJvm` |
| R-09 | No source names the method: the step says why | `testMethodNotFoundSaysWhy` |
| U-20 | A resolved method name wins over the frame text | `StepsTest.resolvedMethodWins` |
| U-21 | Thread name without the JVM state | `StepsTest.threadNameWithoutState` |
| U-22 | The frame text is kept as a technical line | `StepsTest.pauseDetailsKeepFrameText` |
| U-23 | Kinds of IntelliJ's MCP tools | `StepsTest.kindCatalogue` |
| U-24 | Plain titles of IntelliJ's MCP tools | `StepsTest.plainTitles` |
| U-25 | JSON results per field; long variable trees kept | `StepsTest.resultLinesPerField` |
| U-26 | Error and interruption of a failed call | `StepsTest.failedCallDetails` |
| U-27 | Newer payload fields: error, is_interrupt, duration_ms, prompt_id, effort, last_assistant_message | `HookEventsTest.parsesNewerFields` |
| U-28 | Conclusion limit 4000 characters with a visible marker | `RecordingLimitsTest.conclusionLimit` |
| U-29 | JVM names: lambdas, inner classes, constructors | `StepsTest.jvmNames` |

Not automated yet: `JvmPauseWatcher` against a real Java debug session (needs the UI test suite or a manual run).

The fixture `src/test/resources/fixtures/claude-hooks-2026-12-01.jsonl` is the 1 Dec capture without
`transcript_path`, `scratchpad_dir`, `background_tasks` and `session_crons` (they hold the OS user name or nothing
the recorder uses).
| M0 | The IDE's Java runtime includes `jdk.httpserver` (decides D10) | `RuntimeCheckTest` |

## Checked by hand (not automated yet)

The dialog itself, the notification texts, and Claude Code actually sending hooks after setup. Steps:
`docs/handoff.md`, "Manual check of Set Up Claude Code". The UI suite (Starter + Driver) will take over the dialog
and menu parts.
