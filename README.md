# Agent Debug Recorder

![Build](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/workflows/Build/badge.svg)

Records what happens when an AI agent (or you) debugs with the IntelliJ IDEA debugger, and shows it as a live
timeline and a self-contained HTML report.

IntelliJ IDEA's own debugger, and its agentic debugging tools for agents such as Claude Code, do all the debugging.
Agent Debug Recorder only **watches and records**. It never steps, evaluates or changes anything, and it never edits
IntelliJ's settings. It changes your agent's configuration only when you click **Set Up Claude Code**, after showing
you exactly what changes.

> **Status: preview (0.1.0).** Not yet on JetBrains Marketplace. Tested on Windows only.

## What it records

- **Debug sessions, pauses and breakpoints.** Every pause with its class, method, line and thread. This works with
  any agent, or when you debug by hand.
- **Agent tool calls (optional).** With Claude Code set up, every call the agent makes to IntelliJ IDEA's own MCP tools
  appears in the call log with its arguments and result. Other tools (Read, Bash, other MCP servers) are not sent.

The **Agent Debug Recorder** tool window (bottom) shows the recording live. When it ends, an HTML report is written to
the `debug-reports` folder of your project.

A recording starts with the first debug session, the first agent event, or **Start Recording**. It ends when the
agent finishes its turn (its final message becomes the report's conclusion), with **Finish Recording**, or by itself
after 5 minutes without a debug session or agent activity. A conversation in which nothing was debugged writes no
report.

## Installation

Download the zip from the [latest release](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases)
and install it with **Settings > Plugins > ⚙ > Install Plugin from Disk…**

Requires IntelliJ IDEA 2026.2 or later.

## Recording Claude Code's tool calls (optional)

1. Open the project you want to debug in IntelliJ IDEA, with IntelliJ's MCP server set up for Claude Code
   (Settings > Tools > MCP Server).
2. **Tools > Agent Debug Recorder > Set Up Claude Code…** (also in the Agent Debug Recorder tool window's title bar).
3. Check the dialog: the file it writes (`.claude/settings.local.json` in the project folder: your personal Claude Code
   settings), the name of IntelliJ's MCP server as `/mcp` shows it in Claude Code (usually `idea`), and the list of
   changes. Press **Set Up**.
4. Start Claude Code in the project folder. A session that is already running picks up the change by itself; if its
   tool calls don't appear, restart it.

What the setup does and doesn't do:
- It adds only its own hook entries; everything else in the file stays as it is. Running it again changes nothing.
- The entries hold a private token. The file is kept out of git: the setup adds it to the repository's own
  `.git/info/exclude` (never committed). If git already tracks the file, the setup refuses.
- **Remove Claude Code Setup…** takes only the recorder's entries out again.
- Prefer to edit the file yourself? **Copy Claude Code Hook Configuration** copies the same entries.

The hooks send events only to this IDE, on `127.0.0.1`, with the private token. Nothing leaves your machine. To keep
the raw events for diagnosis in `debug-reports/capture`, turn on the registry key
`agent.debug.recorder.capture.hooks` (Help > Find Action > Registry); it is off by default.

## Building from source

See [docs/local-commands.md](docs/local-commands.md) and, for the tests, [docs/testing.md](docs/testing.md).

## Licence

[Apache License 2.0](LICENSE).

---
Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
