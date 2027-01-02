//! LiquidDroid additions, GPL-3.0-only, 2027-01-02.
//! User-initiated window commands. Standard frames only. No synthetic input,
//! remote code, synchronous cross-process messages or private shell APIs.
use super::*;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Command {
    Minimize,
    Maximize,
    Restore,
    Left,
    Right,
}

fn allowed(style: WINDOW_STYLE, iconic: bool, zoomed: bool, command: Command) -> bool {
    if !style.contains(WS_CAPTION | WS_SYSMENU) || style.contains(WS_CHILD) {
        return false;
    }
    match command {
        Command::Restore => iconic || zoomed,
        Command::Minimize => !iconic && style.contains(WS_MINIMIZEBOX),
        Command::Maximize => !zoomed && !iconic && style.contains(WS_MAXIMIZEBOX),
        Command::Left | Command::Right => !iconic && !zoomed && style.contains(WS_THICKFRAME),
    }
}
pub fn available(h: isize, owner: u32, command: Command) -> bool {
    let w = hwnd(h);
    unsafe {
        current(h, owner)
            && stays(h)
            && !shell_overlay(h)
            && allowed(
                WINDOW_STYLE(GetWindowLongW(w, GWL_STYLE) as u32),
                IsIconic(w).as_bool(),
                IsZoomed(w).as_bool(),
                command,
            )
    }
}

// Work area and frame margins are both physical pixels in a PerMonitorV2
// process. Split once, including at odd widths and negative monitor origins.
fn half(work: RECT, outer: RECT, seen: RECT, right: bool) -> Option<RECT> {
    if work.right - work.left < 2 || work.bottom <= work.top {
        return None;
    }
    let split = work.left + (work.right - work.left) / 2;
    let edge = |v: i32| v.clamp(0, 64);
    Some(RECT {
        left: (if right { split } else { work.left }) - edge(seen.left - outer.left),
        right: (if right { work.right } else { split }) + edge(outer.right - seen.right),
        top: work.top - edge(seen.top - outer.top),
        bottom: work.bottom + edge(outer.bottom - seen.bottom),
    })
}

pub fn request(h: isize, owner: u32, command: Command) -> bool {
    if !available(h, owner, command) {
        return false;
    }
    let w = hwnd(h);
    unsafe {
        let action = match command {
            Command::Minimize => SC_MINIMIZE,
            Command::Maximize => SC_MAXIMIZE,
            Command::Restore => SC_RESTORE,
            Command::Left | Command::Right => {
                let m = MonitorFromWindow(w, MONITOR_DEFAULTTONULL);
                let mut info = MONITORINFO {
                    cbSize: size_of::<MONITORINFO>() as u32,
                    ..Default::default()
                };
                let mut outer = RECT::default();
                if !GetMonitorInfoW(m, &mut info).as_bool() || GetWindowRect(w, &mut outer).is_err()
                {
                    return false;
                }
                let mut seen = RECT::default();
                if DwmGetWindowAttribute(
                    w,
                    DWMWA_EXTENDED_FRAME_BOUNDS,
                    (&raw mut seen).cast(),
                    size_of::<RECT>() as u32,
                )
                .is_err()
                {
                    seen = outer;
                }
                let Some(r) = half(info.rcWork, outer, seen, command == Command::Right) else {
                    return false;
                };
                return current(h, owner)
                    && SetWindowPos(
                        w,
                        None,
                        r.left,
                        r.top,
                        r.right - r.left,
                        r.bottom - r.top,
                        SWP_NOACTIVATE | SWP_NOZORDER | SWP_ASYNCWINDOWPOS,
                    )
                    .is_ok();
            }
        };
        current(h, owner)
            && PostMessageW(Some(w), WM_SYSCOMMAND, WPARAM(action as usize), LPARAM(0)).is_ok()
    }
}

#[test]
fn liquid_split_keeps_work_area_and_hidden_frame_on_offset_monitor() {
    let work = RECT {
        left: -1921,
        top: -740,
        right: 0,
        bottom: 280,
    };
    let outer = RECT {
        left: -900,
        top: -400,
        right: -100,
        bottom: 200,
    };
    let seen = RECT {
        left: -890,
        top: -400,
        right: -110,
        bottom: 190,
    };
    let l = half(work, outer, seen, false).unwrap();
    let r = half(work, outer, seen, true).unwrap();
    assert_eq!(l.right - 10, r.left + 10);
    assert_eq!(
        (l.left + 10, l.top, r.right - 10, r.bottom - 10),
        (-1921, -740, 0, 280)
    );
    assert!(half(RECT::default(), outer, seen, false).is_none());
}
#[test]
fn liquid_arrange_excludes_fixed_size_children_and_hidden_frames() {
    let style = WS_CAPTION | WS_SYSMENU | WS_THICKFRAME | WS_MINIMIZEBOX | WS_MAXIMIZEBOX;
    assert!(allowed(style, false, false, Command::Right));
    assert!(!allowed(style | WS_CHILD, false, false, Command::Right));
    assert!(!allowed(
        WS_CAPTION | WS_SYSMENU,
        false,
        false,
        Command::Left
    ));
    assert!(!allowed(style, true, false, Command::Left));
    assert!(!allowed(style, false, true, Command::Right));
    assert!(allowed(style, false, true, Command::Restore));
    assert!(allowed(style, true, false, Command::Restore));
}

#[test]
fn liquid_real_window_only_accepts_its_own_current_owner() {
    // No enumeration, desktop capture, taskbar manipulation or input.
    unsafe {
        let window = CreateWindowExW(
            WS_EX_APPWINDOW,
            w!("STATIC"),
            w!("Arrangement fixture"),
            WS_OVERLAPPEDWINDOW,
            80,
            80,
            350,
            240,
            None,
            None,
            None,
            None,
        )
        .unwrap();
        let key = id(window);
        let owner = std::process::id();
        assert!(!available(key, owner, Command::Left));
        let _ = ShowWindow(window, SW_SHOWNOACTIVATE);
        let bounds = || {
            let mut r = RECT::default();
            GetWindowRect(window, &mut r).unwrap();
            r
        };
        let original = bounds();
        assert!(!request(key, owner.wrapping_add(1), Command::Left));
        assert_eq!(bounds(), original);
        assert!(request(key, owner, Command::Left));
        let left = bounds();
        assert!(request(key, owner, Command::Right));
        assert!(bounds().left > left.left);
        for action in [
            Command::Maximize,
            Command::Restore,
            Command::Minimize,
            Command::Restore,
        ] {
            assert!(request(key, owner, action));
            let mut m = MSG::default();
            assert!(
                PeekMessageW(
                    &mut m,
                    Some(window),
                    WM_SYSCOMMAND,
                    WM_SYSCOMMAND,
                    PM_REMOVE
                )
                .as_bool()
            );
            DispatchMessageW(&m);
            assert_eq!(IsZoomed(window).as_bool(), action == Command::Maximize);
            assert_eq!(IsIconic(window).as_bool(), action == Command::Minimize);
        }
        DestroyWindow(window).unwrap();
        assert!(!request(key, owner, Command::Right));
    }
}
