# Testing

How the project is tested, which command runs what, and what is still checked by hand. Plan and catalogue:
`docs/developer/architecture-review-dialogue.md` Section 10 (decisions in Section 8). Commands: `docs/developer/local-commands.md`.

## Suites

| Suite | What | Command (from the repository folder) | Runs in | When |
|---|---|---|---|---|
| Fast | Plain Java tests of the plugin (JUnit 5): setup merge rules, settings file, git exclude, hook parsing, routing, steps | `gradlew.bat fastTest` | Seconds, no IDE | During work, every delivery |
| Plugin, all | Fast tests **plus** the IntelliJ platform tests (`BasePlatformTestCase`, JUnit Vintage engine) | `gradlew.bat test` | About a minute; starts a headless IntelliJ test application | Every delivery |
| Report | The `report` module's own tests (JUnit 5), Eclipse recordings included | `gradlew.bat :report:test` | Seconds | Every delivery |
| Browser | The live view page and the HTML report in headless Chromium (Playwright for Java, tag `browser`) | `gradlew.bat :report:browserTest` | About a minute; `:report:installChromium` (run first by the task) downloads only Chromium once (Playwright cache in the user folder) | Every delivery, before a merge |
| Regression | All of the above | `gradlew.bat regressionTest` | A few minutes | Before handing a delivery back, before a merge |
| UI (planned) | IntelliJ Starter + Driver: the sandbox IDE with the plugin, end to end (decision D8: test code in Kotlin) | `gradlew.bat testUi` (not yet) | Minutes | Before a release |
| Packaging | Plugin zip and Plugin Verifier | `gradlew.bat buildPlugin verifyPlugin` | Minutes | Before a merge |

