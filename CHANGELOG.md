<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Agent Debug Recorder Changelog

## [Unreleased]

## [0.5.20] - 2027-01-01

### Changed

- **Show tokens and cost** in Set Up is no longer ticked for you, because it changes your own Claude Code settings for all
  projects. If you have turned it on before, it stays on.
- The plugin now needs IntelliJ's Java plugin, which IntelliJ IDEA has. Before, other JetBrains IDEs were offered it too,
  where it was never tried.
- The plugin's description says what **Show tokens and cost** changes, and that nothing is sent over the internet.

### Fixed

- **Open report** no longer uses a call that a later IntelliJ version will remove, and four calls that IntelliJ 2026.3
  marks as outdated are replaced.

## [0.5.19] - 2027-01-01

### Changed

- The plugin's description in Settings > Plugins says what each view shows, how to start, and what is not recorded
  (debugging without an agent). The vendor is now Ayan Dutta.

## [0.5.18] - 2026-12-29

### Added

- The Conclusion names a line of the code before the agent's change, for example `OrderService.java:59`. It now also shows
  where that line is after the change ("line 64 after the change by the agent (Claude)"), or that the agent changed it.

### Fixed

- A click on a line the agent named, a pause, a breakpoint or a logpoint opened the old line number in the changed file,
  which was other code. It now opens the line itself, also after the change was taken back.
- In the picture, a click on a class and its line (`OrderService :59`) opened the first line of the file. It now opens that
  line, and a class name alone opens the class.
- In the picture, "Starts here" could be on the wrong box when the same line stood in two boxes, for example for a first
  request and its retry, and both boxes named both pauses.

## [0.5.17] - 2026-12-29

### Changed

- The Changes & Validation tab is always there. Without a code change it says so, instead of missing without a word.

### Fixed

- When the agent ran a command after the change that the report does not know, the report still said "nothing was run". It
  now says that no test result was recognized, and names the steps.
- A server the agent had started in the background and then stopped itself, for example with `Stop-Process` or
  `taskkill`, was still shown as "Still running when the agent (Claude) answered", with its port as busy.
- A request that nobody answered (curl's status code 000 and nothing else) counted as a check of the problem after the
  change.
- A test run in IntelliJ in which no test ran was shown as a failed test, and as failing "before the change too".
- "Passed after the change" could point to a test run you started after the agent's answer, instead of the agent's own.
- In the picture, one value read at one pause was OBSERVED in every box with the same line. Now only the box of that
  pause is; when the recording cannot tell which box it was, the box says so.
- In the picture, a case that passes could be marked OBSERVED from what a failing run had printed.
- Tests the agent ran with `../mvnw` or `../gradlew`, or with a full path to Maven or Gradle, were not seen: the report said
  "Not validated" although they had run.
- A source file the agent wrote with a shell command (`cat > Order.java`, `sed -i`, `tee`, `Set-Content`) was missing from
  the changed files, without a word. It is now named there, with its step; its lines are not compared.
- A value could be listed at a second pause where it was not shown, when the agent waited for a pause it was already at.
- When the agent took its fix out, ran the test and put the fix back with a later command, the failing test was shown as a
  failure after the change, and the report said there was "no run without the change". It is now a run without the fix.
- The report said "No check was made both before the change and after it" although the same request had been sent both
  times. It now names the two steps.
- The picture was missing when the agent wrote "correct" or "wrong" with the case and not with the result.
- "Cause seen in the debugger" left out values that logpoints had printed.

## [0.5.16] - 2026-12-27

### Added

- The Overview begins with the problem in your words, the cause and the change, and what was recorded of the same check
  before and after. The run's model, tokens and cost follow at the end.
- In a changed line, the characters that changed are marked, in the Conclusion, the Overview and Changes & Validation.
- The debugging skill asks the agent to explain the change that removes the cause in three plain lines: Before, Now,
  Should be. The report shows them side by side.
- "The reported problem, before and after" compares each test by name, whoever ran it, and the lines the program itself
  printed before the change and after it, for example "Rejected: 0" and "Rejected: 1".
- When the agent starts to use IntelliJ's debugger without having loaded the debugging skill of this project, the plugin
  tells it so once. If the agent goes on without the skill, one later debugger call is sent back with the reason; the same
  call then goes through. Both are steps in the Timeline. Nothing is said while recording is off, when the skill is not
  set up, or with the registry key `agent.debug.recorder.skill.reminder` off.

### Changed

- The tests your prompt names decide the headline ("The reported tests passed"). Another test that fails is named after
  them, and whether it also fails without the change.
- The Conclusion shows one net change per file, code first, instead of the old and the new text of every edit.
- A fix that was applied is called "Fix applied", with the tests that failed before the change and passed after it.
- More boxes of the picture are OBSERVED: a method named without its arguments, variables shown at a pause, an exception
  the program was paused on, numbers the program printed. A value read while another test ran is not OBSERVED for this one.
- The line under "Regression test" speaks of the test the agent wrote, and says so when it was never run without the change.
- The debugging skill asks the agent to look where the program paused before it resumes.
- The debugging skill's description begins with what you would ask for, and its list of headings stands near the top. Run
  Set Up Agent Recording again to update the skill.

### Fixed

- A Maven or Gradle command that failed before any test ran was shown as "passed" when its output went through a pipe.
- A result written as "both pass" made the whole picture disappear.
- "Starts here" could stand on another place than "Where it starts".
- A test that ran into a timeout because the program was held at a breakpoint counted as the reported failure.
- "The program started before the change was not started again" was shown although the agent had started it with
  `java -cp`, or had only run tests.
- "Cause seen in the debugger" listed the first six steps only.
- A shortened step title could still show the beginning of your Windows user name in a saved report.
- Values written as a call inside a call, for example `tierPercent(customer.tier())`, and values in the steps form of the
  picture were never OBSERVED, although the recording had them.
- A program the agent ran in the same command as the tests was not seen, nor what it printed.
- Waiting for a port, or checking that it is closed, counted as a check of the problem.
- A build in which no test ran was listed as a failed test.
- The same test could be counted twice, once by its display name and once by its method.
- "Reproduce the problem" could name a later debug session.
- Lists inside lists were shown as text with dashes, and every numbered item as 1.

## [0.5.15] - 2026-12-26

### Added

- The Conclusion shows a picture of what happened, drawn by the plugin from the agent's answer. When the same code gives
  different results (a test alone or in the full run, one customer or another), it has one row per case: what ran before,
  the deciding value, the result. Otherwise it has one box per step of the failing run. "Step by step" shows it one row or
  box at a time. An answer that fits neither is shown as text, as before.
- Each box says where it comes from: OBSERVED with what was recorded (a value read in the debugger, a test result, a code
  change) and its step, or AGENT for the agent's own words.
- Where the recording has it, a box shows the line of code behind it, with its class, method and line.
- Settings | Tools | Agent Debug Recorder: "Show a picture of what happened in the Conclusion", on by default. Off, the
  Conclusion shows the agent's text only and the debugging skill asks for the answer as before.
- Class and method names in the Conclusion are links. In IntelliJ IDEA they open the code; in a saved report they go to
  the step where the program paused there.
- The debugging skill asks the agent to begin with two to four plain sentences ("In short") and to write what happened as
  one small table in a section of its own, by case or by step. Run Set Up Agent Recording again to update the skill.
- The debugging skill covers tests that fail only when they run together: the agent debugs them in one run. When no run
  configuration covers them, it writes a temporary one (`agent-debug-tests.run.xml`) and deletes it when it is done.

### Changed

- "Where it goes wrong" is now called "Where it starts". The line there can be correct in itself, for example when what
  is missing is the clean-up after it.

### Fixed

- After the agent changed a file, "Where it starts" shows the code as it was before the change. It showed the changed file
  at the old line number, so a line of the fix could be marked as the faulty line.

## [0.5.14] - 2026-12-22

### Fixed

- "The reported problem checked again" no longer picks a clean-up command: a command that stops a process
  (`taskkill`, `kill`, `pkill`, `Stop-Process`) is not counted as a request to the program, even when it then asks
  the port whether it is free.
- A command that sends several requests is named by its most telling one: one that changes something (POST, PUT,
  PATCH, DELETE), else one that is not a readiness or health check, else the first; with how many others it sent
  ("POST :8080/api/orders + 5 more"), not by its first URL. Its status is also read from curl's `HTTP 409` line.
- A shell command of several lines is recorded whole (as a block), not only its first line. A run that started the
  program and checked it with requests in one such command showed "No request sent after the change".
- A command that starts the program and then sends requests to it counts as both: the program started again, and a
  request after the change. A reset of the demo data, a login or a readiness check no longer names such a command when
  it also sends the real request.
- When the agent takes its fix out with Edit, runs the test and puts the fix back with Edit, the test is shown as "Ran
  without the fix" and those two edits are not counted as attempts at a fix (the run of 22 Dec showed 4 attempts for
  2).
