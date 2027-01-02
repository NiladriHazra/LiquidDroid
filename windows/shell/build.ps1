# Run in a fresh, prepared source tree from a Windows x64 developer shell.
param([Parameter(Mandatory=$true)][string]$Distribution, [Parameter(Mandatory=$true)][string]$Pearl, [string]$Night, [string]$Lagoon, [string]$Reference, [string]$Photo)
$ErrorActionPreference = 'Stop'
# PowerShell 7.2 ignores this preference. Also check every native exit explicitly.
$PSNativeCommandUseErrorActionPreference = $true
$shell = Join-Path $Distribution 'Shell'
$proof = Join-Path $Distribution 'evidence'
New-Item -ItemType Directory -Path $shell -Force | Out-Null
New-Item -ItemType Directory -Path $proof -Force | Out-Null
rustc --edition 2024 --test crates/shell/src/views/switch_layout.rs -o SwitchLayout.exe
if ($LASTEXITCODE -ne 0) { throw "Switch layout compilation failed with exit $LASTEXITCODE." }
./SwitchLayout.exe
if ($LASTEXITCODE -ne 0) { throw "./SwitchLayout.exe failed with exit $LASTEXITCODE." }
cargo test --locked --release -p smooth-motion -p smooth-shapes -p smooth-core | Tee-Object "$proof/core-tests.txt"
if ($LASTEXITCODE -ne 0) { throw "cargo test failed with exit $LASTEXITCODE." }
$env:LIQUID_FILTER_REPORT = Join-Path (Resolve-Path $proof) 'diffusion.csv'
try {
    # Upstream keyboard tests feed the state machine in memory, without installing a hook.
    cargo test --locked --release -p smooth-compose -p smooth-platform --lib -- liquid_ keys::tests:: | Tee-Object "$proof/shell-tests.txt"
    if ($LASTEXITCODE -ne 0) { throw "Shell platform tests failed with exit $LASTEXITCODE." }
    Get-Content $env:LIQUID_FILTER_REPORT
} finally { Remove-Item Env:LIQUID_FILTER_REPORT }
# Exercise the pinned views against their real layout engine without a
# desktop target, launch request, media session, live clipboard or radio.
cargo test --locked --release -p smooth-shell -- controls:: views::quick:: views::settings:: views::switcher:: input::tests:: plates::liquid_ surface::tests:: overlay::tests:: app::preview_flow::keyboard_ --test-threads 1 | Tee-Object "$proof/view-tests.txt"
if ($LASTEXITCODE -ne 0) { throw "Shell view tests failed with exit $LASTEXITCODE." }
# Share Windows bindings between the shell and the upstream build check.
# The example is never run or included in the executable distribution.
cargo build --locked --release -p smooth-shell -p smooth-platform --bin liquiddroid-shell --example probe
if ($LASTEXITCODE -ne 0) { throw "cargo build failed with exit $LASTEXITCODE." }
$exe = Join-Path $shell 'liquiddroid-shell.exe'
Copy-Item 'target/release/liquiddroid-shell.exe' $exe
Copy-Item "$Distribution/liquid_motion.dll" $shell
Copy-Item 'COPYING','README.md','NOTICES.txt','LICENSE-APACHE' $shell
# Render only app-owned fixtures. User windows never enter these images.
"stage,elapsed_ms" | Set-Content "$proof/render-stages.csv"
function Invoke-ShellFrame {
    param([string]$View, [string]$Name, [string]$Theme, [string]$Wall, [string]$Scale, [string[]]$Options)
    $file = "$proof/shell-$Name.png"
    $accent = if ($View -eq 'chart') { 'accent=#086ae8' } else { 'accent=#146de6' }
    $arguments = @('--render',$View,"`"$file`"",$Theme,"scale=$Scale","`"wall=$Wall`"",$accent)
    if ($Lagoon) { $arguments += "`"cover=$Lagoon`"" }
    $arguments += $Options
    $trace = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
    $timer = [Diagnostics.Stopwatch]::StartNew()
    try {
        $p = Start-Process -PassThru -FilePath $exe -ArgumentList $arguments -RedirectStandardError $trace
        if (!$p.WaitForExit(60000)) {
            $p.Kill()
            [void]$p.WaitForExit(2000)
            throw "Shell view timeout $Name"
        }
        if ($p.ExitCode -ne 0 -or !(Test-Path $file) -or (Get-Item $file).Length -lt 2048) {
            throw "Cannot render $Name with exit code $($p.ExitCode)"
        }
        "$Name,$($timer.ElapsedMilliseconds)" | Add-Content "$proof/render-stages.csv"
        Write-Host "Verified $Name in $($timer.ElapsedMilliseconds) ms"
    } catch {
        if (Test-Path $trace) { Get-Content $trace -Tail 24 }
        if (Test-Path "$proof/visual-proof.txt") { Get-Content "$proof/visual-proof.txt" }
        throw
    } finally {
        Remove-Item -LiteralPath $trace -ErrorAction SilentlyContinue
    }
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
    # Isolate the readback, timed input and navigation suites. Each has
    # its own compositor, 60-second deadline and failure diagnostics.
    Invoke-ShellFrame quick composition dark $Night 2 @('regular',"`"visual=$proof`"")
    # Isolated Composition surfaces with the actual settings scroll layers,
    # close target and islands. The ordinary offscreen proofs below remain
    # independent and available even on runners without Visual capture.
    if ($env:GITHUB_ACTIONS -eq 'true' -and $env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
        foreach ($case in @(
            @{ Id='984'; Scale=1; Theme='light'; Wall=$Lagoon; View='984x501'; Extra=@() }
            @{ Id='1440'; Scale=1; Theme='dark'; Wall=$Night; View='1440x900'; Extra=@() }
            @{ Id='984-150'; Scale=1.5; Theme='light'; Wall=$Lagoon; View='656x334'; Extra=@('still','top') }
        )) {
            $name = "sheet-$($case.Id)"
            $folder = Join-Path $proof $name
            New-Item -ItemType Directory -Path $folder -Force | Out-Null
            $options = @('regular','desktop',"viewport=$($case.View)","`"sheet=$folder`"") + $case.Extra
            try {
                Invoke-ShellFrame settings-look $name $case.Theme $case.Wall $case.Scale $options
                if (!(Test-Path "$folder/sheet-proof.txt")) { throw "Missing $name compositor result" }
            } finally {
                if (Test-Path "$folder/sheet-proof.txt") { Get-Content "$folder/sheet-proof.txt" }
            }
        }
    }
    # Compare the real island at the same physical size, independent of
    # the picture. Save a compositor readback alongside each D2D render.
    if ($env:GITHUB_ACTIONS -eq 'true' -and $env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
        $papers = [ordered]@{ night=$Night; lagoon=$Lagoon; pearl=$Pearl }
        if ($Photo) { $papers.coffee = $Photo }
        foreach ($paper in $papers.Keys) {
            foreach ($theme in @('dark','light')) {
                $cases = @(@{ Id='984'; Scale='1'; View='984x501'; Extra=@() })
                if ($theme -eq 'dark' -and $paper -in @('night','lagoon')) {
                    $cases += @(
                        @{ Id='984-125'; Scale='1.25'; View='787.2x400.8'; Extra=@() }
                        @{ Id='984-150'; Scale='1.5'; View='656x334'; Extra=@() }
                        @{ Id='1440'; Scale='1'; View='1440x900'; Extra=@() }
                    )
                }
                foreach ($case in $cases) {
                    $name = "quick-$paper-$theme-$($case.Id)"
                    $folder = Join-Path $proof $name
                    New-Item -ItemType Directory -Path $folder -Force | Out-Null
                    $options = @('regular','desktop',"viewport=$($case.View)","`"quick-proof=$folder`"") + $case.Extra
                    try {
                        Invoke-ShellFrame quick $name $theme $papers[$paper] $case.Scale $options
                        if (!(Test-Path "$folder/quick-proof.txt")) { throw "Missing $name compositor result" }
                    } finally {
                        if (Test-Path "$folder/quick-proof.txt") { Get-Content "$folder/quick-proof.txt" }
                    }
                }
            }
        }
    }
    # Start with a clear work area and the complete, unexpanded bar.
    # Each trace opens Quick from its measured target and returns to rest.
    if ($env:GITHUB_ACTIONS -eq 'true' -and $env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
        foreach ($case in @(
            @{ Id='984'; Scale='1'; View='984x501' }
            @{ Id='984-125'; Scale='1.25'; View='787.2x400.8' }
            @{ Id='984-150'; Scale='1.5'; View='656x334' }
            @{ Id='1440'; Scale='1'; View='1440x900' }
        )) {
            foreach ($mode in @('default','compact')) {
                $name = "bar-$mode-$($case.Id)"
                $folder = Join-Path $proof $name
                New-Item -ItemType Directory -Path $folder -Force | Out-Null
                $options = @('regular','desktop',"viewport=$($case.View)","`"bar-proof=$folder`"")
                $theme = 'dark'
                $paper = $Night
                if ($mode -eq 'compact') {
                    $theme = 'light'
                    $paper = $Lagoon
                    $options += @('compact','top')
                    if ($case.Id -eq '984-150') { $options += 'still' }
                }
                try {
                    Invoke-ShellFrame bar $name $theme $paper $case.Scale $options
                    if (!(Test-Path "$folder/bar-proof.txt")) { throw "Missing $name bar capture report" }
                } finally {
                    if (Test-Path "$folder/bar-proof.txt") { Get-Content "$folder/bar-proof.txt" }
                }
            }
        }
    }
    # Keep each DPI run independent, including the repeated full redraw
    # baseline. No other monitor consumes its 60-second deadline.
    $grids = @('100','125','150','200')
    foreach ($grid in $grids) {
        $folder = Join-Path $proof "dpi-$grid"
        New-Item -ItemType Directory -Path $folder -Force | Out-Null
        Invoke-ShellFrame quick "control-$grid" dark $Night 2 @('regular',"grid=$grid","`"exercise=$folder/interaction.csv`"")
    }
    foreach ($table in @('interaction.csv','bar-hit.csv')) {
        Get-Content "$proof/dpi-100/$table" | Set-Content "$proof/$table"
        foreach ($grid in $grids[1..3]) {
            Get-Content "$proof/dpi-$grid/$table" | Select-Object -Skip 1 | Add-Content "$proof/$table"
        }
    }
    $inputRows = @(Import-Csv "$proof/interaction.csv")
    foreach ($dpi in @('1.00','1.25','1.50','2.00')) {
        $operations = @($inputRows | Where-Object scale -eq $dpi | Group-Object operation)
        if ($operations.Count -ne 18 -or @($operations | Where-Object Count -ne 1).Count) {
            throw "Incomplete interaction samples at ${dpi}x"
        }
    }
    Invoke-ShellFrame settings-look navigation dark $Night 2 @('regular',"`"navigation=$proof/navigation.csv`"")
    if (@(Import-Csv "$proof/navigation.csv").Count -ne 620) { throw 'Incomplete navigation grid' }
    $anchors = @(Import-Csv "$proof/anchors.csv")
    if ($anchors.Count -ne 432 -or @($anchors | Where-Object { [int]$_.focused -gt 0 }).Count -ne 36) {
        throw 'Incomplete Quick settings and tray placement or focus grid'
    }
    # Slot count depends on fit and status content. Require every combination
    # of size, DPI, edge and island, with at least one verified real target.
    $bars = @(Import-Csv "$proof/bar-hit.csv" | Group-Object -Property width,height,dpi,edge,island)
    if ($bars.Count -ne 28) { throw "Incomplete bar grid of $($bars.Count) groups" }
    Get-Content "$proof/interaction.csv"
    if (Test-Path "$proof/visual-proof.txt") { Get-Content "$proof/visual-proof.txt" }
    if (Test-Path visual.bgra) {
        python film.py visual.bgra "$proof/visual-motion.png" observed
        if ($LASTEXITCODE -ne 0) { throw "python film.py failed with exit $LASTEXITCODE." }
        Remove-Item visual.bgra
    }
    if (Test-Path controls.bgra) {
        python film.py controls.bgra "$proof/controls-motion.png" observed
        if ($LASTEXITCODE -ne 0) { throw "python film.py failed with exit $LASTEXITCODE." }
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
    # The same work area at two display scales. Render one panel with
    # the bar at its real origin. No host monitor or desktop readback.
    Invoke-ShellFrame bar proof-bar-984 light $Lagoon 1 @('regular','desktop','viewport=984x501')
    Invoke-ShellFrame quick proof-quick-984 dark $Night 1 @('regular','desktop','viewport=984x501')
    Invoke-ShellFrame settings-look proof-look-984 light $Lagoon 1 @('regular','desktop','viewport=984x501')
    Invoke-ShellFrame settings-look proof-look-984-125 dark $Night 1.25 @('regular','desktop','viewport=787.2x400.8')
    Invoke-ShellFrame settings-look proof-opaque-984 light $Lagoon 1.25 @('opaque','still','desktop','viewport=787.2x400.8')
    Invoke-ShellFrame settings-look proof-top-984 light $Lagoon 1.5 @('regular','desktop','top','fixed-theme','viewport=656x334')
    Invoke-ShellFrame settings-look proof-top-1440 dark $Night 1.5 @('clear','desktop','top','fixed-theme','viewport=960x600')
    Invoke-ShellFrame settings-look proof-look-1440 dark $Night 1 @('regular','desktop','viewport=1440x900')
    Invoke-ShellFrame settings-look proof-look-1440-150 light $Lagoon 1.5 @('regular','desktop','viewport=960x600')
    Invoke-ShellFrame start proof-start-1440 light $Lagoon 1 @('regular','desktop','viewport=1440x900')
    Invoke-ShellFrame home proof-home-1440 dark $Night 1.5 @('regular','desktop','viewport=960x600')
    # Invert the usual theme and wallpaper pairing at minimum tint. These
    # are the steepest contrast changes under the text and focus marks.
    foreach ($finish in @('regular','clear')) {
        Invoke-ShellFrame settings-look "proof-$finish-984" dark $Lagoon 1 @($finish,'min-tint','desktop','viewport=984x501')
        Invoke-ShellFrame settings-look "proof-$finish-1440" light $Night 1.5 @($finish,'min-tint','desktop','viewport=960x600')
    }
    foreach ($frame in Get-ChildItem "$proof/shell-proof-*.png") {
        $png = [IO.File]::ReadAllBytes($frame.FullName)
        $w = [Net.IPAddress]::NetworkToHostOrder([BitConverter]::ToInt32($png, 16))
        $h = [Net.IPAddress]::NetworkToHostOrder([BitConverter]::ToInt32($png, 20))
        $expected = if ($frame.Name -match '-984') { '984x501' } else { '1440x900' }
        if ("${w}x${h}" -ne $expected) { throw "Unexpected size for $($frame.Name) at ${w}x${h}" }
    }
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
if ($LASTEXITCODE -ne 0) { throw "python film.py failed with exit $LASTEXITCODE." }
Remove-Item panel.bgra
if ($env:RUNNER_ENVIRONMENT -eq 'github-hosted') {
    # This test runs in its own process with a fresh disposable profile.
    $env:LIQUIDDROID_SHELL_HOME = Join-Path $env:RUNNER_TEMP ([guid]::NewGuid().ToString())
    try {
        cargo test --locked --release -p smooth-shell -- --ignored --exact app::preview_flow::hosted_preview --nocapture --test-threads 1 | Tee-Object "$proof/preview-flow.txt"
        if ($LASTEXITCODE -ne 0) { throw "Preview input tests failed with exit $LASTEXITCODE." }
        if (!(Select-String -Path "$proof/preview-flow.txt" -SimpleMatch '1 passed')) { throw 'Hosted preview flow was skipped.' }
    } finally { Remove-Item Env:LIQUIDDROID_SHELL_HOME }
    ./preview-test.ps1 -Executable $exe -Proof $proof
}
# Include all matching source, licenses and Cargo dependencies beside the independent executable.
New-Item -ItemType Directory .cargo -Force | Out-Null
cargo vendor --locked --versioned-dirs vendor | Set-Content .cargo/config.toml -Encoding utf8NoBOM
if ($LASTEXITCODE -ne 0) { throw "cargo vendor failed with exit $LASTEXITCODE." }
cargo metadata --offline --locked --format-version 1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw "cargo metadata failed with exit $LASTEXITCODE." }
tar.exe -a -cf "$shell/Source.zip" Cargo.lock Cargo.toml COPYING LICENSE NOTICES.txt LICENSE-APACHE crates blood README.md build.ps1 preview-test.ps1 film.py prepare.py liquid.patch .cargo vendor
if ($LASTEXITCODE -ne 0) { throw "tar.exe -a failed with exit $LASTEXITCODE." }
