# Disposable hosted Windows CI only. Never activate replacement or send input.
param([string]$Executable, [string]$Proof)
$ErrorActionPreference = 'Stop'
if ($env:GITHUB_ACTIONS -ne 'true' -or $env:RUNNER_ENVIRONMENT -ne 'github-hosted') {
    throw 'Preview probe requires a GitHub hosted runner.'
}
$env:LIQUIDDROID_SHELL_HOME = Join-Path $env:RUNNER_TEMP ([guid]::NewGuid().ToString())
$env:LIQUIDDROID_TEST = '1'
$child = Start-Process -PassThru -FilePath $Executable -ArgumentList '--try'
try {
    Start-Sleep -Seconds 3
    $child.Refresh()
    if ($child.HasExited) { throw "Hosted preview exited before measurement. Exit code $($child.ExitCode)." }
    $cpu = $child.TotalProcessorTime
    $clock = [Diagnostics.Stopwatch]::StartNew()
    Start-Sleep -Seconds 5
    $child.Refresh()
    $clock.Stop()
    $elapsed = $clock.Elapsed.TotalMilliseconds
    $used = ($child.TotalProcessorTime - $cpu).TotalMilliseconds
    $handles = $child.HandleCount
    $working = $child.WorkingSet64 / 1MB
    if (Test-Path "$env:LIQUIDDROID_SHELL_HOME/taskbar.txt") { throw 'Preview took ownership of the taskbar.' }
    $exit = Start-Process -FilePath $Executable -ArgumentList '--quit' -PassThru
    if (!$exit.WaitForExit(15000) -or !$child.WaitForExit(5000) -or $child.ExitCode -ne 0 -or $exit.ExitCode -ne 0) {
        throw 'Preview did not shut down cleanly.'
    }
    # Check the same parent/child handshake used before takeover. Only
    # the preview child is started here. No replacement shortcuts or UI.
    $supervisor=Start-Process -FilePath $Executable -ArgumentList '--guard-preview' -PassThru
    try {
        Start-Sleep -Seconds 3
        if ($supervisor.HasExited) { throw 'Supervised preview ended early.' }
        if (Test-Path "$env:LIQUIDDROID_SHELL_HOME/taskbar.txt") { throw 'Supervised preview claimed the taskbar before exit.' }
        $finish=Start-Process -FilePath $Executable -ArgumentList '--quit' -PassThru
        if (!$finish.WaitForExit(15000) -or !$supervisor.WaitForExit(5000) -or $supervisor.ExitCode -ne 0 -or $finish.ExitCode -ne 0) {
            throw 'Recovery parent did not observe preview exit.'
        }
        if (Test-Path "$env:LIQUIDDROID_SHELL_HOME/taskbar.txt") { throw 'Supervised preview took ownership of the taskbar.' }
    } finally {
        if (!$supervisor.HasExited) { $supervisor.Kill($true) }
    }
    @(
        'Recovery parent handoff and supervised preview exit verified.'
        'Hosted Windows x64 shell preview. No taskbar or key takeover.'
        ('Wall ms {0:F2}. Shell process CPU ms {1:F2}. Percent of one logical CPU {2:F3}.' -f $elapsed,$used,($used*100/$elapsed))
        ('End working set MiB {0:F2}. Handles {1}.' -f $working,$handles)
        'Orderly quit verified. A short idle sample excludes DWM, GPU and battery power.'
    ) | Tee-Object -FilePath "$Proof/shell-idle.txt"
} finally {
    if (!$child.HasExited) { $child.Kill() }
    Remove-Item Env:LIQUIDDROID_TEST,Env:LIQUIDDROID_SHELL_HOME
}
