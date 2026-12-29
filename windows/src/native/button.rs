use crate::material::{Button, Light};
use windows::Win32::{
    Foundation::*,
    Graphics::Gdi::*,
    UI::{Controls::*, HiDpi::GetDpiForWindow},
};

pub fn paint(item: &DRAWITEMSTRUCT, light: &Light, time: f64, effects: bool) {
    let dc = item.hDC;
    let mut r = item.rcItem;
    let (w, h) = (r.right - r.left, r.bottom - r.top);
    let selected = item.itemState.0 & ODS_SELECTED.0 != 0;
    let disabled = item.itemState.0 & ODS_DISABLED.0 != 0;
    // The dialog owns the HDC for the duration of WM_DRAWITEM.
    unsafe {
        let old = SaveDC(dc);
        if effects && !disabled && (1..=4096).contains(&w) && (1..=1024).contains(&h) {
            let bits = Button {
                width: w as usize,
                height: h as usize,
                dpi: GetDpiForWindow(item.hwndItem),
                face: GetSysColor(COLOR_BTNFACE),
                accent: GetSysColor(COLOR_HIGHLIGHT),
                pressed: selected,
            }
            .paint(light, time);
            let info = BITMAPINFO {
                bmiHeader: BITMAPINFOHEADER {
                    biSize: size_of::<BITMAPINFOHEADER>() as u32,
                    biWidth: w,
                    biHeight: -h,
                    biPlanes: 1,
                    biBitCount: 32,
                    biCompression: BI_RGB.0,
                    ..Default::default()
                },
                ..Default::default()
            };
            StretchDIBits(
                dc,
                r.left,
                r.top,
                w,
                h,
                0,
                0,
                w,
                h,
                Some(bits.as_ptr().cast()),
                &info,
                DIB_RGB_COLORS,
                SRCCOPY,
            );
        } else {
            let mut state = DFCS_BUTTONPUSH;
            if selected {
                state |= DFCS_PUSHED;
            }
            if disabled {
                state |= DFCS_INACTIVE;
            }
            let _ = DrawFrameControl(dc, &mut r, DFC_BUTTON, state);
        }
        SetBkMode(dc, TRANSPARENT);
        SetTextColor(
            dc,
            COLORREF(GetSysColor(if disabled {
                COLOR_GRAYTEXT
            } else {
                COLOR_BTNTEXT
            })),
        );
        DrawTextW(
            dc,
            &mut "Apply".encode_utf16().collect::<Vec<_>>(),
            &mut r,
            DT_CENTER | DT_VCENTER | DT_SINGLELINE,
        );
        if item.itemState.0 & ODS_FOCUS.0 != 0 && item.itemState.0 & ODS_NOFOCUSRECT.0 == 0 {
            let _ = InflateRect(&mut r, -3, -3);
            let _ = DrawFocusRect(dc, &r);
        }
        let _ = RestoreDC(dc, old);
    }
}
