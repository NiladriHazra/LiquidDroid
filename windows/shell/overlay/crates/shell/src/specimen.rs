//! Windows-only offscreen evidence from the shell's real view functions.
//! No desktop sampling. The gallery photo and Android reference are local
//! files explicitly supplied by the test harness.
use super::*;
use smooth_compose::material::{Finish, Image, Optic};
use smooth_compose::{lens::Light, Align};

pub(super) fn finish(st: &State) -> Finish {
    use smooth_core::config::Glass;
    match st.cfg.look.glass {
        Glass::Clear => Finish::Clear,
        Glass::Wallpaper => Finish::Regular,
        _ => Finish::Live,
    }
}

pub(super) struct Films {
    pub wall: Rc<Bitmap>,
    pub controls: Option<smooth_compose::lens::Bands<Rc<Bitmap>>>,
}
pub(super) fn frost(wall: &Bitmap, finish: Finish, dark: bool, w: f32, h: f32, dpi: f32) -> Films {
    let plan = crate::plates::Plan::screen(
        (w * dpi).round() as u32,
        (h * dpi).round() as u32,
        dpi,
        finish,
    );
    films(wall, dark, plan)
}

fn films(wall: &Bitmap, dark: bool, plan: crate::plates::Plan) -> Films {
    let original = Pixels {
        w: wall.w,
        h: wall.h,
        bgra: wall.bgra.clone(),
    };
    let source = if (plan.w, plan.h) == (wall.w, wall.h) {
        original
    } else {
        os::wallpaper::crop(&original, plan.w, plan.h)
    };
    let (base, controls) = plan.filter(source, dark, || false).expect("current plate");
    Films {
        wall: Bitmap::new(base.w, base.h, base.bgra),
        controls: controls.map(|b| b.map(|p| Bitmap::new(p.w, p.h, p.bgra))),
    }
}

pub(super) fn surface(
    p: &mut Painter,
    st: &State,
    r: Rect,
    radius: f32,
    back: Option<&Films>,
    recipe: Finish,
    sample: bool,
) {
    let dpi = p.scale;
    p.light = None;
    for i in (1..=18).rev() {
        let g = i as f32 * 1.5;
        p.fill(
            rect(r.x - g, r.y - g + 5.0, r.w + 2. * g, r.h + 2. * g),
            radius + g,
            Color::BLACK.alpha(if st.pal.dark { 0.016 } else { 0.007 }),
        );
    }
    if !st.look.transparency {
        p.fill(r, radius, st.pal.solid);
        p.stroke(r, radius, 1., st.pal.rim);
        return;
    }
    if let Some(Films { wall, controls }) = back {
        let a = p.area();
        let k = (a.w / wall.w as f32).max(a.h / wall.h as f32) * dpi;
        let size = (wall.w as f32 * k, wall.h as f32 * k);
        let o = ((size.0 - a.w * dpi) * 0.5, (size.1 - a.h * dpi) * 0.5);
        let bounds = r.scale(dpi).offset(o.0, o.1);
        let optic = Optic {
            bounds,
            radius: radius * dpi,
            dpi,
            finish: recipe,
            dark: st.pal.dark,
        };
        p.frosted(wall, r, radius);
        let at = r.scale(dpi);
        let phase = (at.x.rem_euclid(1.), at.y.rem_euclid(1.));
        if let Some(lens) = optic.bend_on_grid(
            Image {
                source: wall,
                extent: size,
            },
            phase,
        ) {
            p.grid_image(
                &lens,
                r,
                radius,
                if recipe == Finish::Live { 0.55 } else { 1. },
            );
        }
        p.light = Some(Light {
            map: controls.as_ref().map_or(wall, |m| &m.thin).clone(),
            broad: controls.as_ref().map(|m| m.broad.clone()),
            transmit: controls.is_some(),
            size,
            origin: o,
        });
    }
    // The material chart compares the optical pass itself, before the
    // optional extra contrast protection for desktop labels.
    if !sample {
        let dye = recipe.tint(&st.pal);
        p.fill_gradient(r, radius, &[(0., dye.0), (1., dye.1)], false);
    }
    // A calibrated wallpaper lens contains its own specular lobe.
    // Only Live needs the independent contour over the system blur.
    if recipe != Finish::Live && back.is_some() {
        return;
    }
    let (w, h) = (
        (r.w * dpi).round().max(1.) as u32,
        (r.h * dpi).round().max(1.) as u32,
    );
    let profile = Bitmap::new(w, h, smooth_compose::liquid::edge(w, h, radius * dpi, dpi));
    p.blit(&profile, r, 1.);
    p.stroke(r, radius, 1. / dpi, st.pal.rim);
}

