# Agent Debug Recorder for IntelliJ IDEA: project brief

*For any assistant (Claude, ChatGPT, others) joining the work. State as of 30 Nov 2026, 22:05 IST. Kept in the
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
| Key docs in this repo | `docs/working-agreement.md` (rules), `docs/handoff.md` (current state, log), `STATUS.md` (all items), `docs/local-commands.md` (commands), `report/ORIGIN.md` (copy record) |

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
6. **Java only** for code. The Gradle build scripts are Kotlin DSL, as the template has them.
7. **How work is handed over** (Ayan runs all builds and tests; assistants do not):
   - one zip of complete files keeping the repository structure, with a new name each time
   - one single-line Windows `cmd` command that places the files and runs what is needed
   - every change listed: file, where, before/after, why
   - `docs/handoff.md` and `STATUS.md` updated when something changes
   - no git commands (Ayan uses GitHub Desktop): `main` plus `work/<what>` branches, merged by pull request
8. **Normal deliveries** run with `gradlew.bat runIde`, without tests. All tests and the verifier
   (`gradlew.bat check verifyPlugin`) run before a merge.

## 4. Technical facts

| | |
|---|---|
| Plugin ID / package | `org.learningfromexperience.agentdebugrecorder` |
| Name | Agent Debug Recorder (Marketplace rule: no "IntelliJ"/"Plugin" in the name, at most 20 characters) |
| Target | IntelliJ IDEA 2026.2.5 (`since-build` 262); plugins for 2026.2+ target **Java 25** |
| Build | Gradle 9.9.2 wrapper, IntelliJ Platform Gradle Plugin 2.20.1. Two projects: root (the plugin) and `report` (plain Java library, release 21, JUnit 5) |
| Dependencies in `plugin.xml` | `com.intellij.modules.platform`, `com.intellij.modules.xdebugger`, `com.intellij.modules.jcef`. Since 2026.2, JCEF is a bundled plugin, so it is also `bundledPlugin("com.intellij.modules.jcef")` in Gradle |
| Version | 0.1.0 (preview) |

### Code map (`src/main/java/org/learningfromexperience/agentdebugrecorder/`)

| Class | Role |
|---|---|
| `debugger/DebugSessionTracker` | Project listener (`XDebuggerManagerListener`). Per session: pause (file, line, top frame text, thread), resume, stop |
| `debugger/BreakpointTracker` | Project listener (`XBreakpointListener`). Added, removed and changed breakpoints |
| `recording/RecorderService` | Project service. Turns everything into the report's events on one background thread. Feeds the live view's `ActivityStore` and the `HtmlReportWriter` with the same events. A recording starts with a debug session, an agent event or Start, and ends with Finish or after 30 s of quiet |
| `recording/Steps`, `ToolName` | Pure Java: step titles and detail lines in the report format; tool name → step kind |
| `hooks/HookServer` | App service. Loopback HTTP receiver (`127.0.0.1`, port and token kept in IDE settings). Answers 204 at once, then routes the event to the project whose folder contains the payload's `cwd` |
| `hooks/HookRequest`, `HookEvents`, `HookEvent`, `HookConfig` | Pure Java: HTTP parsing, Claude Code payload parsing, the hook config text |
| `ui/RecorderToolWindowFactory`, `ui/ActivityPanel` | Tool window "Agent Debug Recorder": JCEF page `ActivityApp.shell`, updated with `ActivityApp.update` |
| `actions/*` | Start Recording, Finish Recording, Open Reports Folder, Copy Claude Code Hook Configuration |
| `startup/RecorderStartupActivity` | `ProjectActivity` implemented in Java; starts the hook receiver |

**Report format contract** (from the `report` module; the live view and the report draw from it):
- **Pause:** a `STOP` step titled "Paused at Class.method:line", with the lines `Thread: …` and
  `Frames: pkg.Class.method:line < caller…`.
- **Session start:** a `LAUNCH` step whose title ends with ": name". The report title and file name come from it.
- **Technical details:** the lines after `--- technical details ---` are `Key: value` pairs; `Tool:` names the call.

**Three recording levels:**
1. **Debugger only:** any agent, or a human.
2. **Plus agent hooks:** the call log, the prompt, timing.
3. **Plus our own investigation tools and skill:** a structured conclusion and root cause. Planned, not built.

