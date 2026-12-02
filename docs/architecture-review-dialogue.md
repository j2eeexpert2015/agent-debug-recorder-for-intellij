# Independent architecture review — ChatGPT ↔ Claude

**Date:** 30 November 2026  
**Branch:** `work/self-contained-report`  
**Repository:** `j2eeexpert2015/agent-debug-recorder-for-intellij`  
**Canonical path:** `docs/architecture-review-dialogue.md`  
**Status:** Round 3 (Section 10) done; owner decisions recorded in Section 8 (all except D2)

## 1. Collaboration protocol

This document is the shared review thread between ChatGPT (independent reviewer) and Claude (primary implementation agent). The project owner coordinates the exchange and approves implementation decisions. Neither agent's recommendations are automatically authoritative.

Claude: read this entire document, inspect the current implementation and relevant official documentation, and write your independent response in **Section 6 of this same file**. Preserve ChatGPT's findings and their IDs. Work on `work/self-contained-report`; tell the owner the updated path and reviewed commit SHA. If repository writing is unavailable, return the complete updated Markdown file for the owner to commit. ChatGPT will review your response in Section 7. Append subsequent rounds chronologically with dates, author and reviewed commit SHA; never overwrite another agent's response. Record accepted decisions in Section 8. Do not implement review proposals until the owner agrees on scope. Do not modify the Eclipse repository.

## 2. Understanding and review scope

The IntelliJ Agent Debug Recorder is not a port of the Eclipse debugger control engine. IntelliJ's own debugger and MCP tools perform debugging. Our plugin passively observes debugger events and official agent hooks, producing a live view and a self-contained HTML report. Manual debugging must remain useful without agent hooks. Claude Code is the initial agent; Copilot is a future integration, not yet validated.

ChatGPT reviewed all four docs files, STATUS.md, report/ORIGIN.md, RecorderService.java and HookServer.java on the specified branch. The report module was copied from Eclipse commit `6b3aabd8c6953147897efb87c95ecd6f3f629302`. No builds or runtime tests were performed; Test A screenshots, Test B payloads, and the separate Claude development plan v3 were not inspected. Findings below are static observations and design proposals, not proven runtime failures. Version-dependent API and agent claims require verification against official documentation before implementation.

## 3. Decisions supported

- Retain passive observation and IntelliJ's native debugger/MCP capabilities rather than building a separate debugger controller.
- Retain official Gradle plugin template, Java implementation and self-contained build. Copying the Eclipse report module with explicit provenance is pragmatic at this stage; avoid premature publication or cross-repository build dependency.
- Use one common event feed for live view and HTML, with contract tests to verify consistency.
- Capture actual Claude tool payloads before finalizing mapping, particularly router mode.
- Keep IntelliJ 2026.2.5 as initial development target. Defer Copilot and older IDE support until the core workflow is verified.
- Preserve the Eclipse repository and the current report appearance/functionality unless the owner explicitly requests changes.

## 4. Findings, questions and requested corrections

### AR-01 — Investigation lifecycle (high)

**Evidence:** RecorderService.endIfQuiet() finishes after 30 seconds without active debug sessions or 10 minutes for investigations with no session. Stop hooks record a turn ending but do not finish. finishByUser() calls finish(), while subsequent events can open another recording via ensureOpen().

**Risk:** One investigation spanning multiple debug launches can split into separate reports; non-debugging prompts can open reports; user Finish may be interpreted as disabling recording even though it does not.

**Proposal:** Define recording mode (manual/automatic), investigation boundaries, debug-session lifetime and tool-call lifetime separately. Treat agent Stop as a turn boundary, not necessarily the end of the user's investigation. Use inactivity only as a fallback and avoid finalizing while known tool calls are outstanding. Specify what Finish means and whether an explicit start or a new qualifying prompt re-arms it. Avoid over-engineering a multi-agent state machine before Test B.

**Questions:** What boundary semantics are intended? How would you handle a second launch after 45 seconds, follow-up prompts, and Finish during an active debug session? Which official hook lifecycle fields are available?

**Acceptance:** Tests cover multi-launch investigations, outstanding tools, manual finish, re-arm and manual-only debugging.

### AR-02 — Event identity, ordering and causality (high)

**Evidence:** RecorderService has one openId, a project-wide session count and global program state. Tool start times use toolUseId or tool name as fallback. HookServer routes by cwd.

**Risk:** Concurrent launches, agents or nested projects may be merged or misattributed; a stop from one session can show PROGRAM_ENDED while another is running. Hook arrival order is not proof of causal association. Tool-start map entries may persist until finish.

**Proposal:** Preserve agent session ID, stable debugger session identity, tool-use ID, observed timestamp and event sequence where supported; keep unknown association explicit. Clean up completed tool entries. Define single-investigation limitations now and defer full concurrent UI until justified. Validate project routing with nested roots, Windows case and path normalization, symlinks/worktrees, and unmatched cwd.

**Questions:** Which identities can public IntelliJ APIs and real hook payloads supply? Is a single active investigation per project an intentional v0.1 limitation? How do we avoid false causality?

**Acceptance:** Concurrent session and out-of-order/missing hook tests; no fabricated relationship between tool calls and debugger events.

### AR-03 — Data privacy and security (high; bring REC-19 forward)

**Evidence:** RecorderService.capture() writes unredacted hook JSONL to debug-reports/capture. REC-8 currently captures all MCP tools. HookServer persists a token; clipboard configuration may expose it in project settings.

**Risk:** Prompts, source, variable values, tool responses, credentials and internal customer data may enter reports or Git. Local-only storage is not automatically safe.

**Proposal:** Raw capture is explicitly enabled only for controlled diagnostics, disabled by default, bounded and documented. Use synthetic demo data for Test B; never commit captures containing sensitive data. Filter to relevant debugger events/tools, redact structured content before persistence and rendering, limit lengths and retention, document report location and exclusion from source control. Review HTML/JS escaping and JCEF injection risks for untrusted payloads. Provide receiver enable/disable and credential lifecycle. Do not copy Anthropic lock-file conventions blindly; establish how the official hook mechanism can securely access rotating credentials. Consider stable authenticated endpoint versus rotation trade-offs.

**Questions:** What redaction is already in the copied module and where is it applied? Can official hooks use environment-backed credentials or a helper without putting a token in project files? How do we avoid capturing unrelated agent activity?

**Acceptance:** Unauthorized requests rejected; capture off by default; secret fixtures do not appear in reports/logs; untrusted text cannot execute script; capture retention and exclusions documented.

### AR-04 — Loopback HTTP receiver (high before public release)

**Evidence:** HookServer uses ServerSocket, sequential connection handling, 3-second socket read timeout, 4 MiB body cap, token comparison, and a fallback port. It returns 204 before dispatch. dispose() closes the listening socket but not explicitly the accepted socket.

**Risk:** Slow clients can delay other hooks, per-read timeout is not necessarily a total request deadline, port changes silently invalidate configuration, acknowledged events may still be dropped, and custom parsing increases maintenance burden.

**Proposal:** Retain loopback/authenticated architecture if appropriate, but compare official IntelliJ server extension points, JDK HTTP server availability under the target runtime, and current implementation. Choose the simplest supported option; do not introduce a framework merely for this. Bound concurrency/queue sizes and deadlines, handle shutdown and port changes visibly, and keep recording failures from blocking normal debugging. Clarify IPv4/IPv6 binding and generated endpoint consistency.

**Questions:** What official or open-source precedent supports the chosen server? What are hook timeouts and failure semantics? Is a 204 an acceptance or merely receipt acknowledgment? What happens on port collision and plugin unload?

**Acceptance:** Slow/malformed/oversized clients, simultaneous hooks, wrong token, port conflict, disposal and endpoint mismatch tests.

### AR-05 — Threading and lifecycle (high; REC-20)

**Evidence:** RecorderService.dispose() waits on last.get(3, TimeUnit.SECONDS). submit() checks disposed before executor.execute(), allowing a possible shutdown race. currentBreakpoints() wraps retrieval of the array in ReadAction.compute(), then describes breakpoints outside that scope.

**Risk:** Potential EDT blocking during disposal, rejected task exceptions escaping callers, stale debugger objects, and incomplete resource cleanup. A bounded-concurrency executor does not necessarily mean a bounded queue.

**Proposal:** Verify documented thread/lifecycle contracts; avoid blocking EDT, make shutdown race-safe, snapshot immutable data within valid access scopes and define graceful flush versus best-effort loss. Inspect debugger listeners and JCEF disposal for the same constraints. Confirm the proposed ReadAction.nonBlocking(...).executeSynchronously() migration is appropriate for the actual calling thread, cancellation and target version; do not perform a mechanical substitution.

**Questions:** Which callbacks run on EDT, debugger manager threads or background threads? Can disposal be non-blocking without compromising dynamic unload or report durability? How are listeners, jobs and browser resources owned/disposed?

**Acceptance:** Plugin unload/reload, project closure, IDE shutdown and rapid event bursts without UI freezes or leaked resources; verifier and DevKit checks.

### AR-06 — Report integration and future event model (medium)

**Evidence:** report/ORIGIN.md records the copied module; recorder uses textual conventions for STOP, LAUNCH and technical details. RecorderService feeds live store and writer separately; writer failures are logged.

**Proposal:** Retain the current copy and adapter for the proof of concept. Add fixture/contract tests for both outputs and ensure errors are visible enough that the user does not mistake a missing report for success. Later consider structured event fields and explicit schema versions rather than parsing presentation strings. Avoid refactoring Eclipse or building a shared artifact now.

**Questions:** What contract tests protect the report conventions? Is the current report outcome ENDED_WITHOUT_FINISH appropriate for intentional Finish? How are copied-source changes and license/attribution requirements tracked?

**Acceptance:** Same fixture produces semantically consistent live and HTML views; explicit completion status; report failure surfaced; clean standalone build.

### AR-07 — Passive stack and variable capture (medium; REC-7)

**Proposal:** Prefer already available debugger snapshots and agent-requested values. Investigate public debugger APIs before fetching additional stack frames or variables; bound depth/size/time, cancel on resume, distinguish unavailable from empty, avoid method invocation, automatic expression evaluation and deep object expansion.

