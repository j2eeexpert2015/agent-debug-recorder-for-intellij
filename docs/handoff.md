# Handoff (30 Nov 2026, 21:45)

Read `docs/working-agreement.md` first, then this file, then `docs/local-commands.md` and `STATUS.md`. The plan is the
project doc `claude/intellij-plugin-development-plan.md` (version 3).

## 1. What this is

Agent Debug Recorder (plugin ID `org.learningfromexperience.agentdebugrecorder`) records what happens when an agent
debugs with IntelliJ IDEA's own debugger and agentic debugging tools, and shows it as the Eclipse Agentic Debugger's
live view and HTML report. It only watches. Sister project: `j2eeexpert2015/agentic-debugger-for-eclipse`. Its
`report` module is **copied into this repository** as the Gradle subproject `report` (decided 30 Nov: the project must
build on its own). Where it came from, and every change made to it here, is in `report/ORIGIN.md`. The Eclipse project
is never changed from here.

## 2. Environment

| What | Value |
|---|---|
| Repository | `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij`, GitHub `j2eeexpert2015/agent-debug-recorder-for-intellij` (public, from the JetBrains template) |
| Build | Gradle (wrapper), IntelliJ Platform Gradle Plugin 2.20.1, target `intellijIdea("2026.2.5")`, since-build from the platform (262). Two projects: the plugin (root) and `report` (plain Java library, release 21, JUnit 5) |
| Code | Java only, in `src/main/java`. `RecorderStartupActivity` implements the platform's `ProjectActivity` (a Kotlin suspend interface) from Java, with the `Continuation` parameter |
| Java | 25 for 2026.2 targets, chosen by the Gradle plugin's toolchain; JDK 25 on Ayan's machine |
| Version | `0.1.0` (`gradle.properties`) |

## 3. How it works (v0.1)

- `debugger/DebugSessionTracker` and `debugger/BreakpointTracker`: project listeners declared in `plugin.xml`. They read
  the debugger only (session start and stop, paused position, top frame text, thread, breakpoint changes).
- `hooks/HookServer`: one per IDE, on `127.0.0.1`. Port and token are kept in `agentDebugRecorder.xml` (not roaming).
  It answers 204 at once, then gives the payload to the recorder of the project whose folder contains the payload's
  `cwd`.
- `recording/RecorderService`: one per project. It turns everything into the shared report events on one background
  thread: the `ActivityStore` for the live view and the `HtmlReportWriter` for the report get the same events.
  Recording starts with a debug session, an agent event or Start Recording. It ends with Finish Recording or after 30 s
  without a session or event. Raw hook payloads go to `debug-reports/capture/claude-hooks-<date>.jsonl`.
- `ui/ActivityPanel`: JCEF page from `ActivityApp.shell`, updated with `ActivityApp.update` when the store changes.
- Format rules taken from the report module: a pause is a `STOP` step "Paused at Class.method:line" with `Thread:` and
  `Frames:` lines; a session start is a `LAUNCH` step ending in ": name" (the report title and file name come from it).

### Choices that differ from the plan, and why

- **Hook receiver:** a small loopback socket instead of IntelliJ's built-in web server (plan v3, item 4). Whether the
  built-in server's request handlers accept a POST from Claude Code without an authorization prompt couldn't be
  confirmed. A plain socket works for certain and uses no internal API. To revisit after the first captures.
- **Version 0.1.0** instead of 1.0.0, while it is a first preview.

## 4. Done

- 30 Nov 21:45: `report` copied from the Eclipse repository (commit `6b3aabd`) into the subproject `report`;
  `mavenLocal()` and the Maven install step removed. Delivered as `agent-debug-recorder-v0.2-1.zip`, to be built.
- 30 Nov 21:32: v0.1.0 committed to `main` (`b0b1688`). GitHub's Build workflow fails there because `report` was only
  in local Maven repositories; fixed by the copy above.
- 30 Nov 18:38: `-3` builds and runs. The sandbox IntelliJ 2026.2.5 shows the Agent Debug Recorder tool window with
  the JCEF page (WAITING) and its four title bar actions. Test A (manual debugging of scenario 1,
  `BatchPricingService.java:11` with condition `order.customerId().equals("CUST-0427")`) was run; its screenshots are
  still to be reviewed.
- 30 Nov 19:37: Test B prepared. Sandbox MCP server enabled at `http://127.0.0.1:64342` and set up for Claude Code
  with Streamable HTTP. The first `.claude/settings.local.json` in the demo project was invalid JSON (the clipboard
  no longer held the hook configuration); to be rewritten (copy again, then write the file).
- 30 Nov 17:35: `-2` downloaded Gradle 9.9.2 and IntelliJ 2026.2.5, then failed to compile: `com.intellij.ui.jcef` not
  found. Since 2026.2 JCEF is the bundled Web Browser (JCEF) plugin; `-3` declares it (`plugin.xml`
  `<depends>com.intellij.modules.jcef</depends>`, Gradle `bundledPlugin("com.intellij.modules.jcef")`). The same build
  warned about one deprecated API in `RecorderService`; `-3` turns on `-Xlint:deprecation` so the build names it.

## 5. In flight

**v0.1 (`agent-debug-recorder-v0.1.0-4.zip`; `-3` was the first that built) is being tested:**

1. The command from the delivery builds, and the sandbox IntelliJ opens with the **Agent Debug Recorder** tool window
   (bottom).
2. Debugging a demo app by hand (one breakpoint, run to it, resume, end) gives a live timeline with the pause, and a
   report notification at the end (or after Finish Recording).
3. With the hook configuration pasted into the demo project's `.claude/settings.json`, a Claude Code run with
   IntelliJ's debugger tools shows the agent's tool calls in the call log. The capture file is sent back.
4. Tests: `gradlew.bat check verifyPlugin` (only before a merge).

### Next steps (in this order)

1. Finish Test B: copy the hook configuration again, write `.claude/settings.local.json` in
   `agentic-debugging-demo-applications`, start `claude` in the sandbox terminal, check `/mcp` and `/hooks`, and give
   scenario 1's prompt with "Debug it with the IntelliJ IDEA debugger". Send screenshots of panel and report, and
   `debug-reports/capture/claude-hooks-<date>.jsonl`.
2. From the capture: write the IntelliJ tool mapping (REC-6), then deliver the fixes from REC-16 to REC-20 as they
   are decided.

### On another machine

- JDK 25 on `JAVA_HOME`. Clone this repository and `agentic-debugging-demo-applications` (for the test scenarios).
  The Eclipse project and Maven are not needed.
- `runIde` (`docs/local-commands.md` 1). The first run downloads Gradle and IntelliJ IDEA.
- The sandbox, its settings and the MCP setup are per machine (`.intellijPlatform` is not in Git); set up MCP for
  Claude Code again in the sandbox.
- The hook configuration (port and token) is per machine: copy it again there.

## 6. Not checked by the assistant

The assistant did not build or run anything (Ayan runs builds). Compilation, the `xdebugger` and `jcef` dependencies
and the JCEF page are now confirmed by Ayan's run. Still open: whether Claude Code accepts the HTTP hook format, and
the tests (`gradlew.bat check verifyPlugin` not run yet).
