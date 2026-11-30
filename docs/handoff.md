# Handoff (1 Dec 2026, drop 2)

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

- 1 Dec: v0.3 drop 1 built (BUILD SUCCESSFUL) and Set Up Claude Code checked by hand, steps 1–4 (hook received at
  02:14:25). Step 5 (Remove) is kept for the end of the next round, so the setup stays in place.
- 1 Dec: rerun of scenario 1 with the new setup; its report (`BatchDiscountApp-v2.html`) showed ten defects, all
  fixed in drop 2 (REC-26).
- 1 Dec: decisions D1–D11 recorded (Section 8 of the review document); one-click setup researched
  (`docs/research/agent-setup.md`) and decided: key in the personal settings file, working agreement changed, hooks
  only for IntelliJ's tools. Apache 2.0 licence added.
- 1 Dec: Test B capture analysed (`docs/research/claude-code-hook-payloads.md`): failure text is in `error`, durations
  in `duration_ms`, conclusion in `last_assistant_message`, two reply shapes, parallel calls; the 60 s cut-off is not
  ours.
- 30 Nov: Test B run: 30 hook events received and recorded, report written.
- 30 Nov: `report` copied from the Eclipse repository (commit `6b3aabd`); builds on both of Ayan's machines.
- 30 Nov: v0.1.0 committed to `main` (`b0b1688`).

## 5. In flight

**v0.3 drop 2 (`agent-debug-recorder-v0.3-4.zip`): the ten report defects of the 1 Dec rerun, and the recording
rules.**

| Defect (rerun report) | Fix |
|---|---|
| No conclusion; "Recording ended … 30 seconds" | The `Stop` hook's `last_assistant_message` is the conclusion (at most 4000 characters, cut text says how much), outcome Finished. If a debug session is still running, the end waits for it or for the quiet period |
| Eclipse statements ("After it finishes…", "the agent passes it") and Eclipse labels in the diagram | Mode `RECORDED` wording in `ActivityPage` and `activity-app.js` (`report/ORIGIN.md`) |
| Method `unknown` (`BatchPricingService.unknown:12`) | Named by the running JVM through the Java plugin's public debugger interface (`DebugSessionWatcher` extension point, `JvmPauseWatcher`); if not available, from the Java code (`FrameNamer`, `JavaFrameNamer`); otherwise the step says why. A "Method: …, from …" line on every pause; the debugger's frame text is kept as a technical line. Research: `docs/research/pause-method-name.md` |
| Thread `"main"@1 in group "main": RUNNING` | Shown as `main` |
| Variables cut at 300 characters | A JSON result is shown one field per line; multi-line fields kept (up to 3000 characters) |
| "Breakpoint changed" twice | The same change in a row is one step |
| Failed call without error text | "Error: …" from `error`; "Interrupted by the user." from `is_interrupt` |
| Wrong kinds (run configurations as LAUNCH) | Tool catalogue in `Steps.kind(tool, input)` |
| Steps in the order results came back | Running from `PreToolUse`, completed by the result |
| Effort not shown | From `effort.level`, shown with the request |

Recording rules (Section 8 provisional values): quiet period 5 minutes; a call with no reply for 5 minutes is closed as
"outcome unknown"; a conversation with no debugging writes no report (unless started by you); raw capture off by
default (registry key `agent.debug.recorder.capture.hooks`; Help > Find Action > Registry). The values are in
`RecordingLimits`. After **Finish Recording**, the rest of the agent's turn (same `prompt_id`) is ignored, not
turned into a new report; a new prompt or Start records again. Closing the project no longer waits to write a report
(decision D11, best effort).

To check:

1. `regressionTest`. Expected: all green. New tests: R-01 to R-09 (`RecorderServiceTest`, including a replay of the
   sanitized 1 Dec capture in `src/test/resources/fixtures`), U-20 to U-28, BR-03.
2. `runIde`, then scenario 1's prompt in the sandbox terminal. In the report: the agent's conclusion, Finished, pause
   at `BatchPricingService.price:12` with the line "Method: price, from the running program (JVM)", thread `main`, the failed WAIT_FOR_PAUSE
   with its error, steps in call order, Effort shown, no "Eclipse" anywhere.
3. Then step 5 of the setup check (Remove Claude Code Setup), and the rest of v0.3: receiver hardening (D10), editor-tab
   live view and status strip (REC-22, REC-17), the UI test suite, Playwright limited to Chromium.

### On another machine

- JDK 25 on `JAVA_HOME`. Clone this repository and `agentic-debugging-demo-applications`.
- `runIde` (`docs/local-commands.md` 1). The first run downloads Gradle and IntelliJ IDEA; the first browser test run
  downloads Chromium.
- The sandbox, its MCP setup and the receiver's port and token are per machine: run Set Up Claude Code there.

## 6. Not checked by the assistant

The assistant did not build or run anything (Ayan runs builds). Not yet confirmed for v0.3 drop 2: compilation; that
the Java plugin's optional descriptor loads in the light test project (R-01 depends on it); `Registry.is` with the
declared key; that `ReadAction.nonBlocking(...).executeSynchronously()` is allowed on the recorder's pooled thread;
the BR-03 text check against the full report page; `JvmPauseWatcher` on a real session (compiles against `com.sun.jdi`, which the Java plugin provides; which of the two pause events arrives first).
