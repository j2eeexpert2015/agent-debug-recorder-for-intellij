# Status and tracking

One list of everything open or done. Status in plain words. The plan is in the project doc
`claude/intellij-plugin-development-plan.md` (version 3), steps 1 to 15.

| ID | Item | Plan step | Status |
|---|---|---|---|
| REC-1 | v0.1: project from the JetBrains template, Java code, `report` module from the Eclipse project (local Maven until REC-21) | 1 | Done: builds and runs in the sandbox (2026.2.5), 30 Nov |
| REC-2 | Debugger recorder: sessions, pauses (top frame only), resumes, breakpoint changes, breakpoints at start | 1 | Delivered, waiting for Ayan's check |
| REC-3 | Live view (JCEF tool window, `activity-app.js`) | 1 | Done: page loads, shows WAITING, title bar actions present, 30 Nov |
| REC-4 | HTML report in `debug-reports` with a notification | 1 | Delivered, waiting for Ayan's check |
| REC-5 | Claude Code HTTP hooks: receiver, Copy Hook Configuration, call log, raw capture files | 1 | Done: Test B (30 Nov) received and recorded 30 hook events; capture analysed in `docs/research/claude-code-hook-payloads.md` |
| REC-6 | Learn from the captures: tool names, replies, router mode, payload fields | 2 | Partly done: Test B fields and nine tools documented; frames, variables, evaluate and step calls need a rerun on a built project |
| REC-7 | Full stack in pauses (all frames, bounded) and variables of the top frame | 5 | Open |
| REC-8 | Hook matcher limited to IntelliJ's MCP server (before: all MCP tools, `mcp__.*`) | 5 | Delivered (v0.3 drop 1): `^mcp__<server>__.*`, server name in the setup dialog |
| REC-9 | Live "running" state of tool calls (today a call appears when it finishes) | 5 | Delivered (v0.3 drop 2): running from `PreToolUse`, completed by `PostToolUse` / `PostToolUseFailure` |
| REC-10 | View actions: Stop & clean up, open source line | 7 | Open |
| REC-11 | Settings page, setup check, skill, "Set Up Agent for This Project" | 10 | Open |
| REC-12 | GitHub Copilot | 11 | Open |
| REC-13 | CI on Windows next to the template's Build workflow | 12 | Open |
| REC-14 | Marketplace: legal agreements, first manual upload (hidden), signing secrets, deployment token, Marketplace ID in README badges | 14 | Open |
| REC-15 | Publish the shared `report` module to Maven Central (replaces `mavenLocal()`) | 4 | Not needed: replaced by REC-21 (30 Nov) |
| REC-16 | Own tool window icon (today the Debug bug icon, easy to confuse with IntelliJ's Debug window) | 7 | Open (Ayan, 30 Nov: later) |
| REC-17 | Clear "Recording / Not recording" indicator in the panel (WAITING does not say it) | 7 | Open |
| REC-18 | Write the hook settings file from the plugin on a click (show where, merge-safe, Remove), instead of the clipboard round trip | 10 | Delivered (v0.3 drop 1): Set Up Claude Code and Remove Claude Code Setup; research and decisions in `docs/research/agent-setup.md`; waiting for Ayan's build and manual check |
| REC-19 | Security and privacy: capture files off by default and redacted; setting to turn the hook receiver off; README "Security and privacy" section. The token stays in the personal, git-excluded settings file (decision 1 Dec 2026, option A in `docs/research/agent-setup.md`) | before first public release | Partly: capture off by default (registry key `agent.debug.recorder.capture.hooks`, drop 2); redaction, receiver switch and README section open |
| REC-20 | Replace the deprecated API in `RecorderService` (`ReadAction.compute`, line 326; deprecated in 2026.1) with `ReadAction.nonBlocking(...).executeSynchronously()` | 1 | Delivered (v0.3 drop 2) |
| REC-21 | Self-contained build: `report` copied from the Eclipse repository into the subproject `report` (`report/ORIGIN.md`), no Eclipse checkout, no Maven, GitHub Build can pass | 1 | Done: builds on both of Ayan's machines (30 Nov); merge of `work/self-contained-report` into `main` pending |
| REC-22 | Live view placement: full view in an editor tab (FileEditorProvider + LightVirtualFile, JCEF), compact status strip in the tool window; research in `docs/research/live-view-placement.md` | 7 | Agreed (Ayan, 1 Dec), to build in v0.3 |
| REC-23 | Automated tests from the start: `fastTest`, `test` (JUnit 5 + Vintage), `:report:browserTest` (Playwright), `regressionTest`; IDE UI tests (Starter + Driver, Kotlin) next; `docs/testing.md` | 12 | Delivered (v0.3 drop 1), except the UI tests; waiting for Ayan's run |
| REC-24 | Hooks from a folder that isn't open in the IDE are dropped, never given to the only open project (D2, privacy) | 1 | Delivered (v0.3 drop 1) |
| REC-26 | Report defects of the 1 Dec rerun: no conclusion, Eclipse wording, `unknown` method, thread `RUNNING`, variables cut, duplicate breakpoint step, no error text, wrong kinds, wrong order, no effort | 1 | Delivered (v0.3 drop 2), tests R-01 to R-05, U-20 to U-28, BR-03 |
| REC-28 | Method of a pause from the running JVM through the Java plugin's public debugger interface; source code as fallback; every pause says where its method came from (`docs/research/pause-method-name.md`) | 1 | Delivered (v0.3 drop 2) |
| REC-27 | Only debugging is reported: no report when nothing was debugged, unless started by you | 1 | Delivered (v0.3 drop 2) |
| REC-25 | M0 check: does the IDE's Java runtime include `jdk.httpserver` (decides D10, the receiver rewrite) | 1 | Delivered as `RuntimeCheckTest`; result from Ayan's run |