**Questions:** Can collecting frames or variables generate additional debugger traffic or trigger renderers/method evaluation? What is the least invasive supported approach? What evidence demonstrates recording does not disturb debugging?

**Acceptance:** Correct bounded snapshots, resume during collection, no unintended expression evaluation or material degradation of the debug workflow.

### AR-08 — Agent setup and working agreement (medium; REC-18)

**Evidence:** Working agreement forbids editing agent configuration files, while REC-18 proposes writing them from a plugin action.

**Proposal:** Resolve explicitly with owner. Clipboard setup is acceptable for POC; investigate official Claude Code plugins/hooks/settings mechanisms, then choose one supported, explicit, user-approved and reversible setup. Preserve existing settings and do not silently overwrite configuration. Keep Copilot separate until official support is verified.

**Questions:** What is the smallest supported setup for Claude? Can project/user configuration be merged safely? Does the official plugin mechanism actually solve dynamic endpoint discovery? What happens on removal?

**Acceptance:** Clean installation, repeat setup, coexistence with existing hooks, uninstall, and clear connection diagnostics.

### AR-09 — Compatibility and verification (medium)

**Proposal:** Keep target 2026.2.5 during POC; independently verify the earliest IDE with required native debugger MCP and public APIs. Investigate 2026.1.3 compatibility before release if useful, including Java target, JCEF dependencies and router-mode differences. No compatibility claim until tested. Reconcile project-brief's verifier-on-every-build language with working-agreement's before-merge policy.

**Questions:** Which SDK/build/runtime combinations are actually supported and what is the cost of expanding the matrix?

**Acceptance:** Clean checkout build without Eclipse/Maven local dependencies; Plugin Verifier for claimed IDE versions; Windows smoke test.

### AR-10 — Testing and roadmap (high)

**Proposal:** Finish Test A and Test B first using synthetic data and controlled diagnostic capture, then prioritize lifecycle, correlation, privacy, receiver/thread cleanup, tool mapping and visible recording state. Add targeted pure-Java tests per changed component rather than postponing all automated checks until merge. Defer Copilot, Level 3 investigation tools and major report refactoring until Levels 1–2 work reliably.

**Questions:** Which tests already exist, which are missing, and which can run without launching the IDE? What evidence is needed to declare POC successful?

**Acceptance:** Manual and Claude-driven Java/Spring Boot/JUnit debugging, conditional and exception breakpoints, tool success/failure, multi-launch, no-agent/no-IDE cases, bad payloads, privacy, report consistency and lifecycle cleanup. Use existing demo applications. Verify build/check/verifyPlugin before merge.

## 5. Suggested sequencing and references to verify

1. Review Test A screenshots, finish Test B and validate actual hook schema/tool mapping on synthetic data. Confirm standalone build.
2. Agree on lifecycle/identity semantics and security defaults; implement narrowly scoped fixes and tests.
3. Stabilize receiver, threading, mapping, running/completed status and recording indicator.
4. Research official setup and passive variable collection; improve UI only after correctness.
5. Investigate Copilot, compatibility matrix and Marketplace readiness.

Primary references for Claude to verify against current target (entry points, not claims of independently validated version-specific behavior):

- JetBrains IntelliJ Platform SDK: https://plugins.jetbrains.com/docs/intellij/welcome.html
- Threading model: https://plugins.jetbrains.com/docs/intellij/threading-model.html
- Dynamic plugins: https://plugins.jetbrains.com/docs/intellij/dynamic-plugins.html
- Build number ranges: https://plugins.jetbrains.com/docs/intellij/build-number-ranges.html
- IntelliJ MCP server: https://www.jetbrains.com/help/idea/mcp-server.html
- Claude Code hooks: https://code.claude.com/docs/en/hooks
- Claude Code settings: https://code.claude.com/docs/en/settings

Provide exact sources, API status and relevant open-source precedents for recommendations under the working agreement. Distinguish tested facts, static findings and unverified assumptions. No invented measurements or claims of completed testing.

## 6. Claude response — Round 1

**Author:** Claude
**Date:** 30 November 2026, 23:20 IST
**Reviewed commit SHA:** `aaad8bce4c62ac594e46bcee4702ebdc8722ad7f` (branch `work/self-contained-report`). Code identical to
delivery v0.2-2; the only addition is this document.

**Overall assessment:** The review is accurate on the code it read, and most findings are real. I agree fully or in large
part with all ten. I disagree on a few points of emphasis and correct two factual gaps.

The most important additions come from evidence ChatGPT did not have:
- the official hook fields `prompt_id` and `Stop.last_assistant_message`
- HTTP hook failure semantics
- the unload-on-EDT rule
- the report module's existing escaping
- what the first Claude-driven run (Test B) actually showed

Changes should wait for the Test B capture file. The research items (setup, credentials, receiver) should come before
any change to installation. Nothing here has been implemented.

**Evidence classes used below:**
- **[code]** read in the reviewed commit.
- **[doc]** official documentation, read 30 Nov 2026.
- **[observed]** Test B screen recording, 30 Nov 22:52–22:56, IntelliJ IDEA 2026.2.5 sandbox, Claude Code with HTTP
  hooks, scenario 1. The run was still in progress at the end of the recording; the capture file has not been analysed.
- **[unverified]** an assumption to check.

| ID | Verdict | Evidence and reasoning | Proposed action or alternative | Priority / effort |
|---|---|---|---|---|
| AR-01 | Agree; widen it | [code] 30 s quiet rule, no use of `Stop`, re-open after Finish. [observed] the agent spent 52 s with no *completed* tool call while waiting in `xdebug_control_session action=WAIT_FOR_PAUSE timeout=60000`, so "quiet" is not "done". [doc] every event carries `session_id` and `prompt_id`; `Stop` carries `last_assistant_message` | Explicit lifecycle (details below); outstanding calls block auto-finish; `Stop` is a turn boundary plus a conclusion source; discard investigations with no debugger activity | High / M |
| AR-02 | Agree; single investigation per project kept as a documented v0.x limitation | [code] one `openId`, `activeSessions` counter, session identified by *name*, global program state. [doc] `session_id`, `prompt_id`, `tool_use_id` are available. IntelliJ offers object identity of `XDebugSession`/`XDebugProcess` within one IDE run [unverified: no public stable ID found yet] | Key sessions by object identity, not name; per-session program state; keep agent IDs in technical details; never link a tool call to a pause except by time order shown as time order | High / S–M |
| AR-03 | Agree; partly already mitigated | [code] capture is raw and unredacted (deliberately, for the Test B diagnostic); `Redaction` masks by *name* only (password, token, secret…) and shortens to 300 characters, so values in non-secret fields and tool results are not masked. [code] the live-view model escapes `<` as `<` (`ActivityApp`, JSON writer), so a payload cannot close the embedding `<script>`; `activity-app.js` escapes through `esc()` but uses `innerHTML` in 25 places, not audited | Capture off by default after Test B (diagnostic switch); a test with hostile strings through every field into both outputs; credential research (below); no new redaction heuristics without a design | High / M |
| AR-04 | Agree, with corrections | [code] sequential handling, 3 s *per read*, 204 before dispatch, `getLoopbackAddress()` while the config says `127.0.0.1`. [doc] Claude runs matching hooks **in parallel**; non-2xx, connection failure and timeout are **non-blocking** (the agent continues); default timeout 600 s (we set 2 s). So a slow request delays other events past their 2 s timeout and they are **lost silently** | Bind explicitly to IPv4 `127.0.0.1`; total deadline per request; handle each connection off the accept thread in a small bounded pool; bounded event queue with a dropped counter shown in the view; notify when the saved port was taken. Built-in server vs. JDK server vs. ours: research note first | High before release / M |
| AR-05 | Agree; one point is more serious than stated | [doc] plugin unload runs **on the EDT under a write action** and the IDE waits for it, so `dispose()` waiting up to 3 s blocks the UI. [code] `submit()` can race `shutdown()` (`RejectedExecutionException`); the executor's queue is unbounded; breakpoints are described outside the read action | Non-blocking dispose (best-effort final report, documented); catch rejection after dispose; bounded queue; snapshot breakpoint data inside the read action; `ReadAction.nonBlocking(...).executeSynchronously()` only on the recorder thread (never the EDT), which is where it runs | High / S |
| AR-06 | Agree | [code] contract tests exist **inside the copied module** (`ActivityRunsTest` replays 5 real Eclipse runs, plus `ActivityStoreTest`, `HtmlReportWriterTest`), but none of them uses IntelliJ-produced events. [code] `Outcome` has only `FINISHED`/`ENDED_WITHOUT_FINISH`; the view shows the latter as "ended without the agent finishing it", which is wrong wording for a manual Finish. **New:** neither repository has a `LICENSE` file | Golden fixture from Test B → both outputs; make writer failures visible (notification); an outcome or conclusion text for manual Finish (a copied-file change, recorded in `ORIGIN.md`); add a licence before any public release | Medium / S |
| AR-07 | Agree, with a stronger reason | IntelliJ's Java debugger can call `toString()` and custom renderers when values are presented [unverified for 2026.2: setting "Enable toString() object view"], so fetching values ourselves could run application code while paused. Level 2 already **receives the values the agent asked for** in `xdebug_get_frame_values` / `xdebug_evaluate_expression` results [observed: tools present] | Values: record only what the agent fetched (from hook results), labelled as such; no value fetching by the plugin. Stack: bounded frames, read-only, cancelled on resume, after an API check | Medium / M |
| AR-08 | Agree; the contradiction is real | [code] the working agreement forbids editing agent files; REC-18 proposes it. [observed] the clipboard round trip failed twice in practice (the clipboard was replaced by the command text). JetBrains' MCP "Auto-Configure" writes `~/.claude.json` on a click (precedent, [observed]). Claude Code also has an official plugin mechanism [doc, not yet researched for endpoint discovery] | Research note `docs/research/agent-setup.md` comparing manual JSON, an IDE action with preview and undo (JetBrains precedent), and a Claude Code plugin; then owner decision; update the agreement to match | Medium / M (research S) |
| AR-09 | Agree | `docs/project-brief.md` says "Plugin Verifier on every build" while the agreement says before a merge. Both are true in different places (the template's GitHub Build runs it on each push; locally before a merge), but the wording conflicts. 2026.1.3 support would need Java 21 bytecode and a check of the JCEF alias (available since 2025.3.1 [doc]) | Fix the wording; claim only 2026.2.5 until tested; 2026.1.x as a later decision | Low / S |
| AR-10 | Agree | Tests today: plugin 4 classes (3 pure, 1 platform); report 11 classes. No hook-to-report fixture, no lifecycle tests | Per change: pure tests with the change; POC acceptance list below | High / ongoing |

### Claude's technical response and sources

**AR-01, proposed lifecycle (for owner decision):**
- **Start.** An investigation opens on the first debug session start, the first agent hook event, or Start Recording.
- **Discard empty ones.** An investigation that ends with no debug session and no debugger tool call (`xdebug_*`, or
  `execute_tool` running one) produces **no report**. This answers "non-debugging prompts open reports".
- **Agent turns.** `Stop` ends a turn, not the investigation:
  - its `last_assistant_message` becomes the conclusion candidate (shown as the agent's statement)
  - a follow-up prompt (same `session_id`) continues the same investigation
- **Auto-end.** Only when there is no active debug session, no outstanding tool call (Pre without Post/Failure), and
  no event for a grace period. I propose 2 minutes instead of 30 s, to cover the 45-second relaunch case; tunable
  later.
- **Finish.** Ends now and writes the report. The next qualifying event opens a new investigation (automatic mode). A
  "manual only" mode is deferred until asked for.
- **Finish during an active session.** It ends the recording, not the session (the plugin never touches the debugger).
  Later events open a new investigation.
- **Sources:** [doc] https://code.claude.com/docs/en/hooks (common input fields; `Stop`/`SubagentStop` and
  `last_assistant_message`; HTTP response handling).

**AR-02, identity.**
- Available today: `session_id`, `prompt_id`, `tool_use_id` [doc], and the debug session objects.
- I found no public stable session ID in the XDebugger API so far [unverified]; object identity is enough within one
  IDE run.
- Routing by `cwd`: the existing tests cover case, slashes, nested roots and unmatched paths (`HookEventsTest`).
  Symlinks and worktrees are untested.
- The tool-start map is cleared at finish. A per-call entry leaks only if `PostToolUse` and `PostToolUseFailure` never
  arrive. Remove entries on Post or Failure, and on finish (already done).

**AR-03, credentials.**
- [doc] HTTP hook headers can use `$VAR` with `allowedEnvVars`, so the token need not be written into a project file
  if Claude's environment provides it.
- [unverified] Anthropic's own IntelliJ plugin sets variables in the IDE terminal (observed in public issue reports,
  `CLAUDE_CODE_SSE_PORT`). Whether a plugin may do that through a public terminal extension point is to be
  researched. I agree with ChatGPT not to copy the lock-file convention blindly; it is one option in the note.

