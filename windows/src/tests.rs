use crate::{model::*, paint::Resources, ui, wallpaper};
use std::path::PathBuf;
fn model() -> Model {
    Model::new(
        1280.,
        800.,
        Prefs {
            mode: Experience::Desktop,
            follow: false,
            ..Prefs::default()
        },
    )
}

#[test]
fn prefs_round_trip_and_clamp_corrupt_values() {
    let mut m = model();
    for a in [
        Action::Switch(Toggle::Reduce),
        Action::Switch(Toggle::Light),
        Action::Size(4),
        Action::Choose(2),
        Action::DockItem(4),
        Action::Tint,
    ] {
        assert_eq!(m.act(a, 81), None);
    }
    assert_eq!(Prefs::parse(&m.prefs.encode()), m.prefs);
    let p = Prefs::parse("size=1\ntint=150\npins=0\nwallpaper=88\nzoom=oops\ncmd=anything");
    assert_eq!(
        (p.size, p.tint, p.pins, p.wallpaper, p.zoom),
        (36, 100, 2, 2, true)
    );
}
#[test]
fn motion_tracks_retarget_without_jumping_and_settle() {
    let mut m = model();
    let center = m.bounds(Surface::Dock).w / 2.;
    m.aim(Some((center, 125.)));
    assert!(m.moving());
    m.time = 0.06;
    let before = m.lifts[5].sample(m.time);
    m.aim(None);
    let after = m.lifts[5].sample(m.time);
    assert!((before.0 - after.0).abs() < 1e-4 && (before.1 - after.1).abs() < 1e-3);
    m.time = 2.;
    assert!(!m.moving());
    m.prefs.reduce = true;
    m.aim(Some((center, 127.)));
    assert!(!m.moving());
    assert!(m.icons().iter().all(|(_, r)| r.w == m.size()));
}
#[test]
fn dock_layout_stays_centered_and_separated() {
    for width in [720., 800., 1366., 1920., 3840.] {
        for pins in [2, 3, 1026, 0x7ff] {
            let mut m = model();
            m.w = width;
            m.prefs.size = 68;
            m.prefs.pins = pins;
            let b = m.bounds(Surface::Dock);
            for i in 0..24 {
                m.aim(Some((i as f32 * b.w / 24., 120.)));
                m.time += 0.03;
                let icons = m.icons();
                let first = icons.first().unwrap().1;
                let last = icons.last().unwrap().1;
                assert!(first.x >= 12. && last.x + last.w <= b.w - 12.);
                assert!((first.x + last.x + last.w - b.w).abs() <= 1.1);
                assert!(
                    icons
                        .windows(2)
                        .all(|pair| pair[1].1.x - pair[0].1.x - pair[0].1.w >= 9.9)
                );
            }
        }
    }
}
#[test]
fn search_only_returns_catalogued_targets() {
    let mut m = model();
    m.open(Some(Panel::Search));
    m.apps.push(("Neo editor".into(), PathBuf::from("Neo.lnk")));
    m.tasks.push(Task {
        title: "Open Neo".into(),
        handle: 1,
        pid: 2,
        maximized: false,
    });
    for ch in "NeO".chars() {
        m.type_char(ch);
    }
    assert_eq!(m.current(), Some(Action::Shortcut(0)));
    m.select(999);
    assert_eq!(m.current(), Some(Action::Window(0, WindowOp::Focus)));
    m.type_char('!');
    assert_eq!(m.current(), None);
    m.type_char('\u{8}');
    assert_eq!(m.cursor, 0);
    m.query = "cmd.exe /c arbitrary".into();
    assert!(m.results().is_empty());
    m.open(Some(Panel::Windows));
    assert!(m.query.is_empty());
    assert_eq!(m.results().len(), 1);
}
#[test]
fn search_paging_and_hotspot_precedence() {
    let mut m = model();
    m.open(Some(Panel::Search));
    m.act(Action::Page(1), 0);
    assert_eq!(m.cursor, ROWS);
    m.act(Action::Page(-1), 0);
    assert_eq!(m.cursor, 0);
    let row = area(10., 10., 200., 32.);
    let child = area(179., 10., 31., 32.);
    let hits = [
        (row, Action::Window(0, WindowOp::Focus)),
        (child, Action::Window(0, WindowOp::Close)),
    ];
    assert_eq!(hit(&hits, 183., 16.), Some(hits[1]));
    assert_eq!(hit(&hits, 210., 16.), None);
    assert_eq!(
        [row.percent(-20.), row.percent(110.), row.percent(300.)],
        [0, 50, 100]
    );
}
#[test]
fn controls_change_state_or_request_explicit_host_action() {
    let mut m = model();
    m.act(Action::Open(Panel::Center), 0);
    let h = m.bounds(Surface::Pop).h;
    m.act(Action::Switch(Toggle::Shortcuts), 0);
    m.act(Action::Switch(Toggle::Sound), 0);
    assert_eq!(m.bounds(Surface::Pop).h, h - 156.);
    m.act(Action::Open(Panel::Center), 0);
    assert_eq!(m.panel, None);
    m.act(Action::Launch(App::Search), 0);
    assert_eq!(m.panel, Some(Panel::Search));
    assert_eq!(
        m.act(Action::Launch(App::Files), 0),
        Some(Action::Launch(App::Files))
    );
    assert_eq!(m.act(Action::Choose(1), 0), None);
    assert_eq!(m.act(Action::Apply, 0), Some(Action::Apply));
}

