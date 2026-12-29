# Windows backdrop stress

This harness exercises the production [session](../../src/session.rs), [DWM implementation and recovery helper](../../src/native/backdrop.rs) directly. It builds as a separate test executable. The Windows utility, control renderer, Rune and optional Blood light kernel are outside this measurement.

## Run

Use a disposable Windows 11 x64 desktop with DWM backdrop support (build 22621 or later), the x64 MSVC toolchain and the repository’s Rust version. The scoped GitHub Actions workflow uses a hosted Windows Server 2025 x64 runner. From this directory in PowerShell, run

```powershell
cargo test --locked --release
cargo run --locked --release -- --stress
```

The fixture starts in a second process, creates ordinary Win32 windows and tears them down after the test. The controller takes no external window arguments. It verifies each HWND belongs to this child before using it. The fixture window owner continues pumping messages during the test. It times out after two minutes. No personal windows are enumerated, no desktop content is recorded and no user preferences are changed.

## What a passing run proves

- The host applies Acrylic, Mica and Mica Alt to a captioned window and restores Auto. Each cycle checks DWM readback and the per-session window marker before Apply, after Apply and after Restore.
- A hidden frame, a tool window and a borderless window are refused before the first round and after each round. The check also compares their material readbacks when available.
- Twelve competing requests race the window owner against the controller. The winner keeps the marker until both calls return. Exactly one request must succeed. The scheduler can favor either process.
- If the window owner changes the material to Mica, Restore leaves it intact. A later disconnect exercises the real helper and restores that non-default material.
- Destroying the selected window retires its session. The replacement in the same process must be usable and unmodified. Numeric HWND reuse depends on Windows and is not guaranteed. Portable tests cover a missing or replaced ownership marker.

## Read the measurements

The run saves `evidence/cycles.csv` and `evidence/summary.md`. It discards three warmup rounds, then runs 40 rounds of three materials, rotating their order. Each material gets 40 independent Apply/Restore observations. The CSV records monotonic elapsed nanoseconds. The summary gives nearest-rank p50, p95 and maximum in microseconds. Apply includes creating a recovery process. Restore includes disarming the helper without waiting for the helper to exit. The independent before/after checks and race tests are outside the timed intervals.

The controller’s process handle count is sampled after warmup and after each measured round. This can flag growth, but cannot establish that all kernel, graphics or child-process resources are leak-free. Compare runs on the same runner class and retain the raw distribution. Scheduling, security scanners and process startup can dominate tails.

A successful [DWM attribute](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwmwindowattribute) readback does not establish visible glass, frame time, input latency or support in a particular app. Opaque content can cover the material. The harness bypasses the picker and its accessibility checks. Test keyboard interaction, the visible result, multi-DPI movement and system settings on a Windows 11 display separately.
