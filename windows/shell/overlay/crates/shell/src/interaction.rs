//! Hosted integration probe. Connected to in-memory Windows Composition
//! surfaces only. Never send an audio, monitor, input or taskbar command.
use super::*;
use crate::controls::value_at;
use crate::surface::{Cx, Place, Surface};
use smooth_compose::{Backdrop, GlassStyle, parts::Lens};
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
        let wall = st.desktops.get(&1).expect("test image");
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
            (0.70, 1.),
            (0., 1.),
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
                let x = track.x + track.h / 2. + (track.w - track.h) * i as f32 / 100.;
                let value = value_at(track, true, false, x);
                assert!((value - (i as f32 / 100.).clamp(0., 1.)).abs() < 0.0001);
                if let Slide::Brightness(id) = kind {
                    st.screens
                        .iter_mut()
                        .find(|s| s.monitor == *id)
                        .unwrap()
                        .level = value;
                } else {
                    st.sound.volume = value;
                }
                surface.update(&context!(), &panel, rect, views::topic::LEVEL, None)?;
                assert_eq!(surface.page.spot(place).unwrap().value, value);
            }
        }
        st.screens[0].level = 0.7;
        // Compare matching values inside one glyph range. Full update is
        // the former invalidation pattern on this build, not a historical
        // executable. These durations measure submission, not scanout.
        let &(place, _, track) = points.iter().find(|(_, k, _)| *k == Slide::Volume).unwrap();
        let mut redraw = Vec::new();
        let mut retained = Vec::new();
        let mut input = Vec::new();
        for phase in 0..2 {
            for i in 0..128 {
                let x = track.x + track.w * (0.345 + ((i * 37) % 113) as f32 * 0.0027);
                let t = Instant::now();
                let value = value_at(
                    std::hint::black_box(track),
                    true,
                    false,
                    std::hint::black_box(x),
                );
                st.sound.volume = std::hint::black_box(value);
                let mapped = t.elapsed().as_nanos();
                if i >= 8 {
                    input.push(mapped);
                }
                let t = Instant::now();
                if phase == 0 {
                    surface.update(&context!(), &panel, rect, views::topic::SOUND, None)?;
                } else {
                    surface.update(&context!(), &panel, rect, views::topic::LEVEL, None)?;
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
        st.sound.volume = start;
        surface.update(&context!(), &panel, rect, views::topic::LEVEL, None)?;
        // Exercise actual visual ownership and release, including a
        // reduced-motion redraw, without calling a system action.
        let (mut hits, mut hover, mut press) = (vec![], vec![], vec![]);
        for i in 0..120 {
            let p = Place::Chrome(i % surface.page.out.spots.len());
            let center = surface.page.spot(p).unwrap().r.center_point();
            let t = Instant::now();
            let under = surface.page.hit(center.0, center.1);
            hits.push(t.elapsed().as_nanos());
            assert_eq!(under, Some(p), "Quick settings control {i} {center:?}");
            let t = Instant::now();
            surface.page.hover(&context!(), Some(p))?;
            hover.push(t.elapsed().as_nanos());
            let t = Instant::now();
            surface.page.press(&context!(), p, Some(center))?;
            surface.page.press(&context!(), p, None)?;
            press.push(t.elapsed().as_nanos());
            surface.page.hover(&context!(), None)?;
        }
        sample(&mut report, "hit_input", scale, &mut hits);
        sample(&mut report, "hover_submit", scale, &mut hover);
        sample(&mut report, "press_release_submit", scale, &mut press);
        // Exercise both directions including reversals before the previous
        // animation settles. Release old pages on the same schedule as tick.
        let island = What::Island(Island::Status);
        let (cw, ch) = views::size(st, &gfx.shared, ctx, &island);
        let compact = smooth_core::rect(rect.cx() - cw * 0.5, rect.bottom() - ch, cw, ch);
        let (mut open, mut collapse) = (Vec::new(), Vec::new());
        for i in 0..36 {
            for (what, at, curve, values) in [
                (&island, compact, motion.retreat(), &mut collapse),
                (&panel, rect, motion.panel(), &mut open),
            ] {
                let begin = Instant::now();
                surface.update(&context!(), what, at, views::topic::ALL, curve)?;
                let submitted = begin.elapsed().as_nanos();
                if (4..36).contains(&i) {
                    values.push(submitted);
                }
                // The latest target must win regardless of the last frame.
                let target = surface.glass.target().rect;
                assert!((target.w - at.w * scale).abs() <= 1.);
                assert!((target.bottom() - rect.bottom() * scale).abs() <= 1.);
                let (x, y) = surface.local(at.cx(), at.cy()).unwrap();
                assert!((x - at.w / 2.).abs() < 0.01 && (y - at.h / 2.).abs() < 0.01);
                // Advance only the retirement clock. Presentation is measured
                // independently with the compositor visual readback.
                let _ = surface.tick(Instant::now() + Duration::from_secs(3));
            }
        }
        sample(&mut report, "open_submit", scale, &mut open);
        sample(&mut report, "collapse_submit", scale, &mut collapse);
        motion.reduced = true;
        surface.update(&context!(), &panel, rect, views::topic::ALL, motion.panel())?;
        assert_eq!(surface.glass.left(Instant::now()), Duration::ZERO);
        verify_drag(&context!(), &style, &mut report)?;
        verify_appearance(gfx, st, &style, &lens, scale, &mut report)?;
        verify_bar(gfx, st, &style, &lens, scale, &mut targets)?;
    }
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
    use crate::surface::Pull;
    use smooth_core::config::Glass;
    let mut log = String::from(
        "width,height,dpi,layout,page,panel_w,panel_h,controls,hit_centers,editor_reachable,overflow_dip\n",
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
        let style = GlassStyle::new(gfx, Backdrop::Solid, scale, (0.7, 1.), (0., 1.))?;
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
                ("vpn", What::Quick(Quick::Vpn)),
                ("islands", What::Settings(Page::Islands)),
                ("windows", What::Settings(Page::Apps)),
                ("quick_options", What::Settings(Page::Quick)),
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
                    layout::settings(st, ctx, st.settings_at).0
                } else {
                    rect(10., 10., w, h)
                };
                assert!(
                    w <= ctx.w && h <= ctx.h,
                    "{name}: {w} x {h} on {width} x {height} @ {scale}"
                );
                let mut s = Surface::new(
                    &cx,
                    &style,
                    (width as f32, height as f32),
                    &what,
                    at,
                    (0.5, 1.),
                )?;
                let order = s.page.order();
                let overflow = crate::viewport::height(st, ctx, &what, h) - h;
                if overflow > 1. {
                    // This point belongs to the outer page, never an embedded list.
                    let at = Some((1., 1.));
                    let first = order[0];
                    let y = s.page.place(first).unwrap().y;
                    for _ in 0..2 {
                        assert!(s.page.finger(&cx, &what, at, Pull::By(9000.))?);
                        let moved = y - s.page.place(first).unwrap().y;
                        assert!(
                            (moved - overflow).abs() <= 1.,
                            "touch failed on {name} at {scale}: {moved} vs {overflow}"
                        );
                        let wheel = crate::win::Wheel {
                            delta: 12000,
                            fine: true,
                        };
                        assert!(s.page.scroll(&cx, &what, at, wheel)?);
                        if crate::win::wheel_lines() == 0 {
                            s.page.finger(&cx, &what, at, Pull::By(-9000.))?;
                        }
                        assert!((y - s.page.place(first).unwrap().y).abs() <= 0.01);
                    }
                }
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
                writeln!(
                    log,
                    "{width},{height},{scale:.2},{layout},{name},{w:.1},{h:.1},{},{centers},{edited},{overflow:.1}",
                    order.len()
                )
                .unwrap();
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
    verify_panels(gfx, &lens, &dest.with_file_name("anchors.csv"))?;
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
        let at = layout::settings(st, ctx, st.settings_at).0;
        assert_eq!((at.w, at.h), size);
        assert!(at.x >= 0. && at.right() <= ctx.w);
        assert!(at.y >= 0. && at.bottom() <= ctx.h);
        assert!(!islands.is_empty());
        for by in [
            (-9000., -9000.),
            (9000., 9000.),
            (-9000., 9000.),
            (9000., -9000.),
        ] {
            let (at, clamped) = layout::settings(st, ctx, by);
            assert!(
                at.x >= 0.
                    && at.right() <= ctx.w + 0.01
                    && at.y >= 0.
                    && at.bottom() <= ctx.h + 0.01
            );
            assert_eq!(layout::settings(st, ctx, clamped).0, at);
        }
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

/// Run the same pointer coordinates with the previous eager redraw policy
/// and the retained sheet. Wall time covers CPU and Composition submission,
/// never GPU presentation. Release includes the final wallpaper sample.
fn verify_drag(cx: &Cx, style: &GlassStyle, report: &mut String) -> Result<()> {
    let (ctx, scale) = (cx.ctx, cx.scale);
    let panel = What::Settings(Page::Look);
    let size = (ctx.w * scale, ctx.h * scale);
    let center = layout::settings(cx.st, ctx, (0., 0.)).0;
    let (mut input, mut release) = (Vec::new(), Vec::new());
    for eager in [true, false] {
        let mut sheet = Surface::new(cx, style, size, &panel, center, (0.5, 0.5))?;
        let close = sheet
            .page
            .out
            .spots
            .iter()
            .position(|s| matches!(s.act, Act::Close))
            .unwrap();
        let at = sheet
            .page
            .spot(Place::Chrome(close))
            .unwrap()
            .r
            .center_point();
        let mut moves = Vec::new();
        // Two warmups. Alternate directions and include out-of-bounds input.
        for pass in 0..10 {
            let sign = if pass % 2 == 0 { 1. } else { -1. };
            let mut end = center;
            for step in 1..=6 {
                let delta = (sign * step as f32 * 67., (step * 26 - pass * 11) as f32);
                let begin = Instant::now();
                let (r, _) = layout::settings(cx.st, ctx, std::hint::black_box(delta));
                let mapping = begin.elapsed().as_nanos();
                let begin = Instant::now();
                if eager {
                    sheet.update(cx, &panel, r, 0, None)?;
                } else {
                    sheet.drag_to(cx, r)?;
                }
                let submitted = begin.elapsed().as_nanos();
                if pass >= 2 {
                    moves.push(submitted);
                    if !eager {
                        input.push(mapping);
                    }
                }
                let bounds = sheet.glass.target().rect;
                assert_eq!(bounds, crate::surface::px(r, scale));
                assert!(
                    bounds.x >= 0.
                        && bounds.y >= 0.
                        && bounds.right() <= size.0
                        && bounds.bottom() <= size.1
                );
                let (x, y) = sheet.local(r.x + at.0, r.y + at.1).unwrap();
                assert_eq!(sheet.page.hit(x, y), Some(Place::Chrome(close)));
                end = r;
            }
            if !eager {
                let begin = Instant::now();
                sheet.update(cx, &panel, end, views::topic::VIEW, None)?;
                if pass >= 2 {
                    release.push(begin.elapsed().as_nanos());
                }
            }
        }
        sample(
            report,
            if eager {
                "drag_eager_submit"
            } else {
                "drag_submit"
            },
            scale,
            &mut moves,
        );
    }
    sample(report, "drag_bounds_input", scale, &mut input);
    sample(report, "drag_release_submit", scale, &mut release);
    Ok(())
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
    use smooth_core::appearance::{Refresh, dark, refresh};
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
    let r = layout::settings(st, ctx, st.settings_at).0;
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
        assert!(spot.r.h >= 24. && !spot.label.is_empty());
        let t = Instant::now();
        change(&mut st.cfg);
        let mapped = t.elapsed().as_nanos();
        assert_eq!(st.cfg.look.theme, values[index]);
        let t = Instant::now();
        st.colour(dark(st.cfg.look.theme, st.look.dark), st.accent);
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
        st.colour(dark(theme, st.look.dark), st.accent);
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
    assert_ne!(views::topics(&panel) & views::topic::VIEW, 0);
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

    // Keep the upstream Theme and Tint selectors, including the system
    // transparency restriction, and the original accessible radio states.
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
                assert!(spot.r.h >= 24.);
                count += 1;
            }
        }
        assert_eq!(count, 3);
        assert!(tint);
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
                assert!(!order.is_empty());
                for (i, &p) in order.iter().enumerate() {
                    let s = surface.page.spot(p).unwrap();
                    let r = s.r;
                    assert!(r.w >= 23.99 && r.h >= 23.99, "{island:?} {r:?}");
                    assert!(
                        r.y >= -0.01 && r.bottom() <= at.h + 0.01 && r.right() <= at.w + 0.01,
                        "{island:?} at {at:?} {r:?}"
                    );
                    assert!(!s.label.is_empty());
                    for (x, y) in [
                        (r.cx(), r.cy()),
                        (r.cx(), r.y + 1.),
                        (r.cx(), r.bottom() - 1.),
                        (r.x + 1., r.cy()),
                        (r.right() - 1., r.cy()),
                    ] {
                        assert_eq!(
                            surface.page.hit(x, y),
                            Some(p),
                            "{island:?} {x},{y} {p:?} {r:?}"
                        );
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
                        assert!(
                            x.abs() <= 0.5 && y.abs() <= 1.5,
                            "{island:?} {key} icon {icon:?} cell {r:?}"
                        );
                        dx = format!("{x:.2}");
                        dy = format!("{y:.2}");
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
    st.cfg.bar.edge = old;
    Ok(())
}

/// Verify both owners in a crowded fixture, including a tray taller than
/// the work area. No handles are assigned to the test icons and none of
/// their actions are invoked. Operate on the same surfaces as navigation.
fn verify_panels(gfx: &Rc<Gfx>, lens: &Lens, path: &std::path::Path) -> Result<()> {
    use crate::surface::px;
    use smooth_core::config::{Bar, Meters, Zone};
    let mut log = String::from(
        "width,height,dpi,edge,distance,floating,rtl,page,x,y,w,h,other_islands,focused\n",
    );
    let mut st = super::demo(true, None, None);
    st.cfg.bar = Bar::default();
    st.cfg.bar.meters = Meters::Compact;
    st.cfg.bar.put(Island::Cpu, Some(Zone::Left));
    st.cfg.bar.tray_arrow = true;
    st.cfg.bar.toggle_tray_pin("fixture-0");
    for n in 0..47 {
        let mut icon = os::tray::Icon::default();
        icon.pin_key = format!("fixture-{n}");
        icon.tip = format!("Tray item {n}");
        icon.image = Some(
            os::image::Pixels {
                w: 1,
                h: 1,
                bgra: vec![255; 4],
            }
            .into(),
        );
        st.tray.push(icon);
    }
    let motion = Motion {
        reduced: true,
        ..Default::default()
    };
    for (width, height, scale) in [
        (984., 501., 1.),
        (984., 501., 1.25),
        (984., 501., 1.5),
        (1440., 900., 1.),
        (640., 400., 1.),
        (1280., 720., 2.),
    ] {
        let style = GlassStyle::new(gfx, Backdrop::Solid, scale, (0.7, 1.), (0., 1.))?;
        for edge in [Edge::Bottom, Edge::Top] {
            for distance in [0., 8., 24.] {
                for float in [false, true] {
                    for rtl in [false, true] {
                        st.rtl = rtl;
                        st.cfg.bar.edge = edge;
                        st.cfg.bar.distance = distance;
                        st.cfg.bar.floating_panels = float;
                        for (name, what) in [
                            ("quick", What::Quick(Quick::Main)),
                            ("pin", What::Quick(Quick::Tray)),
                            ("tray", What::Widget(Island::Tray)),
                        ] {
                            let mut ctx = Ctx {
                                w: width / scale,
                                h: height / scale,
                                apps: 0,
                                monitor: 1,
                            };
                            let (row, panel) =
                                super::desktop_layout(gfx, &st, &mut ctx, Some(&what), true);
                            let (r, _) = panel.expect("visible");
                            let b = px(r, scale);
                            let owner = overlay::panel_owner(&what).unwrap();
                            assert!(
                                b.x >= 0.
                                    && b.y >= 0.
                                    && b.right() <= width
                                    && b.bottom() <= height,
                                "{name} {b:?} outside {width} x {height} @{scale} {edge:?} gap {distance}"
                            );
                            for &(i, other) in &row {
                                let c = px(other, scale);
                                assert!(float || i != owner);
                                assert!(
                                    b.right() <= c.x
                                        || c.right() <= b.x
                                        || b.bottom() <= c.y
                                        || c.bottom() <= b.y,
                                    "{name} {b:?} overlaps {i:?} {c:?} at {width} x {height} @{scale} {edge:?}"
                                );
                                if float && i == owner && owner == Island::Tray {
                                    let anchor = layout::anchored(&what, Rect::default(), &row);
                                    assert_eq!(anchor, other);
                                    assert_eq!(
                                        layout::popover(
                                            &st,
                                            ctx,
                                            other,
                                            views::size(&st, &gfx.shared, ctx, &what)
                                        ),
                                        r
                                    );
                                }
                            }
                            let mut focused = 0;
                            if !rtl && edge == Edge::Bottom && distance == 8. {
                                let cx = Cx {
                                    gfx,
                                    st: &st,
                                    motion,
                                    scale,
                                    ctx,
                                    lens,
                                };
                                let mut surface = Surface::new(
                                    &cx,
                                    &style,
                                    (width, height),
                                    &what,
                                    r,
                                    (0.5, 1.),
                                )?;
                                let page = &mut surface.page;
                                assert!(
                                    page.order().len() >= if name == "quick" { 20 } else { 46 }
                                );
                                for p in page.order() {
                                    page.focus(&cx, &what, Some(p))?;
                                    let t = page.place(p).unwrap();
                                    assert!(
                                        t.y >= -0.501 && t.bottom() <= r.h + 0.501,
                                        "{name} clipped {t:?} in {r:?} at {scale}x"
                                    );
                                    assert_eq!(
                                        page.hit(t.cx(), t.cy()),
                                        Some(p),
                                        "{name} hit {p:?} in {r:?}"
                                    );
                                    focused += 1;
                                }
                            }
                            writeln!(log,"{width},{height},{scale},{edge:?},{distance},{float},{rtl},{name},{},{},{},{},{},{focused}",b.x,b.y,b.w,b.h,row.len()).unwrap();
                        }
                    }
                }
            }
        }
    }
    std::fs::write(path, log).expect("anchor report");
    Ok(())
}
