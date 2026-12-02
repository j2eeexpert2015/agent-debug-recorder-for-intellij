# Claude Code hook payloads: what Test B actually sent

Source: `debug-reports/capture/claude-hooks-2026-11-30.jsonl` (Test B, 30 Nov 2026, Claude Code in auto permission mode, IntelliJ MCP server `idea`, scenario 1 `BatchDiscountApp`). 30 events, one prompt, one Stop.

This note records facts seen on the wire. It feeds REC-6 (tool mapping), the Test B defect fixes and AR-01 (lifecycle). Nothing here is implemented yet.

## 1. Fields on every event

| Field | Seen | Use for us |
|---|---|---|
| `session_id` | same on all 30 | Claude conversation identity |
| `prompt_id` | same on all 30 | groups one prompt's work; new prompt = new id |
| `cwd` | project root | project routing (already used) |
| `hook_event_name` | yes | dispatch (already used) |
| `permission_mode` | `auto` | ignore |
| `transcript_path`, `scratchpad_dir` | contain the Windows user name | **never record or show** (privacy) |
| `effort` | `{"level":"medium"}` on tool events only | ignore |

## 2. Tool events

- `PreToolUse`: `tool_name`, `tool_input`, `tool_use_id`, `mcp_server {name, source}`.
- `PostToolUse`: same plus `tool_response` and **`duration_ms`**.
- `PostToolUseFailure`: same as Pre plus **`error`** (string), **`is_interrupt`** (boolean) and `duration_ms`. There is **no `tool_response`**.

Consequences:
1. **Failure text** comes from `error`. Our code looked at the response, which is why the report showed failed calls with no reason. Fix: read `error`, and mark `is_interrupt: true` as "interrupted by the user" rather than "failed".
2. **Duration** is sent by Claude Code (`duration_ms`). Use it and drop our own Pre→Post timing. Keep `PreToolUse` only to show a call as running.
3. **Server name** is sent as `mcp_server.name`. Prefer it over splitting `mcp__idea__…`; keep `ToolName` as the fallback.
4. **`tool_response` has two shapes**:
   - a JSON **string** (search_text, xdebug_*, get_run_configurations, get_debugger_status)
   - an **array of content blocks** `[{"type":"text","text":…}]` (read_file).
   `Steps.responseText` must handle both: parse the string as JSON when it is JSON, otherwise join the `text` blocks.
5. **Parallel calls**: two `read_file` calls had both Pre events before either Post (lines 4–7, 10–13). Matching by `tool_use_id` is required; arrival order is not call order.

## 3. Stop

`Stop` carries `last_assistant_message` (the agent's full conclusion, markdown, about 1.8 KB here), `stop_hook_active`, `background_tasks: []`, `session_crons: []`.

Use `last_assistant_message` as the step's conclusion text (Test B defect "Recording finished by you"). The 300-character redaction limit will cut it, so the report needs either a longer limit for this one field or a "conclusion" section. That is a change to the copied `report` module and must be listed in `report/ORIGIN.md`.

## 4. IntelliJ MCP tools seen

| Tool | Input seen | Response seen | Proposed kind |
|---|---|---|---|
| `search_text` | `q` | `{items:[{filePath,startLine,…}]}` | inspect code |
| `read_file` | `file_path`, optional `offset`, `limit` | text blocks | inspect code |
| `get_run_configurations` | none | `{configurations:[{name,description,…}]}` | inspect setup (not LAUNCH) |
| `build_project` | `timeout` | failed (timeout) | build |
| `xdebug_set_breakpoint` | `filePath`, `line`, `condition` | `{breakpointId, added{…, owner:"agent", condition, suspendPolicy}, lineText, message}` | breakpoint |
| `xdebug_list_breakpoints` | none | `{breakpoints:[…], totalCount, enabledCount}` | breakpoint (inspect) |
| `xdebug_start_debugger_session` | `filePath`+`line` **or** `configurationName`; `timeout` | failed (timeout) both times | launch |
| `xdebug_control_session` | `action` (`WAIT_FOR_PAUSE`), `timeout` | failed: "No active debug sessions…" | **by `action`**: wait / resume / step |
| `xdebug_get_debugger_status` | none | `{sessions:[]}` | inspect status |

Every input also carries `projectPath` (the project root): hide it in the report.

Not seen, because no session ever started for the agent: frames, variables, evaluate, step and resume actions. A rerun on a pre-built project is needed to capture them before the mapping is final.

Worth noting: IntelliJ's own breakpoint record says `owner: "agent"` for the agent's breakpoint and `owner: "user"` for the others. Whether the platform API exposes this to plugins needs research; if it does, the report could show who set each breakpoint without guessing.

## 5. The 60-second cut-off

| Call | `timeout` argument | Ended after |
|---|---|---|
| start_debugger_session (file + line) | none | 60.5 s |
| start_debugger_session (configuration) | 180000 | 60.2 s |
| build_project | 180000 | 60.0 s |

All three ended at about 60 s with the same text, "The operation timed out.", whatever `timeout` the agent passed. So the cap sits outside the tool's own argument. The Claude Code CLI's default tool-call timeout (`MCP_TOOL_TIMEOUT`) is about 28 hours, so the CLI default is not the likely source. More likely the cap is in the IntelliJ MCP server or its HTTP transport. Not confirmed; IntelliJ's `idea.log` at those times would show it.

Not our plugin's concern. For recordings, build first (Build → Build Project), then prompt.

Side effect to handle: after the agent gave up, IntelliJ may still have finished the launch. The pause in the Test B report ("Paused at BatchPricingService.unknown:11") then belongs to a session nobody was driving. The lifecycle (AR-01) must treat a debugger session that starts after a failed launch call as part of the same investigation, not as a new one.

## 6. Size and privacy

- Largest payload is about 3 KB. The 4 MB limit is far away.
- Payloads contain file contents and code (read_file). The raw capture stays out of git and stays off by default (decision D3).
- `transcript_path` and `scratchpad_dir` contain the OS user name. Do not record either.
