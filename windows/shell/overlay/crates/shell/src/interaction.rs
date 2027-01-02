//! Hosted integration probe. Connected to in-memory Windows Composition
//! surfaces only. Never send an audio, monitor, input or taskbar command.
use super::*;
use crate::controls::{stretch, value_at};
use crate::surface::{Cx, Place, Surface};
use smooth_compose::{parts::Lens, Backdrop, GlassStyle};
use smooth_motion::Motion;
use std::fmt::Write;
use windows::core::Interface;

fn sample(out: &mut String, phase: &str, scale: f32, values: &mut [u128]) {
    values.sort_unstable();
    let at = |p: usize| values[(p * values.len()).div_ceil(100) - 1];
    writeln!(
        out,
        "{phase},{scale:.2},{},{},{},{},{}",
        values.len(),
        at(50),
        at(95),
        at(99),
        at(100)
    )
    .unwrap();
}

pub(super) fn exercise(gfx: &Rc<Gfx>, st: &mut State, file: &str, scales: &[f32]) -> Result<()> {
    let ctx = Ctx {
        apps: 10,
        monitor: 1,
        w: 1600.,
        h: 1024.,
    };
    let mut report = String::from("operation,scale,samples,p50_ns,p95_ns,p99_ns,max_ns\n");
    let mut targets =
        String::from("width,height,dpi,edge,island,index,width_dip,height_dip,dx_dip,dy_dip\n");
    let lens = Lens::new(gfx)?;
    let panel = What::Quick(Quick::Main);
    let (w, h) = views::size(st, &gfx.shared, ctx, &panel);
    let start = st.sound.volume;
    let rect = rect(80., 100., w, h);
    for &scale in scales {
        eprintln!("Interaction at {scale}x");
        let wall = st.wallpaper.as_ref().expect("test image");
        let finish = smooth_compose::material::Finish::Regular;
        let specimen::Films {
            wall: map,
            controls,
        } = specimen::frost(wall, finish, st.pal.dark, ctx.w, ctx.h, scale);
        let backdrop = gfx.layer()?;
        backdrop.paint(map.w as f32, map.h as f32, 1., |p| {
            p.blit(&map, p.area(), 1.)
        })?;
        backdrop.stretch()?;
        let mut style = GlassStyle::new(
            gfx,
            Backdrop::Wallpaper(backdrop.brush().cast()?),
            scale,
            0.70,
        )?;
        style.wallpaper = Some(map);
        style.controls = controls;
        style.finish = finish;
        let mut motion = Motion::default();
        macro_rules! context {
            () => {
                Cx {
                    gfx,
                    st: &*st,
                    motion,
                    ctx,
                    scale,
                    lens: &lens,
                }
            };
        }
        let mut surface = Surface::new(
            &context!(),
            &style,
            (ctx.w * scale, ctx.h * scale),
            &panel,
            rect,
            (0.5, 1.),
        )?;
        let points: Vec<_> = surface
            .page
            .out
            .spots
            .iter()
            .enumerate()
            .filter_map(|(i, s)| match &s.act {
                Act::Slide(slide @ (Slide::Volume | Slide::Brightness(_))) => {
                    Some((Place::Chrome(i), slide.clone(), s.r))
                }
                _ => None,
            })
            .collect();
        assert_eq!(points.len(), 2, "synthetic level controls");
        for &(place, ref kind, track) in &points {
            for i in -10..=110 {
                let x = track.x + track.w * i as f32 / 100.;
                let value = value_at(track, false, x);
                assert!((value - (i as f32 / 100.).clamp(0., 1.)).abs() < 0.0001);
                let extra = x - x.clamp(track.x, track.right());
                let (sx, sy, offset) = stretch(extra, track.w, track.h);
                assert!(
                    (1.0..=1.04).contains(&sx) && (0.95..=1.).contains(&sy) && offset.abs() < 3.
                );
                assert!(surface
                    .page
                    .meter(&context!(), place, kind, value, Some(extra))?);
                assert_eq!(surface.page.spot(place).unwrap().value, value);
            }
            assert!(surface.page.meter(&context!(), place, kind, 1., None)?);
            assert!(!surface
                .page
                .meter(&context!(), place, &Slide::Seek, 1., None)?);
        }
        // Compare matching values inside one glyph range. Full update is
        // the former invalidation pattern on this build, not a historical
        // executable. These durations measure submission, not scanout.
        let &(place, ref kind, track) =
            points.iter().find(|(_, k, _)| *k == Slide::Volume).unwrap();
        let mut redraw = Vec::new();
        let mut retained = Vec::new();
        let mut input = Vec::new();
        for phase in 0..2 {
            for i in 0..128 {
                let x = track.x + track.w * (0.345 + ((i * 37) % 113) as f32 * 0.0027);
                let t = Instant::now();
                let value = value_at(std::hint::black_box(track), false, std::hint::black_box(x));
                st.sound.volume = std::hint::black_box(value);
                let mapped = t.elapsed().as_nanos();
                if i >= 8 {
                    input.push(mapped);
                }
                let t = Instant::now();
                if phase == 0 {
                    surface.update(&context!(), &panel, rect, views::topic::SOUND, None)?;
                } else {
                    assert!(surface
                        .page
                        .meter(&context!(), place, kind, value, Some(0.))?);
                }
                let elapsed = t.elapsed().as_nanos();
                if i >= 8 {
                    if phase == 0 {
                        redraw.push(elapsed);
                    } else {
                        retained.push(elapsed);
                    }
                }
                assert_eq!(surface.page.spot(place).unwrap().value, value);
            }
        }
        sample(&mut report, "level_input", scale, &mut input);
        sample(&mut report, "page_submit", scale, &mut redraw);
        sample(&mut report, "level_submit", scale, &mut retained);
        assert!(surface.page.meter(&context!(), place, kind, start, None)?);
        st.sound.volume = start;
        // Exercise actual visual ownership and release, including a
        // reduced-motion redraw, without calling a system action.
        for i in 0..surface.page.out.spots.len() {
            let p = Place::Chrome(i);
            let center = surface.page.spot(p).unwrap().r.center_point();
            surface.page.hover(&context!(), Some(p))?;
            surface.page.press(&context!(), p, Some(center))?;
            surface.page.press(&context!(), p, None)?;
        }
        surface.page.hover(&context!(), None)?;
        // Exercise both directions including reversals before the previous
        // animation settles. Release old pages on the same schedule as tick.
        let island = What::Island(Island::Status);
        let (cw, ch) = views::size(st, &gfx.shared, ctx, &island);
        let compact = smooth_core::rect(rect.cx() - cw * 0.5, rect.bottom() - ch, cw, ch);
        let (mut open, mut collapse, mut fresh) = (Vec::new(), Vec::new(), Vec::new());
        for i in 0..68 {
            for (what, at, curve, values) in [
                (&island, compact, motion.retreat(), &mut collapse),
                (&panel, rect, motion.panel(), &mut open),
            ] {
                if i >= 36 {
                    surface.trim();
                }
                let begin = Instant::now();
                surface.update(&context!(), what, at, views::topic::ALL, curve)?;
                let submitted = begin.elapsed().as_nanos();
                if (4..36).contains(&i) {
                    values.push(submitted);
                } else if i >= 36 && what == &panel {
                    fresh.push(submitted);
                }
                // The latest target must win regardless of the last frame.
                let target = surface.glass.target().rect;
                assert!((target.w - at.w * scale).abs() <= 1.);
                assert!((target.bottom() - rect.bottom() * scale).abs() <= 1.);
                // Simulate 60 Hz without sleeping. A painted control and
                // its inverse-projected pointer must agree through reversals.
                let spot = surface.page.order().first().copied().expect("a control");
                let bounds = surface.page.place(spot).unwrap();
                for step in 0..24 {
                    let t = begin + Duration::from_secs_f64(step as f64 / 60.);
                    let project = surface.projection(scale, t);
                    let drawn = project.screen(bounds);
                    let (x, y) = project.local(drawn.cx(), drawn.cy());
                    assert!((x - bounds.cx()).abs() < 0.02 && (y - bounds.cy()).abs() < 0.02);
                    if step == 0 {
                        assert!(!surface.accepts(drawn.cx(), drawn.cy(), scale, t, project));
                    }
                }
                let _ = surface.tick(Instant::now() + Duration::from_secs(3));
                assert!(!surface.page.resolving());
            }
        }
        sample(&mut report, "after_trim_submit", scale, &mut fresh);
        sample(&mut report, "open_submit", scale, &mut open);
        sample(&mut report, "collapse_submit", scale, &mut collapse);
        // Exercise media, app mixes and settings without sending a
        // command or touching a real session. Position is in projected
        // panel space, including a partial opening at fractional scale.
        let mut rail_times = vec![];
        let mut presses = vec![];
        for page in [
            What::Settings(Page::Look),
            What::Settings(Page::Bar),
            What::Home,
            What::Quick(Quick::Sound),
        ] {
            let (w, h) = views::size(st, &gfx.shared, ctx, &page);
            let mut view = Surface::new(
                &context!(),
                &style,
                (ctx.w * scale, ctx.h * scale),
                &page,
                smooth_core::rect(0., 0., w, h),
                (0.5, 1.),
            )?;
            let mut count = 0;
            for place in view.page.order() {
                let Some(spot) = view.page.spot(place) else {
                    continue;
                };
                let Act::Slide(kind) = spot.act.clone() else {
                    continue;
                };
                if matches!(kind, Slide::Volume | Slide::Brightness(_)) {
                    continue;
                }
                let v = spot.value;
                let r = spot.r;
                let rail = crate::rail::profile(&kind);
                let contact = crate::rail::Contact::begin(st, &kind, v);
                assert!(contact.current(st, &kind));
                count += 1;
                view.page.focus(&context!(), &page, Some(place))?;
                for i in 0..=120 {
                    let val = ((i * 37) % 101) as f32 / 100.;
                    let k = 0.65 + 0.35 * i as f32 / 120.;
                    let screen = r.scale(k).offset(17.5, 9.);
                    let at = screen.x + rail.center(r.w, val) * k;
                    let start = Instant::now();
                    let sample = crate::rail::read(&kind, r.w, screen, at);
                    assert!((sample - val).abs() < 0.0001);
                    assert!(view
                        .page
                        .meter(&context!(), place, &kind, sample, Some(0.))?);
                    let elapsed = start.elapsed().as_nanos();
                    if i == 0 {
                        presses.push(elapsed);
                    } else {
                        rail_times.push(elapsed);
                    }
                }
                // A cancellation sends the value from the point of contact.
                assert!(view.page.meter(&context!(), place, &kind, v, None)?);
                assert_eq!(view.page.spot(place).unwrap().value, v);
                motion.reduced = true;
                assert!(view.page.meter(&context!(), place, &kind, 0., Some(0.))?);
                assert!(view.page.meter(&context!(), place, &kind, 1., None)?);
                assert_eq!(view.page.spot(place).unwrap().value, 1.);
                motion.reduced = false;
            }
            assert!(count > 0, "missing test rail {page:?}");
        }
        sample(&mut report, "rail_first_submit", scale, &mut presses);
        sample(&mut report, "rail_follow_submit", scale, &mut rail_times);
        motion.reduced = true;
        surface.redo(&context!(), &style)?;
        for (place, kind, _) in points {
            assert!(surface
                .page
                .meter(&context!(), place, &kind, 0., Some(-25.))?);
            assert!(surface.page.meter(&context!(), place, &kind, 1., None)?);
        }
        assert_eq!(surface.glass.left(Instant::now()), Duration::ZERO);
        verify_appearance(gfx, st, &style, &lens, scale, &mut report)?;
        verify_bar(gfx, st, &style, &lens, scale, &mut targets)?;
    }
    let seek = crate::rail::Contact::begin(st, &Slide::Seek, 0.);
    assert!(seek.current(st, &Slide::Seek));
    st.track.as_mut().unwrap().title.push('!');
    assert!(!seek.current(st, &Slide::Seek));
    st.track.as_mut().unwrap().title.pop();
    let tint = crate::rail::Contact::begin(st, &Slide::Tint, 0.);
    let old = st.cfg.look.tint;
    st.cfg.look.tint = old + 0.01;
    assert!(!tint.current(st, &Slide::Tint));
    st.cfg.look.tint = old;
    std::fs::write(file, report).expect("native interaction report");
    std::fs::write(
        std::path::Path::new(file).with_file_name("bar-hit.csv"),
        targets,
    )
    .expect("bar hit regions");

    Ok(())
}

