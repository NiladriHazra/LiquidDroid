//! Only the picker's controls are subclassed. Native click,
//! capture, cancellation, focus and keyboard behavior stay with Windows.
use super::*;
use windows::Win32::UI::{
    Controls::WM_MOUSELEAVE,
    Input::KeyboardAndMouse::{TME_LEAVE, TRACKMOUSEEVENT, TrackMouseEvent},
    Shell::{DefSubclassProc, RemoveWindowSubclass, SetWindowSubclass},
};

pub(super) fn attach(h: HWND) {
    // Track only this dialog's focusable controls. Wait until the dialog
    // manager has finished Tab or radio-group navigation before scrolling.
    for id in (110..=136).chain([2]) {
        if let Ok(child) = unsafe { GetDlgItem(Some(h), id) }
            && (unsafe { GetWindowLongW(child, GWL_STYLE) } as u32 & WS_TABSTOP.0 != 0
                || (FIRST..=LAST).contains(&id))
        {
            unsafe {
                let _ = SetWindowSubclass(child, Some(focus), 2, 0);
            }
        }
    }
    for id in [
        2, REFRESH, APPLY, RESTORE, 116, 117, 118, TRIAL, PREVIEW, REPLACE, EXIT_SHELL, 136,
    ] {
        if let Ok(child) = unsafe { GetDlgItem(Some(h), id) } {
            unsafe {
                let _ = SetWindowSubclass(child, Some(hover), 1, 0);
            }
        }
    }
    if let Ok(button) = unsafe { GetDlgItem(Some(h), SAMPLE) } {
        unsafe {
            let _ = SetWindowSubclass(button, Some(input), 1, 0);
        }
    }
}
unsafe extern "system" fn focus(
    h: HWND,
    msg: u32,
    w: WPARAM,
    l: LPARAM,
    id: usize,
    _: usize,
) -> LRESULT {
    unsafe {
        if msg == WM_SETFOCUS
            && let Ok(dialog) = GetParent(h)
        {
            let _ = PostMessageW(Some(dialog), layout::REVEAL, WPARAM(0), LPARAM(0));
        } else if msg == WM_NCDESTROY {
            let _ = RemoveWindowSubclass(h, Some(focus), id);
        }
        DefSubclassProc(h, msg, w, l)
    }
}

pub(super) fn cancel_drag(dialog: HWND) {
    use windows::Win32::UI::Input::KeyboardAndMouse::{GetCapture, ReleaseCapture};
    unsafe {
        if let Ok(child) = GetDlgItem(Some(dialog), SAMPLE)
            && GetCapture() == child
        {
            SendMessageW(child, WM_CANCELMODE, None, None);
            if GetCapture() == child {
                let _ = ReleaseCapture();
            }
        }
    }
}

