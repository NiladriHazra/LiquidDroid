//! LiquidDroid Windows. Port of the display-space optical equations in
//! library/glass/src/lens.wgsl (Apache-2.0), adapted 2026-12-29.
//! Put the flat part in a monitor texture. Only the curved band needs a
//! separate image. Text never enters either pass. All coordinates here
//! are physical pixels including on displays to the left of the primary.
use crate::{liquid::sample, Bitmap};
use smooth_shapes::color::{Color, Palette};
use smooth_shapes::Rect;
use std::rc::Rc;

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Finish {
    // System compositor provides the blurred face in this mode.
    #[default]
    Live,
    Regular,
    Clear,
}

impl Finish {
    /// Diffusion in DIPs, before transmission. A system brush supplies its
    /// own diffusion. Live only needs a soft copy for the glass perimeter.
    pub fn diffusion(self) -> f32 {
        match self {
            Self::Clear => 1.45,
            Self::Regular => 12.25,
            Self::Live => 5.,
        }
    }

    /// Surface dye is independent of the edge rays. Map the whole Tint
    /// range without clipping its low end. Live needs more protection
    /// because the incoming compositor image can be pure white or black.
    /// The wallpaper modes already compress highlights in grade().
    pub fn tint(self, p: &Palette) -> (Color, Color) {
        let v = p.tint.0.a;
        let a = match (self, p.dark) {
            (Self::Live, true) => 0.737 + 0.24 * v,
            (Self::Live, false) => 0.120 + 0.87 * v,
            (Self::Regular, true) => v - 0.24,
            (Self::Regular, false) => 0.70 * v - 0.30,
            (Self::Clear, true) => 0.245 + 0.72 * v,
            (Self::Clear, false) => 0.25 + 0.53 * v,
        };
        (p.tint.0.alpha(a), p.tint.1.alpha((a + 0.058).min(0.97)))
    }

    /// BGRA, sRGB display space. Separate chroma from luminance before
    /// reducing highlights. One pass per wallpaper or theme, never per tick.
    pub fn grade(self, data: &mut [u8], dark: bool) {
        for px in data.chunks_exact_mut(4) {
            let [b, g, r] = [px[0], px[1], px[2]].map(|v| v as f32 * (1. / 255.));
            let y = 0.2126 * r + 0.7152 * g + 0.0722 * b;
            let (level, saturation) = match (self, dark) {
                (Self::Live, true) => (y, 1.68),
                (Self::Live, false) => (y, 1.49),
                (Self::Clear, false) => (0.125 + y * 0.955, 1.06),
                // Preserve local contrast in Clear, then soften the broad
                // highlight in Regular. Both curves have a positive slope
                // even on white. The specular lip is added after this pass.
                (Self::Clear, true) => {
                    let gain = 0.49 - 0.12 * y;
                    (0.083 + y * gain, 1.46 * gain)
                }
                (Self::Regular, true) => {
                    let gain = 0.305 / (0.53 + y);
                    (0.088 + y * gain, 1.45 * gain)
                }
                (Self::Regular, false) => (0.550 + y * 0.472, 0.928),
            };
            for (component, c) in px.iter_mut().zip([b, g, r]) {
                let value = (level + saturation * (c - y)) * 255.;
                *component = (value + 0.5) as u8;
            }
        }
    }
}

/// One centered crop. A local lens on a moving panel and a full screen
/// backdrop must agree on this transform, including half-pixel centers.
#[derive(Clone, Copy)]
pub struct Image<'a> {
    pub source: &'a Bitmap,
    pub extent: (f32, f32),
}

impl Image<'_> {
    pub(crate) fn bilinear(&self, x: f32, y: f32) -> [f32; 3] {
        let b = self.source;
        let u = (x * b.w as f32 / self.extent.0 - 0.5).clamp(0., (b.w - 1) as f32);
        let v = (y * b.h as f32 / self.extent.1 - 0.5).clamp(0., (b.h - 1) as f32);
        let (i, j) = (u as usize, v as usize);
        let base = (j * b.w as usize + i) * 4;
        let right = if i + 1 < b.w as usize { 4 } else { 0 };
        let down = if j + 1 < b.h as usize {
            b.w as usize * 4
        } else {
            0
        };
        let (tx, ty) = (u - i as f32, v - j as f32);
        std::array::from_fn(|k| {
            let row = |at: usize| {
                let a = b.bgra[at + k] as f32;
                a + (b.bgra[at + k + right] as f32 - a) * tx
            };
            let a = row(base);
            a + (row(base + down) - a) * ty
        })
    }
}

