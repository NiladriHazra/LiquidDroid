use crate::{
    lens::{HEIGHT, Sample, WIDTH},
    material::Button,
};
use windows::Win32::{
    Foundation::*,
    Graphics::{Gdi::*, Imaging::*},
    System::Com::{CLSCTX_INPROC_SERVER, CoCreateInstance},
    UI::{Controls::*, HiDpi::GetDpiForWindow, Shell::SHCreateMemStream},
};

// Decode only a horizontal slice of the original gallery art. The dialog's
// apartment is initialized before WM_INITDIALOG. No handles survive this call.
pub fn lagoon() -> Option<Sample> {
    let art = include_bytes!("../../../library/glass/assets/lagoon.jpg");
    unsafe {
        let factory: IWICImagingFactory =
            CoCreateInstance(&CLSID_WICImagingFactory, None, CLSCTX_INPROC_SERVER).ok()?;
        let stream = SHCreateMemStream(Some(art))?;
        let decoder = factory
            .CreateDecoderFromStream(&stream, std::ptr::null(), WICDecodeMetadataCacheOnDemand)
            .ok()?;
        let frame = decoder.GetFrame(0).ok()?;
        let pixels = WICConvertBitmapSource(&GUID_WICPixelFormat32bppBGR, &frame).ok()?;
        let crop = WICRect {
            X: 0,
            Y: 552,
            Width: WIDTH as i32,
            Height: HEIGHT as i32,
        };
        let mut source = vec![0; WIDTH * HEIGHT * 4];
        pixels
            .CopyPixels(&crop, (4 * WIDTH) as u32, &mut source)
            .ok()?;
        Some(Sample::new(source))
    }
}

#[test]
fn wic_decodes_the_embedded_lagoon_without_a_file_or_capture() {
    use windows::Win32::System::WinRT::{RO_INIT_SINGLETHREADED, RoInitialize, RoUninitialize};
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED).unwrap() };
    let sample = lagoon();
    unsafe { RoUninitialize() };
    let mut sample = sample.expect("Cannot read the packaged Lagoon image");
    let regular = sample.paint(0., 504, 74, false);
    sample.select(1., true, false);
    let clear = sample.paint(1., 504, 74, false);
    assert_ne!(regular.colors, clear.colors);
    // The strip contains bright and dark bands at both resting positions.
    assert!(clear.colors.iter().any(|c| c & 255 > 175));
    assert!(clear.colors.iter().any(|c| c & 255 < 75));
}

// Keep real AUTORADIOBUTTON semantics (arrow group, mnemonics, UIA).
// Only the appearance of the checked plate changes while effects are on.
pub(super) fn radio(draw: &NMCUSTOMDRAW, dialog: &super::Dialog) -> bool {
    if !dialog.access.effects || draw.dwDrawStage != CDDS_PREPAINT {
        return false;
    }
    let mut state = ODS_NOACCEL;
    if draw.uItemState.contains(CDIS_SHOWKEYBOARDCUES) {
        state = ODS_DEFAULT;
    }
    if draw.uItemState.contains(CDIS_SELECTED) {
        state.0 |= ODS_SELECTED.0;
    }
    if draw.uItemState.contains(CDIS_FOCUS) {
        state.0 |= ODS_FOCUS.0;
    }
    if draw.uItemState.contains(CDIS_HOT) {
        state.0 |= ODS_HOTLIGHT.0;
    }
    let item = DRAWITEMSTRUCT {
        CtlID: draw.hdr.idFrom as u32,
        hwndItem: draw.hdr.hwndFrom,
        itemState: state,
        hDC: draw.hdc,
        rcItem: draw.rc,
        ..Default::default()
    };
    paint(&item, Some(dialog));
    true
}