#[test]
fn wallpapers_are_opaque_deterministic_and_distinct() {
    let a = wallpaper::render(0, 48, 32);
    assert_eq!(a.data(), wallpaper::render(0, 48, 32).data());
    for i in 1..3 {
        let b = wallpaper::render(i, 48, 32);
        assert_ne!(b.data(), a.data());
        assert!(b.data().as_chunks::<4>().0.iter().all(|px| px[3] == 255));
    }
}
#[test]
fn render_and_hit_test_every_surface() {
    let mut f = Resources::load().expect("Install the platform fonts described in README");
    let mut m = model();
    m.status.volume = Some((40, false));
    m.backdrop = Some(1);
    m.tasks.push(Task {
        title: "Project".into(),
        handle: 1,
        pid: 3,
        maximized: false,
    });
    for panel in [
        Panel::Home,
        Panel::Go,
        Panel::Windows,
        Panel::Center,
        Panel::Search,
        Panel::Settings,
        Panel::Wallpaper,
        Panel::Dock,
        Panel::Edit,
    ] {
        m.open(Some(panel));
        m.settle();
        let b = m.bounds(Surface::Pop);
        let frame = ui::draw(&mut f, &m, Surface::Pop, 1., true);
        assert!(!frame.hits.is_empty());
        for &(r, _) in &frame.hits {
            assert!(
                r.x >= 0. && r.y >= 0. && r.x + r.w <= b.w && r.y + r.h <= b.h,
                "{panel:?}: {r:?}"
            );
        }
        if panel == Panel::Center {
            assert!(frame.hits.iter().any(|(_, a)| *a == Action::Volume));
            assert!(
                frame
                    .hits
                    .iter()
                    .any(|(_, a)| *a == Action::Open(Panel::Edit))
            );
        }
        assert!(
            frame
                .pixels
                .data()
                .as_chunks::<4>()
                .0
                .iter()
                .all(|p| p[..3].iter().all(|c| *c <= p[3]))
        );
    }
    let dock = ui::draw(&mut f, &m, Surface::Dock, 1.25, false);
    assert_eq!(dock.hits.len(), APPS.len());
    assert_eq!(dock.pixels.data()[3], 0);
    for (i, (_, r)) in m.icons().iter().enumerate() {
        assert_eq!(
            hit(&dock.hits, r.x + 5., r.y + 5.).unwrap().1,
            Action::Launch(APPS[i])
        );
    }
    let frame = ui::draw(&mut f, &m, Surface::Bar, 1.5, false);
    assert_eq!(frame.pixels.width(), 1920);
}

