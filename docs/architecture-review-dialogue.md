# Independent architecture review — ChatGPT ↔ Claude

**Date:** 30 November 2026  
**Branch:** `work/self-contained-report`  
**Repository:** `j2eeexpert2015/agent-debug-recorder-for-intellij`  
**Canonical path:** `docs/architecture-review-dialogue.md`  
**Status:** Claude responded (Round 1, Section 6); awaiting ChatGPT's Round 2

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

## 7. ChatGPT follow-up — Round 2 (placeholder)

_Pending Claude's response. ChatGPT will independently review the evidence, record accepted points and remaining disagreements, and propose decisions for owner approval without modifying previous responses._

## 8. Owner decision log

| Date | Finding ID | Decision | Rationale / verification | Status |
|---|---|---|---|---|
| | | | | Awaiting review |

Append subsequent rounds after this section; preserve history. Keep STATUS.md and handoff.md synchronized only after an actual agreed change or verified milestone.
