//! The picker uses documented Win32 colors and frame attributes. The
//! operating system still owns the combo box, focus, keyboard and resizing.
use super::*;
use windows::Win32::Graphics::{
    Dwm::{DWMWA_USE_IMMERSIVE_DARK_MODE, DwmSetWindowAttribute},
    Gdi::*,
};

#[derive(Clone, Copy, Default)]
pub struct Palette {
    pub face: u32,
    pub ink: u32,
    pub muted: u32,
    pub accent: u32,
}
impl Palette {
    pub fn resolve(access: Access) -> Self {
        // COLORREF is 0x00BBGGRR. High contrast always keeps system colors.
        if !access.effects {
            unsafe {
                Self {
                    face: GetSysColor(COLOR_BTNFACE),
                    ink: GetSysColor(COLOR_BTNTEXT),
                    muted: GetSysColor(COLOR_GRAYTEXT),
                    accent: GetSysColor(COLOR_HIGHLIGHT),
                }
            }
        } else if access.dark {
            Self {
                face: 0x251f1c,
                ink: 0xfaf8f6,
                muted: 0xafa497,
                accent: 0xffaf59,
            }
        } else {
            Self {
                face: 0xfaf7f5,
                ink: 0x241d16,
                muted: 0x796d62,
                accent: 0xda6900,
            }
        }
    }
}

pub fn refresh(h: HWND, access: Access) {
    let dark = i32::from(access.effects && access.dark);
    unsafe {
        // Only this instance's own frame. The requested backdrop on any
        // selected application is managed independently by Session.
        let _ = DwmSetWindowAttribute(
            h,
            DWMWA_USE_IMMERSIVE_DARK_MODE,
            (&raw const dark).cast(),
            size_of::<i32>() as u32,
        );
        let _ = RedrawWindow(
            Some(h),
            None,
            None,
            RDW_INVALIDATE | RDW_ERASE | RDW_ALLCHILDREN,
        );
    }
}

pub fn brush(dc: HDC, access: Access) -> isize {
    let colors = Palette::resolve(access);
    unsafe {
        SetBkColor(dc, COLORREF(colors.face));
        SetTextColor(dc, COLORREF(colors.ink));
        SetDCBrushColor(dc, COLORREF(colors.face));
        GetStockObject(DC_BRUSH).0 as isize
    }
}

// Keep STATIC labels, including the Window mnemonic. Derive each heading
// from the current dialog font after PerMonitorV2 has scaled the controls.
pub fn heading(item: &DRAWITEMSTRUCT, colors: Palette) {
    let dc = item.hDC;
    let mut rect = item.rcItem;
    let mut title = [0u16; 64];
    unsafe {
        let length = GetWindowTextW(item.hwndItem, &mut title) as usize;
        let saved = SaveDC(dc);
        if saved == 0 {
            return;
        }
        SetDCBrushColor(dc, COLORREF(colors.face));
        FillRect(dc, &rect, HBRUSH(GetStockObject(DC_BRUSH).0));
        let mut spec = LOGFONTW::default();
        let base = SendMessageW(item.hwndItem, WM_GETFONT, None, None);
        let mut font = HFONT::default();
        if GetObjectW(
            HGDIOBJ(base.0 as _),
            size_of::<LOGFONTW>() as i32,
            Some((&raw mut spec).cast()),
        ) > 0
        {
            spec.lfHeight = spec.lfHeight * 5 / 4;
            spec.lfWeight = 600;
            font = CreateFontIndirectW(&spec);
            if !font.is_invalid() {
                SelectObject(dc, font.into());
            }
        }
        SetTextColor(dc, COLORREF(colors.ink));
        SetBkMode(dc, TRANSPARENT);
        let mut format = DT_LEFT | DT_SINGLELINE | DT_VCENTER;
        if item.itemState.0 & windows::Win32::UI::Controls::ODS_NOACCEL.0 != 0 {
            format |= DT_HIDEPREFIX;
        }
        DrawTextW(dc, &mut title[..length], &mut rect, format);
        let _ = RestoreDC(dc, saved);
        if !font.is_invalid() {
            let _ = DeleteObject(font.into());
        }
    }
}
