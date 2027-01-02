//! Test build only. Render this dialog and its children into a new memory
//! bitmap via WM_PRINT. No screen DC, desktop pixels or other windows.
use super::*;
use windows::Win32::Graphics::Gdi::*;

fn print_client(h: HWND, name: &str) -> Result<(), String> {
    let mut r = RECT::default();
    unsafe { GetClientRect(h, &mut r) }.map_err(|e| e.to_string())?;
    let (w, height) = (r.right, r.bottom);
    if !(100..=4096).contains(&w) || !(100..=4096).contains(&height) {
        return Err("Unexpected dialog size".into());
    }
    let size = (w * height * 4) as u32;
    let info = BITMAPINFO {
        bmiHeader: BITMAPINFOHEADER {
            biSize: 40,
            biWidth: w,
            biHeight: -height,
            biPlanes: 1,
            biBitCount: 32,
            biCompression: BI_RGB.0,
            biSizeImage: size,
            ..Default::default()
        },
        ..Default::default()
    };
    let mut pixels = std::ptr::null_mut();
    // Initialize all bytes first. Only the app's own client is asked to paint.
    let bytes = unsafe {
        let mut frame = RECT::default();
        GetWindowRect(h, &mut frame).map_err(|e| e.to_string())?;
        let mut origin = POINT::default();
        ClientToScreen(h, &mut origin)
            .ok()
            .map_err(|e| e.to_string())?;
        let bitmap = CreateDIBSection(None, &info, DIB_RGB_COLORS, &mut pixels, None, 0)
            .map_err(|e| e.to_string())?;
        let dc = CreateCompatibleDC(None);
        if dc.is_invalid() {
            let _ = DeleteObject(bitmap.into());
            return Err("Memory DC allocation failed".into());
        }
        std::ptr::write_bytes(pixels.cast::<u8>(), 0, size as usize);
        let previous = SelectObject(dc, bitmap.into());
        FillRect(dc, &r, GetSysColorBrush(COLOR_BTNFACE));
        // Background erasure uses client coordinates. DefWindowProc then
        // offsets child printing by the non-client frame during WM_PRINT.
        // Erase the entire buffer before changing the viewport origin.
        SendMessageW(h, WM_ERASEBKGND, Some(WPARAM(dc.0 as usize)), None);
        let _ = SetViewportOrgEx(dc, frame.left - origin.x, frame.top - origin.y, None);
        SendMessageW(
            h,
            WM_PRINT,
            Some(WPARAM(dc.0 as usize)),
            Some(LPARAM(
                (PRF_CLIENT | PRF_ERASEBKGND | PRF_CHILDREN) as isize,
            )),
        );
        let _ = GdiFlush();
        SelectObject(dc, previous);
        let data = std::slice::from_raw_parts(pixels.cast::<u8>(), size as usize).to_vec();
        let _ = DeleteObject(bitmap.into());
        let _ = DeleteDC(dc);
        data
    };
    if matches!(name, "regular" | "dark" | "expanded") {
        let colors = DIALOG.with(|c| theme::Palette::resolve(c.borrow().as_ref().unwrap().access));
        let [r, g, b, _] = colors.face.to_le_bytes();
        let corner = &bytes[bytes.len() - 4..];
        if corner[..3] != [b, g, r] {
            return Err("Client background did not reach the final pixel".into());
        }
    }
    // A dark contrast theme can invert both the face and the lettering.
    // Compare the print with the same system brush used to initialize it.
    let [r, g, b, _] = unsafe { GetSysColor(COLOR_BTNFACE) }.to_le_bytes();
    let painted = bytes
        .as_chunks::<4>()
        .0
        .iter()
        .filter(|p| p[0].abs_diff(b).max(p[1].abs_diff(g)).max(p[2].abs_diff(r)) > 48)
        .count();
    if painted < (size as usize / 800).max(150) {
        return Err("WM_PRINT did not paint the dialog".into());
    }
    let mut bmp = b"BM".to_vec();
    for i in [
        54 + size,
        0,
        54,
        40,
        w as u32,
        (-height) as u32,
        1 | (32 << 16),
        0,
        size,
        0,
        0,
        0,
        0,
    ] {
        bmp.extend(i.to_le_bytes());
    }
    bmp.extend(bytes);
    std::fs::write(format!("target/dialog/{name}.bmp"), bmp).map_err(|e| e.to_string())
}