#[test]
fn cached_dock_updates_date_theme_and_backdrop() {
    let mut f = Resources::load().expect("Install the platform fonts described in README");
    let mut m = model();
    m.status.day = "17".into();
    m.backdrop = Some(0);
    f.source(
        Some(crate::optics::Field::new(
            &wallpaper::render(0, 320, 200),
            m.w,
        )),
        None,
    );
    let draw = |f: &mut Resources, m: &Model| ui::draw(f, m, Surface::Dock, 1., true).pixels;
    let first = draw(&mut f, &m);
    assert_eq!(first.data(), draw(&mut f, &m).data());
    m.status.day = "18".into();
    let next = draw(&mut f, &m);
    assert_ne!(first.data(), next.data());
    m.backdrop = Some(1);
    f.source(
        Some(crate::optics::Field::new(
            &wallpaper::render(1, 320, 200),
            m.w,
        )),
        None,
    );
    let changed = draw(&mut f, &m);
    assert_ne!(next.data(), changed.data());
    m.prefs.light = !m.prefs.light;
    assert_ne!(changed.data(), draw(&mut f, &m).data());
}

#[test]
fn lens_bends_the_lip_and_preserves_the_flat_center() {
    use crate::optics::shift;
    assert_eq!(shift(0., 18., 32.5), 32.5);
    assert_eq!(shift(18., 18., 32.5), 0.);
    assert_eq!(shift(500., 18., 32.5), 0.);
    for distance in 0..18 {
        assert!(shift(distance as f32, 18., 32.5) > shift(distance as f32 + 1., 18., 32.5));
    }
}

#[test]
fn regular_scatter_removes_more_detail_than_clear() {
    use crate::optics::Field;
    let mut src = tiny_skia::Pixmap::new(128, 80).unwrap();
    for (i, pixel) in src.data_mut().as_chunks_mut::<4>().0.iter_mut().enumerate() {
        let v = if (i % 128) < 64 { 0 } else { 255 };
        *pixel = [v, v, v, 255];
    }
    let field = Field::new(&src, 128.);
    let contrast = |blur| field.sample(0.54, 0.5, blur)[0] - field.sample(0.46, 0.5, blur)[0];
    assert!(contrast(false) > 0.95 && contrast(true) < 0.45);
    assert_eq!(field.sample(-1., -2., false), [0.; 3]);
    assert_eq!(field.sample(1.3, 4., true), [1.; 3]);
}
#[test]
fn center_has_separate_transparent_gaps_and_solid_fallback() {
    let mut resources = Resources::load().unwrap();
    let mut m = model();
    m.open(Some(Panel::Center));
    m.settle();
    let first = ui::draw(&mut resources, &m, Surface::Pop, 1., false);
    let pixel = |f: &crate::paint::Frame, x: usize, y: usize| {
        f.pixels.data()[4 * (x + y * f.pixels.width() as usize) + 3]
    };
    assert!(pixel(&first, 181, 55) < pixel(&first, 85, 55));
    m.prefs.solid = true;
    let solid = ui::draw(&mut resources, &m, Surface::Pop, 1., false);
    assert_eq!(pixel(&solid, 90, 55), 255);
    assert_eq!(pixel(&solid, 0, 0), 0);
}

#[test]
fn windows_default_mode_leaves_work_area_and_preserves_dock_customization() {
    let mut m = Model::new(1200., 800., Prefs::default());
    assert!(!m.desktop());
    assert_eq!(m.bounds(Surface::Bar), Area::default());
    assert_eq!(Prefs::parse("desktop=perhaps").mode, Experience::Windows);
    m.act(Action::Size(8), 0);
    m.act(Action::DockItem(5), 0);
    let original = m.prefs;
    m.act(Action::Mode(Experience::Desktop), 0);
    assert!(m.desktop() && m.bounds(Surface::Bar).h > 0.);
    assert_eq!(Prefs::parse(&m.prefs.encode()), m.prefs);
    m.act(Action::Mode(Experience::Windows), 0);
    assert_eq!(m.prefs, original);
    m.notify("Mode changed");
    assert_eq!(m.notice(), "Mode changed");
    m.time += 4.;
    assert!(m.notice().is_empty());
}

