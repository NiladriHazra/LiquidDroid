# LiquidDroid for Windows

Extract the full unsigned x64 package on Windows 11 build 22621 or newer and open `liquiddroid-glass.exe` without elevation. The Apache-licensed window picker works alone. The optional [LiquidDroid Shell](shell/README.md) is a separate GPL-3.0-only executable based on [Smooth 0.7.2](https://github.com/fursonek/smooth/tree/ab01cff09f4b0603bb0640538bc5282001fb2d7b). In an extracted package see `Shell/README.md` and the accompanying `Shell/Source.zip`.

## Try the shell

1. Choose **Preview shell** to see the bar above the regular taskbar. Windows keeps its shortcuts. Click the app grid to search or launch an app, the center pill for Home or the network or volume area for Quick Settings. Right-click the bar for Settings.
2. **Replace taskbar** asks for confirmation. The session hides Explorer’s taskbar, reserves space according to your settings and can handle Start, Alt+Tab and volume keys. Win+B or the bar menu reveals the real taskbar for tray access. The same action returns to the floating bar. Explorer stays running. No login entry, patch, injection, service or installer is required.
3. **Preview shell** returns a running replacement session to preview. **Restore Windows** quits either shell session. Right-click the bar and choose **Quit**, or press **Ctrl+Alt+Q** during replacement. Closing the picker restores its own window request and leaves the separate shell running.
4. If the shell stops responding, use Ctrl+Shift+Esc to end the unresponsive shell process. Its guard attempts recovery. Reopen the picker and choose **Restore Windows** to retry. If Explorer itself has stopped responding, save work and sign out and back in. The utility never restarts Explorer.

In the shell, use **Settings → Appearance** for theme, background, tint and animation. **Wallpaper** with **Clear** off gives the regular LiquidDroid finish. **Live** uses Windows Composition where available. **Solid** turns transparency off. See [feature coverage and limitations](shell/README.md#smooth-072-coverage) for the differences from upstream.

## Window picker

| Surface | Support |
| --- | --- |
| Existing Windows 11 top-level application window with a standard frame | On build 22621 or newer you can request Acrylic, Mica or Mica Alt. The application and Windows decide which areas show the material. Selection is explicit and limited to one window. |
| File Explorer | Select a specific open folder window. DWM can supply its frame backdrop if Windows permits it. File lists, tabs and toolbars remain Explorer's own controls. |
| Start, taskbar, notification area and Windows Settings | Windows supplies their materials. Open the real Windows personalization pages from this utility to manage transparency, Start and the taskbar. There is no per-control retrofit. |
| LiquidDroid's own window | Native Win32 dialog and controls. The material preview belongs to this utility only. It cannot sample or change a different application's pixels. |

For the picker, a successful readback confirms the requested [DWM backdrop type](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwm_systembackdrop_type). A custom title bar or an opaque client can hide it completely. Windows can refuse an external handle or suppress effects for accessibility or power reasons. No capture, injection, Explorer modification, elevation or undocumented composition API is used.

### Compare Windows materials

1. Leave the shell closed if you only want an application backdrop.
2. Start with **This window** or choose an open, captioned application window. **Refresh** reloads the list. Titles stay in memory and are never sent to a service.
3. Choose **Acrylic**, **Mica** or **Mica Alt**. The dialog shows the backdrop Windows reported when you selected the window. Choose **Try for 15 s** for a timed comparison or **Apply** to keep the request until you restore or close. Windows can reject protected or unsupported windows. Do not elevate to work around a refusal.
4. During a trial, **Restore** ends it immediately and **Keep until close** cancels the countdown. Otherwise the dialog attempts restoration on its first timer tick after 15 seconds. A busy or suspended dialog may respond later.
5. **Restore**, **Close**, Escape and the normal close button attempt to restore the previous value. You can switch materials on the same window. Restore before selecting a different window. LiquidDroid leaves a different current material intact. It cannot detect a change away from and back to the value it applied.

**Compare the glass in LiquidDroid** by clicking the Lagoon sample or pressing Space while it has focus. Its Regular and Clear lenses use a local Rust renderer, a velocity-preserving Rune spring and an animated reflection. Hover or press the sample to see the light follow the pointer and the lens compress. The sample only changes its own pixels. They are separate from the three Windows backdrop choices. The Windows Imaging Component decodes the project's [Lagoon photograph](../library/glass/assets/lagoon.jpg) from the executable. No desktop capture is involved.

The personalization buttons open [Windows Settings](https://learn.microsoft.com/en-us/windows/apps/develop/launch/launch-settings). Windows owns any changes you make there. Turn off **Personalization → Colors → Transparency effects** to reverse an opt-in made on that page. LiquidDroid never writes global personalization settings.

### Window recovery

**Upgrading from the desktop preview** — Restore any temporary wallpaper with the previous utility before closing it. This version never reads its wallpaper receipt. If the earlier utility is gone, the first line of `%LOCALAPPDATA%\LiquidDroidDesktop\previous-picture.txt` may identify your original picture. Select that picture in **Windows Settings → Personalization → Background**.

The utility reads [DWMWA_SYSTEMBACKDROP_TYPE](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwmwindowattribute) before requesting a material and checks the value afterward. It skips layered windows, tool windows, windows without a caption, shell surfaces and cloaked windows. It does not extend frames or paint into another app. The documented DWM materials are Windows implementations. They cannot refract arbitrary application pixels like a shader inside an app.

A temporary [window property](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setpropw) identifies the specific window lifetime. Restoration checks the process, thread, HWND, property and current material. A helper process sleeps on an anonymous pipe and can restore the previous value if the main process disappears. It never monitors other windows or writes a startup entry. Recovery is best effort. If both processes are killed or the app blocks restoration, close and reopen the affected window. No persisted configuration is needed.

The dialog uses native window controls, system fonts, keyboard navigation and per-monitor DPI. While effects are enabled, the picker reads the Windows app theme and draws its own action surfaces and section headings. Windows retains the window list, tab order, radio group, shortcuts and focus. With effects disabled the picker uses system colors. Rune animates the highlight when the material selection changes and the sample when it is pressed. Both settle without an idle animation timer. Reduced motion skips animation. High contrast, disabled transparency and battery saver suppress the custom effect and block new requests. Changes in these preferences trigger an attempt to restore an active session.

## Build and verify

Use a Visual Studio developer PowerShell with the Windows SDK and x64 MSVC tools. The default build needs only Rust and the Windows toolchain.

```powershell
cd windows
cargo test --locked
cargo build --locked --release
.\target\release\liquiddroid-glass.exe
```

For the picker, the optional Blood 0.0.25 package computes ten light samples for the Apply button and interactive sample. Set `BLOOD` to the compiler path, use `cargo build --locked --release --features blood` and keep `liquid_motion.dll` beside the executable. Pass `--blood` to opt in. Without that flag the executable uses Rust and does not load the DLL. The optional compiler and runtime notices are in `blood/notices`. The Windows workflow verifies the archive checksum and includes dependency licenses in the CI package.

On an isolated Windows test host, `cargo run --locked --release -- --smoke-windows evidence.txt` opens a separate disposable instance and targets only its own test HWND. The probe verifies native control creation, cross-process DWM attribute readback for each offered material, competing requests, explicit restoration, timed restoration, recovery after pipe disconnect and teardown. To verify the countdown without waiting 15 seconds, the probe advances its own deadline and runs the timer handler on its disposable window. It never enumerates personal windows or changes global settings.

The separate `--bench-motion` benchmark requires a `--features blood` build and the matching DLL next to the executable. It measures the Rust and Blood numerical kernels only. Its 20 paired trials follow four warmups using 4,096 positions per sweep. These timings do not measure Windows presentation latency.

For interactive verification, check a standard Win32 frame and a File Explorer folder on Windows 11. Observe whether the title area actually changes, move the window across displays, switch contrast themes, close the selected app before restoring and verify that the next window remains untouched. A readback alone cannot verify the visible result or guarantee support in a specific application.


## Verify a complete package

Use the Visual Studio x64 developer shell with PowerShell 7.2 or later, Rust 1.99.1, Python 3.12 or newer, Git and the pinned Blood compiler. From a fresh checkout, set `BLOOD` to the absolute path to blood.exe. Run `./tools/check.ps1` from `windows`. To exercise failure handling without running the build, use `pwsh -NoProfile -File tools/test-check-exits.ps1`. The shell tests in `evidence/shell-tests.txt` include deterministic receipt and timeout cases. They do not hide Explorer. It assembles the separate shell in a fresh directory, builds both executables and stages `target/LiquidDroid-Windows-x64`. Check the hashes in `SHA256SUMS.txt` before use. The shell loads its adjacent verified-build DLL for the optical profile by default. Keep the package in a trusted directory.

The hosted Windows job also exercises preview startup and exit. Its evidence directory includes app-only [WM_PRINT](https://learn.microsoft.com/en-us/windows/win32/gdi/wm-print) dialog renders, shell fixtures, motion and numerical results. The separate Windows stress job runs repeated cross-process tests using throwaway windows. Neither job activates shell replacement on the runner. See the shell notes for the scope of these checks.

### Try the native controls

Use a normal, unelevated session. Start with **Preview shell**. Drag the Lagoon lens or press Space with the sample focused to change between Regular and Clear. The sample changes only this dialog. Resize a side or corner, double-click the title bar to maximize or restore, or use Windows Snap on a supported display. PerMonitorV2 manages the frame and fonts. After a display change the picker fits inside the destination work area. Windows owns the drag until you release the title bar. On short displays use the scrollbars, mouse wheel or Tab to reach offscreen commands. Shift plus the wheel scrolls horizontally if needed. **Background** opens Windows Settings without modifying a preference. The shell's own [window menu](shell/README.md#window-commands-and-desktop-boundaries) works in preview.

For a repeatable CPU check in this directory, run `cargo test --locked --release trace_lens -- --ignored --nocapture`. It discards 20 samples, then records 240 state updates and software paints per size. The Windows verification job also prints the isolated picker in both palettes, during drag, after resize and with effects disabled. The palette fixtures change only the test dialog’s local drawing state. The short and narrow fixtures use native scrollbar messages and move focus among real controls on that same dialog. The PNGs include only the client. The `short-close`, `short-hover` and `short-press` frames show keyboard focus and pointer feedback without activating Close. `dialog-scroll.csv` and `dialog-scroll-release.csv` record 30 alternating scrolls in debug and release builds after six warmups. The first column of times covers dispatch and layout. The next covers synchronous repaint of invalidated regions. The samples exclude physical input and presentation. Verify a monitor crossing separately on a mixed-DPI Windows 11 system. Its control and shell proofs use only test-owned surfaces. Existing DWM recovery checks run both with and without Blood. For comparisons use the same host, power state, Rust version, dimensions and gesture trace.
