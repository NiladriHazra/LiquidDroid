# LiquidDroid Desktop for Windows 11

A standalone Rust desktop companion for the primary display. The menu bar reserves a strip at the top of the work area. The magnifying dock floats above the existing taskbar. Explorer, Start, the notification area and Alt+Tab remain available.

## Try it

Use a regular, non-elevated account. Build from this directory with Rust 1.99.1, the x64 MSVC toolchain, Visual Studio C++ Build Tools and a Windows 11 SDK. The repository's parent toolchain file pins Rust. Cargo downloads locked source dependencies on the first build.

```powershell
cd windows
cargo test --locked
cargo build --locked --release
.\target\release\liquiddroid-desktop.exe
```

**Quit** from the droplet menu at the top left or from Settings. **Ctrl+Alt+Q** exits, **Ctrl+Alt+D** shows or hides the dock, and **Ctrl+Alt+Space** opens search. Shortcuts are registered for this session only and can be unavailable if another app owns them. Escape closes a focused panel. Closing the panel window with Alt+F4 exits the program.

- Click an icon to launch its app. The magnifier searches the built-in actions, open windows and local Start menu shortcuts. Type a substring, navigate with the arrows or Page Up / Page Down, then press Enter. Search text is never passed to a shell. **Go → All apps** opens the Windows apps folder.
- **Window** lists visible top-level apps. Select the title to focus a window. The three marks request minimize, maximize or restore, and close. Close sends the app a normal close request, so it can prompt about unsaved work. Windows can refuse focus or commands, especially across integrity levels.
- Use the sliders icon beside the clock for **Control Center**. The speaker slider changes the default multimedia endpoint. Click the Sound or Unmute label to toggle mute. Media keys address the current Windows media session. The network tile shows the active Wi-Fi profile when available. Wi-Fi, Bluetooth, Focus, display and keyboard controls open Windows Settings. Glass tint adjusts the shell, not monitor brightness.
- **Edit Controls** toggles the shortcut row, player or date, and audio slider. Settings also covers appearance, reduced transparency, reduced motion, dock size, magnification and built-in launcher visibility. Search stays pinned. The browser tile opens Edge. Mail, Calendar and other optional apps need their Windows protocol handlers or executables installed.
- **Settings → Wallpapers** offers three locally generated pictures. Selecting a swatch only changes the selection. **Apply wallpaper** opts into a temporary primary-display picture. The app requires a readable static previous image and declines slideshow or blank backgrounds. It leaves fit and positioning alone. **Restore previous picture** or normal exit attempts to restore the original only while the current path still matches the picture the app set.

The program registers a Windows appbar while running. Normal exit unregisters it, releases hotkeys and closes all surfaces. It never edits Explorer, replaces system controls, injects a DLL, captures desktop pixels, installs a service, asks for elevation or configures startup. A user-requested app launch, window action, sound change, or change made inside Windows Settings persists independently of the shell.

Runtime files live under `%LOCALAPPDATA%\LiquidDroidDesktop`. They include `preferences.txt`, generated pictures and, while a temporary wallpaper is in use, `previous-picture.txt` with the original file path. If the process is killed or the PC restarts before cleanup, reopen Wallpapers and use Restore. If the saved picture has moved, use **Windows Settings → Personalization → Background**. After quitting and restoring the picture, remove that local folder to reset the app. There is no installer.

## Preview on macOS

```sh
cd windows
cargo run --locked --release --features preview -- --preview
cargo run --locked --release --features preview -- --smoke-preview
cargo run --locked --release -- --snapshot target/center.png center
cargo run --locked --release -- --snapshot target/dark.png dark
cargo run --locked --release -- --snapshot target/tidal.png center tidal
```

The optional minifb window uses the same Rust layout, renderer, spring tracks and hit regions with simulated system data. Drag the sliders, open Settings, or press F2 to search. Escape closes the panel and then the preview. The smoke option opens the window, cycles through panels and exits. It makes no system changes. Snapshot mode uses the same fixture without a window. Snapshots render at 2×. Supported views include `center`, `dark`, `desktop`, `search`, `windows`, `settings`, `wallpaper`, `dock` and `edit`. Rendering uses the machine's Segoe UI on Windows, Arial on macOS or DejaVu Sans for Linux raster tests. The preview reads the existing gallery photo from `../library/glass/assets/lagoon.jpg` if present. For this portrait reference it frames the horizon near the upper third. When it is absent the preview falls back to Tidal. An optional final argument accepts `tidal`, `saffron`, `iris` or a local JPEG/PNG path. No font, Apple symbol or third-party wallpaper is bundled in the binary. The raster tests require a supported system font pair.

