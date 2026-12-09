# PERF-1: CPU of IntelliJ IDEA and its embedded browser (JCEF) while the live view works, once a second.
# Writes <Label>.csv (one row a second) and prints the averages and peaks. Run it, then start what you measure.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\perf\measure-cpu.ps1 -Seconds 420 -Label S2-baseline
# CPU is a share of the whole machine (all cores together = 100%), like Task Manager's Processes tab.
# PERF-2 (9 Dec): the browser is also split into its renderer (the page itself: script, styles, layout) and its GPU
# process (painting to the screen), from each process's own CPU time, so a change shows where it saved.
# PERF-4 (9 Dec 20:12): the rest of the machine too, so one file shows what Task Manager shows during an agent run:
#   java      every Java program but IntelliJ: the program being debugged, Maven, IntelliJ's build process
#   claude    Claude Code (claude, node)
#   defender  Microsoft Defender's scanner (MsMpEng), read from Windows' counters: its own CPU time needs admin rights
#   other     everything else (total minus the columns above)
#   total     the whole machine, from Windows' "% Processor Time", like Task Manager's CPU graph
param([int]$Seconds = 60, [string]$Label = "measure")
$cores = (Get-CimInstance Win32_ComputerSystem).NumberOfLogicalProcessors
$out = Join-Path (Get-Location) ($Label + ".csv")
"time,cef_server,idea64,cef_renderer,cef_gpu,java,claude,defender,other,total" | Out-File -Encoding ascii $out
Write-Host "Measuring $Seconds s into $out ($cores logical processors). Start the situation now."

function Kinds {
    $k = @{}
    Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'cef_server.exe' } | ForEach-Object {
        $k[[int]$_.ProcessId] = if ($_.CommandLine -match '--type=(\S+)') { $matches[1] } else { 'main' }
    }
    $k
}
function Times {
    $t = @{}
    Get-Process cef_server, idea64, java, javaw, claude, node -ErrorAction SilentlyContinue |
        ForEach-Object { if ($null -ne $_.CPU) { $t[$_.Id] = @($_.ProcessName, $_.CPU) } }
    $t
}
$counters = '\Processor(_Total)\% Processor Time', '\Process(MsMpEng)\% Processor Time'

$kinds = Kinds
$prev = Times
$clock = [Diagnostics.Stopwatch]::StartNew()
$last = 0.0
$rows = @()
for ($i = 0; $i -lt $Seconds; $i++) {
    # Windows' counters over one second; the call takes that second, so it is also the loop's clock
    $total = 0.0; $defender = 0.0
    $sample = Get-Counter -Counter $counters -SampleInterval 1 -MaxSamples 1 -ErrorAction SilentlyContinue
    if ($sample) {
        foreach ($s in $sample.CounterSamples) {
            if ($s.Path -like '*processor(_total)*') { $total = $s.CookedValue } else { $defender += $s.CookedValue / $cores }
        }
    }
    $now = Times
    $span = $clock.Elapsed.TotalSeconds - $last; $last = $clock.Elapsed.TotalSeconds
    $cef = 0.0; $idea = 0.0; $ren = 0.0; $gpu = 0.0; $java = 0.0; $claude = 0.0
    foreach ($id in $now.Keys) {
        if (-not $prev.ContainsKey($id)) { continue }
        $d = ($now[$id][1] - $prev[$id][1]) / ($span * $cores) * 100
        switch ($now[$id][0]) {
            'idea64' { $idea += $d }
            { $_ -in 'java', 'javaw' } { $java += $d }
            { $_ -in 'claude', 'node' } { $claude += $d }
            'cef_server' {
                $cef += $d
                if (-not $kinds.ContainsKey($id)) { $kinds = Kinds }
                if ($kinds[$id] -eq 'renderer') { $ren += $d } elseif ($kinds[$id] -eq 'gpu-process') { $gpu += $d }
            }
        }
    }
    $prev = $now
    $other = [math]::Max(0, $total - $cef - $idea - $java - $claude - $defender)
    $r = [pscustomobject]@{ cef = [math]::Round($cef, 1); idea = [math]::Round($idea, 1); ren = [math]::Round($ren, 1)
        gpu = [math]::Round($gpu, 1); java = [math]::Round($java, 1); claude = [math]::Round($claude, 1)
        defender = [math]::Round($defender, 1); other = [math]::Round($other, 1); total = [math]::Round($total, 1) }
    $rows += $r
    ("{0:HH:mm:ss},{1},{2},{3},{4},{5},{6},{7},{8},{9}" -f (Get-Date), $r.cef, $r.idea, $r.ren, $r.gpu, $r.java, $r.claude,
        $r.defender, $r.other, $r.total) | Out-File -Append -Encoding ascii $out
}
if ($rows.Count -gt 0) {
    function Avg($p) { ($rows | Measure-Object -Property $p -Average).Average }
    function Max($p) { ($rows | Measure-Object -Property $p -Maximum).Maximum }
    "{0}: {1} s. Whole machine average {2:N1}%, peak {3:N1}%." -f $Label, $rows.Count, (Avg 'total'), (Max 'total')
    "  Live view browser (cef_server) {0:N1}% (renderer {1:N1}%, GPU {2:N1}%), peak {3:N1}%" -f (Avg 'cef'), (Avg 'ren'), (Avg 'gpu'), (Max 'cef')
    "  IntelliJ (idea64) {0:N1}%, peak {1:N1}%" -f (Avg 'idea'), (Max 'idea')
    "  Java programs (debugged program, Maven, build) {0:N1}%, peak {1:N1}%" -f (Avg 'java'), (Max 'java')
    "  Claude Code {0:N1}%, Defender {1:N1}% (peak {2:N1}%), everything else {3:N1}%" -f (Avg 'claude'), (Avg 'defender'), (Max 'defender'), (Avg 'other')
}
