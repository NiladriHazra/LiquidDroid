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
            scroll_probe(h)?;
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
            .compact_size(h)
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

// Exercise the real scrollbars and focus routing on the test HWND only.
// All coordinates come from this window, never from desktop imagery.
fn scroll_probe(h: HWND) -> Result<(), String> {
    let rect = |window| {
        let mut r = RECT::default();
        unsafe { GetWindowRect(window, &mut r) }.map_err(|e| e.to_string())?;
        Ok::<_, String>(r)
    };
    let outer = rect(h)?;
    let width = outer.right - outer.left;
    let resize = |w, height| {
        unsafe {
            SetWindowPos(
                h,
                None,
                0,
                0,
                w,
                height,
                SWP_NOZORDER | SWP_NOMOVE | SWP_NOACTIVATE,
            )
        }
        .map_err(|e| e.to_string())
    };
    let scroll = |cmd: SCROLLBAR_COMMAND| unsafe {
        SendMessageW(h, WM_VSCROLL, Some(WPARAM(cmd.0 as usize)), None);
    };
    let focus = |id| -> Result<(), String> {
        let child = unsafe { GetDlgItem(Some(h), id) }.map_err(|e| e.to_string())?;
        unsafe {
            SendMessageW(
                h,
                WM_NEXTDLGCTL,
                Some(WPARAM(child.0 as usize)),
                Some(LPARAM(1)),
            );
            let mut msg = MSG::default();
            while PeekMessageW(&mut msg, Some(h), layout::REVEAL, layout::REVEAL, PM_REMOVE)
                .as_bool()
            {
                DispatchMessageW(&msg);
            }
            if GetFocus() != child {
                return Err(format!("Control {id} did not receive focus"));
            }
        }
        let r = rect(child)?;
        let mut client = RECT::default();
        let mut origin = POINT::default();
        unsafe {
            GetClientRect(h, &mut client).map_err(|e| e.to_string())?;
            ClientToScreen(h, &mut origin)
                .ok()
                .map_err(|e| e.to_string())?;
        }
        if r.left < origin.x
            || r.top < origin.y
            || r.right > origin.x + client.right
            || r.bottom > origin.y + client.bottom
        {
            return Err(format!(
                "Focused control {id} lies outside the scrolled client"
            ));
        }
        Ok(())
    };
    let bars = || unsafe { GetWindowLongW(h, GWL_STYLE) as u32 & (WS_HSCROLL.0 | WS_VSCROLL.0) };
    let lens = unsafe { GetDlgItem(Some(h), SAMPLE) }.map_err(|e| e.to_string())?;
    let start = rect(lens)?;
    let dpi = unsafe { windows::Win32::UI::HiDpi::GetDpiForWindow(h) } as i32;
    resize(width, 501 * dpi / 96)?;
    if bars() != WS_VSCROLL.0 {
        return Err("Expected only a vertical scrollbar".into());
    }
    scroll(SB_TOP);
    let top = rect(lens)?;
    print_client(h, "short")?;
    scroll(SB_LINEDOWN);
    let mid = rect(lens)?;
    print_client(h, "short-scroll")?;
    scroll(SB_PAGEDOWN);
    if mid.top >= top.top || rect(lens)?.top >= mid.top {
        return Err("Line and page did not scroll".into());
    }
    // These are synchronous test-build calls on our own HWND. Dispatch
    // includes any Win32 layout work. Repaint services only invalid regions.
    let mut report = String::from("step,dispatch_ns,repaint_ns\n");
    for i in 0..36 {
        let begin = Instant::now();
        scroll(if i % 2 == 0 { SB_TOP } else { SB_BOTTOM });
        let dispatch = begin.elapsed().as_nanos();
        let begin = Instant::now();
        unsafe { RedrawWindow(Some(h), None, None, RDW_UPDATENOW | RDW_ALLCHILDREN) }
            .ok()
            .map_err(|e| e.to_string())?;
        let paint = begin.elapsed().as_nanos();
        if i >= 6 {
            use std::fmt::Write;
            writeln!(report, "{},{dispatch},{paint}", i - 5).unwrap();
        }
    }
    let name = if cfg!(debug_assertions) {
        "target/dialog/scroll.csv"
    } else {
        "target/dialog/scroll-release.csv"
    };
    std::fs::write(name, report).map_err(|e| e.to_string())?;
    scroll(SB_TOP);
    if rect(lens)? != top {
        return Err("Scroll drift".into());
    }
    // Direct focus messages don't turn on Tab cues. Request them on
    // our own dialog and verify the painted ring as well as GetFocus().
    let cues = |action: u32| unsafe {
        SendMessageW(
            h,
            WM_CHANGEUISTATE,
            Some(WPARAM(((UISF_HIDEFOCUS << 16) | action) as usize)),
            None,
        );
    };
    let hidden = unsafe { SendMessageW(h, WM_QUERYUISTATE, None, None).0 as u32 & UISF_HIDEFOCUS };
    cues(UIS_CLEAR);
    focus(2)?;
    print_client(h, "short-close")?;
    let close = unsafe { GetDlgItem(Some(h), 2) }.map_err(|e| e.to_string())?;
    let r = rect(close)?;
    let mut client = RECT::default();
    let mut origin = POINT::default();
    unsafe {
        GetClientRect(h, &mut client).map_err(|e| e.to_string())?;
        ClientToScreen(h, &mut origin)
            .ok()
            .map_err(|e| e.to_string())?;
    }
    let y = r.top - origin.y + 5 * dpi / 192;
    let x = (r.left + r.right) / 2 - origin.x;
    let offset = 54 + 4 * (y * client.right + x) as usize;
    let bytes = std::fs::read("target/dialog/short-close.bmp").map_err(|e| e.to_string())?;
    let color = DIALOG.with(|c| theme::Palette::resolve(c.borrow().as_ref().unwrap().access).ink);
    let [red, green, blue, _] = color.to_le_bytes();
    if bytes.get(offset..offset + 3) != Some(&[blue, green, red][..]) {
        return Err("The keyboard focus ring is missing from Close".into());
    }
    // Only the control's hover and down states change. Never dispatch
    // a command, move the pointer or disturb another application.
    unsafe {
        SendMessageW(close, WM_MOUSEMOVE, None, Some(LPARAM(8 | (8 << 16))));
        print_client(h, "short-hover")?;
        SendMessageW(close, BM_SETSTATE, Some(WPARAM(1)), None);
        print_client(h, "short-press")?;
        SendMessageW(close, BM_SETSTATE, Some(WPARAM(0)), None);
        SendMessageW(
            close,
            windows::Win32::UI::Controls::WM_MOUSELEAVE,
            None,
            None,
        );
    }
    resize(440 * dpi / 96, 335 * dpi / 96)?;
    if bars() != (WS_HSCROLL.0 | WS_VSCROLL.0) {
        return Err("Expected both scrollbars".into());
    }
    for id in [PREVIEW, 2, REFRESH, FIRST, LAST, 2] {
        focus(id)?;
    }
    print_client(h, "narrow-close")?;
    if hidden != 0 {
        cues(UIS_SET);
    }
    resize(width, outer.bottom - outer.top)?;
    if bars() != 0 || rect(lens)? != start {
        return Err("Restoring left the client scrolled".into());
    }
    focus(SAMPLE)?;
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
        print_client(h, "contact")?;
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
        print_client(h, "peak")?;
        input(WM_MOUSEMOVE, 1, 55);
        print_client(h, "reverse")?;
        input(WM_CANCELMODE, 0, 0);
        print_client(h, "cancel")?;
        if clear() {
            return Err("Cancelled drag changed sample".into());
        }
        input(WM_LBUTTONDOWN, 1, 28);
        input(WM_MOUSEMOVE, 1, 72);
        // The DPI and work-area handlers use this same cancellation path.
        pointer::cancel_drag(h);
        if clear() || windows::Win32::UI::Input::KeyboardAndMouse::GetCapture() == lens {
            return Err("Monitor reflow left the sample dragging".into());
        }
    }
    Ok(())
}