## Implementation and compatibility

| Component | Responsibility |
| --- | --- |
| `src/model.rs` | Typed actions, bounded preferences, search, layout and Rune spring retargeting. Rendering and input share one set of rectangles. |
| `src/ui.rs`, `paint.rs`, `icons.rs`, `wallpaper.rs` | Original vector icons, text, glass and procedural imagery. tiny-skia produces premultiplied RGBA. The dock and each Control Center group have independent lens shapes. The Windows host reads a static primary wallpaper in Fill mode. Only the picture is sampled. Open app contents behind the shell show through the alpha channel without live blur or refraction. |
| `src/optics.rs` | CPU adaptation of [LiquidDroid’s shader](../library/glass/src/lens.wgsl). A circular sag curve offsets the sample along the rounded edge normal. Narrow and wide scattering fields supply clear and regular glass. The shader’s luminance and saturation terms and directional highlights are adapted for a premultiplied desktop layer. |
| `src/native/surfaces.rs` | Three small layered HWNDs, DPI-aware positioning, appbar registration, reusable top-down DIBs and BGRA presentation via UpdateLayeredWindow. No fullscreen invisible input surface. |
| `src/native/mod.rs`, `system.rs`, `background.rs` | Win32 message pump, hotkeys, ShellExecute, window identity checks, Core Audio, WinRT transport and network APIs, and guarded wallpaper restoration. Workers scan shortcuts, query media and generate wallpapers off the UI thread. |
| `src/preview.rs` | Isolated sample data, interactive preview, PNG export and CPU drawing benchmark. |

The Windows host decodes local drive-letter JPEG and PNG backgrounds up to 48 MiB, 12,288 pixels per side and a 160 MiB decoder allocation limit. It prepares the lens field on a worker at up to 2048 × 1600. Other wallpaper layouts, unavailable images and slideshows use an alpha-only fallback. Nothing captures other applications. The preview reads a known image so its result can differ from a Windows desktop.

