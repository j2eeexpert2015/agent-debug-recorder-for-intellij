# Agent Debug Recorder for IntelliJ IDEA: project brief

*For any assistant (Claude, ChatGPT, others) joining the work. State as of 1 Dec 2026, 02:30 IST. Kept in the
repository and updated with each delivery.*

## 1. In one paragraph

**Agent Debug Recorder** is an IntelliJ IDEA plugin. IntelliJ IDEA (2026.1.3+) lets AI agents such as Claude Code drive
its real Java debugger through IntelliJ's built-in MCP server: its `xdebug_*` tools, or `execute_tool` plus the
`ij-debugger` skill in "router mode" (2026.2+). The plugin **does not debug and does not change anything in IntelliJ**.
It **watches and records** what happens during an agent's debugging investigation, and shows it:
- as a **live view** in a tool window
- as a self-contained **HTML report** in the project's `debug-reports` folder

It records two things:
- what the debugger really did: sessions, pauses, breakpoints
- what the agent asked for: its tool calls, received through the agent's official hooks

The look and the report format come from the author's earlier product, the Eclipse Agentic Debugger.

## 2. People and links

| | |
|---|---|
| Owner | Ayan Dutta (GitHub `j2eeexpert2015`), course author (Udemy, YouTube "Learning From Experience"). The plugin is also lesson 3 of his course on IntelliJ agentic debugging; his students are mostly employees of companies |
| This repository | https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij (public) |
| Sister project (read-only source) | https://github.com/j2eeexpert2015/agentic-debugger-for-eclipse: Eclipse plugin + MCP server whose `report` module was copied here |
| Demo applications | https://github.com/j2eeexpert2015/agentic-debugging-demo-applications: scenarios and prompts in `SCENARIOS.md` |
| Key docs in this repo | `docs/working-agreement.md` (rules), `docs/handoff.md` (current state, log), `STATUS.md` (all items), `docs/local-commands.md` (commands), `docs/testing.md` (test suites and catalogue), `docs/architecture-review-dialogue.md` (review with ChatGPT; Section 8 decisions, Section 10 v0.3 plan), `docs/research/` (research notes), `report/ORIGIN.md` (copy record) |

## 3. Rules (agreed with Ayan; please follow them)

1. **JetBrains standards, no deviation.**
   - Built from the official IntelliJ Platform Plugin Template.
   - Gradle with the IntelliJ Platform Gradle Plugin 2.x.
   - Plugin DevKit inspections clean, Plugin Verifier on every build.
   - No internal, experimental or deprecated API.
   - Dynamic plugin, declarative listeners, light services, no blocking of the UI thread, texts in a message bundle.
2. **Standard installation and configuration only.**
   - The setup on the agent side (Claude Code, Copilot) must use each product's official, documented mechanism. No
     tweaks, no editing another product's files in unsupported ways.
   - The plugin edits an agent's configuration only when the user clicks a setup or remove action, only in that
     agent's documented settings file, shows the change first, and only changes its own entries (1 Dec 2026).
   - **Before any feature, research first**: read the official docs, see how widely used open-source IntelliJ plugins
     solve the same problem, and write a note (`docs/research/<topic>.md`).
   - Decide with Ayan, then build.
3. **Watch and record only.**
   - Never step, evaluate or change the debugger.
   - Never change IntelliJ settings.
4. **Recording never disturbs debugging.**
   - Listeners hand over and return; all work runs on one background thread.
   - Failures are logged, never thrown back.
5. **Self-contained.**
   - The `report` subproject is a copy of the Eclipse `report` module.
   - The Eclipse repository is never changed from this project; local changes to copied files are listed in
     `report/ORIGIN.md`.
6. **Java only** for code and tests. The Gradle build scripts are Kotlin DSL, as the template has them. Exception:
   the planned IDE UI tests (JetBrains Starter + Driver) in Kotlin, test-only (decision D8).
7. **How work is handed over** (Ayan runs all builds and tests; assistants do not):
   - one zip of complete files keeping the repository structure, with a new name each time
   - one single-line Windows `cmd` command that places the files and runs what is needed
   - every change listed: file, where, before/after, why
   - `docs/handoff.md` and `STATUS.md` updated when something changes
   - no git commands (Ayan uses GitHub Desktop): `main` plus `work/<what>` branches, merged by pull request
8. **Tests are written with the code.** Every delivery is checked with `gradlew.bat regressionTest`; the verifier
   and the zip before a merge (`docs/testing.md`).

## 4. Technical facts

| | |
|---|---|
| Plugin ID / package | `org.learningfromexperience.agentdebugrecorder` |
| Name | Agent Debug Recorder (Marketplace rule: no "IntelliJ"/"Plugin" in the name, at most 20 characters) |
| Target | IntelliJ IDEA 2026.2.5 (`since-build` 262); plugins for 2026.2+ target **Java 25** |
| Build | Gradle 9.9.2 wrapper, IntelliJ Platform Gradle Plugin 2.20.1. Two projects: root (the plugin) and `report` (plain Java library, release 21, JUnit 5) |
| Dependencies in `plugin.xml` | `com.intellij.modules.platform`, `com.intellij.modules.xdebugger`, `com.intellij.modules.jcef`. Since 2026.2, JCEF is a bundled plugin, so it is also `bundledPlugin("com.intellij.modules.jcef")` in Gradle |
| Version | 0.1.0 (preview) |
| Licence | Apache 2.0 |

### Code map (`src/main/java/org/learningfromexperience/agentdebugrecorder/`)

