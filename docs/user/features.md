# Features

Everything Agent Debug Recorder does, in the order a user meets it. Each feature has a stable ID; the same IDs are used
in [feature-code-map.md](../developer/feature-code-map.md) (its code, tests and settings) and in `STATUS.md`. Written
from the code and the tests (version 0.4.1 in development, 3 Dec 2026).

"Tested by": **unit** (plain Java, JUnit 5), **platform** (IntelliJ test framework), **browser** (the page in
Chromium), **manual** (by hand in the sandbox IDE, Windows 11). Test IDs are in [testing.md](../testing/testing.md).

## A. Install, update, uninstall

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| A1 | Install from GitHub with updates | Add the repository's `updatePlugins.xml` once as a plugin repository; the plugin installs from the Marketplace tab and each release is offered as an update | manual (3 Dec) |
| A2 | Install from a zip | The release zip installs with Install Plugin from Disk | manual |
| A3 | What's New | The CHANGELOG section of the version is shown in Settings > Plugins and in the update offer | manual (3 Dec) |
| A4 | Compatibility | Installs in IntelliJ IDEA 2026.2 (build 262) and later, no upper limit | manual (2026.2.5, 2026.3) |
| A5 | Uninstall | Remove the setup in each project, then uninstall the plugin; nothing else is left in the project | manual |

