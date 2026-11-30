# Research: simpler Claude Code hook setup (REC-18, AR-08)

**Date:** 1 December 2026  
**Status:** Recommendation for the owner. Nothing implemented.  
**Problem:** today the user copies the hook configuration from the Tools menu, pastes it into `.claude/settings.local.json` by hand, and must keep that file out of git. Ayan: too complicated for students.

## 1. What the official sources say

**Claude Code** ([hooks reference](https://code.claude.com/docs/en/hooks), [settings](https://code.claude.com/docs/en/settings), [plugin manifest](https://code.claude.com/docs/en/plugins-reference)):

1. Hooks can be defined in:
   - `~/.claude/settings.json` (all your projects)
   - `.claude/settings.json` (one project, shared)
   - `.claude/settings.local.json` (one project, personal, kept out of git)
   - managed settings
   - a Claude Code plugin's `hooks/hooks.json`
   - skill or subagent frontmatter

   Hooks from these places merge rather than replace each other.
2. HTTP hooks have `url`, `headers`, `allowedEnvVars` and `timeout`.
   - Environment variables can be inserted **only into header values**, and only those listed in `allowedEnvVars`.
   - Insertion into `url` is not documented.
   - Plugin placeholders such as `${CLAUDE_PLUGIN_ROOT}` and `${user_config.*}` are documented for command hooks, not for HTTP hooks.
3. Claude Code watches its settings files and applies hook changes to a running session **without a restart**.
4. When **Claude Code itself** first writes `.claude/settings.local.json`, it adds the file to the global git excludes. A file created by anyone else must be excluded from git separately.
5. Plugins are installed with `/plugin install` from a marketplace, and can ask the user for values (`userConfig`). Those values reach command hooks, not HTTP hooks.

**JetBrains precedent:** IntelliJ IDEA's own MCP Server settings (2025.2 and later, including 2026.2) have a *Clients Auto-Configuration* section. *Auto-Configure* writes the IDE's server address into the configuration file of Claude Code, Copilot CLI, Codex and other clients ([IntelliJ IDEA help: MCP Server](https://www.jetbrains.com/help/idea/mcp-server.html)). So an IDE writing an agent's own documented configuration file, when the user clicks a button, is the pattern JetBrains itself ships.

## 2. Options

| | A. One-click setup from our plugin (recommended) | B. A Claude Code plugin (marketplace) | C. Clipboard (today) |
|---|---|---|---|
| User steps | Click **Tools → Agent Debug Recorder → Set Up Claude Code**, confirm | Add a marketplace, run `/plugin install`, then still supply port and token | Copy, open file, paste, keep it out of git |
| Port and token | Written for the user | A plugin can't give an HTTP hook a per-user port. It needs a fixed port, plus the token in an environment variable that only reaches Claude started from IntelliJ's terminal | Pasted by hand |
| Works with Claude in an outside terminal | Yes | Only with extra steps | Yes |
| Official mechanism | Claude Code's documented settings file; same pattern as IntelliJ's Auto-Configure | Claude Code's documented plugin system | Same file as A |
| Also fits Copilot later | Yes: Copilot's hooks are also project files (`.github/hooks/*.json`) | No | Yes |

B is the right tool for distributing hooks with fixed values, but our hook needs a per-user port and token, which plugins can't pass to HTTP hooks. Revisit B only if Claude Code adds variables to HTTP hook URLs.

## 3. Recommended design (option A)

- **Set Up Claude Code** (Tools menu and tool window):
  1. A dialog shows the target file (`<project>/.claude/settings.local.json`) and exactly which entries will be added.
  2. On confirm, the entries are merged into the file. Everything else in the file stays untouched.
  3. If the file is new, `.claude/settings.local.json` is added to the repository's own `.git/info/exclude`. This is git's standard per-clone ignore file, which is never committed, so `.gitignore` is not changed.
- **Our entries are recognisable**: they are the hook entries whose URL path is `/agent-debug-recorder/hook`. Only those are ever changed or removed.
- **Remove Claude Code Setup**: deletes only our entries.
- **Self-repair**: the port and token are already kept across IDE restarts. If the port must change because another program took it, the plugin offers *Update setup* in a notification. It never rewrites the file silently.
- **Safety**:
  - Invalid JSON in the existing file → nothing is written; the user is told.
  - A write is atomic (write to a temporary file, then replace).
  - The token stays in the personal, git-excluded file, as today.
- **Status**: the tool window shows "Claude Code: set up / not set up / needs update" for the project.
- **Tests**:
  - Unit: merge, keeping other content, removal, invalid JSON, repeat setup changing nothing, the port-change update.
  - Component: real files in a temporary project, including the git exclude.
  - UI test: the menu action (UI-xx).
- **Copilot later** reuses the same service with Copilot's own documented file.

## 4. What this needs from the owner

1. **Change one working-agreement rule.** `docs/working-agreement.md` currently says the plugin "never edits agent configuration files (the user pastes hook settings himself)". Proposed wording:
   > The plugin edits an agent's configuration only when the user clicks a setup or remove action, only in that agent's documented settings file, shows the change before writing, and only ever changes its own entries.
2. **Place it in v0.3** as the first feature after the M0 test setup. The clipboard action stays as a fallback.

## 5. Not chosen, and why

- **Writing to `~/.claude/settings.json` (all projects):** fewer clicks, but every project on the machine would send hook calls to the recorder, even when IntelliJ is closed or the project isn't open. Could be offered later as an explicit second choice.
- **Injecting variables into IntelliJ's terminal:** only covers Claude started inside IntelliJ, and on its own still leaves the URL problem.
