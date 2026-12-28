//! CPU adaptation of LiquidDroid's lens.wgsl. Coordinates are logical points.
//! Prepare two scattering radii once. Sample the displaced field per fragment.
//! Never retrieve pixels from an application or the screen.
use crate::model::{Area, Prefs};
use std::path::Path;
use tiny_skia::Pixmap;

pub fn photo(path: &Path, w: u32, h: u32, vertical: f32) -> Result<Pixmap, String> {
    if std::fs::metadata(path).map_err(|e| e.to_string())?.len() > 48 << 20 {
        return Err("Picture exceeds 48 MiB".into());
    }
    let mut reader = image::ImageReader::open(path)
        .map_err(|e| e.to_string())?
        .with_guessed_format()
        .map_err(|e| e.to_string())?;
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(12288);
    limits.max_image_height = Some(12288);
    limits.max_alloc = Some(160 << 20);
    reader.limits(limits);
    let src = reader.decode().map_err(|e| e.to_string())?;
    let (sw, sh) = (src.width(), src.height());
    let aspect = w as f32 / h as f32;
    let cw = sw.min((sh as f32 * aspect).round().max(1.) as u32);
    let ch = sh.min((sw as f32 / aspect).round().max(1.) as u32);
    let y = ((sh - ch) as f32 * vertical.clamp(0., 1.)).round() as u32;
    let mut rgba = src
        .crop_imm((sw - cw) / 2, y, cw, ch)
        .resize_exact(w, h, image::imageops::FilterType::Triangle)
        .into_rgba8()
        .into_raw();
    for pixel in rgba.as_chunks_mut::<4>().0 {
        pixel[3] = 255;
    }
    Pixmap::from_vec(
        rgba,
        tiny_skia::IntSize::from_wh(w, h).ok_or("Invalid size")?,
    )
    .ok_or_else(|| "Invalid bitmap".into())
}

