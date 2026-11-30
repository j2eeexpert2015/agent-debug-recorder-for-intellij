# Status and tracking

One list of everything open or done. Status in plain words. The plan is in the project doc
`claude/intellij-plugin-development-plan.md` (version 3), steps 1 to 15.

| ID | Item | Plan step | Status |
|---|---|---|---|
| REC-1 | v0.1: project from the JetBrains template, Java code, `report` module from the Eclipse project (local Maven until REC-21) | 1 | Done: builds and runs in the sandbox (2026.2.5), 30 Nov |
| REC-2 | Debugger recorder: sessions, pauses (top frame only), resumes, breakpoint changes, breakpoints at start | 1 | Delivered, waiting for Ayan's check |
| REC-3 | Live view (JCEF tool window, `activity-app.js`) | 1 | Done: page loads, shows WAITING, title bar actions present, 30 Nov |
| REC-4 | HTML report in `debug-reports` with a notification | 1 | Delivered, waiting for Ayan's check |
| REC-5 | Claude Code HTTP hooks: receiver, Copy Hook Configuration, call log, raw capture files | 1 | In test: copy works; first `settings.local.json` was invalid JSON (clipboard replaced before writing), being redone |
| REC-6 | Learn from the captures: tool names, replies, router mode, payload fields | 2 | Open, needs REC-5 captures |
| REC-7 | Full stack in pauses (all frames, bounded) and variables of the top frame | 5 | Open |
| REC-8 | Hook matcher limited to IntelliJ's MCP server (today all MCP tools, `mcp__.*`) | 5 | Open, needs REC-6 |
| REC-9 | Live "running" state of tool calls (today a call appears when it finishes) | 5 | Open |
| REC-10 | View actions: Stop & clean up, open source line | 7 | Open |
| REC-11 | Settings page, setup check, skill, "Set Up Agent for This Project" | 10 | Open |
| REC-12 | GitHub Copilot | 11 | Open |
| REC-13 | CI on Windows next to the template's Build workflow | 12 | Open |
| REC-14 | Marketplace: legal agreements, first manual upload (hidden), signing secrets, deployment token, Marketplace ID in README badges | 14 | Open |
| REC-15 | Publish the shared `report` module to Maven Central (replaces `mavenLocal()`) | 4 | Not needed: replaced by REC-21 (30 Nov) |
| REC-16 | Own tool window icon (today the Debug bug icon, easy to confuse with IntelliJ's Debug window) | 7 | Open (Ayan, 30 Nov: later) |
| REC-17 | Clear "Recording / Not recording" indicator in the panel (WAITING does not say it) | 7 | Open |
| REC-18 | Write the hook settings file from the plugin on a click (show where, merge-safe, Remove), instead of the clipboard round trip | 10 | Open |
| REC-19 | Security and privacy: fresh token per IDE start in a lock file under the user's home (like Anthropic's own IntelliJ plugin, `~/.claude/ide/<port>.lock`), no token in project files; capture files off by default and redacted; setting to turn the hook receiver off; README "Security and privacy" section | before first public release | Open |
| REC-20 | Replace the deprecated API in `RecorderService` (build warning; `-Xlint:deprecation` now names it) | 1 | Open, needs the warning line from the build output |
| REC-21 | Self-contained build: `report` copied from the Eclipse repository into the subproject `report` (`report/ORIGIN.md`), no Eclipse checkout, no Maven, GitHub Build can pass | 1 | Delivered (v0.2-1), waiting for Ayan's build |
