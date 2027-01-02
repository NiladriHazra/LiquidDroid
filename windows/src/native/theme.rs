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

pub fn row_height(h: HWND) -> u32 {
    let dpi = unsafe { windows::Win32::UI::HiDpi::GetDpiForWindow(h) }.max(96);
    (dpi * 26).div_ceil(96)
}
pub fn size_combo(h: HWND) {
    let height = row_height(h);
    unsafe {
        for index in [usize::MAX, 0] {
            SendDlgItemMessageW(
                h,
                WINDOWS,
                CB_SETITEMHEIGHT,
                WPARAM(index),
                LPARAM(height as isize),
            );
        }
    }
}

// CBS_HASSTRINGS retains the normal keyboard, type-ahead and accessibility
// behavior. Only the list row and the selected label are painted here.
pub fn window_label(item: &DRAWITEMSTRUCT, access: Access) {
    use windows::Win32::UI::Controls::{
        ODS_COMBOBOXEDIT, ODS_DISABLED, ODS_FOCUS, ODS_NOFOCUSRECT, ODS_SELECTED,
    };
    let colors = Palette::resolve(access);
    let dc = item.hDC;
    let selected = item.itemState.0 & ODS_SELECTED.0 != 0
        && (item.itemState.0 & ODS_COMBOBOXEDIT.0 == 0 || !access.effects);
    let disabled = item.itemState.0 & ODS_DISABLED.0 != 0;
    let mut rect = item.rcItem;
    unsafe {
        let saved = SaveDC(dc);
        if saved == 0 {
            return;
        }
        let (bg, ink) = if selected {
            (
                GetSysColor(COLOR_HIGHLIGHT),
                GetSysColor(COLOR_HIGHLIGHTTEXT),
            )
        } else if !access.effects {
            (GetSysColor(COLOR_WINDOW), GetSysColor(COLOR_WINDOWTEXT))
        } else if access.dark {
            (0x342e28, colors.ink)
        } else {
            (0xffffff, colors.ink)
        };
        SetDCBrushColor(dc, COLORREF(bg));
        FillRect(dc, &rect, HBRUSH(GetStockObject(DC_BRUSH).0));
        let index = item.itemID as usize;
        if item.itemID != u32::MAX {
            let length = SendMessageW(item.hwndItem, CB_GETLBTEXTLEN, Some(WPARAM(index)), None).0;
            // Strings are held in this dialog's own fixed-string combo.
            // No message pump or foreign call can replace a row in between.
            if (1..=65535).contains(&length) {
                let mut label = vec![0u16; length as usize + 1];
                let n = SendMessageW(
                    item.hwndItem,
                    CB_GETLBTEXT,
                    Some(WPARAM(index)),
                    Some(LPARAM(label.as_mut_ptr() as isize)),
                )
                .0;
                if n > 0 && n <= length {
                    SetBkMode(dc, TRANSPARENT);
                    SetTextColor(dc, COLORREF(if disabled { colors.muted } else { ink }));
                    let space = (rect.bottom - rect.top) / 4;
                    rect.left += space;
                    rect.right -= space;
                    DrawTextW(
                        dc,
                        &mut label[..n as usize],
                        &mut rect,
                        DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS | DT_NOPREFIX,
                    );
                }
            }
        }
        if item.itemState.0 & ODS_FOCUS.0 != 0 && item.itemState.0 & ODS_NOFOCUSRECT.0 == 0 {
            let _ = DrawFocusRect(dc, &item.rcItem);
        }
        let _ = RestoreDC(dc, saved);
    }
}
