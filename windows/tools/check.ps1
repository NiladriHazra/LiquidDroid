# Run inside windows/ on an x64 Windows host with the release toolchain installed.
$ErrorActionPreference = "Stop"
# PowerShell 7.2 ignores this preference. Also check every native exit explicitly.
$PSNativeCommandUseErrorActionPreference = $true
$env:BLOOD_CPU = "x86-64"
if (-not $env:BLOOD) { $env:BLOOD = (Get-Command blood.exe).Source }
$build = Join-Path $PWD 'target/release'
$dist = Join-Path $PWD 'target/LiquidDroid-Windows-x64'
if (Test-Path $dist) { throw "Use a fresh staging folder to avoid shipping stale artifacts: $dist" }
$proof = Join-Path $dist 'evidence'
New-Item -ItemType Directory -Path $proof -Force | Out-Null

& $env:BLOOD --version
if ($LASTEXITCODE -ne 0) { throw "Blood failed with exit $LASTEXITCODE." }
Push-Location blood/motion
try {
    & $env:BLOOD --db (Join-Path $build 'blood-tests') test
    if ($LASTEXITCODE -ne 0) { throw "Blood failed with exit $LASTEXITCODE." }
} finally { Pop-Location }
cargo test --locked
if ($LASTEXITCODE -ne 0) { throw "cargo test failed with exit $LASTEXITCODE." }
# The test-only dialog renders its own client area into a memory DC.
Add-Type -AssemblyName System.Drawing
Copy-Item 'target/dialog/scroll.csv' "$proof/dialog-scroll.csv"
foreach ($state in @(
    'system','regular','dark','clear','contact','drag','peak','reverse','cancel',
    'compact','expanded','short','short-scroll','short-close','short-hover','short-press',
    'narrow-close','effects-off'
)) {
    $image = [System.Drawing.Image]::FromFile((Resolve-Path "target/dialog/$state.bmp").Path)
    try {
        $image.Save("$proof/dialog-$state.png", [System.Drawing.Imaging.ImageFormat]::Png)
    } finally { $image.Dispose() }
}
cargo test --locked --release trace_lens -- --ignored --nocapture | Tee-Object "$proof/lens-timing.txt"
if ($LASTEXITCODE -ne 0) { throw "cargo test failed with exit $LASTEXITCODE." }
# Record optimized dispatch and repaint separately from the debug probe.
cargo test --locked --release print_only_the_native_dialog_and_its_controls
if ($LASTEXITCODE -ne 0) { throw "Release dialog test failed with exit $LASTEXITCODE." }
Copy-Item 'target/dialog/scroll-release.csv' "$proof/dialog-scroll-release.csv"
cargo test --locked --features blood
if ($LASTEXITCODE -ne 0) { throw "cargo test failed with exit $LASTEXITCODE." }
cargo build --locked --release --features blood
if ($LASTEXITCODE -ne 0) { throw "cargo build failed with exit $LASTEXITCODE." }
& mt.exe -nologo "-inputresource:$build/liquiddroid-glass.exe;#1" "-out:$proof/application.manifest"
if ($LASTEXITCODE -ne 0) { throw "mt.exe failed with exit $LASTEXITCODE." }
$embedded = Get-Content -Raw -Path "$proof/application.manifest"
foreach ($required in @('PerMonitorV2', '8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a', 'asInvoker')) {
    if ($embedded -notmatch $required) { throw "Manifest missing $required" }
}
Copy-Item "$build/liquiddroid-glass.exe","$build/liquid_motion.dll","README.md","START-HERE.txt","../LICENSE" $dist
python tools/notices.py "$dist/licenses"
if ($LASTEXITCODE -ne 0) { throw "python tools/notices.py failed with exit $LASTEXITCODE." }
New-Item -ItemType Directory -Path "$dist/licenses/blood" -Force | Out-Null
# The Windows SDK zip can place its notices outside the compiler folder.
# Preserve the upstream notices pinned with the 0.0.25 motion package.
Copy-Item "blood/notices/*" -Destination "$dist/licenses/blood"
if (!(Test-Path "$dist/licenses/blood/LICENSE")) { throw "Missing Blood MIT license" }

# Execute from the end-user layout. GUI-subsystem binaries need an explicit wait.
function Invoke-GlassProbe([string[]]$Parameters, [string]$Expected) {
    $process = Start-Process -FilePath "$dist/liquiddroid-glass.exe" -WorkingDirectory $dist -ArgumentList $Parameters -PassThru
    if (-not $process.WaitForExit(90000)) { $process.Kill(); throw "Probe timeout for $Parameters" }
    if ($process.ExitCode -ne 0) {
        if (Test-Path "$dist/$Expected") { Get-Content "$dist/$Expected" }
        throw "Probe failed for $Parameters. Exit $($process.ExitCode)"
    }
    if (-not (Test-Path "$dist/$Expected") -or (Get-Item "$dist/$Expected").Length -lt 16) {
        throw "Missing result for $Parameters"
    }
}

