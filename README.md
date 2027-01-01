# <picture><source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg"><img src="docs/images/logo-light.svg" alt="" width="56" height="56" align="absmiddle"></picture> Agent Debug Recorder for IntelliJ IDEA

**See what your AI agent did in the debugger.**

[![Latest release](https://img.shields.io/github/v/release/j2eeexpert2015/agent-debug-recorder-for-intellij?label=release)](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![Build](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/actions/workflows/build.yml/badge.svg)](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/actions/workflows/build.yml)

![The live Timeline follows the agent: breakpoints, the launch, and a pause with its values](docs/images/timeline.gif)

IntelliJ IDEA lets an AI agent debug your code with its **real debugger**, through IntelliJ's own MCP server. Agent
Debug Recorder shows you **what the agent did**: every debugger call, every pause with its values, and the agent's
conclusion, live while it works and as an HTML report afterwards.

Created by **Ayan Dutta** ([Learning From Experience](https://learningfromexperience.org)). Free and open source.

> [!IMPORTANT]
> **Tested on Windows only (Windows 11, IntelliJ IDEA 2026.2.5, 2026.2.6 and 2026.3, JDK 21 and 25, Claude Code). Linux and
> macOS are not tested yet and may not work as described.**

## Quick start

You need IntelliJ IDEA 2026.2 or later and [Claude Code](https://code.claude.com/docs), installed and signed in.

1. **Install the plugin** from this repository ([two ways](#install)) and restart the IDE.
2. **Connect Claude Code to IntelliJ (once):** in the MCP Server settings (Settings > Tools > MCP Server; in 2026.3
   Settings > AI > MCP Server) click **Enable MCP Server**, then **Auto-Configure** for Claude Code.
3. **Set up your project (once):** **Tools > Agent Debug Recorder > Set Up Agent Recording (Claude Code)…** > **Set Up**.
4. **Ask for a debugging session:** open the terminal, start `claude`, and describe the problem in plain words:

   > Checkout failed because the headphones are out of stock, but the order still shows in My Orders as placed. Can you
   > debug this with the IntelliJ IDEA debugger and show me what is happening?

The recording opens by itself. When the agent answers, click **Open report**.

## What it looks like

These pictures are from the report of one real session: a retry that created a second order. The live view has the same
tabs.

**Communication and Call Log:** who talks to whom, message by message.

![Messages between the agent, the MCP server, the debugger and the program](docs/images/communication.gif)

| | |
|---|---|
| **Conclusion:** the cause, the fix, and how to check it ![Conclusion](docs/images/screenshots/5-conclusion.png) | **Runtime Sequence:** where the program paused or logged ![Runtime Sequence](docs/images/screenshots/3-runtime-sequence.png) |
| **Changes & Validation:** what changed, and what ran afterwards ![Changes and Validation](docs/images/screenshots/4-changes-and-validation.png) | **Overview:** the problem, the cause and the change on one page ![Overview](docs/images/screenshots/6-overview.png) |

## In short

- **Records:** your prompt, every call the agent makes to IntelliJ's debugger tools, its shell and PowerShell commands
  (`curl`, `mvn`, ...), the code it reads and changes, each pause (class, method, line, thread, stack, variables) and
  breakpoint changes, and the agent's answer
- **Agent:** Claude Code (in a terminal). Other agents, and debugging without an agent, are not recorded
- **Only watches:** IntelliJ IDEA and the agent do all the debugging. The recorder never starts, pauses, steps or
  changes your program, and never edits IntelliJ's settings
- **No extra AI model:** it works with the agent you already use

*An independent open-source project, not affiliated with or endorsed by JetBrains, Anthropic or GitHub. Releases before
1.0.0 may still change.*

## Requirements

| | |
|---|---|
| IntelliJ IDEA | 2026.2 or later (build 262+, no upper limit), with its MCP server on (Settings > Tools > MCP Server; in 2026.3 Settings > AI > MCP Server) |
| Java | For the program you debug: tested with JDK 21 and 25. The plugin itself runs on the IDE's own runtime |
| Agent | Claude Code, set up for IntelliJ's MCP server |
| Windows | Git for Windows (Claude Code needs it for its shell commands) |
| Operating system | Windows (tested). Linux and macOS: not tested yet |

## How it works

Claude Code → **IntelliJ IDEA's MCP server** → IntelliJ's debugger. The recorder is not in that path: it listens.

- **Claude Code hooks** report each prompt, tool call and answer to the recorder, on your own machine (127.0.0.1 only,
  with a private token). **Set Up Agent Recording (Claude Code)** adds these hooks to the project.
- **IntelliJ's debugger** reports each debug session, pause and breakpoint change to the recorder.
- The recorder joins both into one timeline: the live view while the agent works, and an HTML report when it answers.

Your prompt starts a recording; each answer of the agent writes the report; a reply in the same conversation with
the agent (Claude) continues it. Debugging without a prompt (by hand, or with another agent) is not recorded. Nothing
leaves your machine.

## Install

### From GitHub, with updates (recommended)

1. In IntelliJ IDEA: **Settings > Plugins > ⚙ > Manage Plugin Repositories… > +**, add
   ```
   https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest/download/updatePlugins.xml
   ```
   and click **OK**.
2. Type **Agent Debug Recorder** in the search box at the top of the Plugins page. It appears in the results, from the
   repository you added. Click **Install**, then restart the IDE.

New versions: IntelliJ offers them as updates. Under **Installed** on the Plugins page, Agent Debug Recorder shows an
**Update** button and the versions (for example `0.5.13 → 0.5.14`); IntelliJ also shows an update notification.

### From a zip (when your network blocks GitHub downloads in the IDE)

1. On the [Releases page](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest), under
   **Assets**, download `agent-debug-recorder-for-intellij-<version>.zip`. Not *Source code (zip)*.
2. **Settings > Plugins > ⚙ > Install Plugin from Disk…** > pick the zip (do not unzip it) > restart the IDE.

New versions: install the newer zip the same way.

Only releases marked **Latest** are offered as updates. The pre-releases (`<version>-build.<n>`) are built from every
change merged into `main`, for trying a change early.

## Use with Claude Code

1. **Connect Claude Code to IntelliJ (once):** Settings > Tools > **MCP Server** (in 2026.3: Settings > AI > **MCP Server**) > **Enable MCP Server**, then
   **Auto-Configure** for Claude Code. This registers IntelliJ's server for all your projects (Claude Code's user
   level). Restart running Claude Code sessions afterwards.
2. **Set up recording (once per project):** **Tools > Agent Debug Recorder > Set Up Agent Recording (Claude Code)…**
   (also in the tool window's title bar). Check the dialog (below) and click **Set Up**. To see later whether a project
   is still set up, without changing anything: **Check Agent Recording Setup (Claude Code)…** in the same menu.
3. Open the terminal in IntelliJ, start `claude` in the project folder. `/mcp` lists IntelliJ's server (usually `idea`).
4. Describe the symptom and ask the agent (Claude) to debug it, for example:

   > The order API returns 405 for ORD-1001 instead of confirming it. Start the application in debug mode, find the
   > root cause with the debugger and give me a short conclusion. Do not edit any files.

The **Agent Debug Recorder** tool window opens and follows the agent. When the agent (Claude) answers, the report is written and
IntelliJ shows *Debugging report written* with **Open report**.

<details>
<summary>What Set Up changes, and what it does not</summary>

- The dialog starts with **Set Up will:**, three lines for the hooks, the skill and the private token (a tick when
  nothing is needed), then the options. **Exact changes** lists every change, folded until you open it.
- It writes the project's **personal** Claude Code settings, `.claude/settings.local.json`, after showing every change.
  It adds only its own hook entries; everything else in the file stays. Running it again changes nothing.
- The entries hold a private token. The setup keeps the file out of git (`.git/info/exclude`); if git already tracks
  the file, the setup refuses.
- The hooks cover IntelliJ's MCP tools and these Claude Code tools: `Bash`, `PowerShell` and `Monitor` (commands),
  `Read`, `Grep`, `Glob` and `LSP` (reading code), `Edit`, `Write`, `MultiEdit` and `NotebookEdit` (changing code), and
  `Skill`. Other tools (web, subagents, other MCP servers) are not
  sent. After an update that adds tools, Set Up shows "update" once; run it again.
- It also adds a Claude Code skill, `.claude/skills/agent-debug-recorder/SKILL.md` (on by default; named `intellij-debugging` before 0.5.10). It tells the agent how
  to wait for a slow debug launch (IntelliJ builds first, and the agent's call can time out) instead of launching
  twice, and how long to wait for the started program to be ready (5 minutes each by default), never with a fixed
  sleep. The skill holds no token and may be committed. A skill you edited is never changed or removed.
- **Show tokens and cost** is off until you tick it. It adds Claude Code's telemetry settings to your **own** Claude Code
  settings (`~/.claude/settings.json`), so it applies to all your projects; the data goes only to this IDE (127.0.0.1).
- **Remove Agent Recording Setup (Claude Code)…** takes only the recorder's entries and skill out again.
  **Copy Agent Recording Hooks (Claude Code)** copies the entries, to add them to a settings file yourself.
- Claude Code itself is not changed.
</details>

## What you get

- **Live view** (tool window, **Open in Editor**, **Open in Separate Window**), in tabs: Timeline, Communication and
  Call Log, Runtime Sequence, Prompt, Changes & Validation, Conclusion, Overview; or everything on one page. It follows IntelliJ's light or
  dark theme.
- **Who did what:** each row has a coloured bar and a label (debugger, breakpoint, logpoint, pause, command, code,
  IntelliJ) and names its source ("Agent (Claude) ran: …", "IntelliJ: …"). Breakpoints are in IntelliJ's red; a
  logpoint says it doesn't pause.
- **Fix and verify:** the agent's answer, written to the debugging skill's headings, answers three questions: why did
  the bug happen, what should I change, and how can I check that the change works. The fix and test are the agent's
  suggestions, not verified by the report; the requests to reproduce the problem are as recorded. In the live view,
  `File.java:line` opens the file in IntelliJ.
- **Every step of the agent:** IntelliJ's debugger calls with plain titles ("Set breakpoint ConfirmationService.java:29"),
  their arguments and results, how long each took, shell and PowerShell commands, and the code the agent read with
  Claude Code's own tools. Calls made through IntelliJ's router mode
  (`execute_tool`) are shown as the tool they run.
- **Every pause:** class, method, line and thread, the call stack (up to 20 frames) and the variables of the top frame,
  read from the running JVM without calling your program's code.
- **The state of the agent:** working, running a command, waiting for the program to stop, waiting for your
  permission, answered.
- **Reports:** one self-contained HTML file per investigation in `debug-reports`, with a replay of every step. The tool
  window lists the newest ones (**Recent reports**); **Open Reports Folder** opens the folder. Add `debug-reports/` to
  `.gitignore` if you do not want to commit them.
- **Settings** (Settings > Tools > Agent Debug Recorder): recording on or off for the project, the debugging skill, how
  long the agent waits for a slow launch and for the program to be ready, and whether it builds the project before
  debugging.

## Turning recording off

| To stop | Do this | What happens |
|---|---|---|
| One recording | **Stop Recording** (the red ■ in the tool window's title bar and in the live view) | The recording ends now and its report is written. The agent keeps working; your next prompt starts a new recording |
| Recording in a project | Settings > Tools > Agent Debug Recorder > untick **Record agent debugging in this project** | Nothing is recorded, and the debugging skill is turned off for this project (`skillOverrides` in `.claude/settings.local.json`), so the agent debugs as it would without this plugin; start Claude Code again for it to apply. Turning it on puts the skill back as it was. The tool window says *Recording is turned off* with **Turn on**. Kept across restarts |
| The hooks in a project | **Remove Agent Recording Setup (Claude Code)…** | Claude Code no longer calls the recorder for that project. The hooks and the recorder's settings are taken out, and the debugging skill is deleted; if you edited the skill, you choose whether to keep it or delete it too. The settings file itself, `debug-reports` and the tokens-and-cost setting (in your user settings, for all projects) stay |
| The plugin | Settings > Plugins > Agent Debug Recorder > **Uninstall** | Its setup is taken out of every open project (hooks, the recorder's settings, the unedited debugging skill) and tokens and cost are turned off; reports and an edited skill stay. Projects that are not open keep their setup: run *Remove Agent Recording Setup* there first. **Disable** changes nothing: run *Remove Agent Recording Setup* first, otherwise Claude Code shows "hook failed" for every call there |

## Privacy and safety

- **Nothing is sent over the internet.** The plugin has no account and no usage statistics, and its author receives no data.
  Claude Code talks to its own service as it does without this plugin.
- **Reports stay on your machine.** They contain what you debugged: class and file names, variable values, command
  lines and the agent's messages. Tool arguments whose names look secret (password, token, secret, API key,
  authorization and similar) are shown as `******`; other values, including variables at a pause, are not. Read a
  report before you share it outside your team.
- **Listening only.** The recorder never changes your program, your breakpoints or IntelliJ's settings.
- **The hook receiver** listens on 127.0.0.1 only and accepts only requests with the private token from the setup. The
  token is in `.claude/settings.local.json`; do not paste it into chats or issues. Set Up writes the same token each
  time (a way to replace it is planned); it is accepted only from your own computer.
- **One thing is said to the agent:** when it starts to use IntelliJ's debugger without the debugging skill that Set Up
  wrote into the project, the receiver tells it once that the skill was not loaded, and sends one later debugger call
  back if it goes on without. Both are steps in the Timeline. To turn it off: registry key
  `agent.debug.recorder.skill.reminder`, or recording off.
- **Receiver off:** registry key `agent.debug.recorder.receiver.enabled` (Help > Find Action > Registry), then restart.
- **Capture files** for diagnosing the recorder are off by default (registry key `agent.debug.recorder.capture.hooks`).
  When on, each hook event is kept in `debug-reports/capture`, with your home folder written as `~`; tool inputs and
  results are kept as they are.

## Updating

With the repository from [Install](#from-github-with-updates-recommended), accept IntelliJ's update and restart the
IDE; otherwise install the newer zip. Then restart running Claude Code sessions. If a release note says so, run **Set
Up Agent Recording (Claude Code)** once more in your projects.

## Troubleshooting

| Problem | What to do |
|---|---|
| Claude Code shows `ECONNREFUSED 127.0.0.1:<port>` for IntelliJ's tools | IntelliJ's MCP server is off or its port changed: open the MCP Server settings, enable it, **Auto-Configure** Claude Code again, restart Claude Code |
| `/mcp` shows `idea ✗`, or IntelliJ reports a port mismatch (for example 64342 and 64343) | Two IntelliJ IDEA windows from different installations or sandboxes are running (for example your IntelliJ and a test IDE), each with its own MCP port, and Claude Code holds one address. Close the other IntelliJ, or **Auto-Configure** Claude Code again in the IntelliJ you use, then `/mcp` > Reconnect or start a new `claude` session |
| Claude Code shows "hook failed" or "hook error" | The project's hooks point at an old recorder (after an IDE restart or update): run **Set Up Agent Recording (Claude Code)** again and restart Claude Code. With the plugin disabled: Remove the setup |
| The agent works but nothing is recorded | Set Up done for this project? The agent (Claude) started in the project folder? Recording turned on (tool window)? A prompt is needed: debugging without one is not recorded |
| Claude cannot run `curl` or other commands on Windows | Install Git for Windows; Claude Code needs it for its shell |
| The agent launches the program twice or gives up while IntelliJ builds | Install the debugging skill (Set Up, or Settings > Tools > Agent Debug Recorder) and raise the minutes to wait |
| The agent stops before the program is ready ("not ready within …") | Raise "Wait for the program to be ready" (Settings > Tools > Agent Debug Recorder) and update the skill; a time limit written in your prompt takes its place |
| "The live view needs the embedded browser (JCEF)" | This IntelliJ has no embedded browser; reports are still written to `debug-reports` |
| Agent Debug Recorder not found when you search the Plugins page after adding the repository | Check the URL (Manage Plugin Repositories), close and reopen Settings; behind a proxy, install from the zip |
| No report after a conversation | Nothing was debugged in it; a conversation without debugging writes no report |

## Uninstall

1. In each project you set up: **Tools > Agent Debug Recorder > Remove Agent Recording Setup (Claude Code)…**
2. **Settings > Plugins**, select **Agent Debug Recorder** under **Installed** > the arrow next to **Disable** >
   **Uninstall**, restart the IDE.
3. Optional: remove the repository URL under **Manage Plugin Repositories…**

## Feedback and issues

Found a bug or have an idea? Open an issue on
[GitHub Issues](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/issues). Attach a report only after
checking it holds nothing private, and never the token.

## Documentation

| For | Documents |
|---|---|
| Using the plugin | [Features](docs/user/features.md) (everything it does) · [Changelog](CHANGELOG.md) · [Releases](https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases) |
| Contributing | [Contributing and developer handbook](CONTRIBUTING.md) · [Feature-to-code map](docs/developer/feature-code-map.md) · [Handoff](docs/developer/handoff.md) · [Status and tracking](STATUS.md) · [Decisions](docs/developer/decisions.md) · [Local commands](docs/developer/local-commands.md) |
| AI coding agents | [AGENTS.md](AGENTS.md) (what to read first) · [Working agreement](docs/developer/working-agreement.md) |
| Design | [Branding](docs/design/branding.md) · [Research notes](docs/design/research/) |
| Testing and releases | [Testing](docs/testing/testing.md) · [Releasing](docs/release/releasing.md) |
| Shared with the Eclipse plugin | [Report module origin](report/ORIGIN.md) · Sister project: [Agentic Debugger for Eclipse IDE](https://github.com/j2eeexpert2015/agentic-debugger-for-eclipse) |

## License and trademarks

Licensed under the [Apache License, Version 2.0](LICENSE). Copyright 2026 Ayan Dutta; see [NOTICE](NOTICE).

The live view and the reports embed two fonts under the SIL Open Font License 1.1: Inter (Copyright 2016 The Inter
Project Authors) and JetBrains Mono (Copyright 2020 The JetBrains Mono Project Authors). Their licences are in
`report/src/main/resources/org/learningfromexperience/agentdebug/report/activity/fonts/`.

IntelliJ IDEA and JetBrains are trademarks of JetBrains s.r.o. Claude and Claude Code are trademarks of Anthropic.
GitHub is a trademark of GitHub, Inc. This project is not affiliated with or endorsed by any of them.

Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
