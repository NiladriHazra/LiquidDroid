//! Only the documented DWMWA_SYSTEMBACKDROP_TYPE is changed. No client
//! painting, subclassing, frame extension or window messages in other apps.
use crate::session::{Change, Restore, Target};
use std::{
    io::{BufRead, Write},
    process::{Child, Command, Stdio},
    time::Duration,
};
use windows::{
    Win32::{Foundation::*, Graphics::Dwm::*, System::Threading::*, UI::WindowsAndMessaging::*},
    core::{BOOL, HSTRING, PCWSTR, w},
};

const OWNER: PCWSTR = w!("LiquidDroid.WindowMaterial.Owner.v1");

// SetPropW overwrites an existing property. Serialize the check and install
// across independent instances, then let the window marker own the session.
struct Claim(HANDLE);
impl Claim {
    fn take(t: Target) -> Result<Self, String> {
        let name = HSTRING::from(format!("Local\\LiquidDroid.Glass.Claim.{}", t.hwnd));
        unsafe {
            let mutex = CreateMutexW(None, false, &name).map_err(|e| e.to_string())?;
            match WaitForSingleObject(mutex, 0) {
                WAIT_OBJECT_0 | WAIT_ABANDONED => Ok(Self(mutex)),
                _ => {
                    let _ = CloseHandle(mutex);
                    Err("Another request is in progress. Try again.".into())
                }
            }
        }
    }
}
impl Drop for Claim {
    fn drop(&mut self) {
        unsafe {
            let _ = ReleaseMutex(self.0);
            let _ = CloseHandle(self.0);
        }
    }
}

#[test]
fn simultaneous_claims_cannot_both_install_a_marker() {
    // Exercise the real named kernel object without touching an actual HWND.
    let target = Target {
        hwnd: (std::process::id() as usize) << 32,
        pid: std::process::id(),
        thread: 1,
    };
    let first = Claim::take(target).unwrap();
    let second = std::thread::spawn(move || Claim::take(target).is_ok());
    assert!(!second.join().unwrap());
    drop(first);
    assert!(Claim::take(target).is_ok());
}

impl Target {
    pub fn handle(self) -> HWND {
        HWND(self.hwnd as _)
    }
    pub fn identify(hwnd: HWND) -> Option<Self> {
        let mut pid = 0;
        let thread = unsafe { GetWindowThreadProcessId(hwnd, Some(&mut pid)) };
        (thread != 0 && pid != 0).then_some(Self {
            hwnd: hwnd.0 as usize,
            pid,
            thread,
        })
    }
    pub(super) fn owner(self) -> usize {
        unsafe { GetPropW(self.handle(), OWNER).0 as usize }
    }
    pub fn eligible(self) -> Result<(), String> {
        let h = self.handle();
        unsafe {
            if Self::identify(h) != Some(self) || !IsWindowVisible(h).as_bool() {
                return Err("The window is closed or hidden.".into());
            }
            if h == GetShellWindow() || h == GetDesktopWindow() || GetWindow(h, GW_OWNER).is_ok() {
                return Err("Only independent application windows are supported.".into());
            }
            if GetWindowLongPtrW(h, GWL_STYLE) as u32 & WS_CAPTION.0 != WS_CAPTION.0 {
                return Err("The window has no standard caption.".into());
            }
            if GetWindowLongPtrW(h, GWL_EXSTYLE) as u32
                & (WS_EX_TOOLWINDOW.0 | WS_EX_NOACTIVATE.0 | WS_EX_LAYERED.0)
                != 0
            {
                return Err("Tool and layered windows are unsupported.".into());
            }
            let mut class = [0u16; 256];
            let n = GetClassNameW(h, &mut class);
            if n <= 0
                || matches!(
                    String::from_utf16_lossy(&class[..n as usize]).as_str(),
                    "Shell_TrayWnd"
                        | "Shell_SecondaryTrayWnd"
                        | "Progman"
                        | "WorkerW"
                        | "Windows.UI.Core.CoreWindow"
                        | "ApplicationFrameWindow"
                        | "TaskManagerWindow"
                )
            {
                return Err("Unsupported window class.".into());
            }
            let mut cloaked = 0u32;
            DwmGetWindowAttribute(h, DWMWA_CLOAKED, (&raw mut cloaked).cast(), 4)
                .map_err(|e| format!("Cannot check DWM visibility ({:?}).", e.code()))?;
            if cloaked != 0 {
                return Err(format!("Windows cloaked this window ({cloaked})."));
            }
            Ok(())
        }
    }
    pub fn read(self) -> Result<i32, String> {
        if Self::identify(self.handle()) != Some(self) {
            return Err("This window has closed. Refresh the list.".into());
        }
        let mut value = DWM_SYSTEMBACKDROP_TYPE(-1);
        unsafe {
            DwmGetWindowAttribute(
                self.handle(),
                DWMWA_SYSTEMBACKDROP_TYPE,
                (&raw mut value).cast(),
                size_of_val(&value) as u32,
            )
        }
        .map_err(|e| {
            format!(
                "Cannot read this backdrop ({:?}). Requires Windows 11 build 22621 or newer.",
                e.code()
            )
        })?;
        (0..=4)
            .contains(&value.0)
            .then_some(value.0)
            .ok_or_else(|| "Unknown material. No changes made.".into())
    }
}

