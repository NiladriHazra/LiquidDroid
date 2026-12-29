//! Only the app's own sample button is subclassed. Its native click,
//! capture, cancellation, focus and keyboard behavior stay with Windows.
use super::*;
use windows::Win32::UI::{
    Controls::WM_MOUSELEAVE,
    Input::KeyboardAndMouse::{TME_LEAVE, TRACKMOUSEEVENT, TrackMouseEvent},
    Shell::{DefSubclassProc, RemoveWindowSubclass, SetWindowSubclass},
};

pub(super) fn attach(h: HWND) {
    if let Ok(button) = unsafe { GetDlgItem(Some(h), SAMPLE) } {
        unsafe {
            let _ = SetWindowSubclass(button, Some(input), 1, 0);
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
    match msg {
        WM_NCDESTROY => unsafe {
            let _ = RemoveWindowSubclass(h, Some(input), id);
        },
        WM_MOUSEMOVE | WM_LBUTTONDOWN | WM_LBUTTONUP | WM_MOUSELEAVE | WM_CANCELMODE
        | WM_CAPTURECHANGED | WM_KEYDOWN | WM_KEYUP => {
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
                if !d.access.animate {
                    return;
                }
                let Some(sample) = d.sample.as_mut() else {
                    return;
                };
                let down = msg == WM_LBUTTONDOWN
                    || (msg == WM_MOUSEMOVE && w.0 & 1 == 1)
                    || (msg == WM_KEYDOWN && w.0 == 32);
                let now = d.start.elapsed().as_secs_f64();
                sample.interact(now, point, down && point.is_some(), true);
                if sample.moving(now) {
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
    unsafe { DefSubclassProc(h, msg, w, l) }
}
