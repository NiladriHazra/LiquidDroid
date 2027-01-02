// SPDX-License-Identifier: GPL-3.0-only
//! Hosted preview regression. Dispatch into our own handler using actual painted
//! hit regions. No SendInput, global shortcuts, message injection or pixel reads.
use super::*;
use crate::input::Grab;
use crate::win::Button;
use smooth_core::config::Theme;
use std::env;
use windows::Win32::UI::HiDpi::*;
use windows::Win32::UI::Input::KeyboardAndMouse::{VK_ESCAPE, VK_TAB};

fn target(a: &App, name: &str, matches: impl Fn(&crate::ui::Spot) -> bool) -> (usize, Slot, Place, i32, i32) {
    let slots = match a.front() {
        Some(front) => vec![front],
        None => a
            .screens
            .iter()
            .enumerate()
            .flat_map(|(i, screen)| screen.bar.iter().map(move |(island, _)| (i, Slot::Bar(*island))))
            .collect(),
    };
    for (n, slot) in slots {
        let screen = &a.screens[n];
        let surface = screen.surface(slot).unwrap();
        for place in surface.page.order() {
            let (spot, r) = screen.spot(slot, place).unwrap();
            if matches(spot) {
                let (x, y, _) = screen.on_desktop(r.center_point(), r);
                let (u, v) = screen.desktop_point(x, y);
                assert_eq!(screen.hit(&a.st, u, v), Some((slot, Some(place))), "{name} at {r:?}");
                return (n, slot, place, x, y);
            }
        }
    }
    panic!("missing {name} on {:?}", a.panel());
}

fn click(a: &mut App, name: &str, matches: impl Fn(&crate::ui::Spot) -> bool) {
    let (n, slot, place, x, y) = target(a, name, matches);
    let w = a.screens[n].input;
    a.input(Ev::Move(w, x, y));
    assert_eq!(a.hover, Some((w, slot, Some(place))), "{name}");
    a.input(Ev::Press(w, Button::Left, x, y));
    assert!(matches!(a.grab, Grab::Press { .. }), "{name}");
    a.input(Ev::Release(w, Button::Left, x, y));
    assert!(matches!(a.grab, Grab::None));
    a.settle();
    println!("Verified hit, hover, press and release for {name}.");
}

fn drag_sheet(a: &mut App) {
    let (n, slot) = a.front().unwrap();
    assert_eq!(slot, Slot::Sheet);
    let screen = &a.screens[n];
    let (w, r) = (screen.input, screen.surface(slot).unwrap().rect);
    let (x, y, _) = screen.on_desktop((r.cx(), r.y + 36.), r);
    a.input(Ev::Move(w, x, y));
    a.input(Ev::Press(w, Button::Left, x, y));
    assert!(matches!(a.grab, Grab::Sheet(..)));
    // Intermediate positions and both extremes. Keep timing distinct from
    // composition submission and display latency measured by the visual fixture.
    let mut cost = vec![];
    let mut moved = false;
    for by in (0i32..=48).chain((0..48).rev()).chain(-48..=0) {
        let d = if by.abs() == 48 { by * 100 } else { by * 4 };
        let start = Instant::now();
        a.input(Ev::Move(w, x + d, y + d));
        cost.push(start.elapsed().as_micros());
        let s = &a.screens[n];
        let at = s.surface(slot).unwrap().rect;
        moved |= at != r;
        assert!(
            at.x >= 0. && at.y >= 0. && at.right() <= s.ctx.w + 0.5 && at.bottom() <= s.ctx.h + 0.5,
            "{at:?}"
        );
    }
    a.input(Ev::Release(w, Button::Left, x, y));
    assert!(matches!(a.grab, Grab::None));
    let s = &a.screens[n];
    assert!(moved || (s.ctx.w - r.w < 32. && s.ctx.h - r.h < 104.));
    let back = s.surface(slot).unwrap().rect;
    assert!((r.x - back.x).abs() <= 1. && (r.y - back.y).abs() <= 1.);
    cost.sort_unstable();
    let n = cost.len();
    println!(
        "Settings drag in-process dispatch including visual updates, {n} events in us. p50 {} p95 {} max {}.",
        cost[(n - 1) / 2],
        cost[(95 * n).div_ceil(100) - 1],
        cost[n - 1]
    );
}

