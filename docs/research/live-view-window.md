# Research: the live view in tabs, at the bottom and in a separate window

*1 Dec 2026, Ayan's decisions in the chat of 1 Dec (16:07–16:28). Built in v0.3-14.*

## What Ayan asked for

- A second way to see a recording, **like IntelliJ's Profiler**: tabs at the top, one part per tab. HTML, not native
  Swing, and the existing one-page view left as it is.
- Tabs in this order: **Communication** (the diagram), **Timeline**, **Call log**, **Runtime sequence**,
  **Conclusion**, **Prompt**, **Agent details**. (Pauses, Breakpoints and Events were shown in a mockup and left out;
  their drawing code stays in `agent-view.js`, unused, until decided.)
- The view at the **bottom**, like the Profiler: nothing recorded yet, the strip and Recent reports (a home view);
  from the first recording on, the recording in tabs, updating live. Plus **Open in Editor** (was "Open full view") and
  **Open in Separate Window**.

## Decisions

| Question | Decision | Why |
|---|---|---|
| One file or two for the report | One page, a **One page / Tabs** switch inside it | One model, one writer, one set of tests; the tabs reuse the page's own parts, so a fix shows in both; the file grows by the tab script only |
| Default view | Tabs for a recording made by watching IntelliJ (mode `RECORDED`); the one-page view otherwise | Eclipse's page keeps its behaviour if it takes the file over |
| Where the tab code lives | `agent-view.js` / `agent-view.css` next to `activity-app.*` in the shared `report` module, appended by `ActivityApp` | Live view, editor tab, separate window and report all load `ActivityApp`'s page |
| Editor tab opening by itself on start | **Off** by default now (registry `agent.debug.recorder.open.on.start`); the tool window shows by itself instead (`agent.debug.recorder.show.tool.window.on.start`, on) | Ayan: by default at the bottom, like the Profiler |
| Separate window | A non-modal `DialogWrapper` without buttons, size remembered (`getDimensionServiceKey`) | Documented for plugins ("some non-modal dialogs", SDK: DialogWrapper). The editor's "open in new window" route needs `FileEditorOpenOptions`, which is `@ApiStatus.Internal`, and its signature has broken plugins between versions (JetBrains forum, 2024–2025) |

## Not done

- A native tab strip (JBTabs). Ayan chose HTML.
- Pauses, Breakpoints, Events tabs (mockup only).

**Update 1 Dec 21:35 (v0.3-26):** the tabs now come from the Eclipse page (built into `activity-app.js`, tab set
Timeline, Communication and call log, Runtime sequence, Prompt, Conclusion, Agent details); `agent-view.js`/`.css` are
removed. IntelliJ still opens in Tabs.

**Update 2 Dec 17:01 (v0.3-38):** the separate window is a `FrameWrapper` (IntelliJ Platform, public, used by other
plugins such as Kotlin's) instead of the non-modal `DialogWrapper`. On Windows a dialog has only a close button and no
taskbar entry, so it could not be minimized or maximized (Ayan). `FrameWrapper` makes a frame (`isDialog = false`):
minimize, maximize and a taskbar button; its size and place are kept under `AgentDebugRecorder.LiveViewFrame`; the
first time it opens maximized (`loadFrameState` with no saved state). It closes with its project. Checked in the
intellij-community source (master, 2 Dec 2026): constructor `(project, dimensionKey, isDialog, title, component)`,
`show()`, `close()`, `isDisposed`, `getFrame()`, `protected open loadFrameState(WindowState?)`; only `getStatusBar()` is
marked obsolete.