#[test]
fn explorer_outage_keeps_customizations_and_recovers_the_selected_mode() {
    use std::time::{Duration, Instant};
    let mut m = model();
    m.act(Action::DockItem(4), 0);
    let saved = m.prefs;
    let now = Instant::now();
    let reject = |desktop: bool| if desktop { Err(()) } else { Ok(()) };
    m.reservation.place(true, now, reject).unwrap();
    assert!(!m.desktop());
    assert_eq!(m.bounds(Surface::Bar), Area::default());
    assert_eq!(m.bounds(Surface::Dock).w, 252.);
    assert_eq!(Prefs::parse(&m.prefs.encode()), saved);
    let delay = m.reservation.wait(now).unwrap();
    assert_eq!(delay, Duration::from_millis(250));
    let mut requests = Vec::new();
    for t in 1..250 {
        m.reservation
            .place(true, now + Duration::from_millis(t), |desktop| {
                requests.push(desktop);
                Ok::<_, ()>(())
            })
            .unwrap();
    }
    assert_eq!(requests, [false; 249]);
    m.reservation
        .place(true, now + delay, |desktop| {
            assert!(desktop);
            Ok::<_, ()>(())
        })
        .unwrap();
    assert!(m.desktop());
    assert_eq!(m.prefs, saved);
    assert_eq!(m.reservation.wait(now), None);
}

#[test]
fn unavailable_desktop_stops_retrying_until_explicitly_requested_or_cancelled() {
    use std::time::{Duration, Instant};
    let mut m = model();
    let mut now = Instant::now();
    let reject = |desktop: bool| if desktop { Err(()) } else { Ok(()) };
    for ms in [250, 500, 1000, 2000, 4000] {
        m.reservation.place(true, now, reject).unwrap();
        assert_eq!(m.reservation.wait(now), Some(Duration::from_millis(ms)));
        now += Duration::from_millis(ms);
    }
    m.reservation.place(true, now, reject).unwrap();
    assert!(m.reservation.pending());
    assert_eq!(m.reservation.wait(now), None);
    let later = now + Duration::from_secs(3600);
    assert_eq!(m.reservation.place(true, later, Ok::<_, ()>), Ok(false));
    m.act(Action::Mode(Experience::Desktop), 0);
    m.arrange(true, later, |desktop| {
        reject(desktop).map(|()| (1200., 800.))
    })
    .unwrap();
    assert!(m.reservation.wait(later).is_some());
    m.act(Action::Mode(Experience::Windows), 0);
    assert!(m.notice().is_empty());
    assert_eq!(m.reservation.wait(later), None);
    assert!(!m.reservation.pending());
    assert_eq!(m.prefs.mode, Experience::Windows);
    assert_eq!(m.reservation.place(false, later, Ok::<_, ()>), Ok(false));
}

#[test]
fn retry_replaces_the_failure_notice_before_it_expires() {
    use std::time::{Duration, Instant};
    for (manual, force, delay) in [(true, true, 5), (false, true, 10), (false, false, 250)] {
        let mut m = model();
        let now = Instant::now();
        m.arrange(false, now, |desktop| {
            if desktop { Err(()) } else { Ok((1200., 800.)) }
        })
        .unwrap();
        assert!(m.notice().contains("unavailable"));
        if manual {
            m.act(Action::Mode(Experience::Desktop), 0);
        }
        assert!(!m.desktop());
        m.arrange(force, now + Duration::from_millis(delay), |desktop| {
            assert!(desktop);
            Ok::<_, ()>((1200., 800.))
        })
        .unwrap();
        assert!(m.desktop());
        assert_eq!(m.notice(), "Glass desktop restored");
        assert_eq!(m.reservation.wait(now), None);
    }
}

#[test]
fn reversing_a_panel_preserves_velocity_and_collapse_finishes() {
    let mut m = model();
    m.open(Some(Panel::Center));
    m.time = 0.095;
    assert!(m.pop_moving());
    let (v, vel, _) = m.motion.reveal.sample(m.time);
    assert!(v > 0.1 && v < 1.);
    m.open(None);
    assert_eq!(m.visible_panel(), Some(Panel::Center));
    let (q, r, _) = m.motion.reveal.sample(m.time);
    assert!((q - v).abs() < 0.001 && (r - vel).abs() < 0.001);
    m.time += 0.06;
    let before = m.motion.reveal.sample(m.time).0;
    m.open(Some(Panel::Center));
    assert!((m.motion.reveal.sample(m.time).0 - before).abs() < 0.001);
    m.time += 1.;
    assert!(!m.moving());
    m.open(None);
    m.time += 1.;
    assert_eq!(m.visible_panel(), None);
}

