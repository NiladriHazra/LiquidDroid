//! Desktop fixture. Only the Windows host is allowed to execute system commands.
use crate::{model::*, optics, paint::*, ui, wallpaper};
use std::time::Instant;

fn fixture(w: f32, h: f32, panel: Option<Panel>) -> Model {
    let mut m = Model::new(
        w,
        h,
        Prefs {
            mode: Experience::Desktop,
            follow: false,
            ..Prefs::default()
        },
    );
    m.status = Status {
        active: "File Explorer".into(),
        clock: "Mon 28 Dec   9:41 AM".into(),
        day: "28".into(),
        month: "December".into(),
        weekday: "MON".into(),
        battery: Some(84),
        network: Some("Home Wi-Fi".into()),
        volume: Some((68, false)),
        media: Some(Media {
            title: "Open Sea".into(),
            artist: "Local player".into(),
            playing: true,
        }),
    };
    for name in [
        "Projects — File Explorer",
        "Notes — Notepad",
        "Terminal",
        "Calculator",
    ] {
        m.tasks.push(Task {
            title: name.into(),
            handle: 0,
            pid: 0,
            maximized: false,
        });
    }
    m.open(panel);
    m.settle();
    m.backdrop = Some(0);
    m
}
fn frames(f: &mut Resources, m: &Model, scale: f32) -> [Option<Frame>; 3] {
    SURFACES.map(|s| match s {
        Surface::Bar if !m.desktop() => None,
        Surface::Pop if m.visible_panel().is_none() => None,
        Surface::Dock if !m.dock_visible() => None,
        _ => Some(ui::draw(f, m, s, scale, true)),
    })
}
fn backdrop(option: Option<&str>, w: u32, h: u32) -> Result<tiny_skia::Pixmap, String> {
    let path =
        std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../library/glass/assets/lagoon.jpg");
    match option {
        Some("tidal") => Ok(wallpaper::render(0, w, h)),
        Some("saffron") => Ok(wallpaper::render(1, w, h)),
        Some("iris") => Ok(wallpaper::render(2, w, h)),
        Some(file) => optics::photo(std::path::Path::new(file), w, h, 0.5),
        None if path.is_file() => optics::photo(&path, w, h, 0.27),
        None => Ok(wallpaper::render(0, w, h)),
    }
}
pub fn snapshot(path: &str, view: &str, source: Option<&str>) -> Result<(), String> {
    let panel = match view {
        "search" => Some(Panel::Search),
        "settings" => Some(Panel::Settings),
        "windows" => Some(Panel::Windows),
        "wallpaper" => Some(Panel::Wallpaper),
        "dock" => Some(Panel::Dock),
        "desktop" | "compact" | "compact-dark" => None,
        "quick" => Some(Panel::Quick),
        "modes" => Some(Panel::Settings),
        "system" => Some(Panel::System),
        "appearance" => Some(Panel::Preferences),
        "enter" | "exit" | "press" => Some(Panel::Center),
        "motion" => return motion_preview(path, source),
        "center" | "dark" => Some(Panel::Center),
        "edit" => Some(Panel::Edit),
        _ => return Err(format!("Unknown view: {view}")),
    };
    let mut m = fixture(1280., 800., panel);
    let mut f = Resources::load()?;
    let bg = backdrop(source, 2560, 1600)?;
    m.prefs.light = !matches!(view, "dark" | "compact-dark");
    if matches!(
        view,
        "quick" | "modes" | "compact" | "compact-dark" | "system"
    ) {
        m.prefs.mode = Experience::Windows;
    }
    f.source(Some(optics::Field::new(&bg, m.w)), None);
    let w = m.bounds(Surface::Dock).w;
    m.aim(Some((w / 2. - 63., 100.)));
    m.time = 2.;
    match view {
        "enter" => {
            m.open(None);
            m.settle();
            m.open(Some(Panel::Center));
            m.time += 0.078;
        }
        "exit" => {
            m.open(None);
            m.time += 0.061;
        }
        "press" => {
            m.press(
                Surface::Pop,
                (
                    area(16., 12., 160., 51.),
                    Action::System("ms-settings:network-wifi"),
                ),
            );
            m.time += 0.13;
        }
        _ => (),
    }
    let pixels = ui::composite(&bg, &frames(&mut f, &m, 2.), &m, 2.);
    pixels.save_png(path).map_err(|e| e.to_string())
}
pub fn benchmark(file: Option<&String>) -> Result<(), String> {
    let mut report = String::new();
    let mut m = fixture(1440., 900., Some(Panel::Center));
    let mut f = Resources::load()?;
    f.source(
        Some(optics::Field::new(&backdrop(None, 1440, 900)?, m.w)),
        None,
    );
    for s in [Surface::Dock, Surface::Pop] {
        let mut times = Vec::new();
        for i in 0..330 {
            m.time = i as f64 / 60.;
            m.aim(Some(((i % 150) as f32 * 5. + 32., 120.)));
            let then = Instant::now();
            std::hint::black_box(ui::draw(&mut f, &m, s, 1., true));
            if i >= 30 {
                times.push(then.elapsed().as_secs_f64() * 1000.);
            }
        }
        times.sort_by(f64::total_cmp);
        let line = format!(
            "{s:?} CPU draw 1x, 300 samples: median {:.3} ms, p95 {:.3} ms",
            times[149], times[284]
        );
        println!("{line}");
        report.push_str(&line);
        report.push('\n');
    }
    if let Some(path) = file {
        std::fs::write(path, report).map_err(|e| e.to_string())?;
    }
    Ok(())
}

