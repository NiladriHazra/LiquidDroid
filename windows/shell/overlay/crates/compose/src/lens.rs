//! Local control optics. Backdrop comes from the same display-local map
//! as the parent. A well catches light below, a pressable cap from above.
//! The independent cached relief contains no text or user interaction data.
use crate::liquid::sample;
use crate::material::{gloss, Finish, Image, Optic};
use crate::Bitmap;
use smooth_shapes::Rect;
use std::cell::RefCell;
use std::collections::VecDeque;
use std::rc::{Rc, Weak};

#[derive(Clone)]
pub struct Light {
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
}

#[derive(PartialEq)]
struct Key {
    geometry: [i32; 8],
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
        let w = (rect.w * dpi).round() as u32;
        let h = (rect.h * dpi).round() as u32;
        // A shared plate is never allocated for a giant scrolling list.
        if w < 2 || h < 2 || w > 4096 || h > 2048 || w * h > 540_000 {
            return None;
        }
        let source = source.filter(|_| matches!(kind, Kind::Glass | Kind::Cap));
        let (x, y) = source.map_or((0., 0.), |l| {
            (rect.x * dpi + l.origin.0, rect.y * dpi + l.origin.1)
        });
        let (sw, sh) = source.map_or((0., 0.), |l| l.size);
        let key = Key {
            geometry: [
                w as f32,
                h as f32,
                radius * dpi * 8.,
                dpi * 128.,
                x,
                y,
                sw,
                sh,
            ]
            .map(|v| v.round() as i32),
            kind,
        };
        let weak = source.map_or_else(Weak::new, |l| Rc::downgrade(&l.map));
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
            bounds: smooth_shapes::rect(x, y, w as f32, h as f32),
            radius: radius * dpi,
            dpi,
            finish: Finish::Live,
            dark: false,
        };
        let data = relief(geo, source, kind, w, h);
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

fn relief(geo: Optic, source: Option<&Light>, kind: Kind, w: u32, h: u32) -> Vec<u8> {
    let k = geo.dpi;
    let r = geo.bounds;
    let (a, b) = (r.w * 0.5, r.h * 0.5);
    let short = a.min(b);
    let lens_width = (short * 0.54).min(k * 10.).max(1.);
    let dir = if kind == Kind::Well { -1. } else { 1. };
    let strength = match kind {
        Kind::Cap => 1.,
        Kind::Glass => 0.74,
        Kind::Well => 0.52,
        Kind::Bed => 0.27,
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
