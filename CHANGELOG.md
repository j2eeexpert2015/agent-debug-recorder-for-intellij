<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Agent Debug Recorder Changelog

## [Unreleased]
### Added
- Initial scaffold created from [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template)
- Recording of debug sessions, pauses (class, method, line, thread) and breakpoint changes, by listening only
- Live view in the Agent Debug Recorder tool window (the Eclipse Agentic Debugger's page, layout C4)
- HTML report in the project's `debug-reports` folder when a recording ends
- Claude Code tool calls through HTTP hooks (Copy Claude Code Hook Configuration); raw events kept in `debug-reports/capture`
- Start Recording, Finish Recording and Open Reports Folder actions

- Set Up Claude Code and Remove Claude Code Setup: the recorder's hooks are written into the project's `.claude/settings.local.json` after a preview, merged with what is there, kept out of git through `.git/info/exclude`, and taken out again on request
- Automated tests from the start: `fastTest`, `test` (JUnit 5 and the IntelliJ test framework), browser tests of the live view and report in Chromium (`:report:browserTest`), `regressionTest`
- Apache License 2.0
- The agent's final message (Claude Code `Stop` hook) is the investigation's conclusion; the outcome is Finished
- Pauses are named by the method the running program (JVM) reports, through the Java plugin's public debugger interface; if that is not available, from the Java code; otherwise the step says why the method was not found. Each pause says where its method name came from
- Effort level reported by the agent is shown with the request
- Tool calls show as running from the moment the agent calls them; a call with no reply for 5 minutes is closed as "outcome unknown"
- A failed or interrupted tool call shows the error the agent's client reported

### Changed
- The report module (events, live view page, HTML report writer) is now part of this project, copied from the Eclipse Agentic Debugger; the build no longer needs that project
- Claude Code hooks are sent only for IntelliJ IDEA's own MCP tools (`^mcp__idea__.*`), no longer for every MCP server
- The hook receiver binds to `127.0.0.1` explicitly, matching the address in the hook settings
- Plain titles and correct kinds for IntelliJ's MCP tools ("Start debugging BatchDiscountApp", "Wait for the program to pause"; reading settings or files is no longer a launch)
- A tool result that is a JSON object is shown one field per line; the variables of a pause are no longer cut at 300 characters
- The thread of a pause is shown by name (`main`), without the JVM state `RUNNING`
- A recording ends after 5 quiet minutes (was 30 seconds after the last session, 10 minutes without one)
- A conversation in which nothing was debugged writes no report; the live view says so
- Raw hook capture files are off by default (registry key `agent.debug.recorder.capture.hooks`)
- Report and live view of a recorded investigation no longer use the Eclipse plugin's wording

### Fixed
- Hook events from a folder that isn't open in the IDE are no longer recorded in the only open project
- Steps are in the order the agent made the calls (they were in the order the results came back)
- The same breakpoint change reported twice by IntelliJ is one step
- Deprecated `ReadAction.compute` replaced by a non-blocking read action
