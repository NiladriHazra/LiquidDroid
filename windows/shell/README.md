# LiquidDroid Shell

Optional, separate GPL-3.0-only Windows shell based on [Smooth 0.7.2](https://github.com/fursonek/smooth/tree/ab01cff09f4b0603bb0640538bc5282001fb2d7b), copyright Smooth contributors. Changes dated 2026-12-29, 2026-12-30 and 2027-01-02 by the LiquidDroid project. The patch identifies modifications and the overlay adds the material and portable integration. Original MIT and Apache notices in the individual crates remain applicable. The existing window picker remains independent.

## Run and recover

Use the three shell buttons in the picker. You can also run `Shell/liquiddroid-shell.exe` directly. No arguments or `--try` starts preview. The bar sits above the normal Windows taskbar using each display's work area. Preview does not register replacement shortcuts or claim an appbar. Selecting preview during replacement releases the shortcuts and reserved work area. The shell enters preview once the taskbar worker has finished and its recovery receipt has cleared. An unconfirmed handover displays an error. Dismiss it to let the shell close and retry.

Choose **Replace taskbar** or run with `--replace`. Read and accept the confirmation first. The launcher supervises the visible shell process and the shell registers **Ctrl+Alt+Q** before hiding anything. If registration or recovery is unavailable, replacement cannot proceed. Explorer remains the desktop and notification-area owner. The Windows key opens Start. Win+A opens Quick Settings. Alt+Tab opens the window switcher. Adjust these shortcuts in Settings. To reach native tray icons, press Win+B with Windows key handling enabled, or right-click the bar and choose **Show Windows taskbar**. Use the same shortcut or menu to hide it again. These commands only apply to the replacement session.

The status group's network and sound area opens Quick Settings. The clock or central pill opens Home. Select the grid for Start, type to search and use Escape to dismiss a panel. Right-click the bar for Settings, Task Manager or Quit. Settings cover appearance, motion, tint, size, position, screens, the app list, shortcuts and optional feeds. Preview keeps replacement preferences for the next confirmed session. Some protected windows, system shortcuts and exclusive full-screen apps stay under Windows control.

Choose **Restore Windows**, **Quit** or use `--restore`. Ctrl+Alt+Q is also available during replacement. If the bar hangs, end the unresponsive shell process in Task Manager and allow the guard to run. The recovery parent waits on the shell process handle and retries up to 30 times on exit. If the same receipt remains or cannot be read, it reports failure and exits with status 4. It never restores a newer owner’s taskbar. Ending the entire launcher tree can terminate both processes. The next preview also checks for an outstanding receipt before it starts. To retry, run `liquiddroid-shell.exe --restore`. An unconfirmed restore reports an error and exits with status 4. The silent `--quit` command uses the same exit status without a dialog. Do not delete the data directory or end the guard before restoring. If both processes are killed and Explorer is unresponsive, save work and sign out and back in. No startup or system shell setting is written.

The data directory is `%LOCALAPPDATA%\LiquidDroid Shell`. It holds local configuration, optional content and the temporary taskbar receipt. A session marks only Explorer taskbars it found visible. A new window cannot inherit the old window's property. A session mutex serializes receipt changes so a delayed guard cannot remove a new session's recovery record. The helper checks the receipt and session marker before returning visibility. It never rewrites the auto-hide preference. Windows owns appbar work area and can keep its own reservation even while the taskbar is hidden.

The shell uses the window list, app index, wallpaper, device and playback information to display the desktop. Audio visualization, clipboard history, message codes, notification display, screenshot tracking and usage providers are off by default. If enabled, the audio visualizer samples playback locally only while the waveform is visible and motion is allowed. Enable only the features you want. System actions such as opening apps, changing volume or adjusting Windows settings take effect normally and persist on exit. A network service you choose for search, calendar or weather can receive the corresponding request. No sign-in or telemetry service is required to run the shell.

## Choose a material

Right-click the bar and open **Settings → Appearance**. Choose **Dark**, **Light** or **Like Windows**. These are the three labeled segments from Smooth. Like Windows follows the Windows app theme. The desktop and controls update in place. On short displays, the navigation column scrolls independently. When the current and requested themes resolve to the same palette, the shell updates the selection and keeps the wallpaper layers.

Under **Background**, choose **Live**, **Wallpaper** or **Solid**. Wallpaper starts with the Regular finish and 48% tint. To show more detail, select Wallpaper and enable **Clear** below Typeface. A saved preference takes precedence. Tint adjusts the glass color. If Windows turns transparency off, the shell shows the local system preference and uses an opaque background.

| Setting | What the shell can show |
| --- | --- |
| Wallpaper | A frosted copy of the Windows wallpaper with a stronger bend near the rim. Small controls sample a second, thinner layer at their own position. |
| Clear | More wallpaper detail at the same edge. Use Regular for busy pictures. |
| Live | Windows supplies the changing blur from windows behind the surface on supported desktops. The shell can bend wallpaper at the edge, but it never reads another app's pixels through this material. |
| Solid | Opaque controls for lower cost and contrast. Windows contrast themes and reduced transparency override the saved choice. |

The shell and its glass are separate from the window picker. Applying a DWM attribute with the picker cannot replace another application's widgets, change an opaque client area or assign this shader to Windows itself.

## Smooth 0.7.2 coverage

LiquidDroid builds the pinned Rust sources directly. The previous shell was based on [0.6.0](https://github.com/fursonek/smooth/tree/f8599a83c7216d11eca02cb884f4af203839281f). The [upstream changes](https://github.com/fursonek/smooth/compare/f8599a83c7216d11eca02cb884f4af203839281f...ab01cff09f4b0603bb0640538bc5282001fb2d7b) span 711 commits. Smooth supplies layout, labels, keyboard order, touch and mouse behavior. LiquidDroid changes the material, the portable session, recovery and small-screen fit. The Windows CI package targets x64. Upstream ARM64 support does not validate this package on ARM64.

| Area | Automated scope | Needs a dedicated Windows test session |
| --- | --- | --- |
| Dock, status, Start, search and menus | Synthetic app list, layout, hit regions, hover and keyboard handlers in the shell | Launching, task switching across apps, drag and drop, IME and Narrator |
| Home, notifications, calendar and media | Synthetic events, messages and tracks, focus movement and scroll layout | Notification access, real media sessions, quiet hours, online calendars and local accounts |
| Quick settings | Button actions in test state, radio layouts, two retained meters, slider input and compositor updates | Physical audio, brightness, connected devices, power, Wi-Fi, Bluetooth and VPN changes |
| Settings | All 14 pages, scroll and hit tests, synthetic short work areas, saved choices and palette changes | Physical mixed-DPI changes, device loss, contrast themes, touch hardware and battery measurements |
| Windows and desktops | A disposable frame, owner changes, placement and synthetic switcher pages | Native snapping, multiple monitors, other apps and virtual desktop changes |
| Glass and motion | Direct2D fixtures, numerical Lagoon comparison and isolated Composition visuals where supported | Real backdrop stacking, GPU performance and physical presentation |
| Recovery | Fake receipts, disposable HWNDs and hosted preview startup and quit | Opt-in replacement, real Explorer restarts, full-screen apps and sign-in boundaries |

The Windows taskbar settings page manages tray icons. Smooth's tray interception, app installation, updater, launch at sign-in, elevated launches, restart of Explorer and desktop eyedropper are excluded. The color picker uses the Windows color dialog. The screenshot shortcut opens the Windows app. Windows controls whether the app is installed. Lock screen opens the Windows personalization page. The separate Lock command requests a normal Windows lock. Neither action draws on the secure desktop.

## Engine and tradeoffs

| Layer | Implementation and rationale |
| --- | --- |
| Windows behavior | [Smooth 0.7.2](https://github.com/fursonek/smooth/tree/ab01cff09f4b0603bb0640538bc5282001fb2d7b) provides the island layout, search, window switcher, per-display overlays, media and settings. This build removes the private tray host, private DWM thumbnail entry point, updater, installer, elevated launches and automatic restart. [DWM thumbnails](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/nf-dwmapi-dwmregisterthumbnail) may have square corners. The native notification area remains with Explorer. |
| Motion | [Rune motion](https://github.com/anomalyco/rune/tree/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune-motion) evaluates the shell spring positions and velocities when targets move. The Windows compositor interpolates visuals at display cadence. Panel opening uses a spring, collapse returns without overshoot and input can interrupt a transition. Glyphs and text use separate Direct2D and DirectWrite layers. |
| Optics | [Blood 0.0.25](https://github.com/anomalyco/blood/tree/v0.0.25) builds a 257-point table with four optical channels across the glass edge. The shell calls the DLL once, checks every value against Rust and uses the Rust path if the DLL is unavailable or mismatched. The pre-alpha compiler stays outside the input loop. This is a native Rust shell using Rune and Blood in motion and optics. |
| Material | [Windows Composition](https://learn.microsoft.com/en-us/windows/uwp/composition/composition-effects) supplies host backdrop blur, saturation, clipping, shadow, an edge highlight and light that follows the pointer. The wallpaper layer bends a cached copy of the display's wallpaper close to the rim, with a distance field and bilinear sampling derived from LiquidDroid’s Android optics. The live blur is system-composited. Arbitrary foreground app pixels are never read back for refraction. Custom optics apply to the shell's own surfaces. |
| Rendering cost | Direct2D paints native content to reusable layers using D3D11 WARP first, with hardware fallback. Composition owns movement. Live blur costs more compositor work. Regular and Clear cache separate images for the panel and controls on each display and Solid removes refraction. Windows contrast themes and disabled transparency suppress the glass path. Save power switches Live to wallpaper and limits continuous animation. The default animation setting follows Windows. Choose Off to skip motion. No browser, WebGL runtime, per-frame DLL call or desktop capture is required. [Win2D](https://github.com/microsoft/Win2D) and [Windows App SDK](https://github.com/microsoft/WindowsAppSDK) offer alternative drawing and application layers. Smooth already uses the underlying Windows interfaces directly. |

In dark Regular glass the shell meters the wallpaper once per display. It uses the same exposure for the diffuse panel and both control samples. Long shadows stay visible on bright backgrounds. Small active controls transmit local brightness with a limit on how much a conflicting wallpaper hue can shift the accent. The slider retains its full-length sample when its value changes. A [Composition mask](https://learn.microsoft.com/en-us/uwp/api/windows.ui.composition.compositionmaskbrush) and [nine-grid brush](https://learn.microsoft.com/en-us/uwp/api/windows.ui.composition.compositionninegridbrush) round its moving end without stretching the sampled image.

## Build from source

From the LiquidDroid checkout, use Python 3.12+, Git and a developer PowerShell with x64 MSVC, Windows SDK and Rust 1.99.1. From `windows`, run `python shell/prepare.py` into a fresh target. Preparation fetches the exact upstream revision, validates the GPL license and applies the LiquidDroid patch and overlay. To reuse a local clone pass `--source PATH`. From `target/shell` run `cargo build --locked --release -p smooth-shell`. Find `liquiddroid-shell.exe` under `target/release`.

The separately distributed `Source.zip` contains the prepared modified files, pinned Cargo lockfile, vendored crate sources, license notices, Blood source and build scripts. Extract into a fresh directory. From its root use the following commands. The Rust build works offline with a provisioned toolchain. To build the optional native library put Blood 0.0.25 on PATH.

```powershell
cargo build --locked --offline --release -p smooth-shell
$env:BLOOD_CPU = "x86-64"
Push-Location blood/motion
blood build liquid_motion --release --emit cdylib --target windows-x64 -o ../../target/release/liquid_motion.dll
Pop-Location
```

The GPL in `COPYING` covers the modified shell. Retain all upstream notices and provide the full matching source when redistributing it. The source package includes the applied overlay under `crates`. It is ready for Cargo without running preparation again.

## What verification covers

The Windows job tests the visibility routines on disposable windows, including 120 repeated cycles, a foreign marker, a previously hidden window and handle destruction. It never hides the runner's actual taskbar. It starts a preview with an isolated data folder, checks the guard handshake and orderly quit, and records a short process CPU sample after warmup. Process CPU excludes DWM, GPU and other processes.

On a hosted runner, `preview-flow.txt` covers a separate test process. It sends events directly to the shell handler using the actual screen coordinates of its controls. It checks Quick settings, Tab and Escape, navigation, Settings drag bounds, theme changes, Close, Start and a fresh profile. The drag numbers time dispatch including visual updates, excluding physical input and frame presentation. No keyboard or mouse events are sent to Windows or another app.

A manual dispatch of the existing Windows glass workflow also builds both unmodified Smooth revisions in temporary directories. It runs only their `--render` mode. The evidence folder's `references/geometry.csv` compares the current pin to this shell using `layers.json` from each renderer. It checks sizes, radii, hit rectangles, labels and order. It accounts separately for the administrator and restart actions. The export covers chrome. Scrollable contents use the navigation and interaction probes instead. No upstream executable or temporary icon layer is included in the results.

The output uses app-owned scenes with the gallery art and an optional [CC0 coffee photograph by Rachel Michetti](https://github.com/scikit-image/scikit-image/blob/v0.24.0/skimage/data/_fetchers.py). The hosted test checks the photo’s SHA-256. It ships no photo in the executable or source archive. The large review layouts combine several pages for inspection. They do not imply that all three panels open together on the desktop.

- `shell-proof-*.png` uses a single shell state in a 984 × 501 or 1440 × 900 work area. The 125 and 150 suffixes select 125% and 150% scale. The opaque example turns off transparency and animations. These tests use the product layout and offscreen renderer. They cannot verify a physical monitor transition. To reproduce from the packaged shell, use `liquiddroid-shell.exe --render settings-look look.png light scale=1 desktop regular viewport=984x501 wall=lagoon.jpg accent=#146de6` with a local copy of the gallery photo. PowerShell checks each PNG size.
- `shell-proof-clear-984.png` and `shell-proof-regular-984.png` use the dark palette over Lagoon at minimum tint. Their 1440 counterparts use the light palette over Night. For example, run `liquiddroid-shell.exe --render settings-look check.png dark scale=1 desktop clear min-tint viewport=984x501 wall=lagoon.jpg accent=#146de6`. Check the subtitle, selected theme and navigation, then repeat with a top bar using `top`. The material tests check flat surfaces against a grid of colors and verify that moving the Tint slider changes the dye across its range.
- `shell-optics.png` compares the native renderer against the Android Lagoon example at 720 × 1560. `shell-monitor.png` applies the smaller sample grid and filter used by the desktop. The original JPEG supplies the artwork. The Android reference opens only after the Windows pixels are rendered. The CSV files report absolute RGB differences on a scale of 0 to 255 for the face, rim and entire shape, including the text. These are registered test scenes, before optional contrast protection on the two large panes.
- `render-stages.csv` records elapsed milliseconds for each shell probe, including process launch, setup and PNG output. The Composition readbacks, control timings and navigation grid run in separate processes with individual 60-second limits. Each of the four scales (100%, 125%, 150% and 200%) contributes the same 18 operations.
- `navigation.csv` exercises hit testing across screen sizes, scale and placement. `bar-hit.csv` checks app and status buttons at their center and four edges at the top and bottom of the work area. The theme probe tests radio actions, hit targets, focus and preference round trips in fresh temporary directories.
- `interaction.csv` separates the input operation from submission to Windows Composition. For each scale the theme probe measures 30 changes after six warmups. The in-place update includes glass and content. The other two series measure a full page rebuild and a matching-palette change on a retained surface. These tests use a cached background and exclude file I/O, other panels and final presentation. `diffusion.csv` times the background filter separately.
- `core-tests.txt` includes parsing, malformed settings, saved choices and appearance decisions. After preparing the shell, run `cargo test --locked -p smooth-core -p smooth-motion -p smooth-shapes` from the prepared directory to repeat these portable tests.
- `shell-motion.png` is a deterministic 60 Hz illustration of the Rune geometry, anchor, fade, clip and zoom timings. For observed frames see `visual-proof.txt`. Where available, [CreateFromVisual](https://learn.microsoft.com/en-us/uwp/api/windows.graphics.capture.graphicscaptureitem.createfromvisual) records a detached Composition tree with synthetic content and the actual shell renderer. The timestamp logs and lossless animations describe frames received by the test. They cannot establish the final desktop output, physical input latency or the display's refresh rate.

### Review the Windows frames

Download the Windows glass artifact and extract it into a new directory. Use the PNGs in `evidence` at native resolution. The full frames come from retained shell surfaces in an isolated Windows Composition visual. The matching `shell-*.png` files come from the Direct2D renderer.

- `quick-*/quick-rest.png` and `quick-footer.png` show Quick settings at rest and with the Settings button focused. At 984 × 501 and 100% the status pane starts at (120, 30) and measures 384 × 460 physical pixels. Compare the dark and light themes at that same position. At 125% and 150% check scrolling, the footer and the gap beside the bar. `anchors.csv` covers 432 placements with top and bottom edges, Quick settings and both tray modes. The smaller focus grid checks reachability.
- In the `bar-*` folders, compare Rest, Hover, Held, Expanded and Restored. The status pane replaces the status group. Neighbors move or yield space as in Smooth. `groups.csv` records both settled arrangements. `hits.csv` records Apps and Status targets at rest. The physical-pixel probes use each center and four inset edges. Compact changes meter presentation where those meters fit. The top 150% case uses reduced motion. Mid-motion PNGs are saved only when an intermediate frame arrives and motion is enabled.
- `sheet-*` shows Settings focus, Close hover, press, cancellation, drag, release, scrolling and dismissal. The 150% case uses reduced motion. The layout and input tests can detect clipping and incorrect actions. They cannot tell whether a transition looks right.

From the same LiquidDroid checkout with Python 3.10+ and Pillow, measure the 984 × 501 pairs with the following command. The optional `--coffee PATH` accepts the [exact test image](https://raw.githubusercontent.com/scikit-image/scikit-image/v0.24.0/skimage/data/coffee.png). Without this file, the tool still measures accent hue and renderer differences when Coffee frames are present.

```powershell
python windows/tools/quick_review.py PATH_TO_EXTRACTED_ARTIFACT/evidence --check
```

The report fits display-space luma to the centered wallpaper blurred by 12 pixels, excluding the footer, rim and controls. The slope measures response to changing brightness. Spearman correlation measures whether shadows and highlights stay in order. Neither value measures opacity. The check flags slope below 0.18 (0.40 on dark Midnight), correlation below 0.70, 95th percentile hue error at or above 11° against the fixture blue or an average RGB difference of two or more levels between renderers. Omit `--check` to inspect earlier revisions. Check text and motion visually as well.

With permission in a dedicated interactive Windows 11 test session, test preview and confirmed replacement at mixed DPI, taskbar auto-hide, Win+B, Explorer recreation, fullscreen, secure desktop return, the recovery helper after killing the main process and battery saver. Check each display's hit regions and the real backdrop against light, dark and moving windows. For power and frame pacing, compare equal-duration native desktop, Solid, Wallpaper and Live workloads at fixed refresh, brightness and power mode. Collect Windows Performance Recorder CPU, graphics and power traces across idle, panel opening, dragging and fullscreen. Report frame intervals, CPU and energy separately.

### Window commands and desktop boundaries

Right-click an app on the dock and open **Arrange window**. For an app with several windows, choose **All windows** and right-click a thumbnail. The menu offers activation and supported minimize, maximize and restore commands. For a normal resizable frame, **Left half** and **Right half** request a physical work-area rectangle on that display, allowing for invisible DWM borders. An app may enforce a larger minimum size. This manual placement does not create a Windows Snap Group. Use Windows' own title-bar drag and Snap Layouts for that.

The shell checks the current window owner before dispatch. Windows can deny a request, including for elevated apps. The picker’s Colors and Background buttons open Windows Settings. The upstream desktop eyedropper and its capture hooks are excluded. Switch desktops with Windows Task View or Win+Ctrl+Left/Right in preview. The public desktop manager does not offer an arbitrary desktop switch command. Lock delegates to Windows. The secure desktop, sign-in UI and notification area stay with Windows.

The hosted job exercises placement, minimize, maximize, restore and stale-owner rejection on its own disposable frame. It never targets an existing desktop app for that test. The interaction report separates value mapping from page and retained meter submission. A zero duration is below the timer resolution. Neither metric includes the audio driver, scanout or end-to-end input latency.