/// A single real panel and the bar at the requested work-area size. Use
/// the shell's own sizes and placement rules. Only the supplied fixture
/// image and demo state are available to this offscreen render.
pub(super) fn desktop(
    gfx: &Rc<Gfx>,
    st: &State,
    scale: f32,
    (w, h): (f32, f32),
    panel: Option<&What>,
) -> Result<(u32, u32, Vec<u8>)> {
    use crate::overlay::{grows_from, in_the_middle, panel_owner};
    let mut ctx = Ctx {
        apps: 10,
        monitor: 1,
        w,
        h,
    };
    let (pw, ph) = ((w * scale).round() as u32, (h * scale).round() as u32);
    let size = |what: &What, ctx| views::size(st, &gfx.shared, ctx, what);
    let grown = panel.and_then(|what| Some((grows_from(st, what)?, size(what, ctx))));
    let places = layout::islands(st, &gfx.shared, &mut ctx, grown);
    let invalid = || {
        windows::core::Error::new(
            windows::Win32::Foundation::E_INVALIDARG,
            "The desktop fixture needs an image and a supported panel with a visible opener.",
        )
    };
    let recipe = finish(st);
    let wall = st.wallpaper.as_ref().ok_or_else(invalid)?;
    let mut layers = Vec::with_capacity(places.len() + 1);
    for &(island, r) in &places {
        let what = match (panel, grown) {
            (Some(what), Some((owner, _))) if island == owner => what.clone(),
            _ => What::Island(island),
        };
        layers.push((what, r));
    }
    if let Some(what) = panel.filter(|_| grown.is_none()) {
        let sz = size(what, ctx);
        let r = if in_the_middle(what) {
            crate::overlay::sheet(st, ctx, what, sz)
        } else {
            let owner = panel_owner(what).ok_or_else(invalid)?;
            let from = places
                .iter()
                .find(|(i, _)| *i == owner)
                .ok_or_else(invalid)?
                .1;
            layout::popover(st, ctx, from, sz)
        };
        layers.push((what.clone(), r));
    }
    if panel.is_some_and(|wanted| !layers.iter().any(|(what, _)| what == wanted)) {
        return Err(invalid());
    }
    let films = st
        .look
        .transparency
        .then(|| frost(wall, recipe, st.pal.dark, w, h, scale));
    let px = gfx.offscreen(pw, ph, scale, |p| {
        p.image(wall, p.area(), 0., 1.);
        for (what, r) in &layers {
            surface(
                p,
                st,
                *r,
                views::radius(what, r.h),
                films.as_ref(),
                recipe,
                false,
            );
            view(p, st, ctx, what, *r);
        }
    })?;
    Ok((pw, ph, px))
}

/// A design review layout with three independent shell states sharing
/// one desktop coordinate system. An interactive desktop opens one at once.
pub(super) fn scene(gfx: &Rc<Gfx>, st: &State, scale: f32) -> Result<(u32, u32, Vec<u8>)> {
    let (w, h) = (1680., 980.);
    let mut ctx = Ctx {
        apps: 10,
        monitor: 1,
        w,
        h,
    };
    let finish = finish(st);
    let frost = st
        .wallpaper
        .as_ref()
        .map(|b| frost(b, finish, st.pal.dark, w, h, scale));
    let (pw, ph) = ((w * scale).round() as u32, (h * scale).round() as u32);
    let pixels = gfx.offscreen(pw, ph, scale, |p| {
        if let Some(wall) = &st.wallpaper {
            p.image(wall, p.area(), 0., 1.);
        }
        let states = [What::Quick(Quick::Main), What::Home, What::Start];
        let sizes = states
            .each_ref()
            .map(|what| views::size(st, &gfx.shared, ctx, what));
        let gap = (w - sizes.iter().map(|s| s.0).sum::<f32>()) / 4.;
        let mut x = gap;
        for (what, (a, b)) in states.iter().zip(sizes) {
            let r = rect(x, h - 112. - b, a, b);
            surface(
                p,
                st,
                r,
                views::radius(what, r.h),
                frost.as_ref(),
                finish,
                false,
            );
            view(p, st, ctx, what, r);
            x += a + gap;
        }
        for (i, r) in layout::islands(st, &gfx.shared, &mut ctx, None) {
            let what = What::Island(i);
            let r = r.offset(0., -12.);
            surface(
                p,
                st,
                r,
                views::radius(&what, r.h),
                frost.as_ref(),
                finish,
                false,
            );
            view(p, st, ctx, &what, r);
        }
    })?;
    Ok((pw, ph, pixels))
}

#[derive(Default)]
struct ErrorStats {
    hist: [Vec<u64>; 4],
    sum: [u64; 4],
}