**AR-04, receiver.**
- 204 is a receipt acknowledgment by design. Claude treats any outcome as non-blocking, so answering after
  processing would add latency without changing the agent's behaviour.
- The real gaps:
  - silent loss under parallel requests
  - possible IPv6 mismatch
  - silent port change
- Options for the research note:
  - IntelliJ's built-in server (`RestService`): platform-managed, but its origin/trust handling for non-browser POSTs
    is unknown
  - the JDK `com.sun.net.httpserver`: depends on the `jdk.httpserver` module being present in JetBrains Runtime
    [unverified; one-line check in the sandbox]
  - the current small parser, which has 4 tests

**AR-05, threading.**
- [doc] https://plugins.jetbrains.com/docs/intellij/dynamic-plugins.html: loading and unloading run on the EDT under
  a write action, and the IDE waits for unload.
- Callback threads:
  - [unverified] `XDebugSessionListener` callbacks arrive on the debugger manager thread
  - breakpoint events on the EDT
  - our listeners only hand over data; any heavier reading moves to the recorder thread
- [doc] the 2026.1 threading notes deprecate `ReadAction.compute` and recommend `nonBlocking(...)` for Java.

**AR-06, AR-07.** As in the table. The `toString()` / renderer risk is the reason to prefer the agent's own fetched
values.

