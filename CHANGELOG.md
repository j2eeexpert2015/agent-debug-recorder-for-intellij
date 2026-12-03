<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Agent Debug Recorder Changelog

## [Unreleased]
### Added
- Initial scaffold created from [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template)
- Recording of debug sessions, pauses (class, method, line, thread) and breakpoint changes, by listening only
- Live view in the Agent Debug Recorder tool window (the Eclipse Agentic Debugger's page, layout C4)
- HTML report in the project's `debug-reports` folder when a recording ends
- Claude Code tool calls through HTTP hooks (Copy Agent Recording Hooks (Claude Code)); raw events kept in `debug-reports/capture`
- Open Reports Folder action (Start Recording and Finish Recording were removed in v0.3-25: Claude's prompt starts a
  recording and its answers write the report)
- The conversation with Claude in the Timeline: your messages in blue, Claude's in red; the newest glows in the live view
- Mark as Finished (tool window title bar) ends the open investigation; its report gets a last step "Investigation
  ended (from recorder - Mark as Finished)" and is written once more
- Claude Code's SessionEnd (/clear, /resume, logout, exit) ends the investigation of its conversation: "Investigation
  ended (SessionEnd - clear)", the reason as Claude Code sent it

- Set Up Agent Recording (Claude Code) and Remove Agent Recording Setup (Claude Code): the recorder's hooks are written into the project's `.claude/settings.local.json` after a preview, merged with what is there, kept out of git through `.git/info/exclude`, and taken out again on request
- Automated tests from the start: `fastTest`, `test` (JUnit 5 and the IntelliJ test framework), browser tests of the live view and report in Chromium (`:report:browserTest`), `regressionTest`
- Apache License 2.0
- Pauses show the call stack (up to 20 frames) and the variables of the top frame (`this` and locals, objects one level deep), read from the running JVM without running program code
- The recording shows when the agent's session ends (/clear, exit), its turn fails (API error) or it waits for your permission or input; the live view says "No agent activity" instead of "Agent working" when nothing arrives
- Tabs, like IntelliJ's Profiler: Communication, Timeline, Call log, Runtime sequence, Conclusion, Prompt, Agent details; a One page / Tabs switch keeps the one-page view
- The tool window at the bottom shows the recording in tabs and opens by itself when a recording starts
- Open in Separate Window: the live view in a window of its own
- The report and live view follow IntelliJ's light or dark theme
- Breakpoints at start lists every breakpoint by kind (line, exception, ...), disabled ones marked
- "Recent reports" in the tool window: the newest reports, opened in the browser by a click
- Registry key `agent.debug.recorder.receiver.enabled` turns the Claude Code hook receiver off (restart needed)
- Plain titles for reading variables, the call stack, threads and values by path, run to line and set variable
- A debug session that starts while the agent's launch call is still waiting, or after it failed, says so
- README section "Security and privacy"
- The agent's final message (Claude Code `Stop` hook) is the investigation's conclusion; the outcome is Finished
- Pauses are named by the method the running program (JVM) reports, through the Java plugin's public debugger interface; if that is not available, from the Java code; otherwise the step says why the method was not found. Each pause says where its method name came from
- Effort level reported by the agent is shown with the request
- Tool calls show as running from the moment the agent calls them; a call with no reply for 5 minutes is closed as "outcome unknown"
- A failed or interrupted tool call shows the error the agent's client reported

### Changed (v0.3-38)
- Mark as Finished is now End Investigation, with a stop-square icon and an "End investigation" button in the live view
- The agent's messages in the Timeline and the completion window's summary are shown as Markdown
- The separate window is a normal window: minimize, maximize, a taskbar button; it opens maximized the first time
- Open report in the live view and the completion window, as soon as the report is written

### Changed (v0.4.0, README)
- README rewritten in the Eclipse plugin's layout: logo and tagline, requirements, how it works, install with updates
  or from a zip, use with Claude Code, what you get, turning recording off, privacy, updating, troubleshooting,
  uninstall, documentation. Stale parts removed (Start / Finish Recording, "preview 0.1.0", recording without a prompt)
- Logo and tagline (Ayan, 3 Dec, option C): the Eclipse plugin's Runtime Trace mark ending in a round record dot,
  "See what your AI agent did in the debugger." (`docs/images/logo-light.svg`, `logo-dark.svg`); `NOTICE` added

### Added (v0.4.0, REC-101)
- Releases with updates: a release made by hand from `main` (GitHub Actions > Build > Run workflow > release) is marked
  Latest and carries `updatePlugins.xml`; IntelliJ offers each release as an update after you add
  `https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest/download/updatePlugins.xml` as a
  plugin repository (README, Installation). Version 0.4.0

### Added (v0.3-40)
- End Investigation is now **Stop Recording**: a red stop square in the tool window's title bar and the same red
  "■ Stop Recording" button in the live view; the last step reads "Recording stopped (from recorder - Stop Recording)"
- "Record agent debugging in this project" (Settings): recording off for the whole project; the agent still debugs and
  Claude Code sees no difference; the tool window icon is gray. On by default
- README: "Turning recording off" (Stop Recording, project setting, Remove Setup, plugin Disable)
- After the agent's answer, IntelliJ's live view says "Reply in its terminal, or click Stop Recording to end the
  recording." (was "... or end the investigation.")

### Changed (v0.3-39a)
- Each tab keeps its place while the page is open; live with Follow on, Timeline comes back at the newest row
- A breakpoint removed by its ID says which one; every IntelliJ MCP tool has a plain title (e.g. "Find files ...")

### Added (v0.3-39)
- IntelliJ's router mode: debugger calls made through `execute_tool` are recorded as the tool they run, with the same
  titles, kinds and launch handling, and the call log says they came through `execute_tool`
- The debugging skill tells the agent how to call the tools in router mode

### Changed (v0.3-38e)
- The conclusion and messages are kept up to 20 000 characters (was 4000); a longer text is cut at the end of a line, never inside a code block

### Added (v0.3-38d)
- In Tabs on Timeline the page follows new rows while you are at the bottom (Follow on)

### Added (v0.3-38)
- `gradlew runIde263`: a second sandbox on IntelliJ IDEA 2026.3

### Fixed (v0.3-38)
- The live Conclusion showed only the first line of the agent's answer

### Changed (v0.3-37)
- The tool window button shows whether this project is recording: IntelliJ's green "running" badge on the red-dot icon
  while recording (the red dot stays when not recording, so the button is easy to find)
- A long message in the Timeline folds at 8 lines with "show all"; it no longer shows part of a 9th line

### Changed (v0.3-36)
- Our own icon, a recording card with a red record dot, on the tool window and the live view's editor tab (it was
  IntelliJ's Debug icon)
- After the agent's answer the live view says AGENT (CLAUDE) ANSWERED, like the report (it said YOUR TURN)
- The live view and report always open in Tabs on Timeline; nothing is remembered between investigations

### Fixed (v0.3-36)
- A long answer or prompt was cut at 300 characters in the Timeline and the live view's Conclusion
- Set Up said "new settings" for a skill written by an older version; the dialog's intro line had no space under it

### Changed (v0.3-35)
- The setup actions say what they set up: Set Up Agent Recording (Claude Code), Remove Agent Recording Setup (Claude
  Code), Copy Agent Recording Hooks (Claude Code). The dialog says that Claude Code itself is not changed

### Fixed (v0.3-35)
- The out-of-date setup notice and dialog gave a wrong reason; the minutes hint ran past the dialog's edge

### Changed (v0.3-34)
- The agent is named "agent (Claude)" everywhere in the recording, report and live view, never "Claude" alone, so
  another agent will read "agent (its name)": "Agent (Claude): <answer>", AGENT (CLAUDE) ANSWERED, "When the agent
  (Claude) answered: ...". Older reports still show correctly

### Added (v0.3-33)
- Claude's shell commands (Bash) are recorded: "Shell: <command>" steps with result or exit code, SHELL in the live view.
  Run Set Up Agent Recording (Claude Code) once more to update the hooks
- The live view shows Claude's latest answer as the Conclusion while the investigation is open
- Busy boxes in the diagram glow along their whole border

### Fixed (v0.3-33)
- Durations such as "3 min 60 s"; the tab row scrolled sideways in a narrow window; long hints ran past the settings
  page and the Set Up dialog

### Added (v0.3-32)
- Set Up Agent Recording (Claude Code) writes a debugging skill into the project: how Claude waits for a slow debug launch (check the
  status for up to 3 minutes, never launch twice); Settings > Tools > Agent Debug Recorder for the minutes and build first

### Fixed (v0.3-32)
- A pasted prompt no longer shows Claude Code's `<pasted_content>` markers

### Added (v0.3-31)
- IntelliJ's launch pipeline in the live view and the report: the launch, its Before launch build, other builds and
  indexing as steps with measured times; a status block while a debug session is being started; a failed launch call
  says the timeout it asked for, how long it took and what IntelliJ was still doing

### Changed
- GitHub builds and tests every push on Windows; a merge into `main` publishes a pre-release with the plugin zip on
  the Releases page. The plugin installs in IntelliJ IDEA 2026.2 and later (no upper limit). Version 0.3.0
- The live view and reports use IntelliJ's backgrounds (New UI: #1E1F22 dark, white light) and fonts (Inter,
  JetBrains Mono, embedded in the page)
