# Launch timeout and IntelliJ's launch pipeline (2 Dec 2026)

Ayan's question (2 Dec 09:04): while Claude debugs, IntelliJ builds and the launch call times out. Is that the sandbox,
our plugin, or a known issue? ChatGPT reviewed our handoff (`agent-debug-recorder-build-launch-handoff.pdf`). Ayan then
decided (09:51) to make the launch pipeline **visible** in the live view and the report, and to keep the plugin
**passive**: no changes to tool arguments, no approvals, no builds or launches started by the recorder.

## 1. Two independent timeouts

| Timer | Where | Default | Changed by |
|---|---|---|---|
| IntelliJ's tool wait | `xdebug_start_debugger_session` waits for the session to start | 60000 ms (JetBrains MCP Server docs: "Timeout in milliseconds to wait for the debug session to start. Default: 60000") | The call's `timeout` argument |
| Claude Code's request timer | Each request to an HTTP or SSE MCP server, until its first response byte | The greatest of 60 s, that server's tool timeout and `MCP_TIMEOUT` (Claude Code MCP docs, "Time limits on MCP tool calls") | A per-server `timeout` in Claude Code's MCP configuration, or `MCP_TOOL_TIMEOUT`; the user's setting, not ours |

**Evidence from Ayan's run (report `Investigation-v2.html`, 1 Dec, sandbox):**

| Call | `timeout` asked for | Ended after | Error |
|---|---|---|---|
| 1st `xdebug_start_debugger_session` | none (IntelliJ's 60 s) | 62.3 s | The operation timed out. |
| 2nd `xdebug_start_debugger_session` | 180000 ms | 69.5 s | The operation timed out. |

The second call ended long before the 180 s it asked IntelliJ for, with the same error. That fits Claude Code's own
request timer (60 s unless raised) and not IntelliJ's tool wait. **Not proven:** the transport Claude Code uses for the
`idea` server (HTTP/SSE or stdio through a proxy) was not recorded; `claude mcp get idea` shows it. Raising the timeout
in the tool's arguments alone would not have helped in that run. This is why option B (the plugin rewriting the
argument) is dropped: it would change only the first timer.

When IntelliJ's wait expires, the launch is not cancelled (JetBrains: for the run tool "If the timeout expires, the
process keeps running in the background"); in Ayan's run the session started 223 s after the call failed.

## 2. What IntelliJ 2026.2 does between the request and the session (verified in source, tag `idea/262.12573.28`)

`ExecutionManagerImpl`:

1. `processStartScheduled(executorId, env)` on `ExecutionManager.EXECUTION_TOPIC`.
2. `compileAndRun`: the run configuration's Before launch tasks run on a pooled thread, in order. If one returns false
   or is cancelled, the launch is cancelled (`processNotStarted`).
3. `doRun`: a configuration that is not dumb-aware **waits for indexing to end** (`DumbService.runWhenSmart`).
4. `processStarting(executorId, env)`, then `processStarting(…, handler)` and `processStarted(…, handler)`.
5. On an error: `processNotStarted(executorId, env, cause)`.

`CompileStepBeforeRun` (the Before launch "Build") runs the build through `ProjectTaskManager` with
`new ProjectTaskContext(EXECUTION_SESSION_ID_KEY.get(env), configuration, env.isAutoTriggered())`: the build's context
carries the **launch's execution id** as session id, and the run configuration. That is the link between a build and its
launch. `ProjectTaskListener.TOPIC` (project level) sends `started(ProjectTaskContext)` and
`finished(ProjectTaskManager.Result)` (`isAborted()`, `hasErrors()`, no counts). Builds delegated to Maven or Gradle go
through the same project task manager.

`DumbService.DUMB_MODE` (project level): `enteredDumbMode()`, `exitDumbMode()`.

## 3. What we use and what we do not

| API | Used | Why |
|---|---|---|
| `ExecutionListener` (`processStartScheduled`, `processStarting`, `processStarted`, `processNotStarted` with cause) | Yes | Public, stable, project listener |
| `ProjectTaskListener` | Yes | Public; links by execution id; covers delegated builds |
| `DumbService.DumbModeListener` | Yes, only while a launch waits | A launch can wait for indexing |
| `CompilationStatusListener` (error and warning counts) | No | Java plugin only, IntelliJ's own builder only, no link to a launch (its own javadoc points to `ProjectTaskListener`); counts could be attributed to the wrong build |
| `BuildProgressListener` via `BuildViewManager.addListener` | No | `@ApiStatus.Experimental`; would give build messages and progress. A candidate later, if Ayan wants it |

## 4. What is shown

- Steps that open when IntelliJ starts something and close when it ends: "IntelliJ launch: App (Debug)", "Build before
  launch: App" (linked by execution id; "by the run configuration's name only" when IntelliJ gave no id; otherwise
  "Project build" or "Project build observed during a launch", never attributed), "Indexing (IntelliJ updating its
  indexes)". Each says what IntelliJ reported and the measured time. "IntelliJ reports no progress or error counts for
  this build here."
- Claude's failed launch call: the timeout it asked for (or none, and IntelliJ's documented 60 s), how long it took
  ("…, before the timeout it asked IntelliJ for" when it ended earlier), and what IntelliJ was still doing then.
- The live view, while a launch is under way: a status block (Claude, IntelliJ, Build, Indexing, Debugger, Last event)
  with the page's own clocks; "no further progress reported" instead of a made-up percentage. A tool timeout does not end
  the build's step.
- The same steps in the report; steps still open when the investigation ends are closed as "Still in progress when the
  investigation ended."

## 5. Confirmed in Ayan's run (2 Dec 2026, 10:58, sandbox, v0.3-31)

- `claude mcp get idea`: `Type: http`, URL `http://127.0.0.1:64342/stream`, user config.
- Claude's launch call asked IntelliJ for `timeout: 90000` and ended after **1 min 0 s** with "The operation timed
  out.", while IntelliJ's Before launch build was still running (59 s); the build took 1 min 17 s, the session started
  18 s after the call ended. So the call was ended by **Claude Code's 60 s request limit** for an HTTP server, not by
  IntelliJ's wait.
- Nothing failed: IntelliJ went on, Claude checked the debugger status and continued.

Decided (Ayan, 11:00-11:07): Claude Code's limit is not changed by us. The project skill (v0.3-32,
`.claude/skills/intellij-debugging/SKILL.md`) tells Claude to check the status every 15-20 s for up to N minutes
(default 3) after a timeout and never to launch twice. Optional, by hand: a per-server `timeout` on the `idea` entry
(`claude mcp add-json idea "{\"type\":\"http\",\"url\":\"http://127.0.0.1:64342/stream\",\"timeout\":300000}" -s user`)
for projects whose builds regularly take longer than a minute.

## 6. Still open

- Application readiness (Spring Boot "Started … in N s") is not the debug session; not claimed.
- Real Before launch builds are not covered by the automatic tests: IntelliJ's test framework skips compiling before a
  run (`ExecutionManagerImpl`: unit test mode). Checked by hand in a run.