/// Exercise actual WinRT controls, including virtual strips and hit
/// testing, without dispatching any keyboard input or system action.
pub(super) fn navigation(gfx: &Rc<Gfx>, st: &mut State, dest: std::path::PathBuf) -> Result<()> {
    use smooth_core::config::Glass;
    let mut log = String::from(
        "width,height,dpi,layout,page,panel_w,panel_h,controls,hit_centers,editor_reachable\n",
    );
    let lens = Lens::new(gfx)?;
    let (floating, month, tab, trans, material, day) = (
        st.cfg.bar.floating_panels,
        st.month,
        st.tab,
        st.look.transparency,
        st.cfg.look.glass,
        st.day,
    );
    let initial = Config::default();
    assert_eq!(initial.look.glass, Glass::Wallpaper);
    for (saved, expected) in [
        ("live", Glass::Live),
        ("wallpaper", Glass::Wallpaper),
        ("clear", Glass::Clear),
        ("solid", Glass::Solid),
    ] {
        let input = format!("[look]\nglass = {saved:?}\n");
        assert_eq!(Config::parse(&input).look.glass, expected);
    }
    // The off-screen test never registers these IDs with DWM. They
    // exist only as keys for the real view and keyboard geometry.
    let selected = st.selected;
    let initial_count = st.wins.len();
    let original = st.switch.clone();
    let mut extra = original.clone();
    for i in initial_count..113 {
        let mut w = st.wins[i % initial_count].clone();
        w.hwnd = -(i as isize + 1);
        w.title = format!("Window {}", i + 1);
        extra.push(w.hwnd);
        st.wins.push(w);
    }
    st.cfg.look.glass = Glass::Solid;
    st.look.transparency = false;
    let motion = Motion {
        reduced: true,
        ..Default::default()
    };
    for (width, height, scale) in [
        (984, 501, 1.),
        (984, 501, 1.25),
        (1440, 900, 1.),
        (1440, 900, 1.5),
        (1920, 1080, 1.),
        (1366, 768, 1.25),
        (1280, 720, 1.5),
        (1920, 1080, 1.75),
        (1280, 800, 2.),
        (2560, 1440, 2.),
    ] {
        let ctx = Ctx {
            apps: 8,
            monitor: 1,
            w: width as f32 / scale,
            h: height as f32 / scale,
        };
        eprintln!("Navigation at {width}x{height}, {scale}x");
        verify_sheet(gfx, st, ctx);
        let style = GlassStyle::new(gfx, Backdrop::Solid, scale, 0.7)?;
        for float in [false, true] {
            st.cfg.bar.floating_panels = float;
            for (name, what) in [
                ("home", What::Home),
                ("month", What::Home),
                ("six_weeks", What::Home),
                ("start", What::Start),
                ("levels", What::Quick(Quick::Main)),
                ("sound", What::Quick(Quick::Sound)),
                ("power", What::Quick(Quick::Power)),
                ("look", What::Settings(Page::Look)),
                ("general", What::Settings(Page::General)),
                ("wifi", What::Quick(Quick::Wifi)),
                ("bluetooth", What::Quick(Quick::Bluetooth)),
                ("tray", What::Quick(Quick::Tray)),
                ("bar", What::Settings(Page::Bar)),
                ("home_options", What::Settings(Page::Home)),
                ("search", What::Settings(Page::Search)),
                ("alerts", What::Settings(Page::Alerts)),
                ("shortcuts", What::Settings(Page::Keys)),
                ("usage", What::Settings(Page::Ai)),
                ("feeds", What::Settings(Page::Feeds)),
                ("privacy", What::Settings(Page::Privacy)),
                ("about", What::Settings(Page::About)),
                ("welcome", What::Welcome(0)),
                ("material", What::Welcome(1)),
                ("setup", What::Welcome(2)),
                ("switcher", What::Switcher),
                ("switcher_middle", What::Switcher),
                ("switcher_end", What::Switcher),
            ] {
                if matches!(name, "switcher_middle" | "switcher_end") {
                    st.switch.clone_from(&extra);
                    st.selected = if name == "switcher_end" {
                        extra.len() - 1
                    } else {
                        53
                    };
                } else {
                    st.switch.clone_from(&original);
                    st.selected = selected;
                }
                st.month = matches!(name, "month" | "six_weeks");
                st.tab = if st.month { Tab::Todo } else { Tab::Stash };
                st.day = if name == "six_weeks" {
                    Date::new(2026, 8, 15)
                } else {
                    day
                };
                let cx = Cx {
                    gfx,
                    st,
                    motion,
                    ctx,
                    scale,
                    lens: &lens,
                };
                let (w, h) = views::size(st, &gfx.shared, ctx, &what);
                let at = if matches!(what, What::Settings(_)) {
                    crate::overlay::sheet(st, ctx, &what, (w, h))
                } else {
                    rect(10., 10., w, h)
                };
                assert!(w <= ctx.w && h <= ctx.h);
                let mut s = Surface::new(
                    &cx,
                    &style,
                    (width as f32, height as f32),
                    &what,
                    at,
                    (0.5, 1.),
                )?;
                let order = s.page.order();
                if what == What::Switcher {
                    let pages = views::switcher::pages(st, ctx);
                    assert_eq!(order.len(), pages.count);
                    assert!(s.page.out.ring.is_some());
                    for (index, &place) in order.iter().enumerate() {
                        let expected = st.switch[pages.first + index];
                        assert!(
                            matches!(s.page.spot(place).unwrap().act,Act::Window(actual) if actual==expected)
                        );
                        assert_eq!(s.page.out.thumbs[index].0, expected);
                    }
                }
                let mut centers = 0;
                let mut edited = 0;
                for &p in &order {
                    let spot = s.page.spot(p).unwrap();
                    let line = spot.r;
                    let field = matches!(spot.act, Act::Field(Field::Agenda));
                    let day = matches!(spot.act, Act::Day(_));
                    let energy = matches!(spot.act, Act::Mode(_) | Act::Plan(_));
                    assert!(
                        line.h >= 12. && line.w >= 12.,
                        "tiny target {name} {p:?} {line:?}"
                    );
                    s.page.focus(&cx, &what, Some(p))?;
                    let r = s.page.place(p).unwrap();
                    assert!(
                        r.x >= -0.5 && r.y >= -0.5 && r.right() <= w + 0.5 && r.bottom() <= h + 0.5,
                        "outside {name} {p:?} {r:?} at {w} {h}"
                    );
                    let hit = s.page.hit(r.cx(), r.cy());
                    if hit == Some(p) {
                        centers += 1;
                    }
                    if field {
                        edited += 1;
                    }
                    if field
                        || matches!(what, What::Settings(_))
                        || day
                        || energy
                        || matches!(what, What::Welcome(_) | What::Switcher | What::Quick(_))
                    {
                        assert_eq!(
                            hit,
                            Some(p),
                            "{name} unreachable action at {r:?}, {width}x{height} scale {scale}"
                        );
                    }
                }
                if what == What::Home {
                    assert_eq!(edited, 1);
                }
                s.page.focus(&cx, &what, None)?;
                assert_eq!(s.glass.left(Instant::now()), Duration::ZERO);
                let layout = if float { "floating" } else { "attached" };
                writeln!(log,"{width},{height},{scale:.2},{layout},{name},{w:.1},{h:.1},{},{centers},{edited}",order.len()).unwrap();
            }
        }
    }
    (
        st.cfg.bar.floating_panels,
        st.month,
        st.tab,
        st.look.transparency,
        st.cfg.look.glass,
        st.day,
    ) = (floating, month, tab, trans, material, day);
    st.wins.truncate(initial_count);
    st.switch = original;
    st.selected = selected;
    std::fs::write(dest, log).expect("navigation report");
    Ok(())
}

