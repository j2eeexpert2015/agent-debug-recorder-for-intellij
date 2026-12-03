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
- `setup/*` (new in v0.3): **Set Up Agent Recording (Claude Code)** writes the recorder's hooks into `<project>/.claude/settings.local.json`
  after a preview; **Remove Agent Recording Setup (Claude Code)** takes only ours out. Decisions and design:
  `docs/research/agent-setup.md`. Pure parts (`StrictJson`, `ClaudeHookSettings`, `SettingsFile`, `GitExclude`) are
  unit-tested; `ClaudeSetupFlow` runs file work in background tasks and the dialog on the UI thread.
- `hooks/HookConfig`: the wanted hook entries, five events, tool hooks only for IntelliJ's MCP server
  (`^(mcp__idea__.*|Bash)$` by default since v0.3-33: IntelliJ's MCP tools and Claude's shell commands). Copy Agent Recording Hooks (Claude Code) (manual fallback) uses the same entries.
- `recording/RecorderService`: one per project. It turns everything into the shared report events on one background
  thread: the `ActivityStore` for the live view and the `HtmlReportWriter` for the report get the same events.
  Recording starts with your prompt to Claude Code and writes the report at each answer of Claude, with the program's
  status; a reply in the same Claude conversation continues it, SessionEnd or Stop Recording (End Investigation until v0.3-40, Mark as Finished until v0.3-37) ends it (v0.3-28, REC-62). Raw hook payloads go to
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

- 2 Dec: v0.3-32, the debugging skill (REC-66): `setup/DebugSkill` (template `resources/claude/intellij-debugging/SKILL.md`),
  written by Set Up Agent Recording (Claude Code), removed by Remove; settings page `settings/RecorderSettingsConfigurable`
  (Tools > Agent Debug Recorder), values in `ClaudeSetupState`. Paste markers out of prompts (REC-67).

- 2 Dec: v0.3-31, IntelliJ's launch pipeline visible (REC-65): `recording/LaunchActivityTracker` (plain Java) and the
  `launch` listeners (ExecutionListener, ProjectTaskListener, DumbModeListener in plugin.xml). Passive. Research and the
  two timeouts: docs/research/launch-timeout.md.

- 2 Dec: CI/CD (REC-64): `.github/workflows/build.yml` tests on Windows and builds the zip for every push to `main` or
  `work/**`, and creates a pre-release on `main`; `release.yml` removed. Commands: docs/local-commands.md, 5 and 6.

