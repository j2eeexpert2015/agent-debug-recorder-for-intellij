# Working agreement

How Ayan and the assistant work on this repository. Same rules as the Eclipse Agentic Debugger where they apply.

- **JetBrains standards first.** Follow the IntelliJ Platform Plugin SDK, the plugin template, Plugin DevKit inspections
  and the Plugin Verifier. No internal or experimental API. A deviation needs a written reason in `docs/handoff.md`.
- **Standard setup, research first.** Installation, administration and configuration, ours and on the agent side
  (Claude Code, Copilot), use only each product's official, documented mechanism: no tweaks. Before any feature, read
  the official docs and see how widely used open-source IntelliJ plugins do the same, write a short note in
  `docs/research/<topic>.md` with sources, decide with Ayan, then build. (Ayan, 30 Nov 2026.)
- **The plugin only watches and records.** It never steps, evaluates or changes anything in the debugger, never edits
  IntelliJ settings, and never edits agent configuration files (the user pastes hook settings himself).
- **The project builds on its own.** The `report` subproject is a copy of the Eclipse project's `report` module. The
  Eclipse repository is read and copied from, never changed from here; every local change to a copied file is listed in
  `report/ORIGIN.md`.
- **Recording never disturbs debugging** (Eclipse ADR-009): listeners hand over and return; all work runs on one
  background thread; failures are logged, never thrown back.
- **Deliveries.** One zip of complete files keeping the repository structure, a new name each time, plus one command
  that places the files and runs what is needed. Every delivery lists each change (file, where, before/after, why), says
  what was not checked, and updates `docs/handoff.md` and `STATUS.md` when they change.
- **Ayan runs builds and tests.** Normal deliveries run without tests (`runIde`); all tests and the Plugin Verifier
  before a merge (`docs/local-commands.md`).
- **Commands.** One line each, with a one-line note before it.
- **Git.** Ayan uses GitHub Desktop; no git commands in instructions. `main` plus one `work/<what>` branch per change.
- **Documentation.** `docs/project-brief.md` is the summary for any assistant joining (Claude, ChatGPT); keep it current
  with each delivery. `README.md` is for people installing the plugin. Tracking is in `STATUS.md`, the current state in
  `docs/handoff.md`, commands in `docs/local-commands.md`. Updated only when something actually changes.
