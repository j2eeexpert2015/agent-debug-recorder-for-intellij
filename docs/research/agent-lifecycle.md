# Research: the agent's lifecycle (session ended, turn failed, waiting, interrupted)

*1 Dec 2026. Review of ChatGPT's "lifecycle architecture" proposal (PDF, 1 Dec) against the official Claude Code
documentation; Ayan's go at 16:49. Built in v0.3-16.*

## Goal

Show, without controlling Claude Code or the debugger, when the agent's session ends, its turn fails, it waits for
you, or it was probably interrupted, instead of "Agent working" until a timeout.

## What the documentation says (code.claude.com/docs/en/hooks, checked 1 Dec 2026)

| Fact | Consequence |
|---|---|
| Stop "does not run if the stoppage occurred due to a user interrupt. API errors fire StopFailure instead." | Esc is invisible to hooks |
| SessionEnd reasons: `clear`, `resume`, `logout`, `prompt_input_exit`, `other`; supports `command`, `http`, `mcp_tool` | Subscribed. Ctrl+C and closing the terminal are not documented: treated as "maybe nothing arrives" |
| StopFailure: `error`, optional `error_details`, optional `last_assistant_message`; http supported | Subscribed: a FAILED step, the turn ends |
| Notification: `notification_type` (`permission_prompt` after about 6 s; `idle_prompt` about 60 s after Claude finished and you haven't typed), `message`; http supported | Subscribed with matcher `permission_prompt|idle_prompt` |
| SessionStart supports only `command` and `mcp_tool` hooks | **Not used**: our hooks are HTTP, and the first prompt opens a recording anyway |
| PermissionRequest is a decision hook | **Not used**: a passive recorder stays out of the permission path; Notification covers "waiting for permission" |

## Mods API (code.claude.com/docs/en/plugins/mods/events, api, create)

`turn.complete` fires "including a turn the user interrupted, where `e.isAborted` is `true`", and a mod can reach the
recorder with `$.http.fetch`. But a mod is a second program (JavaScript plugin) every user must install, needs Claude
Code v2.1.287 or later, and some features newer versions. **Decision (Ayan, 1 Dec 17:00): no mod.** Hooks only;
Esc stays undetected, and the live view says "No agent activity" after two minutes without events.

## Decisions (agreed and disagreed with the proposal)

- Kept: passive recorder, HTTP hooks, shared report module, no new thread or framework; a small plain-Java reducer
  (`AgentLifecycle`) on the recorder's executor.
- Lifecycle events are recorded as **steps** ("Agent session ended (/clear)", "Agent turn failed: rate_limit",
  "Waiting for your permission", "Waiting for your input"), not as a new field in the report model: replay and saved
  reports carry them for free, the report layout does not change, the copied module needs no new fields. The live
  view's status line reads the newest one since the agent's last call.
- Session ended or turn failed = the agent's turn is over: open calls get "no reply", and the recording finishes as
  after a final answer: at once without a debug session, otherwise when the program ends (or Finish). Ayan, 16:49:
  keep recording while the program runs. The program is never stopped.
- No event for 2 minutes (and the program not paused): "No agent activity for N" instead of "Agent working".
- Late events never open a recording or change a finished one.
- Existing setups lack the new hooks: Inspect says NEEDS_UPDATE and the IDE offers the update at startup.

## Revised 1 Dec 2026, 19:00-21:16 (v0.3-25): the recording follows Claude, not the debugger

A test run showed the gap in the rules above: the agent's two launches timed out, its turn ended, and IntelliJ started
the program 17 s later. That became a second, debugger-only recording, which later contained a `/clear` and an
"ended without the agent's answer" text. The debugger never knows about a prompt or an answer; only Claude does (its
hooks). Ayan's rule: **"Claude starts, we start; Claude answers, we stop. /clear is not our part."**

- **Start:** your prompt (UserPromptSubmit). The agent's first hook event also starts one when the recorder came up in
  the middle of a turn. A debug session, a pause or a breakpoint change without a prompt is not recorded; the
  program's state is kept, and the next recording starts with "At the start: program paused at ...".
- **Each answer of Claude (Stop):** Claude's message is a step, then "When Claude answered: program paused at X /
  running / ended", then the report is written. IntelliJ keeps the debug session on (the debug buttons stay active),
  so the report never waits for the program to end. Comparison samples: `Sample-A/B-today/after.html`,
  `report-end-comparison.png` (1 Dec 20:36-20:48).
- **Your reply in the same Claude conversation** (same hook `session_id`) continues the same investigation, with what
  the debugger did in between (the pause the request you were asked to send caused), and the report is written again
  in place. Claude sends the same Stop whether it asks you something or gives its final answer, so every Stop writes
  the report and "the end" is simply the last answer with no reply after it.
- **A prompt from another conversation** (`/clear` gives a new session ID, as does a new `claude`) closes the
  investigation: its report stays as written at Claude's last answer; with no answer at all it is written then, ended
  without one.
- **Removed:** Start Recording, Finish Recording, the 5-minute quiet end, waiting for the program to end, and the
  SessionEnd and "waiting for your input" steps (the hooks stay in the setup; the recorder ignores them). Kept:
  StopFailure (Claude's failed message, ends the turn like an answer) and the permission Notification (Claude asking
  you; it ends nothing).
- **The conversation in the report:** your prompt and replies ("You: ...") and Claude's answers, questions and
  permission requests ("Claude: ...") are steps with a `Message:` technical line. The page draws them as messages in
  the Timeline, Claude's red and yours blue (Ayan chose red over yellow, 21:16), the text in a bubble; the newest
  glows while the view is live and stops when the next entry arrives; the status line says YOUR TURN, NEEDS YOU or
  AGENT WORKING from the newest message. They are not tool calls: the call log and the diagram leave them out.
- **Parked:** Claude's words during a turn (MessageDisplay hook: fires per batch of lines as a message is shown,
  carries turn and message IDs and `final`; display only, Claude Code waits for each call). The documentation does
  not say whether `http` hooks run for it; to test before building (REC-57).