fn render(h: HWND) -> Result<(), String> {
    std::fs::create_dir_all("target/dialog").map_err(|e| e.to_string())?;
    DIALOG.with(|cell| {
        let state = cell.borrow();
        let d = state.as_ref().ok_or("No dialog")?;
        if !d.probe
            || d.hwnd != h
            || d.targets.len() != 1
            || d.targets[0].0.handle() != h
            || d.sample.is_none()
        {
            return Err("Proof must use the test dialog alone");
        }
        Ok(())
    })?;
    unsafe {
        let first = GetDlgItem(Some(h), FIRST).map_err(|e| e.to_string())?;
        let next = GetNextDlgGroupItem(h, Some(first), false).map_err(|e| e.to_string())?;
        if GetDlgCtrlID(next) != FIRST + 1 {
            return Err("Broken material radio group".into());
        }
        let next = GetNextDlgTabItem(h, Some(first), false).map_err(|e| e.to_string())?;
        if GetDlgCtrlID(next) != TRIAL
            && IsDlgButtonChecked(h, FIRST) == BST_CHECKED.0
            && DIALOG.with(|c| c.borrow().as_ref().unwrap().access.effects)
        {
            return Err("Broken tab navigation".into());
        }
    }
    print_client(h, "system")?;
    for effects in [true, false] {
        DIALOG.with(|cell| {
            let mut state = cell.borrow_mut();
            let d = state.as_mut().unwrap();
            d.access = Access {
                effects,
                animate: false,
                dark: false,
            };
            note(h, READY);
            d.update();
        });
        if effects {
            print_client(h, "regular")?;
            DIALOG.with(|c| c.borrow_mut().as_mut().unwrap().access.dark = true);
            print_client(h, "dark")?;
            DIALOG.with(|c| c.borrow_mut().as_mut().unwrap().access.dark = false);

            message(h, LAST, BM_CLICK, 0);
            message(h, SAMPLE, BM_CLICK, 0);
            print_client(h, "clear")?;
            resize_probe(h)?;
            drag_probe(h)?;
        } else {
            print_client(h, "effects-off")?;
        }
    }
    Ok(())
}
pub(super) fn run_on_timer(h: HWND) {
    let result = render(h);
    unsafe {
        let _ = EndDialog(h, 1);
    }
    RESULT.with(|r| r.replace(Some(result)));
}
thread_local! { static RESULT: RefCell<Option<Result<(), String>>> = const{ RefCell::new(None) }; }
#[test]
fn print_only_the_native_dialog_and_its_controls() {
    super::run(true).unwrap();
    RESULT
        .with(|r| r.take().expect("No proof rendered"))
        .unwrap();
    assert_ne!(
        std::fs::read("target/dialog/regular.bmp").unwrap(),
        std::fs::read("target/dialog/clear.bmp").unwrap()
    );
}

// Drive only the test dialog. Verify both the expanded layout and exact
// round trip, even on a fractional-scale runner.
fn resize_probe(h: HWND) -> Result<(), String> {
    let bounds = |window| {
        let mut rect = RECT::default();
        unsafe { GetWindowRect(window, &mut rect) }.map_err(|e| e.to_string())?;
        Ok::<_, String>(rect)
    };
    let outer = bounds(h)?;
    let lens = unsafe { GetDlgItem(Some(h), SAMPLE) }.map_err(|e| e.to_string())?;
    let start = bounds(lens)?;
    let list = unsafe { GetDlgItem(Some(h), WINDOWS) }.map_err(|e| e.to_string())?;
    let list_height = || {
        let mut r = RECT::default();
        unsafe {
            SendMessageW(
                list,
                CB_GETDROPPEDCONTROLRECT,
                None,
                Some(LPARAM((&raw mut r) as isize)),
            )
        };
        r.bottom - r.top
    };
    let min = DIALOG.with(|c| {
        c.borrow()
            .as_ref()
            .unwrap()
            .layout
            .as_ref()
            .unwrap()
            .minimum(h)
    });
    let short = min.y - (outer.bottom - outer.top);
    for delta in [80, short, 0] {
        unsafe {
            SetWindowPos(
                h,
                None,
                0,
                0,
                outer.right - outer.left + delta.max(0),
                outer.bottom - outer.top + delta,
                SWP_NOZORDER | SWP_NOMOVE | SWP_NOACTIVATE,
            )
        }
        .map_err(|e| e.to_string())?;
        let end = bounds(lens)?;
        let field = bounds(list)?;
        if list_height() <= field.bottom - field.top {
            return Err("Resize collapsed the window list".into());
        }
        if delta < 0 {
            let mut client = RECT::default();
            let mut origin = POINT::default();
            unsafe {
                GetClientRect(h, &mut client).map_err(|e| e.to_string())?;
                ClientToScreen(h, &mut origin)
                    .ok()
                    .map_err(|e| e.to_string())?;
            }
            for id in (110..=136).chain([2]) {
                let child = unsafe { GetDlgItem(Some(h), id) }.map_err(|e| e.to_string())?;
                let r = bounds(child)?;
                if r.top < origin.y
                    || r.bottom > origin.y + client.bottom
                    || r.bottom <= r.top
                    || r.left < origin.x
                    || r.right > origin.x + client.right
                    || r.right <= r.left
                {
                    return Err(format!("Control {id} outside the compact client"));
                }
            }
            print_client(h, "compact")?;
        } else if delta == 0 {
            if end != start {
                return Err("Layout drift after restore".into());
            }
        } else {
            if end.right - end.left <= start.right - start.left
                || end.bottom - end.top <= start.bottom - start.top
            {
                return Err("Sample did not follow native resize".into());
            }
            print_client(h, "expanded")?;
        }
    }
    Ok(())
}

// Only the fixture's own child receives messages. Never move a real pointer.
fn drag_probe(h: HWND) -> Result<(), String> {
    unsafe {
        let lens = GetDlgItem(Some(h), SAMPLE).map_err(|e| e.to_string())?;
        let mut r = RECT::default();
        GetClientRect(lens, &mut r).map_err(|e| e.to_string())?;
        let input = |msg, down, x| {
            let point = LPARAM(((r.bottom / 2) << 16 | (r.right * x / 100)) as isize);
            SendMessageW(lens, msg, Some(WPARAM(down)), Some(point));
        };
        input(WM_LBUTTONDOWN, 1, 73);
        input(WM_MOUSEMOVE, 1, 50);
        print_client(h, "drag")?;
        input(WM_MOUSEMOVE, 1, 28);
        input(WM_LBUTTONUP, 0, 28);
        let clear = || DIALOG.with(|c| c.borrow().as_ref().unwrap().sample.as_ref().unwrap().clear);
        if clear() {
            return Err("Drag left failed".into());
        }
        input(WM_LBUTTONDOWN, 1, 28);
        input(WM_MOUSEMOVE, 1, 72);
        input(WM_CANCELMODE, 0, 0);
        if clear() {
            return Err("Cancelled drag changed sample".into());
        }
    }
    Ok(())
}
