# Run in a fresh, prepared source tree from a Windows x64 developer shell.
param([Parameter(Mandatory=$true)][string]$Distribution, [Parameter(Mandatory=$true)][string]$Pearl, [string]$Night, [string]$Lagoon, [string]$Reference)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$shell = Join-Path $Distribution 'Shell'
$proof = Join-Path $Distribution 'evidence'
New-Item -ItemType Directory -Path $shell -Force | Out-Null
New-Item -ItemType Directory -Path $proof -Force | Out-Null
rustc --edition 2024 --test crates/shell/src/views/home_layout.rs -o HomeLayout.exe
./HomeLayout.exe
rustc --edition 2024 --test crates/shell/src/views/switch_layout.rs -o SwitchLayout.exe
./SwitchLayout.exe
cargo test --locked --release -p smooth-motion -p smooth-shapes
$env:LIQUID_FILTER_REPORT = Join-Path (Resolve-Path $proof) 'diffusion.csv'
try {
    cargo test --locked --release -p smooth-compose -p smooth-platform liquid_
    Get-Content $env:LIQUID_FILTER_REPORT
} finally { Remove-Item Env:LIQUID_FILTER_REPORT }
# Share Windows bindings between the shell and the upstream build check.
# The example is never run or included in the executable distribution.
cargo build --locked --release -p smooth-shell -p smooth-platform --bin liquiddroid-shell --example probe
$exe = Join-Path $shell 'liquiddroid-shell.exe'
Copy-Item 'target/release/liquiddroid-shell.exe' $exe
Copy-Item "$Distribution/liquid_motion.dll" $shell
Copy-Item 'COPYING','README.md','NOTICES.txt','LICENSE-APACHE' $shell
# Render only app-owned fixtures. User windows never enter these images.
function Invoke-ShellFrame {
    param([string]$View, [string]$Name, [string]$Theme, [string]$Wall, [string]$Scale, [string[]]$Options)
    $file = "$proof/shell-$Name.png"
    $accent = if ($View -eq 'chart') { 'accent=#086ae8' } else { 'accent=#146de6' }
    $arguments = @('--render',$View,"`"$file`"",$Theme,"scale=$Scale","`"wall=$Wall`"",$accent)
    if ($Lagoon) { $arguments += "`"cover=$Lagoon`"" }
    $arguments += $Options
    $trace = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
    $p = Start-Process -PassThru -FilePath $exe -ArgumentList $arguments -RedirectStandardError $trace
    if (!$p.WaitForExit(60000)) { $p.Kill(); throw "Shell view timeout $Name" }
    if ($p.ExitCode -ne 0 -or !(Test-Path $file) -or (Get-Item $file).Length -lt 2048) {
        if (Test-Path $trace) { Get-Content $trace -Tail 12 }
        throw "Cannot render $Name with exit code $($p.ExitCode)"
    }
    Remove-Item -LiteralPath $trace -ErrorAction SilentlyContinue
}
foreach ($view in @('bar','home','quick','start','switcher')) {
    $theme = if ($view -in @('start','quick')) { 'light' } else { 'dark' }
    $options = @('probe')
    if ($view -eq 'quick') { $options += 'motion=panel.bgra' }
    Invoke-ShellFrame $view $view $theme $Pearl 1.25 $options
}
if ($Night -and $Lagoon -and $Reference) {
    Invoke-ShellFrame scene desktop dark $Night 1.25 @('regular')
    Invoke-ShellFrame scene day light $Lagoon 1.25 @('regular')
    Invoke-ShellFrame quick control dark $Night 2 @('regular',"`"exercise=$proof/interaction.csv`"","`"visual=$proof`"")
    Get-Content "$proof/interaction.csv"
    if (Test-Path "$proof/visual-proof.txt") { Get-Content "$proof/visual-proof.txt" }
    if (Test-Path visual.bgra) {
        python film.py visual.bgra "$proof/visual-motion.png" observed
        Remove-Item visual.bgra
    }
    if (Test-Path controls.bgra) {
        python film.py controls.bgra "$proof/controls-motion.png" observed
        Remove-Item controls.bgra
    }
    Invoke-ShellFrame welcome0 welcome dark $Night 1.5 @('regular')
    Invoke-ShellFrame welcome1 material light $Lagoon 1.5 @('clear','viewport=640x400')
    Invoke-ShellFrame welcome2 shortcuts dark $Night 2 @('regular','viewport=640x400')
    Invoke-ShellFrame switcher pages dark $Night 1.5 @('regular','viewport=640x400','many')
    Invoke-ShellFrame home today dark $Night 2 @('regular')
    Invoke-ShellFrame quick coast light $Lagoon 2 @('clear')
    Invoke-ShellFrame month compact dark $Night 1.25 @('regular','viewport=1092x614')
    Invoke-ShellFrame power battery dark $Night 2 @('regular','viewport=640x400')
    Invoke-ShellFrame settings-look laptop light $Lagoon 1.5 @('regular','viewport=853x480')
    Invoke-ShellFrame settings-look look dark $Night 1.5 @('regular')
    Invoke-ShellFrame chart optics light $Lagoon 1.875 @("`"reference=$Reference`"","`"report=$proof/optics.csv`"")
    Get-Content "$proof/optics.csv"
    Get-Content "$proof/control-optics.csv"
    Invoke-ShellFrame chart monitor light $Lagoon 1.875 @('monitor',"`"reference=$Reference`"","`"report=$proof/monitor-optics.csv`"")
    Get-Content "$proof/monitor-optics.csv"
    Get-Content "$proof/monitor-controls.csv"
}
# Confirm the actual packaged shell can draw a solid surface without the DLL.
Move-Item "$shell/liquid_motion.dll" "$shell/liquid_motion.dll.away"
try {
    $file = "$proof/shell-solid.png"
    $p = Start-Process -FilePath $exe -PassThru -ArgumentList @('--render','quick',"`"$file`"",'dark','scale=2',"`"wall=$Pearl`"",'accent=#146de6','fallback')
    if (!$p.WaitForExit(25000)) { $p.Kill(); throw 'Solid fallback timeout' }
    if ($p.ExitCode -ne 0 -or !(Test-Path $file)) { throw 'Solid fallback failed' }
} finally { Move-Item "$shell/liquid_motion.dll.away" "$shell/liquid_motion.dll" }
python film.py panel.bgra "$proof/shell-motion.png"
Remove-Item panel.bgra
if ($env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
    ./preview-test.ps1 -Executable $exe -Proof $proof
}
# Include all matching source, licenses and Cargo dependencies beside the independent executable.
New-Item -ItemType Directory .cargo -Force | Out-Null
cargo vendor --locked --versioned-dirs vendor | Set-Content .cargo/config.toml -Encoding utf8NoBOM
cargo metadata --offline --locked --format-version 1 | Out-Null
tar.exe -a -cf "$shell/Source.zip" Cargo.lock Cargo.toml COPYING LICENSE NOTICES.txt LICENSE-APACHE crates blood README.md build.ps1 preview-test.ps1 film.py prepare.py liquid.patch .cargo vendor
