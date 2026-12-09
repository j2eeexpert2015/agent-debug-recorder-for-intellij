# PERF-1: CPU of IntelliJ IDEA and its embedded browser (JCEF) while the live view works, once a second.
# Writes <Label>.csv (one row a second) and prints the averages and peaks. Run it, then start what you measure.
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools\perf\measure-cpu.ps1 -Seconds 420 -Label S2-baseline
# CPU is a share of the whole machine (all cores together = 100%), like Task Manager's Processes tab.
# PERF-2 (9 Dec): the browser is also split into its renderer (the page itself: script, styles, layout) and its GPU
# process (painting to the screen), from each process's own CPU time, so a change shows where it saved.
param([int]$Seconds = 60, [string]$Label = "measure")
$cores = (Get-CimInstance Win32_ComputerSystem).NumberOfLogicalProcessors
$out = Join-Path (Get-Location) ($Label + ".csv")
"time,cef_server,idea64,cef_renderer,cef_gpu" | Out-File -Encoding ascii $out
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
    Get-Process cef_server, idea64 -ErrorAction SilentlyContinue | ForEach-Object { $t[$_.Id] = @($_.ProcessName, $_.CPU) }
    $t
}

$kinds = Kinds
$prev = Times
$clock = [Diagnostics.Stopwatch]::StartNew()
$last = 0.0
$rows = @()
for ($i = 0; $i -lt $Seconds; $i++) {
    Start-Sleep -Milliseconds ([math]::Max(0, 1000 * ($i + 1) - $clock.ElapsedMilliseconds))
    $now = Times
    $span = $clock.Elapsed.TotalSeconds - $last; $last = $clock.Elapsed.TotalSeconds
    $cef = 0.0; $idea = 0.0; $ren = 0.0; $gpu = 0.0
    foreach ($id in $now.Keys) {
        if (-not $prev.ContainsKey($id)) { continue }
        $d = ($now[$id][1] - $prev[$id][1]) / ($span * $cores) * 100
        if ($now[$id][0] -eq 'idea64') { $idea += $d; continue }
        $cef += $d
        if (-not $kinds.ContainsKey($id)) { $kinds = Kinds }
        if ($kinds[$id] -eq 'renderer') { $ren += $d } elseif ($kinds[$id] -eq 'gpu-process') { $gpu += $d }
    }
    $prev = $now
    $r = [pscustomobject]@{ cef = [math]::Round($cef, 1); idea = [math]::Round($idea, 1); ren = [math]::Round($ren, 1); gpu = [math]::Round($gpu, 1) }
    $rows += $r
    ("{0:HH:mm:ss},{1},{2},{3},{4}" -f (Get-Date), $r.cef, $r.idea, $r.ren, $r.gpu) | Out-File -Append -Encoding ascii $out
}
if ($rows.Count -gt 0) {
    $c = $rows | Measure-Object -Property cef -Average -Maximum
    $i = $rows | Measure-Object -Property idea -Average -Maximum
    $re = $rows | Measure-Object -Property ren -Average
    $g = $rows | Measure-Object -Property gpu -Average
    "{0}: {1} s. Browser (cef_server) average {2:N1}%, peak {3:N1}% (renderer {6:N1}%, GPU {7:N1}%). IntelliJ (idea64) average {4:N1}%, peak {5:N1}%." -f `
        $Label, $rows.Count, $c.Average, $c.Maximum, $i.Average, $i.Maximum, $re.Average, $g.Average
}
