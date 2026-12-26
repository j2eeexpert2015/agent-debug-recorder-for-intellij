# Contributing and developer handbook

How to build, test and change Agent Debug Recorder. For users: [README](README.md). For an AI coding agent:
[AGENTS.md](AGENTS.md) first.

## 1. What you need

| Tool | Version | Why |
|---|---|---|
| JDK | 25 on `JAVA_HOME` (Gradle picks the toolchain the IntelliJ Platform needs) | Build and tests |
| IntelliJ IDEA | 2026.2 or later | To work on the code; `runIde` downloads its own copy for the sandbox |
| Git | Git for Windows, or GitHub Desktop | Get the code; Claude Code also needs Git for Windows for shell commands |
| Claude Code | current | To try a recording end to end |

Nothing else: Gradle comes with the repository (`gradlew`, `gradlew.bat`), and the browser tests download Chromium once.

## 2. Get the code and build

```
git clone https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij
cd agent-debug-recorder-for-intellij
gradlew build
```

The first build downloads Gradle and IntelliJ IDEA (1–2 GB). Two Gradle projects: the plugin (root) and `report` (the
live view page and the HTML report, a copy of the Eclipse plugin's module, see `report/ORIGIN.md`).

| Task | What comes out |
|---|---|
| `gradlew runIde` | A sandbox IntelliJ IDEA 2026.2.5 with the plugin (`runIde263`: 2026.3) |
| `gradlew buildPlugin` | `build/distributions/agent-debug-recorder-for-intellij-<version>.zip` |
| `gradlew verifyPlugin` | IntelliJ Plugin Verifier report in `build/reports/pluginVerifier` (downloads several IDEs) |
| `gradlew getChangelog --unreleased` | The `[Unreleased]` section of CHANGELOG.md, as the build reads it |

Windows one-liners for each of these: [docs/developer/local-commands.md](docs/developer/local-commands.md).

**Into your normal IntelliJ** (the sandbox has its own settings, MCP setup and receiver port): `gradlew buildPlugin`,
then Settings > Plugins > ⚙ > Install Plugin from Disk… and pick the zip. Close the sandbox first; both would use the
hook receiver.

## 3. Tests

| Kind | Command | What | Time |
|---|---|---|---|
| Fast | `gradlew fastTest` | Plain Java tests of the plugin | seconds |
| Plugin | `gradlew test` | Fast tests plus IntelliJ platform tests (headless IDE) | about a minute |
| Report | `gradlew :report:test` | The report module's own tests | seconds |
| Browser | `gradlew :report:browserTest` | The live view page and report in headless Chromium (Playwright) | about a minute |
| All | `gradlew regressionTest` | All of the above | a few minutes |
| Packaging | `gradlew buildPlugin verifyPlugin` | The zip and the Plugin Verifier | minutes |

Every test has an ID (U-, R-, BR-, SET-, …), listed with what it checks in [docs/testing/testing.md](docs/testing/testing.md).
Tests do not depend on line endings (a Windows checkout may have CRLF).

## 4. Everyday scenarios

| You want to | Do |
|---|---|
| Try a change by hand | `gradlew runIde`, open the demo project, Set Up Agent Recording (Claude Code), start `claude` in the IDE's terminal, give a debugging prompt |
| Check the page at IDE sizes | `docs/developer/tools/ide-view-simulator.html` with a report; BR-04 tests the same sizes |
| See why a recording looks wrong | Turn on capture files (registry `agent.debug.recorder.capture.hooks`), run again, read `debug-reports/capture/*.jsonl` |
| Find the code of a feature | [features.md](docs/user/features.md) for its ID, then [feature-code-map.md](docs/developer/feature-code-map.md) |
| Prepare a release | [docs/release/releasing.md](docs/release/releasing.md) |

## 5. Before a commit

`gradlew regressionTest` green, every test, not only the related ones. Before a merge into `main` also
`gradlew buildPlugin verifyPlugin`. GitHub runs `regressionTest` on Windows for every push.

## 6. How changes are made

1. Find the feature in [features.md](docs/user/features.md) and its row in
   [feature-code-map.md](docs/developer/feature-code-map.md); read its design note.
2. Evidence before changes: a log, a capture, a screenshot or a failing test shows the problem first.
3. Research before features: the official documentation (IntelliJ Platform SDK, Claude Code) and how well-known
   open-source plugins do it, in a short note under `docs/design/research/`. JetBrains' standards win.
4. Anything visible: a mockup first (old and new, light and dark).
5. Tests with the code, not after.
6. Update the documents in the same change: features, the map, testing.md, CHANGELOG `[Unreleased]`, STATUS, the
   handoff; `report/ORIGIN.md` for any change to a copied report file.

The plugin only listens (its one word to the agent: that the debugging skill was not loaded, REC-268): no stepping, evaluating or changing anything in the debugger, no edits to IntelliJ's
settings; recording never disturbs debugging. The agent is always named "the agent (Claude)", never "Claude" alone.
Java only, except the planned IDE UI tests (Kotlin). The full working rules: [working-agreement.md](docs/developer/working-agreement.md).

## 7. Branches and releases

`main` plus one `work/<what>` branch per change, from an up-to-date `main`, merged by pull request. Dependabot opens weekly pull requests for
dependency updates (grouped minor and patch); GitHub tests them like a work branch before you merge. A merge publishes a
pre-release `<version>-build.<n>`; a release is made by hand from `main` (GitHub Actions > Build > Run workflow >
release), marked Latest, with `updatePlugins.xml`. Steps: [releasing.md](docs/release/releasing.md).

## 8. Troubleshooting the build

| Problem | Do |
|---|---|
| `:test` hangs at the end | It stops itself after 15 minutes with an error; the tests run without JCEF on purpose |
| Browser tests fail at once | Chromium download blocked: run `gradlew :report:installChromium` on a network that allows it |
| `runIde` and your own IntelliJ fight over the hook port | Close one; then Set Up Agent Recording (Claude Code) again in the one you use |
| Configuration cache warnings after changing `gradle.properties` | Expected once; the next run reuses the cache |

## 9. Documentation

| Folder | For | Documents |
|---|---|---|
| root | everyone | [README](README.md), [CHANGELOG](CHANGELOG.md), [STATUS](STATUS.md), [AGENTS](AGENTS.md), this file, LICENSE, NOTICE |
| `docs/user` | users | [features.md](docs/user/features.md) |
| `docs/developer` | developers and agents | [handoff](docs/developer/handoff.md), [feature-code-map](docs/developer/feature-code-map.md), [decisions](docs/developer/decisions.md), [working agreement](docs/developer/working-agreement.md), [local commands](docs/developer/local-commands.md), [architecture review](docs/developer/architecture-review-dialogue.md), `tools/` |
| `docs/design` | design | [branding](docs/design/branding.md) and its mockups, [research notes](docs/design/research/) |
| `docs/testing` | tests | [testing.md](docs/testing/testing.md) |
| `docs/release` | releases | [releasing.md](docs/release/releasing.md) |
| `report/ORIGIN.md` | the copied report module | what came from Eclipse and what changed here |
