//! Local control optics, derived from LiquidDroid's Apache-2.0
//! library/glass/src/lens.wgsl and controls.rs (2026-12-30).
//! The same photographic source feeds small lenses and broader reading surfaces.
//! The cached layer never contains labels, window content or user input.
use crate::liquid::sample;
use crate::material::{gloss, Finish, Image, Optic};
use crate::Bitmap;
use smooth_shapes::Rect;
use std::cell::RefCell;
use std::collections::VecDeque;
use std::rc::{Rc, Weak};

/// The smaller point spread used by controls, in logical pixels.
pub const DIFFUSION: f32 = 3.5;

/// Two spatial frequencies. Segments need broad diffusion to keep the
/// labels legible. Small buttons preserve finer detail by design.
#[derive(Clone)]
pub struct Bands<T> {
    pub thin: T,
    pub broad: T,
}

impl<T> Bands<T> {
    pub fn map<R>(self, mut f: impl FnMut(T) -> R) -> Bands<R> {
        Bands {
            thin: f(self.thin),
            broad: f(self.broad),
        }
    }
}

#[derive(Clone)]
pub struct Light {
    pub broad: Option<Rc<Bitmap>>,
    /// False on a live system backdrop. In that case add only the lip.
    pub transmit: bool,
    pub map: Rc<Bitmap>,
    pub size: (f32, f32),
    pub origin: (f32, f32),
}

impl Light {
    pub fn offset(&self, x: f32, y: f32) -> Self {
        Self {
            origin: (self.origin.0 + x, self.origin.1 + y),
            ..self.clone()
        }
    }
}

