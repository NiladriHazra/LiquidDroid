//! One top-edge registration per shell. The taskbar can adjust the rectangle
//! a second time on ABM_SETPOS, which also generates ABN_POSCHANGED.
use windows::Win32::{Foundation::*, UI::Shell::*};

pub(super) fn shell(message: u32, data: &mut APPBARDATA) -> bool {
    // The UI thread owns the window and keeps the buffer alive for this call.
    unsafe { SHAppBarMessage(message, data) != 0 }
}

struct Placement {
    requested: RECT,
    approved: RECT,
}

#[derive(Default)]
pub(super) struct AppBar {
    current: Option<Placement>,
}

impl AppBar {
    pub fn height(&self) -> i32 {
        self.current
            .as_ref()
            .map_or(0, |p| p.approved.bottom - p.approved.top)
    }

    fn data(hwnd: HWND) -> APPBARDATA {
        APPBARDATA {
            cbSize: size_of::<APPBARDATA>() as u32,
            hWnd: hwnd,
            uCallbackMessage: super::surfaces::APPBAR,
            uEdge: ABE_TOP,
            ..Default::default()
        }
    }

    pub fn detach(&mut self, hwnd: HWND, mut send: impl FnMut(u32, &mut APPBARDATA) -> bool) {
        // TaskbarCreated can be repeated. Remove our own old registration if
        // it survived, or ABM_NEW will reject the duplicate HWND.
        if self.current.take().is_some() {
            send(ABM_REMOVE, &mut Self::data(hwnd));
        }
    }

    pub fn reserve(
        &mut self,
        hwnd: HWND,
        screen: RECT,
        height: i32,
        mut send: impl FnMut(u32, &mut APPBARDATA) -> bool,
    ) -> Option<RECT> {
        let mut data = Self::data(hwnd);
        if self.current.is_none() && !send(ABM_NEW, &mut data) {
            return None;
        }
        let valid = |r: RECT| {
            r.left >= screen.left
                && r.right <= screen.right
                && r.left < r.right
                && r.top >= screen.top
                && r.bottom <= screen.bottom
                && r.bottom.checked_sub(r.top) == Some(height)
        };
        data.rc = RECT {
            bottom: screen.top.saturating_add(height),
            ..screen
        };
        if send(ABM_QUERYPOS, &mut data) {
            data.rc.bottom = data.rc.top.saturating_add(height);
            let requested = data.rc;
            if valid(requested) {
                if let Some(old) = &self.current
                    && old.requested == requested
                    && valid(old.approved)
                {
                    return Some(old.approved);
                }
                if send(ABM_SETPOS, &mut data) && valid(data.rc) {
                    self.current = Some(Placement {
                        requested,
                        approved: data.rc,
                    });
                    return Some(data.rc);
                }
            }
        }
        // Roll back even a partial handshake before falling back to quick tools.
        send(ABM_REMOVE, &mut Self::data(hwnd));
        self.current = None;
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    const SCREEN: RECT = RECT {
        left: -1920,
        top: -200,
        right: 0,
        bottom: 880,
    };

    #[test]
    fn reuses_adjusted_strip_across_position_storm_then_rebinds_once() {
        // Synthetic shell responses. No taskbar or display settings are touched.
        let mut bar = AppBar::default();
        let hwnd = HWND::default();
        let mut calls = Vec::new();
        let mut service = |message, d: &mut APPBARDATA| {
            if message != ABM_QUERYPOS {
                calls.push(message);
            }
            if message == ABM_SETPOS {
                d.rc.top += 12;
                d.rc.bottom += 12;
            }
            true
        };
        for _ in 0..1024 {
            let r = bar.reserve(hwnd, SCREEN, 32, &mut service).unwrap();
            assert_eq!((r.left, r.top, r.right, r.bottom), (-1920, -188, 0, -156));
        }
        assert_eq!(bar.height(), 32);
        bar.reserve(hwnd, SCREEN, 48, &mut service).unwrap();
        assert_eq!(bar.height(), 48);
        bar.detach(hwnd, &mut service);
        bar.detach(hwnd, &mut service);
        assert_eq!(bar.height(), 0);
        bar.reserve(hwnd, SCREEN, 48, &mut service).unwrap();
        assert_eq!(
            calls,
            [
                ABM_NEW, ABM_SETPOS, ABM_SETPOS, ABM_REMOVE, ABM_NEW, ABM_SETPOS
            ]
        );
    }

    #[test]
    fn partial_handshakes_roll_back_and_never_reuse_stale_geometry() {
        for failed in [ABM_NEW, ABM_QUERYPOS, ABM_SETPOS, u32::MAX] {
            let mut bar = AppBar::default();
            let hwnd = HWND::default();
            let mut removed = false;
            let result = bar.reserve(hwnd, SCREEN, 32, |msg, d| {
                if msg == ABM_SETPOS && failed == u32::MAX {
                    d.rc.left = SCREEN.right;
                }
                removed |= msg == ABM_REMOVE;
                msg != failed
            });
            assert_eq!(result, None);
            assert_eq!(removed, failed != ABM_NEW);
            assert_eq!(bar.height(), 0);
            let mut calls = Vec::new();
            bar.reserve(hwnd, SCREEN, 32, |msg, _| {
                calls.push(msg);
                true
            })
            .unwrap();
            assert_eq!(calls, [ABM_NEW, ABM_QUERYPOS, ABM_SETPOS]);
        }
    }
}
