# Measuring the live view's cost (PERF-1)

The live view (Agent Debug Recorder tool window) runs in IntelliJ's embedded browser, JCEF. Its processes are
`cef_server` (Task Manager: "Server with Chromium Embedded Framework"); IntelliJ itself is `idea64`. On 9 Dec 2026 the
browser took 61% of the CPU during an agent run with the live view open. This is how a change is measured.

## The fixed workload

A recorded run played back as if live, so every measurement sees the same steps at the same moments:

1. Open the live view in an editor tab (the tool window's **Open in Editor**, or Tools | Agent Debug Recorder). With
   nothing recorded yet the tool window shows only its home view, which has no page to play in.
2. Click into the page and press **Ctrl+Shift+L**. A panel opens at the bottom right.
3. Pick the report file. Use the same one for every measurement: the regional-price run of 9 Dec 02:46
   (`results/20261209-0246-claude-haiku-5-5-v051-part6/regional-price-fix-run1-ShopFlow-fix-v1.html` in the prep repo,
   96 steps).
4. Speed **2x** (about 6½ minutes), **Start**.
5. At the end the panel shows the page's own numbers: draws, average, 95%, slowest, how many over 50 ms.

Nothing is recorded or sent anywhere; the recording only plays in the page.

## The CPU numbers

In a Command Prompt, in the repository, started just before step 4:

```
powershell -NoProfile -ExecutionPolicy Bypass -File tools\perf\measure-cpu.ps1 -Seconds 420 -Label S2-baseline
```

It writes `S2-baseline.csv` (one row a second) and prints the browser's and IntelliJ's average and peak CPU, as a share
of the whole machine like Task Manager. Since PERF-2 it also splits the browser into its **renderer** (the page itself:
script, styles, layout) and its **GPU process** (painting to the screen), so a change shows where it saved.

Since PERF-4 (REC-205) the file also has the rest of the machine, so it shows what Task Manager shows: `java` (the
program being debugged, Maven, IntelliJ's build process), `claude` (Claude Code), `defender` (Microsoft Defender's
scanner, from Windows' counters because its own CPU time needs admin rights), `other` and `total` (the whole machine).
The script prints one line per group at the end.

## The situations

| # | Situation | Seconds |
|---|---|---|
| S1 | Live, idle: start the playback at 1x and measure the first 60 s, before the agent's first steps pile up | 60 |
| S2 | The playback at 2x, the tool window visible | 420 |
| S3 | The playback at 2x with the tool window hidden (another tool window in front) | 420 |
| S4 | The finished report open in the tool window, idle | 60 |

Three times each, keeping the median. The same machine, on mains power, with other programs (Chrome) closed if
possible.

## Results

| Date | Build | S1 browser | S2 browser | S2 IntelliJ | S3 browser | S4 browser | Page: average / 95% / slowest draw |
|---|---|---|---|---|---|---|---|
| 9 Dec 15:33 | 0.5.1 baseline (`work/0.5.1` + PERF-1) | | 34.1% (peak 64.8%) | 29.6% (peak 104%) | | | 77 ms / 166 ms / 539 ms; 438 draws, 274 over 50 ms |
| 9 Dec 17:12 | PERF-2 first version (animations stop after 3 cycles) | | 29.2% (renderer 18.1%, GPU 7.1%) | 31.5% | | | |
| 9 Dec 17:46 | PERF-2 still (no animations) | | 2.4% (renderer 2.2%, GPU 0.2%) | 3.1% | | | 52 ms / 119 ms / 226 ms; 130 draws, 72 over 50 ms |

The baseline machine is a VM with **2 logical processors**: the browser and IntelliJ together took 64% of the machine on
average during the playback, 70% or more in 165 of 349 seconds, which left too little for Claude Code, the program and
the build. The browser's share grew with the recording (22% in the first 40 s, 46% in the last 2 minutes). Once the
playback ended it fell to 0%. CSV rows: the run from 15:33:21 to 15:39:41.

Split by browser process during the same playback (9 Dec 16:10, 30 s, about 2 minutes in): renderer 25.5%, GPU process
4.4%, main 3%. So 77% of the browser's time was the page itself, not painting to the screen. Off-screen rendering
(IntelliJ's default) and the frame rate were therefore not changed: CEF's off-screen default is already 30 frames a
second.

The same playback in headless Chromium (no IntelliJ), on the development machine (2 cores), 9 Dec:

| Playback | Build | Draws | Average / 95% / slowest | Over 50 ms | Page's main thread busy |
|---|---|---|---|---|---|
| 8x | baseline | 125 | 34 / 54 / 91 ms | 15 | 16% |
| 2x | PERF-2 off (`AD_PERF` all false) | 435 | 30 / 50 / 84 ms | 22 | 12.7% |
| 2x | PERF-2 on | 131 | 21 / 42 / 71 ms | 3 | 7.0% |

## PERF-2: what changed (REC-203)

Live view only; a report is drawn exactly as before. Each part has a registry key, on by default, read when a view
opens (Help | Find Action | Registry):

| Key | Part |
|---|---|
| `agent.debug.recorder.perf.redraw.on.change` | The 1 s tick updates the clock; the page redraws fully only when a step started or ended, or every 5 s. A part whose HTML did not change is not written again, and the page's root (whose change restyles all 5,000 elements) is set only when its values changed |
| `agent.debug.recorder.perf.visible.tab.only` | In Tabs, only the tab you see is built; another is built when you open it |
| `agent.debug.recorder.perf.calm.animations` | Nothing moves while live: no blinking or pulsing; highlights keep their colours. (First version: 3 cycles, which did not hold, see below) |
| `agent.debug.recorder.perf.pause.hidden` | While the view is not showing, the page stops its clock and animations; IntelliJ already sent it nothing then |

The first version barely helped (browser 34.1% → 29.2%, both together 64% → 61%). Its CSV showed why: the load came
in steady stretches of 40-55% while a step was running, not in spikes at redraws, and IntelliJ stayed at 20-30% even in
quiet stretches. A running step's row is drawn again every 5 s, so its pulse never reached its 3 cycles; and the live
chip blinked all the time, so the browser kept painting frames that IntelliJ copies (off-screen rendering). With the
animations off, nothing is painted between changes.

The S2 numbers compare the same part of the playback: its last 4 minutes, where the page is largest (the S2-fix2
sampler started about 2 minutes into the playback). Over those minutes the browser and IntelliJ together took 63%
(baseline), 60% (first version) and 5.5% (still) of the machine.

To measure one part alone, switch the others off, close the view and open it again.

## In an installed version (PERF-3, REC-204)

No tool is needed to see how the live view behaves on a user's machine:

- **Live View Performance** in the tool window's ⋮ menu, as an IntelliJ notification (kept in the Notifications list): this recording's and the last minute's redraws, average and
  slowest time, how many took over 50 ms, how busy that kept the page, and which PERF-2 parts are on.
- **idea.log**: while a recording runs, one line a minute, `live view: last 1 min 0 s: … ; this recording (…): …`.
  Help | Show Log in Explorer, then search for `live view:`.

These are measured in the page (its script, styles and layout during a redraw). Painting to the screen and IntelliJ's
copy of each frame are not in them; for those, the CPU sampler above. IntelliJ's own Help | Diagnostic Tools | Activity
Monitor shows the plugin's Java side (recording, building the updates), not the browser.
