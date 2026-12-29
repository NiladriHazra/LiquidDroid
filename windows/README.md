# LiquidDroid Desktop for Windows 11

A standalone Rust desktop companion. Both modes keep Explorer, the taskbar, Start, Alt+Tab and the notification area available.

- **Glass for Windows** is the default. Five quick tools float above the taskbar without claiming any work area. The droplet opens shortcuts to files, window controls, display, sound and installed apps. The other buttons open search, the window list, Control Center and Settings.
- **Glass desktop** adds a top menu bar and a magnifying dock. Choose it in Settings or use the switch at the bottom of the droplet menu. Return to **Settings → Glass for Windows** to release the top strip. The mode and dock customizations persist independently.

## Try it

Use a regular, non-elevated account. Build from this directory with Rust 1.99.1, the x64 MSVC toolchain, Visual Studio C++ Build Tools and a Windows 11 SDK. The repository's parent toolchain file pins Rust. Cargo downloads locked source dependencies on the first build.

```powershell
cd windows
cargo test --locked
cargo build --locked --release
.\target\release\liquiddroid-desktop.exe
```

**Quit** from the droplet menu, Settings or **Ctrl+Alt+Q**. Alt+F4 on the focused panel also exits. Escape only dismisses the panel.

| Shortcut | Action |
| --- | --- |
| Ctrl+Alt+G | Open quick tools in Windows mode or Settings in desktop mode |
| Ctrl+Alt+Space | Search |
| Ctrl+Alt+D | Show or hide the shelf or dock |
| Ctrl+Alt+M | Move the single shell to the monitor containing the pointer |
| Tab / Shift+Tab | Move the focus ring in a panel |
| Enter | Activate the focused control or selected result |
| Left / Right | Adjust a focused slider in 5% steps |

Global shortcuts are session-only and can conflict with another application. A pointer press activates on release over the same control. Drag away to cancel. Sliders track during the drag.

- Click an icon to launch its app. The magnifier searches the built-in actions, Windows Settings pages, open windows and local Start menu shortcuts. Type a substring, navigate with the arrows or Page Up / Page Down, then press Enter. Search text is never passed to a shell. **Go → All apps** opens the Windows apps folder.
- **Window** lists visible top-level apps. Select the title to focus a window. The three marks request minimize, maximize or restore, and close. Close sends the app a normal close request, so it can prompt about unsaved work. Windows can refuse focus or commands, especially across integrity levels.
- Use the sliders icon in the shelf or beside the clock for **Control Center**. The speaker slider changes the default multimedia endpoint. Click the Sound or Unmute label to toggle mute. Media keys address the current Windows media session. The network tile shows the active Wi-Fi profile when available. Wi-Fi, Bluetooth, Focus, display and keyboard controls open Windows Settings. Glass tint affects only the shell.
- **Edit Controls** toggles the shortcut row, player or date, and audio slider. Settings also covers appearance, reduced transparency, reduced motion, dock size, magnification and built-in launcher visibility. Search stays pinned. The browser tile opens Edge. Mail, Calendar and other optional apps need their Windows protocol handlers or executables installed.
- **Settings → Windows settings** opens real system pages for display, sound, network, devices, taskbar, apps, storage, updates, colors, accessibility and more. Search also finds power, notifications and About. Availability depends on Windows version, policy and hardware.
- **Settings → Appearance and motion** follows Windows app color mode by default. Choosing the light theme manually turns following off. System restrictions on transparency, contrast and animations take priority over saved preferences. This is a one-way read of Windows preferences. The shell never changes these system settings.
- **Settings → Wallpapers** offers three locally generated pictures. Selecting a swatch only changes the selection. **Apply wallpaper** opts into a temporary primary-display picture. The app requires a readable static previous image and declines slideshow or blank backgrounds. It leaves fit and positioning alone. **Restore previous picture** or normal exit attempts to restore the original only while the current path still matches the picture the app set.

Only Glass desktop registers a Windows appbar. The host listens for Explorer recreation, work area and per-monitor DPI changes. It suppresses its surfaces for a foreground borderless fullscreen client covering the selected monitor. The display choice is session-only and falls back to primary on disconnect. Normal exit unregisters it, releases hotkeys and closes all surfaces. It never edits Explorer, replaces system controls, injects a DLL, captures desktop pixels, installs a service, asks for elevation or configures startup. A user-requested app launch, window action, sound change, or change made inside Windows Settings persists independently of the shell.