pub(super) fn paint(item: &DRAWITEMSTRUCT, dialog: Option<&super::Dialog>) {
    let id = item.CtlID as i32;
    let access = dialog.map(|d| d.access).unwrap_or_default();
    let colors = super::theme::Palette::resolve(access);
    let sample = dialog
        .and_then(|d| d.sample.as_ref())
        .filter(|_| id == super::SAMPLE);
    let effects = access.effects && (id != super::SAMPLE || sample.is_some());
    let radio = (super::FIRST..=super::LAST).contains(&id);
    let checked = radio && dialog.is_some_and(|d| d.option() as i32 == id - super::FIRST);
    let time = dialog.map_or(0., |d| d.start.elapsed().as_secs_f64());
    let dc = item.hDC;
    let mut r = item.rcItem;
    let mut title = [0u16; 128];
    let len = unsafe {
        windows::Win32::UI::WindowsAndMessaging::GetWindowTextW(item.hwndItem, &mut title)
    };
    let caption = String::from_utf16_lossy(&title[..len as usize]);
    let mut text = if item.CtlID == super::SAMPLE as u32 {
        "Sample unavailable"
    } else {
        &caption
    };
    let (w, h) = (r.right - r.left, r.bottom - r.top);
    let selected = item.itemState.0 & ODS_SELECTED.0 != 0;
    let disabled = item.itemState.0 & ODS_DISABLED.0 != 0;
    // The dialog owns the HDC for the duration of WM_DRAWITEM.
    unsafe {
        use windows::Win32::UI::WindowsAndMessaging::{
            SendMessageW, UISF_HIDEFOCUS, WM_QUERYUISTATE,
        };
        let old = SaveDC(dc);
        let focus = !disabled
            && item.itemState.0 & ODS_NOFOCUSRECT.0 == 0
            && (item.itemState.0 & ODS_FOCUS.0 != 0 || super::GetFocus() == item.hwndItem)
            && SendMessageW(item.hwndItem, WM_QUERYUISTATE, None, None).0 as u32 & UISF_HIDEFOCUS
                == 0;
        let mut ring = false;
        if effects
            && (1..=4096).contains(&w)
            && (1..=1024).contains(&h)
            && let Some(d) = dialog
        {
            let dpi = GetDpiForWindow(item.hwndItem);
            let hover = d.hovered == Some(item.hwndItem) || item.itemState.0 & ODS_HOTLIGHT.0 != 0;
            let bits = if let Some(sample) = sample {
                let image = sample.paint(time, w as usize, h as usize, selected);
                text = if sample.clear { "Clear" } else { "Regular" };
                r.left = item.rcItem.left + image.label_x - w / 7;
                r.right = item.rcItem.left + image.label_x + w / 7;
                let mut pixels = image.colors;
                round_artwork(&mut pixels, w as usize, h as usize, dpi, colors.face);
                pixels
            } else {
                ring = focus;
                Button {
                    width: w as usize,
                    height: h as usize,
                    dpi,
                    face: colors.face,
                    accent: colors.accent,
                    pressed: selected,
                    hovered: hover && !disabled,
                    primary: checked || (!disabled && matches!(id, super::PREVIEW | super::APPLY)),
                    focus: focus.then_some(colors.ink),
                }
                .paint(&d.light, time)
            };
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
                item.rcItem.left,
                item.rcItem.top,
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
            if sample.is_some() && effects && !disabled {
                COLORREF(0x00252220)
            } else {
                COLORREF(if disabled { colors.muted } else { colors.ink })
            },
        );
        if checked {
            let size = ((h * 2) / 5).max(5);
            let left = r.left + size;
            let top = (r.top + r.bottom - size) / 2;
            let badge = RECT {
                left,
                top,
                right: left + size,
                bottom: top + size,
            };
            let white = if access.dark { 0x281d10 } else { 0xffffff };
            let ink = if access.dark { 0xf9d597 } else { 0xaf5000 };
            SelectObject(dc, GetStockObject(NULL_PEN));
            SelectObject(dc, GetStockObject(DC_BRUSH));
            SetDCBrushColor(dc, COLORREF(ink));
            let _ = Ellipse(dc, badge.left, badge.top, badge.right, badge.bottom);
            let inset = (size / 3).max(1);
            SetDCBrushColor(dc, COLORREF(white));
            let _ = Ellipse(
                dc,
                left + inset,
                top + inset,
                left + size - inset,
                top + size - inset,
            );
        }
        DrawTextW(
            dc,
            &mut text.encode_utf16().collect::<Vec<_>>(),
            &mut r,
            DT_CENTER
                | DT_VCENTER
                | DT_SINGLELINE
                | if item.itemState.0 & ODS_NOACCEL.0 != 0 {
                    DT_HIDEPREFIX
                } else {
                    DT_LEFT
                },
        );
        if focus && !ring {
            let _ = InflateRect(&mut r, -3, -3);
            let _ = DrawFocusRect(dc, &r);
        }
        let _ = RestoreDC(dc, old);
    }
}

// Coverage is needed only at the corners. Leave the sampled center untouched.
fn round_artwork(pixels: &mut [u32], w: usize, h: usize, dpi: u32, face: u32) {
    let radius = (dpi as usize / 6).min(w / 2).min(h / 2);
    let face = face.swap_bytes() >> 8;
    for y in 0..radius {
        for x in 0..radius {
            let dx = (radius - x) as f32 - 0.5;
            let dy = (radius - y) as f32 - 0.5;
            let coverage = (radius as f32 + 0.5 - (dx * dx + dy * dy).sqrt()).clamp(0., 1.);
            if coverage >= 1. {
                continue;
            }
            for row in [y, h - y - 1] {
                for col in [x, w - x - 1] {
                    let p = &mut pixels[row * w + col];
                    let mut out = 0;
                    for k in [0, 8, 16] {
                        let a = ((face >> k) & 255) as f32;
                        let b = ((*p >> k) & 255) as f32;
                        out |= ((a + (b - a) * coverage).round() as u32) << k;
                    }
                    *p = out;
                }
            }
        }
    }
}