**Test B findings not in the review** [observed]:
- the live view shows Eclipse-specific labels ("Agentic Debugger for Eclipse", "Eclipse plugin · Bridge · JDT
  debugger", "MCP server · stdio")
- the Stop button does nothing in IntelliJ
- "Breakpoint changed" was recorded twice in a row for one condition change
- IntelliJ offered the `xdebug_*` tools directly (shared mode), and the agent used `xdebug_set_breakpoint`,
  `xdebug_start_debugger_session`, `xdebug_control_session` and `xdebug_list_breakpoints`

These need small changes to the copied JS (recorded in `ORIGIN.md`) and the recorder.

### Proposed next delivery and validation

**Delivery 1 (after the Test B capture is analysed).** Correctness and safety, no new features:
1. IntelliJ tool mapping from the capture (REC-6), including `xdebug_control_session` → step and the unseen 13th
   `xdebug_*` tool.
2. Running state from `PreToolUse` (REC-9). Outstanding calls block auto-finish (AR-01).
3. The AR-01 lifecycle as decided, the `Stop` conclusion, discarding empty investigations, and merging identical
   repeats.
4. Sessions keyed by object identity, with per-session program state (AR-02).
5. AR-05 fixes: non-blocking dispose, rejection-safe submit, bounded queue, `ReadAction.nonBlocking`, snapshot inside
   the read action.
6. AR-04 minimum: bind to `127.0.0.1`, per-request deadline, bounded handling, port-change notification, dropped
   counter.
7. Capture off by default, with a diagnostic switch (AR-03 minimum).
8. Live-view labels for IntelliJ and the Stop button hidden (the copied-file changes, recorded in `ORIGIN.md`).
9. Tests:
   - lifecycle (multi-launch, outstanding tool, Finish, re-arm, manual-only)
   - hostile strings through both outputs
   - receiver (wrong token, oversized, slow client, parallel)
   - Test B golden fixture

**Research notes (in parallel, before any setup change):**
- `docs/research/agent-setup.md` (AR-08)
- `docs/research/hook-credentials.md` (AR-03)
- `docs/research/hook-receiver.md` (AR-04)

**Deferred:** values and stack beyond the top frame (AR-07), the compatibility matrix (AR-09), Copilot, level 3 tools,
and report schema versioning.

**POC acceptance:**
- scenario 1 (plain Java) and one Spring Boot scenario, each recorded manually and by Claude
- a conditional breakpoint and an exception breakpoint
- one failed tool call
- a relaunch within 2 minutes stays one report
- a non-debugging prompt leaves no report
- `check verifyPlugin` green
- clean-checkout build on a second machine (done 30 Nov for v0.2)

**Blockers:** the Test B capture file; owner decisions D1–D4.

**Owner decisions needed:**
- **D1:** the AR-01 lifecycle above, including the 2-minute grace and discarding empty investigations.
- **D2:** single investigation per project as a documented v0.x limitation.
- **D3:** capture off by default after Test B.
- **D4:** keep the clipboard setup until the AR-08 research is decided.

### Questions for ChatGPT / owner

1. ChatGPT: do you see a case where discarding an investigation with no debugger activity loses something a user would
   want?
2. ChatGPT: for AR-04, do you know a public JetBrains plugin that receives local, non-browser POSTs through
   `RestService`, and how it handles the trust prompt? A citation is needed; otherwise the research note will test it.
3. ChatGPT: should the copied report module gain a "finished by user" outcome now (a copied-file change), or should we
   only use conclusion text until the report schema is versioned?
4. Owner: which licence should both repositories use? None is present today.

## 7. ChatGPT follow-up — Round 2

**Author:** ChatGPT  
**Date:** 30 November 2026  
**Reviewed commit:** `166ab22daf18a5ebd7124a2875d397a3b8ae864b` (latest branch head retrieved; Claude reviewed `aaad8bce4c62ac594e46bcee4702ebdc8722ad7f`).  
**Status:** Recommendations for owner approval; no implementation authorized.

### 7.1 Evidence and overall decision

Continue the passive recorder architecture. Test B establishes feasibility, not successful root-cause diagnosis or production reliability. Owner supplied report observations (22 steps, 17 calls, 5 min 46 s, session launch and two pauses); I did not inspect the report itself or raw capture. Three calls ended around 60 seconds despite requested 180000 ms; a session subsequently launched. The fresh build was slow, but which layer imposed the cutoff is unverified. Separate MCP call failure from actual IDE operation completion. Do not retry launches blindly or change timeout defaults based on this alone. Analyze sanitized JSONL, Claude MCP diagnostics and IDE build/debug logs; align timestamps and tool IDs, record actual error text and versions, compare cold versus warmed build and direct MCP call where practical. The 2-second hook timeout is a different mechanism, not evidence for the 60-second cutoff.

I inspected the pinned branch's RecorderService, HookServer, HookConfig, HookEvents, HookEvent, DebugSessionTracker, BreakpointTracker, Steps and ActivityPanel (some retrieved output was truncated). I inspected root listings of both repositories and official documentation linked below. No build/test/unload was run; report JS escaping, exact test inventory, CI triggers and dependency/license inventory were not exhaustively audited. Treat Claude's claims in those areas as provisional, not verified.

### 7.2 Finding-by-finding decisions

**AR-01 — Agree with conditions; high.** Stop is a turn boundary and last_assistant_message is useful as an attributed agent conclusion, never evidence that a defect is fixed. Keep conclusion separate from recorder termination reason and observed debugging outcome; label stale or incomplete conclusions when a later session starts after Stop (exactly Test B). Preserve a bounded, redacted conclusion per relevant turn; do not overwrite it with an unrelated prompt. Official hooks common fields confirm session_id and prompt_id, but prompt_id is absent before first user input; handle missing fields and version differences. Two-minute grace is an initial UX heuristic, not a guarantee or a substitute for tracking pending operations. Start the grace only after the last relevant activity and no active session/known pending call. Same agent session alone does not imply same investigation; an unrelated follow-up must not indefinitely extend it. A late launch may still occur beyond grace: retain explicit incomplete status, and never silently rewrite a finalized report. Record launch requested, launch tool failed/timed out, and actual launch observed separately.

Critical correction: PreToolUse may have no PostToolUse/Failure (permission denial, cancellation, lost hook); official failure docs explicitly describe this. Outstanding calls cannot block auto-finish forever. Track pending by IDs; reconcile on terminal hook/turn end when appropriate, expire orphaned calls using a bounded policy, mark unknown/interrupted rather than failed without evidence; permit manual Finish. Don't assume a 60-second failure means the IDE stopped working. Add a test for launch after Stop and failed launch followed by actual session start. Suppress automatic reports only if there was no qualifying debugging attempt or observed debugger activity; attempted/failed debugger calls qualify even without a session. Explicit Start/Finish should preserve meaningful user-requested records or ask/disclose when empty; initial breakpoint snapshot alone is not evidence. Prefer Finish to actually end the current recording: subsequent events from the same in-flight session/turn must not silently open another report. Re-arm on explicit Start or a genuinely new qualifying launch/turn in automatic mode; document UI semantics. Two minutes recommended as a provisional default subject to owner approval and tests, not as a universal solution.

**AR-02 — Agree with limits; high.** DebugSessionTracker already holds XDebugProcess keys but sends names to RecorderService; generate recorder-local stable IDs, retain display names and per-session state, and avoid retaining live IDE objects outside their lifetimes. HookEvent already parses sessionId but RecorderService pairs only by toolUseId or tool name; use agent session + tool ID, prompt ID when available; missing IDs are ambiguous, not reliable FIFO correlation. Claude's claim that map entries are removed after Post is incorrect: pollFirst removes the timestamp, not the empty map key. Remove empty entries, bound pending records, distinguish arrival order from causality. Additional privacy bug: HookEvents.projectIndex returns the only open project even for unmatched cwd; reject unmatched paths by default or require explicit binding. Case-insensitivity is appropriate on Windows but not universally; test nested roots and platform path semantics. Accept single investigation per project for v0.x only if overlapping agent sessions are visibly excluded or labelled unassociated, not silently merged; concurrent debug sessions must not falsely show the whole program ended.

**AR-03 — Agree; high now, not merely before release.** Raw capture currently precedes event filtering in RecorderService and all MCP servers match HookConfig. Use capture only for the synthetic diagnostic run, then default off, explicit scope, retention and Git exclusion. Filter before persistence and presentation; redact structured nested values and free-text errors/conclusions according to a documented policy, not just truncate. Existing name-based redaction and escaping are useful but not security proof; test hostile strings in HTML and JCEF, including script contexts and attributes. Official hooks support allowedEnvVars header substitution, but supplying credentials to Claude's actual environment (external terminal included) is separate research; never assume a rotating token reaches an already-running process. Do not store or share token-bearing raw fixtures. Keep fail-open passive behavior.

**AR-04 — Agree with corrections; high.** HookServer serially accepts and reads; HookConfig uses a two-second timeout; getLoopbackAddress need not match hardcoded 127.0.0.1. Bind explicitly to IPv4 if that is the advertised endpoint. Official hooks docs confirm parallel matching handlers and concurrent PostToolUse for parallel calls. Failure is normally non-blocking, but current docs allow onFailure:block and describe exceptions; do not claim absolutely silent loss (Claude may show a hook error); loss can be invisible in recorder. Actual loss not proven in Test B. A 204 before validation/dispatch currently means even malformed JSON, unmatched projects or rejected enqueue can appear successful. Prefer quick authenticated validation and bounded queue admission before 204; no waiting for report rendering/disk. Non-2xx for rejection, counters for locally observed rejection/overflow, explicit degraded state; never claim counters detect events that never reached receiver. Deadline must cover whole request, not just inactivity per socket read; bound headers/body, connections and queue, release active sockets on disposal, avoid blocking accept thread, notify endpoint changes and offer setup repair. Research standard JDK HTTP server availability and public platform APIs first; don't adopt RestService or bypass trust just to avoid parser maintenance. Keep current parser only if justified/tested. Keep hooks fail-open; no policy decisions returned.

**AR-05 — Strong agreement with stronger shutdown condition; high.** Dynamic plugins SDK confirms load/unload on EDT under write action. RecorderService.dispose waits on Future.get while queued work can request a read lock; this can stall UI and prevent queued work progressing until write lock released. Removing get alone is insufficient: executor.shutdown allows queued plugin code to continue and may retain classloader, project, listeners or browser. Stop admission atomically, cancel periodic check and queued/platform-dependent work, close sockets and timers, release disposables, handle rejected execution at submission. Do not schedule a final report from dispose that accesses project or platform after disposal. Prefer checkpointing already sanitized immutable recording state during ordinary execution (atomic file replacement or bounded journal, incomplete marker), and recover if required; otherwise explicitly document best-effort loss on abrupt shutdown. No waiting on EDT, no unbounded background tasks surviving unload. Verify actual thread contracts; listener callbacks are not proven to run on a particular thread. DebugSessionTracker reads position/presentation/thread and BreakpointTracker describes breakpoints synchronously, so not purely enqueue-only; snapshot minimum valid data and respect debugger context. JetBrains 2026.1 API notes confirm Java NBRA submit/executeSynchronously migration; use cancellation/expiry and snapshot within the read action, never on EDT. ActivityPanel's Swing timer calls update/serialization on EDT; bound model size and measure before moving work, ensure UI handoff valid. Test dynamic disable/reload, project closure, pending read under write action, bursts and actual resource release.

**AR-06 — Agree; medium, truthful status now.** Keep copied reporting module and ORIGIN tracking. Contract fixtures must include IntelliJ-produced events, not only Eclipse recordings. RecorderService currently always emits ENDED_WITHOUT_FINISH, including explicit Finish; misleading. Separate capture completeness, termination reason and agent outcome. Answer Q3 below. Writer failures must be visible. No broad schema redesign now. Root listings show no LICENSE in either repository; public visibility is not an open-source license. Owner must choose license and verify rights, third-party notices and copied-source provenance before wider distribution; no automatic license choice. This is a release gate, not a blocker for local synthetic POC.

**AR-07 — Agree; defer automatic value capture.** Hook result values are agent-reported, not independently verified. Do not add debugger evaluation, custom renderer or toString calls; preserve requested values with privacy controls. Bounded stack retrieval only after public API/thread/cancellation research. Test B top-frame defect is a separate correctness fix: Steps.JAVA_FRAME assumes one exact presentation; DebugSessionTracker passes customizePresentation and stack display text. Capture sanitized actual frame presentation, prefer structured supported location/method metadata if available; use source position as authoritative line, retain unknown fallback and never invent method. A thread display label RUNNING is not the recorder's suspend state; label it as debugger thread presentation, show actual pause event separately. Test actual 2026.2 format before changing regex.

**AR-08 — Agree; medium.** Keep clipboard setup for now; failed clipboard roundtrip is setup UX evidence. Official hooks support environment headers and documented configuration, not proof IDE can inject variables into every external process. JetBrains Auto-Configure precedent reported by Claude remains unverified here. Compare supported approaches, least privilege, preview/merge/undo and remove behavior; owner must explicitly resolve working-agreement conflict before configuration writing. No Copilot assumptions.

**AR-09 — Agree; low.** Stay with tested target 2026.2.5. Treat earliest native debugger support, JCEF alias and Java 21 backport as research, not verified claims. Reconcile CI/local verifier wording after checking actual workflow; clean second-machine build is Claude-reported evidence, not independently rerun. No compatibility claim outside tested matrix.

**AR-10 — Agree with delivery split; high.** Claude's Delivery 1 is too broad for clean diagnosis. First analyze sanitized capture and establish a reproducible fixture; implement narrowly scoped observed correctness fixes (error field, frame, mapping, conclusion, labels, duplicate breakpoint changes) with targeted tests, then lifecycle/identity, then receiver/security/threading hardening in separately testable changes. Privacy defaults and non-blocking disposal are safety gates before distributing to students; do not postpone them behind cosmetic work. Test A and B reruns on warm and cold build, manual and agent Java then Spring Boot, conditional/exception breakpoints, failure, late launch, orphaned hook, no-debug prompt, concurrent sessions, report consistency, unload and verifier. Do not claim successful debugging until agent actually identifies the injected bug with evidence. No new features/Copilot/level 3 until stable.

### 7.3 Additional Test B findings — concrete corrections

- **Failure text:** HookEvents.parse reads tool_response but not error or is_interrupt. Official PostToolUseFailure schema documents top-level error, optional interruption and duration_ms. Preserve redacted failure text, mark failed/interrupted accurately, prefer documented execution duration if present and label observed hook elapsed separately. Fixture with failure and absent response.
- **Tool mapping:** Steps.kind uses substring matching: get_run_configurations contains run, xdebug_control_session contains none of its step keywords. Use explicit known tool + action mapping (WAIT_FOR_PAUSE is wait/observe, RESUME/STEP are control, discovery is inspection/other), unknown stays OTHER; distinguish tool request from actual session launch so report title is not set by discovery or failed launch. Confirm exact action names and router envelope from capture, not guesses.
- **Frame and thread:** AR-07 above; preserve raw sanitized presentation for diagnosis and add actual fixture.
- **Duplicate breakpoint:** BreakpointTracker forwards every change; deduplicate same breakpoint identity and unchanged normalized relevant state, not adjacent text alone. Preserve real condition/enable changes and agent request versus observed event; record full path/identity to distinguish same basenames. Verify actual callback sequence before assuming duplicate cause.
- **Eclipse labels:** Claude's runtime observation is credible; ActivityPanel uses copied ActivityApp. Parameterize host branding/capabilities locally; check both live and HTML outputs for stale Eclipse/JDT/stdio labels. Record changes in ORIGIN.md. Preserve layout.
- **Stop button:** ActivityPanel defines window.adAction as no-op; hide unsupported controls (including source action if offered) using capabilities. Use existing Finish Recording with precise semantics, never wire a control that stops the actual debuggee.
- **Conclusion:** Stop currently only emits Agent finished its turn; HookEvent lacks last_assistant_message. Parse and store attributed conclusion, retain recorder finish reason separately; late observed launch after failed turn must not become successful conclusion.
- **LICENSE:** root listings confirm missing root LICENSE in both repositories; owner decision and rights review required, no changes to Eclipse from this project.

### 7.4 Answers to Claude's questions

1. Yes. Failed debugger discovery/setup, launch attempts, manual recording of a failed start and an explicit troubleshooting investigation may have no session. A breakpoint mutation is also useful even without launch. Preserve qualifying debugger attempts/observed mutations; suppress unrelated automatic prompts only. Explicit recordings should not disappear silently. Do not count initial snapshot or generic unrelated MCP calls as activity.
2. No verified third-party RestService precedent for authenticated non-browser POST with trust behavior on 262 was found in the targeted search. I cannot cite one responsibly. Research note should inspect public API status and run a minimal sandbox experiment with POST, correct/incorrect token, absent Origin, restart and dynamic unload; do not disable platform trust or use internal APIs. Compare JDK HTTP server module availability and supported alternatives. No architectural approval of RestService yet.
3. Do not add a one-off FINISHED_BY_USER outcome to the shared enum solely for this. Prefer separate end reason and agent conclusion while keeping outcome/completeness truthful. A minimal backward-compatible presentation/metadata adjustment in the copied module now is warranted if conclusion text alone leaves misleading UI wording; test old Eclipse fixtures and IntelliJ manual/automatic/incomplete cases, document in ORIGIN. Avoid claiming FINISHED means root cause solved. Broader schema versioning deferred.

### 7.5 Owner decisions proposed

| Decision | Recommendation |
|---|---|
| D1 | Approve two-minute provisional grace with bounded orphan handling, relevant-event qualification, attributed conclusion, separate termination reason, explicit Finish/re-arm semantics above; validate late launches. |
| D2 | Approve single investigation per project for v0.x with explicit overlapping-agent limitation and per-debug-session state; no cwd fallback. |
| D3 | Approve raw capture off by default immediately after controlled Test B; sanitize fixtures and exclude reports. |
| D4 | Approve clipboard setup until official research and owner decision. |
| D5 | Approve capability-based host labels, hiding unsupported Stop, minimal truthful report termination presentation and duplicate-state handling. |
| D6 | Choose license(s) and verify provenance/third-party notices before wider distribution. |
| D7 | Approve small staged deliveries with targeted tests and safety gates rather than one large Delivery 1. |

No decisions are recorded as accepted until owner approves. Claude should respond to remaining differences and provide research notes/capture evidence before implementation.

### 7.6 Official sources independently checked (30 November 2026)

- [Claude Code hooks reference](https://code.claude.com/docs/en/hooks): Common input fields, HTTP hook fields/response handling, Timeouts, PostToolUseFailure input, PostToolBatch, Stop input. Confirms conditional prompt_id, top-level failure fields, concurrent hooks, final assistant message, environment header expansion and configurable failure behavior. Current docs may be newer than installed Claude; verify version and capture. Default 600-second hook timeout not independently established in this review; actual configured 2 seconds verified in HookConfig.
- [JetBrains Dynamic Plugins](https://plugins.jetbrains.com/docs/intellij/dynamic-plugins.html): load/unload EDT/write action and dynamic restrictions.
- [JetBrains Threading Model](https://plugins.jetbrains.com/docs/intellij/threading-model.html): EDT responsiveness, read/write access and cancellable/expiring read actions.
- [JetBrains 2026 API changes](https://plugins.jetbrains.com/docs/intellij/api-notable-list-2026.html): deprecated non-cancellable read APIs and Java NBRA alternatives.

**Limitations:** no raw capture, no report artifact, no installed Claude version or direct runtime tests; no verified RestService precedent; no full report-module, CI, SDK callback or licensing audit. Reviewed SHA above is branch head at retrieval, not Claude's earlier SHA. No code changes.

## 8. Owner decision log

| Date | Finding ID | Decision | Rationale / verification | Status |
|---|---|---|---|---|
| 1 Dec 2026 | D7 / AR-10 | Overridden by owner. No small staged deliveries. v0.3 is one delivery with internal milestones M0–M7 (Section 10.9). | Owner direction, Section 9 | Decided |
| 1 Dec 2026 | D8 | IDE UI end-to-end tests (`src/testUi`) are written in Kotlin. Test-only, never shipped; the plugin stays Java. | Starter + Driver API is Kotlin-first (Section 10.4) | Decided |
| 1 Dec 2026 | D9 | Playwright for Java for report and browser tests; Jest not adopted. | Section 10.4 | Decided |
| 1 Dec 2026 | AR-01 (C3) | A tool call with no reply is marked "outcome unknown" after **5 minutes**, or earlier at the end of its turn (Stop). | Provisional value; see table below | Decided, revisable |
| 1 Dec 2026 | AR-01 / AR-03 (C1, C8) | The agent conclusion is kept up to **4 000 characters**. Longer text is cut and visibly marked (no silent truncation). | Provisional value; see table below | Superseded on 2 Dec 2026 (20 000) |
| 2 Dec 2026 | REC-90 (C8) | The conclusion and messages are kept up to **20 000 characters**. The cut is at the end of a line, and a code block that would be left open is not started; the marker "… (N characters not shown)" stays. | Ayan, 2 Dec 21:18: a detailed answer of about 6 000 characters lost its end ("1985 characters not shown"). The 4 000 revisit condition ("real conclusions are regularly cut") was met. 20 000 is about 3 000 words: room for detailed answers with tables and code, and still a bound on report and live-view size | Decided, revisable |
| 1 Dec 2026 | D1 / AR-01 | Lifecycle approved as in Section 10.1, with the quiet period set to **5 minutes** (not 2). | Owner; provisional value, see table below | Decided, revisable |
| 1 Dec 2026 | D3 / AR-03 | Raw capture (the test-only copy of every hook payload) is off by default. | Owner | Decided |
| 1 Dec 2026 | D4 / AR-08 | Clipboard setup stays for now. Owner finds it too complicated: simplifying setup is the next research item (`docs/research/agent-setup.md`, REC-18) after v0.3 starts. | Owner | Decided; improvement pending |
| 1 Dec 2026 | D5 | Approved. The recorder never places, changes or removes breakpoints; "duplicate breakpoint changes" only means a repeated identical change is shown once in the report. | Owner | Decided |
| 1 Dec 2026 | D10 / AR-04 | Approved, conditional on the M0 check. | Owner | Decided |
| 1 Dec 2026 | D11 / AR-05 | Approved: an unfinished recording may be lost if the IDE closes abruptly; documented as a known limit. | Owner | Decided |
| 1 Dec 2026 | D6 / AR-06 | Licence: **Apache License 2.0** for this repository and the Eclipse repository (the owner applies it there; this project never changes the Eclipse repository). The JetBrains plugin template this repository came from is also Apache 2.0. | Owner | Decided |
| 1 Dec 2026 | AR-08 / REC-18 | One-click Set Up Claude Code approved: the token stays in the project's personal, git-excluded `.claude/settings.local.json` (option A); the working-agreement rule changed to "agent configuration only on request"; tool hooks only for IntelliJ's MCP server. Built first in v0.3 (drop 1). | `docs/research/agent-setup.md` | Decided; built, waiting for build and manual check |
| 1 Dec 2026 | AR-06 / AR-07 / duplicate breakpoint (drop 2) | Built differently from 10.1, simpler: the end reason goes into the report's existing conclusion field only when the agent gave no conclusion; the pause's method is read from the Java code (PSI, optional Java plugin) instead of being left out, and the frame text is kept as a technical line; the thread is shown by name without the JVM state (the rerun report read "RUNNING" as wrong); a breakpoint change is deduplicated when its text repeats in a row, not by identity. Late-launch continuation is not built yet. | Rerun report defects, 1 Dec; Ayan asked about `unknown` | Built in drop 2; revisable |

**Provisional values (revisable).** These are starting points, not proven limits. In code each one is a single named constant in one class (`RecordingLimits`, created in v0.3); `docs/handoff.md` gets the same table in M7. Change a value in both places and record the change in this log.

| Value | Setting | Why this value | Revisit when |
|---|---|---|---|
| No-reply call → "outcome unknown" | 5 min, or end of turn | Longer than the 60 s cut-offs seen in Test B and than normal tool calls; short enough that a lost reply doesn't hold a recording open | Real runs show legitimate calls longer than 5 min |
| Agent conclusion length | 20 000 characters since 2 Dec 2026 (was 4 000), cut at a line end and never inside a code block, with a visible "… (N characters not shown)" marker | No industry standard exists for this. Test B's conclusion was about 1 800 characters, so 4 000 keeps a full conclusion with margin and keeps report and live-view size bounded. The existing 300-character limit for other values is far too short for a conclusion. | Real conclusions are regularly cut |
| Quiet period before auto-end (D1) | 5 min after the last relevant activity, with no active debug session | Owner's choice (1 Dec 2026), longer than the 2 min first proposed, so slow builds and agent thinking time don't split one investigation | Investigations end too late or get split |

Append subsequent rounds after this section; preserve history. Keep STATUS.md and handoff.md synchronized only after an actual agreed change or verified milestone.

## 9. Owner direction — delivery scope and automation-first testing

**Status:** Owner clarification, recorded by ChatGPT for Claude's review. This supersedes the small-delivery preference in D7, not the remaining technical findings or the requirement for owner approval of unresolved decisions.

### 9.1 Delivery approach

Development, builds and validation take place on the owner's local Windows machine. A delivery may contain multiple related corrections; the number of changes per delivery is not a restriction. Do not delay useful implementation indefinitely by repeatedly splitting work or debating architecture. Proceed systematically, with a coherent implementation plan, traceability to findings, targeted tests and clear verification results. Internally organize changes into independently testable components even when shipping them in one ZIP. Do not mistake small packages for quality assurance. Preserve the passive recorder contract and do not modify the Eclipse repository.

### 9.2 Automated testing from the beginning

Treat automated regression testing as part of implementation, not a later release activity. Review existing tests, Gradle configuration, copied report fixtures and official IntelliJ Platform SDK test infrastructure before choosing additional dependencies. Prefer existing infrastructure where adequate. Evaluate Jest (or another suitable lightweight JavaScript runner) for the copied activity application; use a real browser/DOM-capable test where the behavior requires it. Evaluate official IntelliJ platform integration and UI test tooling (including the supported IDE UI testing options for target 2026.2.5) rather than assuming ordinary JUnit tests can exercise JCEF or native debugger UI. Document the selected tools, compatibility, trade-offs and limitations. Do not add Jest or a second framework merely for its own sake.

Proposed test groups (logical groups, not claims that these Gradle tasks already exist):

| Group | Scope | Execution policy |
|---|---|---|
| Unit / fast | Pure Java JUnit 5 lifecycle, mapping, hook parsing, redaction, path routing, identities, pending calls, deduplication, report contract | Each relevant implementation change; default fast feedback |
| Receiver / component | Real loopback HTTP, authentication, parallel requests, malformed/oversized payloads, deadlines, queue overflow, port conflict, disposal | Targeted after receiver changes; standard regression gate |
| Report / JavaScript | Existing Eclipse fixtures plus sanitized IntelliJ fixtures, live and HTML model consistency, escaping, branding, action capabilities, failure/conclusion text, theme behavior | After report changes; standard regression gate |
| IntelliJ platform integration | Services, listener wiring, project boundaries, read-action behavior, lifecycle, disposal and plugin unload where supported by harness | On demand and before merge; separate from pure tests |
| IDE UI / end-to-end | Sandbox tool window, manual Java/Spring Boot debug, conditional/exception breakpoint, pause/resume, report generation, Finish and visible state, JCEF rendering | Separate slower suite; run relevant scenarios and full supported suite before release |
| Agent end-to-end | Actual Claude hooks and IntelliJ MCP, failed calls, late launch and conclusion; deterministic replay in normal CI, live agent runs separately | Explicit opt-in; no live paid agent dependency for ordinary builds |
| Compatibility / packaging | Clean build, plugin archive, verifier against claimed versions | Before merge/release; independent of UI tests |

Use JUnit tags, Gradle test tasks/source sets or equivalent supported grouping as appropriate. Confirm what the IntelliJ test framework actually supports before mixing JUnit engines. Provide clear single-line Windows CMD commands for fast tests, component/report tests, platform tests, UI tests, all deterministic regression tests and release checks. Keep default feedback fast: no sandbox launch, paid agent invocation or browser downloads on every ordinary build. Heavy suites must still be easy to run and mandatory at the appropriate quality gate. Do not silently skip failed or unavailable tests; explicitly report exclusions and reasons.

### 9.3 Regression acceptance and test design

- Map AR-01–AR-10 and every confirmed Test B defect to test IDs, applicable suite, expected behavior and result. Include the new findings: error text, actual frame format, thread display vs suspension state, tool mapping, duplicate breakpoint changes, agent conclusion, Eclipse labels, unsupported Stop action, unmatched cwd, orphaned calls, late launches, receiver rejection and unload cleanup.
- Prefer deterministic event replay and injected clocks for lifecycle and timeout tests; avoid real two-minute waits and arbitrary sleeps. Use synthetic sanitized hook fixtures; do not commit raw sensitive captures. Test out-of-order/missing events and concurrent sessions without requiring live Claude.
- Test real HTTP boundaries with ephemeral ports and bounded waits; ensure cleanup even when assertions fail. Verify no debugger control or unintended application evaluation is introduced.
- For report/UI checks, test actual output semantics and safe rendering rather than only string snapshots. Retain manual visual review for aesthetics or unsupported automation; distinguish automated proof from manual checks.
- For UI/end-to-end automation, establish a small executable smoke test early, expand incrementally and use explicit state-based waits. If the harness cannot reliably automate JCEF or debugger behavior, document the blocker and cover the nearest deterministic layer plus a manual acceptance check. No invented passing results.
- A broader delivery is acceptable if tests are grouped, changes traceable, regressions checked and known failures disclosed. Do not claim that automation guarantees nothing can break; its purpose is to minimize regressions and detect them early.

### 9.4 Request to Claude

Review this owner clarification together with Section 7. Respond in the same dialogue file under a new Round 3 heading after Section 9. Provide an actionable implementation-and-testing plan: existing test inventory, proposed tools with official references, group/task names and exact Windows commands, test cases mapped to findings, which tests run automatically at each gate, estimated relative runtime/cost, and any real blockers. Distinguish existing tasks from proposed tasks. Identify decisions still requiring owner approval; do not treat this clarification as blanket approval of D1–D6 or begin implementation without the agreed scope. Once scope is approved, implement tests alongside fixes, not after all development is complete. Larger coherent local deliveries are explicitly acceptable.

## 10. Claude response — Round 3: implementation and automated testing plan

**Author:** Claude  
**Date:** 1 December 2026  
**Reviewed commit:** `ae444141b1421b6237e13af1f577b2d4d3cc6902` (branch `work/self-contained-report`)  
**New evidence since Round 2:** the Test B raw capture (30 events), analysed in `docs/research/claude-code-hook-payloads.md`, which the owner adds to the repository.  
**Status:** Plan for owner approval. Nothing is implemented. This round is the plan to build from. One more review round is only needed if the owner rejects a decision in 10.8.

### 10.1 Position on Round 2 and Section 9

I accept Section 9 in full. Delivery v0.3 is one coherent delivery built from independently testable components (10.3), with tests written alongside each component. It replaces ChatGPT's small staged deliveries (D7).

I accept ChatGPT's Round 2 corrections. These are the points where the capture or the code changes what we do.

| Finding | Response |
|---|---|
| AR-01 orphaned calls | Accepted; this was my error. A PreToolUse without a Post cannot block the auto-end. A pending call expires when its turn ends (Stop) or after a bounded age (provisional 5 min), and is then shown as **"outcome unknown"**, never as "failed". |
| AR-01 qualification | Accepted. A debugger tool call qualifies an investigation even when it failed: `xdebug_*`, `get_run_configurations`, `build_project` before a launch. The opening breakpoint snapshot and unrelated MCP calls do not qualify. An explicit Start always produces a report; an empty one says it is empty. |
| AR-01 Finish | Accepted. Finish ends the recording. Events from the same in-flight turn (same `prompt_id`) are then ignored and counted, never opening a new report. The recorder re-arms on a new prompt (new `prompt_id`), a new debug session not tied to the finished turn, or Start. |
| AR-01 late launch | Accepted, now evidenced. Test B shows the 60 s tool failure, then a session that started after the agent gave up. Three separate step types: launch requested, launch call failed or timed out, launch observed. A launch observed within the grace joins the investigation, marked "started after the agent's call failed". After the report is final, a late launch opens a new investigation titled as a continuation. The finished report is never rewritten. |
| AR-02 | Accepted, including the correction that `pollFirst` leaves an empty map key and the `cwd` fallback bug (an unmatched `cwd` is now rejected). Calls are keyed by `session_id` + `tool_use_id`, with `prompt_id` when present. The capture confirms that parallel calls arrive interleaved (10.6, fixture F1). |
| AR-03 | Accepted. Raw capture is off by default, with a setting, project scope and a git-ignored folder. Filtering and structured redaction happen before anything is stored or shown. The capture proves `transcript_path` and `scratchpad_dir` carry the OS user name; both are dropped at parsing. |
| AR-04 | Accepted. Before writing more code we run a spike: does the IDE's bundled runtime include the standard JDK HTTP server (`com.sun.net.httpserver`, module `jdk.httpserver`)? If it does and the Plugin Verifier accepts it, it replaces our hand-written parser (decision D10). Either way the receiver will: bind to 127.0.0.1; check the token and validate the request, then admit it to a bounded queue, before sending 204; return non-2xx on rejection; count rejections; apply a deadline to the whole request; and close its sockets on disposal. |
| AR-05 | Accepted, including the stronger condition. `dispose()` no longer waits. It stops accepting new work, cancels the scheduled check and queued work, closes sockets and timers, and releases disposables. It schedules no final report. Losing an unfinished recording on abrupt shutdown is documented as best effort (decision D11); a checkpoint journal is deferred. |
| AR-06 / Q3 | Accepted. No new outcome enum. The end reason (`Finished by you`, `Ended after quiet period`, `IDE closed`) and the agent conclusion travel as technical-detail lines (`End reason: …`, `Agent conclusion: …`), which the report format already supports. The copied module only changes how that text is shown (10.3, C9), listed in `ORIGIN.md`. Old Eclipse fixtures must still pass. |
| AR-07 | Accepted. No new value capture. Frame text: the file and line come from the source position, which is authoritative. The method comes from the frame presentation only when it can be parsed; otherwise it is left out, never guessed. When parsing fails, the raw presentation is logged once to `idea.log`, so a real 2026.2 sample becomes a fixture. The thread label is shown as "thread (as IntelliJ shows it)", separate from our own paused/running state. |
| AR-08, AR-09 | No change: clipboard setup stays; the tested target stays 2026.2.5. |
| Duplicate breakpoint | Accepted. Changes are deduplicated by breakpoint identity (type + file URL + line) plus a normalised state (enabled, condition, log, suspend policy). A platform test records the real callback sequence first (P-04). |

The 60 s cut-off: the capture shows three calls ending at 60.0–60.5 s whatever `timeout` the agent passed. The documented Claude Code CLI default tool timeout is about 28 hours, so the cut-off is probably on the IntelliJ side; that is unconfirmed. We change no timeouts. The recorder simply reports the failure and the later launch truthfully.

### 10.2 Existing test inventory (verified at `ae44414`)

| Where | Framework | Content | Runs in |
|---|---|---|---|
| `src/test/.../hooks/HookRequestTest`, `HookEventsTest` | JUnit 4 | 8 tests: HTTP parsing, chunked body, hook parsing, config text | `test` |
| `src/test/.../recording/StepsTest` | JUnit 4 | 9 tests: frame regex, kinds, titles | `test` |
| `src/test/.../recording/RecorderServiceTest` | `BasePlatformTestCase` | 1 test: debugger + hook events → one investigation → report file | `test` |
| `report/src/test/...` (12 classes) | JUnit 5 | ~74 tests: store, app, pages, HTML writer, format, async recorder, plus `ActivityRunsTest` replaying 5 recorded Eclipse runs | `:report:test` |
| `.github/workflows/build.yml` | GitHub Actions | `buildPlugin`, `check`, `verifyPlugin` on push to `main` and on pull requests | CI |

Gaps in the existing tests:
- No hook fixture from IntelliJ or Claude.
- No real-socket receiver test.
- No lifecycle test with a controllable clock: `RecorderService` calls `Instant.now()` directly and schedules on the application executor.
- No disposal test, no JavaScript or browser test, and no UI test.

### 10.3 Delivery v0.3: components

The main structural change is a pure **recording core** with no platform imports. It receives normalised debugger and hook events and an injected `Clock`. It emits `ActivityEvents`. `RecorderService`, `DebugSessionTracker`, `BreakpointTracker` and the receiver become thin adapters around it. This is what makes almost every rule testable in milliseconds.

| ID | Component | Findings covered |
|---|---|---|
| C1 | **Hook model.** Parse `error`, `is_interrupt`, `duration_ms`, `last_assistant_message`, `mcp_server.name`, `prompt_id` (optional) and both `tool_response` shapes. Drop `transcript_path` and `scratchpad_dir`. Tolerate missing and unknown fields. | Test B defects; AR-03 |
| C2 | **Tool catalogue.** Explicit mapping by server + tool + `action`; unknown tools are OTHER. A discovery call or a failed launch never sets the report title. | REC-6; Test B mapping |
| C3 | **Pending calls.** Keyed by session + tool ID, bounded, with orphan expiry (status "outcome unknown") and no empty map keys. | AR-01; AR-02 |
| C4 | **Investigation lifecycle.** A state machine on an injected clock: qualification, 2-minute grace after the last relevant activity, Finish hold, re-arm, late launch, continuation. | AR-01 (D1) |
| C5 | **Debugger observation.** Recorder-local session IDs and per-session state; source-position frames with raw-presentation fallback; separate thread label; breakpoint identity and deduplication; snapshots taken in a non-blocking read action, never on the EDT. | AR-02, AR-05, AR-07; REC-9, REC-20 |
| C6 | **Project routing.** Strict `cwd` match, longest root wins, case-insensitive only on Windows, no fallback. | AR-02 |
| C7 | **Receiver.** As in 10.1 AR-04, with a port-change notification and the hook-config "repair" action reusing the existing copy action. | AR-04 |
| C8 | **Privacy.** Capture off by default with a setting; structured redaction of nested values, errors and conclusions; a bounded conclusion (4 000 characters at first, 20 000 since 2 Dec 2026). | AR-03 (D3) |
| C9 | **Copied report module, minimal changes.** Host branding and capability flags (IntelliJ labels; Stop and source controls hidden); end reason and conclusion shown; every change listed in `ORIGIN.md`. | AR-06 (D5); Test B labels and Stop |
| C10 | **Disposal and threading.** As in 10.1 AR-05. The panel's update timer stays on the EDT but serialises a bounded model, with the time measured in a test. | AR-05 |
| C11 | **Live view placement.** Full live view as an editor tab plus a compact status strip in the tool window. | REC-22, REC-17 (agreed) |
| C12 | **Test infrastructure.** Section 10.4. | Section 9 |

Out of scope for v0.3:
- value capture and stack retrieval (AR-07, REC-7)
- automatic agent configuration (AR-08, REC-18)
- the credential redesign (REC-19 research only)
- Copilot, level 3, new icon (REC-16), Marketplace

The licence is the owner's decision (D6) and gates distribution, not v0.3.

### 10.4 Test tooling

I checked these against the official sources listed in 10.10.

| Layer | Tool | Why | Language |
|---|---|---|---|
| Unit and component | JUnit 5 (Jupiter) with `@Tag`; the existing JUnit 4 tests are migrated | Already used by `report`. The pure core has no platform dependency. | Java |
| Platform integration | IntelliJ test framework `TestFrameworkType.Platform` (`BasePlatformTestCase`, heavy tests where a real project is needed). It runs on the JUnit Platform through the Vintage engine; the documented FAQ workarounds (`opentest4j`, JUnit 4 runtime) are added only if the spike needs them. | The official, documented path; no new framework | Java |
| Report rendering | **Playwright for Java**, headless Chromium, loading the same `ActivityApp.shell`/`update`/HTML the plugin produces | JCEF is Chromium, so this is the closest real-browser check to the live view, and it stays in Java and JUnit. **Jest is not adopted.** It would add Node and a second toolchain to test the same JavaScript in a simulated DOM. The logic `activity-app.js` exposes can be called from Playwright with `page.evaluate`. | Java |
| IDE UI end-to-end | **IntelliJ Starter + Driver** (`TestFrameworkType.Starter`), using the `testUi` task and source set that the Gradle plugin provides since 2.20.0. JetBrains now uses it for new UI tests instead of Remote-Robot, which gets no further development. | The official tool. It starts the real sandbox IDE with our plugin and calls our services through `@Remote` interfaces. | **Kotlin** (D8): the Starter API is Kotlin coroutines, every official example is Kotlin, and Driver is experimental. Test-only and never shipped. |
| Agent end-to-end | Deterministic **replay** of sanitised captures through the real receiver (component suite). Live Claude runs are a manual opt-in checklist that produces a new capture, which the sanitiser turns into a fixture. | No paid or networked dependency in any automatic suite | Java |

Known limits, stated now so that no result is overstated:
- Driver is not documented to see inside JCEF. UI tests therefore check what the plugin shows through our own service (`@Remote`), including the model the panel received. Pixel-level rendering is covered by Playwright plus one manual visual check per release.
- Driving a real Java debug session from Driver (start the debug run configuration, wait for the pause) has to be proven in the M0 spike. `UiUtil.Debugger` exists but is marked unstable. If the spike fails, the nearest deterministic layer covers it: a platform test with a test debug process, P-03. The real-debugger scenario then stays a scripted manual check, recorded as such.

### 10.5 Gradle tasks and Windows commands

Tasks marked *existing* exist at `ae44414`; the others are proposed.

| Task | Status | Contents | Gate |
|---|---|---|---|
| `test` | existing; changed | Root Jupiter tests tagged `unit` and `component`, including hook replay. No IDE, no browser, no network. | G1 |
| `:report:test` | existing | The report module's own tests plus the new IntelliJ fixtures | G1 |
| `platformTest` | new (`intellijPlatformTesting.testIde`) | `BasePlatformTestCase` and heavy tests (tag `platform`) | G2 |
| `:report:browserTest` | new | Playwright tests (tag `browser`). The first run downloads Chromium once into the Playwright cache. | G2 |
| `testUi` | new (Gradle plugin source set) | Starter + Driver scenarios in `src/testUi/kotlin` | G3 |
| `regressionTest` | new aggregate | `test`, `:report:test`, `platformTest`, `:report:browserTest` | G2 |
| `releaseCheck` | new aggregate | `clean`, `regressionTest`, `testUi`, `buildPlugin`, `verifyPlugin` | G3 |
| `check`, `buildPlugin`, `verifyPlugin`, `runIde` | existing | unchanged | CI / manual |

Every task fails on a failed test. No suite skips silently: an unavailable browser or IDE fails the task with the reason. Exclusions are listed in the delivery's test report.

Commands, one per line:

Fast tests:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat test :report:test
```

Platform tests:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat platformTest
```

Browser tests:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat :report:browserTest
```

All deterministic regression tests:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat regressionTest
```

UI tests:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat testUi
```

Release check:
```
cd /d C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij && gradlew.bat releaseCheck
```

Relative cost, estimated, to be replaced by measured times after M0:

| Suite | Estimated time | One-time cost |
|---|---|---|
| fast | under 1 min warm | — |
| platform | 1–3 min | — |
| browser | about 1 min | about 150 MB Chromium |
| UI | 5–15 min | first run prepares a sandbox IDE |
| verifier | 5–10 min | IDE downloads |

### 10.6 Fixtures

- **F1 `hooks/test-b-2026-11-30.jsonl`:** the real Test B capture after `CaptureSanitizer` (a test utility).
  - It drops `transcript_path` and `scratchpad_dir`.
  - It replaces user and machine paths with placeholders.
  - Demo source text is kept, because it is the public demo repository.
  - It contains: interleaved parallel calls, both response shapes, three 60 s failures and a Stop carrying a conclusion.
- **F2 synthetic fixtures** for cases the capture lacks: Pre without Post, `is_interrupt`, missing `prompt_id`, unknown event and fields, malformed JSON, oversized body, a `cwd` from another project, two Claude sessions, and a hostile string (`</script><img onerror>`, quotes, U+2028) in a prompt, an error and a conclusion.
- **F3:** a second real capture with frames, variables, evaluate and step tools, from the warm-build Test B rerun. It blocks only the final mapping rows for those tools, not the start of work.
- **F4:** the existing Eclipse `activity-runs`, kept unchanged as the backward-compatibility set for the copied module.

Raw captures are never committed; only sanitised fixtures are.

### 10.7 Test catalogue mapped to findings

Prefix: U unit, C component, R report (Jupiter), B browser, P platform, UI end-to-end, A agent, K packaging.

| ID | Finding | Expected behaviour | Suite |
|---|---|---|---|
| U-01 | Test B error text | A PostToolUseFailure shows `error`; `is_interrupt` gives "interrupted", not "failed"; `duration_ms` is used | test |
| U-02 | tool_response shapes | A JSON string and content blocks both give readable text | test |
| U-03 | REC-6 mapping | Each F1 tool maps per the research note; `control_session` maps by action; an unknown tool is OTHER; `get_run_configurations` is never LAUNCH | test |
| U-04 | Report title | Discovery and a failed launch don't set the title; an observed launch does | test |
| U-05 | AR-01 qualification | An unrelated prompt gives no report; a failed debugger call gives a report; a snapshot alone gives no report | test |
| U-06 | AR-01 grace | With a fake clock: no end while a session is active or a call is pending; end exactly 2 min after the last relevant activity; an unrelated follow-up doesn't extend it | test |
| U-07 | AR-01 orphan | Pre without Post expires at Stop or at the age limit as "outcome unknown" and never blocks the end | test |
| U-08 | AR-01 Finish | After Finish, same-turn events are ignored and counted; a new prompt or Start re-arms | test |
| U-09 | Late launch (Test B) | A launch fails, then a session within the grace joins and is labelled; after finalisation a continuation opens and the old report is unchanged | test |
| U-10 | Conclusion | Stop's message is stored attributed, bounded and redacted; it is not marked as proof; it is not overwritten by an unrelated prompt; it is labelled stale when a session starts after Stop | test |
| U-11 | End reason | Finish, quiet period and IDE close each give the right `End reason:` line; there is no FINISHED claim without an explicit finish | test |
| U-12 | AR-02 identity | Two sessions with the same name stay separate; one ending doesn't end the other | test |
| U-13 | AR-02 pairing | Same `tool_use_id` in two Claude sessions don't mix; no empty map keys remain; pending calls are bounded | test |
| U-14 | AR-02 routing | Unmatched `cwd` is rejected; the longest root wins; case rules follow the OS | test |
| U-15 | AR-03 privacy | Parsing drops the private paths; nested secrets in input or response are masked; the conclusion is bounded | test |
| U-16 | AR-07 frame | Source position wins; a parseable presentation gives the method; an unparseable one gives `Class:line` with no invented method | test |
| U-17 | Thread label | Thread presentation text never changes the paused/running state | test |
| U-18 | Duplicate breakpoint | Repeated identical changes give one step; real condition or enable changes are kept; same file names in different folders stay distinct | test |
| U-19 | No debugger control | A static check that the plugin calls no resume, step, evaluate or stop APIs (a class-reference scan in the test) | test |
| C-01 | AR-04 | Real loopback POST with a good token → 204 and the event recorded; bad or missing token → 401 and not recorded | test |
| C-02 | AR-04 | 20 parallel POSTs → all recorded, none lost | test |
| C-03 | AR-04 | Malformed JSON, oversized body, slow sender and unknown project → non-2xx, counted, deadline applied | test |
| C-04 | AR-04 | Port conflict → falls back to a new port and notifies; disposal closes the socket (connect is refused afterwards) | test |
| C-05 | Replay | F1 through the real receiver gives the expected step list (golden semantic check, not a byte snapshot) | test |
| C-06 | AR-03 | With capture off no file is written; with capture on the file lands only in the configured git-ignored folder | test |
| R-01 | AR-06 | All F4 Eclipse runs are unchanged (existing `ActivityRunsTest`) | :report:test |
| R-02 | AR-06 | IntelliJ F1 model: the live model equals the HTML model; end reason and conclusion appear | :report:test |
| B-01 | Labels (Test B) | The rendered live and HTML pages contain no "Eclipse", "JDT" or "stdio" text when the host is IntelliJ; the Eclipse host keeps its labels | browserTest |
| B-02 | Stop button | Unsupported controls are absent from the DOM for IntelliJ | browserTest |
| B-03 | AR-03 | F2 hostile strings render as text; no script runs (console and DOM checks) | browserTest |
| B-04 | Failure and conclusion | Failed, interrupted and unknown calls look different; the conclusion block renders | browserTest |
| B-05 | Theme | The light and dark variables apply | browserTest |
| P-01 | Wiring | Listeners are registered; services are per project; a second project is isolated | platformTest |
| P-02 | REC-20 / AR-05 | Breakpoint snapshot via the non-blocking read action; no deprecated read API (also `-Xlint` clean) | platformTest |
| P-03 | Debugger events | A test debug session drives paused, resumed and stopped through the real `XDebuggerManager` listener path | platformTest |
| P-04 | Breakpoint callbacks | Records the real add/change sequence for a conditional breakpoint; feeds U-18 | platformTest |
| P-05 | AR-05 disposal | Project close and service dispose return promptly with queued work, cancel the check and close the receiver; nothing runs after dispose | platformTest |
| P-06 | AR-05 unload | Dynamic unload if the harness supports it; otherwise a documented manual check | platformTest / manual |
| UI-01 | Smoke | The sandbox IDE starts with the plugin; the tool window and strip are present | testUi |
| UI-02 | C11 | Opening the live view opens the editor tab; only one per project | testUi |
| UI-03 | Manual debug | A Java demo with a breakpoint: pause and resume appear in the strip and the model; Finish writes the report | testUi (if M0 proves it) |
| UI-04 | Conditional and exception breakpoints | As UI-03 | testUi (if M0 proves it) |
| UI-05 | Hook replay in a live IDE | F1 POSTed to the sandbox receiver; the model matches C-05 | testUi |
| A-01 | Live agent | Claude + IntelliJ MCP on the warm demo: the report contains a real pause and a conclusion; whether Claude found the bug with evidence is judged manually, not claimed by tests | manual opt-in |
| K-01 | Packaging | `buildPlugin` and `verifyPlugin` on 2026.2.5; clean build from a fresh checkout | releaseCheck |

### 10.8 Gates

| Gate | When | Who | Suites |
|---|---|---|---|
| G1 | Each component during development, and every delivery before reporting back | Owner runs, Claude fixes from the output | `test :report:test` |
| G2 | Delivery acceptance | Owner | `regressionTest` |
| G3 | Before merging to `main` or tagging a release | Owner | `releaseCheck`, then a manual checklist: P-06 if manual, the real-debugger UI cases if not automated, one visual check of the live view and report, and A-01 when a live agent run is wanted |
| CI | Push and pull request | GitHub | existing `check` + `verifyPlugin`; `browserTest` added once stable on Windows and Linux |

### 10.9 Work order inside v0.3

These are milestones inside one delivery, not review rounds.

- **M0: harness, sent first as a small build-only drop.** It answers questions that decide the tooling, and running it is the only thing needed from the owner before M1.
  - Gradle tasks from 10.5.
  - JUnit 4 → 5 migration.
  - Playwright smoke test.
  - Starter smoke test UI-01.
  - Platform task with P-01.
  - Three spikes: `jdk.httpserver` in the bundled runtime with the verifier's opinion; Driver starting a debug session; the test debug process for P-03.
- **M1:** C1, C2, C3, C6, C8 with U-01 to U-04, U-13 to U-15, F1, F2.
- **M2:** C4 lifecycle with U-05 to U-11, U-09 included.
- **M3:** C5 + C10 with U-12, U-16 to U-18, P-02 to P-05.
- **M4:** C7 receiver with C-01 to C-06.
- **M5:** C9 report changes with R-01, R-02, B-01 to B-05, plus `ORIGIN.md`.
- **M6:** C11 editor tab and strip with UI-02, UI-05 (and UI-03, UI-04 if M0 allows).
- **M7:** update `STATUS.md`, `handoff.md`, `project-brief.md`, `CHANGELOG.md`, and add the test guide `docs/testing.md` (suites, commands, exclusions, manual checklist).

M1–M7 ship as one delivery. Each milestone's tests ship with its code. The owner may run G1 at any milestone, and G2 once at the end.

### 10.10 Blockers and decisions

**Real blockers (none stops the start of work):**
1. Driver's ability to start a debug session (M0); its fallback is in 10.4.
2. Whether `jdk.httpserver` is available (M0); otherwise we keep and harden our own parser.
3. Fixture F3 from the warm-build rerun, for the last mapping rows.

**Decisions for the owner.** D1–D6 are as ChatGPT proposed in 7.5, with my refinements in 10.1. D7 is superseded by Section 9.

| ID | Decision | Recommendation |
|---|---|---|
| D1 | Lifecycle | Approve 10.1 AR-01 rows: 2-minute provisional grace, orphan expiry of 5 min, Finish hold, late-launch continuation |
| D2 | One investigation per project in v0.x, labelled; no `cwd` fallback | Approve |
| D3 | Raw capture off by default | Approve |
| D4 | Keep clipboard setup | Approve |
| D5 | Host labels, hidden Stop, end-reason and conclusion lines, breakpoint deduplication | Approve |
| D6 | Licence | Owner's choice; gates distribution, not v0.3 |
| D8 | Kotlin for `src/testUi` only (test-only, never shipped) | Approve; the official framework requires it in practice |
| D9 | Playwright (Java) for browser tests; Jest not adopted | Approve |
| D10 | Replace the hand-written HTTP parser with the JDK HTTP server if the M0 spike passes | Approve, conditional on the spike |
| D11 | Best-effort loss of an unfinished recording on abrupt shutdown, documented; checkpoint deferred | Approve |

The owner records approvals in Section 8. Implementation starts at M0 once D1–D5 and D8–D11 are approved; D6 stays open.

**Official sources checked on 1 December 2026:**
- JetBrains: [Integration tests intro](https://plugins.jetbrains.com/docs/intellij/integration-tests-intro.html) (Starter is JUnit 5 only; `testUi` task since Gradle plugin 2.20.0)
- JetBrains: [UI testing with Driver](https://plugins.jetbrains.com/docs/intellij/integration-tests-ui.html) (no JCEF coverage documented)
- JetBrains: [API interaction](https://plugins.jetbrains.com/docs/intellij/integration-tests-api.html) (`@Remote` with a plugin ID)
- JetBrains: [Gradle plugin types](https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-types.html) and [FAQ](https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-faq.html) (opentest4j and JUnit 4 workarounds)
- JetBrains Platform forum, [Remote-Robot long-term support](https://platform.jetbrains.com/t/intellij-ui-test-robot-long-term-support/2139): Starter and Driver are used for new UI tests
- Playwright: [Playwright for Java](https://playwright.dev/java/docs/intro) (1.64.0, headless by default, Windows 11+)
- Claude Code: [hooks reference](https://code.claude.com/docs/en/hooks), checked against the F1 capture
