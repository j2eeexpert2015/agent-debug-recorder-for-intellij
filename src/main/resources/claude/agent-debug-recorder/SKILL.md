---
name: agent-debug-recorder
description: Use whenever the user asks to debug with IntelliJ IDEA or its debugger, to find out why a Java or Kotlin program, test or request fails or gives a wrong result, to use a breakpoint, conditional breakpoint, exception breakpoint or logpoint, to show the value that proves a cause, or to fix a bug after debugging it. Load it before the first call to IntelliJ's debugger tools (xdebug_* and jvm_debug_*, directly or through execute_tool). It says how to wait for a slow launch and never start a second one, how to reproduce a problem the user describes in words, how to debug tests that fail only together, and how to write the final answer, which the recorded report is drawn from.
---

# Debugging with IntelliJ IDEA's debugger tools

The debugger tools start with `xdebug_` or `jvm_debug_`. They are named below as IntelliJ IDEA lists them directly
(`mcp__{{SERVER}}__xdebug_...`). In IntelliJ's router mode they are not listed: call each one through
`mcp__{{SERVER}}__execute_tool`, with the tool name and its parameters as the command, for example
`xdebug_get_debugger_status` with `projectPath`. The rules below are the same in both modes.

Check this first. If neither the `xdebug_` tools nor `mcp__{{SERVER}}__execute_tool` are available, or your first call
to them cannot reach IntelliJ IDEA, say at once that IntelliJ IDEA's MCP server is not reachable (IntelliJ IDEA must be
open on this project with its MCP server on) and stop: do not debug, change or check the code in another way.
Pass `projectPath` (the project's folder) with this first call and with every call after it: without it IntelliJ
refuses the call when it cannot tell which project you mean.

## The answer in short

The report the user reads is drawn from your final answer, so it needs these headings, in this order: `## Root cause`,
{{#PICTURE}}
`## What happened` (always one table, by case or by step),
{{/PICTURE}}
`## Fix`, `## Test`, `## How to check`, `## Evidence`. The last section of this file says what each one holds. If you
have not seen that section (this file was cut when you read it, or the conversation has become long), read it before you
answer.

## Tool names and arguments

In router mode IntelliJ does not list its tools or their arguments. If IntelliJ's own `ij-debugger` skill is
installed, take the commands and arguments from it. These are the ones used most (IntelliJ IDEA 2026.3):
- Start debugging: `xdebug_start_debugger_session` with `configurationName`, or with `filePath` and `line`.
- Line breakpoints: `xdebug_set_breakpoints` with `breakpoints`, a list such as
  `[{"filePath": "src/main/java/com/example/Order.java", "line": 31}]`; add `"condition": "..."` to an entry for a
  conditional breakpoint. Remove your own with `xdebug_remove_breakpoints` and `breakpoints`, a list such as
  `[{"breakpointId": "bp#6"}]`, with the ids IntelliJ gave when it set them.
- Exception breakpoint: `jvm_debug_set_exception_breakpoint` with `exceptionClass`, `notifyCaught` and
  `notifyUncaught`.
- Resume, step, pause or stop: `xdebug_control_session` with `sessionId` and `action`.
- Read: `xdebug_get_debugger_status`, and `xdebug_evaluate_expression` with `sessionId` and `expression`.
In router mode give each argument as `--name value`, and a list as JSON text in
single quotes, for example `--breakpoints '[{"filePath": "src/main/java/com/example/Order.java", "line": 31}]'`.
If IntelliJ refuses a call, read its error message: it names the tool or the arguments it expects. Correct the call from
it, or take the right name from the list in it; do not guess another name.

## Starting a debug session

{{BUILD_FIRST}}- Start the debug session once, with `mcp__{{SERVER}}__xdebug_start_debugger_session`.
- IntelliJ IDEA builds the project before it starts the program (the run configuration's Before launch build), and it
  may first finish loading or indexing the project. This can take minutes.
- The call can end with a timeout, often after about 60 seconds, while IntelliJ is still building or starting the
  program. A timeout does not mean the launch failed: IntelliJ carries on.
- Start either with the exact name of a run configuration that exists (list them first), or with the file and line of
  what to run: the program's main class, or the test class or method.
- A folder or package is not a file to start. To run several test classes together, use a run configuration that covers
  them: list the configurations with the root folder of the project open in IntelliJ IDEA as `projectPath`, not a module's
  folder, and without `filePath`.

If a problem shows only when tests run together, debug that joint run. Separate sessions do not share state, so do not
debug the classes one by one instead, and do not put the missing state in by hand with an evaluate call. If no
configuration covers the tests and they are JUnit tests, make a temporary one yourself:

1. Take the module's name from `get_project_modules`.
2. With your own file-writing tool, not a shell command, write `agent-debug-tests.run.xml` directly in that root folder,
   not in a folder below it, with the module's name and the full path of the test folder, with forward slashes:

   ```xml
   <component name="ProjectRunConfigurationManager">
     <configuration name="agent-debug-tests" type="JUnit" factoryName="JUnit">
       <module name="orders" />
       <dir value="C:/work/shop/orders/src/test/java" />
       <option name="TEST_OBJECT" value="directory" />
       <method v="2">
         <option name="Make" enabled="true" />
       </method>
     </configuration>
   </component>
   ```
3. List the configurations again, as above; IntelliJ IDEA needs a moment, so if it is not there yet, wait 3 seconds and
   list them once more. Then start `agent-debug-tests` by its name.
4. If it still is not listed, ask the user to run that folder once in IntelliJ IDEA (right-click it, then Run), which
   makes a configuration. If nobody can answer, say under `## Root cause` that the joint run itself was not debugged.

After a fix, run the same configuration again with `execute_run_configuration`: it is the whole test run to check, in
place of the build tool's. When you are done, delete the file you wrote.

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
   for up to {{READY_MINUTES}} minutes in total from the session's start. If the user names none, check the program's
   console for its own "started" line, or send a harmless read request you need anyway.
   Between checks, pause with the shell's own command (`sleep 3` in Bash, `Start-Sleep -Seconds 3` in PowerShell);
   do not depend on Python or another language being installed. Do not replace the checks with one long fixed sleep.
2. Stop waiting early if the console shows a startup error or the debug session ends.
3. If it is still not ready after {{READY_MINUTES}} minutes, stop and tell the user the last response and what the
   application console shows.
4. A time limit in the user's own request takes the place of {{READY_MINUTES}} minutes.

## Starting a web application

If a launch fails, read why before you go on. If the port is held by another process, say which process holds it and
ask the user whether to stop it or to start the application on another port. If requests succeed but your breakpoints
or logpoints are never hit, check that the requests reach the application you started.

## Reading values at a pause or from a logpoint

If an expression does not compile because a method or field does not exist, look it up in the class's source and try
once more. If you report a different value instead, say what it stands for.

## Requests while breakpoints are set

A request stops at your breakpoint and does not answer until you resume. Send it in the background when you want the
pause. When you only want its answer, remove your breakpoints first.

## Resuming and stepping

`xdebug_control_session` waits up to its `timeout` (30 seconds by default) for the program to pause again. When you
resume and expect no further pause, for example after the last breakpoint you need, pass a short `timeout` such as
2000. Keep the default when you expect another breakpoint to be hit.

When a start or a resume answers that the program is paused, look where before you resume again: read the call stack
and the values there. It has stopped at a breakpoint. An exception breakpoint often stops inside the JDK, where the
exception is thrown; the frame below it is the code of the project.

## When the user describes the problem in words

The user may describe the problem as they saw it, for example "the total on the invoice is wrong for this customer",
without naming endpoints, test classes or data.

1. Find out from the project how to make it happen: the entry point the described action reaches (a controller, page,
   main class, test or input file) and the names, ids or values the description mentions, in the project's seed, demo
   or test data. If nothing in the project matches the description, say what you looked for and stop.
2. If you need to send requests to the program, find the address it listens on (host and port) in its configuration
   (for example `server.port` for Spring Boot, otherwise the framework's default) or its console first; do not guess
   it.
3. Start the program or test in debug mode and trigger the problem yourself, the way the user did.
4. Say exactly what you sent or ran. If the description fits more than one way, use the one closest to the user's
   words and say which you chose, and carry on: do not stop to ask.
5. Put your breakpoints or logpoints where the wrong thing happens, whichever suits the problem, so that you can read
   the value that proves the cause at that moment, not only before or after it. Do not change or remove a breakpoint or
   logpoint you did not set. If you need something else on that line, add your own on the line next to it, or tell the
   user.

## When you are asked to fix the bug

Before you change any code, see the reported failure yourself, for example by letting the failing test or request run
to its end, so the result before the fix can be compared with the result after it. If you could not, say so under
`## How to check`.

If the cause was already found earlier in this conversation, do not debug it again: run the failing test or request
once to see that it still fails (the code may have changed since), then fix and verify. Under `## Root cause` you may
refer to your earlier answer instead of repeating it.

Change the code under test, not the failing test, unless the user asks you to change the test. When the cause is in a
test (for example one that leaves shared state behind), fix it there, without weakening any assertion.

If the project has tests, add a regression test for this bug next to them. The test must fail without your fix and
pass with it. Write this test even if you also check the fix by sending requests to the running program: the requests
show that the fix works now, the test keeps checking it later. Skip the test only when the project has no tests, or
when the bug is not in the code (for example in a configuration file or in the environment). Then say under `## Test`
why you did not write one.

After changing code, build the project in IntelliJ IDEA before you run anything again; otherwise the old classes run.
If IntelliJ's build or a new launch times out, do not wait for it again: run the test with the project's build tool as
described below.
A program you started before the change still runs the old code: restart it before you send requests again.
To check the change with requests, start the program normally, not in debug mode, unless you need a pause there: any
breakpoint, yours or the user's, holds a request until you resume.
An edit can move a breakpoint to another line, so removing it by its old line can remove nothing. Before you run the
program again to check the change, list the breakpoints and remove the ones you added by the id IntelliJ IDEA gives,
unless you want it to pause there: a request that reaches a breakpoint waits until you resume, so do not wait for its
answer in a loop without checking the debugger status.
Then run the same test or request again and read its result (how many tests passed and failed, or the response
itself), not only the exit code. If you can, read the deciding value again at the same place (a pause or a logpoint)
and say what it is now; if you could not, say so. Also run the other ways into the broken code that you named under
`## Fix`.

Every change to the code must be validated before you finish: do not end your answer after a change without running
the same test or request again and reading its result. If you change the code again, validate again. If you cannot
validate, say why under `## How to check`.

You have at most {{FIX_ATTEMPTS}} at a fix. An attempt is: read why the test or request failed, make a new change to
the code, and run the same test or request again. Running it again without a new change, or making the same change
again, is not a new attempt. A failure that is not about your change (the build tool, the JDK, a port already in use, a
download) does not count as an attempt: stop and report it instead of changing code around it. If the regression test
still fails after your last attempt, stop changing code and say under `## How to check` what you changed in each
attempt, what each run showed, what you think is still wrong, and which of your changes are still in the code.

Change files with your own file-editing tools, not with a script in another language: Python or another interpreter may
not be installed.

Run tests in the shell with the project's build tool, through its wrapper when the project has one (`mvnw`,
`gradlew`). Use one command per test run that waits until the tests finish; do not start it in the background, and do
not check on it with `sleep` in a loop. Keep its output short, for example its last lines or only the lines with the
test results. Run tests through IntelliJ IDEA only if the user asks for it.

When a test run fails, read the failure message from the command's output, or once from the build tool's test report
for that test, instead of running the tests again to see it.

Each test run starts the tests anew, which can take long. After the change, run the regression test once, and when it
passes, the whole test suite once; the suite already contains the regression test, so do not run it on its own again
unless the code changes again. If a test fails in the whole suite that your change does not touch, run that test once
on its own. If it passes on its own, name it under `## How to check` as failing only in the whole suite and do not
investigate it further unless the user asks. If it fails on its own too, find out whether your change caused it.

## When you are done

Clean up after yourself, unless the user asks you to keep things:

- stop every program you started, in debug mode or not: the debug session in IntelliJ IDEA (check the debugger status
  once more, and stop a session that started after you stopped waiting for it), and a program you started with a
  build tool or a command, for example `mvnw spring-boot:run` in the background. Stop a command you started in the
  background with your own tool for stopping background commands, by its id, and not only by ending its process, so it
  is no longer listed as running. Then check that its port no longer answers, so the next run finds it free;
- remove the breakpoints and logpoints you added.

Leave what was there before you started as it is: breakpoints and logpoints the user had set, and a program the user
started.

Write temporary files (logs, saved responses) to the system's temporary folder (`$TMPDIR`, `/tmp` or `%TEMP%`), not
into or next to the project.

## Your final answer

Finish the investigation first. This section only says how to write your final answer; it does not change how you
debug.

{{#PICTURE}}
Use these six headings, in this order. If a section does not apply or you cannot complete it reliably, say why under
{{/PICTURE}}
{{^PICTURE}}
Use these five headings, in this order. If a section does not apply or you cannot complete it reliably, say why under
{{/PICTURE}}
it.

- `## Root cause`: in this order:
{{#PICTURE}}
  1. **In short**: two to four short sentences, for a developer who has never seen this code: what the class that holds
     the wrong value is for, what goes wrong, and what the user or the test sees.
  2. **Starts at**: the `File.java:line` of the one line where it begins, as the file was before your fix.
  3. **Deciding value**: the value you read at a pause or from a logpoint that proves the cause, not only what the
{{/PICTURE}}
{{^PICTURE}}
  1. One or two sentences that a developer who does not know the framework's internals can follow: what goes wrong,
     where (`File.java:line`, with its project-relative path if you can) and why.
  2. **What happened**: the failing request, test or run as a short numbered list, in the order it ran, each step
     with its `File.java:line` and the values you read there.
  3. **Deciding value**: the value you read at a pause or from a logpoint that proves the cause, not only what the
{{/PICTURE}}
     code or the call stack suggests. If you could not read one, say so.

  Keep what you observed at runtime apart from what you infer. Say if any uncertainty remains; if you are not sure of
  the cause, say so and do not present a fix as certain.
{{#PICTURE}}
- `## What happened`: always exactly one Markdown table, and no other text. The report draws a picture from it, so keep
  the column names as they are here and every cell under 15 words.
  If the same code or test gives a right result in one case and a wrong one in another (a test alone and in the full
  run, one customer and another), one row per case, two to four rows. The first row is the case that works, of that same
  code or test, also if you know it only from the user. `After the fix` is the last one if you fixed it:

  | Case | Before it | Deciding value | Result |
  |---|---|---|---|
  | Germany only | - | `TaxCache.rate()` = `0.19` | correct: `InvoiceService.total` = `119.00` |
  | France after Germany | `TaxCache.load` keeps the rate of Germany | `TaxCache.rate()` = `0.19` | wrong: `InvoiceService.total` = `119.00`, expected `120.00` |

  Start every result with `correct`, `wrong`, `passes` or `fails`, then the test or method as `Class.method`. Give a
  deciding value only if you read it while that case ran, best inside the method that gives the result, by evaluating
  that name on its own, and write it as in the example, `expression` = `value`, the expression as you evaluated it, without `...`, never
  as a sentence; otherwise say in a few words what follows from the code. Do not repeat the result in the case's name. Use the same value in every row, the one
  the wrong result is computed from. Never a number alone in a cell: name the method, field or variable it belongs to.
  Only the cases that explain the reported problem, not one row per failing test.
  In every other case, and also when one run goes wrong through several places in turn (an exception thrown in one, hidden
  in the next, missed in a third), one row per step of the failing run, in the order it ran, two to six rows:

  | Step | Place | What happens | Value read |
  |---|---|---|---|
  | 1 | `OrderController.java:24` | receives the order | `request.quantity` = `3` |
  | 2 | `StockService.java:41` | takes the stock a second time | `stock` = `0` |

  In `Place` name one line, not a range: the line where it happens, and for the step where it starts the same line as
  `Starts at`. If a step has several values, write the one that decides first; the report shows it large.
  Write `-` in a cell that has nothing to say.
{{/PICTURE}}
- `## Fix`: the smallest safe change, as one decision, not a choice. If you applied it, say so in its first sentence,
  and do not write the code again: for each changed file give its project-relative path and say in one or two
  sentences what you changed and why (the recording and the IDE show the exact change). For the change that removes the
  cause add three lines, one plain sentence each, for a reader who knows neither this code nor its framework:

  **Before**: what the old code did
  **Now**: what the new code does
  **Should be**: what is required, and where that is written (a test, a comment, the user's own words)

  If the code works by a convention the reader may not know, name it there (for example a method name that the framework
  turns into a query). If the program logs what the changed code sends, for example its SQL, and you saw it, quote it.
  If you only suggest the fix, give
  for each place you would change: the file's project-relative path, then one code block that starts with a line
  `// before`, followed by the lines as they were before the fix, then a line `// after`, followed by the changed lines
  (in a file whose comments start with `#` or `--`, write `# before` and `# after`, or `-- before` and `-- after`).
  Show only real lines from the file: no `...`, and no comments that describe code instead of showing it. If the
  change is in several places, give each place its own block. Name any imports or configuration it needs. If
  another fix is reasonable, mention it in one sentence after the code. Mention the main regression risk, if any.
  Before you suggest the fix, check its key
  expression at a pause or with a logpoint if you can (for example the changed condition or call, with the value you
  read) and say what it gave; if you could not, say that the fix is not checked. Look at where else the broken code is
  reached (other callers of the method you change, other entry points) and say whether your fix covers them.
- `## Test`: whenever you changed code. Name the regression test you added (file and test name), say whether you saw
  it fail without the fix, and give its result with the fix. If you did not write one, say why, and how you checked
  the fix instead.
- `## How to check`: what to run again (the requests or commands you used) and what to expect before and after the fix.
  If you applied the fix, give the result you saw before and after it. Keep recorded outcomes apart from predicted ones.
- `## Evidence`: only values you actually read during this investigation, each with its `File.java:line`, and briefly
  how they support the root cause. Claim only what the value itself shows: a call stack shows who called, not what ran
  before it.

Do not change project files or apply the fix unless the user's request asks you to. Do not claim that a fix or test was
applied, run or verified unless it was. Name only checks you actually made: if you did not pause in the changed code
after the fix, do not say it was checked at a pause; say how you checked it instead. Give test counts as the test run
reported them (for example IntelliJ's "9 passed, 1 failed"); do not add them up yourself.
