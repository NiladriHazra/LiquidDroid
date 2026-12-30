//! Lifted switch optics from LiquidDroid controls.rs, dynamics.rs and
//! lens.wgsl::transmission (Apache-2.0). Windows keeps a transparent layer
//! over its own rail. The sample is analytical, so it requires neither a
//! screen read nor a copy of the surrounding desktop. Adapted 2026-12-30.
use crate::{liquid::sample, material::gloss, Bitmap};
use smooth_shapes::color::{rgb, Color};
use std::rc::Rc;

pub const WIDTH: f32 = 52.;
pub const K: f32 = WIDTH / 63.;
pub const HEIGHT: f32 = 28. * K;
pub const TRAVEL: f32 = 22. * K;
pub const HELD: (f32, f32) = (58., 38.333333);
pub const AT_REST: (f32, f32) = (37., 24.);
pub const PLATE: (f32, f32) = (64., 58.);

pub fn tint(dark: bool, on: bool) -> Color {
    rgb(match (dark, on) {
        (true, true) => 0x30d158,
        (false, true) => 0x34c759,
        (true, false) => 0x59595e,
        (false, false) => 0xc5c5c7,
    })
}

fn tail(z: f32) -> f32 {
    let d = z.clamp(-2., 2.);
    let q = d * d;
    (0.5 - d * (0.560546 - q * (0.168213 - q * (0.0344543 - 0.00295448 * q)))).clamp(0., 1.)
}

fn capsule(x: f32, y: f32, w: f32, h: f32) -> f32 {
    let dx = (x.abs() - (w - h) * 0.5).max(0.);
    (dx * dx + y * y).sqrt() - h * 0.5
}

/// Stored at final physical resolution. The neutral portion around the
/// curved rail remains transparent over both wallpaper and Live glass.
pub fn lifted(w: u32, h: u32, dark: bool, on: bool) -> Option<Rc<Bitmap>> {
    optical(w, h, dark, on, None)
}

/// Geometry shared between the pointer, the static view and the compositor.
/// The hit target is larger than the glass. Raising the thumb never alters
/// its end stops, even when the pointer travels outside the rail.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rail {
    pub knob: f32,
    pub thickness: f32,
}
impl Rail {
    pub const SETTINGS: Self = Self {
        knob: 37.,
        thickness: 6.,
    };
    pub const MIXER: Self = Self {
        knob: 22.,
        thickness: 5.,
    };
    pub const SEEK: Self = Self {
        knob: 14.,
        thickness: 4.,
    };
    pub fn center(self, width: f32, value: f32) -> f32 {
        let travel = (width - self.knob).max(0.);
        width * 0.5 + travel * (value.clamp(0., 1.) - 0.5)
    }
    pub fn value(self, width: f32, x: f32) -> f32 {
        ((x - self.knob * 0.5) / (width - self.knob).max(1.)).clamp(0., 1.)
    }
    pub fn cap(self, w: u32, h: u32, dark: bool, color: Color) -> Option<Rc<Bitmap>> {
        optical(
            w,
            h,
            dark,
            false,
            Some((color, self.thickness * AT_REST.0 / self.knob)),
        )
    }
}

fn optical(w: u32, h: u32, dark: bool, on: bool, rail: Option<(Color, f32)>) -> Option<Rc<Bitmap>> {
    if !(8..=512).contains(&w) || !(8..=512).contains(&h) {
        return None;
    }
    let dpi = w as f32 / PLATE.0;
    let (lw, lh) = if rail.is_some() {
        (AT_REST.0 * 1.55, AT_REST.1 * 1.55)
    } else {
        HELD
    };
    let ink = rail.map_or_else(|| tint(dark, on), |r| r.0);
    let track = [ink.b, ink.g, ink.r];
    let mut out = vec![0; (w * h * 4) as usize];
    for (n, px) in out.chunks_exact_mut(4).enumerate() {
        let x = (n as u32 % w) as f32 + 0.5 - w as f32 * 0.5;
        let y = (n as u32 / w) as f32 + 0.5 - h as f32 * 0.5;
        let (x, y) = (x / dpi, y / dpi);
        let dx = x.signum() * (x.abs() - (lw - lh) * 0.5).max(0.);
        let len = (dx * dx + y * y).sqrt().max(0.0001);
        let (nx, ny) = (dx / len, y / len);
        let d = lh * 0.5 - len;
        let pixel = (nx.abs() + ny.abs()).max(0.01) / dpi;
        let mask = (0.5 + d / pixel).clamp(0., 1.);
        let offset = capsule(x, y - 8., lw, lh);
        let ring = (tail(offset * 0.23570226) - tail((offset + 4.) * 0.23570226)).max(0.)
            * if dark { 0.40 } else { 0.15 };
        let depth = d + 2. / 3.;
        let strip =
            (0.5 + depth / pixel).clamp(0., 1.) * (0.5 + (1. - depth) / pixel).clamp(0., 1.);
        let key = if depth < 1. {
            strip * (1. - 0.75 * depth.max(0.)) * ((nx.abs() + 0.5) * 2. / 3.).max(2. / 3.)
        } else {
            0.
        };
        let outside = ring + (1. - ring) * 0.34 * key;
        if mask == 0. {
            px[3] = (outside * 255. + 0.5) as u8;
            continue;
        }
        let inner = sample(d / (lh * 0.18))[0] * lh * 0.30;
        let outward = 9. * sample((d + inner) / 36.)[0];
        let x0 = x + if on { 11. } else { -11. };
        let sx = x0 + nx * (outward - inner);
        let sy = y + ny * (outward - inner);
        let depth = if let Some((_, thick)) = rail {
            sy.abs() - thick * 0.5
        } else {
            capsule(sx, sy, 63., 28.)
        };
        let coverage = (0.5 - depth / pixel).clamp(0., 1.);
        let under = capsule(x, y - 7., lw, lh);
        let edge = gloss(d.max(0.), ny.abs(), pixel);
        let alpha = mask * (0.16 + 0.84 * coverage).max(edge);
        let color = track.map(|v| 0.87 + (v - 0.87) * coverage);
        let luma = color[0] * 0.0722 + color[1] * 0.7152 + color[2] * 0.2126;
        let top = 1. - 0.06 * tail(-under / 3.);
        for (out, channel) in px.iter_mut().zip(color) {
            let c = (channel + 0.10 * (1. - luma)) * (1. - ring);
            let c = c * (1. - key * 0.30 * (3. - 2. * c)).max(0.) * top;
            let c = c + edge * (0.176 * c + 0.147 - 0.264 * luma);
            *out = (255. * alpha * c.clamp(0., 1.) + 0.5) as u8;
        }
        px[3] = (255. * (alpha + (1. - alpha) * outside) + 0.5) as u8;
    }
    Some(Bitmap::new(w, h, out))
}