- A report written at Claude's answer is shown as CLAUDE ANSWERED until the investigation ends (SessionEnd or Mark as
  Finished); a prompt from another conversation no longer ends the last one, it only starts a new one; YOUR TURN and the newest message stop blinking once something newer happens or after
  2 minutes
- A debug session that starts late says so under its step in the Timeline: "223 s after Claude's launch call for it
  timed out"; the launch status reads "Starting the debug session: <run configuration>"
- The page's tabs are now Eclipse's (Timeline, Communication and call log, Runtime sequence, Prompt, Conclusion, Agent
  details), built into the page; a recording opens in Tabs
- A recording starts with your prompt and its report is written at each answer of Claude, with the program's status;
  it never waits for IntelliJ's debug session to end. Debugging without a prompt is not recorded
- The live view opens in an editor tab (Open Full View; by itself when an investigation starts): double-click the tab to maximize, drag it out to its own window. The tool window is now a compact status strip
- The page is laid out for IDE sizes, from a split tab to a maximized window; the conclusion comes first; tables and code blocks in the agent's conclusion are shown as such
- Failed tool calls are shown as FAILED; a launch that failed is no longer shown as a started program
- The report module (events, live view page, HTML report writer) is now part of this project, copied from the Eclipse Agentic Debugger; the build no longer needs that project
- Claude Code hooks are sent only for IntelliJ IDEA's own MCP tools (`^mcp__idea__.*`), no longer for every MCP server
- The hook receiver binds to `127.0.0.1` explicitly, matching the address in the hook settings
- Open Full View is now Open in Editor; the editor tab no longer opens by itself (registry key `agent.debug.recorder.open.on.start`)
- New page layout, as in the Eclipse plugin: the Timeline holds the tool calls by step, the Conclusion is at the top right, every section folds, no inner scroll bars, two columns from 760 px
- The conclusion shows the agent's reply of every turn in order, each under what it answered
- Claude Code's background-task messages are shown as such, not as your follow-up prompts
- The call stack of a pause lists the program's own frames and counts the JDK and framework frames in between
- Proxy and other generated class names keep their `$`; times, dates, durations and UUIDs are shown as values
- BigDecimal, BigInteger, boxed numbers and enums in a pause are shown as their values (`0.05`, `175.00`)
- A breakpoint call that moves a breakpoint is titled "Relocated line breakpoint to …", as IntelliJ says
- The live view's breakpoint count includes the breakpoints the agent set (it showed 0 in v0.3-9)
- The hook receiver runs on the JDK's built-in HTTP server (decision D10) instead of the hand-written one
- Hook capture files leave out the transcript and scratchpad paths, background tasks and session crons, and write the home folder as `~`
- Breakpoint changes made by the agent's set/remove call are shown inside that call, not as extra steps
- Finding the Java debugger of a new session is retried for up to 10 seconds and logged
- The browser tests download only Chromium
- Plain titles and correct kinds for IntelliJ's MCP tools ("Start debugging BatchDiscountApp", "Wait for the program to pause"; reading settings or files is no longer a launch)
- A tool result that is a JSON object is shown one field per line; the variables of a pause are no longer cut at 300 characters
- The thread of a pause is shown by name (`main`), without the JVM state `RUNNING`
- A recording ends after 5 quiet minutes (was 30 seconds after the last session, 10 minutes without one)
- A conversation in which nothing was debugged writes no report; the live view says so
- Raw hook capture files are off by default (registry key `agent.debug.recorder.capture.hooks`)
- Report and live view of a recorded investigation no longer use the Eclipse plugin's wording

### Fixed
- The first variable of every pause was missing from the variable table
- A long wait (an hour or more) in the call log reads in hours and no longer pushes the live view sideways
- Hook events from a folder that isn't open in the IDE are no longer recorded in the only open project
- Steps are in the order the agent made the calls (they were in the order the results came back)
- The same breakpoint change reported twice by IntelliJ is one step
- Deprecated `ReadAction.compute` replaced by a non-blocking read action