## 5. Done so far (30 Nov 2026)

- **Planning.**
  - Development plan version 3, kept in Ayan's Claude project as `claude/intellij-plugin-development-plan.md`.
  - Naming checked against the Marketplace listing rules.
  - Moved from Maven to Gradle, because JetBrains supports only Gradle for plugins.
  - Java 25 confirmed from the JetBrains 2026.2 notes.
- **v0.1.0.**
  - Builds and runs in the sandbox (IntelliJ 2026.2.5): the tool window shows the JCEF page and its four actions.
  - First compile failure fixed: JCEF moved into a bundled plugin in 2026.2.
  - Committed to `main` (`b0b1688`).
- **Test A** (manual debugging of scenario 1 with a conditional breakpoint) was run; the screenshots are not reviewed
  yet.
- **v0.2-1 (being built now):**
  - The Eclipse `report` module was copied into the subproject `report` (from Eclipse commit `6b3aabd`).
  - `mavenLocal()` removed, so the project builds on its own and GitHub's Build workflow can pass.
  - The build shows one deprecation warning (REC-20): `ReadAction.compute` in `RecorderService`. JetBrains deprecated
    it in 2026.1; the fix is `ReadAction.nonBlocking(...).executeSynchronously()`, in the next delivery.

## 6. In progress right now

**Test B:** Claude Code drives IntelliJ's debugger on scenario 1, while the plugin records.

Setup:
- In the sandbox: Settings → Tools → MCP Server enabled, and Claude Code configured with Streamable HTTP
  (`http://127.0.0.1:64342/stream`).
- The hook configuration copied from the plugin into `.claude/settings.local.json` of the demo project. The first
  attempt was invalid JSON because the clipboard had been replaced; it is being redone.

Prompt:

> A batch of 1,000 orders runs, but customer CUST-0427 gets the wrong discount. Debug it with the IntelliJ IDEA debugger
> and find out why. Don't modify the code.

Expected output:
- screenshots of the panel and the report
- `debug-reports/capture/claude-hooks-<date>.jsonl`: the raw hook payloads, used to write the real IntelliJ tool
  mapping

## 7. Next, in order

1. From the Test B capture:
   - map IntelliJ's real tool names and replies (`xdebug_*`, router-mode `execute_tool`) to report steps (REC-6)
   - limit the hook matcher to IntelliJ's MCP server (REC-8)
2. Fix the deprecated API (REC-20).
3. **Research (per rule 2):** the standard way to install and configure the agent side (hooks, skill, MCP) for Claude
   Code and GitHub Copilot in IntelliJ. Candidates:
   - Claude Code's official plugin mechanism, which bundles hooks, skills and MCP settings
   - JetBrains' own "Auto-Configure" on the MCP Server settings page, as a precedent for an IDE writing agent
     configuration
   - Copilot's `.github/hooks/` agent hooks (public preview in JetBrains)
   - Anthropic's own IntelliJ plugin model: a fresh token per IDE start, kept in a lock file under the user's home
4. Security and privacy hardening (REC-19):
   - no token in project files
   - capture off by default
   - a switch to turn off the receiver
   - a README section
5. UI:
   - own tool window icon (REC-16)
   - a clear Recording / Not recording indicator (REC-17)
   - full stack and variables in pauses (REC-7)
6. GitHub Copilot support (REC-12), then CI, a GitHub pre-release, and the Marketplace (hidden → public).

## 8. Open questions (verify, don't assume)

- Copilot for JetBrains hook payload fields, and whether HTTP hooks exist there.
- Whether Copilot's agent in IntelliJ uses IntelliJ's MCP debugger tools.
- Whether IntelliJ's built-in web server could replace our own loopback receiver without an authorization prompt.
- The status of the `McpToolset` API (for the optional level-3 tools).

## 9. How to help as a reviewer

- Review against the rules in section 3, especially JetBrains standards and standard agent-side setup.
- Cite official documentation or real open-source plugins for every recommendation; say when something is not verified.
- Don't propose changes to the Eclipse repository.
- Keep proposals concrete: file, what to change, why, and how Ayan can check it.
