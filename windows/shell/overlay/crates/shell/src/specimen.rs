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

pub(super) fn frost(wall: &Bitmap, finish: Finish, dark: bool, w: f32, h: f32) -> Rc<Bitmap> {
    let mut px = Pixels {
        w: wall.w,
        h: wall.h,
        bgra: wall.bgra.clone(),
    };
    let k = (w / wall.w as f32).max(h / wall.h as f32);
    let blur = if finish == Finish::Live {
        13.
    } else {
        finish.diffusion()
    };
    px.diffuse(blur / k);
    finish.grade(&mut px.bgra, dark);
    Bitmap::new(px.w, px.h, px.bgra)
}

pub(super) fn surface(
    p: &mut Painter,
    st: &State,
    r: Rect,
    radius: f32,
    back: Option<&Rc<Bitmap>>,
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
    if let Some(wall) = back {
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
            map: wall.clone(),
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
        .map(|b| frost(b, finish, st.pal.dark, w, h));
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
    let filters = charts.map(|(mode, ..)| frost(&original, mode, false, fw, fh));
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
    std::fs::write(report, log).expect("material measurement");
    os::image::save_png(std::path::Path::new(out), &Pixels { w, h, bgra: pixels })
}