impl ErrorStats {
    fn push(&mut self, index: usize, err: u8) {
        if self.hist[index].is_empty() {
            self.hist[index].resize(256, 0);
        }
        self.hist[index][err as usize] += 1;
        self.sum[index] += err as u64;
    }
    fn stats(&self, index: usize) -> (u64, f64, usize) {
        let total = self.hist[index].iter().sum::<u64>();
        let mut n = 0;
        let p95 = self.hist[index]
            .iter()
            .position(|v| {
                n += v;
                n * 100 >= total * 95
            })
            .unwrap_or(255);
        (total / 3, self.sum[index] as f64 / total.max(1) as f64, p95)
    }
}

/// Register the original 852×1846 JPEG using the exposed strips in the
/// existing 720×1560 Android shot. No screenshot pixels enter the renderer.
pub(super) fn gallery(
    gfx: &Rc<Gfx>,
    st: &State,
    reference: &str,
    out: &str,
    report: &str,
    monitor: bool,
) -> Result<()> {
    use std::fmt::Write;
    let original = st.wallpaper.as_ref().expect("Lagoon JPEG");
    let (w, h) = (720u32, 1560u32);
    let dpi = 1.875;
    let (fw, fh) = (w as f32 / dpi, h as f32 / dpi);
    assert_eq!((original.w, original.h), (852, 1846));
    let photo = gfx.offscreen(w, h, dpi, |p| {
        // Translation of the overscanned full-bleed image in the gallery.
        let k = 1.00285 * dpi;
        p.blit(
            original,
            rect(-46.3 / k, -140. / k, 852. / k, 1846. / k),
            1.,
        );
        p.fill_gradient(
            p.area(),
            0.,
            &[
                (0., Color::BLACK.alpha(0.29)),
                (0.18, Color::BLACK.alpha(0.)),
                (0.90, Color::BLACK.alpha(0.)),
                (1., Color::BLACK.alpha(0.43)),
            ],
            false,
        );
    })?;
    let original = Bitmap::new(w, h, photo);
    let charts = [
        (
            Finish::Regular,
            rect(18., 146., 348., 148.),
            "Regular Large",
            "Large surfaces",
        ),
        (
            Finish::Clear,
            rect(18., 314., 348., 148.),
            "Clear Large",
            "Deeper refraction",
        ),
    ];
    let filters = charts.map(|(mode, ..)| {
        if monitor {
            frost(&original, mode, false, fw, fh, dpi)
        } else {
            films(
                &original,
                false,
                crate::plates::Plan {
                    w,
                    h,
                    density: dpi,
                    finish: mode,
                },
            )
        }
    });
    // The next three controls have independent registration and masks.
    // Use the same dimensions, colours and blur radii as gallery/materials.rs
    // and controls.rs. The reference is still unopened while they render.
    let controls = [
        ("Grade", rect(18., 491., 348., 32.)),
        ("Appearance", rect(18., 552., 348., 50.)),
        ("Fine tune", rect(18., 622., 348., 50.)),
    ];
    // Same prefiltered maps as retained controls, including the
    // lower-resolution track beneath the three captions.
    let bands = filters[0].controls.as_ref().expect("control maps");
    let thin = &bands.thin;
    let k = (w as f32 / thin.w as f32).max(h as f32 / thin.h as f32);
    let size = (thin.w as f32 * k, thin.h as f32 * k);
    let control_map = Light {
        map: thin.clone(),
        broad: Some(bands.broad.clone()),
        transmit: true,
        size,
        origin: ((size.0 - w as f32) * 0.5, (size.1 - h as f32) * 0.5),
    };
    // The Android inset is measured in *pixels*. 128 physical pixels
    // become 68.2667 DIPs here. Snap both ends exactly as the compositor
    // does for retained controls. Keep the historical masks unchanged.
    let bounds = controls
        .map(|(_, r)| crate::surface::px(r.offset(0., 128. / dpi - 68.), dpi).scale(1. / dpi));
    let pixels = gfx.offscreen(w, h, dpi, |p| {
        p.blit(&original, p.area(), 1.);
        for ((mode, r, name, caption), source) in charts.iter().zip(&filters) {
            surface(p, st, *r, 32., Some(source), *mode, true);
            let ink = rgb(0x10141b);
            p.text(
                name,
                rect(r.x + 24., r.cy() - 31., r.w - 48., 32.),
                Ui::style(22., 500, ink, Align::Left),
            );
            p.text(
                caption,
                rect(r.x + 24., r.cy() + 6., r.w - 48., 23.),
                Ui::style(15., 400, ink.alpha(0.71), Align::Left),
            );
        }
        p.light = Some(control_map.clone());
        let mut ui = Ui::new(
            p,
            st,
            Ctx {
                apps: 0,
                monitor: 1,
                w: fw,
                h: fh,
            },
        );
        let mut items = ["Small", "Medium", "Large"].map(|s| (s.to_string(), false, Act::None));
        items[2].1 = true;
        ui.segments(bounds[0], &items);
        ui.button(bounds[1], None, controls[1].0, Kind::Normal, Act::None);
        ui.button(bounds[2], None, controls[2].0, Kind::Primary, Act::None);
    })?;
    let reference = os::image::load(reference, 2048)?;
    assert_eq!((reference.w, reference.h), (w, h));
    let mut log = String::from("pane,region,pixels,mean_abs_rgb,p95_abs_rgb\n");
    for (_, r, name, _) in charts {
        let a = r.scale(dpi);
        let radius = 32. * dpi;
        let mut errors = ErrorStats::default();
        for j in 0..h {
            for i in 0..w {
                let (x, y) = (i as f32 + 0.5, j as f32 + 0.5);
                let dx = (x - a.cx()).abs() - a.w * 0.5 + radius;
                let dy = (y - a.cy()).abs() - a.h * 0.5 + radius;
                let d = radius - dx.max(0.).hypot(dy.max(0.)) - dx.max(dy).min(0.);
                if d < 0. {
                    continue;
                }
                let p = ((j * w + i) * 4) as usize;
                let label = (68.0..=411.).contains(&x) && (y - a.cy()).abs() <= 64.;
                for k in 0..3 {
                    let err = pixels[p + k].abs_diff(reference.bgra[p + k]);
                    // Publish the whole pane including DirectWrite glyphs,
                    // plus an identical fixed text-free mask on both systems.
                    errors.push(2, err);
                    if !label {
                        errors.push(usize::from(d < 20. * dpi), err);
                    }
                    if dx > -0.53 * radius && dy > -0.53 * radius {
                        errors.push(3, err);
                    }
                }
            }
        }
        for (index, region) in ["face", "rim", "whole", "corners"].into_iter().enumerate() {
            let (count, mean, p95) = errors.stats(index);
            let regular = name.starts_with("Regular");
            match index {
                0 => {
                    assert_eq!(count, 73006);
                    let (average, tail) = if regular { (2.0, 5) } else { (3.5, 10) };
                    assert!(
                        mean < average && p95 <= tail,
                        "{name} face error {mean} / {p95}"
                    );
                }
                1 => {
                    assert_eq!(count, 60387);
                    let (average, tail) = if regular { (3.5, 10) } else { (6.5, 24) };
                    assert!(
                        mean < average && p95 <= tail,
                        "{name} rim error {mean} / {p95}"
                    );
                }
                2 => assert_eq!(count, 177640),
                _ => assert!(count > 20000),
            }
            writeln!(log, "{name},{region},{count},{mean:.4},{p95}").unwrap();
        }
    }
    // Keep the control numbers separate from both large panels. Do not
    // hide font or icon differences in the whole-control measurement.
    let mut component_csv = String::from("control,region,pixels,mean_abs_rgb,p95_abs_rgb\n");
    for (name, r) in controls {
        let bounds = r.scale(dpi);
        let radius = bounds.h * 0.5;
        let mut errors = ErrorStats::default();
        for row in bounds.y.floor() as u32..bounds.bottom().ceil() as u32 {
            for col in bounds.x.floor() as u32..bounds.right().ceil() as u32 {
                let (x, y) = (col as f32 + 0.5, row as f32 + 0.5);
                let (u, v) = ((x - bounds.cx()).abs(), (y - bounds.cy()).abs());
                let d = radius - (u - bounds.w * 0.5 + radius).max(0.).hypot(v);
                if d < 0. {
                    continue;
                }
                let label = if name == "Grade" {
                    v <= 17.
                        && [0.5, 1.5, 2.5]
                            .iter()
                            .any(|i| (x - (bounds.x + bounds.w * i / 3.)).abs() <= 56.)
                } else {
                    u <= 112. && v <= 22.
                };
                let offset = ((row * w + col) * 4) as usize;
                for channel in offset..offset + 3 {
                    let err = pixels[channel].abs_diff(reference.bgra[channel]);
                    errors.push(2, err);
                    errors.push(if label { 3 } else { usize::from(d < 8. * dpi) }, err);
                }
            }
        }
        for (index, region) in ["face", "rim", "whole", "label_area"]
            .into_iter()
            .enumerate()
        {
            let (count, mean, p95) = errors.stats(index);
            assert!(count > 1000);
            writeln!(component_csv, "{name},{region},{count},{mean:.4},{p95}").unwrap();
        }
    }
    let components = std::path::Path::new(report).with_file_name(if monitor {
        "monitor-controls.csv"
    } else {
        "control-optics.csv"
    });
    std::fs::write(components, component_csv).expect("control measurement");
    std::fs::write(report, log).expect("material measurement");
    os::image::save_png(std::path::Path::new(out), &Pixels { w, h, bgra: pixels })
}