If Explorer is starting or cannot reserve the menu bar, quick tools stay available. LiquidDroid remembers Glass desktop and your dock layout. It retries after 250 ms, 500 ms, 1 s, 2 s and 4 s, then waits for a taskbar or display change. Choose **Retry Glass desktop** in quick tools to try again immediately, or **Settings → Glass for Windows** to cancel recovery. The host removes its own previous registration before reconnecting because [Windows rejects a duplicate appbar](https://learn.microsoft.com/en-us/windows/win32/shell/abm-new).

Runtime files live under `%LOCALAPPDATA%\LiquidDroidDesktop`. They include `preferences.txt`, generated pictures and, while a temporary wallpaper is in use, `previous-picture.txt` with the original file path. After an interruption the app opens Wallpapers on the next launch if it can match the device, picture and original file. Use Restore to recover. The receipt is replaced before changing the picture and tracks both sides of the handoff. Older receipts use only the picture path on the primary display. If the saved picture has moved, use **Windows Settings → Personalization → Background**. After quitting and restoring the picture, remove that local folder to reset the app. There is no installer.

## Glass over other applications

On a supported Windows 11 desktop the shell asks Windows to blur the content behind a panel, the dock or the quick tool strip. Drag an ordinary window underneath a lens and scroll it. Content should remain live beneath the tint while the label and rim stay sharp. Minimize the window to return to the wallpaper lens. Settings → Appearance and motion → Reduce transparency turns off both translucent paths.

- The shell uses the documented `DWMWA_USE_HOSTBACKDROPBRUSH` attribute, a Windows.UI.Composition desktop target and a Direct2D Gaussian blur. DWM controls what is available to the brush. No screen capture API or application pixels enter the Rust renderer.
- Window bounds determine which spans of the glass need a transparent color veil. Exposed wallpaper retains LiquidDroid’s two-scale scattering and curved refraction. The live application material provides blur and highlights. It cannot reproduce the wallpaper shader’s per-pixel optical displacement on another app. Bounds are rectangular estimates, so unusual transparent windows, shadows and rounded corners can show a slightly different transition.
- This applies to LiquidDroid’s surfaces. It does not restyle Explorer, the taskbar, title bars or other applications. Remote sessions, battery saver, unavailable effects, policy, unsupported compositor targets and device errors can leave the wallpaper and ordinary alpha path active. Windows contrast and transparency preferences can force opaque rendering.
- The macOS preview and exported PNGs use fixture data. They cannot display the Windows host backdrop.

## Preview on macOS

```sh
cd windows
cargo run --locked --release --features preview -- --preview
cargo run --locked --release --features preview -- --smoke-preview
cargo run --locked --release --features preview -- --snapshot target/quick.png quick
cargo run --locked --release --features preview -- --snapshot target/center.png center
cargo run --locked --release --features preview -- --snapshot target/dark.png dark
cargo run --locked --release --features preview -- --snapshot target/tidal.png center tidal
```

The optional minifb window uses the same Rust layout, renderer, spring tracks and hit regions with simulated system data. Drag the sliders, open Settings, or press F2 to search. Escape closes the panel and then the preview. The smoke option opens the window, cycles through panels and exits. It makes no system changes. Snapshot mode uses the same fixture without a window. Snapshots render at 2×. Supported views include `compact`, `compact-dark`, `quick`, `modes`, `system`, `appearance`, `enter`, `press`, `exit`, `center`, `dark`, `desktop`, `search`, `windows`, `settings`, `wallpaper`, `dock` and `edit`. Rendering uses the machine's Segoe UI on Windows, Arial on macOS or DejaVu Sans for Linux raster tests. The preview reads the existing gallery photo from `../library/glass/assets/lagoon.jpg` if present. For this portrait reference it frames the horizon near the upper third. When it is absent the preview falls back to Tidal. An optional final argument accepts `tidal`, `saffron`, `iris` or a local JPEG/PNG path. No font, Apple symbol or third-party wallpaper is bundled in the binary. The raster tests require a supported system font pair.

For a deterministic five-second motion study on macOS, pipe raw RGBA to FFmpeg after the preview build. This replays mode switching, pointer travel, pressing and cancelling, tint changes, collapse and search through the shared renderer. The frame clock is simulated at 60 Hz. The output cannot measure Windows presentation performance.

```sh
target/release/liquiddroid-desktop --snapshot - motion | \
  ffmpeg -f rawvideo -pixel_format rgba -video_size 1280x800 -framerate 60 \
  -i pipe:0 -an -c:v libx264 -pix_fmt yuv420p -crf 16 target/Glass-Motion.mp4
```

## Implementation and compatibility

| Component | Responsibility |
| --- | --- |
| `src/model.rs`, `src/model/` | Typed actions, bounded preferences, search, layout and Rune spring retargeting. Rendering and input share one set of rectangles. |
| `src/ui.rs`, `paint.rs`, `icons.rs`, `wallpaper.rs` | Original vector icons, text, glass and procedural imagery. tiny-skia produces premultiplied RGBA. The dock and each Control Center group have independent lens shapes. The Windows host reads the selected display’s static wallpaper in Fill mode. The software renderer samples only that file and adds highlights and press lighting above the native blur. |
| `src/optics.rs` | CPU adaptation of [LiquidDroid’s shader](../library/glass/src/lens.wgsl). A circular sag curve offsets the sample along the rounded edge normal. Narrow and wide scattering fields supply clear and regular glass. The shader’s luminance and saturation terms and directional highlights are adapted for a premultiplied desktop layer. |
| `src/native/surfaces.rs`, `appbar.rs`, `src/model/reservation.rs` | Three small layered HWNDs, DPI-aware positioning, appbar registration and recovery, reusable top-down DIBs and BGRA presentation via UpdateLayeredWindow. No fullscreen invisible input surface. |
| `src/native/backdrop.rs`, `backdrop/effect.rs` | Up to three non-activating compositor windows sit directly behind the matching layered HWNDs. Rounded clips use the same geometry, opacity and spring transforms as the controls. Window regions remove gaps from input. The UI thread owns one dispatcher queue, or borrows a pre-existing one, and releases its targets first. |
| `src/native/events.rs`, `wake.rs`, `src/model/pacing.rs` | Out-of-process WinEvent notifications track foreground, location, minimization, visibility and cloaking. The wait loop combines input, display-rate frame deadlines and occasional status updates. |
| `src/native/audio.rs` | A dedicated Core Audio worker sleeps between requests. Only one operation is in flight. Pending slider values coalesce between mute toggles. Replies wake the UI, and only the final confirmed value replaces the preview. |
| `src/native/mod.rs`, `system.rs`, `background.rs` | Win32 message pump, hotkeys, ShellExecute, window identity checks, WinRT transport and network APIs, and guarded wallpaper restoration. Workers scan shortcuts, query media and generate wallpapers off the UI thread. |
| `src/ui/presentation.rs` | Opening, closing, pressure and staggered tile transforms. The same transforms position hit regions. Each contact illuminates its own lens before text is drawn. |
| `src/preview.rs` | Isolated sample data, interactive preview, PNG export and CPU drawing benchmark. |

Moving either slider updates at most once per scheduled frame, with an immediate final value on release. Volume-only changes invalidate the panel. Window movement notifications coalesce until the next display deadline. The endpoint worker opens when Control Center needs sound controls. It checks the [default multimedia output](https://learn.microsoft.com/en-us/windows/win32/api/mmdeviceapi/nf-mmdeviceapi-immdeviceenumerator-getdefaultaudioendpoint) and reuses its interface while the [endpoint ID](https://learn.microsoft.com/en-us/windows/win32/api/mmdeviceapi/nf-mmdeviceapi-immdevice-getid) matches. A changed device gets a read-only refresh and any remaining commands for the previous output are discarded. A missing endpoint leaves the Windows sound settings link available. No changes are sent on startup, refresh or smoke runs. At normal exit the worker gets up to 150 ms to finish pending writes. An unresponsive driver can still miss the last change.

The Windows host reads the selected monitor’s wallpaper file and offsets the sampled region by the work area origin. It decodes local drive-letter JPEG and PNG backgrounds up to 48 MiB, 12,288 pixels per side and a 160 MiB decoder allocation limit. It prepares the lens field on a worker at up to 2048 × 1600. Other wallpaper layouts, unavailable images and slideshows use an alpha-only fallback. Nothing captures other applications. The preview reads a known image so its result can differ from a Windows desktop.

The default build directly uses [Rune's SpringTrack](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune-motion/src/spring.rs) from revision `0d3b016b85bc78ebecd6634d0bed019a9b364b83`, the revision used by LiquidDroid. Retargeting preserves hover velocity. Rune's [full Windows material integration](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune/Cargo.toml#L193-L198) is opt-in for transparent DirectComposition hosts. This implementation owns its Win32 windows and uses the motion crate directly. Windows.UI.Composition handles the native host brush separately from Rune’s motion tracks. Wallpaper refraction is CPU-rendered.

[Blood](https://github.com/anomalyco/blood) 0.0.25 has [experimental x64 Windows support](https://github.com/anomalyco/blood/blob/v0.0.25/docs/windows-bootstrap.md). The optional `--features blood` build compiles `blood/motion` to a shared library on Windows. One C ABI call computes the continuous magnification response for the entire visible dock during pointer updates. Rust validates the interface at build time. Regular launches use the faster in-process Rust calculation. Launch `liquiddroid-desktop.exe --blood` to verify and select the experimental DLL. If the opt-in check fails, relaunch without the flag. Keep `liquid_motion.dll` next to the executable. On ARM64 macOS the benchmark uses a static library. Run `--bench-motion results.txt` for paired CPU timings and a parity check. These numbers exclude painting and display presentation.

```sh
# Put blood on PATH or set BLOOD to its executable path.
blood --version
cargo test --locked --features blood,preview
cargo run --locked --release --features blood,preview -- --blood --preview
```

## Research and design choices

- [Smooth at f8599a8](https://github.com/fursonek/smooth/tree/f8599a8) demonstrates a native Rust shell with motion, compositor-backed islands and a reversible trial mode. [WindowsEx](https://github.com/GrenAnHao/WindowsEx) and [NanoDock](https://github.com/DimoADE/NanoDock) illustrate Windows 11 Liquid Glass shells with Rune and DirectComposition. These are design references. No source, DLL, icons or binary assets from those projects are included.
- The read-only Smooth study covered shell guard, window lifecycle, bar and quick controls, layout, motion, compositor targets, glass materials, effects and window enumeration. LiquidDroid uses independent Win32 and Rust code. [Apple’s motion guidance](https://developer.apple.com/design/human-interface-guidelines/motion) and [accessibility guidance](https://developer.apple.com/design/human-interface-guidelines/accessibility) informed reversible transitions and immediate reduced-motion feedback.
- Microsoft documents [host backdrop support in Win32](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwmwindowattribute), [the host brush and policy limits](https://learn.microsoft.com/en-us/uwp/api/windows.ui.composition.compositor.createhostbackdropbrush), [desktop composition targets](https://learn.microsoft.com/en-us/windows/uwp/composition/using-the-visual-layer-with-win32), [Gaussian blur](https://learn.microsoft.com/en-us/windows/win32/direct2d/gaussian-blur), [effect metadata](https://learn.microsoft.com/en-us/windows/win32/api/windows.graphics.effects.interop/nn-windows-graphics-effects-interop-igraphicseffectd2d1interop) and [dispatcher shutdown](https://learn.microsoft.com/en-us/windows/win32/api/dispatcherqueue/nf-dispatcherqueue-createdispatcherqueuecontroller).
- The host follows Microsoft’s guidance on [taskbar creation messages](https://learn.microsoft.com/en-us/windows/win32/shell/taskbar), [DPI changes](https://learn.microsoft.com/en-us/windows/win32/hidpi/wm-dpichanged) and [system preferences](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-systemparametersinfow).
- Apple's [macOS Tahoe overview](https://www.apple.com/newsroom/2025/06/macos-tahoe-26-makes-the-mac-more-capable-productive-and-intelligent-than-ever/), [Materials guidance](https://developer.apple.com/design/human-interface-guidelines/materials) and [Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) informed the hierarchy and legibility controls. The built-in Control Center customization walkthrough on macOS 26.7.1 shows three separate half-width capsules beside a large media region, compact controls, full-width sliders and an editing action. The implementation adapts these groups to Windows capabilities.
- Microsoft documents the [appbar handshake](https://learn.microsoft.com/en-us/windows/win32/shell/application-desktop-toolbars), [layered windows](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-updatelayeredwindow) and [system backdrop types](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwm_systembackdrop_type). Native actions follow [window enumeration](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-enumwindows), [foreground restrictions](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setforegroundwindow), [ShellExecuteW](https://learn.microsoft.com/en-us/windows/win32/api/shellapi/nf-shellapi-shellexecutew), [Settings URIs](https://learn.microsoft.com/en-us/windows/apps/develop/launch/launch-settings), [endpoint volume](https://learn.microsoft.com/en-us/windows/win32/api/endpointvolume/nn-endpointvolume-iaudioendpointvolume), [media sessions](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssessionmanager), [network profiles](https://learn.microsoft.com/en-us/uwp/api/windows.networking.connectivity.networkinformation) and [desktop pictures](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nf-shobjidl_core-idesktopwallpaper-setwallpaper).

## Verification and performance

```sh
cargo fmt --check
cargo test --locked
cargo check --locked --target x86_64-pc-windows-msvc
cargo run --locked --release -- --bench target/draw-times.txt
```

The five queue tests use fake command and reply channels, including a stalled receiver, 10,000 input samples, mute ordering and output changes. They run in the Windows test suite. To run only that logic on a Mac without compiling the Windows bindings or accessing hardware, use `rustc --edition 2024 --test src/native/audio.rs -o target/audio-tests && target/audio-tests` after creating `target`.

CI separately runs `cargo test --locked --features blood audio_worker_read_and_wake -- --ignored --nocapture` on Windows. The test opens a real worker and checks two read-only requests, the thread message queue and delivery back to the UI thread. A runner with no output device must still wake the caller. The result in `evidence/audio.txt` distinguishes that case from an endpoint read. Neither test issues a system volume or mute change.

For an isolated smoke run on a Windows test runner, use `cargo run --locked --release -- --smoke-windows target/native-smoke.txt`. It creates temporary layered windows, draws both modes, checks visibility, dimensions and teardown, and skips global hotkeys, appbar reservations, file preferences, app launches and wallpaper changes. This only exercises the native drawing surfaces.

The Windows tests send `TaskbarCreated` and `WM_DISPLAYCHANGE` only to a hidden test window. They inject shell responses to verify rollback, signed display coordinates, a 100% to 150% scale change and 1,024 position notifications with one initial reservation. Shared tests use a simulated clock to check backoff, preference round-tripping and cancellation. An actual Explorer restart and monitor disconnect still require an interactive test desktop.

The composition probe prints the old `DwmIsCompositionEnabled` result for diagnosis and exercises the actual APIs regardless of that value. [Microsoft documents that manifest compatibility can make the old query report false](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/nf-dwmapi-dwmiscompositionenabled). On failure the probe reports the operation name and its HRESULT. Each target enables the host backdrop attribute and attaches the composition root before requesting its own effect brush.

The same test filter also runs an independent stress test, even when the session lacks a compositor. It creates and releases 512 COM effect graphs, queries their input identity, typed properties and bounds errors, and checks 512 two-lens GDI masks at seven scales. This does not require a visible window. A successful stress test alone provides no evidence of live blur.

To require the real composition path on a Windows 11 test desktop, run the following from PowerShell. This test creates a hidden host, instantiates the actual host brush and Direct2D effect, reshapes two clips, checks that the spare clip is hidden, and verifies HWND destruction. Without the environment flag it reports unavailable composition and permits the layered fallback. Even a successful hidden-target test cannot verify the appearance of a visible DWM frame.

```powershell
$env:LIQUIDDROID_REQUIRE_COMPOSITION = "1"
try {
    cargo test --locked native_backdrop_creation_and_teardown -- --nocapture
} finally {
    Remove-Item Env:LIQUIDDROID_REQUIRE_COMPOSITION
}
```

The target check requires the Windows Rust standard library. It checks types and APIs without linking or running a Windows executable. The benchmark times CPU frame construction using a 1440 × 900 fixture at 1× scale. It warms each surface for 30 frames, sweeps the pointer at simulated 60 Hz and reports the median and 95th percentile of the next 300 draws. This includes layout, rasterization and cache lookup. It excludes the initial wallpaper decode and blur, OS presentation, input latency, DWM composition, and display scanout. Run three release trials on a quiet machine with the same power plan. Keep the CPU, DPI, refresh rate and OS build with the measurements.

On a disposable Windows 11 test desktop, exercise both modes and switch back and forth with customized dock pins. Check that only desktop mode reserves a strip, the original work area returns in compact mode, and restarting Explorer does not add a second bar. Move to a monitor left of primary with Ctrl+Alt+M, change its scale and disconnect it. Open search from a running app, test Tab, Shift+Tab and Escape, then close a listed app independently before using its window controls. Turn off Windows animations and transparency and confirm the corresponding shell effects stop without changing saved preferences.

For performance testing, record a baseline with Explorer alone. Repeat with the shell idle, then sweep the dock for 30 seconds, open and edit Control Center, resize the dock and search the Start menu. Use Windows Performance Recorder and Analyzer to inspect CPU, DWM frame intervals, missed refreshes, private bytes and GDI handle counts. Compare p50 and p95 against the actual panel interval. Check 100%, 150% and 200% scaling, fullscreen entry and exit, a disconnected audio device, a missing protocol handler, a wallpaper changed externally, and hotkey conflicts. After quitting, verify taskbar visibility, the original work area, wallpaper and hotkey availability.

The shell is shown on one display at a time. The selected display provides its static wallpaper for refraction. Applying and restoring temporary wallpaper targets only the primary display. The dock can cover app content until hidden. Window lists refresh on open. Search covers shortcuts and windows, without crawling documents or indexing every packaged application. Text uses basic glyph rasterization with limited script support. Full UI Automation semantics, Windows hardware testing, native presented-frame results and visual parity with macOS remain unverified.

### Local observations

On Apple M5 / macOS 26.7.1 the interactive smoke preview completed and 27 shared tests passed in both `cargo test --locked` and `cargo test --locked --features preview`. The tests exercise hit maps, reverse transitions, motion preferences, both modes, keyboard focus, cancellation, dark and light contrast limits, receipt handling, cache isolation, wallpaper sampling, partial window coverage, moving compositor clips and display deadlines. The five-second visual replay uses the shared Rust renderer and simulated status data. Cross-checking `x86_64-pc-windows-gnullvm` on the Mac validates the Windows API bindings. Native focus transfer, Explorer restart, fullscreen, monitor hot-plugging and wallpaper restoration still require interactive Windows testing.

Three local release trials with the preview feature and no Blood adapter produced the following ranges. Other builds were active. These timings measure CPU drawing only and cannot establish Windows animation frame rate.

| 1× surface | Median | 95th percentile |
| --- | ---: | ---: |
| Dock during pointer sweep | 1.34–2.01 ms | 4.65–13.04 ms |
| Open Control Center | 1.96–2.01 ms | 6.79–9.03 ms |

Glass plates and launcher images use separate caches with 12 MiB and 6 MiB budgets respectively. A single oversized image can exceed a budget. The shell subscribes to [out-of-context WinEvents](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setwineventhook) and uses [a waitable timer](https://learn.microsoft.com/en-us/windows/win32/api/synchapi/nf-synchapi-createwaitabletimerexw) with [a message-aware wait](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-msgwaitformultipleobjectsex). During motion the Windows host schedules one-shot deadlines from the selected monitor’s reported refresh rate, with a 60 Hz fallback. A high-resolution waitable timer wakes alongside input when supported. Missed deadlines are skipped. The compact shelf can sleep indefinitely while idle. The desktop clock wakes at the next minute, Control Center refreshes status once a second and pending workers are checked at short intervals. A one-second fallback covers failed event subscriptions. This scheduling is independent of DWM presentation and cannot establish an actual frame rate.