- A line of `grep -n` output in the same command is no longer shown as a request's answer.
- Clear in the live view now empties every open view of the project (tool window, editor tab, separate window), and
  the status line above it says "Not recording" instead of "Finished · …". The tabs and their counts of the cleared
  recording no longer stay. Show the last one again brings it back everywhere. Reports are not touched.

## [0.5.13] - 2026-12-21

### Fixed

- A test run with the fix taken out is also recognised when the agent takes it out with `git checkout -- <file>` or
  `git restore <file>` and copies the fixed file back after the test in the same command (`cp`, `copy`, `Copy-Item`,
  `mv`, `move`), not only with `git stash` … `pop`. Such a run is shown as "Ran without the fix", not as a failed
  test after the change.
- A shell command is now recorded up to 2,000 characters instead of 300, so the end of a long command (here, the fixed
  file copied back) is in the recording. Other arguments keep the 300-character cut.

### Changed

- The debugging skill no longer asks the agent to write the code again when it applied the fix: it names each changed
  file and says what it changed and why, since the recording shows the exact change. A fix that is only suggested
  still comes as `// before` / `// after` blocks, now with real lines only (no `...`, no comments that describe code)
  and a block for each place. After updating, Set Up (Update) writes the new skill.
- In the Conclusion, when the agent changed the code itself, its own before/after blocks are folded under the
  Suggested fix ("The agent's own before and after, as it wrote it"); the recorded change, with its − and + lines, is
  right below. Before, a fix spread over several places showed the agent's blocks with "// ..." and comment lines
  that only described the code. A fix that was only suggested shows its blocks as before.
- A saved IntelliJ report also writes your user name as `%USERNAME%` (or `$USER`) where it appears as a word in what
  was recorded, for example Spring's "started by …" line or the owner column of `ls -l`. Names shorter than 4
  characters and common words (admin, user, test, …) are left as they are. The live view is unchanged.

## [0.5.12] - 2026-12-21

### Changed

- The debugging skill now says plainly that a fix includes a regression test when the project has tests: the test must
  fail without the fix and pass with it, and checking the fix with requests to the running program does not replace
  it. It may be skipped only when the project has no tests or the bug is not in the code, and the answer's `## Test`

  then says why. The answer always has `## Test` after a code change: the test added, whether it failed without the

  fix, and its result with the fix. Before, the skill said both "add the regression test" and "if one fits", and some
  runs fixed the bug without a test or a word about it. After updating, Check Agent Recording Setup says the skill is
  out of date; Set Up (Update) writes the new one.

## [0.5.11] - 2026-12-21

### Fixed

- The test result in the Overview, Changes & Validation, the chip and the Conclusion's Markdown is now the latest result
  of each test by its own name (from the JUnit reports), not of each test command. A whole-suite run that passes counts
  for every test, and a run that lists no names counts for the tests an earlier run of the same command named. Before,
  a run of one test and a run of the whole suite were two different "tests", so an earlier failing single run kept the
  result orange ("Some of the agent's tests failed") although every test passed at the end.
- A test run in which the agent took its fix out and put it back in the same command (`git stash` … `git stash pop`) is
  shown apart as "Ran without the fix" and is not a result for the final code. It is expected to fail ("as a regression
  test should"); if it passes, the result warns that the test may not catch the problem.
- The result says how many attempts the fix took ("after 2 attempts at a fix") when there was more than one.
- When tests decided the result, it also names the requests sent to the program after the last change, with their steps.
- A program started from the shell (`mvnw spring-boot:run`, `gradlew bootRun`, `java -jar`) counts as starting the
  program again, so Changes & Validation no longer says the program was not started again.
- A shell test run's result in the Markdown report now comes from the counts the recorder read from the JUnit reports,
  as on the page, not only from the command's exit status.
- Per-prompt tokens and cost: when Claude Code's hook and its telemetry give different prompt ids (or the hook gives
  none), the prompt the recorder saw names the calls, instead of "a prompt not seen by the recorder".
- Popups no longer open under the tab bar in Tabs.