pub fn title(hwnd: HWND) -> String {
    let mut buf = [0u16; 384];
    let n = unsafe { GetWindowTextW(hwnd, &mut buf) };
    String::from_utf16_lossy(&buf[..n as usize])
}
pub fn windows() -> Vec<(Target, String)> {
    unsafe extern "system" fn collect(hwnd: HWND, l: LPARAM) -> BOOL {
        if let Some(t) = Target::identify(hwnd)
            && t.pid != std::process::id()
            && t.eligible().is_ok()
            && t.read().is_ok()
        {
            let name = title(hwnd);
            if !name.trim().is_empty() {
                // EnumWindows is synchronous and the vector outlives this callback.
                unsafe { (*(l.0 as *mut Vec<(Target, String)>)).push((t, name)) };
            }
        }
        true.into()
    }
    let mut out = vec![];
    unsafe {
        let _ = EnumWindows(Some(collect), LPARAM((&raw mut out) as isize));
    }
    out
}

impl Change {
    fn owns(self) -> bool {
        self.valid()
            && Target::identify(self.target.handle()) == Some(self.target)
            && self.target.owner() == self.owner
    }
    fn write(self, value: i32) -> Result<(), String> {
        if !self.owns() {
            return Err("Window identity changed.".into());
        }
        let material = DWM_SYSTEMBACKDROP_TYPE(value);
        unsafe {
            DwmSetWindowAttribute(
                self.target.handle(),
                DWMWA_SYSTEMBACKDROP_TYPE,
                (&raw const material).cast(),
                size_of_val(&material) as u32,
            )
        }
        .map_err(|e| format!("Windows refused this backdrop ({:?}).", e.code()))?;
        if self.target.read()? != value {
            return Err("The app or Windows did not retain this material.".into());
        }
        Ok(())
    }
    fn release(self) -> Result<(), String> {
        if self.owns() {
            unsafe { RemovePropW(self.target.handle(), OWNER) }
                .map_err(|e| format!("Cannot release window marker ({:?}).", e.code()))?;
        }
        Ok(())
    }
    fn undo(self) -> Result<Restore, String> {
        if !self.owns() {
            return Ok(Restore::Gone);
        }
        let current = self.target.read()?;
        let action = self.restore(
            Target::identify(self.target.handle()),
            self.target.owner(),
            current,
        );
        if let Restore::Write(value) = action {
            self.write(value)?;
        }
        self.release()?;
        Ok(action)
    }
}