#[test]
fn system_accessibility_is_live_and_never_persisted_as_a_user_override() {
    let mut m = Model::new(1100., 700., Prefs::default());
    let saved = m.prefs;
    m.open(Some(Panel::Quick));
    m.show_dock(false);
    m.sync_access(Accessibility {
        opaque: true,
        reduce: true,
        dark: true,
        contrast: false,
    });
    assert!(m.style().solid && m.reduced() && !m.style().light && !m.moving());
    assert!(!m.dock_visible());
    m.open(None);
    assert_eq!(m.visible_panel(), None);
    m.show_dock(true);
    assert!(m.dock_visible() && !m.moving());
    m.sync_access(Accessibility::default());
    assert_eq!(m.style(), saved);
    assert_eq!(m.prefs, saved);
}

#[test]
fn release_outside_never_activates_and_tab_wraps() {
    let mut m = model();
    m.open(Some(Panel::Settings));
    m.settle();
    let choices = [
        (area(30., 40., 120., 40.), Action::Exit),
        (area(30., 100., 120., 40.), Action::Tint),
    ];
    m.press(Surface::Pop, choices[0]);
    m.time = 0.1;
    assert!(m.motion.pressure.sample(m.time).0 > 0.4);
    assert_eq!(m.release(Surface::Pop, Some(Action::Tint)), None);
    m.focus_step(&choices, true);
    assert_eq!(m.focused(), Some(Action::Tint));
    assert_eq!(m.adjust(1), Some((Action::Tint, m.prefs.tint + 5)));
    m.focus_step(&choices, false);
    assert_eq!(m.focused(), Some(Action::Exit));
    m.press(Surface::Pop, choices[0]);
    m.cancel_input();
    assert_eq!(m.release(Surface::Pop, Some(Action::Exit)), None);
}

#[test]
fn fullscreen_entire_client_must_cover_the_selected_monitor() {
    let monitor = [-1920, -240, 0, 840];
    assert!(covers_monitor(monitor, monitor, false));
    assert!(!covers_monitor([0, 0, 2560, 1600], monitor, false));
    assert!(!covers_monitor([-1920, -240, 0, 796], monitor, false));
    assert!(!covers_monitor(monitor, monitor, true));
}
#[test]
fn compact_popups_are_visible_clickable_and_stay_on_screen() {
    let mut f = Resources::load().unwrap();
    let mut m = Model::new(800., 600., Prefs::default());
    for panel in [
        Panel::Quick,
        Panel::Settings,
        Panel::Preferences,
        Panel::System,
        Panel::Center,
        Panel::Search,
    ] {
        m.open(Some(panel));
        m.settle();
        let r = m.bounds(Surface::Pop);
        assert!(r.x >= 0. && r.y >= 0. && r.x + r.w <= m.w && r.y + r.h <= m.h);
        let frame = ui::draw(&mut f, &m, Surface::Pop, 1., false);
        for &(b, a) in &frame.hits {
            let actual = hit(&frame.hits, b.x + b.w / 2., b.y + b.h / 2.).map(|h| h.1);
            assert_eq!(actual, Some(a), "{panel:?}");
        }
        m.open(None);
        assert!(
            ui::draw(&mut f, &m, Surface::Pop, 1., false)
                .hits
                .is_empty()
        );
    }
}

#[test]
fn receipt_survives_both_sides_of_a_picture_switch() {
    let original = r"C:\Pictures\Crème.jpg";
    let pending = storage::receipt(original, "primary", 2, Some(0));
    assert_eq!(
        storage::restore_path(&pending, "primary", 0),
        Some(original)
    );
    assert_eq!(
        storage::restore_path(&pending, "primary", 2),
        Some(original)
    );
    assert_eq!(storage::restore_path(&pending, "another display", 2), None);
    assert_eq!(storage::restore_path(&pending, "primary", 1), None);
    let committed = storage::receipt(original, "primary", 2, None);
    assert_eq!(storage::restore_path(&committed, "primary", 0), None);
    assert_eq!(
        storage::restore_path(&committed, "primary", 2),
        Some(original)
    );
    assert_eq!(storage::restore_path("old\n1", "legacy", 1), Some("old"));
    assert_eq!(storage::restore_path("broken\n4", "primary", 4), None);
}

