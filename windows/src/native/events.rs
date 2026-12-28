//! Subscribe to window geometry and foreground changes without loading code
//! in another process. No window image or accessibility text is requested.
use super::system::identity;
use crate::model::{Area, area};
use std::cell::Cell;
use windows::{
    Win32::{
        Foundation::*,
        Graphics::Dwm::*,
        System::Power::*,
        UI::{Accessibility::*, WindowsAndMessaging::*},
    },
    core::BOOL,
};

pub const SCENE: u32 = WM_APP + 11;
thread_local! {
    static FORWARD:Cell<HWND>=Cell::new(HWND::default());
    static QUEUED:Cell<bool>=const{Cell::new(false)};
}
pub fn ack() {
    QUEUED.set(false);
}
unsafe extern "system" fn changed(
    _: HWINEVENTHOOK,
    event: u32,
    hwnd: HWND,
    object: i32,
    child: i32,
    _: u32,
    _: u32,
) {
    if object != OBJID_WINDOW.0 || child != 0 || hwnd.is_invalid() {
        return;
    }
    let to = FORWARD.get();
    if to.is_invalid() || QUEUED.get() {
        return;
    }
    unsafe {
        // Only top-level windows can change the area behind our surfaces.
        if (event == EVENT_OBJECT_LOCATIONCHANGE && !IsWindowVisible(hwnd).as_bool())
            || (event != EVENT_OBJECT_DESTROY
                && GetWindowLongPtrW(hwnd, GWL_STYLE) as u32 & WS_CHILD.0 != 0)
        {
            return;
        }
        if PostMessageW(Some(to), SCENE, WPARAM(0), LPARAM(0)).is_ok() {
            QUEUED.set(true);
        }
    }
}

pub struct Watch(Vec<HWINEVENTHOOK>);
impl Watch {
    pub fn new(window: HWND) -> Self {
        FORWARD.set(window);
        let mut hooks = Vec::new();
        // OUTOFCONTEXT delivers callbacks on this message-pumping thread.
        for (first, last) in [
            (EVENT_SYSTEM_FOREGROUND, EVENT_SYSTEM_FOREGROUND),
            (EVENT_SYSTEM_MINIMIZESTART, EVENT_SYSTEM_MINIMIZEEND),
            (EVENT_OBJECT_LOCATIONCHANGE, EVENT_OBJECT_LOCATIONCHANGE),
            (EVENT_OBJECT_DESTROY, EVENT_OBJECT_HIDE),
            (EVENT_OBJECT_CLOAKED, EVENT_OBJECT_UNCLOAKED),
        ] {
            let h = unsafe {
                SetWinEventHook(
                    first,
                    last,
                    None,
                    Some(changed),
                    0,
                    0,
                    WINEVENT_OUTOFCONTEXT | WINEVENT_SKIPOWNPROCESS,
                )
            };
            if !h.is_invalid() {
                hooks.push(h);
            }
        }
        Self(hooks)
    }
    pub fn complete(&self) -> bool {
        self.0.len() == 5
    }
}
impl Drop for Watch {
    fn drop(&mut self) {
        FORWARD.set(HWND::default());
        ack();
        for h in self.0.drain(..) {
            unsafe {
                let _ = UnhookWinEvent(h);
            }
        }
    }
}

pub fn available() -> bool {
    let mut power = SYSTEM_POWER_STATUS::default();
    unsafe {
        if GetSystemMetrics(SM_REMOTESESSION) != 0
            || (GetSystemPowerStatus(&mut power).is_ok() && power.SystemStatusFlag != 0)
        {
            return false;
        }
    }
    true
}
struct Scene {
    screen: RECT,
    origin: POINT,
    scale: f32,
    areas: Vec<Area>,
}
unsafe extern "system" fn visit(hwnd: HWND, param: LPARAM) -> BOOL {
    // EnumWindows is synchronous. Only a pointer to this stack frame is passed.
    unsafe {
        let scene = &mut *(param.0 as *mut Scene);
        if !IsWindowVisible(hwnd).as_bool()
            || IsIconic(hwnd).as_bool()
            || hwnd == GetShellWindow()
            || identity(hwnd) == std::process::id()
        {
            return true.into();
        }
        let ex = GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32;
        if ex & WS_EX_TRANSPARENT.0 != 0 {
            return true.into();
        }
        let mut cloaked = 0u32;
        let _ = DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, (&raw mut cloaked).cast(), 4);
        if cloaked != 0 {
            return true.into();
        }
        let mut bounds = RECT::default();
        if DwmGetWindowAttribute(
            hwnd,
            DWMWA_EXTENDED_FRAME_BOUNDS,
            (&raw mut bounds).cast(),
            std::mem::size_of::<RECT>() as u32,
        )
        .is_err()
            && GetWindowRect(hwnd, &mut bounds).is_err()
        {
            return true.into();
        }
        let mut names = [0; 96];
        let n = GetClassNameW(hwnd, &mut names);
        if matches!(
            String::from_utf16_lossy(&names[..n as usize]).as_str(),
            "WorkerW"
                | "Progman"
                | "Shell_TrayWnd"
                | "Shell_SecondaryTrayWnd"
                | "MultitaskingViewFrame"
                | "SHELLDLL_DefView"
        ) {
            return true.into();
        }
        let left = bounds.left.max(scene.screen.left);
        let top = bounds.top.max(scene.screen.top);
        let right = bounds.right.min(scene.screen.right);
        let bottom = bounds.bottom.min(scene.screen.bottom);
        if left < right && top < bottom {
            let rect = area(
                (left - scene.origin.x) as f32 / scene.scale,
                (top - scene.origin.y) as f32 / scene.scale,
                (right - left) as f32 / scene.scale,
                (bottom - top) as f32 / scene.scale,
            );
            if !scene.areas.iter().any(|outer| {
                outer.x <= rect.x
                    && outer.y <= rect.y
                    && outer.x + outer.w >= rect.x + rect.w
                    && outer.y + outer.h >= rect.y + rect.h
            }) {
                scene.areas.push(rect);
            }
        }
    }
    true.into()
}
pub fn coverage(screen: RECT, origin: POINT, scale: f32) -> Vec<Area> {
    let mut scene = Scene {
        screen,
        origin,
        scale,
        areas: vec![],
    };
    unsafe {
        let _ = EnumWindows(Some(visit), LPARAM((&raw mut scene) as isize));
    }
    scene.areas
}