#[test]
fn liquid_switch_bends_its_own_rail_at_every_scale() {
    assert!(lifted(0, 100, false, false).is_none());
    for k in [1., 1.25, 1.50, 1.75, 2., 3.] {
        let w = (PLATE.0 * k * K).round() as u32;
        let h = (PLATE.1 * k * K).round() as u32;
        for dark in [true, false] {
            let off = lifted(w, h, dark, false).unwrap();
            let on = lifted(w, h, dark, true).unwrap();
            let mid = ((h / 2 * w + w / 2) * 4) as usize;
            assert_eq!(on.bgra[mid + 3], 255);
            assert!(on.bgra[mid + 1] > on.bgra[mid + 2] + 85);
            assert!(off.bgra[mid + 1].abs_diff(off.bgra[mid + 2]) < 4);
            for b in [&on, &off] {
                assert_eq!(&b.bgra[..4], &[0; 4]);
                assert!(b
                    .bgra
                    .chunks_exact(4)
                    .all(|c| c[..3].iter().all(|v| *v <= c[3])));
                assert!(
                    b.bgra
                        .chunks_exact(4)
                        .filter(|c| (16..240).contains(&c[3]))
                        .count()
                        > w as usize
                );
            }
        }
    }
}

/// Relative finger travel is decoded in interface units. A tap toggles,
/// a drag must clear the midpoint, and a competing change always wins.
#[derive(Clone, Copy)]
pub struct Drag {
    start: bool,
    scale: f32,
    dragged: bool,
}
impl Drag {
    pub fn new(start: bool, projection: f32) -> Self {
        Self {
            start,
            scale: projection.clamp(0.5, 2.),
            dragged: false,
        }
    }
    pub fn preview(&mut self, dx: f32) -> Option<f32> {
        let delta = dx / self.scale;
        self.dragged |= delta.abs() >= 3.;
        self.dragged
            .then(|| (self.start as u8 as f32 + delta / TRAVEL).clamp(0., 1.))
    }
    pub fn change(mut self, dx: f32, current: bool) -> bool {
        if self.start != current || !dx.is_finite() {
            return false;
        }
        self.preview(dx).map_or(true, |v| (v >= 0.5) != current)
    }
}
#[test]
fn liquid_switch_taps_reversals_competing_changes_and_last_sample() {
    for initial in [true, false] {
        for k in [0.71, 1., 1.25, 1.5, 2.] {
            let d = if initial { -TRAVEL * k } else { TRAVEL * k };
            let mut drag = Drag::new(initial, k);
            assert!(drag.change(0., initial));
            assert!(!drag.change(0., !initial));
            assert!(!drag.change(0.45 * d, initial));
            assert!(drag.change(0.60 * d, initial));
            assert_eq!(drag.preview(d), Some((!initial) as u8 as f32));
            assert!(!drag.change(0., initial));
            assert!(drag.change(d, initial));
            assert!(!drag.change(d, !initial));
        }
    }
}

#[test]
fn liquid_rail_lift_preserves_contacts_and_detail_in_both_themes() {
    for rail in [Rail::SETTINGS, Rail::MIXER, Rail::SEEK] {
        for width in [72., 132., 168., 223.8, 312.] {
            for i in 0..=200 {
                let v = i as f32 / 200.;
                assert!((rail.value(width, rail.center(width, v)) - v).abs() < 1e-5);
            }
            assert_eq!(rail.value(width, -880.), 0.);
            assert_eq!(rail.value(width, width + 880.), 1.);
        }
        for dpi in [1., 1.25, 1.5, 1.75, 2., 3.] {
            let k = rail.knob / AT_REST.0 * dpi;
            let (w, h) = ((PLATE.0 * k).round() as u32, (PLATE.1 * k).round() as u32);
            for dark in [true, false] {
                let a = rail.cap(w, h, dark, rgb(0x0088ff)).unwrap();
                let b = rail.cap(w, h, dark, rgb(0x999999)).unwrap();
                assert_ne!(a.bgra, b.bgra);
                let alpha = |x, y| a.bgra[((y * w + x) * 4 + 3) as usize];
                assert_eq!(alpha(0, 0), 0);
                assert!(alpha(w / 2, h / 2) > 235);
                assert!(a
                    .bgra
                    .chunks_exact(4)
                    .all(|p| p[..3].iter().all(|&c| c <= p[3])));
            }
        }
    }
}
