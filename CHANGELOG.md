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

### Changed
- The report module (events, live view page, HTML report writer) is now part of this project, copied from the Eclipse Agentic Debugger; the build no longer needs that project
- Claude Code hooks are sent only for IntelliJ IDEA's own MCP tools (`^mcp__idea__.*`), no longer for every MCP server
- The hook receiver binds to `127.0.0.1` explicitly, matching the address in the hook settings

### Fixed
- Hook events from a folder that isn't open in the IDE are no longer recorded in the only open project