### Changed

- "Left running" is now "Still running when the agent (Claude) answered", in the Overview, the Conclusion and the
  recorded answer step: it is what Claude Code listed as running at its answer.
- A saved IntelliJ report writes your home folder as `%USERPROFILE%` (or `~`), so a report you share does not hold your
  user name. The live view is unchanged.

### Added

- Click a step in the Timeline to see all of it in a popup: the full title, status, who reported it (AGENT, OBSERVED),
  its time and duration, the agent's reason, the recorded lines, the arguments with Copy, the result (a long one folded
  behind "Show all"), and links to the same call in the Call Log and to its pause in the Runtime Sequence. A click on a
  link, button or fold inside the row does what it did before. IntelliJ recordings only.
- Settings | Tools | Agent Debug Recorder: "Fix attempts before the agent stops" (default 3, 1 to 5). Set Up writes it
  into the debugging skill, which now says what an attempt is (a new change, then the same test or request again), that
  problems with the build tool, the JDK or a port do not count, and what to report at the limit. Before, the skill
  stopped after the second attempt.
- The debugging skill asks the agent to stop a command it started in the background with its own tool, by its id, not
  only by ending its process. After updating, Check Agent Recording Setup says the skill is out of date; Set Up
  (Update) writes the new one.

## [0.5.10] - 2026-12-20

### Changed