pub struct Field {
    width: usize,
    height: usize,
    clear: Vec<[u8; 4]>,
    regular: Vec<[u8; 4]>,
}
type Rgb = [f32; 3];
// Running box filter, transposed on output. Three passes approximate a Gaussian.
fn pass(input: &[[u8; 4]], out: &mut [[u8; 4]], width: usize, height: usize, r: usize) {
    let count = (2 * r + 1) as u32;
    for y in 0..height {
        let row = &input[y * width..(y + 1) * width];
        let mut sum = [0u32; 3];
        for i in 0..=2 * r {
            let v = row[i.saturating_sub(r).min(width - 1)];
            for k in 0..3 {
                sum[k] += v[k] as u32;
            }
        }
        for x in 0..width {
            let px = &mut out[x * height + y];
            let enter = row[(x + r + 1).min(width - 1)];
            let leave = row[x.saturating_sub(r)];
            for k in 0..3 {
                px[k] = ((sum[k] + count / 2) / count) as u8;
                sum[k] += enter[k] as u32;
                sum[k] -= leave[k] as u32;
            }
        }
    }
}
impl Field {
    pub fn new(src: &Pixmap, logical_width: f32) -> Self {
        let width = src.width() as usize;
        let height = src.height() as usize;
        let mut clear = src.data().as_chunks::<4>().0.to_vec();
        let mut tmp = vec![[0; 4]; clear.len()];
        let scale = width as f32 / logical_width;
        let mut blur = |data: &mut [[u8; 4]], r: f32| {
            let r = (r * scale).round().max(1.) as usize;
            pass(data, &mut tmp, width, height, r);
            pass(&tmp, data, height, width, r);
        };
        blur(&mut clear, 1.45);
        let mut regular = clear.clone();
        for r in [11.5, 12., 12.5] {
            blur(&mut regular, r);
        }
        Self {
            width,
            height,
            clear,
            regular,
        }
    }
    pub fn sample(&self, u: f32, v: f32, blur: bool) -> Rgb {
        let data = if blur { &self.regular } else { &self.clear };
        let x = (u * self.width as f32 - 0.5).clamp(0., (self.width - 1) as f32);
        let y = (v * self.height as f32 - 0.5).clamp(0., (self.height - 1) as f32);
        let a = x.fract();
        let b = y.fract();
        let i = x as usize;
        let j = y as usize;
        let base = j * self.width;
        let next = (j + 1).min(self.height - 1) * self.width;
        let right = (i + 1).min(self.width - 1);
        std::array::from_fn(|k| {
            let upper = data[base + i][k] as f32 * (1. - a) + data[base + right][k] as f32 * a;
            let lower = data[next + i][k] as f32 * (1. - a) + data[next + right][k] as f32 * a;
            (upper * (1. - b) + lower * b) / 255.
        })
    }
}
#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Material {
    Bar,
    Clear,
    Regular,
    Control,
}
#[derive(Clone, Copy, PartialEq, Debug)]
pub struct Lens(pub Area, pub f32, pub Material);
pub struct Scene<'a> {
    pub origin: Area,
    pub size: (f32, f32),
    pub field: Option<&'a Field>,
    pub prefs: Prefs,
    pub scale: f32,
}
fn smooth(t: f32) -> f32 {
    let t = t.clamp(0., 1.);
    t * t * (3. - 2. * t)
}
fn tail(v: f32) -> f32 {
    let t = v.clamp(-2., 2.);
    let q = t * t;
    (0.5 - t * (0.560546 - q * (0.168213 - q * (0.0344543 - 0.00295448 * q)))).clamp(0., 1.)
}
fn coverage(dst: &mut [u8; 4], c: Rgb, a: f32) {
    let alpha = (a.clamp(0., 1.) * 255.).round() as u32;
    let rest = 255 - alpha;
    for i in 0..3 {
        dst[i] =
            (c[i].clamp(0., 1.) * alpha as f32 + dst[i] as f32 * rest as f32 / 255. + 0.5) as u8;
    }
    dst[3] = (alpha + (dst[3] as u32 * rest + 127) / 255) as u8;
}
pub(crate) fn sdf(x: f32, y: f32, w: f32, h: f32, r: f32) -> (f32, f32, f32) {
    let a = x.abs() - w + r;
    let b = y.abs() - h + r;
    if a <= 0. || b <= 0. {
        return if a > b {
            (r - a, x.signum(), 0.)
        } else {
            (r - b, 0., y.signum())
        };
    }
    let len = (a * a + b * b).sqrt();
    (r - len, x.signum() * a / len, y.signum() * b / len)
}
// A circular entry face. The strongest bend is immediately inside the silhouette.
pub fn shift(distance: f32, bevel: f32, peak: f32) -> f32 {
    let t = 1. - (distance / bevel).clamp(0., 1.);
    peak * t * t / (1. + (1. - t * t).max(0.).sqrt())
}
impl Scene<'_> {
    pub fn paint(&self, pix: &mut Pixmap, lens: Lens) {
        self.render(pix, lens, false);
    }
    /// The OS supplies the blurred scene underneath. Only the color veil,
    /// caustics and highlights are drawn in software in these regions.
    pub fn live(&self, pix: &mut Pixmap, lens: Lens) {
        self.render(pix, lens, true);
    }
    fn render(&self, pix: &mut Pixmap, Lens(r, radius, kind): Lens, live: bool) {
        use Material::*;
        let w = r.w * 0.5;
        let h = r.h * 0.5;
        let rad = radius.min(w.min(h));
        let scale = self.scale;
        let inv = scale.recip();
        let pad = if kind == Bar { 0. } else { 15. };
        let start_x = ((r.x - pad) * scale).floor().max(0.) as usize;
        let start_y = ((r.y - pad) * scale).floor().max(0.) as usize;
        let end_x = (((r.x + r.w + pad) * scale).ceil() as usize).min(pix.width() as usize);
        let end_y = (((r.y + r.h + pad) * scale).ceil() as usize).min(pix.height() as usize);
        let stride = pix.width() as usize;
        let small = w.min(h);
        let bevel = (0.5 * small).min(20.);
        let peak = small.min(60.);
        let tint = self.prefs.tint as f32 * 0.01;
        let light = self.prefs.light;
        let solid = self.prefs.solid;
        let milk = if light {
            [0.967, 0.973, 0.994]
        } else {
            [0.092, 0.096, 0.115]
        };
        let pixels = pix.data_mut().as_chunks_mut::<4>().0;
        for j in start_y..end_y {
            let py = (j as f32 + 0.5) * inv;
            let y = py - r.y - h;
            for i in start_x..end_x {
                let px = (i as f32 + 0.5) * inv;
                let x = px - r.x - w;
                let (d, nx, ny) = sdf(x, y, w, h, rad);
                let dst = &mut pixels[j * stride + i];
                let mask = (0.5 + d * scale).clamp(0., 1.);
                if d < inv && kind != Bar {
                    let drop = sdf(x, y - 3.5, w, h, rad).0;
                    let a = 0.30 * tail(-drop / 8.) + 0.16 * tail(-d / 1.7);
                    coverage(dst, [0.018, 0.028, 0.047], a * (1. - mask));
                }
                if mask <= 0. {
                    continue;
                }
                if solid {
                    coverage(dst, milk, mask);
                    continue;
                }
                if kind == Bar {
                    // Tahoe-style menu lettering floats over the backdrop. A slight
                    // scrim preserves hit testing and legibility on brighter pictures.
                    coverage(
                        dst,
                        [0.008, 0.018, 0.043],
                        (if live { 0.47 } else { 0.34 }) - 0.13 * (py / r.h),
                    );
                    continue;
                }
                let depth = d.max(0.);
                let lip = if kind == Bar {
                    0.
                } else {
                    1. - smooth(depth / bevel)
                };
                let amount = if kind == Bar {
                    0.
                } else {
                    shift(depth, bevel, peak)
                };
                let u = (self.origin.x + (px - nx * amount).clamp(r.x, r.x + r.w)) / self.size.0;
                let v = (self.origin.y + (py - ny * amount).clamp(r.y, r.y + r.h)) / self.size.1;
                let mut alpha = 1.;
                let mut face = if live {
                    let base = match kind {
                        Clear => 0.10,
                        Control => {
                            if light {
                                0.47
                            } else {
                                0.58
                            }
                        }
                        Regular => {
                            if light {
                                0.49
                            } else {
                                0.61
                            }
                        }
                        Bar => unreachable!(),
                    };
                    alpha = (base + 0.25 * tint - 0.16 * lip).clamp(0.08, 0.91);
                    milk
                } else if let Some(field) = self.field {
                    let mut rgb = field.sample(u, v, kind != Clear);
                    if kind == Clear || lip > 0.01 {
                        let alternate = field.sample(u, v, kind == Clear);
                        let weight = if kind == Clear {
                            (0.22 + 0.5 * tint) * (1. - lip)
                        } else {
                            0.72 * lip
                        };
                        for k in 0..3 {
                            rgb[k] += (alternate[k] - rgb[k]) * weight;
                        }
                    }
                    let luminance = rgb[0] * 0.2126 + rgb[1] * 0.7152 + rgb[2] * 0.0722;
                    let reduction = luminance * if kind == Regular { 0.65 } else { 0.40 };
                    let gain = 1. - reduction;
                    let (lift, slope, saturation) = if light {
                        (0.52, 0.504, 0.96)
                    } else {
                        (0.125, gain, gain * (1.3 + 0.39 * reduction))
                    };
                    let clear = match kind {
                        Bar => 0.78,
                        Regular => 0.06,
                        Control => 0.26,
                        Clear => 0.86,
                    };
                    let transmission = (clear + 0.41 * (0.48 - tint) + 0.38 * lip).clamp(0., 1.);
                    std::array::from_fn(|k| {
                        let chroma = rgb[k] - luminance;
                        let regular = lift + slope * luminance + saturation * chroma;
                        let clear = 0.12 + 0.94 * luminance + 1.08 * chroma;
                        let c = regular + (clear - regular) * transmission;
                        let veil = match kind {
                            Clear => 0.06,
                            Bar => 0.16,
                            Control => 0.17,
                            Regular => 0.15,
                        };
                        let veil = (veil + 0.32 * (tint - 0.48)).clamp(0., 0.52) * (1. - lip);
                        c + (milk[k] - c) * veil
                    })
                } else {
                    alpha = (match kind {
                        Clear => 0.24,
                        Bar => 0.38,
                        Control => 0.52,
                        Regular => 0.62,
                    } + tint * 0.34
                        - 0.11 * lip)
                        .clamp(0., 1.);
                    milk
                };
                // Keep text-bearing faces within a readable luminance range.
                // Preserve hue on the dark variant and let the rim reflect the
                // scene freely. Clear dock glass carries illustrated icons.
                if !live && matches!(kind, Regular | Control) {
                    let body = 1. - lip;
                    if self.field.is_some() {
                        let l = face[0] * 0.2126 + face[1] * 0.7152 + face[2] * 0.0722;
                        if !light && l > 0.39 {
                            let k = body * (1. - 0.39 / l);
                            for value in &mut face {
                                *value *= 1. - k;
                            }
                        } else if light && l < 0.58 {
                            let k = body * (0.58 - l) / (1. - l);
                            for value in &mut face {
                                *value += (1. - *value) * k;
                            }
                        }
                    } else {
                        alpha = alpha.max(body * if light { 0.70 } else { 0.78 });
                    }
                }
                if kind != Bar {
                    let vertical = ny.abs();
                    let direct = ((vertical - 0.173648) / 0.826352).clamp(0., 1.);
                    let diffuse = ((vertical - 0.615661) / 0.384339).clamp(0., 1.)
                        * (1. - depth * 0.125).max(0.);
                    let edge = (0.5 + (1. - depth) * scale).clamp(0., 1.);
                    let key = edge * (1. - 0.75 * depth).max(0.) * direct;
                    let reflection = (key + diffuse / (1. + 11.333333 * (1. - diffuse))).min(1.);
                    // The sides pick up a much smaller return along the silhouette.
                    let side = edge * (1. - vertical) * 0.25;
                    let light_dir = (-0.62 * nx - 0.78 * ny).abs();
                    let glint =
                        (reflection * 0.75 + side + edge * light_dir.powi(6) * 0.55).min(1.);
                    let caustic = (1. - ((depth - 2.25) / 2.).abs()).max(0.) * light_dir;
                    for c in &mut face {
                        *c += glint * (1. - *c) * 0.93
                            + reflection * 0.12
                            + lip * (0.075 * light_dir - 0.065)
                            - 0.086 * caustic;
                    }
                    alpha += (1. - alpha) * glint;
                }
                if !live && self.field.is_some() {
                    // Keep some direct transmission over foreground windows.
                    alpha = if kind == Clear {
                        0.80 + 0.20 * lip
                    } else {
                        0.96 + 0.04 * lip
                    };
                }
                coverage(dst, face, mask * alpha);
            }
        }
    }
}

