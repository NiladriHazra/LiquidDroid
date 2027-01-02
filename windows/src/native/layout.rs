//! Keep the standard Windows frame, Snap Layouts, system menu and resize
//! hit testing. Anchor to the initial dialog font metrics, never the last
//! resize, so a 100% -> 150% -> 100% trip doesn't accumulate rounding.
use super::*;
use windows::Win32::{Graphics::Gdi::ClientToScreen, UI::HiDpi::GetDpiForWindow};

pub const REFLOW: u32 = WM_APP + 12;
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
            y: s(self.outer.y),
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
        let y = (dy - tall) / 2;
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
            let top = y + s(r.top) + if below { tall } else { 0 };
            let width = s(r.right) - s(r.left) + grow;
            let height = s(r.bottom) - s(r.top) + if id == SAMPLE { tall } else { 0 };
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