#[cfg(feature = "preview")]
pub fn interactive(smoke: bool) -> Result<(), String> {
    use minifb::{InputCallback, Key, KeyRepeat, MouseButton, MouseMode, Window, WindowOptions};
    use std::{cell::RefCell, rc::Rc};
    struct Text(Rc<RefCell<Vec<char>>>);
    impl InputCallback for Text {
        fn add_char(&mut self, n: u32) {
            if let Some(c) = char::from_u32(n)
                && !c.is_control()
            {
                self.0.borrow_mut().push(c);
            }
        }
    }
    let mut window = Window::new(
        "LiquidDroid   •   Windows preview   •   Simulated system controls",
        1120,
        700,
        WindowOptions::default(),
    )
    .map_err(|e| e.to_string())?;
    window.set_target_fps(60);
    let chars = Rc::new(RefCell::new(vec![]));
    window.set_input_callback(Box::new(Text(chars.clone())));
    let mut m = fixture(1120., 700., Some(Panel::Quick));
    m.prefs.mode = Experience::Windows;
    m.sync_access(Accessibility::default());
    let mut f = Resources::load()?;
    let mut bg = backdrop(None, 1120, 700)?;
    f.source(Some(optics::Field::new(&bg, m.w)), None);
    let mut layers = frames(&mut f, &m, 1.);
    let mut buffer = vec![0u32; 1120 * 700];
    let mut pressed = false;
    let mut drag: Option<Hit> = None;
    let start = Instant::now();
    let mut dirty = true;
    let mut was_moving = false;
    let mut had_note = false;
    let mut count = 0;
    while window.is_open() {
        if smoke {
            if count == 36 {
                return Ok(());
            }
            if count == 3 {
                m.act(Action::Mode(Experience::Desktop), 0);
                dirty = true;
            }
            if count == 8 {
                m.open(Some(Panel::Search));
                m.type_char('p');
                dirty = true;
            }
            if count == 15 {
                m.open(Some(Panel::Settings));
                dirty = true;
            }
            if count == 25 {
                m.open(None);
                dirty = true;
            }
            count += 1;
        }
        m.time = start.elapsed().as_secs_f64();
        let (x, y) = window
            .get_mouse_pos(MouseMode::Discard)
            .unwrap_or((-1., -1.));
        let mut over = None;
        let mut dock_point = None;
        let mut inside = false;
        let mut source = Surface::Bar;
        for s in SURFACES.into_iter().rev() {
            let b = m.bounds(s);
            if b.contains(x, y)
                && let Some(frame) = &layers[s as usize]
            {
                if s == Surface::Dock {
                    dock_point = Some((x - b.x, y - b.y));
                }
                over = hit(&frame.hits, x - b.x, y - b.y)
                    .map(|(r, a)| (area(r.x + b.x, r.y + b.y, r.w, r.h), a));
                if s == Surface::Pop || over.is_some() {
                    source = s;
                    inside = true;
                    break;
                }
            }
        }
        let hover = over.map(|(_, a)| a);
        dirty |= m.hover != hover;
        m.hover = hover;
        m.aim(dock_point);
        let down = window.get_mouse_down(MouseButton::Left);
        let mut action = None;
        if down && !pressed {
            if let Some((r, a)) = over {
                let b = m.bounds(source);
                m.press(source, (area(r.x - b.x, r.y - b.y, r.w, r.h), a));
                m.motion.spot = (x - b.x, y - b.y);
                dirty = true;
                if matches!(a, Action::Tint | Action::Volume) {
                    drag = Some((r, a));
                }
            } else if !inside {
                action = Some(Action::Dismiss);
            }
        }
        if !down && pressed {
            let released = m.release(source, hover);
            if drag.is_none() {
                action = released;
            }
            dirty = true;
            drag = None;
        }
        pressed = down;
        let mut pct = 0;
        if let Some((r, a)) = drag {
            action = Some(a);
            pct = r.percent(x);
        }
        for c in chars.borrow_mut().drain(..) {
            m.type_char(c);
            dirty = true;
        }
        for key in window.get_keys_pressed(KeyRepeat::Yes) {
            dirty = true;
            match key {
                Key::Escape => {
                    if m.panel.is_none() {
                        return Ok(());
                    } else {
                        action = Some(Action::Dismiss)
                    }
                }
                Key::Tab => {
                    if let Some(layer) = &layers[2] {
                        m.focus_step(
                            &layer.hits,
                            window.is_key_down(Key::LeftShift)
                                || window.is_key_down(Key::RightShift),
                        );
                    }
                }
                Key::Left | Key::Right => {
                    if let Some((a, v)) = m.adjust(if key == Key::Left { -1 } else { 1 }) {
                        action = Some(a);
                        pct = v;
                    }
                }
                Key::Up => m.select(-1),
                Key::Down => m.select(1),
                Key::Enter => action = m.focused(),
                Key::Backspace => m.type_char('\u{8}'),
                Key::F2 => action = Some(Action::Open(Panel::Search)),
                _ => (),
            }
        }
        if let Some(a) = action {
            dirty = true;
            if let Action::Launch(app) = a {
                m.bounce = Some((app, m.time));
            }
            if let Some(cmd) = m.act(a, pct) {
                use Action::*;
                match cmd {
                    Exit => break,
                    Apply => {
                        let wp = m.prefs.wallpaper;
                        m.can_restore = true;
                        m.backdrop = Some(wp);
                        bg = wallpaper::render(wp, 1120, 700);
                        f.source(Some(optics::Field::new(&bg, m.w)), None);
                    }
                    Restore => {
                        m.prefs.wallpaper = 0;
                        m.can_restore = false;
                        m.backdrop = Some(0);
                        bg = backdrop(None, 1120, 700)?;
                        f.source(Some(optics::Field::new(&bg, m.w)), None);
                    }
                    Volume => m.status.volume = Some((pct, false)),
                    Mute => {
                        if let Some((_, muted)) = &mut m.status.volume {
                            *muted = !*muted;
                        }
                    }
                    Player(MediaOp::Play) => {
                        if let Some(i) = &mut m.status.media {
                            i.playing = !i.playing;
                        }
                    }
                    Window(i, WindowOp::Close) => {
                        m.tasks.remove(i);
                        m.select(0);
                    }
                    Window(i, WindowOp::Maximize) => {
                        m.tasks[i].maximized = !m.tasks[i].maximized;
                    }
                    _ => {
                        m.notify("Preview only");
                        m.open(None);
                    }
                }
            }
        }
        let moving = m.moving();
        dirty |= had_note != !m.notice().is_empty();
        had_note = !m.notice().is_empty();
        if dirty || moving || was_moving {
            if dirty || m.pop_moving() || was_moving && !moving {
                layers = frames(&mut f, &m, 1.);
            } else {
                layers[1] = Some(ui::draw(&mut f, &m, Surface::Dock, 1., true));
            }
            let out = ui::composite(&bg, &layers, &m, 1.);
            for (c, rgba) in buffer.iter_mut().zip(out.data().as_chunks::<4>().0.iter()) {
                *c = u32::from_be_bytes([0, rgba[0], rgba[1], rgba[2]]);
            }
            dirty = false;
        }
        was_moving = moving;
        window
            .update_with_buffer(&buffer, 1120, 700)
            .map_err(|e| e.to_string())?;
    }
    Ok(())
}