unsafe extern "system" fn input(
    h: HWND,
    msg: u32,
    w: WPARAM,
    l: LPARAM,
    id: usize,
    _: usize,
) -> LRESULT {
    let mut dragged = false;
    match msg {
        WM_NCDESTROY => unsafe {
            let _ = RemoveWindowSubclass(h, Some(input), id);
        },
        WM_MOUSEMOVE | WM_LBUTTONDOWN | WM_LBUTTONUP | WM_MOUSELEAVE | WM_CANCELMODE
        | WM_CAPTURECHANGED | WM_KILLFOCUS | WM_KEYDOWN | WM_KEYUP => {
            let point = if matches!(msg, WM_MOUSEMOVE | WM_LBUTTONDOWN | WM_LBUTTONUP) {
                let mut rect = RECT::default();
                let mut track = TRACKMOUSEEVENT {
                    cbSize: size_of::<TRACKMOUSEEVENT>() as u32,
                    dwFlags: TME_LEAVE,
                    hwndTrack: h,
                    dwHoverTime: 0,
                };
                unsafe {
                    let _ = GetClientRect(h, &mut rect);
                    let _ = TrackMouseEvent(&mut track);
                }
                let x = l.0 as i16 as i32;
                let y = (l.0 >> 16) as i16 as i32;
                ((0..rect.right).contains(&x) && (0..rect.bottom).contains(&y))
                    .then(|| (x as f32 / rect.right as f32, y as f32 / rect.bottom as f32))
            } else if matches!(msg, WM_KEYDOWN | WM_KEYUP) && w.0 == 32 {
                Some((0.5, 0.5))
            } else {
                None
            };
            DIALOG.with(|cell| {
                let Ok(mut state) = cell.try_borrow_mut() else {
                    return;
                };
                let Some(d) = state.as_mut() else { return };
                if !d.access.effects {
                    return;
                }
                let Some(sample) = d.sample.as_mut() else {
                    return;
                };
                let down = msg == WM_LBUTTONDOWN
                    || (msg == WM_MOUSEMOVE && w.0 & 1 == 1)
                    || (msg == WM_KEYDOWN && w.0 == 32);
                let now = d.start.elapsed().as_secs_f64();
                let animate = d.access.animate;
                if msg == WM_LBUTTONDOWN
                    && let Some((x, _)) = point
                {
                    sample.begin(x);
                }
                if msg == WM_MOUSEMOVE
                    && down
                    && let Some((x, _)) = point
                {
                    sample.drag(now, x);
                }
                let result = match msg {
                    WM_LBUTTONUP => sample.release(now, point.map(|p| p.0), animate),
                    WM_CAPTURECHANGED | WM_CANCELMODE | WM_KILLFOCUS => {
                        sample.release(now, None, animate)
                    }
                    _ => None,
                };
                sample.interact(now, point, down && point.is_some(), animate);
                let moving = sample.moving(now);
                if let Some(clear) = result {
                    dragged = msg == WM_LBUTTONUP;
                    d.name_sample(clear);
                }
                if moving {
                    d.animate(now);
                } else {
                    unsafe {
                        let _ = InvalidateRect(Some(h), None, false);
                    }
                }
            });
        }
        _ => {}
    }
    if dragged {
        // Do not turn a committed drag into a second native click. Release
        // outside the RefCell borrow because capture changes re-enter here.
        unsafe {
            let _ = SendMessageW(h, BM_SETSTATE, Some(WPARAM(0)), None);
            if windows::Win32::UI::Input::KeyboardAndMouse::GetCapture() == h {
                let _ = windows::Win32::UI::Input::KeyboardAndMouse::ReleaseCapture();
            }
        }
        return LRESULT(0);
    }
    unsafe { DefSubclassProc(h, msg, w, l) }
}

// Redraw only at the two boundaries. Never poll cursor position at idle.
unsafe extern "system" fn hover(
    h: HWND,
    msg: u32,
    w: WPARAM,
    l: LPARAM,
    id: usize,
    _: usize,
) -> LRESULT {
    if msg == WM_NCDESTROY {
        unsafe {
            let _ = RemoveWindowSubclass(h, Some(hover), id);
        }
    } else if matches!(msg, WM_MOUSEMOVE | WM_MOUSELEAVE) {
        DIALOG.with(|cell| {
            let Ok(mut state) = cell.try_borrow_mut() else {
                return;
            };
            let Some(dialog) = state.as_mut() else { return };
            if msg == WM_MOUSEMOVE {
                if dialog.hovered == Some(h) {
                    return;
                }
                let mut event = TRACKMOUSEEVENT {
                    cbSize: size_of::<TRACKMOUSEEVENT>() as u32,
                    dwFlags: TME_LEAVE,
                    hwndTrack: h,
                    dwHoverTime: 0,
                };
                if unsafe { TrackMouseEvent(&mut event) }.is_err() {
                    return;
                }
                dialog.hovered = Some(h);
            } else if dialog.hovered == Some(h) {
                dialog.hovered = None;
            }
            unsafe {
                let _ = InvalidateRect(Some(h), None, false);
            }
        });
    }
    unsafe { DefSubclassProc(h, msg, w, l) }
}
