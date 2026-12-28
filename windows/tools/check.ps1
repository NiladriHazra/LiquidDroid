# Run inside windows/ on an x64 Windows host with the release toolchain installed.
$ErrorActionPreference = "Stop"
$PSNativeCommandUseErrorActionPreference = $true
$env:BLOOD_CPU = "x86-64"
if (-not $env:BLOOD) { $env:BLOOD = (Get-Command blood.exe).Source }
$compiler = (Get-Item $env:BLOOD).Directory
$build = Join-Path $PWD 'target/release'
$dist = Join-Path $PWD 'target/LiquidDroid-Windows-x64'
$proof = Join-Path $dist 'evidence'
New-Item -ItemType Directory -Path $proof -Force | Out-Null

& $env:BLOOD --version
Push-Location blood/motion
try {
    & $env:BLOOD --db (Join-Path $build 'blood-tests') test
} finally { Pop-Location }
cargo test --locked
cargo test --locked --features blood
# Desktop composition may be unavailable on a hosted runner. Preserve the
# observed result separately so a fallback cannot be confused with real blur.
cargo test --locked --features blood native_backdrop_creation_and_teardown -- --nocapture 2>&1 |
    Tee-Object -FilePath "$proof/composition.txt"
if ($LASTEXITCODE -ne 0 -or !(Select-String -Path "$proof/composition.txt" -Pattern 'Native host brush|Compositor unavailable' -Quiet)) {
    throw "No conclusive native backdrop result"
}
cargo build --locked --release --features blood
Copy-Item "$build/liquiddroid-desktop.exe","$build/liquid_motion.dll","README.md","START-HERE.txt","../LICENSE" $dist
python tools/notices.py "$dist/licenses"
New-Item -ItemType Directory -Path "$dist/licenses/blood" -Force | Out-Null
Get-ChildItem $compiler -File | Where-Object Name -Match 'LICENSE|NOTICE' | Copy-Item -Destination "$dist/licenses/blood"

# Execute from the end-user layout. GUI-subsystem binaries need an explicit wait.
function Invoke-DesktopProbe([string[]]$Parameters, [string]$Expected) {
    $process = Start-Process -FilePath "$dist/liquiddroid-desktop.exe" -WorkingDirectory $dist -ArgumentList $Parameters -PassThru
    if (-not $process.WaitForExit(90000)) { $process.Kill(); throw "Probe timeout for $Parameters" }
    if ($process.ExitCode -ne 0) { throw "Probe failed for $Parameters. Exit $($process.ExitCode)" }
    if (-not (Test-Path "$dist/$Expected") -or (Get-Item "$dist/$Expected").Length -lt 16) {
        throw "Missing result for $Parameters"
    }
}

# Rust must still launch if someone extracts only the application.
Move-Item "$dist/liquid_motion.dll" "$dist/liquid_motion.dll.away"
try {
    Invoke-DesktopProbe @("--smoke-windows","evidence/windows.txt") "evidence/windows.txt"
} finally { Move-Item "$dist/liquid_motion.dll.away" "$dist/liquid_motion.dll" }
Invoke-DesktopProbe @("--blood","--smoke-windows","evidence/windows-blood.txt") "evidence/windows-blood.txt"
if (!(Select-String -Path "$proof/windows.txt" -Pattern 'Dock motion: Rust' -Quiet) -or
    !(Select-String -Path "$proof/windows-blood.txt" -Pattern 'Dock motion: Blood' -Quiet)) {
    throw "Unexpected motion engine"
}
Invoke-DesktopProbe @("--bench-motion","evidence/motion.txt") "evidence/motion.txt"
Invoke-DesktopProbe @("--bench","evidence/paint.txt") "evidence/paint.txt"
foreach ($view in @("quick","modes","center","dark","search","press")) {
    Invoke-DesktopProbe @("--snapshot","evidence/$view.png",$view,"tidal") "evidence/$view.png"
}
Get-Content "$proof/*.txt"
Get-ChildItem "$dist/*.exe","$dist/*.dll" | ForEach-Object {
    "$((Get-FileHash $_.FullName -Algorithm SHA256).Hash)  $($_.Name)"
} | Set-Content "$dist/SHA256SUMS.txt" -Encoding ascii