// Deterministic, uncompressed frames for visual review. Stream frames to a file
// or pipe so captures exercise the real input/animation model without screen access.
fn motion_preview(path: &str, source: Option<&str>) -> Result<(), String> {
    use std::io::{BufWriter, Write};
    let mut f = Resources::load()?;
    let mut m = fixture(1280., 800., Some(Panel::Quick));
    m.prefs.mode = Experience::Windows;
    let bg = backdrop(source, 1280, 800)?;
    f.source(Some(optics::Field::new(&bg, m.w)), None);
    let stream: Box<dyn Write> = if path == "-" {
        Box::new(std::io::stdout())
    } else {
        Box::new(std::fs::File::create_new(path).map_err(|e| e.to_string())?)
    };
    let mut out = BufWriter::new(stream);
    for n in 0u32..300 {
        m.time = n as f64 / 60.;
        match n {
            25 => m.press(
                Surface::Pop,
                (
                    area(32., 372., 193., 29.),
                    Action::Mode(Experience::Desktop),
                ),
            ),
            34 => {
                m.act(Action::Mode(Experience::Desktop), 0);
            }
            64..=118 => {
                let b = m.bounds(Surface::Dock);
                let t = (n - 64) as f32 / 54.;
                let x = b.w / 2. - 280. + t * 520.;
                m.aim(Some((x, 124.)));
                let hovered = m
                    .icons()
                    .into_iter()
                    .find(|(_, r)| x >= r.x - 5. && x < r.x + r.w + 5.);
                m.hover = hovered.map(|(app, _)| Action::Launch(app));
            }
            119 => {
                m.aim(None);
                m.hover = None;
            }
            132 => m.open(Some(Panel::Center)),
            165 => m.press(
                Surface::Pop,
                (
                    area(16., 12., 160., 51.),
                    Action::System("ms-settings:network-wifi"),
                ),
            ),
            179 => {
                m.release(Surface::Pop, None);
            }
            183..=211 => {
                m.prefs.tint = 40 + (n - 183) as u8 * 2;
            }
            215 => m.open(None),
            236 => m.open(Some(Panel::Search)),
            257 => m.type_char('s'),
            262 => m.type_char('o'),
            267 => m.type_char('u'),
            285 => m.open(None),
            _ => (),
        }
        let result = ui::composite(&bg, &frames(&mut f, &m, 1.), &m, 1.);
        out.write_all(result.data()).map_err(|e| e.to_string())?;
    }
    out.flush().map_err(|e| e.to_string())
}