#[derive(Copy, Clone, PartialEq, Eq)]
pub enum Kind {
    Cap,
    Glass,
    Well,
    Bed,
    Control(Control, bool),
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Control {
    Button,
    Tinted([u8; 3]),
    Segments,
    Tile,
    Meter,
}

impl Control {
    pub fn tinted(c: smooth_shapes::color::Color) -> Self {
        Self::Tinted([c.b, c.g, c.r].map(|v| (v * 255. + 0.5) as u8))
    }
}

#[derive(PartialEq)]
struct Key {
    geometry: [u32; 10],
    kind: Kind,
}

struct Item {
    key: Key,
    source: Weak<Bitmap>,
    edge: Rc<Bitmap>,
}

// Capped independently of monitor size, number of mounted controls or
// unique positions visited while dragging. A dead map is never reused.
#[derive(Default)]
pub(crate) struct Cache {
    items: RefCell<VecDeque<Item>>,
}

impl Cache {
    pub fn texture(
        &self,
        source: Option<&Light>,
        rect: Rect,
        radius: f32,
        dpi: f32,
        kind: Kind,
    ) -> Option<Rc<Bitmap>> {
        if rect.w <= 1. || rect.h <= 1. || !(0.4..=8.).contains(&dpi) {
            return None;
        }
        let control = matches!(kind, Kind::Control(..));
        if control
            && !source.is_some_and(|l| {
                l.transmit && l.map.w > 0 && l.map.h > 0 && l.size.0 > 0. && l.size.1 > 0.
            })
        {
            return None;
        }
        let physical = rect.scale(dpi);
        let phase = if control {
            (physical.x.rem_euclid(1.), physical.y.rem_euclid(1.))
        } else {
            (0., 0.)
        };
        let (rw, rh) = if control {
            (physical.w, physical.h)
        } else {
            (physical.w.round(), physical.h.round())
        };
        if rw < 1. || rh < 1. {
            return None;
        }
        let w = (rw + phase.0).ceil() as u32;
        let h = (rh + phase.1).ceil() as u32;
        // A shared plate is never allocated for a giant scrolling list.
        if w < 2 || h < 2 || w > 4096 || h > 2048 || w * h > 540_000 {
            return None;
        }
        let source = source.filter(|_| control || matches!(kind, Kind::Glass | Kind::Cap));
        let (x, y) = source.map_or((0., 0.), |l| {
            (rect.x * dpi + l.origin.0, rect.y * dpi + l.origin.1)
        });
        let (sw, sh) = source.map_or((0., 0.), |l| l.size);
        let key = Key {
            geometry: [rw, rh, radius, dpi, x, y, sw, sh, phase.0, phase.1].map(f32::to_bits),
            kind,
        };
        let map = source.map(|l| match kind {
            Kind::Control(Control::Segments | Control::Tile, _) => {
                l.broad.as_ref().unwrap_or(&l.map)
            }
            _ => &l.map,
        });
        let weak = map.map_or_else(Weak::new, Rc::downgrade);
        let mut cache = self.items.borrow_mut();
        if let Some(n) = cache
            .iter()
            .position(|i| i.key == key && i.source.ptr_eq(&weak))
        {
            let hit = cache.remove(n)?;
            let v = hit.edge.clone();
            cache.push_front(hit);
            return Some(v);
        }
        let geo = Optic {
            bounds: smooth_shapes::rect(x, y, rw, rh),
            radius: radius * dpi,
            dpi,
            finish: Finish::Live,
            dark: false,
        };
        let data = if let Kind::Control(style, dark) = kind {
            let image = Image {
                source: map?,
                extent: source?.size,
            };
            transmit(Optic { dark, ..geo }, image, style, (w, h), phase)
        } else {
            relief(geo, source, kind, w, h)
        };
        let edge = Bitmap::new(w, h, data);
        let mut bytes = 0;
        cache.retain(|entry| {
            if entry.source.strong_count() == 0 && !entry.source.ptr_eq(&Weak::new()) {
                return false;
            }
            bytes += entry.edge.bgra.len();
            bytes + edge.bgra.len() <= 6 * 1024 * 1024
        });
        cache.truncate(95);
        cache.push_front(Item {
            key,
            source: weak,
            edge: edge.clone(),
        });
        Some(edge)
    }
}

/// The clip is rasterised once by Direct2D, after this optical pass.
/// Evaluating a full pixel of colour at the cut edge avoids a double
/// antialiased seam on fractional-DPI capsules.
fn transmit(
    geo: Optic,
    image: Image,
    style: Control,
    (w, h): (u32, u32),
    phase: (f32, f32),
) -> Vec<u8> {
    let r = geo.bounds;
    let (a, b) = (r.w * 0.5, r.h * 0.5);
    let short = a.min(b);
    let width = (0.5 * short).min(20. * geo.dpi);
    let peak = short.min(60. * geo.dpi);
    let edge = width.max(8. * geo.dpi).max(geo.radius);
    let clear = match style {
        Control::Segments => 0.,
        Control::Tile => 0.22,
        Control::Meter => 0.,
        Control::Button | Control::Tinted(..) => 0.38,
    };
    let mut out = vec![255; w as usize * h as usize * 4];
    for (j, row) in out.chunks_exact_mut(w as usize * 4).enumerate() {
        let y = j as f32 + 0.5 - phase.1 - b;
        for (i, pixel) in row.chunks_exact_mut(4).enumerate() {
            let x = i as f32 + 0.5 - phase.0 - a;
            let (sx, sy, spec) = if x.abs() <= a - edge && y.abs() <= b - edge {
                (r.cx() + x, r.cy() + y, 0.)
            } else {
                let (d, [nx, ny]) = geo.normal([x, y]);
                let shift = if d < width {
                    sample(d / width)[0] * peak
                } else {
                    0.
                };
                let sx = (r.cx() + x - nx * shift).clamp(r.x + 0.5, r.right() - 0.5);
                let sy = (r.cy() + y - ny * shift).clamp(r.y + 0.5, r.bottom() - 0.5);
                let spec = gloss(
                    d / geo.dpi,
                    ny.abs(),
                    (nx.abs() + ny.abs()).max(0.01) / geo.dpi,
                );
                (sx, sy, spec)
            };
            let bg = image.bilinear(sx, sy);
            let color = compact(bg, style, geo.dark, clear, spec);
            for (v, c) in pixel.iter_mut().zip(color) {
                *v = (c + 0.5) as u8;
            }
        }
    }
    out
}

/// Display-space grade. Saturation and exposure operate on the incident
/// sample before the highlight. Keep the bright edge out of text contrast
/// protection so it doesn't turn grey when a white window is behind it.
#[inline]
fn compact(bg: [f32; 3], style: Control, dark: bool, clear: f32, spec: f32) -> [f32; 3] {
    let y = bg[0] * 0.0722 + bg[1] * 0.7152 + bg[2] * 0.2126;
    let (base, reflection) = if let Control::Tinted(ink) = style {
        let coverage = 0.86 + 0.14 * 0.36 * (y / 255.);
        (
            std::array::from_fn(|i| bg[i] * 0.0896 + ink[i] as f32 * coverage),
            spec * 0.52,
        )
    } else {
        let reduce = y * (0.40 / 255.);
        let gain = 1. - reduce;
        let (slope, sat, black) = if dark {
            (gain, gain * (1.3 + 0.39 * reduce), 0.125)
        } else {
            (0.504, 0.96, 0.125 + 0.395 * (1. - clear))
        };
        let mix = |x: f32, z: f32| x + (z - x) * clear;
        let value = black * 255. + y * mix(slope, 0.955);
        let sat = mix(sat, 1.06);
        let neutral = if dark {
            // Small desktop labels stay white as the incident field goes
            // from black to daylight. Roll off the shoulder continuously.
            let shoulder = (value - 65.).max(0.);
            value - shoulder * (shoulder / (shoulder + 27.))
        } else {
            value
        };
        let sat = if dark { sat * neutral / value } else { sat };
        let mut base = bg.map(|c| neutral + sat * (c - y));
        if style == Control::Meter {
            let dim = if dark { 0.56 } else { 0.72 };
            base = base.map(|c| c * dim);
        }
        (base, spec)
    };
    let slope = 1. + reflection * (-0.088 + 0.355 * clear);
    let lift = reflection * (0.147 + 0.053 * clear) * 255.;
    base.map(|c| c * slope + lift)
}

fn relief(geo: Optic, source: Option<&Light>, kind: Kind, w: u32, h: u32) -> Vec<u8> {
    let k = geo.dpi;
    let r = geo.bounds;
    let (a, b) = (r.w * 0.5, r.h * 0.5);
    let short = a.min(b);
    let lens_width = (short * 0.54).min(k * 10.).max(1.);
    let dir = if kind == Kind::Well { -1. } else { 1. };
    let strength = match kind {
        Kind::Cap => 0.56,
        Kind::Glass => 0.41,
        Kind::Well => 0.26,
        Kind::Bed => 0.18,
        Kind::Control(..) => unreachable!(),
    };
    let far = (geo.radius.min(short).max(lens_width) + 1.).ceil() as u32;
    let map = source.map(|l| Image {
        source: &l.map,
        extent: l.size,
    });
    let mut out = vec![0; w as usize * h as usize * 4];
    for j in 0..h {
        let y = j as f32 + 0.5 - b;
        let mut i = 0;
        while i < w {
            if i == far && 2 * i < w && y.abs() < b - lens_width - 1. {
                i = w - far;
                continue;
            }
            let x = i as f32 + 0.5 - a;
            let (d, [nx, ny]) = geo.normal([x, y]);
            if (-0.5..lens_width).contains(&d) {
                let [sag, key, _, bounce] = sample(d / lens_width);
                let n = dir * (-nx * 0.49 - ny * 0.87);
                let vertical = ny.abs();
                let px = (nx.abs() + ny.abs()).max(0.01) / k;
                let t = gloss(d / k, vertical, px);
                let incident = n.max(0.);
                let opposite = (-n).max(0.);
                let polish = (0.12 * t
                    + (0.09 + 0.47 * incident.powi(4) + 0.18 * opposite.powi(5))
                        * (0.61 * key + 0.39 * sag)
                    + 0.045 * bounce * opposite)
                    * strength;
                let shade = (0.18 * opposite.powi(2) + 0.035) * sag * strength;
                let transmission = if map.is_some() {
                    0.36 * sag * strength
                } else {
                    0.
                };
                let incoming = if let Some(m) = map {
                    let drift = short.min(16. * k) * sag;
                    m.bilinear(r.cx() + x - nx * drift, r.cy() + y - ny * drift)
                } else {
                    [0.; 3]
                };
                let aa = (0.5 + d / (k * px)).clamp(0., 1.);
                let alpha = (polish + shade + transmission).min(1.);
                let j0 = ((j * w + i) * 4) as usize;
                for c in 0..3 {
                    let value = 255. * polish + incoming[c] * transmission;
                    out[j0 + c] = (value.min(255. * alpha) * aa).round() as u8;
                }
                out[j0 + 3] = (255. * alpha * aa).round() as u8;
            }
            i += 1;
        }
    }
    out
}

#[test]
fn liquid_nested_lens_uses_screen_coordinates_and_a_bounded_cache() {
    let cache = Cache::default();
    let mut bytes = vec![255; 400 * 120 * 4];
    for row in bytes.chunks_exact_mut(400 * 4) {
        row[..200 * 4].fill(0);
    }
    let light = Light {
        broad: None,
        transmit: false,
        map: Bitmap::new(400, 120, bytes),
        size: (400., 120.),
        origin: (0., 0.),
    };
    let render = |x: f32| {
        cache
            .texture(
                Some(&light),
                smooth_shapes::rect(x, 10., 132., 64.),
                21.,
                1.,
                Kind::Glass,
            )
            .unwrap()
    };
    let dark = render(8.);
    assert!(Rc::ptr_eq(&dark, &render(8.)));
    let bright = render(222.);
    assert!(bright.bgra[66 * 4] > dark.bgra[66 * 4] + 12);
    assert_eq!(bright.bgra[(32 * 132 + 66) * 4 + 3], 0);
    for i in 0..200 {
        render(i as f32);
    }
    assert!(cache.items.borrow().len() <= 96);
    assert!(
        cache
            .items
            .borrow()
            .iter()
            .map(|q| q.edge.bgra.len())
            .sum::<usize>()
            <= 6 * 1024 * 1024
    );
}

#[test]
fn liquid_control_reads_the_backdrop_and_preserves_dpi_phase() {
    let cache = Cache::default();
    let mut data = vec![255; 384 * 120 * 4];
    for row in data.chunks_exact_mut(384 * 4) {
        for (i, px) in row.chunks_exact_mut(4).enumerate() {
            let g = if i < 122 { 32 } else { 192 };
            px[..3].fill(g);
        }
    }
    let mut light = Light {
        broad: None,
        map: Bitmap::new(384, 120, data),
        transmit: true,
        size: (384., 120.),
        origin: (0., 0.),
    };
    for dpi in [1., 1.25, 1.5, 1.75, 2.] {
        let r = smooth_shapes::rect(15.25, 5.25, 150., 40.);
        let key = Kind::Control(Control::Button, false);
        let draw = |l: &Light, r| cache.texture(Some(l), r, 20., dpi, key);
        let a = draw(&light, r).unwrap();
        assert!(Rc::ptr_eq(&a, &draw(&light, r).unwrap()));
        let dx = r.x * dpi;
        assert_eq!(a.w, ((r.right() * dpi).ceil() - dx.floor()) as u32);
        let row = &a.bgra[(a.h / 2 * a.w * 4) as usize..][..a.w as usize * 4];
        let split = row.chunks_exact(4).position(|q| q[0] > 180).unwrap();
        assert_eq!(split as f32 + dx.floor(), 122.);
        let b = draw(&light, r.offset(0.25 / dpi, 0.)).unwrap();
        assert!(!Rc::ptr_eq(&a, &b));
        let other = draw(&light.offset(12., 0.), r).unwrap();
        assert_eq!(
            other.bgra[((a.h / 2 * a.w + split as u32 - 12) * 4) as usize],
            row[split * 4]
        );
        assert!(a.bgra.chunks_exact(4).all(|q| q[3] == 255));
    }
    light.transmit = false;
    assert!(cache
        .texture(
            Some(&light),
            smooth_shapes::rect(0., 0., 200., 40.),
            20.,
            1.,
            Kind::Control(Control::Button, false)
        )
        .is_none());
}

#[test]
fn liquid_control_tint_and_dark_rolloff_are_monotone() {
    let mut last = 0.;
    for i in 0..=255 {
        let gray = [i as f32; 3];
        let value = compact(gray, Control::Button, true, 0.38, 0.)[0];
        assert!(value >= last && value < 92.);
        last = value;
        let blue = compact(gray, Control::Tinted([232, 106, 8]), false, 0.38, 0.);
        assert!(blue[0] > blue[1] && blue[1] > blue[2]);
        let lit = compact(gray, Control::Tinted([232, 106, 8]), false, 0.38, 1.);
        for c in 0..3 {
            assert!(lit[c] > blue[c]);
        }
    }
}
