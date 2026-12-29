use crate::{
    model::*,
    optics::{Field, Lens, Material, Scene},
};
use fontdue::{Font, FontSettings, Metrics};
use std::{collections::HashMap, fs, path::PathBuf};
use tiny_skia::*;

pub type Ink = (u32, u8);
pub const WHITE: Ink = (0xffffff, 255);
pub const BLUE: Ink = (0x198bff, 255);
pub const BLACK: Ink = (0, 255);
pub fn alpha(c: Ink, a: u8) -> Ink {
    (c.0, a)
}
fn rgba((c, a): Ink) -> Color {
    Color::from_rgba8((c >> 16) as u8, (c >> 8) as u8, c as u8, a)
}

type Glyph = (Metrics, Vec<u8>);
#[derive(Clone, PartialEq)]
struct PlateKey {
    live: bool,
    lenses: Vec<Lens>,
    origin: Area,
    desktop: (f32, f32),
    backdrop: Option<usize>,
    scale: f32,

    prefs: Prefs,
}

// Limit by bytes instead of entry count so high-DPI displays stay bounded.
struct Cache<K> {
    entries: std::collections::VecDeque<(K, Pixmap)>,
    bytes: usize,
    limit: usize,
}
impl<K: PartialEq> Cache<K> {
    fn new(limit: usize) -> Self {
        Self {
            entries: Default::default(),
            bytes: 0,
            limit,
        }
    }
    fn get(&self, key: &K) -> Option<&Pixmap> {
        self.entries
            .iter()
            .rev()
            .find(|(k, _)| k == key)
            .map(|(_, image)| image)
    }
    fn insert(&mut self, key: K, image: Pixmap) {
        self.bytes += image.data().len();
        while self.bytes > self.limit
            && let Some((_, old)) = self.entries.pop_front()
        {
            self.bytes -= old.data().len();
        }
        self.entries.push_back((key, image));
    }
}
pub struct Resources {
    field: Option<Field>,
    pub offset: (f32, f32),
    // Rectangles in work-area points, from Win32 metadata only.
    pub windows: Vec<Area>,
    screen: Option<(f32, f32)>,
    plates: Cache<PlateKey>,
    icons: Cache<(App, u32, String)>,
    faces: [Font; 2],
    glyphs: HashMap<(char, u16, bool), Glyph>,
}
impl Resources {
    pub fn source(&mut self, field: Option<Field>, screen: Option<(f32, f32)>) {
        self.plates = Cache::new(12 << 20);
        self.screen = screen;
        self.offset = (0., 0.);
        self.field = field;
    }
    pub fn load() -> Result<Self, String> {
        let paths: [PathBuf; 2] = if cfg!(windows) {
            let dir = PathBuf::from(std::env::var_os("WINDIR").ok_or("Missing Windows directory")?)
                .join("Fonts");
            [dir.join("segoeui.ttf"), dir.join("seguisb.ttf")]
        } else if cfg!(target_os = "macos") {
            [
                "/System/Library/Fonts/Supplemental/Arial.ttf".into(),
                "/System/Library/Fonts/Supplemental/Arial Bold.ttf".into(),
            ]
        } else {
            [
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf".into(),
                "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf".into(),
            ]
        };
        let face = |i: usize| {
            Font::from_bytes(
                fs::read(&paths[i]).map_err(|e| e.to_string())?,
                FontSettings::default(),
            )
            .map_err(str::to_string)
        };
        Ok(Self {
            field: None,
            offset: (0., 0.),
            windows: Vec::new(),
            screen: None,
            plates: Cache::new(12 << 20),
            icons: Cache::new(6 << 20),
            faces: [face(0)?, face(1)?],
            glyphs: HashMap::new(),
        })
    }
    fn glyph(&mut self, ch: char, size: u16, bold: bool) -> &Glyph {
        let face = &self.faces[bold as usize];
        if self.glyphs.len() > 3000 {
            self.glyphs.clear();
        }
        self.glyphs
            .entry((ch, size, bold))
            .or_insert_with(|| face.rasterize(ch, size as f32 / 4.))
    }
}
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Pane {
    pub rect: Area,
    pub radius: f32,
    pub opacity: f32,
}

