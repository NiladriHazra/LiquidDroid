//! Keep the standard Windows frame, Snap Layouts, system menu and resize
//! hit testing. Anchor to the initial dialog font metrics, never the last
//! resize, so a 100% -> 150% -> 100% trip doesn't accumulate rounding.
use super::*;
use crate::work_area::{Axis, Bounds, Viewport, Wheel};
use std::cell::Cell;
use windows::Win32::UI::{Controls::SetScrollInfo, HiDpi::GetSystemMetricsForDpi};
use windows::Win32::{
    Graphics::Gdi::{
        ClientToScreen, GetMonitorInfoW, MONITOR_DEFAULTTONEAREST, MONITORINFO, MonitorFromWindow,
    },
    UI::HiDpi::GetDpiForWindow,
};

pub const REFLOW: u32 = WM_APP + 12;
pub const REVEAL: u32 = WM_APP + 13;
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
    viewport: Cell<Viewport>,
    wheel: [Cell<Wheel>; 2],
    arranging: Cell<bool>,
    moving: Cell<bool>,
    refit: Cell<bool>,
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
                viewport: Cell::default(),
                wheel: Default::default(),
                arranging: Cell::default(),
                moving: Cell::default(),
                refit: Cell::default(),
            })
        }
    }
    fn scale(&self, h: HWND) -> impl Fn(i32) -> i32 {
        let k = unsafe { GetDpiForWindow(h) } as f64 / self.dpi as f64;
        move |v| (v as f64 * k).round() as i32
    }
    pub fn compact_size(&self, h: HWND) -> POINT {
        let s = self.scale(h);
        POINT {
            x: s(self.outer.x),
            y: s(self.outer.y - self.client.bottom + self.client.bottom * SHORT / NORMAL),
        }
    }
    pub fn minimum(&self, h: HWND) -> POINT {
        // Scrolling keeps the commands reachable in a narrow snap region.
        let dpi = unsafe { GetDpiForWindow(h) }.max(1) as i32;
        let compact = self.compact_size(h);
        let mut min = POINT {
            x: (400 * dpi / 96).min(compact.x),
            y: (300 * dpi / 96).min(compact.y),
        };
        if let Some(r) = work_area(h) {
            min.x = min.x.min((r.right - r.left).max(1));
            min.y = min.y.min((r.bottom - r.top).max(1));
        }
        min
    }

    pub fn sizing(&self, h: HWND, active: bool) {
        self.moving.set(active);
        if !active {
            let action = if self.refit.replace(false) {
                REFLOW
            } else {
                REVEAL
            };
            unsafe {
                let _ = PostMessageW(Some(h), action, WPARAM(0), LPARAM(0));
            }
        }
    }

    pub fn fit_work_area(&self, h: HWND) {
        // Let Windows own the pointer and Snap while crossing monitors.
        if self.moving.get() {
            self.refit.set(true);
            return;
        }
        let mut outer = RECT::default();
        unsafe {
            if IsIconic(h).as_bool()
                || IsZoomed(h).as_bool()
                || GetWindowRect(h, &mut outer).is_err()
            {
                return;
            }
        }
        let current = bounds(outer);
        if let Some(next) = work_area(h).and_then(|r| current.fit(r))
            && next != current
        {
            unsafe {
                let _ = SetWindowPos(
                    h,
                    None,
                    next.left,
                    next.top,
                    next.right - next.left,
                    next.bottom - next.top,
                    SWP_NOZORDER | SWP_NOACTIVATE,
                );
            }
        }
    }

    pub fn arrange(&self, h: HWND) {
        // Changing the non-client scrollbar styles synchronously sends WM_SIZE.
        if !self.arranging.replace(true) {
            self.arrange_inner(h);
            self.arranging.set(false);
        }
    }

    fn arrange_inner(&self, h: HWND) {
        let mut client = RECT::default();
        if unsafe { GetClientRect(h, &mut client) }.is_err()
            || client.bottom == 0
            || client.right == 0
        {
            return;
        }
        let style = unsafe { GetWindowLongW(h, GWL_STYLE) } as u32;
        let dpi = unsafe { GetDpiForWindow(h) };
        let bars = unsafe {
            (
                GetSystemMetricsForDpi(SM_CXVSCROLL, dpi),
                GetSystemMetricsForDpi(SM_CYHSCROLL, dpi),
            )
        };
        let vertical = style & WS_VSCROLL.0 != 0;
        let horizontal = style & WS_HSCROLL.0 != 0;
        let full = (
            client.right + if vertical { bars.0 } else { 0 },
            client.bottom + if horizontal { bars.1 } else { 0 },
        );
        let s = self.scale(h);
        // Spend the side margins before adding a second scrollbar.
        let min = (
            s(self.client.right * 326 / 342),
            s(self.client.bottom * SHORT / NORMAL),
        );
        let view = self.viewport.get().resize(full, min, bars);
        self.viewport.set(view);
        if vertical || view.y.extent > view.y.page {
            set_axis(h, SB_VERT, view.y);
        }
        if horizontal || view.x.extent > view.x.page {
            set_axis(h, SB_HORZ, view.x);
        }
        let dx = view.x.extent - s(self.client.right);
        let dy = view.y.extent - s(self.client.bottom);
        let expand = dx.clamp(0, s(self.client.right / 2));
        let tall = dy
            .clamp(0, s(self.client.bottom / 4))
            .min((s(self.client.right) + expand) / 6);
        let x = (dx - expand) / 2 - view.x.offset;
        let y = (dy - tall).max(0) / 2 - view.y.offset;
        let normal = s(self.client.bottom);
        let shrink =
            (-dy as f64 / (normal * (NORMAL - SHORT) / NORMAL).max(1) as f64).clamp(0., 1.);
        let mix = |regular: i32, short: i32| {
            let target = (normal * short) as f64 / NORMAL as f64;
            (regular as f64 + (target - regular as f64) * shrink).round() as i32
        };
        let mut targets = Vec::with_capacity(self.children.len());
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
            targets.push((child, left, top, width, height));
        }
        // A single frame for every sibling, including partially visible
        // controls. ScrollWindowEx(SW_SCROLLCHILDREN) leaves stale regions
        // when a child extends outside the viewport.
        let flags = SWP_NOZORDER | SWP_NOACTIVATE;
        unsafe {
            let batch = BeginDeferWindowPos(targets.len() as i32).and_then(|group| {
                targets
                    .iter()
                    .try_fold(group, |next, &(child, x, y, w, h)| {
                        DeferWindowPos(next, child, None, x, y, w, h, flags)
                    })
            });
            // DeferWindowPos invalidates the entire batch on failure.
            if batch.and_then(|group| EndDeferWindowPos(group)).is_err() {
                for (child, x, y, w, h) in targets {
                    let _ = SetWindowPos(child, None, x, y, w, h, flags);
                }
            }
        }
    }

    pub fn scroll(&self, h: HWND, msg: u32, w: WPARAM) -> bool {
        let wheel = matches!(msg, WM_MOUSEWHEEL | WM_MOUSEHWHEEL);
        let horizontal =
            matches!(msg, WM_HSCROLL | WM_MOUSEHWHEEL) || (msg == WM_MOUSEWHEEL && w.0 & 4 != 0);
        let mut view = self.viewport.get();
        let (axis, bar) = if horizontal {
            (&mut view.x, SB_HORZ)
        } else {
            (&mut view.y, SB_VERT)
        };
        if axis.extent <= axis.page {
            return false;
        }
        let step = (unsafe { GetDpiForWindow(h) } as i32 / 5).max(1);
        let page = (axis.page - step).max(1);
        let delta = if wheel {
            let ticks = i32::from((w.0 >> 16) as i16);
            let mut lines = 3u32;
            let action = if horizontal {
                SPI_GETWHEELSCROLLCHARS
            } else {
                SPI_GETWHEELSCROLLLINES
            };
            unsafe {
                let _ = SystemParametersInfoW(
                    action,
                    0,
                    Some((&raw mut lines).cast()),
                    Default::default(),
                );
            }
            let unit = lines.saturating_mul(step as u32).min(page as u32) as i32;
            let direction = if msg == WM_MOUSEHWHEEL { 1 } else { -1 };
            let accumulator = &self.wheel[usize::from(horizontal)];
            let mut wheel = accumulator.get();
            let pixels = wheel.pixels(direction * ticks, unit);
            accumulator.set(wheel);
            pixels
        } else {
            match SCROLLBAR_COMMAND(w.0 as u16 as i32) {
                SB_LINEUP => -step,
                SB_LINEDOWN => step,
                SB_PAGEUP => -page,
                SB_PAGEDOWN => page,
                SB_TOP => -axis.extent,
                SB_BOTTOM => axis.extent,
                SB_THUMBTRACK | SB_THUMBPOSITION => {
                    let mut info = SCROLLINFO {
                        cbSize: size_of::<SCROLLINFO>() as u32,
                        fMask: SIF_TRACKPOS,
                        ..Default::default()
                    };
                    if unsafe { GetScrollInfo(h, bar, &mut info) }.is_err() {
                        return false;
                    }
                    info.nTrackPos - axis.offset
                }
                _ => return false,
            }
        };
        if axis.scroll(delta) {
            self.viewport.set(view);
            self.arrange(h);
        }
        true
    }

    pub fn reveal_focus(&self, h: HWND) {
        let mut view = self.viewport.get();
        if view.x.page >= view.x.extent && view.y.page >= view.y.extent {
            return;
        }
        let mut r = RECT::default();
        let mut origin = POINT::default();
        unsafe {
            let focus = GetFocus();
            if !IsChild(h, focus).as_bool()
                || GetWindowRect(focus, &mut r).is_err()
                || !ClientToScreen(h, &mut origin).as_bool()
            {
                return;
            }
        }
        let pad = (unsafe { GetDpiForWindow(h) } as i32 / 16).max(1);
        let x = view.x.reveal(r.left - origin.x, r.right - origin.x, pad);
        let y = view.y.reveal(r.top - origin.y, r.bottom - origin.y, pad);
        if x || y {
            self.viewport.set(view);
            self.arrange(h);
        }
    }
}

fn bounds(r: RECT) -> Bounds {
    Bounds {
        left: r.left,
        right: r.right,
        top: r.top,
        bottom: r.bottom,
    }
}
fn work_area(h: HWND) -> Option<Bounds> {
    let mut monitor = MONITORINFO {
        cbSize: size_of::<MONITORINFO>() as u32,
        ..Default::default()
    };
    unsafe {
        GetMonitorInfoW(MonitorFromWindow(h, MONITOR_DEFAULTTONEAREST), &mut monitor)
            .as_bool()
            .then(|| bounds(monitor.rcWork))
    }
}
fn set_axis(h: HWND, bar: SCROLLBAR_CONSTANTS, a: Axis) {
    let info = SCROLLINFO {
        cbSize: size_of::<SCROLLINFO>() as u32,
        fMask: SIF_PAGE | SIF_RANGE | SIF_POS,
        nMax: a.extent - 1,
        nPage: a.page as u32,
        nPos: a.offset,
        ..Default::default()
    };
    unsafe {
        SetScrollInfo(h, bar, &info, true);
    }
}
