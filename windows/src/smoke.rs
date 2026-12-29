//! Native smoke path for a disposable Windows runner. No global hotkeys,
//! appbar reservation, persistent settings, launch commands or capture.
use crate::{model::*, native::surfaces::Windows, paint::Resources, ui};
use windows::Win32::UI::WindowsAndMessaging::*;

pub fn run(path: Option<&String>) -> Result<(), String> {
    let map = |e: windows::core::Error| e.to_string();
    let mut host = Windows::new().map_err(map)?;
    let handles = host.handles;
    let (w, h) = host.layout(false).map_err(map)?;
    let mut fonts = Resources::load()?;
    let mut report = format!("Win32. Work area {w} x {h}. Scale {}.\n", host.scale);
    report.push_str(if crate::dynamics::using_blood() {
        "Dock motion: Blood.\n"
    } else {
        "Dock motion: Rust.\n"
    });
    for (mode, panel) in [
        (Experience::Windows, Panel::Quick),
        (Experience::Desktop, Panel::Center),
        (Experience::Windows, Panel::Settings),
    ] {
        let mut m = Model::new(
            w,
            h,
            Prefs {
                mode,
                follow: false,
                ..Prefs::default()
            },
        );
        m.open(Some(panel));
        m.time = 1.;
        for s in SURFACES {
            if s == Surface::Bar && !m.desktop() {
                continue;
            }
            let bounds = m.bounds(s);
            let frame = ui::draw(&mut fonts, &m, s, host.scale, false);
            if frame.hits.is_empty()
                || frame
                    .pixels
                    .data()
                    .as_chunks::<4>()
                    .0
                    .iter()
                    .all(|p| p[3] == 0)
            {
                return Err("Empty native drawing or missing controls".into());
            }
            host.present(s, bounds, &frame, false).map_err(map)?;
            let id = s as usize;
            let hwnd = handles[id];
            // SAFETY: this thread created, owns and destroys all handles in this test.
            unsafe {
                if !IsWindowVisible(hwnd).as_bool() {
                    return Err("Layered window was not presented".into());
                }
                let mut rect = Default::default();
                GetWindowRect(hwnd, &mut rect).map_err(map)?;
                if (rect.right - rect.left) as u32 != frame.pixels.width()
                    || (rect.bottom - rect.top) as u32 != frame.pixels.height()
                {
                    return Err("Layered surface dimensions differ from the backing pixels".into());
                }
                report.push_str(&format!(
                    "{mode:?} {s:?} {}x{} with {} targets\n",
                    frame.pixels.width(),
                    frame.pixels.height(),
                    frame.hits.len()
                ));
                host.hide(id);
                if IsWindowVisible(hwnd).as_bool() {
                    return Err("Native surface stayed visible".into());
                }
            }
        }
    }
    drop(host);
    // SAFETY: IsWindow can be called on invalid handles to check teardown.
    if handles
        .iter()
        .any(|&h| unsafe { IsWindow(Some(h)).as_bool() })
    {
        return Err("Native window remained after teardown".into());
    }
    report.push_str("All native surfaces destroyed.\n");
    if let Some(file) = path {
        std::fs::write(file, &report).map_err(|e| e.to_string())?;
    }
    print!("{report}");
    Ok(())
}