## B. Agent setup (Claude Code)

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| B1 | Set Up Agent Recording (Claude Code) | Writes the recorder's hooks into the project's `.claude/settings.local.json` after showing every change; keeps everything else in the file; running it twice changes nothing. The dialog opens with "Set Up will:", three lines (hooks, skill, private token, a tick when nothing is needed), then the Options (MCP server name, the two waits, the recorder's port, last hook) and Exact changes, folded (REC-130). When nothing will change: "Exact changes (none)" and "Set Up (nothing to change)" (REC-136) | unit SET-01…SET-21, SET-29…SET-32 |
| B2 | Kept out of git | Adds `.claude/settings.local.json` to `.git/info/exclude`; refuses when git already tracks the file | unit SET-17 |
| B3 | Debugging skill | Writes `.claude/skills/intellij-debugging/SKILL.md`: how the agent waits for a slow debug launch and for the started program to be ready (5 minutes each by default), router mode, build first, when asked to fix: see the reported failure before changing code, and how to write its final answer (Root cause, Fix, Test, How to check, Evidence, with `File.java:line`; the fix marked not applied, not tested); a skill you edited is never changed or removed When it is done the agent stops what it started and removes its breakpoints unless asked to keep them; it checks its fix at the pause and where else the code is reached, builds after a change and reads the results (REC-142). If a launch fails it reads why; a port held by another process is named and the user asked, and requests that never hit a breakpoint are checked (REC-147). Readiness checks pause with the shell's own sleep, the tools' arguments are named, and a resume with no further pause expected uses a short timeout (REC-166). It names only checks it made, gives test counts as the run reported them and keeps temporary files out of the project (REC-169). Breakpoints or logpoints, the agent's choice; asked for a fix after debugging in the same conversation, it does not debug again; it changes the code, not the failing test, adds the regression test, restarts what ran the old code, reads the result and the deciding value again and says when the fix was applied (REC-148) | unit U-47…U-49, U-53, U-71, U-73, U-78…U-80, U-84, U-85 |
| B4 | Remove Agent Recording Setup (Claude Code) | Takes only the recorder's entries and skill out; the file is never deleted | unit SET-08 |
| B5 | Copy Agent Recording Hooks (Claude Code) | Copies the hook entries, to add them to a settings file by hand | unit (same entries as B1) |
| B6 | Setup out of date | At startup, offers to update a setup made by an older version or for another receiver port, or whose debugging skill is older than the current one (unedited only); with Update and Check Setup… | unit SET-24, SET-26 |
| B8 | Check Agent Recording Setup (Claude Code) | Says whether this project is set up, without changing anything: a verdict and one line each for the hooks (this IntelliJ's port, every event), the debugging skill (current, older, edited, missing), the private token (kept out of git) and the last contact from Claude Code. When something can be updated, its button opens Set Up | unit SET-25…SET-28 |
| B7 | When nothing is recorded | Once per IntelliJ start, an information note: Claude Code has sent nothing since IntelliJ started although the project is set up and a debug session started (Claude Code started in another folder); or a recording had a debug session but no call of the MCP server (another server name in Claude Code). The second also as an INFO step in the recording, with Set Up Agent Recording… | unit U-69; platform R-30 |

## C. What is recorded

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| C1 | Recording starts with your prompt | Your prompt to the agent (Claude) starts a recording; a reply in the same conversation continues it; a prompt from another conversation starts a new one; debugging without a prompt is not recorded | platform R-06 |
| C2 | The agent's tool calls | Every call to IntelliJ's MCP tools, with arguments, result, error and duration, in the order the agent made them; plain titles ("Set breakpoint ConfirmationService.java:29") and kinds | unit U-23…U-27, U-30, U-60; platform R-02 |
| C3 | Router mode | Calls made through IntelliJ's `execute_tool` are recorded as the tool they run | unit U-56…U-59; platform R-28 |
| C4 | Shell commands | The agent's shell commands (`curl`, `mvn`, …) as steps with result or exit code; also PowerShell and Monitor (REC-114); long output keeps its start and its end, where a build or test run says how it went (REC-128) | unit U-51, U-68; platform R-26; browser BR-14, BR-24 |
| C4a | Code the agent reads | Claude Code's own Read, Grep, Glob and LSP calls as steps ("Read OrderService.java", "Search for …", "Find files …"), outside the call log, which holds only MCP messages | unit U-68; browser BR-24 |
| C4b | Code the agent changes | Claude Code's Edit, Write, MultiEdit and NotebookEdit calls and IntelliJ's replace_text_in_file as steps ("Edit OrderRepository.java"); a shell command that changed files the agent had read (Claude Code's note in its result) names them; all shown as "code change" (REC-111) | unit U-74, CF-01 |
| C5 | Debug sessions and pauses | Each session start and end; each pause with class, method, line and thread; the method named by the running JVM | platform R-01, R-07…R-09; unit U-20…U-22, U-29 |
| C6 | Call stack and variables | Up to 20 frames (JDK and framework frames counted) and the top frame's variables, read from the JVM without running program code; BigDecimal, enums, java.time and UUID as values | unit J-01…J-03, U-31, U-34, U-35 |
| C7 | Breakpoints | Breakpoints at start by kind (disabled marked); changes made by the agent's call shown inside that call; a moved breakpoint says so; a breakpoint that doesn't pause (logpoint) says "(doesn't pause)" | unit U-32, U-33; platform R-04, R-10, R-12 |
| C8 | IntelliJ's launch | The debug launch, its Before launch build, other builds and indexing as steps with times; a late or failed launch says what IntelliJ was still doing | platform R-11, R-23…R-25 |
| C9 | The agent's answers | Each answer is a message; the last is the conclusion (up to 20 000 characters, cut at a line end) | unit U-28, U-36; platform R-13, R-14, R-27 |
| C10 | The agent's state | Working, running a command, waiting for the program, waiting for your permission, answered; session ended (/clear, exit); turn failed | unit U-37; browser BR-08, BR-13, BR-14 |
| C11 | When a recording ends | The agent's session ends, you click Stop Recording, or you turn recording off; a call with no reply for 5 minutes is closed as "outcome unknown" | platform R-05, R-21, R-22, R-29 |
| C12 | Edited files seen at once | When the agent edits or writes a file of an open project, IntelliJ is made to see the change before the agent's next call (up to 1 s), so a build or test run right after uses the new code; a file with unsaved changes in an editor is left alone; registry key `agent.debug.recorder.refresh.edited.files` turns it off (REC-151) | unit G4-1..G4-3; manual |
| C13 | Test runs in IntelliJ | Each finished test run in IntelliJ (JUnit, TestNG, Maven or Gradle tests shown as a test tree), started by the agent or by you, is a step "IntelliJ test run: <name> (2 passed, 1 failed)" with each failed test and its message (REC-152) | unit TR-1..TR-3; manual |
| C14 | Edits kept whole | The agent's Edit, MultiEdit and Write calls keep their old and new text and the file as it was, up to 20 000 / 30 000 characters, instead of 300 (REC-150) | unit ST-E1 |
| C15 | Tokens and cost (opt-in) | Set Up's "Show tokens and cost" box (ticked by default; REC-163) or Show Tokens and Cost (Claude Code) turns on Claude Code's official telemetry in the user settings, sent only to this IDE (127.0.0.1, private token); the recorder keeps the model calls of the conversation it records. Turn Off takes out only its own entries; telemetry you set up yourself is left alone (REC-162) | unit MU-1, MU-2, TS-1..TS-3; manual |

## D. Live view

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| D1 | Tool window | The Agent Debug Recorder tool window shows the recording; it opens by itself when a recording starts | platform UI-01 |
| D2 | Open in Editor, Open in Separate Window | The live view in an editor tab or in a window of its own (minimize, maximize, taskbar) | manual |
| D3 | Tabs and one page | Overview (with Agent details), Timeline, Communication and call log, Runtime sequence, Prompt, Conclusion, Changes & validation (when code changed); or everything on one page; each tab keeps its place | browser BR-06, BR-16, BR-20 |
| D4 | Follows the newest step | On Timeline the page follows new rows while you are at the bottom (Follow) | browser BR-19, BR-20 |
| D5 | IntelliJ's look | IntelliJ's backgrounds and fonts (Inter, JetBrains Mono embedded), light or dark as the IDE | browser BR-12 |
| D6 | The conversation | Your messages and the agent's in the Timeline; the agent's answer as Markdown; long messages fold at 8 lines | browser BR-10, BR-17, BR-18 |
| D7 | End window | When a recording ends: how long it took (without the time it waited for you; the recording's length beside it), tool calls, pauses and why it ended ("Recording stopped" after Stop Recording) | browser BR-22, BR-23 |
| D8 | Tool window and menu icon | The recorder's mark (also beside Tools > Agent Debug Recorder); IntelliJ's green badge while recording; grey when recording is off | unit U-54, U-55, U-61, U-63, U-64, U-66 |
| D9 | Laid out for IDE sizes | From a split editor tab (510 × 418) to a maximized window, nothing cut off, no sideways scrolling | browser BR-04, BR-09 |
| D11 | Open the code from the Timeline | In the live view, the place in a breakpoint, logpoint or pause row (`File.java:line`, `Class.method:line`) opens that line in the editor; the saved report keeps it as text | browser BR-30 |
| D12 | Open report after the recording ended | The live view keeps the report of a recording ended by Stop Recording or by a new conversation, so Open report stays | platform R-01, R-06 |
| D10 | Light on IntelliJ | The live view's update is built once per change in the background and shared by all open views; a view you can't see does nothing; the same text is never sent twice; the page asks IntelliJ nothing while it draws | unit U-70 |

## E. HTML report

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| E1 | A report per investigation | One self-contained HTML file in the project's `debug-reports` folder, written at each answer of the agent and once more when the recording ends; named by its kind, `ShopFlow-debug-v1.html` or `ShopFlow-fix-v1.html` (the agent changed code), with the same kind in the page title and a DEBUG / FIX chip (REC-160) | platform R-01, R-03; unit RM-U12; browser BR-37 |
| E2 | Replay | The report replays every step (Play, Next, Restart, speed) | unit (report module, HW-U6); manual |
| E3 | Recent reports, Open report | The tool window lists the newest 8 reports; a notification and the live view offer Open report; Open Reports Folder | unit UI-02, UI-03 |
| E4 | No report without debugging | A conversation in which nothing was debugged writes no report | platform R-03 |
| E5 | Recorded wording | A recorded investigation never shows the Eclipse plugin's wording | browser BR-03, BR-15 |
| E6 | Your time apart from the agent's | After the agent's answer the time until your reply or the end is "Waiting for you", not "Agent thinking"; "took" leaves it out and gives the recording's length beside it ("took 1 min 17 s · recording 18 min 27 s"); the thinking shown between two pauses leaves it out too | unit (report module, SQ-U7); browser BR-23 |
| E7 | Who did what | In IntelliJ recordings each Timeline row and Runtime sequence row has a coloured left bar and a label: debugger, ● breakpoint and ○ logpoint (doesn't pause) in IntelliJ's red, ● removed (pale), pause, command, code (reading), IntelliJ. Titles name the source ("Agent (Claude) ran: …", "Agent (Claude) read: …", "IntelliJ: …"). A gap reads "Agent (Claude) working" (10 s or more: "…, no recorded call"); in the call log a gap says what filled it ("Meanwhile, outside the debugger": the agent's recorded commands) or "No request". Only what was recorded | report unit SQ-U8, AK-U1; browser BR-25 |
| E9 | Values checked at each pause | In IntelliJ recordings each pause in the Timeline lists what the agent evaluated there before the program went on: the code (package names dropped) and the value as recorded; a text the agent built from parts is split by its own labels when they all match, else shown whole; those Evaluate rows fold into their pause A pause lasts until the resume, the agent's stop or the program's end; each value shows when it was read (REC-144) | browser BR-29, BR-35 |
| E10 | Debugging time | Once the agent (Claude) has answered: "Debugged in 2 min 38 s (00:31:26 → 00:34:04; recording ran 5 min 48 s)" in the report banner, the Markdown status and the live end window ("debugging (recording ran …)"); the debugging is from the start to the agent's first answer, when the report is first written, without time spent waiting for you; "Debugging finished" and "Recording ended" next to "Started" in Agent details. Before an answer, and in Eclipse recordings: "took" as in E6 In the drawn report: the top bar's line and, in the prompt box, "Started · Debugging finished · Recording ended"; the end window says the answer's time (REC-136) | unit (report module, SQ-U9); BR-32; browser BR-31 |
| E8 | Fix and verify | In IntelliJ recordings an answer with the skill's headings shows under three questions. The agent's opening line comes first. **Why did the problem happen?**: the root cause, where it goes wrong (the lines at the named `File.java:line`, as they were when the agent answered) and how the agent knows (its evidence, with the line of code under each place it names). **What should I change?**: the suggested fix, its before and after with the changed lines marked (also one block marked `// before` and `// after`, comment lines before it, such as the file name, shown above it). **How can I check that the change works?**: how to check, with the requests it names as recorded (full URL, the data sent and whether the agent's data is the same, the result each time; a request never made: "Not in the recording"), the suggested regression test, then the problem reproduced as recorded, folded (launch, breakpoints, each request or build/test command as one line, then each request's method, full URL and data (a variable set in the same command filled in; a loop or data from a file said as such; headers never shown), with its recorded outcome (a background request: the answer from the agent's later read of its output), first output line and step link, the command itself folded; nothing after the program ended; cut commands marked and never copied). Inline code is boxed. AGENT and OBSERVED labels; "not verified by this report", never a status the report can't know; a missing part says so. In the live view `File.java:line` opens in IntelliJ and Copy all copies the complete commands; #step jumps to the Timeline. In the Timeline, a command that sends requests says "sent" with the method, the full URL and its recorded result (a loop, more requests and a background run said), and the read of a background request's output says whose answer it is. Without the headings, or with a heading twice: as before The code the agent actually changed (Edit calls), with the whole lines before and after, as an OBSERVED block under the suggested fix and a "✎ N FILES CHANGED" chip; also in the Markdown report (REC-146) | unit U-71, U-72; browser BR-26, BR-27, BR-28, BR-34, BR-36 |
| E11 | Background tasks | An answer while the agent's own background task (Monitor, a command left running) still runs is an update, not its answer: the debugging time goes on, and the time after it is "Waiting for the agent's background task" (REC-132) | unit U-75, CF-02; platform R-31 |
| E12 | Router or direct mode | How the agent reached IntelliJ's MCP server, from its recorded calls: in the status line, as an "IntelliJ MCP" chip and a line with the calls per mode in Agent details (REC-133) Drawn in the top bar (chip) and Agent details (OBSERVED line), in the report and the live view (REC-137) | unit CF-03, BR-33, CF-06 |
| E13 | Waiting for your permission | The agent's permission request reads "Waiting for your permission: …"; when Claude Code reports the call's own run time, the wait is shown in the call and left out of the debugging time (REC-134) | unit U-76, CF-04; platform R-18, R-32 |
| E14 | Refused calls by cause | The refused-calls count in the status line has a tooltip with the causes ("3 × project not recognized · 1 × timed out"), also in Agent details (REC-135) Drawn in the top bar (chip) and Agent details (OBSERVED line), in the report and the live view (REC-137) A missing argument has its own cause (REC-143). The chip, "N CALLS REFUSED", opens a list of the refused calls: the step (a link to it), the cause, what it means and what the agent did next; also a "Refused calls" section in the Markdown report. "Cannot access file" is "file not found" (REC-153) | unit CF-05, BR-33, CF-06, CF-07 |
| E15 | Overview | IntelliJ recordings: the first tab and the tab that opens first, foldable to one line, first and full width in One page (REC-175), updated live: Reproduce, Find the cause, Change the code, Validate, Result, each with what happened and its step numbers; each stage says its state on the right (Done, Now, Waiting, Check, Failed); Validate groups its checks with a mark per outcome and shows an IntelliJ test run test by test while it runs; a second change after a check shows attempts (REC-170); a regression test written after the pause shows under Change the code, so the stages never go backwards (REC-172); shell test runs are named, with the full command, and read from the JUnit reports; lines open their step in the Timeline (REC-173); the stage going on glows, its circle blinks and the line below it runs, its running step spins with its time counting up, and while validating the box says what was done so far (REC-167); a debugging-only run says "No code changed"; Agent details is shown under the stages, not as a tab (REC-157). Built from the recording, no agent tokens (REC-154) | browser BR-37 |
| E16 | Changes & validation | When the agent changed code: the result decided from the recorded test results (PASSED, FAILED, MIXED, checked with no test result, not validated, changed again after the last check, checked the old program) and the agent's own verdict (AGENT); how the change was validated; one net change per file; the same check before and after; every check after the change. The "✎ N FILES CHANGED" chip shows the result and opens the tab; also in the Markdown report (REC-154) | browser BR-38, unit CV-1..CV-3 |
| E17 | Tokens and cost in the Overview | With C15 on, in the Agent details box at the top of the Overview (REC-164): Claude Code's cost estimate first, model calls, the input in all and per call and how much of it came from the cache, output, the model (exact split in the tooltip), in total and per prompt, live; also in the Markdown report (REC-162) | unit US-1; browser BR-39 |

## F. Control

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| F1 | Stop Recording | The red square in the tool window's title bar and the red button in the live view end the recording now; the agent keeps working | platform R-21; browser BR-18, BR-22 |
| F2 | Recording on or off per project | Settings > Tools > Agent Debug Recorder; off: the agent debugs as before, nothing is recorded, the tool window says so with Turn on; kept across restarts | platform R-29; unit U-61 |
| F3 | Settings page | Recording; the debugging skill, minutes to wait for a slow launch and for the program to be ready, build before debugging; Reset to Defaults | manual (3 Dec) |

## G. Safety and privacy

| ID | Feature | What it does | Tested by |
|---|---|---|---|
| G1 | Listening only | Never starts, pauses, steps or changes the program or the breakpoints, never edits IntelliJ's settings | by design (no such calls in the code) |
| G2 | Local hook receiver | Listens on 127.0.0.1 only, accepts only the private token from the setup; a payload from a folder that isn't open is dropped | unit H-01, H-02, U-14 |
| G3 | Secret-looking arguments masked | Tool arguments named like a password, token, secret, API key or authorization are shown as `******` | unit (report module, `AsyncReportRecorderTest`) |
| G4 | Capture files off by default | Raw hook events kept for diagnosis only when switched on; home folder written as `~`; paths and background-task data left out | unit C-01…C-03 |
| G5 | Receiver off switch | Registry key `agent.debug.recorder.receiver.enabled` (restart) | manual |
| G6 | Recording never disturbs debugging | Listeners hand over and return at once; all work on one background thread; failures are logged, never thrown back | platform (all R tests) |

## Known issues

See `STATUS.md`: REC-99 (empty page from Open in Editor while recording is off), REC-100 (pause count after turning
recording on during the agent's turn), REC-107 (an "IDE error occurred" from IntelliJ's own MCP server).
