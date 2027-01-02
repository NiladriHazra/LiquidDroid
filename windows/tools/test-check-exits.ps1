#requires -Version 7.2
# Exercise both packaging scripts without installing any toolchains or changing Explorer.
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$checks = @()
foreach ($path in @("$PSScriptRoot/check.ps1", "$PSScriptRoot/../shell/build.ps1")) {
    $errors = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$null, [ref]$errors)
    if ($errors) { throw "$path has parse errors. $errors" }
    $lines = Get-Content -LiteralPath $path
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -notmatch '^\s*(cargo |rustc |python |& \$env:BLOOD |& mt\.exe |tar\.exe |\./\w+\.exe\b)') { continue }
        $guard = $lines[$i + 1].Trim()
        if (!$guard.StartsWith('if ($LASTEXITCODE -ne 0)')) { throw "Missing exit check after $($lines[$i])" }
        $checks += [scriptblock]::Create($guard)
    }
}
if (!$checks.Count) { throw 'No native exit checks found' }
foreach ($code in @(0, 19)) {
    # A pipeline must not mask a test failure on 7.2 or on a newer host with the preference off.
    & (Get-Process -Id $PID).Path -NoProfile -NonInteractive -Command "exit $code" | Out-Null
    if ($LASTEXITCODE -ne $code) { throw "Native test did not return $code" }
    foreach ($check in $checks) {
        $caught = $false
        try { & $check } catch {
            if ($_.Exception.Message -notlike "*exit $code.*") { throw }
            $caught = $true
        }
        if ($caught -ne ($code -ne 0)) { throw "Wrong result for native exit $code in $check" }
    }
}
"PowerShell $($PSVersionTable.PSVersion) verified $($checks.Count) native exit checks."

# Mock the request so this check stays offline. Exercise failure before and
# after the first write, then ensure a completed bad file still fails closed.
& {
    $folder = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
    New-Item -ItemType Directory -Path $folder | Out-Null
    function Invoke-WebRequest($Uri, $OutFile, $TimeoutSec) {
        if ($case -eq 'offline') { throw 'offline' }
        [IO.File]::WriteAllText($OutFile, 'truncated')
        if ($case -eq 'interrupted') { throw 'connection lost' }
    }
    try {
        foreach ($case in @('offline', 'interrupted', 'corrupt')) {
            try {
                $image = & "$PSScriptRoot/photo-fixture.ps1" -Folder $folder
                if ($case -eq 'corrupt') { throw 'A completed bad download was accepted' }
                if ($image -or (Get-ChildItem -LiteralPath $folder)) { throw "Partial fixture left after $case" }
            } catch {
                if ($case -ne 'corrupt' -or $_.Exception.Message -ne 'Photographic fixture checksum mismatch') { throw }
            }
        }
    } finally {
        Remove-Item -LiteralPath $folder -Recurse -Force
    }
}
'Verified offline, interrupted and corrupt photographic fixtures.'