#[test]
#[ignore = "isolated GitHub-hosted Windows preview"]
fn hosted_preview() -> Result<()> {
    assert_eq!(env::var("GITHUB_ACTIONS").as_deref(), Ok("true"));
    assert_eq!(env::var("RUNNER_ENVIRONMENT").as_deref(), Ok("github-hosted"));
    let home = util::data_dir();
    let temp = PathBuf::from(env::var_os("RUNNER_TEMP").unwrap());
    assert!(temp.is_absolute() && home.parent() == Some(temp.as_path()) && !home.exists());
    assert!(env::var_os("LIQUIDDROID_SHELL_HOME").is_some());
    let _ = unsafe { SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2) };
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED)? };
    let _queue = unsafe {
        CreateDispatcherQueueController(DispatcherQueueOptions {
            dwSize: size_of::<DispatcherQueueOptions>() as u32,
            threadType: DQTYPE_THREAD_CURRENT,
            apartmentType: DQTAT_COM_STA,
        })?
    };
    unsafe { windows::Win32::System::Ole::OleInitialize(None)? };
    let mut a = App::new(Run {
        trial: true,
        hands_off: true,
        screens: 0,
    })?;
    a.settle();
    assert!(!a.st.replacing);
    a.take_keys();
    assert!(!a.owns_keys() && !keys::active());
    for flag in [
        &keys::WIN_ONLY, &keys::WIN, &keys::THEIR_START, &keys::ALT_TAB, &keys::SAME_APP,
        &keys::VOLUME, &keys::CLIPS, &keys::SEARCH, &keys::NOTES, &keys::LOCKS,
    ] {
        assert!(!flag.load(Relaxed));
    }
    a.message(Msg::Key(keys::Key::Quick));
    assert!(a.panel().is_none(), "queued replacement key leaked into preview");
    println!("Verified preview flags and rejection of stale replacement keys.");
    // Pass a test callback. Never invoke a real command, even on failure.
    assert!(!a.explorer_command("Run", || false));
    eprintln!("Verified hands-off Explorer dispatch refusal.");
    assert!(a.panel().is_none());
    click(&mut a, "Quick settings", |s| {
        matches!(s.act, Act::Toggle(What::Quick(Quick::Main)))
    });
    assert_eq!(a.panel(), Some(&What::Quick(Quick::Main)));
    a.input(Ev::Key(VK_TAB.0));
    assert!(a.focus.is_some());
    a.input(Ev::Key(VK_ESCAPE.0));
    a.settle();
    assert!(a.panel().is_none() && a.focus.is_none());
    click(&mut a, "Quick settings again", |s| {
        matches!(s.act, Act::Toggle(What::Quick(Quick::Main)))
    });
    click(&mut a, "Settings", |s| {
        matches!(s.act, Act::Open(What::Settings(Page::General)))
    });
    click(&mut a, "Appearance", |s| {
        matches!(s.act, Act::Open(What::Settings(Page::Look)))
    });
    assert_eq!(a.panel(), Some(&What::Settings(Page::Look)));
    drag_sheet(&mut a);
    if a.st.contrast.is_none() {
        for (name, theme) in [("Dark", Theme::Dark), ("Light", Theme::Light)] {
            click(&mut a, name, |s| s.label == tr(name) && matches!(s.act, Act::Set(_)));
            assert_eq!(a.st.cfg.look.theme, theme);
            assert_eq!(a.st.pal.dark, theme == Theme::Dark);
        }
    }
    click(&mut a, "Close", |s| matches!(s.act, Act::Close));
    assert!(a.panel().is_none());
    click(&mut a, "Start", |s| matches!(s.act, Act::Toggle(What::Start)));
    assert_eq!(a.panel(), Some(&What::Start));
    // No query submission, app launch or system action.
    a.input(Ev::Key(VK_ESCAPE.0));
    a.settle();
    assert!(a.panel().is_none() && !a.st.replacing);
    a.leave();
    assert!(file(CONFIG).is_file());
    assert_eq!(Config::load(&file(CONFIG)).look, a.st.cfg.look);
    assert!(!home.join("taskbar.txt").exists());
    Ok(())
}

#[test]
fn keyboard_requires_a_confirmed_usable_replacement_session() {
    let preview = Run { trial: true, ..Run::default() };
    let check = Run { hands_off: true, ..Run::default() };
    for replacing in [true, false] {
        for failures in [0, GIVE_BACK - 1, GIVE_BACK, GIVE_BACK + 1] {
            assert!(!preview.permits_keys(replacing, failures));
            assert!(!check.permits_keys(replacing, failures));
            assert_eq!(Run::default().permits_keys(replacing, failures), replacing && failures < GIVE_BACK);
        }
    }
}
