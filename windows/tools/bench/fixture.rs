//! The fixture owns all test windows. A private pipe accepts only a fixed set
//! of commands. No handle, target process, material or title comes from a user.
use crate::{
    backdrop::Session,
    session::{Restore, Target},
};
use std::{
    io::{Read, Write},
    process::{Child, Command, Stdio},
};
use windows::{
    Win32::{
        Foundation::*, Graphics::Dwm::*, System::Threading::GetCurrentThreadId,
        UI::WindowsAndMessaging::*,
    },
    core::w,
};

const COMMAND: u32 = WM_APP + 1;
pub const EXIT: u8 = 0;
pub const CLAIM: u8 = 1;
pub const RELEASE: u8 = 2;
pub const OWNER_MICA: u8 = 3;
pub const OWNER_AUTO: u8 = 4;
pub const REPLACE: u8 = 5;

fn window(style: WINDOW_STYLE, ext: WINDOW_EX_STYLE, visible: bool) -> Result<Target, String> {
    // Only system controls belonging to this process. Never take focus.
    unsafe {
        let h = CreateWindowExW(
            ext,
            w!("STATIC"),
            w!("LiquidDroid disposable DWM probe"),
            style,
            56,
            56,
            360,
            180,
            None,
            None,
            None,
            None,
        )
        .map_err(|e| e.to_string())?;
        if visible {
            let _ = ShowWindow(h, SW_SHOWNOACTIVATE);
        }
        Target::identify(h).ok_or_else(|| "No test HWND".into())
    }
}

fn reply(value: usize) -> Result<(), String> {
    let mut out = std::io::stdout().lock();
    out.write_all(&value.to_le_bytes())
        .and_then(|_| out.flush())
        .map_err(|e| e.to_string())
}

pub fn run() -> Result<(), String> {
    let frame = || window(WS_OVERLAPPEDWINDOW, WINDOW_EX_STYLE(0), true);
    let mut target = frame()?;
    let hidden = window(WS_OVERLAPPEDWINDOW, WINDOW_EX_STYLE(0), false)?;
    let tool = window(WS_OVERLAPPEDWINDOW, WS_EX_TOOLWINDOW, true)?;
    let borderless = window(WS_POPUP, WINDOW_EX_STYLE(0), true)?;
    let thread = unsafe { GetCurrentThreadId() };
    if unsafe { SetTimer(None, 0, 120_000, None) } == 0 {
        return Err("No test timeout".into());
    }
    // Keep the HWND owner pumping while the controller times cross-process calls.
    std::thread::spawn(move || {
        let mut input = std::io::stdin().lock();
        loop {
            let mut code = [EXIT];
            if input.read_exact(&mut code).is_err() {
                code = [EXIT];
            }
            let sent =
                unsafe { PostThreadMessageW(thread, COMMAND, WPARAM(code[0] as usize), LPARAM(0)) };
            if code[0] == EXIT || sent.is_err() {
                break;
            }
        }
    });
    for t in [target, hidden, tool, borderless] {
        reply(t.hwnd)?;
    }
    let mut contender = None;
    loop {
        let mut msg = MSG::default();
        if unsafe { GetMessageW(&mut msg, None, 0, 0) }.0 <= 0 {
            return Err("Fixture stopped".into());
        }
        if msg.message == WM_TIMER && msg.hwnd.is_invalid() {
            return Err("Fixture timed out".into());
        }
        if msg.message != COMMAND || !msg.hwnd.is_invalid() {
            unsafe {
                DispatchMessageW(&msg);
            }
            continue;
        }
        match msg.wParam.0 as u8 {
            EXIT => break,
            CLAIM if contender.is_none() => {
                contender = Session::begin(target, DWMSBT_TABBEDWINDOW.0).ok();
                reply(usize::from(contender.is_some()))?;
            }
            RELEASE => {
                let mut s = contender.take().ok_or("No active fixture claim")?;
                if s.restore()? != Restore::Write(DWMSBT_AUTO.0) {
                    return Err("Fixture restore failed".into());
                }
                reply(target.read()? as usize)?;
            }
            OWNER_MICA | OWNER_AUTO => {
                let material = if msg.wParam.0 == OWNER_MICA as usize {
                    DWMSBT_MAINWINDOW
                } else {
                    DWMSBT_AUTO
                };
                // Simulate an application repainting its own frame with a different material.
                unsafe {
                    DwmSetWindowAttribute(
                        target.handle(),
                        DWMWA_SYSTEMBACKDROP_TYPE,
                        (&raw const material).cast(),
                        size_of_val(&material) as u32,
                    )
                }
                .map_err(|e| e.to_string())?;
                reply(target.read()? as usize)?;
            }
            REPLACE => {
                unsafe { DestroyWindow(target.handle()) }.map_err(|e| e.to_string())?;
                target = frame()?;
                reply(target.hwnd)?;
            }
            _ => return Err("Unexpected fixture command".into()),
        }
    }
    drop(contender);
    for t in [target, hidden, tool, borderless] {
        unsafe { DestroyWindow(t.handle()) }.map_err(|e| e.to_string())?;
    }
    Ok(())
}

pub struct Fixture(Child);
impl Fixture {
    pub fn start() -> Result<Self, String> {
        let exe = std::env::current_exe().map_err(|e| e.to_string())?;
        Command::new(exe)
            .arg("--fixture")
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .spawn()
            .map(Self)
            .map_err(|e| e.to_string())
    }
    pub fn send(&mut self, command: u8) -> Result<(), String> {
        self.0
            .stdin
            .as_mut()
            .unwrap()
            .write_all(&[command])
            .map_err(|e| e.to_string())
    }
    pub fn receive(&mut self) -> Result<usize, String> {
        let mut buf = [0u8; size_of::<usize>()];
        self.0
            .stdout
            .as_mut()
            .unwrap()
            .read_exact(&mut buf)
            .map_err(|e| format!("Fixture IPC failed: {e}"))?;
        Ok(usize::from_le_bytes(buf))
    }
    pub fn target(&mut self) -> Result<Target, String> {
        let t = Target::identify(HWND(self.receive()? as _))
            .filter(|t| t.pid == self.0.id())
            .ok_or("Missing or foreign test window")?;
        Ok(t)
    }
    pub fn stop(mut self) -> Result<(), String> {
        self.send(EXIT)?;
        if !self.0.wait().map_err(|e| e.to_string())?.success() {
            return Err("Fixture teardown failed".into());
        }
        Ok(())
    }
}
impl Drop for Fixture {
    fn drop(&mut self) {
        if !matches!(self.0.try_wait(), Ok(Some(_))) {
            // This is exclusively the child we spawned, never a discovered app.
            let _ = self.0.kill();
            let _ = self.0.wait();
        }
    }
}
