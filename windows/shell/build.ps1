# Run in a fresh, prepared source tree from a Windows x64 developer shell.
param([Parameter(Mandatory=$true)][string]$Distribution, [Parameter(Mandatory=$true)][string]$Pearl)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$shell = Join-Path $Distribution 'Shell'
$proof = Join-Path $Distribution 'evidence'
New-Item -ItemType Directory -Path $shell -Force | Out-Null
New-Item -ItemType Directory -Path $proof -Force | Out-Null
cargo test --locked --release -p smooth-motion -p smooth-shapes
cargo test --locked --release -p smooth-compose -p smooth-platform liquid_
cargo build --locked --release -p smooth-shell
cargo build --locked --release -p smooth-platform --example probe
$exe = Join-Path $shell 'liquiddroid-shell.exe'
Copy-Item 'target/release/liquiddroid-shell.exe' $exe
Copy-Item "$Distribution/liquid_motion.dll" $shell
Copy-Item 'COPYING','README.md' $shell
# Use only the built-in synthetic state and the project's own Pearl art.
foreach ($view in @('bar','home','quick','start','switcher')) {
    $file = "$proof/shell-$view.png"
    $theme = if ($view -in @('start','quick')) { 'light' } else { 'dark' }
    $arguments = @('--render',$view,"`"$file`"",$theme,'scale=1.25',"`"wall=$Pearl`"",'accent=#146de6','probe')
    if ($view -eq 'quick') { $arguments += 'motion=panel.bgra' }
    $p = Start-Process -PassThru -FilePath $exe -ArgumentList $arguments
    if (!$p.WaitForExit(45000)) { $p.Kill(); throw "Shell view timeout $view" }
    if ($p.ExitCode -ne 0 -or !(Test-Path $file) -or (Get-Item $file).Length -lt 2048) {
        throw "Cannot render $view"
    }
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
tar.exe -a -cf "$shell/Source.zip" Cargo.lock Cargo.toml COPYING LICENSE crates blood README.md build.ps1 preview-test.ps1 film.py prepare.py liquid.patch .cargo vendor
