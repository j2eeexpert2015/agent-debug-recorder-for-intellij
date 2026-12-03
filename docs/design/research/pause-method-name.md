# Research: the method name of a pause

1 Dec 2026. Question from Ayan: the rerun report showed `BatchPricingService.unknown:12`. Where can the plugin get the
method a program paused in, reliably? Status: decided by Ayan (1 Dec 2026): section 5 as written; built in v0.3 drop 2 (`JvmPauseWatcher`).

## 1. Why the report said `unknown`

The plugin (`Steps.frame`) read the method out of the debugger's display text for the top frame
(`XStackFrame` presentation, for example `price:12, BatchPricingService (org.example)`) with a regular expression. In
IntelliJ IDEA 2026.2 that text has another form, the expression did not match, and the plugin wrote `unknown`. The
display text is not an API; its format may change in any version.

## 2. What IntelliJ's MCP debugger tools return (official documentation)

Source: [MCP Server, Debugger toolset](https://www.jetbrains.com/help/idea/mcp-server.html.md), checked 1 Dec 2026.

| Tool | Position data returned | Method as a field |
|---|---|---|
| `xdebug_control_session` (WAIT_FOR_PAUSE) | status, `frameValues`, `breakpointErrorsTail`; the 1 Dec capture also shows `newPosition` = `filePath` + `line` (not in the documentation) | No |
| `xdebug_get_stack` | frames with `index`, `file`, `line`, `isCurrent`, `presentation` | No; only inside `presentation` (display text) |
| `xdebug_set_breakpoint` | breakpoint details, `lineText` | No |
| `xdebug_list_breakpoints` | `id`, `type`, `file`, `line`, `enabled`, `owner`, `condition`, … | No |
| `xdebug_get_threads` | `id`, `name`, `state`, `isCurrent`, … | No |

Result: no tool gives the method as data. The call log can confirm file and line, never the method. In the 1 Dec run
Claude did not call `xdebug_get_stack` at all.

## 3. Official interfaces checked (Ayan, 1 Dec: use the documented, public way)

| Interface | Module | Gives the method? |
|---|---|---|
| `XStackFrame` (`com.intellij.xdebugger.frame`) | Platform debugger API (`xdebugger-api`) | No. Only `getSourcePosition()` (file, line), the evaluator, and display text (`customizePresentation`). Language independent, so it has no notion of a method |
| `XSourcePosition` | Platform debugger API | No: file, line, offset |
| `DebuggerManager` (`com.intellij.debugger`) | Java debugger **openapi** (the Java plugin's public API module) | Gives the Java `DebugProcess` of a run: `getDebugProcess(ProcessHandler)` |
| `DebugProcess.addDebugProcessListener(listener, parentDisposable)` | openapi | Registers a `DebugProcessListener` |
| `DebugProcessListener.paused(SuspendContext)` | openapi | Called when the program pauses; marked "executed in manager thread" (the debugger's own thread, where JDI may be used) |
| `SuspendContext.getThread()` → `ThreadReferenceProxy.frame(0)` → `StackFrameProxy.location()` | openapi | The JDI `Location` of the top frame |
| `Location.method().name()`, `Location.declaringType().name()`, `Location.lineNumber()` | JDI (`com.sun.jdi`, the JDK's standard Java Debug Interface) | **Yes**: the method and class the JVM is executing |

Source code checked in [intellij-community](https://github.com/JetBrains/intellij-community), master, 1 Dec 2026:
`platform/xdebugger-api/.../frame/XStackFrame.java`, `java/debugger/openapi/.../DebuggerManager.java`,
`engine/DebugProcess.java`, `engine/DebugProcessListener.java`, `engine/SuspendContext.java`,
`engine/jdi/ThreadReferenceProxy.java`, `engine/jdi/StackFrameProxy.java`. None of the classes used is marked
`@ApiStatus.Internal`. `DebugProcess.getManagerThread()` and `getVirtualMachineProxy()` are marked
`@ApiStatus.Obsolete`; the plan does not use them.

The implementation classes looked at first (`JavaStackFrame`, `StackFrameDescriptorImpl` in `java/debugger/impl`)
are not needed.

## 4. How it fits the plugin

1. When a debug process starts (`XDebuggerManagerListener.processStarted`, already used), the Java part of the plugin
   (optional Java plugin dependency, as in drop 2) asks `DebuggerManager.getInstance(project).getDebugProcess(handler)`.
   For a non-Java session this is null and nothing more happens.
2. It adds a `DebugProcessListener`, removed with the session (parent disposable).
3. In `paused`, already on the debugger's thread: top frame's `Location` → class, method, line. Handed to the recorder
   (no waiting, failures caught).
4. The recorder joins it with the platform's pause event of the same session (file and line), and checks that the
   lines agree.

## 5. Decision (Ayan, 1 Dec 2026)

1. Method from the paused JVM (section 3, official openapi plus JDI), Java sessions only. Lambdas
   (`lambda$price$0`) shown as `price (lambda)`, inner classes with `.` instead of `$`.
2. If that is not available: the method from the source code (drop 2's `JavaFrameNamer`).
3. Otherwise: no method, and the step says why, with the raw frame text. Never a bare `unknown`.

Each pause gets one line saying where the name came from, for example
`Method: price, from the running program (JVM)` or
`Method: not found (no Java debugger; source line not inside a method). Frame text: "…"`.

To confirm in a platform or UI test: the order of `DebugProcessListener.paused` and `XDebugSessionListener.sessionPaused`
for one pause.