// A short-lived helper waits on a private anonymous pipe. It has no target
// selection or apply path. An ordinary close removes the marker before EOF.
// If the UI process dies, EOF wakes the helper to restore the exact old value.
pub fn guard() -> Result<(), String> {
    let mut input = std::io::stdin().lock();
    let mut line = String::new();
    input.read_line(&mut line).map_err(|e| e.to_string())?;
    let change = Change::parse(&line).ok_or("Invalid recovery state")?;
    line.clear();
    if input.read_line(&mut line).is_err() || line.is_empty() {
        for _ in 0..3 {
            if change.undo().is_ok() {
                return Ok(());
            }
            std::thread::sleep(Duration::from_millis(80));
        }
        change.release()?;
        return Err("Could not restore the previous material".into());
    }
    Ok(())
}

fn start_guard(change: Change) -> std::io::Result<Child> {
    let mut child = Command::new(std::env::current_exe()?)
        .arg("--restore-guard")
        .stdin(Stdio::piped())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()?;
    writeln!(child.stdin.as_mut().unwrap(), "{}", change.encode())?;
    Ok(child)
}

pub struct Session {
    pub change: Change,
    helper: Option<Child>,
}
impl Session {
    pub fn begin(target: Target, desired: i32) -> Result<Self, String> {
        Self::begin_checked(target, desired, None)
    }
    // A switch is an explicit restore followed by a new guarded request.
    // A changed baseline must never be silently overwritten in between.
    pub fn begin_checked(
        target: Target,
        desired: i32,
        expected: Option<i32>,
    ) -> Result<Self, String> {
        target.eligible()?;
        let claim = Claim::take(target)?;
        let original = target.read()?;
        if expected.is_some_and(|v| v != original) {
            return Err(
                "The app changed its backdrop. Review the current material and try again.".into(),
            );
        }
        if desired == original {
            return Err("Windows already reports this material. No change needed.".into());
        }
        let change = Change {
            target,
            original,
            applied: desired,
            owner: crate::session::next_owner(),
        };
        if !change.valid() || target.owner() != 0 {
            return Err("Another session owns this window or material.".into());
        }
        // The property is scoped to this particular window lifetime. A new
        // window reusing the HWND has no marker, even in the same process.
        unsafe { SetPropW(target.handle(), OWNER, Some(HANDLE(change.owner as _))) }
            .map_err(|e| format!("Windows denied access to this window ({:?}).", e.code()))?;
        drop(claim);
        let helper = start_guard(change).map_err(|e| {
            let _ = change.release();
            format!("Cannot start recovery helper. {e}")
        })?;
        let session = Self {
            change,
            helper: Some(helper),
        };
        if target.read()? != original || !change.owns() {
            change.release()?;
            return Err("This window changed. Refresh and select it again.".into());
        }
        change.write(desired)?;
        Ok(session)
    }
    pub fn still_applied(&self) -> Result<bool, String> {
        Ok(self.change.owns() && self.change.target.read()? == self.change.applied)
    }
    pub fn restore(&mut self) -> Result<Restore, String> {
        let result = self.change.undo()?;
        if let Some(mut helper) = self.helper.take()
            && let Some(mut pipe) = helper.stdin.take()
        {
            // A complete second line disarms the helper. Unexpected EOF
            // without this line is the independent recovery path.
            let _ = pipe.write_all(b"released\n");
        }
        Ok(result)
    }
    pub fn simulate_disconnect(mut self) -> Result<(), String> {
        let mut helper = self.helper.take().ok_or("Missing helper")?;
        drop(helper.stdin.take());
        if helper.wait().map_err(|e| e.to_string())?.success() {
            Ok(())
        } else {
            Err("Recovery helper failed".into())
        }
    }
}
impl Drop for Session {
    fn drop(&mut self) {
        if self.helper.is_some() {
            let _ = self.restore();
        }
    }
}