`gradlew.bat check` (the template's task) runs `test` and `:report:test`, not the browser tests. GitHub's Build
workflow runs `regressionTest` on Windows for every push to `main` or a `work/` branch (docs/developer/local-commands.md, 6).

The plugin's own tests run without an embedded browser (JCEF switched off for `:test`, 1 Dec 2026): the live view's
page is tested in Chromium instead, and a hang stops `:test` after 15 minutes with an error.

A failed or missing browser makes `:report:browserTest` fail; nothing is skipped silently. A browser test failure prints
its whole message in the console (the task logs failures in full); when the tab bar is missing, BR-04, BR-06 and BR-07
say why (script errors, whether the page holds the tabs script, the page state) instead of timing out on a click. The only test skipped on
purpose is `SettingsFileTest.refusesSymbolicLink` on Windows machines that don't allow creating symbolic links, and
`GitExcludeTest.trackedByGit` when git is not installed; JUnit reports both as skipped with the reason.

## Test catalogue for Set Up Agent Recording (Claude Code)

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
| BR-04 | At the editor-tab sizes 510×418, 1023×418, 1363×618, 1580×730, 1918×968: no sideways scrolling, no cut-off status, time or title; the conclusion first; Markdown tables as tables. Screenshots in `report/build/screenshots` | `ActivityBrowserTest.editorTabSizes` |
| UI-01 | The live view's editor tab opens only the recorder's own file, one per project | `RecordingFileEditorProviderTest` |
| UI-02 | REC-305: Open in Editor opens the recorder's own editor, and the file counts as open (that a second click adds no tab is checked by hand) | `RecordingFileEditorProviderTest.testOpenInEditorOpensTheRecordersTab` |
| SP-01 | REC-305: the settings page opens with all seven hints; a long hint has a width at which it wraps | `RecorderSettingsPageTest` |

**Checking the look by hand.** `docs/developer/tools/ide-view-simulator.html` shows a report inside a drawn IntelliJ window at laptop, Full HD or QHD size: Load a report, then double-click the tab to maximize, or Split editor. The page size it shows is the one BR-04 tests.

## Test catalogue for recording (drop 2)

| ID | Behaviour | Test |
|---|---|---|
| R-01 | A pause is named from the Java code (not `unknown`); thread by name; Claude's answer writes the report (D12: kept after Stop Recording), with "When Claude answered: program paused at ..."; capture off by default | `RecorderServiceTest.testDebuggerAndHookEventsBecomeOneInvestigationWithReport` |
| R-02 | Replay of the 1 Dec capture (sanitized fixture): Claude's answer as a message, effort, call order, kinds, error text, duration, "program ended" at the answer | `RecorderServiceTest.testReplayOfTestBGivesTheAgentsConclusionAndTheCallsInOrder` |
| R-03 | Nothing debugged: no report, no program status step | `testNoReportWithoutDebugging` |
| R-04 | The same breakpoint change twice is one step | `testRepeatedBreakpointChangeIsOneStep` |
| R-05 | A call with no reply for 5 minutes is closed as outcome unknown; nothing ends the recording but Claude | `testCallWithNoReplyIsClosed` |
| R-06 | Your reply in the same Claude conversation continues the investigation (the pause between the turns is kept); a prompt from another conversation closes it (Finished, Claude's answers) and the new one starts with the program's state | `testReplyContinuesAndAnotherConversationStartsANewOne`  (D12: the closed one keeps its report)|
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
| U-28 | Conclusion and message limit 20 000 characters (4000 until v0.3-38e), cut at a line end and never inside a code block, with a visible marker | `RecordingLimitsTest.conclusionLimit` |
| U-29 | JVM names: lambdas, inner classes, constructors | `StepsTest.jvmNames` |
| R-07 | (v0.3-9) also: call stack joined with " < " and the variables table in the pause | `testMethodFromTheRunningProgram` |
| R-10 | The agent's breakpoint call and IntelliJ's "added"/"changed" are one step; a change outside a call stays its own step | `testBreakpointCallAndItsObservationsAreOneStep` |
| R-11 | A debug session started after the agent's launch call timed out or failed, or while it waited, says so ("Started 223 s after the launch call from the agent (Claude) timed out.") | `testLateLaunchIsExplained` |
| U-30 | Titles and kinds of frame values, stack, threads, value by path, run to line, set variable | `StepsTest.remainingTools` |
| U-31 | Variables as an aligned "Variable  Type  Value" table | `StepsTest.variableTable` |
| H-01 | Receiver answers: 204 accepted, 401 wrong or empty token, 405 not POST, 404 other path | `HookServerTest` |
| H-02 | Body limit: a larger body is refused | `HookServerTest` |
| C-01 | Capture drops `transcript_path`, `scratchpad_dir`, `background_tasks`, `session_crons` | `CaptureRedactionTest.dropsLocalFields` |
| C-02 | Capture writes the home folder as `~` (either slash, any case), stays valid one-line JSON | `CaptureRedactionTest.replacesHome` |
| C-03 | A capture body that is not JSON is kept as a string | `CaptureRedactionTest.notJson` |
| UI-02 | Recent reports: newest 8 HTML files of the folder itself | `RecentReportsTest.newestFirst` |
| UI-03 | Recent reports: missing folder gives none | `RecentReportsTest.missingFolder` |
| J-01 | BigDecimal from `intCompact` and `scale` (0.05, 175.00) | `KnownValuesTest.bigDecimalCompact` |
| J-02 | BigDecimal and BigInteger beyond a long, from `signum` and `mag` | `KnownValuesTest.bigValues` |
| U-32 | A moved breakpoint: "Relocated line breakpoint to OrderFileReader.java:24 (was 26)" | `StepsTest.relocatedBreakpoint` |
| U-33 | Breakpoints at start: title counts active ones, lines by kind, disabled marked | `StepsTest.breakpointsAtStart` |
| R-12 | The recorder gives the finished call the relocated title; nothing left running | `testRelocatedBreakpointKeepsIntelliJsWords` |
| J-03 | Instant, Duration, LocalDate, LocalTime, UUID from their fields | `KnownValuesTest.timeAndIds` |
| U-34 | Call stack: own frames kept, JDK and framework frames counted, top frame always kept | `StepsTest.foldFrames` |
| U-35 | Class names: `Outer$Inner` as `Outer.Inner`, generated names keep `$` | `StepsTest.javaNames` |
| U-36 | Conclusion of several turns, each under what it answered; background-task message recognised | `StepsTest.conclusionAndBackgroundTask` |
| R-13 | Every turn's reply in order under what it answered; a background-task message during a turn is a step and keeps the heading | `testEveryTurnsReplyIsKeptAndBackgroundTasksAreNotPrompts` |
| R-14 | A background task that ends after the turn heads the reply that follows | `testBackgroundTaskAfterTheTurnHeadsItsReply` |
| (Eclipse) | Taken with the sync to `e3d030d`: IdeLookTest, HtmlReportWriterTest (HW-U7), ActivityAppTest (AA-U8..U10): look, layout, Timeline by step | `report` module |
| BR-06 | Tabs (the Eclipse page's set, v0.3-26): shown by default for a recording; Timeline, Communication and call log, Runtime sequence, Prompt, Conclusion, Agent details, each showing its own part; nothing cut off at 1300x280 (tool window), 855x520, 1023x418, 1600x900; One page brings every part back | `ActivityBrowserTest.tabs` |
| BR-07 | The message arrow reaches its boxes after a resize, after a tab change and in the one-page view (Ayan's screenshot, 1 Dec 16:34) | `ActivityBrowserTest.arrowFollowsTheDiagram` |
| BR-08 | Status line from the newest message: AGENT (CLAUDE) ANSWERED (YOUR TURN before v0.3-36), NEEDS YOU (permission), TURN FAILED, AGENT WORKING (your message); "No agent activity" without events | `ActivityBrowserTest.agentLifecycleStatus` |
| BR-10 | The conversation in the Timeline: Claude red, you blue, the message text in a bubble; only the newest glows, in the live view only (the test's message is stamped now, as a message glows for 2 minutes only); INFO cyan; messages are not calls in the call log | `ActivityBrowserTest.conversationInTheTimeline` |
| BR-11 | A report written at the agent's answer says AGENT (CLAUDE) ANSWERED, one with the "Investigation ended (" step says FINISHED; the late-launch line is under "Debug session started" in the Timeline; YOUR TURN blinks while Claude's answer is the newest thing and stops (no dot, no glow) once something newer happened | `ActivityBrowserTest.claudeAnsweredAndLateLaunch` |
| BR-12 | IntelliJ's backgrounds and fonts: white or #1E1F22 page; Inter and JetBrains Mono loaded from the page itself (no download, nothing installed) | `ActivityBrowserTest.intellijBackgroundsAndFonts` |
| BR-13 | While IntelliJ builds before a launch the status line says BUILDING with rows for Agent (Claude), IntelliJ, Build and Debugger; after Claude's call timed out the build still runs; the report has the launch, build and session steps and no live rows | `ActivityBrowserTest.launchPipeline` |
| U-38..U-46 | IntelliJ's launch pipeline as steps (`LaunchActivityTracker`, fixed times): launch with its build linked by execution id; failed build and launch not started; cancelled build; what IntelliJ was still doing when Claude's call ended; unrelated builds never attributed; link by name only when unambiguous, concurrent launches; missing, repeated and out-of-order events; nothing shown without an investigation, indexing only while a launch waits, open steps closed at the end; the timeout asked for and the time taken | `LaunchActivityTrackerTest` |
| U-47 | The debugging skill's text: minutes (1-15), the MCP server's tool names, build first only when chosen, no placeholders left | `DebugSkillTest.text` |
| U-48 | Ours, edited or someone else's: only ours, unedited, is updated or removed | `DebugSkillTest.oursOrYours` |
| U-49 | Skill install, update, remove on a real folder; a file changed in between is not touched | `DebugSkillTest.onDisk` |
| U-67 | REC-116: the skill's "After the debug session has started" section with the ready wait (1-30, default 5), no fixed sleep, a limit in the prompt wins; both waits default to 5 minutes | `DebugSkillTest.readyWait` |
| U-68 | REC-114: titles for PowerShell and Monitor commands, Read, Grep, Glob (others: the tool and its arguments); never a debugger step kind; long multi-line output cut, keeping its start and its end with the lines left out counted (REC-128: a Maven run's summary) | `StepsTest.agentOwnTools` |
| U-69 | B7: the "nothing from Claude Code" note only with the setup in place, recording on and no hook since the start; the "no debugger calls" note only when a debug session started in the recording and no MCP server call was seen (Bash, PowerShell, Read don't count); each once | `SilenceHintsTest` |
| U-70 | D10: the shared live view update is built again only the first time, after a change, when the report was written, or every 5 s while a recording is open; nothing when nothing is recorded | `LiveViewUpdatesTest` |
| U-71 | B3/E8: the skill's final-answer section comes after the debugging guidance, starts with "finish the investigation first", has the five headings in order, `File.java:line`, observed apart from inferred, no fix presented as certain, says whether a test ran, never claims applying or running what wasn't | `DebugSkillTest.finalAnswer` |
| U-72 | E8: the place whose code the report shows (the first `File.java:line` under Root cause, else anywhere; folders in front kept, backslashes as slashes; none: nothing) and the file it means (the only one of that name, or the only one under the folders written; else none, never a guess); every place named, in order, each once, at most 40 (`allRefs`); the lines and the named lines as JSON, escaped, empty parts left out | `CauseSourceTest` |
| U-73 | B3: asked to fix, the agent first sees the reported failure itself (between the debugging guidance and the final answer), or says it could not | `DebugSkillTest.failureBeforeFix` |
| U-77 | The skill: a problem described in words is reproduced from the project (section between the readiness guidance and the fix rule); Root cause with **What happened** and **Deciding value**; Fix as one `// before` / `// after` decision | `DebugSkillTest.describedProblemAndAnswerShape` |
| U-78 | B3: the skill cleans up what the agent started unless asked to keep it (section "When you are done", after the fix rule); checks the fix's key expression at the pause and where else the code is reached; after a change builds and reads the results; "Reading values at a pause": look up a method that does not compile; no build tool name | `DebugSkillTest.cleanUpCheckFixBuildAndRead` |
| U-79 | B3: section "Starting a web application" after the readiness rule, before "Reading values at a pause": read why a launch fails; a port held by another process is named and the user asked (stop it, or start on another port); requests that never hit a breakpoint are checked; `server.port` example, no port number | `DebugSkillTest.portTakenAndWrongInstance` |
| U-80 | B3: breakpoints or logpoints, no preference; in the fix rule: a cause found earlier in the conversation is not debugged again; the code under test changes, not the failing test; the regression test goes into the project; restart a program started before the change; read the deciding value again if possible and run the other ways in; `## Fix` says when applied, before = the code before the fix; `## How to check` before and after (U-78, U-79 follow the new wording); since 0.5.12 (REC-228) the regression test is part of a fix when the project has tests, a request check does not replace it, it is skipped only without tests or when the bug is not in the code, and `## Test` says why | `DebugSkillTest.fixAndVerifyRoutes` |
| U-81 | B3: every change to the code is validated before the agent finishes (run the same test or request again and read its result; again after a further change; if it cannot, why under How to check); a failed test run's message is read from the command's output or once from the build tool's test report | `DebugSkillTest.everyChangeValidated` |
| U-82 | B3: first, the agent checks that IntelliJ IDEA's tools are there; if not, it says at once that the MCP server is not reachable and stops (before "Starting a debug session") | `DebugSkillTest.stopsWithoutIntelliJ` |
| U-83 | B3: after the change, the regression test once and the whole suite once; a test the change does not touch that fails only in the suite is run alone once, named, not investigated further unless asked; failing alone too: find out whether the change caused it | `DebugSkillTest.fewerTestRuns` |
| U-88 | B3: an edit can move a breakpoint; list and remove your own by id before checking; no waiting on a paused program | `DebugSkillTest.breakpointsAfterAnEdit` |
| U-89 | REC-177, REC-181: a shell or PowerShell loop that asks a web address until it answers, with a pause between tries, is titled "wait until host:port answers (up to N checks)" (N also from a written-out list), ", then N more requests" when requests follow the loop; a loop that sends data or has no pause keeps its command | `StepsTest.waitLoopTitles` |
| U-90 | REC-179: Claude Code's Skill tool as a step, "Load skill <name>" | `StepsTest.skillTitle` |
| U-91 | REC-182: the skill names IntelliJ IDEA 2026.3's tools and arguments: both prefixes, breakpoints as lists, the exception breakpoint, lists as JSON text in router mode; not the singular names | `DebugSkillTest.toolNames` |
| U-95 | REC-201: a logpoint's output in a debugger result is kept whole, one line per output with its place (`PricingService.java:31 · …`), not one JSON line cut at 300 characters; an empty list as before | `StepsTest.logpointOutputKept` |
| U-96 | REC-204: the live view's line for idea.log is one line, without control characters, at most 500 characters | `ActivityPanelLogTest.logLine` |
| U-97 | REC-206: at the end the skill asks the agent to stop every program it started, also one started with a build tool or a command in the background (`mvnw spring-boot:run`), and to check that its port no longer answers; a program the user started is left alone | `DebugSkillTest.stopsEveryProgramItStarted` |
| U-98 | REC-209: a logpoint hit is kept with the agent's call running at the time, or apart when none runs; the first 200 hits per logpoint in a recording are kept and the rest counted; a new recording counts from zero; the hits so far can be read while the call runs (REC-212) | `LogpointHitsTest.keepsAndCounts` |
| U-99 | REC-209: a logpoint's text is one line without IntelliJ's "Breakpoint reached at" line, at most 300 characters; a step gets the hits for the reader before its technical details and all of them as JSON among them | `LogpointHitsTest.textAndDetails` |
| U-100 | REC-207, REC-211: a command left running at the answer: the message kind, its words, the port its description or command names (none guessed); the console output tool's title | `StepsTest.leftRunningAndConsoleOutput` |
| U-101 | D2: Open in Separate Window hides the visible tool window; closing it shows the tool window again (0.5.6) | `LiveViewPlacementTest.separateWindow` |
| U-102 | D2: with the window and the editor tab open, the tool window comes back only when the last closes | `LiveViewPlacementTest.lastOneCloses` |
| U-103 | D2: a tool window you hid yourself stays hidden | `LiveViewPlacementTest.hiddenByYou` |
| U-104 | D2: a tool window you show again yourself stays shown; no stale show later | `LiveViewPlacementTest.shownByYou` |
| U-105 | D2: a new recording shows the tool window by itself only while the live view is open nowhere else | `LiveViewPlacementTest.showOnStart` |
| U-106 | D11: a pause's class gives its file for opening: package as folders, top-level class as the file name, inner classes and spaces dropped (0.5.8) | `SourceOpenerTest.classFile` |
| U-107 | REC-220: Remove with "delete the skill too": our edited skill is removed as well, ours unedited as before, a skill the recorder did not write never (0.5.10) | `DebugSkillTest.removeEditedToo` |
| U-108 | E16 (REC-229): a shell command is kept up to 2,000 characters; other arguments keep the 300-character cut | `StepsTest.longCommandKept` |
| U-111 | E16 (REC-233): a shell command of several lines is recorded as a block, every line indented under it; one line stays one line | `StepsTest.multiLineCommandKept` |
| U-112 | E27 (REC-236): a method or field the agent named opens at its declaration, not at a call, a return or a comment; the start of the file when none is found | `SourceOpenerTest.declarationLine` |
| U-113 | E27 (REC-234): the skill asks for a plain opening, and for a table with the picture's four columns when the result depends on the case; no value that was not read | `DebugSkillTest.answerForThePicture` |
| U-114 | E27 (REC-237): with the picture turned off the skill is the text from before REC-234; no marker left; on by default | `DebugSkillTest.pictureOff` |
| U-115 | E27 (REC-237): the picture turned off goes with the answer's analysis; on, the analysis is unchanged | `CauseSourceTest.pictureOffGoesWithTheAnswer` |
| U-116 | E27 (REC-239): the place on the "Starts at" line wins over an earlier place under Root cause; without one, the first as before | `CauseSourceTest.startsAtLine` |
| U-117 | REC-241: tests that fail only together are debugged in one run: the agent makes a temporary run configuration for the folder when none covers it, deletes it, and asks only when that fails; with the picture on or off | `DebugSkillTest.testsThatFailOnlyTogether` |
| U-119 | (REC-263, REC-268): the description begins with what a user asks for; the answer's headings stand near the top; a change is told as Before, Now, Should be; a value as name = value; a chain through several places as steps | `DebugSkillTest.descriptionHeadingsAndTheChangeExplained` |
| U-120 | (REC-279): a pause is read before the program is resumed; a step names one line; an expression is not shortened | `DebugSkillTest.pauseIsReadFirst` |
| U-121 | (REC-300): a line sent with its text is found by the text, the nearest one; also when the change was taken back | `SourceOpenerTest.nearestLine` |
| H-20 | (REC-268): with the skill loaded, by the agent or with /agent-debug-recorder, nothing is ever said | `SkillReminderTest.loadedSaysNothing` |
| H-21 | (REC-268): not loaded: a sentence with the first debugger call, then one call sent back, then never again | `SkillReminderTest.remindOnceRefuseOnce` |
| H-22 | (REC-268): the reminder is enough when the agent loads the skill then | `SkillReminderTest.loadedAfterTheReminder` |
| H-23 | (REC-268): calls sent together with the first one, side by side or one after the other, are not sent back | `SkillReminderTest.callsSentTogether` |
| H-24 | (REC-268): a session whose beginning was not seen, and a skill that cannot be loaded, are left alone; /clear starts anew | `SkillReminderTest.leftAlone` |
| H-25 | (REC-268): router mode counts too; other tools of IntelliJ do not; other requests are not read before they are answered | `SkillReminderTest.whichCalls` |
| H-26 | (REC-268): the answers as Claude Code reads them: a fact beside the result, or the call sent back with the reason; nothing else is decided | `SkillReminderTest.json` |
| S-60 | (REC-256): the output of a run the agent reads from IntelliJ's log is kept in lines, start and end; another file as before | `StepsTest.runLogKeptInLines` |
| S-61 | (REC-268): what the recorder told the agent about the skill is a step that says who said it and how to turn it off | `StepsTest.skillAskedDetails` |
| S-62 | (REC-285): which command stopped a background command, and which did not | `StepsTest.stopsBackgroundCommand` |
| SW-1 | (REC-292): the shell forms that write a source file | `ShellWritesTest.written` |
| SW-2 | (REC-292): what is no change: logs, temp and build folders, quotes, reading, an older version put back | `ShellWritesTest.notWritten` |
| SW-3 | (REC-292): the step names the file, only after success; Claude Code's own note comes first | `ShellWritesTest.inTheStep` |
| U-109 | D13 (REC-232): after Clear the status line says Not recording for that finished investigation only; a running or newer one is still shown | `RecorderStatusPanelTest.clearedOnlyWhenFinishedAndTheSame` |
| U-110 | D13 (REC-232): the script that tells the other views about Clear keeps the id as text; null shows the last one again | `ActivityAppTest.clearedScript` |
| U-94 | REC-200: the skill asks for a fix to be checked with requests to a program started normally, not in debug mode, unless a pause is needed there | `DebugSkillTest.checkFixWithoutDebugger` |
| U-93 | REC-194: the skill asks for `projectPath` from the very first call (in the example the agent copies), says not to change or remove breakpoints or logpoints the agent did not set while debugging, checks the status once more at the end and stops a session that started late, does not wait again after a build or launch timeout, and says each router rule once | `DebugSkillTest.part5Rules` |
| U-92 | REC-185: IntelliJ IDEA 2026.3's breakpoint tools: lists of breakpoints (also JSON text in router mode), removal by ids, exception breakpoints titled in plain words; their kind is BREAKPOINT | `StepsTest.listBreakpointTools` |
| ST-1..3 | Shell test runs: commands that run tests, the run's name, JUnit reports written during the command, no external entities; a removal that removed nothing | `ShellTestResultsTest` |
| ST-4 | (REC-293): the build tool with any folder in front, only at the start of a command | `ShellTestResultsTest.withAFolderInFront` |
| U-87 | B3: tests run in the shell with the build tool (its wrapper when there is one), one command that waits until the tests finish, its output kept short (last lines or the test results), no `sleep` loop; through IntelliJ IDEA only when the user asks | `DebugSkillTest.testsInTheShell` |
| U-86 | B3: at most the set number of attempts at a fix (3 by default, 1 to 5; REC-227), an attempt defined, environment failures not counted, then the agent stops and says what it tried; files changed with the edit tools | `DebugSkillTest.retryLimitAndEdits` |
| U-85 | B3: only checks actually made are named, test counts as the run reported them, temporary files in the system's temporary folder | `DebugSkillTest.honestChecksAndTempFiles` |
| U-84 | B3: readiness pauses with the shell's own sleep, not Python; the tools' arguments named, a refused call corrected from the error; a short timeout on a resume with no further pause | `DebugSkillTest.fasterAndFewerRefusals` |
| ST-E1 | D11: Edit, MultiEdit and Write keep their texts whole (old and new text, content, the file as it was) up to 20 000 / 30 000 characters, as indented multi-line blocks; other tools' arguments still cut at 300 | `StepsTest.editTextsKeptWhole` |
| G4-1..G4-3 | C12: an agent's finished Edit, MultiEdit or Write of a file inside an open project is refreshed in IntelliJ before the hook is answered; other events, tools, failed edits and files outside the projects are not | `EditedFilesTest` |
| TR-1..TR-3 | C13: a finished IntelliJ test run as a step: counts in the title, each failed test with its message (at most 10, messages cut at 300), the technical counts line; all passed OK, otherwise INFO, never counted as refused | `TestResultsTest` |
| U-50 | Claude Code's paste markers taken out of a prompt | `StepsTest.pasteTags` |
| U-51 | Claude's shell commands as steps: the command on one line, cut at 90 characters; an exit code as the error | `StepsTest.shellCommands` |
| U-52 | The agent is named "agent (Claude)": the name from the hook client ("Claude Code" -> "Claude", another client as named), message titles and lines, SessionEnd line; the message kinds do not name it | `StepsTest.agentNamedWithBrackets` |
| BR-19 | Tabs on Timeline: a new row scrolls the page to it when you were at the bottom; scrolled up, or Follow off, the page stays | `ActivityBrowserTest.timelineFollows` |
| BR-18 | IntelliJ's live view: the agent's answer as Markdown in its bubble (headings, bold, code, a table; script stays text) and whole in the live Conclusion; your prompt as text; Open report and the red Stop Recording button call IntelliJ (`adAction`: `openReport`, `stopRecording`); a saved report has neither | `ActivityBrowserTest.markdownAndLiveButtons` |
| U-66 | The Tools menu entry Agent Debug Recorder names its icon (the 16 px mark, with a dark variant) | `IconFilesTest.toolsMenuIcon` |
| U-65 | The plugin logo (`pluginIcon.svg`, `_dark`) is under 3 kB and keeps the 32 px tile inside the 40 px file (SDK: Plugin Logo) | `IconFilesTest.pluginLogo` |
| U-64 | The tool window and editor tab icons use only JetBrains' greys and the red record dot (SDK: tool window icons are gray) | `IconFilesTest.toolWindowColours` |
| U-63 | Every icon file has its size (40, 20, 16, 13 px), and each dark file is its light file with the dark colours (Agent Debug Recorder mark, option C) | `IconFilesTest.sizesAndDarkVariants` |
| U-62 | Every text key in the bundle is defined once (v0.3-40: a second `status.paused` made the strip show "Paused at {0} · {1} steps" while recording was paused) | `BundleKeysTest.noKeyTwice` |
| U-61 | Tool window icon: gray when recording is turned off for the project (also with an open investigation); on: idle, recording, or paused (no green badge) | `ToolWindowIconTest.offState` |
| R-29 | Recording turned off for the project: an open investigation ends with its report ("recording turned off"); then no prompt, call or capture line is kept; on again, the rest of the agent's turn is ignored and the next prompt starts a recording | `RecorderServiceTest.testRecordingOffKeepsNothingAndOnStartsWithTheNextPrompt` |
| R-30 | B7: a recording with a debug session and only Bash calls gets one INFO step "No debugger calls from the agent were recorded" naming the server name, once per recording; with an `mcp__idea__` call, none | `RecorderServiceTest.testNoDebuggerCallsIsSaidOnceAsInformation` |
| R-33 | REC-207: a server the agent started in the background and did not stop: the answer is an answer ("1 background command still running"), with the command, description and port in its step | `RecorderServiceTest.testAnswerWithACommandLeftRunning` |
| R-34 | REC-212: while a call runs, its logpoint lines reach the live view after 2 s (not before), and the recorded step has them all | `RecorderServiceTest.testLogpointLinesWhileACallRuns` |
| R-35 | (REC-285): of two background commands the agent stopped one: only the other is still running at its answer | `RecorderServiceTest.testBackgroundCommandTheAgentStopped` |
| U-60 | Titles: a breakpoint removed by its ID ("Remove breakpoint ConfirmationService.java:29"), `search_file` and the other IntelliJ MCP tools of 2026.2 | `StepsTest.moreToolTitles` |
| BR-20 | Each tab keeps its place: live with Follow, back on Timeline at the newest row (rows arrived meanwhile); left while reading, or in a report, where you were | `ActivityBrowserTest.tabsKeepTheirPlace` |
| U-56 | Router mode: an `execute_tool` call read as the tool it runs (name, arguments with their types, execute_tool's projectPath, IntelliJ's error without the router's prefix) | `RouterCallTest.readsTheRoutedTool` |
| U-57 | Router mode: direct calls, shell commands and `execute_tool` calls without a readable command stay as they came | `RouterCallTest.leavesOtherCallsAlone` |
| U-58 | Router mode: the command split as IntelliJ splits it (quotes, escaped quotes, Windows paths), values by their look | `RouterCallTest.splitsLikeIntelliJ` |
| U-59 | Router mode: "Called through: execute_tool" and the command in the call's details | `RouterCallTest.routedLines` |
| U-55 | Recording state for the tool window icon: none before an investigation, recording while it is open (also while the answer waits for you), not after it ended | `ToolWindowIconTest.recordingState` |
| BR-17 | A long message folds at exactly 8 lines with "show all", opens, stays open across redraws, folds again; a short one has no button | `ActivityBrowserTest.longMessageFolds` |
| U-54 | The icon files: Classic 13 px, New UI 16 and 20 px, editor tab 16 px, light and dark, IntelliJ's gray and red, no gray-dot icon (v0.3-37a); the New UI mapping and plugin.xml name them, not IntelliJ's Debug icon | `IconFilesTest.iconFiles` |
| R-28 | Router mode (REC-87): `execute_tool` calls recorded as the tool they run (titles, kinds, failed launch with its timeout lines, IntelliJ's error text), and they make the investigation a report | `RecorderServiceTest.testRouterModeCallsAreRecordedAsTheToolTheyRun` |
| R-27 | A 2300-character answer is kept whole in its message step (was cut at 300) | `RecorderServiceTest.testLongAnswerKeptWhole` |
| BR-16 | Nothing remembered: a stored view or tab is ignored, a page opens in Tabs on Timeline, a new investigation goes back to it | `ActivityBrowserTest.nothingRemembered` |
| U-53 | A skill written by v0.3-32..34 (marker "Set Up Claude Code") is still ours: updated to the new marker, removable; edited stays edited | `DebugSkillTest.olderMarkerStillOurs` |
| BR-15 | The page names the agent "Agent (Claude)" in the status line and the Timeline, for a new report and for one written before v0.3-34 ("Claude: ...", "from Claude, ...") | `ActivityBrowserTest.agentNamedWithBrackets` |
| R-26 | A shell command is a step, open while it runs, then failed with "Error: Exit code 7"; shell commands alone write no report | `RecorderServiceTest.testShellCommandsAreRecorded` |
| BR-14 | A running shell command: SHELL in the status line, not in the call log, agent busy and MCP server idle in the diagram; the tab row wraps; Claude's answer as the Conclusion while the investigation is open | `ActivityBrowserTest.shellAndLiveConclusion` |
| R-23 | Claude's launch call times out while IntelliJ builds: the call's lines, the build and launch steps with times, the late session, the same steps in the report | `RecorderServiceTest.testLaunchPipelineIsRecorded` |
| R-24 | Launch steps still open at the end are closed as still in progress; nothing added after | `RecorderServiceTest.testOpenLaunchActivityClosedAtTheEnd` |
| R-25 | The build listener in plugin.xml reaches the recorder through IntelliJ's message bus | `LaunchListenersTest.testBuildEventsFromTheMessageBus` |
| AA-U11 | The IntelliJ layer: the seven fonts embedded as woff2 data, IntelliJ's backgrounds after the shared styles so they win | `ActivityAppTest.aaU11` |
| BR-09 | A wait of an hour or more reads in hours ("18 h 41 min"); the call log's duration column grows instead of pushing the page sideways | `ActivityBrowserTest.longWaitInTheCallLog` |
| L-01..L-04 | SessionEnd reasons, StopFailure, permission/idle notifications, duplicates | `AgentLifecycleTest` |
| U-37 | Lifecycle fields parsed | `HookEventsTest.lifecycleFields` |
| SET-24 | An old five-event setup needs an update; the update adds the new hooks once and keeps the rest | `ClaudeHookSettingsTest.upgradeAddsLifecycleHooks` |
| SET-25 | B8: everything set up: verdict "nothing to do", four lines (hooks with the port, skill, token, last contact), no Update | `SetupCheckTest.allGood` |
| SET-26 | B6/B8: an older skill: a warning, the verdict says so, Update offered; an edited skill or one left out by choice: no Update | `SetupCheckTest.olderSkill` |
| SET-27 | B8: hooks for an earlier port, not set up, or a token git tracks: "tool calls are not recorded" or "a problem needs your attention", with the count | `SetupCheckTest.problems` |
| SET-28 | B8: the skill as found against the one Set Up writes now (current, older, edited, missing, someone else's, unreadable); times in words | `SetupCheckTest.skillAndTimes` |
| SET-29 | B1: Set Up's summary for a new project: three lines saying what it adds (hooks, skill, token kept out of git) | `SetupSummaryTest.newProject` |
| SET-30 | B1: already set up: three ticks; hooks out of date and an older skill flagged as updates | `SetupSummaryTest.setUpAndOutdated` |
| SET-31 | B1: skill left out by choice, a settings file that can't be changed, a hand-edited or unreadable skill, git that can't be told | `SetupSummaryTest.otherCases` |
| SET-32 | B1: "nothing to change" only when the settings file, the skill and `.git/info/exclude` all stay as they are; a problem is not "nothing" | `SetupSummaryTest.nothingToChange` |
| SET-33 | B8 (REC-178): Check Setup reads Claude Code's `claude mcp get <server>` answer by its words: connected, failed (with the reason), needs sign-in, pending approval, tools not listed, no such server, Claude Code not found, unreadable | `McpCheckTest.readsTheAnswer` |
| SET-34 | B8 (REC-178): the MCP server line: connected OK; unreachable or missing a problem with the way out and the verdict "The agent can't use IntelliJ IDEA's tools in this project" (no Update button: Set Up can't fix it); not checked is information; the line comes first | `McpCheckTest.lineAndVerdict` |
| SET-35 | B9 (REC-179): ticked: connectors and built-in skills off, the chosen skills off, agent-debug-recorder on; nothing else in the file changes; a second Set Up writes nothing | `LeanContextTest.turnsOff` |
| SET-36 | B9: a skill kept later is turned back on; built-in skills kept; unticked or Remove, only what Set Up wrote is taken out (a user's own entries stay) | `LeanContextTest.takesOutOnlyOurs` |
| SET-37 | B9: the skills found in the user's skill folder, the claude.ai skills (`synced/<account>/`) and the project's (name from SKILL.md; ours and hidden folders left out) | `LeanContextTest.findsSkills` |
| SET-38 | B9: Check Setup's Agent context line: small, not chosen, new skills on again (Update offered), the debugging skill off in another settings file | `LeanContextTest.checkLine` |
| SET-39 | B9, B8 (REC-183): IntelliJ's ij-debugger skill is never offered or written off; an off an older Set Up wrote is taken out; a user's own off stays; Check Setup's information line | `LeanContextTest.neverBlocksIjDebugger` |
| SET-40 | REC-219: recording off writes skillOverrides agent-debug-recorder off and keeps everything else in the file; on again puts back what was there (no entry, or Set Up's on); no file yet: written with the entry alone (0.5.10) | `RecordingSkillTest.offAndBack` |
| SET-41 | REC-219: an off you wrote yourself is never the recorder's: recording off changes nothing, recording on leaves it off (0.5.10) | `RecordingSkillTest.yourOffStays` |
| SET-42 | REC-219: a change you make while recording is off stays when recording is turned on (0.5.10) | `RecordingSkillTest.yourChangeWins` |
| SET-43 | REC-219: Remove takes out the recorder's off and Set Up's on behind it; a file that is not valid JSON is left alone with the reason (0.5.10) | `RecordingSkillTest.removeAndInvalid` |
| SET-44 | REC-221: on uninstall the recorder's hooks (with the token), the agent-context settings Set Up wrote and its off for the skill are taken out; the user's own entries stay; a second run changes nothing (0.5.10) | `UninstallCleanupTest.takesOutOnlyOurs` |
| SET-45 | REC-221: no settings file, or none of ours: nothing changes; invalid JSON left alone with the reason (0.5.10) | `UninstallCleanupTest.nothingOrInvalid` |
| SET-46 | REC-222: the skill's folder and name are agent-debug-recorder; Set Up writes it and removes the old intellij-debugging skill when unedited, keeps and names an edited one, never touches another's, leaves it when not installing; Remove takes out both (0.5.10) | `SkillRenameTest.renames` |
| SET-47 | REC-222: the old name is never offered or written off; an "on" an older Set Up wrote for it is taken out by Set Up and Remove; a user's own off stays; recording off writes the new name only (0.5.10) | `SkillRenameTest.oldNameInSettings` |
| BR-22 | IntelliJ's end window after Stop Recording: "Recording stopped", "You stopped the recording", not "Investigation ended" | `ActivityBrowserTest.endWindowAfterStopRecording` |
| BR-23 | REC-113: the end window's "took" leaves out the time the agent waited for you (answer, the debugger's event, your reply: 15 of 17 minutes) and names the recording's length | `ActivityBrowserTest.tookLeavesOutYourTime` |
| BR-24 | REC-114: a PowerShell command is a running command (SHELL) like Bash; Read and the other own tools are not MCP messages in the call log | `ActivityBrowserTest.agentOwnToolsAreNotMcpMessages` |
| BR-25 | REC-115: Timeline rows name who did what ("Agent (Claude) ran: …", "… read: …") with a label and a coloured bar (breakpoint in IntelliJ red, pause marked); the call log's gap rows read "Meanwhile, outside the debugger" with the recorded commands and their times, or "No request · the agent (Claude) was working, no recorded call" | `ActivityBrowserTest.whoDidWhat` |
| BR-26 | E8: three questions in order with the review note; the agent's opening line first; blocks in order Root cause, Where it starts, How the agent knows, Suggested fix, How to check, Suggested regression test, Reproduce the problem; labels "not verified by this report", never "not applied/tested/run"; the line of code under a place the evidence names; only the changed line of the fix marked (before and after); where it goes wrong with the file and line; the record starts folded, with the agent's description of a command, then each request's method, full URL (`$B` filled in) and data, never a header; a background request's answer from the agent's read of its output; How to check lists the requests it names as recorded, "same data", and "Not in the recording"; a request without an answer kept as "no response (HTTP 000)", the answered one with HTTP 409, exploring commands left out; a missing test said; no links in the report; in the live view `openSource` with file and line and Copy all through `copyText`; an answer without headings as before | `ActivityBrowserTest.fixAndVerify` |
| BR-27 | E8: a cut command marked "incomplete in the recording; not copied" and left out of Copy all; a test command kept with its first output line, `sleep` left out; nothing after the program ended; a request in a loop and data from a file said as such; every request of a PowerShell command over several lines, an address cut off said, never shown half; evidence as a table keeps its rows, the lines after it; a fix as one block marked "// before" and "// after" shown as Before and After; with no command the launch still listed; no code read: "Not captured"; a heading inside a code block or a heading twice: as before; an Eclipse (NORMAL) recording with the headings: as before | `ActivityBrowserTest.fixAndVerifyEdges` |
| BR-28 | E8: Timeline rows of commands that send requests: "sent" with method and full URL (`$B` filled in) and the recorded result; a background request with "answer read at #"; the read of its output: "read the answer to"; other commands as before; no header and no temp file name in a title; label "request"; Eclipse recordings as before | `ActivityBrowserTest.requestsInTimeline` |
| BR-29 | E9: values evaluated at a pause listed under it: parts split by the agent's labels, package names dropped, unmatched parts whole; Evaluate rows folded; no links in the saved report; Eclipse as before | `ActivityBrowserTest.valuesCheckedAtPause` |
| BR-30 | D11: live view: a breakpoint row's `File.java:line` calls `openSource`, a pause row's class and line call `open` | `ActivityBrowserTest.timelineOpensCode` |
| BR-31 | E10: once the agent answered, the live end window shows the debugging up to the answer and "debugging (recording ran 19 min 5 s)", not "took" | `ActivityBrowserTest.endWindowDebuggingTime` |
| BR-32 | E10: the debugging time as the top bar's line ("Debugged in 2 min 5 s (… → …; recording ran 19 min 5 s)") and under the prompt (Debugging finished, Recording ended); the end window says the answer's time | `ActivityBrowserTest.debuggingTimeShown` |
| BR-33 | E12, E14: router mode and refused calls are visible in the drawn page: top bar chips "ROUTER MODE", "1 REFUSED"; Agent details lines with the calls per mode and the causes | `ActivityBrowserTest.mcpModeAndRefusalsVisible` |
| BR-34 | E8: a fix block whose first lines are comments ("// BatchPricingService.java, price()") before "// before": still Before and After with the changed lines marked, the comment shown above without its mark; code before "// before" keeps the block whole | `ActivityBrowserTest.fixBlockWithCaption` |
| BR-35 | E9: a pause lasts until the agent's stop: group "1:55 – 2:15", the pause row 20 s, "paused 1:55 – 2:15, stopped by the agent (Claude)" in the values box, each value with the time it was read | `ActivityBrowserTest.pauseLastsUntilItEnds` |
| BR-36 | E8: code the agent changed: chip "✎ 1 FILE CHANGED", block under What should I change? with `BatchPricingService.java:5`, step, Edit tool and the whole lines before and after; the Markdown section; nothing without a change | `ActivityBrowserTest.codeChangedInConclusion` |
| BR-33 (REC-153) | E14: the refused-calls chip ("1 CALL REFUSED") opens a list: step link, title, cause, what it means, the next step; a second click closes it | `ActivityBrowserTest.mcpModeAndRefusalsVisible` |
| CF-07 | E14: "Cannot access file" is "file not found"; every cause has a meaning; each refused call with its step, cause and next step in the model and in the Markdown section "Refused calls" | `CourseRunFindingsTest.refusalsExplained` |
| BR-37 | E15: Overview tab first (IntelliJ recordings; Agent details at its top, no tab of its own; the DEBUG / FIX chip and the page title, REC-160): five stages from the recording, the regression test written first reproduces, PASSED from the test run after the change; replayed to the build after the change, Validate is the stage going on (its circle blinks, the line below it runs, the running step spins with "running N s", the box says what was done so far, not NOT VALIDATED; REC-167) and the chip says CHECKING; debugging only: "No code changed", no Changes & validation tab | `ActivityBrowserTest.overviewTab` |
| BR-40 | E15: Validate grouped with a mark per outcome; a second change after a check makes attempts ("Fix and validate"); an IntelliJ test run going on shows test by test; step links say "step N" (REC-170) | `ActivityBrowserTest.attemptsAndLiveTests` |
| BR-41 | E15: Tabs open on the Overview; it folds to one line; One page puts it first, full width, with Changes & validation folded (REC-175) | `ActivityBrowserTest.overviewFirstAndFoldable` |
| BR-42 | E18: breakpoints set before the prompt: the Timeline's first step tagged ALREADY SET, an Overview callout naming each one and what the agent did there; nothing without them | `ActivityBrowserTest.breakpointsAlreadySet` |
| BR-43 | E19: the Timeline's filter: a chip per tag with its count; a chip lists only its steps under the pause they happened at, same step numbers; the search keeps its focus and finds checked values; Show all; messages leave the list; none for Eclipse recordings | `ActivityBrowserTest.timelineFilter` |
| BR-44 | E9: each pause shows what was read there: the variables when it paused (open when the agent read nothing, folded otherwise, without `this`), the agent's other reads in order (refused ones too, another frame's values open), their rows leave the list; a separator is no label | `ActivityBrowserTest.readsAtPause` |
| BR-45 | E20: the Runtime sequence shows the values at each pause: checked ones with a tick, else the variables when it paused, two at most with +N, all on hover, and two legend entries; none for Eclipse recordings | `ActivityBrowserTest.runtimeSequenceValues` |
| BR-46 | E21: a logpoint's output shown whole under the call that returned it, one row per line with its place; the row says how many lines | `ActivityBrowserTest.logpointOutput` |
| BR-47 | PERF-2 (live view only): an unchanged part is not written again; in Tabs a hidden tab is built when opened; nothing moves while live (animations off, highlights kept); hidden, the page stands still; with `AD_PERF` off everything is as before; a report is unchanged | `ActivityBrowserTest.liveCostSavers` |
| BR-48 | E23: a live view times its redraws; Live View Performance hands them to IntelliJ (`perfShow`) and puts nothing over the page; the minute's line goes through `adAction('perfLog')` and starts a new minute; a report counts nothing | `ActivityBrowserTest.liveViewPerformance` |
| BR-49 | E24: several logpoints set in one call are titled and tagged as logpoints, a removal of logpoints too; hits under their step with the logpoint chip; the logpoint filter counts set, hits and removal; the Runtime sequence draws LOGGED boxes in time order, grouped with their count, what differs marked, and the no-hits note; Call path says logpoints have none | `ActivityBrowserTest.logpointHits` |
| BR-50 | E25: a command left running: the Conclusion note (command, description, start, step, port), the Overview line, the Timeline tag and line, the answer's words | `ActivityBrowserTest.leftRunning` |
| BR-51 | E2: an IntelliJ recording is replayed in its HTML report only: the tool window, finished, has Open report and no replay controls or scrub bar; the report has one replay (every call) and Follow, on by default, keeping the current Timeline row and call-log row in view; Tabs before One Page; Follow off leaves the page where it is (0.5.5) | `ActivityBrowserTest.replayOnlyInTheReport` |
| BR-52 | D4a: at 520 px the Timeline's two time columns are hidden, at 1366 px they are shown; the step number's tooltip holds the time at both (0.5.5) | `ActivityBrowserTest.narrowTimelineDropsTimeColumns` |
| BR-53 | D2a: an update while the mouse button is down waits and is drawn after the click (the click on a tab counts); after 1.5 s it is drawn under the press; the window's blur ends the wait (0.5.6) | `ActivityBrowserTest.updatesWaitForAPress` |
| BR-54 | D4: the live Timeline follows from the start: a long Timeline opens at the newest row; a draw that makes the page taller without a new row keeps it there; scrolled up, it stays (also when rows arrive); back at the bottom it follows again; an investigation finished before the page opened is not followed (0.5.7) | `ActivityBrowserTest.timelineFollowsFromTheStart` |
| BR-55 | D4: One page live: the Timeline's newest row is kept in view; scrolled up, the page stays. Tabs, Communication and Call Log: follows to the newest entry at 1300 px wide; at 900 px the page does not move (0.5.7) | `ActivityBrowserTest.onePageAndCommunicationFollow` |
| BR-57 | E16 (REC-223): the run of 21 Dec: PASSED (not MIXED) in the chip, Overview, Changes & Validation and Markdown, "after 2 attempts at a fix", the requests after the change named, "Ran without the fix … as a regression test should", a shell start counts; a run that passes without the fix warns; the fix taken out with git checkout -- and copied back is a run without the fix too (REC-229); a command that stops the program and asks its port is not counted as a request (REC-231) | `ActivityBrowserTest.latestResultPerTest` |
| BR-58 | D12 (REC-224): a click on a Timeline step opens its details (status, AGENT and OBSERVED, arguments with Copy, result, a long result behind Show all); a click on a link, button or fold in the row does not; Esc closes it | `ActivityBrowserTest.timelineStepDetails` |
| BR-59 | E8 (REC-230): with a recorded change by the agent, its own before/after blocks are folded under the Suggested fix and the recorded change follows; a suggestion only shows its blocks as before | `ActivityBrowserTest.appliedFixFoldsTheAgentsBlocks` |
| BR-60 | D13 (REC-232): Clear tells the plugin and drops the tabs and their counts; another view follows the plugin's word (another id ignored, not told back); a view opened after Clear starts empty; Show the last one again tells the plugin and brings it back; a new recording shows as usual | `ActivityBrowserTest.clearReachesEveryView` |
| BR-61 | E16 (REC-233): the fix taken out and put back with Edit: the test between is "Ran without the fix" and the attempts stay 2; one command of several lines that starts the program and sends the request is a start and a request after the change (HTTP 409); grep -n output is not shown as its answer; the same in the Markdown | `ActivityBrowserTest.undoneByEditAndOneCommandStartAndCheck` |
| BR-62 | E27, E8 (REC-234, REC-235, REC-236): the table is drawn as one row per case; OBSERVED only for what the recording holds before or after the change; Step by step; the code where it starts is the code before the change; a name opens the code in the live view | `ActivityBrowserTest.pictureOfCases` |
| BR-63 | E27 (REC-234): the numbered list is drawn as steps; a place not reached, or an earlier visit, is not "paused here"; a table or list that does not fit stays text; typed text stays text | `ActivityBrowserTest.pictureOfStepsAndNoPicture` |
| BR-64 | E27 (REC-237): turned off, or when the drawing fails, the Conclusion is the text as before and the rest of the page is there; a redraw reuses the picture | `ActivityBrowserTest.pictureOffFailingAndOnce` |
| BR-65 | E27 (REC-238): a table of steps is drawn with the values read; a value the recording has differently stays the agent's; a name read together with text counts; an own section that is no picture is shown as text | `ActivityBrowserTest.pictureOfStepTable` |
| BR-66 | E27 (REC-239): a value IntelliJ shows with its object counts as read; read elsewhere than in the result's method, or with no test named, the box says where; the code shown is the one on the "Starts at" line | `ActivityBrowserTest.valueWithItsObjectAndStartsAt` |
| BR-67 | E27 (REC-240, REC-242): a value read only in a test that passed is not OBSERVED for the failing case; the box says where it was read, and is dashed; a run of one class lists its tests without the class; a value the agent says it recreated or did not read stays AGENT | `ActivityBrowserTest.valueReadInAnotherTestThanTheCase` |
| BR-68 | E27 (REC-243, REC-244): a case whose value was not read says so and the picture is drawn; a test named by its method alone is found; a case named "after X (before the fix)" is before it; a value read after the agent changed the program itself is not OBSERVED | `ActivityBrowserTest.valueNotReadMethodAloneAndOwnChange` |
| BR-69 | E27 (REC-245): values read together with text are found one by one, `this.x` is not `that.x`; other values in the cell that were not read are the agent's; a case named after its test finds that test's result and its own reads | `ActivityBrowserTest.valuesReadTogetherAndCaseNamedAfterItsTest` |
| BR-70 | E27 (REC-247): each box shows the code behind it with its class, method and line: where it starts, where the value was read, the failing check, the lines the fix added; the place where it starts only in a box that speaks of it; a lane per case in the colour of its result (REC-248) | `ActivityBrowserTest.codeBehindTheBoxes` |
| BR-71 | E27 (REC-249): a wrong result shows the actual and the expected value side by side, however the answer says it; without an expected value the cell stays as it is | `ActivityBrowserTest.actualAndExpected` |
| BR-72 | E27 (REC-250): a case whose name holds the test's method alone finds that test: its result, the read inside it and the failing check; the lines of the fix also beside a class name | `ActivityBrowserTest.caseNamedAfterTheMethodAlone` |
| BR-73 | E27 (REC-251): a value read while another failing test ran than the one the case names says during which test; read inside the case's own test it does not | `ActivityBrowserTest.valueReadDuringAnotherTest` |
| BR-74 | (REC-252, REC-253, REC-254): the tests the prompt names decide the headline; a test that fails without the change too is named as such; a build that failed is "did not run", not passed; a timeout while the program was held at a breakpoint is no result; the same test counts whoever ran it | `ActivityBrowserTest.reportedTestsFirst` |
| BR-75 | (REC-258, REC-260, REC-261, REC-262): "both pass" is read and keeps the picture; its tests are looked up; a value read while another test ran is not OBSERVED for this one; "Starts here" stands on the box that speaks of that line; the case's name does not repeat the result | `ActivityBrowserTest.pictureOfTwoTests` |
| BR-76 | (REC-263, REC-264, REC-265): the changed characters are marked in the changed line, once per file; Before, Now, Should be side by side; an applied fix is called so and says what its tests did | `ActivityBrowserTest.changeExplained` |
| BR-77 | (REC-266): the Overview begins with the problem in your words, the cause, the change and what was recorded before and after; the run's cost comes last; hostile text stays text | `ActivityBrowserTest.overviewStory` |
| BR-78 | (REC-255, REC-256, REC-257, REC-267): what the program printed before and after the change is compared line by line; java -cp counts as started again; a pause inside the JDK names the project's line that called it | `ActivityBrowserTest.programOutputBeforeAndAfter` |
| BR-79 | (REC-259): a method named without its arguments is the call that was read; values written with a unit show actual and expected; a chain of calls is one expression; "not all pass" and "2 of 4 pass" are never read as passed | `ActivityBrowserTest.namesUnitsAndWords` |
| BR-80 | (REC-269, REC-270, REC-271, REC-273, REC-275): a call inside a call, three dots for arguments or in a value, any expression with its value; expected values after the expected one; lists inside lists; a wait for a port is no check; the problem without the orders to the agent | `ActivityBrowserTest.shapesOfAnswers` |
| BR-81 | (REC-270, REC-271, REC-272, REC-277): steps with places of several lines; a program run in the same command as the tests; the regression test the agent wrote | `ActivityBrowserTest.stepsRangesAndOneCommand` |
| BR-82 | (REC-274): a test that fails with the change and without it is not blamed on the change; an exit code alone is no failed test | `ActivityBrowserTest.failsWithoutTheChangeToo` |
| BR-83 | (REC-280 to REC-284): a run without a single test; one test under two names; a verdict said twice, words after the equals sign; Reproduce names the session that was started | `ActivityBrowserTest.oneTestTwoNamesAndNoTest` |
| BR-84 | (REC-287, REC-289, REC-290): a request nobody answered; the pause a value belongs to; two boxes at the same line with one read value | `ActivityBrowserTest.sameLineTwice` |
| BR-85 | (REC-286, REC-288, REC-291): a run in IntelliJ without a test; the agent's own run is the evidence, not yours after its answer; a passing case and the output of a failing run | `ActivityBrowserTest.theAgentsOwnRun` |
| BR-86 | (REC-292): a source file written by a shell command among the changed files; tests later in that command | `ActivityBrowserTest.writtenByAShellCommand` |
| BR-87 | (REC-293): tests run after the change with `../mvnw` count | `ActivityBrowserTest.wrapperInTheParentFolder` |
| BR-88 | (REC-294): a command after the change that the report does not know is named, not "nothing was run" | `ActivityBrowserTest.unknownCommandAfterTheChange` |
| BR-89 | (REC-295): without a code change the tab is there and says so | `ActivityBrowserTest.noChangeSaysSo` |
| BR-90 | (REC-296, REC-297, REC-299): the fix taken out in one command and put back in a later one; the same request before and after; logpoints under the cause | `ActivityBrowserTest.fixTakenOutAndPutBackLater` |
| BR-91 | (REC-298): the verdict written with the case, not with the result | `ActivityBrowserTest.verdictWithTheCase` |
| BR-92 | (REC-300): the line's number after the agent's change beside the old one, a rewritten line, a number that is already the new one; the click from the Conclusion and the Timeline | `ActivityBrowserTest.lineAfterTheChange` |
| BR-93 | (REC-301, REC-302): the same line in two boxes: own steps, "Starts here", the click on a box's class and line, a class name | `ActivityBrowserTest.theBoxOfTheRetry` |
| BR-56 | D11: live view: the place of a logpoint output line (`File.java:line`) calls `openSource`; the saved report keeps it as text (0.5.9) | `ActivityBrowserTest.logpointOutputOpensCode` |
| BR-38 | E16: Changes & validation tab: result and the agent's verdict (AGENT), the checklist, one net change per file (whole lines), the same test before and after ("differs"), every check after the change; FAILED when the test still fails; the Markdown section | `ActivityBrowserTest.changesAndValidationTab` |
| CV-1..CV-3 | E16: the result rule (latest run per test after the last change: PASSED, MIXED, FAILED; NOT VALIDATED, CHANGED AGAIN AFTER THE LAST CHECK, CHECKED THE OLD PROGRAM, CHECKED WITH NO TEST RESULT); test files | `ChangeValidationTest` |
| AK-OWN | REC-241: the run configuration the agent writes for itself and deletes again is not a code change; any other run configuration is | `ActivityKindsTest.theAgentsOwnRunConfiguration` |
| CV-4 | E16 (REC-223): the latest result per test by name, a passing whole-suite run counts for every test, a run without the fix left out, a nameless rerun counts for the names its run listed, still failing at the end stays FAILED; attempts counted | `ChangeValidationTest.perTest` |
| CV-5 | E16 (REC-229): a run without the fix: git stash … pop, or git checkout -- / git restore with the fixed file copied back after the test; not a backup copy alone or a checkout that stays | `ChangeValidationTest.withoutFix` |
| CV-6 | E16 (REC-231, REC-233): of several requests in one command, the one that changes something and is not preparation (reset, login, readiness), else one that changes something, else one that is not preparation, else the first, with how many others; no URL in the request itself: the old naming | `ChangeValidationTest.pickRequest` |
| CV-8 | (REC-252, REC-253, REC-255): tests that did not run are no result; a run in another working tree is a run without the change; java -cp starts the program | `ChangeValidationTest.didNotRunCleanCopyAndMainClass` |
| CV-9 | (REC-253): the tests the prompt names decide; another failing test is named after them | `ChangeValidationTest.reportedTestsDecide` |
| CV-10 | (REC-272, REC-273, REC-274): the class a command starts, also beside tests; a wait for a port is no check; an exit code alone; fails without the change too | `ChangeValidationTest.programBesideTestsProbesAndExitCodes` |
| CV-11 | (REC-280): a build in which no test ran is no test result | `ChangeValidationTest.noTestRan` |
| CV-12 | (REC-286, REC-287): no test ran in IntelliJ; a request without an answer | `ChangeValidationTest.noTestInIntelliJAndNoAnswer` |
| CV-13 | (REC-292): tests after the write in one command check it, tests before it do not | `ChangeValidationTest.testsInTheCommandThatWrote` |
| CV-14 | (REC-293): a test run with `../mvnw` is a test run | `ChangeValidationTest.wrapperInTheParentFolder` |
| CV-15 | (REC-294): which commands are not recognized, the same list as BR-88 | `ChangeValidationTest.unknownCommands` |
| CV-16 | (REC-296): the fix taken out in one command and put back in a later one; not when dropped, edited between, or another file | `ChangeValidationTest.takenOutAndPutBackLater` |
| CV-7 | E16 (REC-233): an Edit that undoes an earlier one exactly and a later Edit that puts it back are a pair; taken out and not put back, or in another file, is not; a failed test between them becomes "without the fix … as a regression test should" | `ChangeValidationTest.undoneByEdit` |
| RH-2 | E26 (REC-229): the user name as %USERNAME% or $USER where it stands as a word; not inside another word, not a common or short name | `RedactionHomeTest.hideUser` |
| RH-3 | (REC-278): a home folder cut in the middle of the user name is hidden too | `RedactionHomeTest.hideCutHome` |
| RH-1 | E26 (REC-226): the home folder as %USERPROFILE% (backslashes, JSON string, forward slashes) or ~ (Git Bash, Linux); another user's longer name kept | `RedactionHomeTest` |
| RM-U12 | E1: IntelliJ reports named `<app>-debug-v<n>.html` / `<app>-fix-v<n>.html`, each kind with its own versions; plain names apart; the kind read back from a name | `ReportFilesTest.rmU12` |
| MU-3 | C15 (REC-225): a prompt whose id the telemetry does not use, or without an id, names the calls under the first unknown id | `ModelUsageTest.promptIdsDiffer` |
| MU-1, MU-2 | C15: Claude Code's `api_request` events from an OTLP/HTTP JSON logs body (session from the resource, numbers as strings or numbers, other events skipped); totals and per prompt, a call sent again counted once | `ModelUsageTest` |
| TS-1..TS-3 | C15 (TS-3: Set Up's box, REC-163): the telemetry entries in the user settings: on (logs to this IDE, token header, metrics none), up to date on a new port, off takes out only ours; the user's own telemetry or a switched-off telemetry left alone | `TelemetrySettingsTest` |
| TS-4 | C15, REC-304: Set Up's "Show tokens and cost" box starts unticked, and ticked only when it is on already | `TelemetrySettingsTest.boxIsNeverTickedForTheUser` |
| MP-1..MP-3 | REC-304: what JetBrains Marketplace checks in `plugin.xml`: name, id and vendor; the description (Latin letters, length of its first line, https links); Java required, no dependency twice | `MarketplaceDescriptorTest` |
| US-1 | E17: the usage event replaces the one before, is not the agent's activity, reaches the model and the Markdown | `UsageTest` |
| BR-39 | E17: tokens and cost in the Overview, total and per prompt, OBSERVED; nothing without telemetry | `ActivityBrowserTest.tokensInOverview` |
| R-21 | Stop Recording (End Investigation until v0.3-40, Mark as Finished until v0.3-37): the recording ends with the "Recording stopped (from recorder - Stop Recording)" step, the report is written again in place, later events of that conversation are ignored, the next prompt starts a new investigation | `RecorderServiceTest.testMarkAsFinished` |
| R-22 | SessionEnd reasons shown as sent ("Investigation ended (SessionEnd - prompt_input_exit)", unknown values unchanged); a SessionEnd of another conversation changes nothing; FINISHED when Claude had answered | `RecorderServiceTest.testSessionEndReasonAsSent` |
| R-15 (v0.3-28) | /clear (SessionEnd) ends the investigation: "Investigation ended (SessionEnd - clear)", ENDED as Claude never answered, the report written, later events of that conversation ignored | `RecorderServiceTest.testSessionEndEndsTheInvestigation` |
| R-06 (v0.3-28) | A prompt from another conversation starts a new investigation and leaves the last one as written at Claude's answer, with no "ended" step | `RecorderServiceTest.testReplyContinuesAndAnotherConversationStartsANewOne` |
| R-15..R-20 | SessionEnd changes nothing (no answer: ended without one at the next conversation); the report written again in place after a reply; StopFailure as Claude's failed message; permission as Claude's message, once, "waiting for your input" ignored; debugging without a prompt not recorded; prompts and answers marked as messages | `RecorderServiceTest` |
| BR-05 | Live view breakpoint count reads "Breakpoint added/removed" lines inside the agent's calls | `ActivityBrowserTest.breakpointCountReadsMergedChanges` |

Not automated yet: the tool window switching from its home view to the recording, the separate window, `JvmPauseWatcher` against a real Java debug session (needs the UI test suite or a manual run), and the recent-reports links and receiver switch in the sandbox IDE.

The fixture `src/test/resources/fixtures/claude-hooks-2026-12-01.jsonl` is the 1 Dec capture without
`transcript_path`, `scratchpad_dir`, `background_tasks` and `session_crons` (they hold the OS user name or nothing
the recorder uses).
| M0 | The IDE's Java runtime includes `jdk.httpserver` (decides D10) | `RuntimeCheckTest` |

## Checked by hand (not automated yet)

The dialog itself, the notification texts, and Claude Code actually sending hooks after setup. Steps:
`docs/developer/handoff.md`, "Manual check of Set Up Agent Recording (Claude Code)". The UI suite (Starter + Driver) will take over the dialog
and menu parts.

## By hand for v0.3-38: IntelliJ 2026.3 and router mode

- **Two IntelliJ versions.** `gradlew runIde` opens 2026.2.5, `gradlew runIde263` opens 2026.3, each with its own
  sandbox (set up the MCP server and Set Up Agent Recording in each). Run the test prompt below in both. Check: the
  badge, the Markdown answer, Stop Recording, Open report, the separate window (minimize, maximize, taskbar).
- **Router mode (REC-87).** IntelliJ 2026.2+ can hide the debugger tools behind one tool, `execute_tool` (Settings |
  Tools | MCP Server, Exposed Tools: debugger tools "Router-only"). With it on, the recorder may see every debugger call
  as `execute_tool`. To find out what it receives: turn on the registry key `agent.debug.recorder.capture.hooks`
  (Help > Find Action > Registry), run the test prompt, and look at `debug-reports/capture/claude-hooks-<date>.jsonl`
  (it holds project paths: keep it inside the team). Then turn both off again.
- **Stop Recording since v0.3-40** (End Investigation before). While a recording runs, the stop square in the tool
  window's title bar is red, tooltip "Stop Recording"; the live view has the same red "■ Stop Recording" button. Click
  either: the last step reads "Recording stopped (from recorder - Stop Recording)", the report is written again, the
  agent keeps working, its next calls are not added; the next prompt starts a new recording. Without a recording the
  title bar's square is gray and the live view has no button.
- **Recording off for the project since v0.3-40.** Settings > Tools > Agent Debug Recorder: untick "Record agent
  debugging in this project". The tool window button turns gray, the strip says "Recording is turned off for this
  project" with "Turn on". Send the test prompt: Claude debugs as usual, no "hook failed" lines, nothing appears, no new
  report. Turn on, send the prompt again: recorded as before. Turning off during a run ends it with "Investigation ended
  (from recorder - recording turned off)" and its report. Restart the sandbox: the setting is kept.
- **Router mode since v0.3-39.** Turn on **Settings | AI | MCP Server | Exposed Tools > Enable router-only mode**,
  install IntelliJ's **ij-debugger** skill for Claude Code (Settings | AI | Skills, "Claude Agent (Global)"), run Set
  Up Agent Recording once (the project's skill is updated), restart Claude Code, run the test prompt. Check: the
  Timeline shows the same titles as without router mode ("Set breakpoint ConfirmationService.java:31", "Start
  debugging DebuggingDemoApplication", "Wait for the program to pause"), not `execute_tool`; a call's details say
  "Called through: execute_tool (IntelliJ IDEA's router mode)" with the command. Research: `docs/design/research/router-mode.md`.

## Test prompt for a run by hand (2 Dec 2026)

The demo's orders are `ORD-1001` and `ORD-1002`, and the app's port comes from its configuration (8085 in Ayan's
setup), so the prompt names neither a bare `1001` nor a port:

```
In this project, find out why confirming order ORD-1001 fails and the order stays unconfirmed. Use only IntelliJ IDEA's debugger tools for debugging and do everything yourself, without asking me anything:
1. Set line breakpoints where you think the confirmation fails.
2. Start the run configuration DebuggingDemoApplication in debug mode. Read the port it listens on from its console.
3. Send the failing request yourself in the background so it doesn't block you: POST /api/orders/ORD-1001/confirm on that port.
4. At each pause, read the variables of the top frame, then resume.
5. When the request has finished, explain the root cause, with the class, line and variable values that show it. Don't modify any code.
6. Clean up: remove the breakpoints you set and stop the debug session.
```