/// Byte offsets for one axis of a clamped bilinear sample.
#[derive(Clone, Copy)]
struct Tap {
    first: usize,
    next: usize,
    t: f32,
}
impl Tap {
    #[inline]
    fn at(p: f32, pixels: u32, extent: f32, stride: usize) -> Self {
        let v = (p * pixels as f32 / extent - 0.5).clamp(0., (pixels - 1) as f32);
        let i = v as usize;
        Self {
            first: i * stride,
            next: (i + 1).min(pixels as usize - 1) * stride,
            t: v - i as f32,
        }
    }
}
#[derive(Clone, Copy)]
struct Ray {
    x: Tap,
    y: Tap,
    dispersion: [f32; 2],
    shoulder: f32,
    alpha: f32,
    spec: f32,
    gain: f32,
    lift: f32,
}
impl Ray {
    #[inline]
    fn paint(self, map: &[u8], x: Tap, y: Tap, pixel: &mut [u8]) {
        // Differentiate the same bilinear footprint along the surface
        // normal. Split red and blue only at the lip. A neutral field stays
        // neutral and a high-contrast edge cannot develop a rainbow halo.
        for (k, out) in pixel[..3].iter_mut().enumerate() {
            let taps = |row: usize| {
                let left = map[row + x.first + k] as f32;
                let slope = map[row + x.next + k] as f32 - left;
                (left + slope * x.t, slope)
            };
            let (a, da) = taps(y.first);
            let (b, db) = taps(y.next);
            let grad = (da + (db - da) * y.t) * self.dispersion[0] + (b - a) * self.dispersion[1];
            let color = a + (b - a) * y.t + (k as f32 - 1.) * grad.clamp(-9., 9.);
            let body = color - self.shoulder;
            let exposed = body + (body * self.gain + self.lift) * self.spec;
            *out = (exposed.clamp(0., 255.) * self.alpha + 0.5) as u8;
        }
        pixel[3] = (255. * self.alpha + 0.5) as u8;
    }
}

#[derive(Clone, Copy)]
pub struct Optic {
    pub bounds: Rect,
    pub radius: f32,
    pub dpi: f32,
    pub finish: Finish,
    pub dark: bool,
}

impl Optic {
    /// Relative depth in physical pixels and outward unit normal. Keeping
    /// the signed axial term is essential on small or very round controls.
    pub(crate) fn normal(self, local: [f32; 2]) -> (f32, [f32; 2]) {
        let [x, y] = local;
        let (a, b) = (self.bounds.w * 0.5, self.bounds.h * 0.5);
        let r = self.radius.min(a.min(b));
        let (u, v) = (x.abs() - a + r, y.abs() - b + r);
        let len = (u.max(0.).powi(2) + v.max(0.).powi(2)).sqrt();
        let normal = if len > 0.0001 {
            [x.signum() * u.max(0.) / len, y.signum() * v.max(0.) / len]
        } else if u > v {
            [x.signum(), 0.]
        } else {
            [0., y.signum()]
        };
        (r - len - u.max(v).min(0.), normal)
    }

    /// Continuous normals for a large pane. Rune's clip.wgsl defines a
    /// polynomial radial envelope. Differentiate the envelope exactly to
    /// avoid four additional evaluations per fragment. Capsules stay round.
    /// Derived from Rune, copyright 2026 Anomaly, MIT. See NOTICES.txt.
    fn surface(self, x: f32, y: f32) -> (f32, [f32; 2]) {
        let (a, b) = (self.bounds.w * 0.5, self.bounds.h * 0.5);
        let e = self.radius * 1.5286648;
        let (u, v) = (e - a + x.abs(), e - b + y.abs());
        if e >= a.min(b) || u <= 0. || v <= 0. {
            return self.normal([x, y]);
        }
        let dist = (u * u + v * v).sqrt().max(0.00001);
        let z = v.atan2(u) * (4.0 / std::f32::consts::PI) - 1.;
        let z2 = z * z;
        let curve = 1.146023 + z2 * (-0.37573162 + z2 * (0.30796608 - 0.07724354 * z2));
        let slope = 2. * z * (-0.37573162 + z2 * (2. * 0.30796608 - 3. * 0.07724354 * z2));
        let k = e * slope * (4.0 / std::f32::consts::PI) / dist;
        let (nx, ny) = (u + k * v, v - k * u);
        let norm = 1. / (nx * nx + ny * ny).sqrt().max(0.00001);
        (
            e * curve - dist,
            [x.signum() * nx * norm, y.signum() * ny * norm],
        )
    }