## Revised 1 Dec 2026, 22:57 (v0.3-27): who decides that it is finished

Ayan's run showed the report saying FINISHED while the live view said YOUR TURN, still blinking. Claude's Stop hook
only says that a turn ended; it cannot say that the investigation is over, because the next prompt may continue it.
Agreed (all four):

- **Mark as Finished** in the tool window title bar ends the open investigation. The report gets a last step
  "Investigation finished: you marked it as finished" ("... another Claude conversation started" when that ends it)
  and is written once more, so it also holds what happened after Claude's last answer. Hook events of that
  conversation are ignored afterwards until your next prompt, which starts a new investigation.
- **CLAUDE ANSWERED** is the status of a report written at Claude's answer; FINISHED only once that last step exists.
- **Blinking:** YOUR TURN / NEEDS YOU and the newest message blink only while the message is the newest step and less
  than 2 minutes old.
- **Late launch:** the recorder's own measurement, under "Debug session started" in the Timeline: "223 s after
  Claude's launch call for it timed out". Not Claude's words: Claude's launch call returned a timeout after about 60 s
  while IntelliJ was still building (the Maven project was not loaded), and IntelliJ started the queued session later.

## Revised 1 Dec 2026, 23:26-23:40 (v0.3-28): only explicit signals end it

Ayan: /clear, exit, /resume, logout and the recorder's button all end the investigation; anything after that is a new
report. The words of a prompt never do ("stop it", "end it", "okay" could mean anything). Decided:

| Signal | Last step | Status |
|---|---|---|
| SessionEnd `clear` / `resume` / `logout` / `prompt_input_exit` / `other` | Investigation ended (SessionEnd - <reason as sent>), first line in words ("Claude Code sent SessionEnd with reason clear (/clear).") | FINISHED if Claude answered, else ENDED |
| Mark as Finished | Investigation ended (from recorder - Mark as Finished) | same |
| Prompt from another conversation, no SessionEnd before it | none: the last report stays as written at Claude's answer (CLAUDE ANSWERED); a new investigation starts | - |
| Single Ctrl+C / Esc | nothing arrives (Stop does not run on a user interrupt; a cancelled tool does not fire PostToolUseFailure) | - |
| Debugger events with no open investigation | not recorded | - |

"Ended", not "Stopped": STOPPED in the shared page means the program was stopped and cleaned up. A SessionEnd of
another conversation (a second terminal) changes nothing. Claude Code gives SessionEnd hooks 1.5 s by default, so a
killed terminal may send nothing. To check in a run: which reason Ctrl+C twice, /exit and closing the terminal send.

