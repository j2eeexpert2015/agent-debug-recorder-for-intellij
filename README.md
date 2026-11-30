# Agent Debug Recorder

![Build](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/workflows/Build/badge.svg)

Records what happens when an AI agent (or you) debugs with the IntelliJ IDEA debugger, and shows it as a live
timeline and a self-contained HTML report.

IntelliJ IDEA's own debugger, and its agentic debugging tools for agents such as Claude Code, do all the debugging.
Agent Debug Recorder only **watches and records**. It never steps, evaluates or changes anything, and it never edits
IntelliJ's settings or your agent's configuration.

> **Status: preview (0.1.0).** Not yet on JetBrains Marketplace. Tested on Windows only.

## What it records

- **Debug sessions, pauses and breakpoints.** Every pause with its class, method, line and thread. This works with
  any agent, or when you debug by hand.
- **Agent tool calls (optional).** With the Claude Code hook configuration in place, every MCP tool call the agent makes
  appears in the call log with its arguments and result.

The **Agent Debug Recorder** tool window (bottom) shows the recording live. When it ends, an HTML report is written to
the `debug-reports` folder of your project.

A recording starts with the first debug session, the first agent event, or **Start Recording**. It ends with
**Finish Recording**, or by itself after 30 seconds without a debug session or agent activity.

## Installation

Download the zip from the [latest release](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases)
and install it with **Settings > Plugins > ⚙ > Install Plugin from Disk…**

Requires IntelliJ IDEA 2026.2 or later.

## Recording Claude Code's tool calls (optional)

1. In IntelliJ IDEA, **Tools > Agent Debug Recorder > Copy Claude Code Hook Configuration**.
2. Paste it into `.claude/settings.local.json` of the project you debug (personal settings, not committed: the block
   holds a private token). If the file already has a `hooks` section, merge the entries into it.
3. Restart Claude Code.

The hooks send events only to this IDE, on `127.0.0.1`, with a private token. Nothing leaves your machine. The raw
events are also kept in `debug-reports/capture` while the plugin is a preview.

## Building from source

See [docs/local-commands.md](docs/local-commands.md).

---
Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
