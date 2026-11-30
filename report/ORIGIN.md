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

None.
