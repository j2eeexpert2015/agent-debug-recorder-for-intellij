# IntelliJ's router mode and the recorder (REC-87, 3 Dec 2026)

## What router mode is

From IntelliJ IDEA 2026.2, the MCP server can list a single tool, `execute_tool`, instead of the debugger tools. The
debugger tools are marked "Router-only" by default; the mode is turned on in **Settings | AI | MCP Server | Exposed
Tools > Enable router-only mode**. The agent then reaches every debugger tool through `execute_tool` and learns the
commands from IntelliJ's bundled **ij-debugger** skill (Settings | AI | Skills, installed for Claude Code as "Claude
Agent (Global)" into `%USERPROFILE%\.claude\skills\ij-debugger\`; needs the AI Assistant plugin).

Sources: JetBrains help, "Agentic debugging" (https://www.jetbrains.com/help/idea/agentic-debugging.html) and
"MCP Server" (2026.3), read 3 Dec 2026.

## The command format (from IntelliJ's source)

`intellij-community`, `plugins/mcp-server/src/com/intellij/mcpserver/toolsets/general/UniversalToolset.kt`
(checkout of 30 Nov 2026):

- `execute_tool(command: String)`: "Command-line string with tool name and arguments".
- The command is split by `ParametersListUtil.parse(command, keepQuotes = false, supportSingleQuotes = true)`: blanks
  separate words, double or single quotes group, a backslash before a quote makes it a plain quote, other backslashes
  stay (Windows paths survive).
- First word: the tool's name (direct and router-only tools). Then `--name value` pairs; anything else is refused
  ("Invalid argument format").
- Values are converted by the tool's parameter schema: boolean, integer/number, array and object (JSON text);
  anything else is a string. Required parameters missing → "Missing required parameters: ...".
- The result is `McpToolCallResult.toString()`: the text blocks of the tool's result joined, so the same text the tool
  returns directly; structured content is not passed on.
- A failure is `mcpFail("Tool execution failed: " + result)`, where a failed result prints as `[error]: <text>`. An
  unknown tool fails with "Tool 'x' not found. Available tools: ..." (the whole list).

So Claude Code's hooks carry `tool_name = mcp__idea__execute_tool` and `tool_input = {"command": "xdebug_... --a b"}`
(possibly with `projectPath`), and a failure's `error` text contains the router's prefix.

## What the recorder does (v0.3-39)

`RouterCall` reads an `execute_tool` call as the tool it runs before anything else looks at it: name
`mcp__idea__<tool>`, the arguments from the command (values by their look: true/false, whole numbers, JSON arrays and
objects; the recorder does not know the schemas), `execute_tool`'s own `projectPath`, and the error without the
router's prefix. Titles, kinds, the launch-timeout lines, breakpoint changes seen during the call, "worth a report" and
the diagram then work as for direct calls. The call's details add "Called through: execute_tool (IntelliJ IDEA's router
mode)" and the command as written. A call whose command cannot be read stays an `execute_tool` step (OTHER), never
lost.

The project's skill (`.claude/skills/intellij-debugging/SKILL.md`) names the tools as listed directly; since v0.3-39 it
says that in router mode they are called through `execute_tool` with the tool name and parameters as the command. An
unedited skill written by an earlier version is updated by Set Up.

## Still to confirm by hand

The format comes from IntelliJ's source of 30 Nov 2026, not yet from a capture. A capture run in router mode
(`docs/testing/testing.md`, "By hand for v0.3-38") confirms what Claude Code sends: whether `tool_input` holds only `command`,
how `tool_response` looks for a routed call, and the exact `error` text.