#[test]
fn preference_replacement_leaves_only_complete_revisions() {
    let directory = std::env::current_exe()
        .unwrap()
        .parent()
        .unwrap()
        .join(format!("storage-{}", std::process::id()));
    std::fs::create_dir(&directory).unwrap();
    let file = directory.join("prefs");
    storage::replace(&file, b"first").unwrap();
    storage::replace(&file, b"second").unwrap();
    assert_eq!(std::fs::read(&file).unwrap(), b"second");
    assert_eq!(std::fs::read_dir(&directory).unwrap().count(), 1);
    std::fs::remove_file(file).unwrap();
    std::fs::remove_dir(directory).unwrap();
}

#[test]
fn closing_search_holds_contents_but_cannot_activate_stale_targets() {
    let mut m = model();
    m.open(Some(Panel::Search));
    m.settle();
    m.query.push_str("sound");
    let selection = m.current().unwrap();
    m.open(None);
    m.time += 0.06;
    assert_eq!(m.results()[0].1, selection);
    assert_eq!(m.current(), None);
    let frame = ui::draw(&mut Resources::load().unwrap(), &m, Surface::Pop, 1., false);
    assert!(frame.hits.is_empty());
    assert!(
        frame
            .pixels
            .data()
            .as_chunks::<4>()
            .0
            .iter()
            .any(|c| c[3] > 0)
    );
    m.open(Some(Panel::Search));
    assert!(m.query.is_empty());
}

#[test]
fn lighting_is_local_to_the_pressed_lens_and_never_persists_in_the_cache() {
    let mut m = model();
    m.open(Some(Panel::Center));
    m.settle();
    let mut resources = Resources::load().unwrap();
    let render = |r: &mut Resources, m: &Model| ui::draw(r, m, Surface::Pop, 1., false).pixels;
    let normal = render(&mut resources, &m);
    m.press(
        Surface::Pop,
        (
            area(16., 12., 160., 51.),
            Action::System("ms-settings:network-wifi"),
        ),
    );
    m.time += 0.17;
    m.motion.spot = (37., 36.);
    let left = render(&mut resources, &m);
    m.motion.spot = (146., 36.);
    let right = render(&mut resources, &m);
    assert_ne!(left.data(), right.data());
    let stride = normal.width() as usize;
    for (i, c) in left.data().as_chunks::<4>().0.iter().enumerate() {
        if i % stride >= 180 || i / stride >= 67 {
            assert_eq!(c, &right.data()[4 * i..4 * i + 4]);
        }
        assert!(c[0] <= c[3] && c[1] <= c[3] && c[2] <= c[3]);
    }
    m.release(Surface::Pop, None);
    m.time += 1.;
    assert_eq!(render(&mut resources, &m).data(), normal.data());
}

#[test]
fn glass_preserves_legibility_over_extreme_wallpapers() {
    use crate::optics::{Field, Lens, Material, Scene};
    for light in [false, true] {
        let mut source = tiny_skia::Pixmap::new(128, 64).unwrap();
        source.fill(if light {
            tiny_skia::Color::BLACK
        } else {
            tiny_skia::Color::WHITE
        });
        let field = Field::new(&source, 128.);
        for sampled in [true, false] {
            let rect = area(0., 0., 128., 64.);
            let scene = Scene {
                origin: rect,
                size: (128., 64.),
                field: sampled.then_some(&field),
                prefs: Prefs {
                    light,
                    tint: 0,
                    ..Prefs::default()
                },
                scale: 1.,
            };
            let mut out = tiny_skia::Pixmap::new(128, 64).unwrap();
            scene.paint(&mut out, Lens(rect, 32., Material::Control));
            let center = out.pixel(64, 32).unwrap();
            let over_white = center.green() as u16 + 255 - center.alpha() as u16;
            if light {
                assert!(center.green() >= 139);
            } else {
                assert!(over_white <= 112);
            }
        }
    }
}

