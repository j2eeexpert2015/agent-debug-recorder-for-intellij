# For AI coding agents

Agent Debug Recorder is an IntelliJ IDEA plugin (Java, Gradle) that records how an AI agent debugs with IntelliJ's own
debugger and shows it as a live view and an HTML report. It only listens to the debugger; the one thing it says to
the agent is that the debugging skill was not loaded (REC-268).

## Read before touching code, in this order

1. [docs/developer/handoff.md](docs/developer/handoff.md): where the work stands
2. [STATUS.md](STATUS.md): open and finished items
3. [docs/user/features.md](docs/user/features.md): what the plugin does, by ID
4. [docs/developer/feature-code-map.md](docs/developer/feature-code-map.md): the feature's code, tests, settings and
   what else must change
5. the feature's design note in [docs/design](docs/design/) and [docs/developer/decisions.md](docs/developer/decisions.md)
6. [CONTRIBUTING.md](CONTRIBUTING.md): build, test, how changes are made
7. the code; fix any document that disagrees with it in the same change

## Rules that are easy to miss

- Follow JetBrains' standards (IntelliJ Platform SDK, the plugin template, Plugin DevKit, the Plugin Verifier); no
  internal or experimental API.
- The plugin never steps, evaluates or changes anything in the debugger and never edits IntelliJ's settings; it edits
  an agent's configuration only when the user runs a setup action, and only its own entries.
- Name the agent "the agent (Claude)", never "Claude" alone (`Steps.AGENT` in Java, `agT()` in the page).
- Java only; Kotlin only for the planned IDE UI tests.
- `report/` is a copy of the Eclipse plugin's module: list every local change in `report/ORIGIN.md`; never change the
  Eclipse repository from here.
- Tests are written with the code and do not depend on line endings. Ayan runs builds and tests; do not claim a result
  you did not see.
- Never put the hook token, chat links or private notes in the repository.
- Work rules in full: [docs/developer/working-agreement.md](docs/developer/working-agreement.md).
