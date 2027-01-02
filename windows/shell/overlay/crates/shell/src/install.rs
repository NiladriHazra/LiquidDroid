// LiquidDroid Shell, GPL-3.0-only. Portable build. No installer or login registration.
use windows::{Win32::UI::WindowsAndMessaging::*, core::*};
pub fn failed(e: &Error) {
    unsafe {
        MessageBoxW(
            None,
            &HSTRING::from(e.message()),
            w!("LiquidDroid Shell"),
            MB_OK | MB_ICONERROR,
        );
    }
}
pub fn refresh() {}
pub fn autostart() -> bool {
    false
}
pub fn claude_ready() -> bool {
    false
}