| Class | Role |
|---|---|
| `debugger/DebugSessionTracker` | Project listener (`XDebuggerManagerListener`). Per session: pause (file, line, top frame text, thread), resume, stop |
| `debugger/BreakpointTracker` | Project listener (`XBreakpointListener`). Added, removed and changed breakpoints |
| `recording/RecorderService` | Project service. Turns everything into the report's events on one background thread. Feeds the live view's `ActivityStore` and the `HtmlReportWriter` with the same events. A recording starts with a debug session, an agent event or Start, and ends with the agent's Stop (its conclusion), Finish, or after 5 quiet minutes (`RecordingLimits`). No report when nothing was debugged |
| `recording/Steps`, `ToolName` | Pure Java: step titles and detail lines in the report format; tool name → step kind |
| `hooks/HookServer` | App service. Loopback HTTP receiver (`127.0.0.1`, port and token kept in IDE settings). Answers 204 at once, then routes the event to the project whose folder contains the payload's `cwd`; events from other folders are dropped |
| `hooks/HookRequest`, `HookEvents`, `HookEvent`, `HookConfig`, `HookProtocol` | Pure Java: HTTP parsing, Claude Code payload parsing, the wanted hook entries (tool hooks only for IntelliJ's MCP server) |
| `setup/*` | Set Up / Remove Claude Code: strict JSON, merge rules, safe file replace, git exclude (pure Java, unit-tested); project service, background flow, dialog |
| `ui/RecorderToolWindowFactory`, `ui/ActivityPanel` | Tool window "Agent Debug Recorder": JCEF page `ActivityApp.shell`, updated with `ActivityApp.update` |
| `actions/*` | Open in Editor, Open in Separate Window, Open Reports Folder, Set Up Agent Recording (Claude Code), Remove Agent Recording Setup (Claude Code), Copy Agent Recording Hooks (Claude Code) |
| `startup/RecorderStartupActivity` | `ProjectActivity` implemented in Java; starts the hook receiver; offers to update the setup when the port had to change |

**Report format contract** (from the `report` module; the live view and the report draw from it):
- **Pause:** a `STOP` step titled "Paused at Class.method:line", with the lines `Thread: …` and
  `Frames: pkg.Class.method:line < caller…`.
- **Session start:** a `LAUNCH` step whose title ends with ": name". The report title and file name come from it.
- **Technical details:** the lines after `--- technical details ---` are `Key: value` pairs; `Tool:` names the call.

**Three recording levels:**
1. **Debugger only:** any agent, or a human.
2. **Plus agent hooks:** the call log, the prompt, timing.
3. **Plus our own investigation tools and skill:** a structured conclusion and root cause. Planned, not built.

## 5. Done so far

- **v0.1.0** on `main`: builds and runs in the sandbox (IntelliJ 2026.2.5); live view, report, Claude Code hooks.
- **v0.2:** the Eclipse `report` module copied into the subproject `report`; builds on its own on both of Ayan's
  machines. Branch `work/self-contained-report`, merge into `main` pending.
- **Test B** (30 Nov): Claude Code drove IntelliJ's debugger on scenario 1; 30 hook events recorded and analysed
  (`docs/research/claude-code-hook-payloads.md`). Defects found: failure text missing, frame and thread text, tool
  kinds, duplicate breakpoint step, Eclipse labels, a Stop button that does nothing, no conclusion.
- **Architecture review with ChatGPT** (AR-01 to AR-10) closed with owner decisions D1–D11
  (`docs/architecture-review-dialogue.md`, Section 8). Among them: 5-minute quiet period, one recording per project,
  capture off by default, Kotlin only for UI tests, Playwright for browser tests, Apache 2.0.
- **v0.3 drop 1 (1 Dec, being built):** Set Up / Remove Claude Code (`docs/research/agent-setup.md`), hooks only for
  IntelliJ's MCP tools, hooks from unopened folders dropped, receiver bound to `127.0.0.1`, and the test setup
  (`docs/testing.md`).

## 6. In progress right now

Drop 1 is built and checked (1 Dec). Ayan builds v0.3 drop 2, runs `regressionTest` and reruns scenario 1
(`docs/handoff.md` section 5). Drop 2 covers items 1, 2 (except late launch), 3 (except full frames and per-session
state), capture off by default from 4, and 5 below.

## 7. Next, in order (v0.3, `docs/architecture-review-dialogue.md` 10.9)

1. Hook parsing fixes from the Test B capture: error text, durations, conclusion, both reply shapes, tool kinds.
2. Recording rules (D1): start on real debugging activity, 5 quiet minutes, Finish, late launch, "outcome unknown".
3. Debugger details: frames, thread label, per-session state, duplicate breakpoint changes, deprecated API (REC-20),
   non-blocking disposal.
4. Receiver hardening (and the JDK HTTP server if `RuntimeCheckTest` passes, D10). Capture off by default (D3).
5. Report and live view: IntelliJ labels, hide the Stop button, end reason and conclusion.
6. Live view in an editor tab plus a status strip (REC-22, REC-17). IDE UI tests (Starter + Driver).
7. Later: icon, settings page, level 3, Copilot, CI, release, Marketplace.

## 8. Open questions (verify, don't assume)

- Copilot for JetBrains hook payload fields, and whether HTTP hooks exist there.
- Whether Copilot's agent in IntelliJ uses IntelliJ's MCP debugger tools.
- Whether the IDE's Java runtime includes `jdk.httpserver` (answered by `RuntimeCheckTest`).
- Whether the installed Claude Code applies changed hooks to a running session (the documentation says it reloads them).
- The status of the `McpToolset` API (for the optional level-3 tools).

## 9. How to help as a reviewer

- Review against the rules in section 3, especially JetBrains standards and standard agent-side setup.
- Cite official documentation or real open-source plugins for every recommendation; say when something is not verified.
- Don't propose changes to the Eclipse repository.
- Keep proposals concrete: file, what to change, why, and how Ayan can check it.