pub fn intersection(a: Area, b: Area) -> Option<Area> {
    let x = a.x.max(b.x);
    let y = a.y.max(b.y);
    let w = (a.x + a.w).min(b.x + b.w) - x;
    let h = (a.y + a.h).min(b.y + b.h) - y;
    (w > 0. && h > 0.).then_some(area(x, y, w, h))
}
pub struct Frame {
    #[cfg_attr(not(any(windows, test)), allow(dead_code))]
    pub panes: Vec<Pane>,
    pub pixels: Pixmap,
    pub hits: Vec<Hit>,
}
pub struct Canvas<'a> {
    pub panes: Vec<Pane>,
    pub pix: Pixmap,
    pub f: &'a mut Resources,
    pub scale: f32,
    pub hits: Vec<Hit>,
    pub fg: Ink,
    pub sub: Ink,
    pub prefs: Prefs,
    pub origin: Area,
    pub desktop: (f32, f32),
    pub backdrop: Option<usize>,
    contact: Option<(f32, f32, f32)>,
}
impl<'a> Canvas<'a> {
    pub fn new(f: &'a mut Resources, m: &Model, s: Surface, scale: f32, sampled: bool) -> Self {
        let origin = m.bounds(s);
        let fg = if m.style().light {
            (0x161619, 255)
        } else {
            WHITE
        };
        Self {
            pix: Pixmap::new(
                (origin.w * scale).round().max(1.) as u32,
                (origin.h * scale).round().max(1.) as u32,
            )
            .unwrap(),
            scale,
            f,
            hits: vec![],
            panes: vec![],
            fg,
            sub: alpha(fg, 185),
            prefs: m.style(),
            origin,
            contact: m.motion.contact.and_then(|(source, (_, a))| {
                let (x, y) = m.motion.spot;
                let pressure = m.pressure(s, a);
                (source == s && pressure > 0.003 && !m.style().solid).then_some((x, y, pressure))
            }),
            desktop: (m.w, m.h),
            backdrop: m.backdrop.filter(|_| sampled),
        }
    }
    pub fn finish(self) -> Frame {
        Frame {
            pixels: self.pix,
            hits: self.hits,
            panes: self.panes,
        }
    }
    pub fn touch(&mut self, r: Area, a: Action) {
        self.hits.push((r, a));
    }
    pub fn tr(&self) -> Transform {
        Transform::from_scale(self.scale, self.scale)
    }
    pub fn path(&mut self, path: &Path, c: Ink) {
        let mut p = Paint::default();
        p.set_color(rgba(c));
        self.pix
            .fill_path(path, &p, FillRule::Winding, self.tr(), None);
    }
    pub fn stroke(&mut self, path: &Path, width: f32, c: Ink) {
        let mut p = Paint::default();
        p.set_color(rgba(c));
        let s = Stroke {
            width,
            line_cap: LineCap::Round,
            line_join: LineJoin::Round,
            ..Default::default()
        };
        self.pix.stroke_path(path, &p, &s, self.tr(), None);
    }
    pub fn line(&mut self, pts: &[(f32, f32)], width: f32, c: Ink) {
        let mut b = PathBuilder::new();
        b.move_to(pts[0].0, pts[0].1);
        for &(x, y) in &pts[1..] {
            b.line_to(x, y);
        }
        self.stroke(&b.finish().unwrap(), width, c);
    }
    pub fn dot(&mut self, x: f32, y: f32, r: f32, c: Ink) {
        self.path(&PathBuilder::from_circle(x, y, r).unwrap(), c);
    }
    pub fn rect(&mut self, r: Area, rad: f32, c: Ink) {
        self.path(&rounded(r, rad), c);
    }
    pub fn rim(&mut self, r: Area, rad: f32, w: f32, c: Ink) {
        self.stroke(&rounded(r, rad), w, c);
    }
    pub fn gradient(&mut self, r: Area, rad: f32, colors: &[Ink], slant: f32) {
        self.gradient_path(&rounded(r, rad), r, colors, slant);
    }
    pub fn gradient_path(&mut self, path: &Path, r: Area, colors: &[Ink], slant: f32) {
        let stops = colors
            .iter()
            .enumerate()
            .map(|(i, c)| GradientStop::new(i as f32 / (colors.len() - 1) as f32, rgba(*c)))
            .collect();
        let gradient = LinearGradient::new(
            Point::from_xy(r.x, r.y),
            Point::from_xy(r.x + r.w * slant, r.y + r.h),
            stops,
            SpreadMode::Pad,
            Transform::identity(),
        )
        .unwrap();
        let p = Paint {
            shader: gradient,
            ..Default::default()
        };
        self.pix
            .fill_path(path, &p, FillRule::Winding, self.tr(), None);
    }
    pub fn glass(&mut self, r: Area, rad: f32, panel: bool) {
        let kind = if rad == 0. {
            Material::Bar
        } else if panel {
            Material::Regular
        } else {
            Material::Clear
        };
        self.lenses(vec![Lens(r, rad, kind)]);
    }
    pub fn lenses(&mut self, lenses: Vec<Lens>) {
        let key = PlateKey {
            live: false,
            lenses,
            origin: self.origin,
            desktop: self.desktop,
            backdrop: self.backdrop,
            scale: self.scale,
            prefs: self.prefs,
        };
        let lit = self.contact.and_then(|(x, y, pressure)| {
            let lens = key
                .lenses
                .iter()
                .copied()
                .find(|Lens(r, _, kind)| *kind != Material::Bar && r.contains(x, y))?;
            Some((lens, x, y, pressure))
        });
        let areas: Vec<_> = self
            .f
            .windows
            .iter()
            .filter_map(|&window| {
                if self.prefs.solid {
                    return None;
                }
                let mut hit = intersection(window, self.origin)?;
                hit.x -= self.origin.x;
                hit.y -= self.origin.y;
                Some(hit)
            })
            .collect();
        for &Lens(rect, radius, _) in &key.lenses {
            if areas.iter().any(|&a| intersection(a, rect).is_some()) {
                self.panes.push(Pane {
                    rect,
                    radius,
                    opacity: 1.,
                });
            }
        }
        let full = self.panes.len() == key.lenses.len()
            && areas
                .iter()
                .any(|&a| a.w >= self.origin.w - 0.01 && a.h >= self.origin.h - 0.01);
        if !full {
            self.ensure_plate(&key);
            self.pix
                .data_mut()
                .copy_from_slice(self.f.plates.get(&key).unwrap().data());
        }
        if !self.panes.is_empty() {
            let live = PlateKey { live: true, ..key };
            self.ensure_plate(&live);
            let src = self.f.plates.get(&live).unwrap().data();
            if full {
                self.pix.data_mut().copy_from_slice(src);
            } else {
                // Both cached plates are aligned. Window motion only changes which
                // spans are copied, so application movement never reruns the blur.
                let width = self.pix.width() as usize;
                let height = self.pix.height() as usize;
                let dst = self.pix.data_mut();
                for a in areas {
                    let start = ((a.x * self.scale).round() as usize).min(width);
                    let end = (((a.x + a.w) * self.scale).round() as usize).min(width);
                    for y in (a.y * self.scale).round() as usize
                        ..(((a.y + a.h) * self.scale).round() as usize).min(height)
                    {
                        let bytes = 4 * (width * y + start)..4 * (width * y + end);
                        dst[bytes.clone()].copy_from_slice(&src[bytes]);
                    }
                }
            }
        }
        if let Some((lens, x, y, k)) = lit {
            crate::optics::illuminate(&mut self.pix, lens, self.scale, (x, y), k);
        }
    }
    fn ensure_plate(&mut self, key: &PlateKey) {
        if self.f.plates.get(key).is_some() {
            return;
        }
        let mut plate = Pixmap::new(self.pix.width(), self.pix.height()).unwrap();
        let scene = Scene {
            origin: Area {
                x: self.origin.x + self.f.offset.0,
                y: self.origin.y + self.f.offset.1,
                ..self.origin
            },
            size: self.f.screen.unwrap_or(self.desktop),
            field: self.f.field.as_ref(),
            prefs: self.prefs,
            scale: self.scale,
        };
        for &lens in &key.lenses {
            if key.live {
                scene.live(&mut plate, lens);
            } else {
                scene.paint(&mut plate, lens);
            }
        }
        self.f.plates.insert(key.clone(), plate);
    }
    pub fn launcher(&mut self, app: App, r: Area, status: &Status) {
        let size = (r.w * self.scale).round() as u32;
        let date = if app == App::Calendar {
            format!("{} {}", status.weekday, status.day)
        } else {
            String::new()
        };
        let key = (app, size, date);
        if self.f.icons.get(&key).is_none() {
            let scratch = Pixmap::new(size, size + size / 16 + 2).unwrap();
            let original = std::mem::replace(&mut self.pix, scratch);
            let scale = std::mem::replace(&mut self.scale, 1.);
            self.draw_icon(app, area(0., 0., size as f32, size as f32), status);
            self.scale = scale;
            let tile = std::mem::replace(&mut self.pix, original);
            self.f.icons.insert(key.clone(), tile);
        }
        let tile = self.f.icons.get(&key).unwrap();
        self.pix.draw_pixmap(
            (r.x * self.scale).round() as i32,
            (r.y * self.scale).round() as i32,
            tile.as_ref(),
            &PixmapPaint::default(),
            Transform::identity(),
            None,
        );
    }
    pub fn tile(&mut self, r: Area, rad: f32, hot: bool) {
        self.gradient(
            r,
            rad,
            &[
                alpha(WHITE, if hot { 80 } else { 43 }),
                alpha(WHITE, if hot { 58 } else { 24 }),
            ],
            0.3,
        );
        self.rim(r.inset(0.5), rad - 0.5, 0.85, alpha(WHITE, 55));
    }
    pub fn measure(&mut self, s: &str, sz: f32, b: bool) -> f32 {
        let px = (sz * self.scale * 4.).round() as u16;
        s.chars()
            .map(|ch| self.f.glyph(ch, px, b).0.advance_width)
            .sum::<f32>()
            / self.scale
    }
    pub fn center(&mut self, x: f32, y: f32, s: &str, sz: f32, b: bool, c: Ink) {
        let left = x - self.measure(s, sz, b) * 0.5;
        self.text(left, y, s, sz, b, c);
    }
    #[allow(clippy::too_many_arguments)] // Text bounds and style are explicit at each call.
    pub fn fit(&mut self, x: f32, y: f32, w: f32, s: &str, sz: f32, b: bool, c: Ink) {
        let px = (sz * self.scale * 4.).round() as u16;
        let mut total = 0.;
        let reserve = self.measure("…", sz, b);
        for (i, ch) in s.char_indices() {
            total += self.f.glyph(ch, px, b).0.advance_width / self.scale;
            if total > w
                || (total + reserve > w
                    && i + ch.len_utf8() < s.len()
                    && self.measure(&s[i..], sz, b) > w - total)
            {
                self.text(x, y, &format!("{}…", &s[..i]), sz, b, c);
                return;
            }
        }
        self.text(x, y, s, sz, b, c);
    }
    pub fn text(&mut self, x: f32, y: f32, s: &str, sz: f32, b: bool, c: Ink) {
        let px = (sz * self.scale * 4.).round() as u16;
        let mut pos = x * self.scale;
        let baseline = ((y + sz * 0.35) * self.scale).round() as i32;
        let w = self.pix.width() as i32;
        let h = self.pix.height() as i32;
        let data = self.pix.data_mut();
        let rgb = [c.0 >> 16, (c.0 >> 8) & 255, c.0 & 255, 255];
        for ch in s.chars() {
            let (m, g) = self.f.glyph(ch, px, b);
            let left = pos.round() as i32 + m.xmin;
            let top = baseline - m.ymin - m.height as i32;
            for (n, &coverage) in g.iter().enumerate() {
                if coverage == 0 {
                    continue;
                }
                let i = left + (n % m.width) as i32;
                let j = top + (n / m.width) as i32;
                if i < 0 || i >= w || j < 0 || j >= h {
                    continue;
                }
                let offset = ((j * w + i) * 4) as usize;
                let a = coverage as u32 * c.1 as u32 / 255;
                for k in 0..4 {
                    data[offset + k] =
                        ((rgb[k] * a + data[offset + k] as u32 * (255 - a) + 127) / 255) as u8;
                }
            }
            pos += m.advance_width;
        }
    }
}
pub fn rounded(r: Area, rad: f32) -> Path {
    let (x, y, w, h) = (r.x, r.y, r.w, r.h);
    let z = rad.min(w * 0.5).min(h * 0.5).max(0.);
    let k = z * 0.447715;
    let mut b = PathBuilder::new();
    b.move_to(x + z, y);
    b.line_to(x + w - z, y);
    b.cubic_to(x + w - k, y, x + w, y + k, x + w, y + z);
    b.line_to(x + w, y + h - z);
    b.cubic_to(x + w, y + h - k, x + w - k, y + h, x + w - z, y + h);
    b.line_to(x + z, y + h);
    b.cubic_to(x + k, y + h, x, y + h - k, x, y + h - z);
    b.line_to(x, y + z);
    b.cubic_to(x, y + k, x + k, y, x + z, y);
    b.close();
    b.finish().unwrap()
}