    /// A wallpaper lens only writes the curved edge, using the same
    /// transmitted image as the underlay. No copy of any window is taken.
    pub fn bend(self, image: Image<'_>) -> Option<Rc<Bitmap>> {
        self.bend_on_grid(image, (0., 0.))
    }

    /// A Direct2D capture can start between pixels. Evaluate at device
    /// pixel centers before sampling. Resizing a rounded-up texture can shift
    /// a steep ray tens of source pixels on the bottom and right sides.
    pub fn bend_on_grid(self, image: Image<'_>, phase: (f32, f32)) -> Option<Rc<Bitmap>> {
        let r = self.bounds;
        if ![phase.0, phase.1].iter().all(|d| (0.0..1.0).contains(d)) {
            return None;
        }
        let (w, h) = (
            (r.w + phase.0).ceil() as usize,
            (r.h + phase.1).ceil() as usize,
        );
        let (ew, eh) = image.extent;
        if r.w < 1.
            || r.h < 1.
            || !(2..=8192).contains(&w)
            || !(2..=8192).contains(&h)
            || w * h > 4_500_000
            || image.source.w == 0
            || image.source.h == 0
            || ![self.dpi, ew, eh, self.radius]
                .iter()
                .all(|v| v.is_finite() && *v > 0.)
            || !r.x.is_finite()
            || !r.y.is_finite()
        {
            return None;
        }
        let (a, b) = (r.w * 0.5, r.h * 0.5);
        let short = a.min(b);
        let width = (20. * self.dpi).min(0.5 * short);
        let peak = (60. * self.dpi).min(short);
        let curved = (self.radius * 1.5286648).min(short).max(width);
        let pad = (curved + 1.).ceil() as usize;
        let (gain, lift) = match self.finish {
            Finish::Regular => (-0.088, 0.147),
            Finish::Clear => (0.267, 0.20),
            Finish::Live => (0., 0.),
        };
        let map = image.source;
        let xtap = |v: f32| Tap::at(v.clamp(r.x + 0.5, r.right() - 0.5), map.w, ew, 4);
        let ytap = |v: f32| {
            Tap::at(
                v.clamp(r.y + 0.5, r.bottom() - 0.5),
                map.h,
                eh,
                map.w as usize * 4,
            )
        };
        let x = |i: usize| i as f32 + 0.5 - a - phase.0;
        let y = |j: usize| j as f32 + 0.5 - b - phase.1;
        let ray = |x: f32, y: f32| -> Option<Ray> {
            let (d, [nx, ny]) = self.surface(x, y);
            if !(-1.0..width).contains(&d) {
                return None;
            }
            let t = 1. - (d / width).clamp(0., 1.);
            let shift = sample(d / width)[0] * peak;
            let spec = gloss(
                d / self.dpi,
                ny.abs(),
                (nx.abs() + ny.abs()).max(0.01) / self.dpi,
            );
            let shoulder = if self.finish == Finish::Regular {
                (0.015 + ((if self.dark { 0.050 } else { 0. }) - 0.015) * ny.abs()) * t * t
            } else {
                0.
            };
            let alpha = (t * 8.).min(1.)
                * if self.finish == Finish::Live {
                    t * t * (3. - 2. * t)
                } else {
                    1.
                };
            // At most 0.65 DIP either side of the green ray. Express
            // displacement in source texels, including a downsampled plate.
            let spread = 0.65 * self.dpi * t * t;
            Some(Ray {
                dispersion: [
                    nx * spread * map.w as f32 / ew,
                    ny * spread * map.h as f32 / eh,
                ],
                x: xtap(r.cx() + x - nx * shift),
                y: ytap(r.cy() + y - ny * shift),
                alpha,
                spec,
                gain,
                lift: lift * 255.,
                shoulder: 255. * shoulder,
            })
        };
        let mut data = vec![0; w * h * 4];
        // The straight spans have a constant normal. The non-linear ray
        // and exposure are invariant along them. Evaluate once per line
        // and slide the source filter footprint. Only corners and very
        // small panes need the full distance calculation per pixel.
        let strips = pad * 2 < w.min(h);
        let mut columns = Vec::new();
        let mut sides = Vec::new();
        if strips {
            columns.extend((pad..w - pad).map(|i| xtap(r.cx() + x(i))));
            for i in (0..pad).chain(w - pad..w) {
                if let Some(side) = ray(x(i), 0.) {
                    sides.push((i, side));
                }
            }
        }
        for (j, line) in data.chunks_exact_mut(w * 4).enumerate() {
            let y = y(j);
            if strips && j >= pad && j < h - pad {
                let v = ytap(r.cy() + y);
                for &(i, item) in &sides {
                    item.paint(&map.bgra, item.x, v, &mut line[i * 4..i * 4 + 4]);
                }
                continue;
            }
            let end = if strips { pad } else { w };
            for i in (0..end).chain(w - end..w).take((end * 2).min(w)) {
                if let Some(item) = ray(x(i), y) {
                    item.paint(&map.bgra, item.x, item.y, &mut line[i * 4..i * 4 + 4]);
                }
            }
            if strips {
                if let Some(item) = ray(0., y) {
                    for (pixel, &u) in line[pad * 4..(w - pad) * 4]
                        .chunks_exact_mut(4)
                        .zip(&columns)
                    {
                        item.paint(&map.bgra, u, item.y, pixel);
                    }
                }
            }
        }
        Some(Bitmap::new(w as u32, h as u32, data))
    }
}

