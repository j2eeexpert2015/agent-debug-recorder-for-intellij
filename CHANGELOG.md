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

### Changed
- The report module (events, live view page, HTML report writer) is now part of this project, copied from the Eclipse Agentic Debugger; the build no longer needs that project
