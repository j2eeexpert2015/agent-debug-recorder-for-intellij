# Decisions

Owner decisions on this project, newest last. Until 1 Dec 2026 they were Section 8 of the
[architecture review](architecture-review-dialogue.md) (finding IDs AR-xx and D1–D11 refer to it); that section now
points here. A decision is changed only by a new row that says what it replaces.

## Decision log (from the architecture review, 1–2 Dec 2026)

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
| 1 Dec 2026 | D4 / AR-08 | Clipboard setup stays for now. Owner finds it too complicated: simplifying setup is the next research item (`docs/design/research/agent-setup.md`, REC-18) after v0.3 starts. | Owner | Decided; improvement pending |
| 1 Dec 2026 | D5 | Approved. The recorder never places, changes or removes breakpoints; "duplicate breakpoint changes" only means a repeated identical change is shown once in the report. | Owner | Decided |
| 1 Dec 2026 | D10 / AR-04 | Approved, conditional on the M0 check. | Owner | Decided |
| 1 Dec 2026 | D11 / AR-05 | Approved: an unfinished recording may be lost if the IDE closes abruptly; documented as a known limit. | Owner | Decided |
| 1 Dec 2026 | D6 / AR-06 | Licence: **Apache License 2.0** for this repository and the Eclipse repository (the owner applies it there; this project never changes the Eclipse repository). The JetBrains plugin template this repository came from is also Apache 2.0. | Owner | Decided |
| 1 Dec 2026 | AR-08 / REC-18 | One-click Set Up Claude Code approved: the token stays in the project's personal, git-excluded `.claude/settings.local.json` (option A); the working-agreement rule changed to "agent configuration only on request"; tool hooks only for IntelliJ's MCP server. Built first in v0.3 (drop 1). | `docs/design/research/agent-setup.md` | Decided; built, waiting for build and manual check |
| 1 Dec 2026 | AR-06 / AR-07 / duplicate breakpoint (drop 2) | Built differently from 10.1, simpler: the end reason goes into the report's existing conclusion field only when the agent gave no conclusion; the pause's method is read from the Java code (PSI, optional Java plugin) instead of being left out, and the frame text is kept as a technical line; the thread is shown by name without the JVM state (the rerun report read "RUNNING" as wrong); a breakpoint change is deduplicated when its text repeats in a row, not by identity. Late-launch continuation is not built yet. | Rerun report defects, 1 Dec; Ayan asked about `unknown` | Built in drop 2; revisable |

**Provisional values (revisable).** These are starting points, not proven limits. In code each one is a single named constant in one class (`RecordingLimits`, created in v0.3); `docs/developer/handoff.md` gets the same table in M7. Change a value in both places and record the change in this log.

| Value | Setting | Why this value | Revisit when |
|---|---|---|---|
| No-reply call → "outcome unknown" | 5 min, or end of turn | Longer than the 60 s cut-offs seen in Test B and than normal tool calls; short enough that a lost reply doesn't hold a recording open | Real runs show legitimate calls longer than 5 min |
| Agent conclusion length | 20 000 characters since 2 Dec 2026 (was 4 000), cut at a line end and never inside a code block, with a visible "… (N characters not shown)" marker | No industry standard exists for this. Test B's conclusion was about 1 800 characters, so 4 000 keeps a full conclusion with margin and keeps report and live-view size bounded. The existing 300-character limit for other values is far too short for a conclusion. | Real conclusions are regularly cut |
| Quiet period before auto-end (D1) | 5 min after the last relevant activity, with no active debug session | Owner's choice (1 Dec 2026), longer than the 2 min first proposed, so slow builds and agent thinking time don't split one investigation | Investigations end too late or get split |

Append subsequent rounds after this section; preserve history. Keep STATUS.md and handoff.md synchronized only after an actual agreed change or verified milestone.

## Later decisions (2–3 Dec 2026)

| Date | Topic | Decision | Where |
|---|---|---|---|
| 2 Dec 2026 | Live view look | The live view takes only IntelliJ's backgrounds and fonts (follows the IDE's theme) | REC-63 |
| 3 Dec 2026 | Stop and pause | End Investigation becomes Stop Recording (red, the same in the title bar and the live view); Pause / Resume during a recording dropped | REC-95, REC-97 |
| 3 Dec 2026 | Recording on/off | One per-project setting "Record agent debugging in this project", on by default | REC-98 |
| 3 Dec 2026 | Distribution | Both: a release by hand from `main` marked Latest (A), and `updatePlugins.xml` for updates (B); first stable 0.4.0 | REC-101 |
| 3 Dec 2026 | Brand | Option C: the Runtime Trace mark ending in a record dot, "See what your AI agent did in the debugger."; the same mark inside IntelliJ | REC-102, REC-104, REC-106, [branding.md](../design/branding.md) |
| 3 Dec 2026 | Docs | Arranged by reader (`docs/user`, `developer`, `design`, `testing`, `release`); `docs/project-brief.md` deleted (replaced by README, AGENTS.md and features.md) | REC-103 |
