# Handoff (1 Dec 2026, 02:30)

Read `docs/working-agreement.md` first, then this file, then `docs/local-commands.md`, `docs/testing.md` and
`STATUS.md`. Decisions and the v0.3 plan: `docs/architecture-review-dialogue.md` (Section 8 decision log, Section 10
plan). The development plan is the project doc `claude/intellij-plugin-development-plan.md` (version 3).

## 1. What this is

Agent Debug Recorder (plugin ID `org.learningfromexperience.agentdebugrecorder`) records what happens when an agent
debugs with IntelliJ IDEA's own debugger and agentic debugging tools, and shows it as the Eclipse Agentic Debugger's
live view and HTML report. It only watches. Sister project: `j2eeexpert2015/agentic-debugger-for-eclipse`. Its
`report` module is **copied into this repository** as the Gradle subproject `report` (`report/ORIGIN.md`). The Eclipse
project is never changed from here. Licence: Apache 2.0 (`LICENSE`, decision D6).

## 2. Environment

| What | Value |
|---|---|
| Repository | `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`, GitHub `j2eeexpert2015/agent-debug-recorder-for-intellij` (public, from the JetBrains template) |
| Branch | `work/self-contained-report` (v0.2 plus the review documents and v0.3 drop 1); `main` is v0.1.0 |
| Build | Gradle (wrapper), IntelliJ Platform Gradle Plugin 2.20.1, target `intellijIdea("2026.2.5")`, since-build 262. Two projects: the plugin (root) and `report` (plain Java library, release 21, JUnit 5) |
| Code | Java only, in `src/main/java`. Exception planned: IDE UI tests in Kotlin (`src/testUi`, decision D8) |
| Java | 25 for 2026.2 targets, chosen by the Gradle plugin's toolchain; JDK 25 on Ayan's machine |
| Tests | `docs/testing.md`: `fastTest`, `test`, `:report:test`, `:report:browserTest` (Playwright, Chromium), `regressionTest` |
| Version | `0.1.0` (`gradle.properties`) |

## 3. How it works

- `debugger/DebugSessionTracker` and `debugger/BreakpointTracker`: project listeners declared in `plugin.xml`. They read
  the debugger only (session start and stop, paused position, top frame text, thread, breakpoint changes).
- `hooks/HookServer`: one per IDE, bound to `127.0.0.1` (explicitly, since v0.3). Port and token are kept in
  `agentDebugRecorder.xml` (not roaming). It answers 204 at once, then gives the payload to the recorder of the project
  whose folder contains the payload's `cwd`. A payload from a folder that isn't open is dropped (D2). If the saved port
  is taken at start, it uses another and the startup activity offers to update the Claude Code setup.
- `setup/*` (new in v0.3): **Set Up Claude Code** writes the recorder's hooks into `<project>/.claude/settings.local.json`
  after a preview; **Remove Claude Code Setup** takes only ours out. Decisions and design:
  `docs/research/agent-setup.md`. Pure parts (`StrictJson`, `ClaudeHookSettings`, `SettingsFile`, `GitExclude`) are
  unit-tested; `ClaudeSetupFlow` runs file work in background tasks and the dialog on the UI thread.
- `hooks/HookConfig`: the wanted hook entries, five events, tool hooks only for IntelliJ's MCP server
  (`^mcp__idea__.*` by default). Copy Claude Code Hook Configuration (manual fallback) uses the same entries.
- `recording/RecorderService`: one per project. It turns everything into the shared report events on one background
  thread: the `ActivityStore` for the live view and the `HtmlReportWriter` for the report get the same events.
  Recording starts with a debug session, an agent event or Start Recording, and ends with Finish Recording or after
  30 s without a session or event (to change in v0.3: decision D1). Raw hook payloads go to
  `debug-reports/capture/claude-hooks-<date>.jsonl` (to be off by default in v0.3: D3).
- `ui/ActivityPanel`: JCEF page from `ActivityApp.shell`, updated with `ActivityApp.update` when the store changes.
- Format rules taken from the report module: a pause is a `STOP` step "Paused at Class.method:line" with `Thread:` and
  `Frames:` lines; a session start is a `LAUNCH` step ending in ": name" (the report title and file name come from it).

