# Handoff

The current state, for whoever picks up the work next. Not a log: sections are replaced when they change; finished work
is in `STATUS.md` and in git.

**Read before touching code** (the same order as [AGENTS.md](../../AGENTS.md)):

1. this file
2. [STATUS.md](../../STATUS.md): open and finished items
3. [features.md](../user/features.md): what the plugin does, by ID
4. [feature-code-map.md](feature-code-map.md): the feature's code, tests, settings, what else must change
5. the feature's design note in [docs/design](../design/) and the [decisions](decisions.md)
6. [CONTRIBUTING.md](../../CONTRIBUTING.md): build, test, how changes are made
7. the code; fix any document that disagrees with it in the same change

## 1. Environment

| What | Value |
|---|---|
| Repository | GitHub `j2eeexpert2015/agent-debug-recorder-for-intellij` (public, Apache 2.0); on Ayan's machine `C:\All_GitHub_Desktop\agent-debug-recorder-for-intellij` |
| Demo projects | `C:\All_GitHub_Desktop\agentic-debugging-demo-applications`: run configuration DebuggingDemoApplication, port 8085, order ORD-1001 |
| Machine | Windows 11 VM `vm2`; JDK 25 on `JAVA_HOME`; Git for Windows; Claude Code; GitHub Desktop (no git commands) |
| Build | Gradle wrapper, IntelliJ Platform Gradle Plugin, target IntelliJ IDEA 2026.2.5, since-build 262 (no upper limit); `runIde263` for 2026.3 |
| Code | Java only; Kotlin only for the planned IDE UI tests (decision D8) |
| Sister project | `j2eeexpert2015/agentic-debugger-for-eclipse`: read and copied from (`report/ORIGIN.md`), never changed from here |

## 2. How a delivery is checked

Ayan applies the zip and runs the command that comes with it: `regressionTest` always, `runIde` when the delivery needs
a trial in the sandbox, then checks what the delivery lists and sends results (log, screenshots, video). The assistant
does not claim a result it has not seen. Details: [CONTRIBUTING.md](../../CONTRIBUTING.md) and
[working-agreement.md](working-agreement.md).

## 3. State of `main`

- **Released:** 0.4.1 (4 Dec 2026), marked Latest on GitHub with `updatePlugins.xml`: new icons from the mark, What's
  New from the CHANGELOG, the new README and docs. 0.4.0 (3 Dec) was the first release.
- **Version in development:** 0.4.2 (`gradle.properties`); pre-releases `0.4.2-build.<n>` from each merge.

## 4. In flight

- `work/dependabot-ci` (REC-110): Dependabot pull requests are tested by the Build workflow; Dependabot weekly and
  grouped. Then: `@dependabot rebase` on #8 (Playwright) and the recreated #1 (Gradle wrapper), merge when green.
- To check after 0.4.1: IntelliJ offers 0.4.1 as an update where 0.4.0 is installed from the repository URL.

## 5. Next and open decisions

- Ayan, by hand on GitHub: upload `docs/images/social-preview.png` (Settings > General > Social preview); paste the
  About text from [branding.md](../design/branding.md).
- Decide on model usage per investigation (REC-108, transcript or telemetry) and on cleaning up at uninstall (REC-109).
- Open: REC-99 and REC-100 (parked), REC-107 (IntelliJ's own MCP server error; report it to JetBrains), the Kotlin UI
  tests (REC-91), JetBrains Marketplace (REC-14), Dependabot pull requests #1, #7, #8.
- Shared with the Eclipse plugin: if the live view does not follow the newest step in Tabs mode under JCEF, take the
  Eclipse fix for its OPEN-100 into the copied `report` module instead of fixing it separately.

## 6. Last delivery

`agent-debug-recorder-course-run-findings.zip` (6 Dec 2026, on `work/setup-check-and-pause-values`): the recorder
findings from the IntelliJ course runs (project doc `claude/recorder-findings-from-course-runs.md`, items 3 and 5 to 8):
code changes (REC-111), background tasks (REC-132), router or direct mode (REC-133, start-time detection open),
permission wait (REC-134), refused calls by cause (REC-135). Item 4 was REC-128. Tests U-74 to U-76, R-31, R-32,
CF-01 to CF-05; R-18 and SET-19 updated. Before it:
`agent-debug-recorder-dependabot-ci.zip` (4 Dec 2026): `build.yml` (`pull_request` for Dependabot branches),
`dependabot.yml` (weekly, grouped, no JUnit major), CONTRIBUTING, STATUS (REC-110), this handoff. Before it:
`agent-debug-recorder-menu-icon.zip`, merged as #15/#16.

## 7. Noticed, not started

- IntelliJ still tries to reopen the live view's editor tab after a restart; no public API prevents it (REC-81).
- The README has no screenshot of the live view yet; one from Ayan's own recording (nothing personal in it) would help.