The default build directly uses [Rune's SpringTrack](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune-motion/src/spring.rs) from revision `0d3b016b85bc78ebecd6634d0bed019a9b364b83`, the revision used by LiquidDroid. Retargeting preserves hover velocity. Rune's [full Windows material integration](https://github.com/anomalyco/rune/blob/0d3b016b85bc78ebecd6634d0bed019a9b364b83/crates/rune/Cargo.toml#L193-L198) is opt-in for transparent DirectComposition hosts. This implementation owns its Win32 windows and uses the motion crate directly. It does not claim DirectComposition HostBackdrop, GPU refraction or a port of Android Compose.

[Blood](https://github.com/anomalyco/blood) 0.0.25 has [experimental x64 Windows support](https://github.com/anomalyco/blood/blob/v0.0.25/docs/windows-bootstrap.md). The optional `--features blood` build compiles `blood/motion` to a shared library on Windows. One C ABI call computes the continuous magnification response for the entire visible dock during pointer updates. Rust validates the interface at build time and uses an equivalent native calculation if the DLL is unavailable. Keep `liquid_motion.dll` next to the executable. On ARM64 macOS the benchmark uses a static library. Run `--bench-motion results.txt` for paired CPU timings and a parity check. These numbers exclude painting and display presentation.

```sh
# Put blood on PATH or set BLOOD to its executable path.
blood --version
cargo test --locked --features blood,preview
cargo run --locked --release --features blood,preview -- --preview
```

## Research and design choices

- [Smooth](https://github.com/fursonek/smooth) demonstrates a native Rust shell with motion, compositor-backed islands and a reversible trial mode. [WindowsEx](https://github.com/GrenAnHao/WindowsEx) and [NanoDock](https://github.com/DimoADE/NanoDock) illustrate Windows 11 Liquid Glass shells with Rune and DirectComposition. These are design references. No source, DLL, icons or binary assets from those projects are included.
- Apple's [macOS Tahoe overview](https://www.apple.com/newsroom/2025/06/macos-tahoe-26-makes-the-mac-more-capable-productive-and-intelligent-than-ever/), [Materials guidance](https://developer.apple.com/design/human-interface-guidelines/materials) and [Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) informed the hierarchy and legibility controls. The built-in Control Center customization walkthrough on macOS 26.7.1 shows three separate half-width capsules beside a large media region, compact controls, full-width sliders and an editing action. The implementation adapts these groups to Windows capabilities.
- Microsoft documents the [appbar handshake](https://learn.microsoft.com/en-us/windows/win32/shell/application-desktop-toolbars), [layered windows](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-updatelayeredwindow) and [system backdrop types](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwm_systembackdrop_type). Native actions follow [window enumeration](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-enumwindows), [foreground restrictions](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setforegroundwindow), [ShellExecuteW](https://learn.microsoft.com/en-us/windows/win32/api/shellapi/nf-shellapi-shellexecutew), [Settings URIs](https://learn.microsoft.com/en-us/windows/apps/develop/launch/launch-settings), [endpoint volume](https://learn.microsoft.com/en-us/windows/win32/api/endpointvolume/nn-endpointvolume-iaudioendpointvolume), [media sessions](https://learn.microsoft.com/en-us/uwp/api/windows.media.control.globalsystemmediatransportcontrolssessionmanager), [network profiles](https://learn.microsoft.com/en-us/uwp/api/windows.networking.connectivity.networkinformation) and [desktop pictures](https://learn.microsoft.com/en-us/windows/win32/api/shobjidl_core/nf-shobjidl_core-idesktopwallpaper-setwallpaper).

## Verification and performance

```sh
cargo fmt --check
cargo test --locked
cargo check --locked --target x86_64-pc-windows-msvc
cargo run --locked --release -- --bench target/draw-times.txt
```

The target check requires the Windows Rust standard library. It checks types and APIs without linking or running a Windows executable. The benchmark times CPU frame construction using a 1440 × 900 fixture at 1× scale. It warms each surface for 30 frames, sweeps the pointer at simulated 60 Hz and reports the median and 95th percentile of the next 300 draws. This includes layout, rasterization and cache lookup. It excludes the initial wallpaper decode and blur, OS presentation, input latency, DWM composition, and display scanout. Run three release trials on a quiet machine with the same power plan. Keep the CPU, DPI, refresh rate and OS build with the measurements.

On a Windows 11 test machine, record a baseline with Explorer alone. Repeat with the shell idle, then sweep the dock for 30 seconds, open and edit Control Center, resize the dock and search the Start menu. Use Windows Performance Recorder and Analyzer to inspect CPU, DWM frame intervals, missed refreshes, private bytes and GDI handle counts. Compare p50 and p95 against the actual panel interval. Check 100%, 150% and 200% scaling, fullscreen entry and exit, a disconnected audio device, a missing protocol handler, a wallpaper changed externally, and hotkey conflicts. After quitting, verify taskbar visibility, the original work area, wallpaper and hotkey availability.

Only the primary display is targeted. The dock can cover app content until hidden. Window lists refresh on open. Search covers shortcuts and windows, without crawling documents or indexing every packaged application. Text uses basic glyph rasterization with limited script support. Full UI Automation semantics, Windows hardware testing, native presented-frame results and visual parity with macOS remain unverified.

### Local observations

On Apple M5 / macOS 26.7.1, Rust 1.99.1, the release preview opened and cycled panels via `--smoke-preview`. The default and Blood-enabled suites each passed 13 tests covering the optics, raster output, cache invalidation, preferences, motion and interaction model. The x64 MSVC target passed `cargo check` and a Blood-enabled all-targets Clippy run on the Mac. The Windows binary has not been linked or run on Windows.

Three release CPU-draw trials on that shared Mac produced these ranges. Other builds were active, so these timings are indicative only.

| Surface | Median range | p95 range |
| --- | ---: | ---: |
| Animated dock | 0.96–1.26 ms | 3.04–12.39 ms |
| Control Center | 1.19–1.28 ms | 3.44–6.25 ms |

Glass plates and launcher images use separate caches with 12 MiB and 6 MiB budgets respectively. A single oversized image can exceed a budget. The Windows host requests a 16 ms timer only during dock motion. Its one-second idle timer refreshes status and processes worker replies. A requested timer interval is not a measured frame rate.