- Turning recording off for a project now turns the debugging skill off too, so the agent debugs as it would without
  this plugin. It uses Claude Code's own setting, `"skillOverrides": {"agent-debug-recorder": "off"}` in the project's
  `.claude/settings.local.json` (the file Claude Code's /skills menu writes); the skill's file is not moved, edited or
  deleted. Turning recording on puts back what was there before. An "off" you wrote yourself is never taken out, and a
  change you make while recording is off stays. Remove Agent Recording Setup takes out what the recorder wrote.
- With recording off, the recorder no longer makes IntelliJ refresh the files the agent edits in that project either.
- Check Agent Recording Setup says when the skill is off because recording is off. If the setting can't be written, a
  notification says so.
- A Claude Code session started before the switch may still use the skill: start it again.
- Remove Agent Recording Setup, when the debugging skill was edited by hand, now asks: keep the edited skill (as
  before), or delete it too, so nothing of the recorder is left in the project. A skill the recorder did not write is
  never deleted.
- Uninstalling the plugin now takes its setup out of every open project, as Remove Agent Recording Setup does but
  without asking: the hooks, the recorder's settings and its "off" for the skill, and the debugging skill if unedited
  (an edited skill stays). It also turns tokens and cost off in the user settings (only the recorder's entries).
  Reports stay. Projects that are not open are not touched; a notification says what was done. Disabling the plugin
  changes nothing (it may be enabled again), and updating it never runs this.
- The debugging skill is renamed from `intellij-debugging` to `agent-debug-recorder`
  (`.claude/skills/agent-debug-recorder/SKILL.md`), so it is clearly the recorder's and not confused with IntelliJ's own
  `ij-debugger`. After updating, Check Agent Recording Setup and a notification at startup say the skill is out of date;
  Set Up (Update) writes the new skill and removes the old `intellij-debugging` folder if it was not edited (an edited
  one is kept and named in the dialog). Remove Agent Recording Setup and uninstalling take out both names. Older reports
  still show the old name as the recorder's skill.

## [0.5.9] - 2026-12-20

### Fixed

- The place a logpoint line was printed at (`File.java:line` under "Logpoint output") opens that line in the editor,
  like a breakpoint's place. Before it was plain text.

## [0.5.8] - 2026-12-20

### Fixed

- A pause's place in the live view (`Class.method:line`) now opens that line in the editor. The link showed a hand
  but nothing answered the click; breakpoint and logpoint places (`File.java:line`) already worked.

## [0.5.7] - 2026-12-19

### Fixed

- The live view's Timeline (Tabs) now follows the newest row from the start. Before, it stayed at the top until you
  scrolled to the bottom yourself: the first draw never moved, and a draw that made the page taller without a new row
  (values under a pause, a longer message, rows wrapping in a narrow tool window) ended the following. Scrolled up to
  read, the page still stays where you are; back at the bottom, it follows again.

### Changed

- In One page, the live view now follows the Timeline's newest row (scrolled away, it stays where you are), instead of
  jumping to the current pause card. When the investigation ends it still goes to the Conclusion.
- In Tabs, Communication and Call Log follows the newest entry too, but only when the window is at least 1100 px wide,
  where the diagram stays beside the log. In a narrower window the diagram is above the log and the page does not move.

## [0.5.6] - 2026-12-19

### Fixed

- Clicks in the live view no longer go unanswered while the agent (Claude) is working. An update that arrived between
  pressing and releasing the mouse button rebuilt the tabs or rows under the pointer, so the click was lost; above all
  in a separate window. While the button is down, updates now wait (at most 1.5 s) and are drawn right after the click.
- The report's Follow kept the current row in view only from the second step on when Play or Next came right after a
  tab change: the tab's own scroll cancelled it. The follow scroll now comes after it.

### Changed

- Open in Separate Window and Open in Editor move the live view there: the tool window hides while the separate window
  or the editor tab is open and comes back when the last of them closes, unless you had hidden it yourself. A new
  recording no longer shows the tool window by itself while the live view is open elsewhere. Showing the same page twice
  made the machine do every update twice.

## [0.5.5] - 2026-12-19

### Changed

- An IntelliJ recording is replayed in its HTML report only. Once the recording ends, the tool window shows Open report;
  Previous, Play, Next, Restart, the speed and "Drag to any moment" are in the report.
- The report's replay steps through every call. The choice between "Replay all calls" and "Replay debugger events only"
  is gone.
- The report's replay has Follow, on by default: while it plays, the current step stays in view in the tab you have
  open (the Timeline row, the call-log row, the Runtime sequence box; in One page, its card). Scrolling by hand turns
  it off; tick it again to follow.
- IntelliJ's MCP mode (direct or router) is no longer shown in the status line at the top or in the agent's details;
  the report keeps it in its data for diagnosis.
- The report's Follow also works in Communication and Call Log: the call log keeps its current row in view inside its own
  box, so the diagram above it stays put.
- The view switch reads Tabs, then One Page; Tabs is still the view a recording opens in.
- Tab names are in title case, as JetBrains' UI guidelines ask for tabs: Communication and Call Log, Runtime Sequence,
  Changes & Validation (and, in Eclipse, Agent Details); the matching section titles in One Page too (Runtime Sequence,
  Changes & Validation, Call Log).
- Timeline in a narrow view (620 px or less, for example the tool window docked next to the agent's terminal): the
  start time and duration columns are hidden so each step's text has room and rows stay short. The time is in the
  tooltip of the step's number and status, and in its details. A wider view (a separate or maximized window) is
  unchanged.

## [0.5.4] - 2026-12-17

### Changed

- Overview: tokens and cost are shown as Claude Code's `/usage` shows them, so the two can be read side by side: tiles
  Model calls, Input, Output, Cache read and Cache write, then `/usage`'s own lines ("claude-haiku-5-5: 1.9k input,
  19.7k output, 3.2m cache read, 98.6k cache write ($0.1918)" and "33 model calls · 97% of input tokens from cache").
  This replaces "Input in all", which added input, cache read and cache write and looked far larger than `/usage`'s
  input. Model calls also counts Claude Code's own small helper calls, so it can be a little higher than `/usage`.
- Overview: IntelliJ's MCP mode (direct or router) and the router-mode note are no longer shown; the report keeps the
  mode in its data for diagnosis.
- A request whose output line ends in curl's status code 000 (nothing answered yet) now says "(no answer)" after it, in
  the Overview and the Timeline.

## [0.5.2] - 2026-12-10

### Added

- Live View Performance (the tool window's ⋮ menu, shown as a notification): how often the live view redrew itself
  during this recording and in the last minute, how long that took and how busy that kept the page. While a recording runs, the same numbers go
  to IntelliJ's log once a minute (`live view:` in idea.log), so a slow machine can be checked without any tool.
- Logpoint hits: every time a logpoint prints something, the recorder takes it from IntelliJ itself and keeps it with
  the step that was running (for example the agent's request), under "Logpoint output" with a "logpoint lines" tag.
  The Runtime sequence shows the hits next to the pauses, in the order they happened: a dashed LOGGED box per
  logpoint (hits in a row at the same line as one box with their count), what it printed with the parts that differ
  between hits marked, the time between boxes, and a note where a logpoint was not hit again. Hits while no agent step
  runs get a "Program" step of their own. A logpoint in a loop keeps its first 200 hits and counts the rest. Before,
  the output was recorded only if it came back in the agent's own debugger call, and a run with logpoints only showed
  "No pause yet".
- While a call runs, the live view already shows the logpoint lines it printed so far, updated at most every
  2 seconds.
- A command the agent started in the background and left running at its answer (for example a server started with
  `mvnw spring-boot:run` to check a fix) is shown: a note at the top of the Conclusion with the command, when it
  started and the port it keeps busy, a line in the Overview, and a "still running" tag on its Timeline step. The
  answer is now called an answer ("1 background command still running"), not an update; an answer while a Monitor
  still runs stays an update.

### Changed

- The debugging skill asks the agent to stop every program it started before its answer, also one it started with
  a build tool or a command to check a fix (for example `mvnw spring-boot:run` in the background), and to check that
  its port is free again. Before, such a program could be left running and hold its port.
- The live view costs much less while an agent works: it redraws only when something changed (the clock still
  ticks every second), builds only the tab you see in Tabs, keeps its highlights still instead of blinking and pulsing, and stands
  still while it is not showing. On a 2-core machine it took a third of the machine during a run and slowed the whole
  system. Each part can be switched off in the Registry (`agent.debug.recorder.perf.*`). Reports are unchanged.
- A call that sets several breakpoints at once (IntelliJ 2026.3) is shown as "Set 3 logpoints" with the logpoint tag
  when they don't pause, and "Remove logpoints" when it removes only logpoints; before, they were all called breakpoints.
- IntelliJ's console output tool is shown as "Read the program's console output" instead of its tool name and
  arguments.

## [0.5.1] - 2026-12-09

### Changed

- The debugging skill asks the agent to check a fix with requests to a program started normally, not in debug mode,
  unless it needs a pause there: any breakpoint, its own or yours, holds a request until it resumes.
- Report: a separator between the parts of a joined expression the agent evaluated is no longer shown as a label
  (`deliveryRegion / → EAST` is now `deliveryRegion → EAST`).
- The debugging skill asks the agent to pass `projectPath` from its very first call to IntelliJ IDEA (its first status
  check was refused without it), to leave breakpoints and logpoints it did not set alone while it debugs, to check the
  debugger status once more before its answer and stop a debug session that started after it stopped waiting, and,
  when IntelliJ's build or a launch times out after a code change, to test with the project's build tool instead of
  waiting again.
- The debugging skill names IntelliJ IDEA 2026.3's debugger tools and their arguments, which the agent cannot list in
  router mode: tools start with `xdebug_` or `jvm_debug_`; breakpoints are set and removed as lists
  (`xdebug_set_breakpoints`, `xdebug_remove_breakpoints`); exception breakpoints with
  `jvm_debug_set_exception_breakpoint`; in router mode a list is given as JSON text. Before, it named the singular
  breakpoint tools, which IntelliJ IDEA 2026.3 refuses.
- Set Up's "Keep the agent's context small" never turns off IntelliJ's own `ij-debugger` skill: it is shown as always
  kept, like `intellij-debugging`, and an "off" an earlier Set Up wrote for it is taken out on the next Set Up. An
  "off" you wrote yourself stays.
- The recording knows IntelliJ IDEA 2026.3's breakpoint tools: "Set breakpoint LoyaltyPointsCalculator.java:24",
  "Set 2 breakpoints: A.java:3, B.java:7", "Remove breakpoints bp#6, bp#7", "Set exception breakpoint
  DateTimeParseException (caught)", "List exception breakpoints" instead of the raw call, and IntelliJ's "Breakpoint
  added" events join the agent's call as one step. Before, only the singular breakpoint tools of 2026.2 were known.
- A report is named after the debug session the agent used when it launched nothing itself (it used one that was
  already running): `ShopFlow-debug-v1.html` instead of `Investigation-debug-v1.html`. `Investigation` is left for a
  recording with no debug session at all.
- Report and live view (IntelliJ recordings): Tabs open on the Timeline; the Overview is the last tab, after the
  Conclusion. In One page it sits in the right column above the Conclusion, folded to one line until clicked.
- The agent's and the run's details are at the top of the Overview instead of a separate "Agent details" box: an Agent
  line (as the agent reported it) and a Run line (observed: model, skill, model calls, IntelliJ MCP mode, refused
  calls), then the tokens tiles.
- The DIRECT MODE / ROUTER MODE chip leaves the top bar; the mode is in the Overview's Run line, and in router mode
  with refused calls a note says that the agent does not see IntelliJ's tool list.
- The result says whose tests passed: "The agent's tests passed after its last change · … · the recorder does not
  check the fix itself", in one line (dark theme: a filled box as before; light theme: coloured words), also in stage 5
  and the "✎ N FILES CHANGED" chip ("AGENT'S TESTS PASSED"). The cut-off quote of the agent is gone; the Conclusion
  has its words.
- The cost is labelled "Estimated cost · at API prices; on a Claude subscription, this run counts toward your usage
  limits instead", also in the Markdown report.
- Check Setup says what its MCP check tested: "A new Claude Code session connects to IntelliJ IDEA's MCP server". When
  everything is set up, the verdict adds "Start Claude Code after IntelliJ IDEA has finished loading the project".

### Added

- A logpoint's output that comes back in a debugger call is recorded whole and shown under that call in the Timeline
  ("Logpoint output · 8 lines"), one line per output with the place it came from. Before, it was one line cut at 300
  characters.
- Report and live view (IntelliJ recordings): filter and search the Timeline. A chip per tag with its count (pause,
  breakpoint, debugger, request, command, code, code change, IntelliJ, …) and a search box; while a filter is on, the
  matching steps are one list under the pause they happened at, with "N of M steps" and Show all.
- Each pause in the Timeline shows the variables IntelliJ's debugger reported when it paused, and the agent's other
  reads there ("Also read here": call stack, another frame's variables, refused evaluations) with their times.
- The Runtime sequence shows up to two values under each pause: what the agent checked there, or else the variables
  when it paused.
- "Checked while paused here" says what each value is: an "Expression → result" header, each result right after its
  expression, and the type in words ("2999.00 (BigDecimal)") instead of IntelliJ's `{BigDecimal@17476}`.
- Breakpoints that were set before the prompt are marked "ALREADY SET · not by the agent" on the Timeline's first step,
  and a blue callout in the Overview names each one, says whether the agent paused there or changed it (pauses after
  the agent set its own breakpoint at the same place are not counted), and that they can steer what it finds.
- Check Setup shows, for information, whether IntelliJ's `ij-debugger` skill is installed for Claude Code and on.

## [0.5.0] - 2026-12-08

### Added

- After the agent edits or writes a file of an open project, IntelliJ IDEA sees the change before the agent's next
  call (it waits at most 1 second), so a build or test run right after the edit uses the new code. A file with unsaved
  changes in an editor is left alone. Registry key `agent.debug.recorder.refresh.edited.files` turns it off.
- Test runs in IntelliJ IDEA are steps of the recording: "IntelliJ test run: OrderServiceTest (2 passed, 1 failed)", with each
  failed test and its message.
- An Overview tab, first in the row, updated live: what happened to the problem in five stages, Reproduce, Find the
  cause, Change the code, Validate and Result, each with its step numbers; the stage going on glows. A debugging-only
  run shows "No code changed". Agent details is shown in the Overview, under the stages, instead of as a tab of its
  own.
- A Changes & validation tab when the agent changed code: the result of the checks after the change (PASSED, FAILED,
  MIXED, checked with no test result, not validated, changed again after the last check, checked the old program),
  decided from the recorded test results, with the agent's own verdict beside it marked AGENT; how the change was
  validated, step by step; one net change per file; the same check before and after the change; every check after
  it. The "✎ N FILES CHANGED" chip shows the result and opens the tab. The Markdown report has the same in short.
  Built from the recording: it costs the agent no tokens.
- The Conclusion asks "Why did the problem happen?" and shows "Reproduce the problem" (before: "the bug"): what the
  agent investigates may be a bug or another kind of problem.
- Tokens and cost: Set Up Agent Recording has a "Show tokens and cost" box (ticked by default), also as Tools > Agent
  Debug Recorder > Show Tokens and Cost (Claude Code); it turns on Claude Code's own telemetry in your user settings,
  sent only to this IntelliJ IDEA; the Overview then shows the agent's tokens (new,
  read from cache, written to cache, output), its model calls and Claude Code's cost estimate, in total and per
  prompt, live; also in the Markdown report. Turn it off with the same action.
- Report names say what kind of work they hold: `ShopFlow-debug-v1.html` when no code was changed, `ShopFlow-fix-v1.html`
  when the agent changed code; the page title starts "Debug:" or "Fix:", and a DEBUG or FIX chip is in the top bar.

### Changed

- Tabs open on the Overview (IntelliJ recordings; Eclipse recordings still on the Timeline). The Overview folds to one
  line with the stage marks and the result. In One page it comes first, full width, and Changes & validation starts
  folded, since its check lists repeat the Overview.
- Overview: a test run in the shell says what it ran ("Maven test: OrderServiceCheckoutTest", "Maven: all tests of
  shopflow") with the full command under it; any command shown there likewise. Each Validate group has a one-line
  explanation. A line opens its step in the Timeline; the link says "Timeline ›", the step numbers are in its tooltip.
  A finished test run can be unfolded test by test.
- Tests run with Maven or Gradle in the shell: their results come from the build tool's JUnit reports
  (target/surefire-reports, build/test-results) written while the command ran, shown like an IntelliJ test run; without
  reports, from Maven's summary lines and the exit code the command printed, not from whether the shell step succeeded.
- A breakpoint removal that removed nothing (IntelliJ: "removed": false) is shown as "nothing removed", not OK.
- The debugging skill: an edit can move a breakpoint; before checking a change the agent lists the breakpoints and
  removes its own by id, and does not wait for an answer from a paused program.
- Overview: the stages never go backwards. A regression test the agent writes and runs after the debugger found the
  cause, before the change, is shown under Change the code ("Wrote the regression test … first, to see it fail before
  the change"), not under Reproduce; Reproduce is done when the problem was seen in that test or reached in the debugger.
- Set Up has a "Keep the agent's context small" checkbox, off by default. Ticked, it turns off the claude.ai
  connectors, Claude Code's built-in skills and the user's other skills in this project only (three documented
  settings in `.claude/settings.local.json`), keeps `intellij-debugging` on, and keeps any skill ticked to keep. Only
  what Set Up wrote is taken out again. Check Setup has an "Agent context" line for it. Every model call then carries
  fewer tokens (in our demo project, about 37k instead of 53k before any work).
- Agent details says whether the agent loaded the debugging skill (`intellij-debugging`), another debugging skill
  instead, or none; the hooks now also match Claude Code's Skill tool, so Set Up offers to update the hooks.
- Set Up's texts are shorter (intro, tokens hint, the two waits, the last line); Remove says it takes out what the
  recorder added.
- Timeline: a wait loop written as a list (`for i in 1 2 … 12`) gets its count, and requests after the loop are named
  ("…, then 2 more requests").
- Check Agent Recording Setup (Claude Code) has a first line for IntelliJ IDEA's tools: whether Claude Code reaches
  IntelliJ IDEA's MCP server from this project (it runs `claude mcp get` for that one server; connected, unreachable
  with Claude Code's reason, no such server, sign-in or approval needed). Unreachable or missing is a problem with its
  own verdict, "The agent can't use IntelliJ IDEA's tools in this project".
- Timeline: a loop that asks a web address until it answers, with a pause between tries, is titled by what it does
  ("Shell: wait until localhost:8081 answers (up to 20 checks)") instead of the first 90 characters of the command,
  which stays in the step's arguments.
- The debugging skill: run tests in the shell with the build tool (its wrapper when the project has one), one command
  that waits until the tests finish, with its output kept short, and no `sleep` loop; through IntelliJ IDEA only when
  the user asks (test runs through IntelliJ IDEA could return before the tests finished, and the agent then kept
  reading IntelliJ IDEA's run logs, which cost several times as much).
- Overview, Validate: the checks after a change are grouped (Build, Tests, Program and requests, Debugger), each with a
  mark for its outcome (✓ passed, ✗ failed, ! passes alone but fails in the whole suite, a spinner while it runs);
  repeated pauses on one line. An IntelliJ test run going on shows test by test: the test running now, each test that
  passed with its time and each that failed with its message, and the counts so far.
- Overview: when the code is changed again after something checked it, "Change the code" and "Validate" become one
  stage, "Fix and validate", with a box per attempt (what it changed, what checked it, Passed / Tests failed / Not
  checked / Now).
- Agent details: tokens and cost as tiles (cost, model calls, input in all with per call and cache share, output,
  refused calls); the current stage's circle has a pulsing ring.
- Step links say what they are: "step 16 ›", "steps 58, 60 ›", "steps 61–76 ›" (were "#16").
- Test runs: every test of an IntelliJ test run is listed in its step (passed ones with their time).
- The debugging skill: after a second attempt at a fix that still fails, the agent stops and says what it tried; it
  changes files with its edit tools, not with a script in another language.
- Overview: each stage says its state on the right: Done, Now (with a blinking dot), Waiting, Check or Failed.
- Overview, while the recording is live or replayed: the circle of the stage going on blinks, the line below it runs
  towards the next stage, and the running step has a spinner and its time counting up. While validating, the blue
  box says what has been done so far ("built after the change · Run OrderServiceRollbackTest is running") instead of
  "NOT VALIDATED" before anything could be checked. A call that never reported its end is no longer shown as running
  once later steps have finished. Off with reduced motion.
- The Timeline places every step at its real time: a call whose title changes when it ends goes back to the running
  step that started when it must have started, not to a launch or build IntelliJ recorded meanwhile, and a result with
  no running step gets its start from its end and duration (it showed at a start of 0 before).
- The debugging skill: name only the checks actually made (no "checked at a pause" without one), give test counts as
  the test run reported them, and write temporary files to the system's temporary folder, not next to the project.
- Refused calls: "project not recognized" instead of "missing projectPath" (IntelliJ also refuses a path it cannot
  match, for example one given in quotes).
- The debugging skill: between readiness checks the agent pauses with
  the shell's own `sleep` (or `Start-Sleep`), not with Python or another language that may not be installed; it is
  told the arguments of the tools it uses most (start debugging, set breakpoint, resume and step), and to correct a
  refused call from IntelliJ's error message; on a resume after which it expects no further pause it passes a short
  timeout instead of waiting the default 30 seconds.
- The tokens line shows the input in all next to the per-call figure: "about $0.49 · 16 model calls · 1.03M input in
  all (~64k per call, 94% read from cache) · 13k output".
- The debugging skill, for fixing as well as debugging: the agent uses breakpoints or logpoints, whichever suits, and
  cleans up both. When you ask for a fix after it has already debugged in the same conversation, it does not debug
  again: it checks once that the failure is still there, then fixes and verifies. It changes the code, not the failing
  test (unless you ask), adds the regression test to the project, restarts a program it started before the change,
  and after the change reads the result and, if it can, the deciding value again, and runs the other ways into the
  broken code. Its answer says when the fix was applied and gives the result before and after. Every change to the
  code is checked again before the agent finishes, or it says why it could not. After the change it runs the
  regression test once and then the whole test suite once; a test unrelated to the change that fails only in the whole
  suite is named, not investigated further unless you ask. If IntelliJ IDEA's tools are not available, the agent says
  so at once and stops. Run Set Up Agent Recording again to update it.
- The agent's code edits are kept whole in the recording (up to 20 000 characters, the file as it was up to 30 000),
  not cut after 300 characters.
- The refused-calls chip says "N CALLS REFUSED" and opens a list: which step, why, what it means and what the agent did
  next; the Markdown report has the same list. A file IntelliJ could not find is "file not found".

## [0.4.8] - 2026-12-07

### Added

- The report shows the code the agent changed while it worked: in the Conclusion, under the suggested fix, a block
  "Code changed during this investigation" (recorded, not the agent's words) with each file and line, the step and the
  tool, and the whole lines before and after; a "✎ N FILES CHANGED" chip in the top bar leads there. Also in the
  Markdown report. Only when the agent changed code.

### Changed

- The debugging skill: when it is done, the agent stops the program it started and removes the breakpoints it added,
  unless you ask it to keep them; what was there before stays. Before suggesting a fix it checks the fix's key
  expression at the pause and where else the broken code is reached; after changing code it builds before running
  again and reads the test results, not only the exit code; an expression that does not compile is looked up and tried
  once more. If a launch fails, the agent reads why; if the program's port is held by another process, it says which
  one and asks you whether to stop it or use another port, instead of sending requests to an instance it did not
  start; if requests succeed but its breakpoints are never hit, it checks where the requests go. Run Set Up Agent
  Recording again to update it.
- A pause in the Timeline lasts until the program is resumed, the agent stops the session or the program ends
  ("1:21 – 1:48", 27 s), not only the moment it was reported; the values checked there each show when they were read,
  and the box says how the pause ended.
- Refused calls that left out an argument the tool needs are counted as "missing argument" (before: "other" or
  "wrong arguments").

### Fixed

- A program the agent stopped at a pause, or while it ran, was said to have "run to its end" in the Markdown report and
  the report's version without script; it now says who stopped it and at which step.

## [0.4.7] - 2026-12-06

### Added

- Check Agent Recording Setup (Claude Code): says whether this project's hooks, debugging skill and private token are
  set up for this IntelliJ, and when Claude Code last reached the recorder, without changing anything. When something
  can be updated, its button opens Set Up. The startup note also appears when only the debugging skill is out of date.
- Timeline: each pause lists the values the agent checked there (the code and the value as recorded; a text the agent
  built from parts is split by its own labels). In the live view, the place in a breakpoint, logpoint or pause row opens
  that line in the editor.
- The debugging skill: when the request asks for a fix, the agent first sees the reported failure itself (or says it
  could not), so the results before and after the fix can be compared. Run Set Up Agent Recording again to update it.
- The report shows the agent's code changes: Claude Code's Edit, Write and MultiEdit calls, and shell commands that
  changed files, as "code change" steps. Run Set Up Agent Recording again once to add the editing tools to the hooks.
- Agent details say whether the agent reached IntelliJ's MCP server in router mode or direct mode, with the calls in each.
- The refused-calls count says why, grouped by cause (in its tooltip and in Agent details).

### Changed

- An answer the agent gives while its own background task still runs (for example a Monitor waiting for a test) is an
  update: the debugging time goes on until its real answer, and the time after the update is no longer "Waiting for you".
- The agent's permission request reads "Waiting for your permission"; when Claude Code reports how long the call itself
  ran, the time you took to answer is shown in the call and left out of the debugging time.
- Long command output in the report keeps its end as well as its start, where a build or test run says how it went
  (Tests run, BUILD SUCCESS).
- Set Up Agent Recording opens with a short summary: what it will do with the hooks, the debugging skill and the
  private token, each with a tick when nothing is needed. The options stay shown; the exact list of changes is folded
  (click to open; it stays open next time).
- The report says how long the debugging took: "Debugged in 2 min 38 s (00:31:26 → 00:34:04; recording ran
  5 min 48 s)", from the start to the agent's first answer, with the recording's whole length in brackets. Agent
  details also show when the debugging finished and when the recording ended.
- The report's top bar says "Debugged in …", and the prompt box when it started, when the debugging finished and when
  the recording ended; the end window says the time of the agent's answer, not of Stop Recording.
- Set Up Agent Recording, when everything is already in place: "Exact changes (none)" and "Set Up (nothing to change)";
  the list of changes is as tall as its lines; the project folder is shown once.
- Timeline: no "Program ended" line at the bottom while the agent still works; the program's end is its own row.
- The report and the live view show router or direct mode and the refused calls in the top bar ("ROUTER MODE",
  "5 REFUSED" with the causes as tooltip) and in Agent details, marked as recorded, not as reported by the agent.
  Before, only the report's no-script version and the Markdown had them.
- Refused calls "Session … is not suspended" are counted as "not paused yet".
- Set Up's list of changes says "Add a hook for Notification (for permission_prompt|idle_prompt)", not "tools matching".
- Set Up with "Install the debugging skill" unticked says the skill there is left as it is (not "not installed");
  Remove Agent Recording Setup removes it.
- The debugging skill: a problem described in words (no endpoint, test or data named) is reproduced from the project;
  the root cause says what happened, step by step with the values read, and the value that proves it; the fix is one
  change written as `// before` and `// after`. Run Set Up Agent Recording again to update it.
- The debugging skill: the program's address is looked up, not guessed; the agent does not stop to ask when the
  description fits more than one way; projectPath on every call, a real start target, router arguments as
  `--name value`, tool names from IntelliJ's own list. Set Up says "newer text or changed settings" for an update.

### Fixed

- Open report disappeared from the live view once a recording ended (Stop Recording or a new conversation).
- A suggested fix written as one block that starts with a comment naming the file (such as `// OrderService.java`)
  before `// before` was shown as plain code; it is now shown as Before and After, with that comment above it.

## [0.4.6] - 2026-12-06

### Added

- Fix and verify: when the agent's answer uses the debugging skill's headings, the Conclusion answers three questions.
  Why did the bug happen? (the root cause, the code where it goes wrong, and how the agent knows, with the line of code at
  each place it names). What should I change? (the suggested fix, with the changed lines marked before and after). How
  can I check that the change works? (how to check, with the requests it names as recorded; the suggested regression
  test; and the bug reproduced as recorded, one line per command with each request's method, full URL and data). In the Timeline, a command that sends requests shows the method, full URL
  and recorded result. The fix and test are marked as the agent's suggestions, not verified by the report. In the live
  view, `File.java:line` opens the file. Run Set Up Agent Recording again to update the debugging skill

## [0.4.5] - 2026-12-05

### Added

- A short note when nothing reaches the recorder: if Claude Code has sent nothing since IntelliJ IDEA started (for
  example because it runs in another folder), or if the agent's debugger calls were not seen (the MCP server name in
  Set Up differs from the one Claude Code uses). Shown once, as information

### Changed

- The README no longer says that Set Up writes a new token; it writes the same one

### Fixed

- The live view no longer makes IntelliJ wait for its embedded browser on every refresh, which could freeze
  IntelliJ for several seconds and make it name this plugin as slowing it down
- The live view does less on IntelliJ's UI thread: its update is built once in the background and shared by all
  open views, and a view you can't see does nothing

## [0.4.4] - 2026-12-05

### Added

- How long the agent waits for the started program to be ready (for example a web application starting in debug
  mode), in Settings > Tools > Agent Debug Recorder and in Set Up: 5 minutes by default. The debugging skill tells the
  agent to check the readiness you name, never with a fixed sleep; a time limit in your prompt takes its place
- The recording also shows the agent's PowerShell and Monitor commands and the code it reads with Claude Code's own
  tools (Read, Grep, Glob, LSP). Run Set Up Agent Recording again once to add them to the hooks
- Who did what, in colour: each row in the Timeline and the Runtime sequence list has a coloured bar and a label
  (debugger, breakpoint, logpoint, removed, pause, command, code, IntelliJ) and a title that names its source
  ("Agent (Claude) ran: …", "IntelliJ: …"). Breakpoints in IntelliJ's red; a logpoint says it doesn't pause. A gap
  between calls reads "Agent (Claude) working" (from 10 s on: "no recorded call"), and the call log says what filled
  it: the agent's own commands, or no recorded call. Only what was recorded is shown

### Changed

- A command's long output is cut in the report, as other long results already are
- The agent waits up to 5 minutes for a slow debug launch by default (was 3). Run Set Up Agent Recording again (or
  change a minute value in Settings) to update an installed debugging skill
- Settings hints wrap at 70 characters (the ready-wait hint was cut off)

## [0.4.3] - 2026-12-05

### Fixed

- The report's program flow no longer says "the program did not pause at any breakpoint here" at the program's end
  when the program did pause before; it says the program ran to its end after the last pause. In the Runtime
  sequence list the program's end is no longer drawn like a wait for a pause
- After the agent's answer, the time until your reply or the end of the recording is shown as "Waiting for you", not
  "Agent thinking"; "took" leaves it out and shows the recording's length beside it
  ("took 1 min 17 s · recording 18 min 27 s")

## [0.4.2] - 2026-12-04

### Changed

- Tools > Agent Debug Recorder shows the recorder's icon beside the menu entry

### Fixed

- The report's program flow no longer says "the program did not pause at any breakpoint here" at the program's end
  when the program did pause before; it says the program ran to its end after the last pause. In the Runtime
  sequence list the program's end is no longer drawn like a wait for a pause
- After the agent's answer, the time until your reply or the end of the recording is shown as "Waiting for you", not
  "Agent thinking"; "took" leaves it out and shows the recording's length beside it
  ("took 1 min 17 s · recording 18 min 27 s")

## [0.4.1] - 2026-12-04

### Added

- What changed in each release is shown inside IntelliJ IDEA (Settings > Plugins > Agent Debug Recorder > What's New)
  and in the update offer

### Changed

- New icons from the Agent Debug Recorder mark (a trace ending in a red record dot): the plugin logo in Settings >
  Plugins, the tool window button and the live view's editor tab, in light and dark
- Documentation arranged by reader: a list of every feature (`docs/user/features.md`), a contributing and developer
  handbook (`CONTRIBUTING.md`), and a reading guide for AI coding agents (`AGENTS.md`)
- README in a new layout: what was tested, requirements, how it works, install with updates or from a zip, use with
  Claude Code, turning recording off, privacy, troubleshooting, uninstall; logo and tagline "See what your AI agent did
  in the debugger."; `NOTICE` file

## [0.4.0] - 2026-12-03

The first release. The pre-releases `0.3.0-build.<n>` (2 and 3 Dec 2026) were builds towards it.

### Added

- Records how an AI agent debugs with IntelliJ IDEA's own debugger, by listening only: your prompt, every call the agent
  makes to IntelliJ's MCP tools (also through IntelliJ's router mode, `execute_tool`), its shell commands, each debug
  session, pause and breakpoint change, and the agent's answers. Agent: Claude Code
- A recording starts with your prompt; each answer of the agent (Claude) writes the report, and its final message is the
  conclusion. A reply in the same conversation continues the recording; debugging without a prompt is not recorded
- Each pause: class, method, line and thread, the call stack (up to 20 frames) and the variables of the top frame, read
  from the running JVM without running program code
- IntelliJ's launch: the debug launch, its Before launch build, other builds and indexing as steps with their times; a
  slow or failed launch says what IntelliJ was still doing
- The state of the agent: working, running a command, waiting for the program to stop, waiting for your permission,
  answered; and when its session ends (/clear, exit) or its turn fails
- Live view in the Agent Debug Recorder tool window, in an editor tab (Open in Editor) or in a window of its own (Open in
  Separate Window), in tabs (Timeline, Communication and call log, Runtime sequence, Prompt, Conclusion, Agent details)
  or on one page; it follows IntelliJ's light or dark theme
- Plain titles for IntelliJ's MCP tools ("Set breakpoint ConfirmationService.java:29"); failed calls marked FAILED with
  their error; the agent's messages shown as Markdown
- An HTML report of each investigation in the project's `debug-reports` folder, with a replay of every step; Recent
  reports in the tool window, Open Reports Folder, and Open report when a report is written
- Stop Recording (a red square in the tool window's title bar and in the live view) ends a recording at once; the agent
  keeps working
- Settings > Tools > Agent Debug Recorder: recording on or off for the project (on by default), the debugging skill, how
  long the agent waits for a slow launch, build before debugging
- Set Up Agent Recording (Claude Code): writes the recorder's hooks into the project's personal Claude Code settings
  after showing every change, keeps that file out of git, and adds a debugging skill that tells the agent how to wait
  for a slow launch. Remove Agent Recording Setup (Claude Code) takes them out again; Copy Agent Recording Hooks (Claude
  Code) copies them
- The hook receiver listens on 127.0.0.1 only and accepts only the private token from the setup; tool arguments whose
  names look secret are shown as `******`; capture files for diagnosis are off by default
- Releases on GitHub with updates: add the repository's `updatePlugins.xml` once and IntelliJ offers each release; a
  pre-release is built from every change merged into `main`. Installs in IntelliJ IDEA 2026.2 and later
- Apache License 2.0

### Known issues

- While recording is off, Open in Editor and Open in Separate Window show an empty page
- Turning recording back on while the agent's turn is still running can give a wrong pause count in the end window

[Unreleased]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.18...HEAD
[0.5.18]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.17...v0.5.18
[0.5.17]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.16...v0.5.17
[0.5.16]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.15...v0.5.16
[0.5.15]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.14...v0.5.15
[0.5.14]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.13...v0.5.14
[0.5.13]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.12...v0.5.13
[0.5.12]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.11...v0.5.12
[0.5.11]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.10...v0.5.11
[0.5.10]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.9...v0.5.10
[0.5.9]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.8...v0.5.9
[0.5.8]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.7...v0.5.8
[0.5.7]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.6...v0.5.7
[0.5.6]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.5...v0.5.6
[0.5.5]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.4...v0.5.5
[0.5.4]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.2...v0.5.4
[0.5.2]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.1...v0.5.2
[0.5.1]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.5.0...v0.5.1
[0.5.0]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.8...v0.5.0
[0.4.8]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.7...v0.4.8
[0.4.7]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.6...v0.4.7
[0.4.6]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.5...v0.4.6
[0.4.5]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.4...v0.4.5
[0.4.4]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.3...v0.4.4
[0.4.3]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.2...v0.4.3
[0.4.2]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.1...v0.4.2
[0.4.1]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/compare/v0.4.0...v0.4.1
[0.4.0]: https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/commits/v0.4.0