### Choices that differ from the plan, and why

- **Hook receiver:** a small loopback socket instead of IntelliJ's built-in web server. Whether the built-in server's
  request handlers accept a POST from Claude Code without an authorization prompt couldn't be confirmed. If
  `RuntimeCheckTest` shows that the IDE's runtime has `jdk.httpserver`, the hand-written parser is replaced by the
  JDK's HTTP server in v0.3 (D10).
- **Strict JSON of our own** (`setup/StrictJson`) for editing settings files: the report module's reader is lenient and
  turns numbers into `double`, which would change a user's file. No new library.
- **Version 0.1.0** instead of 1.0.0, while it is a first preview.

## 4. Done

- 1 Dec: decisions D1–D11 recorded (Section 8 of the review document); one-click setup researched
  (`docs/research/agent-setup.md`) and decided: key in the personal settings file, working agreement changed, hooks
  only for IntelliJ's tools. Apache 2.0 licence added.
- 1 Dec: Test B capture analysed (`docs/research/claude-code-hook-payloads.md`): failure text is in `error`, durations
  in `duration_ms`, conclusion in `last_assistant_message`, two reply shapes, parallel calls; the 60 s cut-off is not
  ours.
- 30 Nov: Test B run: 30 hook events received and recorded, report written. Claude's launch and build calls were cut
  at about 60 s while the fresh sandbox was building.
- 30 Nov: `report` copied from the Eclipse repository (commit `6b3aabd`); builds on both of Ayan's machines.
- 30 Nov: v0.1.0 committed to `main` (`b0b1688`).

## 5. In flight

**v0.3 drop 1 (`agent-debug-recorder-v0.3-1.zip`): one-click Claude Code setup plus the test setup.** To check:

1. `regressionTest` (`docs/local-commands.md` 3). Expected: all green, except possibly `RuntimeCheckTest`, which is a
   check, not a defect: it fails only if the IDE's runtime lacks `jdk.httpserver`, which decides D10. Send the test
   report folders if anything is red.
2. Manual check of Set Up Claude Code (`runIde`, then in the sandbox, with `agentic-debugging-demo-applications`
   open):
   1. Tools > Agent Debug Recorder > **Set Up Claude Code…**. The dialog shows the project folder, the settings file,
      server name `idea`, the git line, "Listening on 127.0.0.1:<port>", "Now: Set up, but out of date" (because of
      the pasted entries from Test B) and the change list. Press **Set Up**.
   2. Open `.claude/settings.local.json`: five recorder groups, tool groups with `^mcp__idea__.*`, the old `mcp__.*`
      groups gone, everything else unchanged. `.git/info/exclude` has the new line.
   3. Run Set Up again: "Now: Set up", and pressing Set Up says nothing changed.
   4. In the sandbox terminal, start `claude`, check `/hooks`, then give scenario 1's prompt. Tool calls appear in the
      live view; Set Up's dialog now shows "Last hook from Claude Code: Received at …".
   5. **Remove Claude Code Setup…**: only our groups go; the file's other content stays.
3. Then the rest of v0.3 (Section 10.9 of the review document): hook parsing fixes from the capture, recording rules
   (D1, 5-minute quiet period), debugger details, receiver hardening, report labels, editor-tab live view, the UI test
   suite.

### On another machine

- JDK 25 on `JAVA_HOME`. Clone this repository and `agentic-debugging-demo-applications`.
- `runIde` (`docs/local-commands.md` 1). The first run downloads Gradle and IntelliJ IDEA; the first browser test run
  downloads Chromium.
- The sandbox, its MCP setup and the receiver's port and token are per machine: run Set Up Claude Code there.

## 6. Not checked by the assistant

The assistant did not build or run anything (Ayan runs builds). Not yet confirmed for v0.3 drop 1: compilation; the
new Gradle tasks (`fastTest`, `browserTest`, `regressionTest`) and the JUnit Vintage engine with the IntelliJ test
framework; Playwright on Ayan's Windows machine; the dialog layout; that the installed Claude Code applies the written
hooks to a running session; the platform API calls (`LocalFileSystem.refreshIoFiles`, `findFileByNioFile`,
`NotificationAction.createSimpleExpiring`, `FormBuilder`) against 2026.2.5.
