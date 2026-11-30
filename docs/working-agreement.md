# Working agreement

How Ayan and the assistant work on this repository. Same rules as the Eclipse Agentic Debugger where they apply.

- **JetBrains standards first.** Follow the IntelliJ Platform Plugin SDK, the plugin template, Plugin DevKit inspections
  and the Plugin Verifier. No internal or experimental API. A deviation needs a written reason in `docs/handoff.md`.
- **The plugin only watches and records.** It never steps, evaluates or changes anything in the debugger, never edits
  IntelliJ settings, and never edits agent configuration files (the user pastes hook settings himself).
- **Recording never disturbs debugging** (Eclipse ADR-009): listeners hand over and return; all work runs on one
  background thread; failures are logged, never thrown back.
- **Deliveries.** One zip of complete files keeping the repository structure, a new name each time, plus one command
  that places the files and runs what is needed. Every delivery lists each change (file, where, before/after, why), says
  what was not checked, and updates `docs/handoff.md` and `STATUS.md` when they change.
- **Ayan runs builds and tests.** Normal deliveries run without tests (`runIde`); all tests and the Plugin Verifier
  before a merge (`docs/local-commands.md`).
- **Commands.** One line each, with a one-line note before it.
- **Git.** Ayan uses GitHub Desktop; no git commands in instructions. `main` plus one `work/<what>` branch per change.
- **Documentation.** `README.md` is for people installing the plugin. Tracking is in `STATUS.md`, the current state in
  `docs/handoff.md`, commands in `docs/local-commands.md`. Updated only when something actually changes.
