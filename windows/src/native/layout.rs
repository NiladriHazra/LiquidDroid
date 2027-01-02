//! Keep the standard Windows frame, Snap Layouts, system menu and resize
//! hit testing. Anchor to the initial dialog font metrics, never the last
//! resize, so a 100% -> 150% -> 100% trip doesn't accumulate rounding.
use super::*;
use windows::Win32::{
    Graphics::Gdi::{
        ClientToScreen, GetMonitorInfoW, MONITOR_DEFAULTTONEAREST, MONITORINFO, MonitorFromWindow,
    },
    UI::HiDpi::GetDpiForWindow,
};

pub const REFLOW: u32 = WM_APP + 12;
// End points use the dialog units from glass.rc. On short displays,
// give up blank space before reducing the sample and command heights.
// The collapsed combo height is OS-managed. Preserve its open list.
const NORMAL: i32 = 344;
const SHORT: i32 = 264;
fn compact(id: i32) -> (i32, i32) {
    match id {
        132 => (3, 13),
        SHELL_NOTE => (16, 11),
        PREVIEW | REPLACE | EXIT_SHELL => (27, 17),
        127 => (46, 13),
        133 => (48, 11),
        SAMPLE => (59, 30),
        125 => (91, 13),
        CURRENT => (93, 11),
        WINDOWS => (104, 0),
        REFRESH => (104, 17),
        126 => (123, 13),
        FIRST..=LAST => (136, 16),
        HINT => (154, 11),
        TRIAL | APPLY | RESTORE => (166, 18),
        STATUS => (186, 20),
        134 => (207, 13),
        116..=118 | 136 => (220, 17),
        135 => (246, 12),
        2 => (242, 18),
        _ => unreachable!("Unmeasured control"),
    }
}

pub struct Layout {
    dpi: u32,
    outer: POINT,
    client: RECT,
    children: Vec<(i32, RECT)>,
}
impl Layout {
    pub fn measure(h: HWND) -> Option<Self> {
        let mut origin = POINT::default();
        let mut outer = RECT::default();
        let mut client = RECT::default();
        unsafe {
            GetWindowRect(h, &mut outer).ok()?;
            GetClientRect(h, &mut client).ok()?;
            ClientToScreen(h, &mut origin).ok().ok()?;
            let mut children = Vec::new();
            for id in (110..=136).chain([2]) {
                let child = GetDlgItem(Some(h), id).ok()?;
                let mut r = RECT::default();
                GetWindowRect(child, &mut r).ok()?;
                // For a drop-down, SetWindowPos expects the height including
                // the list. GetWindowRect only reports the collapsed field.
                if id == WINDOWS {
                    let mut dropped = RECT::default();
                    let result = SendMessageW(
                        child,
                        CB_GETDROPPEDCONTROLRECT,
                        None,
                        Some(LPARAM((&raw mut dropped) as isize)),
                    );
                    if result.0 > 0 && dropped.bottom > dropped.top {
                        r.bottom = r.top + dropped.bottom - dropped.top;
                    }
                }
                r.left -= origin.x;
                r.right -= origin.x;
                r.top -= origin.y;
                r.bottom -= origin.y;
                children.push((id, r));
            }
            Some(Self {
                dpi: GetDpiForWindow(h).max(1),
                outer: POINT {
                    x: outer.right - outer.left,
                    y: outer.bottom - outer.top,
                },
                client,
                children,
            })
        }
    }
    fn scale(&self, h: HWND) -> impl Fn(i32) -> i32 {
        let k = unsafe { GetDpiForWindow(h) } as f64 / self.dpi as f64;
        move |v| (v as f64 * k).round() as i32
    }
    pub fn minimum(&self, h: HWND) -> POINT {
        let s = self.scale(h);
        POINT {
            x: s(self.outer.x),
            y: s(self.outer.y - self.client.bottom + self.client.bottom * SHORT / NORMAL),
        }
    }
    pub fn fit_work_area(&self, h: HWND) {
        unsafe {
            if IsIconic(h).as_bool() || IsZoomed(h).as_bool() {
                return;
            }
            let mut outer = RECT::default();
            let mut monitor = MONITORINFO {
                cbSize: size_of::<MONITORINFO>() as u32,
                ..Default::default()
            };
            if GetWindowRect(h, &mut outer).is_err()
                || !GetMonitorInfoW(MonitorFromWindow(h, MONITOR_DEFAULTTONEAREST), &mut monitor)
                    .as_bool()
            {
                return;
            }
            let work = monitor.rcWork;
            let available = work.bottom - work.top;
            if available > 0 && outer.bottom - outer.top > available {
                let _ = SetWindowPos(
                    h,
                    None,
                    outer.left,
                    work.top,
                    outer.right - outer.left,
                    available.max(self.minimum(h).y),
                    SWP_NOZORDER | SWP_NOACTIVATE,
                );
            }
        }
    }
    pub fn arrange(&self, h: HWND) {
        let mut client = RECT::default();
        if unsafe { GetClientRect(h, &mut client) }.is_err() {
            return;
        }
        let s = self.scale(h);
        let dx = client.right - s(self.client.right);
        let dy = client.bottom - s(self.client.bottom);
        let expand = dx.clamp(0, s(self.client.right / 2));
        let tall = dy
            .clamp(0, s(self.client.bottom / 4))
            .min((s(self.client.right) + expand) / 6);
        let x = (dx - expand) / 2;
        let y = (dy - tall).max(0) / 2;
        let normal = s(self.client.bottom);
        let shrink =
            (-dy as f64 / (normal * (NORMAL - SHORT) / NORMAL).max(1) as f64).clamp(0., 1.);
        let mix = |regular: i32, short: i32| {
            let target = (normal * short) as f64 / NORMAL as f64;
            (regular as f64 + (target - regular as f64) * shrink).round() as i32
        };
        for &(id, r) in &self.children {
            let Ok(child) = (unsafe { GetDlgItem(Some(h), id) }) else {
                continue;
            };
            let below = r.top > self.client.bottom / 3;
            let (offset, grow) = match id {
                SAMPLE | WINDOWS | HINT | STATUS | CURRENT | 126 | 131 | 132 | 133 | 134 | 135 => {
                    (0, expand)
                }
                REFRESH | 2 => (expand, 0),
                125 | 127 => (0, 0),
                _ => (expand / 2, 0),
            };
            let left = x + s(r.left) + offset;
            let (short_y, short_h) = compact(id);
            let top = y + mix(s(r.top), short_y) + if below { tall } else { 0 };
            let width = s(r.right) - s(r.left) + grow;
            let height = s(r.bottom) - s(r.top);
            let height = if id == WINDOWS {
                height
            } else {
                mix(height, short_h) + if id == SAMPLE { tall } else { 0 }
            };
            unsafe {
                let _ = SetWindowPos(
                    child,
                    None,
                    left,
                    top,
                    width,
                    height,
                    SWP_NOZORDER | SWP_NOACTIVATE,
                );
            }
        }
    }
}
