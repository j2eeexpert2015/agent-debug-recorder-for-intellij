# Where this module came from

`report/src` is a copy of the `report` module of the Eclipse Agentic Debugger, so that Agent Debug Recorder builds on
its own, without the Eclipse project.

| What | Value |
|---|---|
| Source | `j2eeexpert2015/agentic-debugger-for-eclipse`, folder `report/src` |
| Commit | `6b3aabd8c6953147897efb87c95ecd6f3f629302` ("Clarify online and offline installation (#4)", 30 Nov 2026 18:20 IST) |
| Copied | 30 Nov 2026, all of `src/main` and `src/test` (32 Java files, `activity-app.js`, `activity-app.css`, 5 recorded runs) |
| Package names | Unchanged (`org.learningfromexperience.agentdebug.report.*`) |
| Build | Maven `pom.xml` replaced by `report/build.gradle.kts` (Java release 21, JUnit 5) |

## Rules

- The Eclipse project is never changed from here. Improvements flow by deliberate copying, in either direction.
- Every change made here to a copied file is listed below, so a later sync knows what to keep.
- To take a newer Eclipse version: copy `report/src` again, re-apply the changes listed below, update the commit above,
  and run `gradlew.bat :report:test`.

## Changes made here since the copy

| Date | File | Change | Why |
|---|---|---|---|
| 1 Dec 2026 | `report/build.gradle.kts` (not a copied file) | Playwright test dependency; `test` excludes the tag `browser`; new task `browserTest` runs it | Browser tests of the page and report (`docs/testing.md`) |
| 1 Dec 2026 | `src/main/java/.../activity/ActivityPage.java` | Constant `RECORDED`; for that mode: no "After it finishes" line, "the recorder cannot verify it" instead of "Eclipse cannot verify it" (page and Markdown), the Investigation ID text no longer says the agent passes it | The recorder only watches IntelliJ; the Eclipse wording was false there (rerun report, 1 Dec) |
| 1 Dec 2026 | `src/main/resources/.../activity/activity-app.js` | `isIJ()`, `hostText()`, `hostLinks()`: in mode `RECORDED` the diagram, routes and labels name IntelliJ IDEA and its debugger, not the Eclipse plugin; no Stop button; no "Cleaned up automatically"; the end reason comes from the conclusion; "The agent finished its turn" | Same reason |
| 1 Dec 2026 | `src/test/java/.../activity/ActivityBrowserTest.java` (new, not in Eclipse) | Renders the report and the live view in headless Chromium; checks no script errors and that typed text never becomes HTML or script | Same reason; a candidate to copy back to Eclipse by hand. BR-03 (1 Dec): a recorded investigation shows no "Eclipse" text |

No copied file has been changed.
