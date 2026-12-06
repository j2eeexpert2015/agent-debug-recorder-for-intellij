---
name: intellij-debugging
description: Use when debugging a program with IntelliJ IDEA's debugger tools (xdebug_*, directly or through execute_tool), above all when starting a debug session: how to wait for a slow launch while IntelliJ builds, never to start a second one, how long to wait for the program to be ready, and how to write the final answer so the fix can be applied and checked.
---

# Debugging with IntelliJ IDEA's debugger tools

The tools are named below as IntelliJ IDEA lists them directly (`mcp__{{SERVER}}__xdebug_...`). In IntelliJ's router
mode they are not listed: call each one through `mcp__{{SERVER}}__execute_tool`, with the tool name and its parameters
as the command, for example `xdebug_get_debugger_status`. The rules below are the same in both modes.

## Starting a debug session

{{BUILD_FIRST}}- Start the debug session once, with `mcp__{{SERVER}}__xdebug_start_debugger_session`.
- IntelliJ IDEA builds the project before it starts the program (the run configuration's Before launch build), and it
  may first finish loading or indexing the project. This can take minutes.
- The call can end with a timeout, often after about 60 seconds, while IntelliJ is still building or starting the
  program. A timeout does not mean the launch failed: IntelliJ carries on.

## After a timeout, or a result without a running session

1. Do not call `mcp__{{SERVER}}__xdebug_start_debugger_session` again: a second launch would start the program twice.
2. Check `mcp__{{SERVER}}__xdebug_get_debugger_status` every 15 to 20 seconds, for up to {{MINUTES}} minutes in total from
   the launch call.
3. As soon as a session is there, continue with it, using the session id it reports.
4. If no session has appeared after {{MINUTES}} minutes, stop. Tell the user that IntelliJ IDEA did not start the debug
   session within {{MINUTES}} minutes, what the status showed, and that the IDE's Build and Run windows say why (for
   example a failed build: IntelliJ does not start the program then). Do not start another launch.

## After the debug session has started

A program such as a web application can need minutes before it answers requests: it starts more slowly in debug mode.

1. When you need it ready, check the readiness the user names (an endpoint, a line in the console) every few seconds,
   for up to {{READY_MINUTES}} minutes in total from the session's start. Do not wait with a fixed sleep instead.
2. Stop waiting early if the console shows a startup error or the debug session ends.
3. If it is still not ready after {{READY_MINUTES}} minutes, stop and tell the user the last response and what the
   application console shows.
4. A time limit in the user's own request takes the place of {{READY_MINUTES}} minutes.

## When you are asked to fix the bug

Before you change any code, see the reported failure yourself, for example by letting the failing test or request run
to its end, so the result before the fix can be compared with the result after it. If you could not, say so under
`## How to check`.

## Your final answer

Finish the investigation first. This section only says how to write your final answer; it does not change how you
debug.

Use these five headings, in this order. If a section does not apply or you cannot complete it reliably, say why under
it.

- `## Root cause`: explain the cause briefly. Keep what you observed at runtime apart from what you infer. Name the
  primary place as `File.java:line`, with its project-relative path if you can. Say if any uncertainty remains; if you
  are not sure of the cause, say so and do not present a fix as certain.
- `## Fix`: the smallest safe change, as before and after code, naming every affected file and any imports or
  configuration it needs. Mention the main regression risk, if any.
- `## Test`: a focused regression test that should fail before the fix and pass after it, if one fits. Say whether you
  actually ran it. If a test does not fit, describe a better check.
- `## How to check`: what to run again (the requests or commands you used) and what to expect before and after the fix.
  Keep recorded outcomes apart from predicted ones.
- `## Evidence`: only values you actually read during this investigation, each with its `File.java:line`, and briefly
  how they support the root cause.

Do not change project files or apply the fix unless the user's request asks you to. Do not claim that a fix or test was
applied, run or verified unless it was.