/// Check the actual work-area geometry. Testing target centres inside a
/// detached window alone cannot detect another panel covering the bar.
fn verify_sheet(gfx: &Rc<Gfx>, st: &mut State, mut ctx: Ctx) {
    use smooth_core::config::Edge;
    let old = st.cfg.bar.edge;
    let what = What::Settings(Page::Look);
    for edge in [Edge::Top, Edge::Bottom] {
        st.cfg.bar.edge = edge;
        let islands = layout::islands(st, &gfx.shared, &mut ctx, None);
        let size = views::size(st, &gfx.shared, ctx, &what);
        let at = crate::overlay::sheet(st, ctx, &what, size);
        assert_eq!((at.w, at.h), size);
        assert!(at.x >= 0. && at.right() <= ctx.w);
        assert!(at.y >= 0. && at.bottom() <= ctx.h);
        assert!(!islands.is_empty());
        for (island, r) in islands {
            let gap = if edge == Edge::Top {
                at.y - r.bottom()
            } else {
                r.y - at.bottom()
            };
            assert!(
                gap + 0.01 >= layout::GAP,
                "Settings covers {island:?}, gap {gap}"
            );
        }
    }
    st.cfg.bar.edge = old;
}

/// Drive only the theme actions from the accessible tree. This uses an
/// isolated Config, never the normal user settings file.
fn verify_appearance(
    gfx: &Rc<Gfx>,
    st: &mut State,
    style: &GlassStyle,
    lens: &Lens,
    scale: f32,
    report: &mut String,
) -> Result<()> {
    use smooth_core::appearance::{dark, refresh, Refresh};
    use smooth_core::config::Theme;
    let (w, h) = if scale <= 1.25 {
        (984., 501.)
    } else {
        (1440., 900.)
    };
    let ctx = Ctx {
        apps: 8,
        monitor: 1,
        w: w / scale,
        h: h / scale,
    };
    let old = (st.cfg.clone(), st.pal);
    let panel = What::Settings(Page::Look);
    let r = views::settings::frame(st, ctx);
    let motion = Motion {
        reduced: true,
        ..Default::default()
    };
    macro_rules! cx {
        () => {
            Cx {
                gfx,
                st: &*st,
                motion,
                ctx,
                scale,
                lens,
            }
        };
    }
    let mut surface = Surface::new(&cx!(), style, (w, h), &panel, r, (0.5, 0.5))?;
    let choices: Vec<_> = surface
        .page
        .order()
        .into_iter()
        .filter_map(|p| {
            let spot = surface.page.spot(p)?;
            (spot.detail == tr("Theme")).then(|| (p, spot.clone()))
        })
        .collect();
    assert_eq!(choices.len(), 3);
    if scale == 1. {
        let (viewport, _) = surface.page.out.body.expect("Settings viewport");
        let field = surface
            .page
            .order()
            .into_iter()
            .find(|&p| matches!(surface.page.spot(p).unwrap().act, Act::Field(Field::Font)))
            .expect("Typeface action");
        let entry = surface.page.place(field).unwrap();
        // Both lines and the control must fit on first open at 984 x 501,
        // before focus reveal or scrolling can mask an incomplete row.
        assert!(
            entry.cy() + 28. <= viewport.bottom() + 0.01,
            "{entry:?} vs {viewport:?}"
        );
        assert_eq!(surface.page.hit(entry.cx(), entry.cy()), Some(field));
    }
    let mut input = Vec::new();
    let mut render = Vec::new();
    let mut glass = Vec::new();
    let mut content = Vec::new();
    let values = [Theme::Dark, Theme::Light, Theme::Auto];
    // Six warmups followed by ten full reversals through the three themes.
    for i in 0..36 {
        let index = i % values.len();
        let (place, spot) = &choices[index];
        let Act::Set(change) = &spot.act else {
            panic!("missing theme action")
        };
        assert!(spot.r.h >= 80. && !spot.label.is_empty());
        let t = Instant::now();
        change(&mut st.cfg);
        let mapped = t.elapsed().as_nanos();
        assert_eq!(st.cfg.look.theme, values[index]);
        let t = Instant::now();
        st.pal = Palette::new(
            dark(st.cfg.look.theme, st.look.dark),
            st.accent,
            st.cfg.look.tint,
        );
        surface.glass.style(style, &st.pal)?;
        let styled = t.elapsed().as_nanos();
        surface.update(&cx!(), &panel, r, views::topic::ALL, None)?;
        let submitted = t.elapsed().as_nanos();
        if i >= 6 {
            input.push(mapped);
            glass.push(styled);
            content.push(submitted - styled);
            render.push(submitted);
        }
        for (j, (pos, _)) in choices.iter().enumerate() {
            assert_eq!(
                surface.page.spot(*pos).unwrap().role,
                Role::Radio(j == index)
            );
        }
        surface.page.focus(&cx!(), &panel, Some(*place))?;
        let hit = surface.page.place(*place).unwrap();
        assert_eq!(surface.page.hit(hit.cx(), hit.cy()), Some(*place));
        if i < 3 {
            let mut expected = old.0.clone();
            expected.look.theme = values[index];
            assert_eq!(st.cfg, expected);
            let dir = std::env::temp_dir().join(format!(
                "LiquidDroid-theme-{}-{}-{index}",
                std::process::id(),
                scale
            ));
            std::fs::create_dir(&dir).expect("fresh temporary directory");
            let path = dir.join("preferences.toml");
            st.cfg.save(&path).expect("write fixture preferences");
            let loaded = Config::load(&path);
            assert_eq!(loaded.look, expected.look);
            assert_eq!(
                loaded.general.replace_taskbar,
                old.0.general.replace_taskbar
            );
            std::fs::remove_file(path).unwrap();
            std::fs::remove_dir(dir).unwrap();
        }
    }
    sample(report, "theme_input", scale, &mut input);
    sample(report, "theme_glass", scale, &mut glass);
    sample(report, "theme_content", scale, &mut content);
    sample(report, "theme_submit", scale, &mut render);

    // The live overlay rebuilds the page on restyle, not just the contents.
    // Isolate that cost on the same detached surface and cached wallpaper.
    let mut rebuild = Vec::new();
    for i in 0..36 {
        let theme = values[i % values.len()];
        st.cfg.look.theme = theme;
        st.pal = Palette::new(dark(theme, st.look.dark), st.accent, st.cfg.look.tint);
        let t = Instant::now();
        surface.redo(&cx!(), style)?;
        let elapsed = t.elapsed().as_nanos();
        if i >= 6 {
            rebuild.push(elapsed);
        }
    }
    sample(report, "theme_rebuild", scale, &mut rebuild);

    // A change to or from Like Windows can leave the palette unchanged.
    // It must still recheck the selected radio button.
    assert_ne!(views::topics(&panel) & views::topic::WALL, 0);
    let mut reuse = Vec::new();
    for i in 0..36 {
        let index = if i % 2 == 0 {
            usize::from(!st.look.dark)
        } else {
            2
        };
        let before = st.cfg.look.clone();
        st.cfg.look.theme = values[index];
        assert_eq!(refresh(&before, &st.cfg.look, st.look.dark), Refresh::Reuse);
        let t = Instant::now();
        surface.update(&cx!(), &panel, r, views::topic::ALL, None)?;
        let elapsed = t.elapsed().as_nanos();
        if i >= 6 {
            reuse.push(elapsed);
        }
        for (j, (place, _)) in choices.iter().enumerate() {
            assert_eq!(
                surface.page.spot(*place).unwrap().role,
                Role::Radio(j == index)
            );
        }
    }
    sample(report, "theme_reuse", scale, &mut reuse);

    // Changing material keeps the same theme targets. No dead Tint
    // control should remain with Solid or reduced transparency.
    let transparency = st.look.transparency;
    for (allowed, glass) in [
        (true, smooth_core::config::Glass::Solid),
        (false, smooth_core::config::Glass::Wallpaper),
        (true, smooth_core::config::Glass::Wallpaper),
    ] {
        st.look.transparency = allowed;
        st.cfg.look.glass = glass;
        surface.update(&cx!(), &panel, r, views::topic::ALL, None)?;
        let mut count = 0;
        let mut tint = false;
        for p in surface.page.order() {
            let spot = surface.page.spot(p).unwrap();
            tint |= matches!(spot.act, Act::Slide(Slide::Tint));
            if spot.detail == tr("Theme") {
                assert_eq!(spot.r.h >= 80., allowed);
                count += 1;
            }
        }
        assert_eq!(count, 3);
        assert_eq!(tint, allowed && glass != smooth_core::config::Glass::Solid);
    }
    st.look.transparency = transparency;
    (st.cfg, st.pal) = old;
    Ok(())
}