/// A thin directional highlight in physical pixels. Pale blue on the
/// incident edge and warm on the return. A glazed surface has no white
/// outline on vertical edges and no dark inner border.
pub fn gloss(depth: f32, vertical: f32, pixel: f32) -> f32 {
    if depth >= 8. {
        return 0.;
    }
    let fall = (0.5 + (1. - depth) / pixel).clamp(0., 1.);
    let direct = if depth < 1. {
        fall * (1. - 0.75 * depth.max(0.))
    } else {
        0.
    };
    let key = direct * ((vertical - 0.173648) / 0.826352).clamp(0., 1.);
    let diffuse =
        ((vertical - 0.615661) / 0.384339).clamp(0., 1.) * (1. - depth * 0.125).clamp(0., 1.);
    (key + diffuse / (1. + 11.333333 * (1. - diffuse))).min(1.)
}

#[test]
fn liquid_rays_match_the_android_rolloff_and_land_on_the_original_image() {
    for i in 0..=8192 {
        let z = i as f32 / 8192.;
        let v = 1. - z;
        let exact = v * v / (1. + (1. - v * v).sqrt());
        assert!((sample(z)[0] - exact).abs() * 60. < 0.025, "z={z}");
    }
    for dpi in [1., 1.25, 1.5, 2., 3.] {
        let w = (320. * dpi) as u32;
        let h = (180. * dpi) as u32;
        let mut data = vec![255; w as usize * h as usize * 4];
        for px in data[..(44. * dpi) as usize * w as usize * 4].chunks_exact_mut(4) {
            px[..3].fill(0);
        }
        let wall = Bitmap::new(w, h, data);
        let lens = Optic {
            bounds: smooth_shapes::rect(40. * dpi, 20. * dpi, 240. * dpi, 140. * dpi),
            radius: 32. * dpi,
            dpi,
            finish: Finish::Regular,
            dark: false,
        };
        let rim = lens
            .bend(Image {
                source: &wall,
                extent: (w as f32, h as f32),
            })
            .unwrap();
        assert!(rim.bgra[rim.w as usize * 2] > 190);
        assert_eq!(
            rim.bgra[(rim.h as usize / 2 * rim.w as usize + rim.w as usize / 2) * 4 + 3],
            0
        );
        assert!(rim
            .bgra
            .chunks_exact(4)
            .all(|p| p[..3].iter().all(|&c| c <= p[3])));
        assert!(Optic { dpi: 0., ..lens }
            .bend(Image {
                source: &wall,
                extent: (1., 1.)
            })
            .is_none());
    }
}

#[test]
fn liquid_grade_preserves_color_and_opaque_alpha() {
    for dark in [false, true] {
        for finish in [Finish::Regular, Finish::Clear, Finish::Live] {
            let mut px = [80, 140, 185, 255, 145, 145, 145, 255];
            finish.grade(&mut px, dark);
            assert!(px[0] < px[1] && px[1] < px[2]);
            assert_eq!(px[3], 255);
            assert!(px[4..7].windows(2).all(|pair| pair[0] == pair[1]));
        }
    }
}