- 1 Dec: v0.3 drop 1 built (BUILD SUCCESSFUL) and Set Up Agent Recording (Claude Code) checked by hand, steps 1–4 (hook received at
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

**v0.4.0: releases with updates (REC-101, Ayan 3 Dec 17:16).** `build.yml` has a "release" input (main only, no
version suffix, marked Latest, zip plus `updatePlugins.xml`); `.github/scripts/update_plugins_xml.py` writes the file on
every build. Steps in docs/releasing.md. To check: CI on the work branch prints the file; after the first release, add
the repository URL in a clean IntelliJ and install from the Marketplace tab; then a second release (0.4.1) must be
offered as an update.

**v0.3-40f: ready for release (Ayan, 3 Dec 16:50).** Stop Recording, recording on/off per project and the Settings
sections were checked by hand on 3 Dec (videos 16:21-16:45). Known issues left for later: REC-99 (empty page from Open
in Editor while recording is off; fix written as v0.3-40g, not taken) and REC-100 (wrong pause count in the end window
after turning recording on during Claude's turn). Next: REC-101, a proper GitHub release (A) and `updatePlugins.xml` (B).

**v0.3-16: the agent's lifecycle** (docs/research/agent-lifecycle.md). New hooks SessionEnd, StopFailure, Notification;
`AgentLifecycle` (reducer), `RecorderService.agentLifecycle()`/`finishAfterAgent()`, status line in activity-app.js,
startup offers to update old setups. To check: Set Up Agent Recording (Claude Code) again (or accept the update), restart Claude, run
the BatchDiscountApp prompt, then `/clear` while the program is still paused: the live view shows SESSION ENDED and the
recording ends when the program ends. Esc: not detected (no mod, Ayan 17:00).

**v0.3-15: two fixes to the tabs (`agent-view.js`).** (1) The message arrow in the Communication tab stopped short
(Ayan's screenshot, 16:34): the page keeps a drawn arrow while the message is the same, so after the diagram moved or
changed size (tab switch, tool window resized) it pointed at the old place. Now the arrow is dropped and drawn again
whenever the diagram is not where it was; this also fixes the same case in the one-page view. (2) Found while testing
(1) with a real report from `ActivityApp`: in a saved report the page drew before the tab script ran, so the report
showed no tabs. The tab script now draws once when it loads. Test BR-07.

**v0.3-14 (`agent-debug-recorder-v0.3-14.zip`): tabs like the Profiler, the view at the bottom, Open in Editor / Separate Window.**
- Tabs: since v0.3-26 the Eclipse page's own (in `activity-app.js`, REC-58); `agent-view.js/.css` removed. Default Tabs in IntelliJ; One page / Tabs switch.
- Look: since v0.3-29 IntelliJ's backgrounds and fonts (REC-63) in `activity-intellij.css`, loaded after the shared
  `activity-app.css` (keep IntelliJ-only styling there, so pages from Eclipse can be taken over unchanged). Inter and
  JetBrains Mono are embedded from `activity/fonts/` by `ActivityApp.fonts()`.
- Tool window: `ToolWindowView` (strip + `ActivityPanel` once there is a recording); `LiveView.openOnStart` shows it.
- `OpenInEditorAction` (replaces `OpenFullViewAction`, deleted by the command), `OpenInSeparateWindowAction`,
  `LiveViewWindow` (non-modal DialogWrapper). Research: docs/research/live-view-window.md.
- Checked by the assistant in Chrome: each tab with three recorded runs at 1300x280, 855x520, 1023x418, 1600x900,
  510x418; no script error, nothing cut off.
- Still parked: the page fixes not covered by the Eclipse layout (list in the chat of 1 Dec 15:32), SessionEnd and Esc.

**v0.3-13 (`agent-debug-recorder-v0.3-13.zip`): the Eclipse layout of 1 Dec and the conclusion headings.**
- Page synced to Eclipse `e3d030d` (branch `work/layout-change`, with #5); IntelliJ changes kept; see report/ORIGIN.md.
  Checked by the assistant in Chrome with four recorded runs at 510, 700, 855, 1023, 1363 and 1918 px: no script
  error, nothing cut off, no sideways scrolling (one rule added for 510 px).
- Theme: report written in IntelliJ's look, live view follows a theme change (REC-46).
- Conclusion headings (REC-47).
- The parked page fixes (saved outside the repo) are checked one by one against the new layout next.

**v0.3-11 (`agent-debug-recorder-v0.3-11.zip`), from the 1 Dec 13:41 run (DebuggingDemoApplication-v2, order
confirmation).** v0.3-10 confirmed there: every breakpoint at start, merged breakpoint lines, late launch, JVM
variables in Spring Boot.
- Conclusion keeps every turn's reply (REC-41); background-task message is not a prompt (REC-42).
- Call stack folds JDK and framework frames (REC-43); `$` kept in generated names, java.time and UUID values
  (REC-44).
- To check: `regressionTest` (new J-03, U-34–U-36, R-13); the order scenario again, then "stop the debug session" as
  a follow-up: the conclusion must still start with the analysis.

**v0.3-10 (`agent-debug-recorder-v0.3-10.zip`), from the 1 Dec 10:49 run of v0.3-9.** That run confirmed the JVM
route (method, frames, variables), the merge of breakpoint changes into the agent's call, the late-launch line and
Remove Agent Recording Setup (Claude Code) (file left as `{}`).
- Plain values for BigDecimal, BigInteger, boxed primitives and enums (`KnownValues`, REC-36).
- "Relocated line breakpoint to …" for a moved breakpoint (REC-37).
- Every breakpoint at start, by kind, disabled marked (REC-38): IntelliJ's own exception breakpoints now show.
- Live view count of breakpoints fixed for the merged changes (REC-39); one function in `activity-app.js`, on top of
  the drop 3 page (the parked page fixes are not in it).
- To check: `regressionTest` (new J-01, J-02, U-32, U-33, R-12, BR-05); scenario 1 again: `rate` 0.05,
  `merchandiseTotal=175.00`, "Breakpoints at start" listing the exception breakpoints, Preparation counting the
  agent's breakpoints.

**v0.3 combined drop (`agent-debug-recorder-v0.3-9.zip`): the remaining v0.3 features in one drop.**

- Receiver on the JDK `HttpServer` (D10; `HookRequest` removed), off switch `agent.debug.recorder.receiver.enabled`
  (restart). Capture files redacted (`CaptureRedaction`). README "Security and privacy" (REC-19 done).
- Pauses: call stack (20 frames) and top-frame variables from the JVM (REC-7); Java debugger found with retries for
  10 s, logged in `idea.log` as "Agent Debug Recorder" (REC-35).
- Steps: titles for six more tools (REC-33); the agent's set/remove breakpoint call holds IntelliJ's added/changed
  lines; late launch labelled (REC-32).
- Tool window strip: Recent reports (REC-31). Browser tests: Chromium only (REC-34).
- Not in this drop: the parked live-view page fixes (`activity-app.js`/`.css`, BR-04 sizes 700 and 855), REC-30, and
  the Kotlin UI tests (Starter + Driver), which get their own drop.
- To check: `regressionTest` (new: H-01, H-02, C-01–C-03, UI-02, UI-03, U-30, U-31, R-10, R-11); `runIde` and scenario
  1: pause with "Frames: … < …" and the variables table; set-breakpoint step with "Seen in the IntelliJ debugger:";
  Recent reports in the strip; then `findstr "Agent Debug Recorder"` on the sandbox `idea.log`.

**v0.3 drop 3 (`agent-debug-recorder-v0.3-7.zip`): live view in an editor tab, page layout for IDE sizes.**

- Open in Editor (was Open Full View; Tools > Agent Debug Recorder, and the tool window's title bar) opens the live view as an editor tab;
  it also opens by itself when an investigation starts, without taking the keyboard focus (registry key
  `agent.debug.recorder.open.on.start`). Double-click the tab to maximize; drag it out for its own window.
- The tool window is a status strip: Not recording / Recording · title, where the program is paused, Open full view.
- The page: conclusion first (top of the right column), nothing cut off from 510×418 to 1918×968, Markdown tables and
  code blocks in the conclusion, failed calls FAILED, a failed launch not shown as a running program. Checked with
  `docs/tools/ide-view-simulator.html` and BR-04.
- Still open from the 1 Dec runs: JVM method route (needs the `idea.log` lines), plain titles for six more tools,
  variables read while paused shown in the pause, Set/added/changed merged, late launch labelled.

**v0.3 drop 2 (`agent-debug-recorder-v0.3-4.zip`): the ten report defects of the 1 Dec rerun, and the recording
rules.**

| Defect (rerun report) | Fix |
|---|---|
| No conclusion; "Recording ended … 30 seconds" | The `Stop` hook's `last_assistant_message` is the conclusion (at most 20 000 characters since v0.3-38e, 4000 before; cut at a line end, never inside a code block, and the cut text says how much), outcome Finished. If a debug session is still running, the end waits for it or for the quiet period |
| Eclipse statements ("After it finishes…", "the agent passes it") and Eclipse labels in the diagram | Mode `RECORDED` wording in `ActivityPage` and `activity-app.js` (`report/ORIGIN.md`) |
| Method `unknown` (`BatchPricingService.unknown:12`) | Named by the running JVM through the Java plugin's public debugger interface (`DebugSessionWatcher` extension point, `JvmPauseWatcher`); if not available, from the Java code (`FrameNamer`, `JavaFrameNamer`); otherwise the step says why. A "Method: …, from …" line on every pause; the debugger's frame text is kept as a technical line. Research: `docs/research/pause-method-name.md` |
| Thread `"main"@1 in group "main": RUNNING` | Shown as `main` |
| Variables cut at 300 characters | A JSON result is shown one field per line; multi-line fields kept (up to 3000 characters) |
| "Breakpoint changed" twice | The same change in a row is one step |
| Failed call without error text | "Error: …" from `error`; "Interrupted by the user." from `is_interrupt` |
| Wrong kinds (run configurations as LAUNCH) | Tool catalogue in `Steps.kind(tool, input)` |
| Steps in the order results came back | Running from `PreToolUse`, completed by the result |
| Effort not shown | From `effort.level`, shown with the request |

Naming (v0.3-34, REC-72): the recording, report and live view never name the agent bare: "agent (Claude)" /
"Agent (Claude)", built from `Steps.AGENT` / `AGENT_TITLE` (`Steps.agentName(HOOK_CLIENT)`) in Java and `agT()` /
`AgT()` in the page. Another agent later: give its client name to `agentName` and the text follows. Claude Code's own
names (its settings files, `/mcp`) stay as they are. The setup actions (v0.3-35, REC-73) say what is set up and for
which agent: Set Up Agent Recording (Claude Code), Remove Agent Recording Setup (Claude Code), Copy Agent Recording
Hooks (Claude Code); the dialog's first line says Claude Code itself is not changed. The skill's marker became
"(Set Up Agent Recording)"; `DebugSkill` still treats the older "(Set Up Claude Code)" marker as ours.

Live view buttons (v0.3-38, REC-82, REC-86): the page calls IntelliJ through `window.adAction`, a `JBCefJSQuery` in
`ui/ActivityPanel` ("endInvestigation", "openReport", "copyReportPath"; others ignored). Open report uses the report the
recorder wrote at the agent's answer (`RecorderService.currentReport()`) until the store has it. The separate window is a
`FrameWrapper` (`ui/LiveViewWindow`): minimize, maximize, taskbar button, maximized the first time.

Icons (v0.3-36/37, REC-76, REC-79): our own recording-card icon (`AgentDebugRecorderIcons`, files in
`src/main/resources/icons`, New UI ones under `icons/expui/toolwindow` through `AgentDebugRecorderIconMappings.json`).
The tool window button always has the red dot; while recording it also has IntelliJ's green "running" badge
(`ui/ToolWindowIcon`, started by `RecorderStartupActivity`). The live view's editor tab gets the icon from
`RecordingFileIconProvider`. IntelliJ still tries to reopen that tab after a restart; no public API prevents it
(REC-81).

Recording rules (v0.3-25, Ayan 1 Dec: "Claude starts, we start; Claude answers, we stop"): your prompt starts a
recording; each answer of Claude (Stop) writes the report, in place, with "When the agent (Claude) answered: program ..." as its
last step; a reply in the same conversation (hook `session_id`) continues it; a prompt from another conversation starts
a new one; debugging without a prompt is not recorded. A call with no reply for 5 minutes is closed as "outcome unknown"; a
conversation with no debugging writes no report; only explicit signals end an investigation (v0.3-28, REC-62): Claude Code's
SessionEnd ("Investigation ended (SessionEnd - clear)", the reason as sent) and Stop Recording ("Recording stopped
(from recorder - Stop Recording)"; "Investigation ended (from recorder - End Investigation)" before v0.3-40, "Mark as Finished" before v0.3-38); the report is written once more, FINISHED if Claude answered, ENDED if not. A
prompt from another conversation without a SessionEnd only starts a new investigation; the last one stays as written at
Claude's answer. Until it ends, a report says AGENT (CLAUDE) ANSWERED (CLAUDE ANSWERED before v0.3-34), not FINISHED (REC-60); raw capture off by default (registry key
`agent.debug.recorder.capture.hooks`). The values are in `RecordingLimits`. Closing the project does not wait (D11):
the report is as written at Claude's last answer.

To check:

1. `regressionTest`. Expected: all green. New tests: R-01 to R-09 (`RecorderServiceTest`, including a replay of the
   sanitized 1 Dec capture in `src/test/resources/fixtures`), U-20 to U-28, BR-03.
2. `runIde`, then scenario 1's prompt in the sandbox terminal. In the report: the agent's conclusion, Finished, pause
   at `BatchPricingService.price:12` with the line "Method: price, from the running program (JVM)", thread `main`, the failed WAIT_FOR_PAUSE
   with its error, steps in call order, Effort shown, no "Eclipse" anywhere.
3. Then step 5 of the setup check (Remove Agent Recording Setup (Claude Code)), and the rest of v0.3: receiver hardening (D10), editor-tab
   live view and status strip (REC-22, REC-17), the UI test suite, Playwright limited to Chromium.

### On another machine

- JDK 25 on `JAVA_HOME`. Clone this repository and `agentic-debugging-demo-applications`.
- `runIde` (`docs/local-commands.md` 1). The first run downloads Gradle and IntelliJ IDEA; the first browser test run
  downloads Chromium.
- The sandbox, its MCP setup and the receiver's port and token are per machine: run Set Up Agent Recording (Claude Code) there.

## 6. Not checked by the assistant

v0.3-9: compilation of `HookServer`, `JvmPauseWatcher`, `RecorderService`, `RecorderStatusPanel` and the platform tests
against the IDE (only `Steps`, `CaptureRedaction` and `RecentReports` were compiled and tried in plain Java);
`installChromium` on Windows; the receiver switch and recent-reports links in the sandbox.


The assistant did not build or run anything (Ayan runs builds). Not yet confirmed for v0.3 drop 2: compilation; that
the Java plugin's optional descriptor loads in the light test project (R-01 depends on it); `Registry.is` with the
declared key; that `ReadAction.nonBlocking(...).executeSynchronously()` is allowed on the recorder's pooled thread;
the BR-03 text check against the full report page; `JvmPauseWatcher` on a real session (compiles against `com.sun.jdi`, which the Java plugin provides; which of the two pause events arrives first).
