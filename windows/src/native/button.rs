use crate::{
    lens::{HEIGHT, Sample, WIDTH},
    material::{Button, Light},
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

pub fn paint(
    item: &DRAWITEMSTRUCT,
    light: &Light,
    time: f64,
    effects: bool,
    sample: Option<&Sample>,
) {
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
        let old = SaveDC(dc);
        if effects && !disabled && (1..=4096).contains(&w) && (1..=1024).contains(&h) {
            let bits = if let Some(sample) = sample {
                let image = sample.paint(time, w as usize, h as usize, selected);
                text = if sample.clear { "Clear" } else { "Regular" };
                r.left = item.rcItem.left + image.label_x - w / 7;
                r.right = item.rcItem.left + image.label_x + w / 7;
                image.colors
            } else {
                Button {
                    width: w as usize,
                    height: h as usize,
                    dpi: GetDpiForWindow(item.hwndItem),
                    face: GetSysColor(COLOR_BTNFACE),
                    accent: GetSysColor(COLOR_HIGHLIGHT),
                    pressed: selected,
                    primary: item.CtlID != super::TRIAL as u32,
                }
                .paint(light, time)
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
                COLORREF(GetSysColor(if disabled {
                    COLOR_GRAYTEXT
                } else {
                    COLOR_BTNTEXT
                }))
            },
        );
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
        if item.itemState.0 & ODS_FOCUS.0 != 0 && item.itemState.0 & ODS_NOFOCUSRECT.0 == 0 {
            let _ = InflateRect(&mut r, -3, -3);
            let _ = DrawFocusRect(dc, &r);
        }
        let _ = RestoreDC(dc, old);
    }
}