#[test]
fn liquid_desktop_labels_keep_contrast_at_minimum_tint() {
    use smooth_shapes::color::rgb;
    let over = |base: Color, top: Color| base.mix(top, top.a).alpha(1.);
    // Flat parts of the surface only. The lit perimeter contains no text.
    // For Live, feed the full possible compositor range without grading.
    for dark in [false, true] {
        for finish in [Finish::Live, Finish::Regular, Finish::Clear] {
            for accent in [0x146de6, 0x00ffc8, 0xffcc00, 0xc252ff, 0x808080] {
                let p = Palette::new(dark, rgb(accent), 0.30);
                let (top, bottom) = finish.tint(&p);
                let samples = [0, 32, 64, 96, 128, 160, 192, 224, 255];
                for r in samples {
                    for g in samples {
                        for b in samples {
                            let mut pixel = [b, g, r, 255];
                            if finish != Finish::Live {
                                finish.grade(&mut pixel, dark);
                            }
                            let source = rgb(u32::from_le_bytes(pixel));
                            for tint in [top, bottom] {
                                let face = over(source, tint);
                                let card = over(face, p.card);
                                let raised = over(face, p.raised);
                                for (surface, ink) in
                                    [(face, p.faint), (card, p.faint), (raised, p.text)]
                                {
                                    let ratio = surface.contrast(over(surface, ink));
                                    assert!(
                                        ratio >= 4.5,
                                        "{finish:?} dark={dark}, {r} {g} {b}, ratio={ratio}"
                                    );
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

#[test]
fn liquid_tint_slider_has_no_dead_zone_and_light_stays_ordered() {
    use smooth_shapes::color::rgb;
    for dark in [false, true] {
        for finish in [Finish::Live, Finish::Regular, Finish::Clear] {
            let mut previous = 0.;
            for n in 30..=95 {
                let p = Palette::new(dark, rgb(0x146de6), n as f32 / 100.);
                let (a, b) = finish.tint(&p);
                assert!(previous < a.a && a.a <= b.a && b.a <= 1.);
                previous = a.a;
            }
            let mut last = 0;
            for y in 0..=255 {
                let mut px = [y, y, y, 255];
                finish.grade(&mut px, dark);
                assert!(px[0] >= last);
                last = px[0];
            }
        }
    }
}

#[test]
fn liquid_continuous_normal_is_symmetric_at_both_edge_joins() {
    let p = Optic {
        bounds: smooth_shapes::rect(0., 0., 320., 148.),
        radius: 32.,
        dpi: 1.,
        finish: Finish::Clear,
        dark: false,
    };
    let mut previous: Option<[f32; 2]> = None;
    for i in 0..=240 {
        let x = 105. + i as f32 / 5.;
        let (d, n) = p.surface(x, 72.);
        let (other, back) = p.surface(-x, -72.);
        assert!(
            (d - other).abs() < 0.0001
                && (n[0] + back[0]).abs() < 0.0001
                && (n[1] + back[1]).abs() < 0.0001
        );
        assert!((n[0].hypot(n[1]) - 1.).abs() < 0.0001);
        if let Some([u, v]) = previous {
            assert!(n[0] * u + n[1] * v > 0.999);
        }
        previous = Some(n);
    }
}

#[test]
fn liquid_device_grid_subpixel_edges_remain_symmetric() {
    let (w, h) = (720, 540);
    let wall = Bitmap::new(w, h, vec![96; w as usize * h as usize * 4]);
    let lens = Optic {
        bounds: smooth_shapes::rect(33.75, 33.75, 652.5, 277.5),
        radius: 60.,
        dpi: 1.875,
        finish: Finish::Clear,
        dark: false,
    };
    let input = Image {
        source: &wall,
        extent: (w as f32, h as f32),
    };
    let rim = lens.bend_on_grid(input, (0.75, 0.75)).unwrap();
    assert_eq!((rim.w, rim.h), (654, 279));
    for i in 0..39 {
        let channel = |y: u32| rim.bgra[((y * rim.w + rim.w / 2) * 4) as usize];
        assert_eq!(channel(i), channel(rim.h - 1 - i));
    }
    assert!(lens.bend_on_grid(input, (f32::NAN, 0.)).is_none());
}

#[test]
fn liquid_dispersion_tracks_the_slope_and_preserves_neutral_light() {
    let x = Tap::at(1., 2, 2., 4);
    let y = Tap::at(0.5, 1, 1., 8);
    let ray = Ray {
        x,
        y,
        dispersion: [0.5, 0.],
        shoulder: 0.,
        alpha: 1.,
        spec: 0.,
        gain: 0.,
        lift: 0.,
    };
    let mut px = [0; 4];
    ray.paint(&[80; 8], x, y, &mut px);
    assert_eq!(px, [80, 80, 80, 255]);
    let edge = [0, 0, 0, 255, 240, 240, 240, 255];
    ray.paint(&edge, x, y, &mut px);
    assert_eq!(px, [111, 120, 129, 255]);
    Ray {
        dispersion: [-0.5, 0.],
        ..ray
    }
    .paint(&edge, x, y, &mut px);
    assert_eq!(px, [129, 120, 111, 255]);
}