/// Use the real strip geometry. A misplaced glyph or a neighboring target
/// swallowing a pointer must fail even when the total bar width still fits.
fn verify_bar(
    gfx: &Rc<Gfx>,
    st: &mut State,
    style: &GlassStyle,
    lens: &Lens,
    scale: f32,
    targets: &mut String,
) -> Result<()> {
    use smooth_core::config::Edge;
    let old = st.cfg.bar.edge;
    let mut overflow = false;
    for (width, height) in [(984., 501.), (1440., 900.)] {
        // Match the work-area proofs down to 656 logical pixels.
        if width / scale < 650. {
            continue;
        }
        for edge in [Edge::Top, Edge::Bottom] {
            st.cfg.bar.edge = edge;
            let mut ctx = Ctx {
                apps: 0,
                monitor: 1,
                w: width / scale,
                h: height / scale,
            };
            let row = layout::islands(st, &gfx.shared, &mut ctx, None);
            let cx = Cx {
                gfx,
                st,
                ctx,
                scale,
                lens,
                motion: Motion {
                    reduced: true,
                    ..Default::default()
                },
            };
            for island in [Island::Apps, Island::Status] {
                let at = row
                    .iter()
                    .find(|(i, _)| *i == island)
                    .expect("bar island")
                    .1;
                assert!(
                    at.x >= 0.
                        && at.right() <= ctx.w + 0.01
                        && at.y >= 0.
                        && at.bottom() <= ctx.h + 0.01
                );
                let what = What::Island(island);
                let mut surface = Surface::new(&cx, style, (width, height), &what, at, (0.5, 1.))?;
                let order = surface.page.order();
                assert!(order.len() >= 2);
                for (i, &p) in order.iter().enumerate() {
                    let s = surface.page.spot(p).unwrap();
                    let r = s.r;
                    assert!(r.w >= 40. && r.h >= 39.99, "{island:?} {r:?}");
                    assert!(r.y >= -0.01 && r.bottom() <= at.h + 0.01 && r.right() <= at.w + 0.01);
                    assert!(!s.label.is_empty());
                    assert!(s.feedback_inset >= 2.);
                    for (x, y) in [
                        (r.cx(), r.cy()),
                        (r.cx(), r.y + 1.),
                        (r.cx(), r.bottom() - 1.),
                        (r.x + 1., r.cy()),
                        (r.right() - 1., r.cy()),
                    ] {
                        assert_eq!(surface.page.hit(x, y), Some(p));
                    }
                    let (mut dx, mut dy) = (String::new(), String::new());
                    if let Some(key) = &s.pic {
                        let icon = surface
                            .page
                            .out
                            .sprites
                            .iter()
                            .find(|a| &a.key == key)
                            .unwrap()
                            .r;
                        let (x, y) = (icon.cx() - r.cx(), icon.cy() - r.cy());
                        assert!(x.abs() <= 0.5 && y.abs() <= 1.5);
                        dx = format!("{x:.2}");
                        dy = format!("{y:.2}");
                    } else if island == Island::Apps {
                        assert!(matches!(s.act, Act::Toggle(What::Widget(Island::Apps))));
                        overflow = true;
                    }
                    writeln!(
                        targets,
                        "{width},{height},{scale:.2},{edge:?},{island:?},{i},{:.2},{:.2},{dx},{dy}",
                        r.w, r.h
                    )
                    .unwrap();
                    let page = &mut surface.page;
                    page.hover(&cx, Some(p))?;
                    page.focus(&cx, &what, Some(p))?;
                    page.press(&cx, p, Some(r.center_point()))?;
                    page.press(&cx, p, None)?;
                    page.hover(&cx, None)?;
                    page.focus(&cx, &what, None)?;
                }
            }
        }
    }
    if scale == 1.25 {
        assert!(overflow);
    }
    st.cfg.bar.edge = old;
    Ok(())
}