#[test]
fn frame_deadlines_follow_refresh_and_sleep_when_idle() {
    use pacing::{Deadline::*, Pace};
    use std::time::Duration as D;
    let mut p = Pace::default();
    p.update(D::ZERO, 60, false, None);
    assert_eq!(p.remaining(D::ZERO), None);
    p.update(D::ZERO, 60, true, None);
    assert_eq!(p.remaining(D::ZERO), Some(D::from_secs_f64(1. / 60.)));
    p.update(D::ZERO, 144, true, None);
    let period = D::from_secs_f64(1. / 144.);
    assert_eq!(p.remaining(D::ZERO), Some(period));
    for us in [50, 304, 489, 6300] {
        let t = D::from_micros(us);
        p.update(t, 144, true, None);
        assert_eq!(p.due(t), None);
    }
    assert_eq!(p.due(period), Some(Animation));
    assert_eq!(p.due(D::from_secs(2)), Some(Animation));
    assert_eq!(p.due(D::from_secs(2)), None);
    let now = D::from_secs(3);
    p.update(now, 144, false, Some(D::from_secs(1)));
    p.update(now + D::from_millis(500), 144, false, Some(D::from_secs(1)));
    assert_eq!(p.due(now + D::from_secs(1)), Some(Status));
    assert_eq!(p.remaining(now + D::from_secs(1)), None);
}

#[test]
fn live_window_spans_change_only_the_covered_part_of_glass() {
    use crate::optics::Field;
    let mut f = Resources::load().unwrap();
    let mut m = model();
    m.prefs.mode = Experience::Windows;
    m.open(Some(Panel::Quick));
    m.settle();
    let b = m.bounds(Surface::Pop);
    f.source(Some(Field::new(&wallpaper::render(1, 320, 200), m.w)), None);
    let draw = |f: &mut Resources, m: &Model| ui::draw(f, m, Surface::Pop, 1.5, true);
    let normal = draw(&mut f, &m);
    assert!(normal.panes.is_empty());
    f.windows = vec![area(b.x - 75., b.y, 275., b.h)];
    let clipped = draw(&mut f, &m);
    assert_eq!(clipped.panes.len(), 1);
    assert_eq!(normal.hits, clipped.hits);
    let mut changed = 0;
    for (i, (a, b)) in normal
        .pixels
        .pixels()
        .iter()
        .zip(clipped.pixels.pixels())
        .enumerate()
    {
        if a != b {
            changed += 1;
            assert!(i % (normal.pixels.width() as usize) < 300);
        }
    }
    assert!(changed > 10_000);
    f.windows.clear();
    assert_eq!(normal.pixels.data(), draw(&mut f, &m).pixels.data());
    f.windows.push(area(-20., -60., 2100., 1300.));
    m.sync_access(Accessibility {
        opaque: true,
        ..Default::default()
    });
    assert!(draw(&mut f, &m).panes.is_empty());
}

#[test]
fn host_clips_follow_cascaded_controls_during_open_press_and_exit() {
    let mut f = Resources::load().unwrap();
    let mut m = model();
    f.windows.push(area(0., 0., m.w, m.h));
    m.open(Some(Panel::Center));
    let draw = |f: &mut Resources, m: &Model| ui::draw(f, m, Surface::Pop, 1.25, false);
    let wifi = Action::System("ms-settings:network-wifi");
    for t in [0.082, 0.136, 0.3, 0.8] {
        m.time = t;
        let frame = draw(&mut f, &m);
        let (r, _) = frame.hits.iter().find(|(_, a)| *a == wifi).unwrap();
        assert!(
            frame
                .panes
                .iter()
                .any(|p| p.rect == *r && p.opacity > 0. && p.radius > 0.)
        );
    }
    let settled = draw(&mut f, &m);
    let target = *settled.hits.iter().find(|(_, a)| *a == wifi).unwrap();
    m.press(Surface::Pop, target);
    m.time += 0.11;
    let down = draw(&mut f, &m);
    let hit = down.hits.iter().find(|(_, a)| *a == wifi).unwrap().0;
    assert!(hit.w < target.0.w && down.panes.iter().any(|p| p.rect == hit));
    m.release(Surface::Pop, None);
    m.open(None);
    m.time += 0.074;
    let leaving = draw(&mut f, &m);
    assert!(leaving.hits.is_empty());
    assert!(leaving.panes.iter().all(|p| p.opacity < 1.));
    m.time += 1.;
    assert!(draw(&mut f, &m).panes.is_empty());
}
