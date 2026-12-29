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

pub(super) fn exercise(gfx: &Rc<Gfx>, st: &mut State, file: &str) -> Result<()> {
    let ctx = Ctx {
        apps: 10,
        monitor: 1,
        w: 1600.,
        h: 1024.,
    };
    let mut report = String::from("operation,scale,samples,p50_ns,p95_ns,p99_ns,max_ns\n");
    let lens = Lens::new(gfx)?;
    let panel = What::Quick(Quick::Main);
    let (w, h) = views::size(st, &gfx.shared, ctx, &panel);
    let start = st.sound.volume;
    let rect = rect(80., 100., w, h);
    for scale in [1., 1.25, 1.5, 2.] {
        let wall = st.wallpaper.as_ref().expect("test image");
        let finish = smooth_compose::material::Finish::Regular;
        let map = specimen::frost(wall, finish, st.pal.dark, ctx.w, ctx.h);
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
        for phase in 0..2 {
            for i in 0..128 {
                let x = track.x + track.w * (0.345 + ((i * 37) % 113) as f32 * 0.0027);
                let t = Instant::now();
                let value = value_at(track, false, x);
                st.sound.volume = value;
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
        let (mut open, mut collapse) = (Vec::new(), Vec::new());
        for i in 0..36 {
            for (what, at, curve, values) in [
                (&island, compact, motion.retreat(), &mut collapse),
                (&panel, rect, motion.panel(), &mut open),
            ] {
                let begin = Instant::now();
                surface.update(&context!(), what, at, views::topic::ALL, curve)?;
                let submitted = begin.elapsed().as_nanos();
                if i >= 4 {
                    values.push(submitted);
                }
                // The latest target must win regardless of the last frame.
                let target = surface.glass.target().rect;
                assert!((target.w - at.w * scale).abs() <= 1.);
                assert!((target.bottom() - rect.bottom() * scale).abs() <= 1.);
                let _ = surface.tick(Instant::now() + Duration::from_secs(3));
            }
        }
        sample(&mut report, "open_submit", scale, &mut open);
        sample(&mut report, "collapse_submit", scale, &mut collapse);
        motion.reduced = true;
        surface.redo(&context!(), &style)?;
        for (place, kind, _) in points {
            assert!(surface
                .page
                .meter(&context!(), place, &kind, 0., Some(-25.))?);
            assert!(surface.page.meter(&context!(), place, &kind, 1., None)?);
        }
        assert_eq!(surface.glass.left(Instant::now()), Duration::ZERO);
    }
    std::fs::write(file, report).expect("native interaction report");
    Ok(())
}