# Rust must still launch if someone extracts only the application.
Move-Item "$dist/liquid_motion.dll" "$dist/liquid_motion.dll.away"
try {
    Invoke-GlassProbe @("--smoke-windows","evidence/windows.txt") "evidence/windows.txt"
} finally { Move-Item "$dist/liquid_motion.dll.away" "$dist/liquid_motion.dll" }
Invoke-GlassProbe @("--blood","--smoke-windows","evidence/windows-blood.txt") "evidence/windows-blood.txt"
if (!(Select-String -Path "$proof/windows.txt" -Pattern 'Highlight engine Rust' -Quiet) -or
    !(Select-String -Path "$proof/windows-blood.txt" -Pattern 'Highlight engine Blood' -Quiet)) {
    throw "Unexpected motion engine"
}
Invoke-GlassProbe @("--bench-motion","evidence/motion.txt") "evidence/motion.txt"
foreach ($path in @("$proof/windows.txt", "$proof/windows-blood.txt")) {
    foreach ($check in @("27 native dialog controls", "Timed restoration verified", "12 material switches", "Explicit restoration verified", "Pipe disconnect recovery verified", "Isolated window destroyed")) {
        if (!(Select-String -Path $path -SimpleMatch -Pattern $check -Quiet)) { throw "Missing result for $check" }
    }
}
Get-Content "$proof/*.txt"
Get-ChildItem "$dist/*.exe","$dist/*.dll" | ForEach-Object {
    "$((Get-FileHash $_.FullName -Algorithm SHA256).Hash)  $($_.Name)"
} | Set-Content "$dist/SHA256SUMS.txt" -Encoding ascii

# The optional GPL shell has its own dependency tree, source archive and notices.
python shell/prepare.py
if ($LASTEXITCODE -ne 0) { throw "python shell/prepare.py failed with exit $LASTEXITCODE." }
$pearl = (Resolve-Path '../gallery/art/rune_pearl_light.png').Path
$night = (Resolve-Path '../gallery/art/rune_pearl_dark.png').Path
$lagoon = (Resolve-Path '../library/glass/assets/lagoon.jpg').Path
$reference = (Resolve-Path '../docs/images/lagoon.png').Path
# A high-contrast photographic test, independent of the gallery lagoon.
# Rachel Michetti, CC0. See scikit-image v0.24.0 skimage/data/_fetchers.py.
# Optional, hosted only. No third-party photo in the product or source tree.
$photo = $null
if ($env:GITHUB_ACTIONS -eq 'true' -and $env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
    $candidate = Join-Path $env:RUNNER_TEMP 'liquiddroid-contrast-coffee.png'
    try {
        Invoke-WebRequest -Uri 'https://raw.githubusercontent.com/scikit-image/scikit-image/v0.24.0/skimage/data/coffee.png' -OutFile $candidate -TimeoutSec 20
    } catch {
        Write-Warning 'The optional photographic fixture could not be downloaded.'
    }
    if (Test-Path -LiteralPath $candidate) {
        if ((Get-FileHash $candidate -Algorithm SHA256).Hash -ne 'cc02f8ca188b167c775a7101b5d767d1e71792cf762c33d6fa15a4599b5a8de7') {
            throw 'Photographic fixture checksum mismatch'
        }
        $photo = $candidate
    }
}
Push-Location target/shell
try {
    ./build.ps1 -Distribution $dist -Pearl $pearl -Night $night -Lagoon $lagoon -Reference $reference -Photo $photo
} finally { Pop-Location }
foreach ($file in @("Shell/liquiddroid-shell.exe","Shell/liquid_motion.dll","Shell/Source.zip")) {
    "$((Get-FileHash "$dist/$file" -Algorithm SHA256).Hash)  $file" | Add-Content "$dist/SHA256SUMS.txt" -Encoding ascii
}

# Opt-in comparison on a disposable runner. The clean renderers never enter
# the distribution. Pull requests and push builds use the regular suite above.
if ($env:GITHUB_EVENT_NAME -eq 'workflow_dispatch' -and $env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
    python tools/smooth_reference.py
    if ($LASTEXITCODE -ne 0) { throw "Smooth reference render failed with exit $LASTEXITCODE." }
}