// Restrict the moving point light to the pressed lens. Apply it to the fresh
// composite before lettering so cached surfaces and text contrast are stable.
pub fn illuminate(
    pix: &mut Pixmap,
    Lens(r, radius, _): Lens,
    scale: f32,
    (cx, cy): (f32, f32),
    pressure: f32,
) {
    let (w, h) = (r.w * 0.5, r.h * 0.5);
    let radius = radius.min(w.min(h));
    let stride = pix.width() as usize;
    let reach = 65. + pressure * 19.;
    let begin_x = ((cx - reach).max(r.x) * scale) as usize;
    let begin_y = ((cy - reach).max(r.y) * scale) as usize;
    let end_x = (((cx + reach).min(r.x + r.w) * scale).ceil() as usize).min(stride);
    let end_y = (((cy + reach).min(r.y + r.h) * scale).ceil() as usize).min(pix.height() as usize);
    let pixels = pix.data_mut().as_chunks_mut::<4>().0;
    for j in begin_y..end_y {
        let py = (j as f32 + 0.5) / scale;
        for i in begin_x..end_x {
            let px = (i as f32 + 0.5) / scale;
            let dx = (cx - px) / reach;
            let dy = (cy - py) / reach;
            let falloff = (1. - dx * dx - dy * dy).max(0.);
            if falloff == 0. {
                continue;
            }
            let (depth, nx, ny) = sdf(px - r.x - w, py - r.y - h, w, h, radius);
            if depth < 0. {
                continue;
            }
            let rim = (1. - (depth - 1.1).abs() * 0.42).max(0.);
            let specular = (-nx * dx - ny * dy).max(0.) * rim;
            let intensity = pressure * falloff * falloff * (0.28 + specular * 1.6);
            let pixel = &mut pixels[j * stride + i];
            let alpha = pixel[3] as f32;
            for c in &mut pixel[..3] {
                *c = (*c as f32 + (alpha - *c as f32) * intensity)
                    .min(alpha)
                    .round() as u8;
            }
        }
    }
}
