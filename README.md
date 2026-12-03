# Agent Debug Recorder

![Build](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/workflows/Build/badge.svg)

Records what happens when an AI agent (or you) debugs with the IntelliJ IDEA debugger, and shows it as a live
timeline and a self-contained HTML report.

IntelliJ IDEA's own debugger, and its agentic debugging tools for agents such as Claude Code, do all the debugging.
Agent Debug Recorder only **watches and records**. It never steps, evaluates or changes anything, and it never edits
IntelliJ's settings. It changes your agent's configuration only when you click **Set Up Agent Recording (Claude Code)**, after showing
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

**With updates (recommended).** IntelliJ then offers each new release as an update, like a Marketplace plugin.

1. In IntelliJ IDEA open **Settings > Plugins**, click **⚙**, choose **Manage Plugin Repositories…**, click **+** and add
   `https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest/download/updatePlugins.xml`
2. In the **Marketplace** tab search for **Agent Debug Recorder**, click **Install** and restart the IDE.
3. New releases appear under **Installed** (and in IntelliJ's update notification) as updates.

**From a zip.** Download `agent-debug-recorder-for-intellij-<version>.zip` from the newest release on the
[Releases page](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases); in **Settings > Plugins**
click **⚙**, choose **Install Plugin from Disk…**, pick the zip (do not unzip it) and restart the IDE. To update,
install the newer zip the same way.

Releases (marked **Latest**) are made by hand from the `main` branch. The pre-releases (`<version>-build.<n>`) are
built from every change merged into `main`; they are for trying a change early and are never offered as updates.

Requires IntelliJ IDEA 2026.2 or later.

## Recording Claude Code's tool calls (optional)

1. Open the project you want to debug in IntelliJ IDEA, with IntelliJ's MCP server set up for Claude Code
   (Settings > Tools > MCP Server).
2. **Tools > Agent Debug Recorder > Set Up Agent Recording (Claude Code)…** (also in the Agent Debug Recorder tool window's title bar).
3. Check the dialog: the file it writes (`.claude/settings.local.json` in the project folder: your personal Claude Code
   settings), the name of IntelliJ's MCP server as `/mcp` shows it in Claude Code (usually `idea`), and the list of
   changes. Press **Set Up**.
4. Start Claude Code in the project folder. A session that is already running picks up the change by itself; if its
   tool calls don't appear, restart it.

What the setup does and doesn't do:
- It adds only its own hook entries; everything else in the file stays as it is. Running it again changes nothing.
- The entries hold a private token. The file is kept out of git: the setup adds it to the repository's own
  `.git/info/exclude` (never committed). If git already tracks the file, the setup refuses.
- **Remove Agent Recording Setup (Claude Code)…** takes only the recorder's entries out again.
- Prefer to edit the file yourself? **Copy Agent Recording Hooks (Claude Code)** copies the same entries.
- The hooks cover IntelliJ's MCP tools and the shell commands (`Bash`) of the agent (Claude), so a `curl` or `mvn` it runs while
  debugging shows in the recording too. After updating the plugin from a version before 0.3-33, run Set Up once more.
- It also adds a Claude Code skill, `.claude/skills/intellij-debugging/SKILL.md` (on by default; untick it in the
  dialog). The skill tells the agent (Claude) how to wait for a slow debug launch: IntelliJ builds before it starts the
  program, and the agent's launch call can time out meanwhile; the agent then checks the debugger status instead of
  launching again, for
  up to 3 minutes by default. Change the minutes in **Settings > Tools > Agent Debug Recorder** or in the dialog. The
  skill holds no token and may be committed. A skill you edited by hand is never changed or removed.
- The recording and report name the agent as "agent (Claude)", never "Claude" alone (since 0.3-34).

## Turning recording off

You may want only the agentic debugging, without a recording. There are four levels:

1. **Stop one recording: Stop Recording.** The red stop button, in the tool window's title bar and in the live view
   (the same button in both). It ends the recording now and writes its report; the agent and the program are not
   stopped. Your next prompt starts a new recording.
2. **Off for the project: Settings > Tools > Agent Debug Recorder > "Record agent debugging in this project".** On by
   default; nothing to do. Unticked, the agent still debugs with IntelliJ IDEA exactly as before and Claude Code sees
   no difference; nothing is recorded and no report is written, until you tick it again. The tool window's icon turns
   gray and says "Recording is turned off for this project" with "Turn on". An investigation that is open ends at
   once, with its report. Kept for the project across restarts.
3. **Out of a project: Remove Agent Recording Setup (Claude Code).** Takes the hooks and the skill out of the
   project; Claude Code no longer calls the recorder for it. Set Up again to come back.
4. **Out of the IDE: Settings > Plugins > Agent Debug Recorder > Disable.** Run step 3 in your projects first: with the
   plugin disabled nothing answers the hooks, and Claude Code shows "hook failed" for every call in a project that still
   has them.

## Security and privacy

- **Listening only.** The recorder never starts, pauses, steps or changes your program. Variables shown in a pause are
  read from the JVM as values; no method of your program (not even `toString()`) is called.
- **Local only.** The hook receiver listens on `127.0.0.1` only and accepts a request only with the private token from
  the setup. Nothing is sent anywhere else; the reports are files in the project's `debug-reports` folder.
- **The token** is kept in `.claude/settings.local.json`, your personal Claude Code settings, which the setup keeps out
  of git (`.git/info/exclude`). Don't paste it into chats or issues; run Set Up Agent Recording (Claude Code) again to get a new one.
- **Turning the receiver off.** Registry key `agent.debug.recorder.receiver.enabled` (Help > Find Action > Registry),
  then restart the IDE. Debug sessions are still recorded; Claude Code's tool calls are not.
- **Capture files** (for diagnosing the recorder) are off by default: registry key `agent.debug.recorder.capture.hooks`.
  When on, each hook event is kept in `debug-reports/capture` without the transcript and scratchpad paths, background
  tasks and session crons, and with your home folder written as `~`. Tool inputs and replies are kept as they are.
- **Reports contain what you debugged**: class and file names, variable values and the agent's messages. Read a report
  before sharing it outside your team.

## Building from source

See [docs/local-commands.md](docs/local-commands.md) and, for the tests, [docs/testing.md](docs/testing.md).

## Licence

[Apache License 2.0](LICENSE).

The live view and the reports embed two fonts, both under the SIL Open Font License 1.1: Inter (Copyright 2016 The
Inter Project Authors) and JetBrains Mono (Copyright 2020 The JetBrains Mono Project Authors). Their licences are in
`report/src/main/resources/org/learningfromexperience/agentdebug/report/activity/fonts/`.

---
Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
