# Research: where the live view goes (full view in an editor tab)

*1 Dec 2026. Built in v0.3 drop 3 (zip v0.3-7): `RecordingVirtualFile`, `RecordingFileEditorProvider`, `RecordingFileEditor`, `LiveView`, `RecorderStatusPanel`, `OpenFullViewAction`; opens by itself on start (registry key `agent.debug.recorder.open.on.start`, on by default). Layout checked at the editor-tab sizes with `docs/developer/tools/ide-view-simulator.html` and browser test BR-04.*

*Decision asked for: option C, full live view in an editor tab plus a compact status strip in the tool
window. Ayan agreed to C on 1 Dec 00:11, subject to this research.*

## Problem

The live view (timeline, agent and debugger diagram, call log) is only useful when it is seen whole. Docked at the
bottom, only a strip fits (Test B screenshots, 30 Nov).

## Options considered

| | What | Verdict |
|---|---|---|
| A | Tool window in Window/Float mode | Works today with no code (⋮ → View Mode → Window); the user's own choice. The plugin could set it as the default, but a separate window is easy to lose behind the IDE. Kept as the user's option |
| B | Full view only in an editor tab | Loses the always-visible status while the user works in the editor |
| C | Editor tab for the full view, plus a compact strip in the tool window | **Chosen** |

## How IntelliJ and its plugins do it (sources)

- **The standard mechanism is a custom file editor.** For showing a web page where a file editor normally is, JetBrains
  staff advise implementing `com.intellij.openapi.fileEditor.FileEditor` and `FileEditorProvider`, with
  `FileEditor.getComponent()` returning the component that embeds the browser.
  https://intellij-support.jetbrains.com/hc/en-us/community/posts/15757368630418
- **For content that is not a real file, use an in-memory file.** The advice for non-file content in the main editor
  area is a `FileEditorProvider` with in-memory files from `LightVirtualFile`.
  https://intellij-support.jetbrains.com/hc/en-us/community/posts/360002970339
- **The precedent is the Markdown plugin.** It renders its preview tab via JCEF in IntelliJ Community.
  https://intellij-support.jetbrains.com/hc/en-us/community/posts/360010449220
- **More precedents:** JetBrains points to the Platform Explorer list of real `fileEditorProvider` implementations
  and warns that implementing an editor is not trivial.
  https://plugins.jetbrains.com/intellij-platform-explorer/extensions?extensions=com.intellij.fileEditorProvider
- **Not chosen: `HTMLEditorProvider.openEditor`.** Staff mention it, but it lives in an `impl` package, and a plugin
  author reports two problems: there is no way to load new HTML in the open editor, and reloading breaks after the tab
  is dragged to another group.
  https://platform.jetbrains.com/t/problems-with-htmlfileeditor/1194
- **Known pitfalls of JCEF in editor tabs:**
  - a blank page after switching editors:
    https://intellij-support.jetbrains.com/hc/en-us/community/posts/4402822744978
  - editor state lost when the tab moves to another split:
    https://platform.jetbrains.com/t/how-to-preserve-the-state-of-a-virtualfile-that-does-not-physically-exists-in-the-filesystem/2792
- **JCEF itself.** Call `JBCefApp.isSupported()` first; since 2026.2, declare `com.intellij.modules.jcef` (already
  done). https://plugins.jetbrains.com/docs/intellij/embedded-browser-jcef.html

## Design that follows (to build after approval of the delivery scope)

- **Provider.** `RecordingFileEditorProvider`, registered as `fileEditorProvider`, accepts only our own
  `RecordingVirtualFile`: a `LightVirtualFile`, one per project, with `equals` and `hashCode` per project, so the same
  tab is reused instead of opening a second one. It is not tied to any real file type, so it never takes over a user's
  file.
- **Editor.** `RecordingFileEditor` holds the existing `ActivityPanel` (JCEF, `activity-app.js`).
  - The page is never reloaded: updates go through `adUpdate(model)` from the project's `ActivityStore`, exactly as
    the tool window does today. This avoids the reload problem reported for `HTMLEditorProvider`.
  - State lives in the `ActivityStore`, not in the editor. When the tab is moved to another split or window and the
    platform creates a new editor, the new one shows the current state at once. This avoids the moved-tab pitfall.
  - On becoming visible again, it pushes the current model, which guards against the blank-after-switch report.
- **Tool window.** It becomes the compact strip: status (Recording / Not recording), the current pause, and the
  actions Start, Finish, Open full view, Open reports, Copy hook configuration. It does not render the full picture.
- **Opening.** The full view opens by itself when an investigation starts. This can be turned off later in settings
  (same decision as Eclipse: "Agent Activity opens by itself when an investigation starts"). It never steals focus
  from the editor the user is typing in.
- **Placement stays with the user.** The tab can be split, dragged into its own window or onto another monitor;
  IntelliJ handles that.
- **Without JCEF.** The strip says the live view needs the embedded browser, and "Open full view" opens the last HTML
  report in the system browser instead.

## To verify while building

- That the platform creates a new `FileEditor` when the tab is dragged to another window, and that disposing the old
  one disposes its browser (no leak).
- Focus: opening the tab without taking keyboard focus from the active editor (`FileEditorManager` open options).
- Behaviour when the project closes with the tab open: the tab must not be restored as a broken file on reopen; check
  `LightVirtualFile` behaviour, and if needed exclude it from the editor history.
