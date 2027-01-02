//! Display-space counterpart of Rune's backdrop_blur.wgsl for a wallpaper.
//! Run once on the wallpaper worker. Never read the screen, call the GPU,
//! keep a frame clock or make a full-size float copy of the image.
use rune_paint::backdrop_math::{jimenez_down13, levels, SIGMAS};

type Texel = [f32; 4];
type Pair = [Texel; 2];

struct Level {
    width: usize,
    height: usize,
    texels: Vec<Texel>,
}

// A half-texel bilinear tap covers a 2x2 square. Rune's 13 taps collapse
// exactly into the sum of two separable 6x6 filters. Evaluate six input
// rows, reuse four of them, and never round intermediate levels to bytes.
fn horizontal<T: Into<f32> + Copy>(src: &[[T; 4]], dst: &mut [Pair]) {
    let last = src.len() - 1;
    for (i, pair) in dst.iter_mut().enumerate() {
        let x = i * 2;
        let a = src[x.saturating_sub(2)];
        let b = src[x.saturating_sub(1)];
        let c = src[x];
        let d = src[(x + 1).min(last)];
        let e = src[(x + 2).min(last)];
        let f = src[(x + 3).min(last)];
        for j in 0..4 {
            let middle = c[j].into() + d[j].into();
            let inner = b[j].into() + e[j].into() + middle;
            pair[0][j] = a[j].into() + f[j].into() + middle + inner;
            pair[1][j] = inner;
        }
    }
}

fn down<T: Into<f32> + Copy>(src: &[[T; 4]], w: usize, h: usize) -> Level {
    let (width, height) = (w.div_ceil(2), h.div_ceil(2));
    let mut texels = Vec::with_capacity(width * height);
    let mut rows: [Vec<Pair>; 6] = std::array::from_fn(|_| vec![[[0.; 4]; 2]; width]);
    let mut weights = [[0.; 4]; 13];
    weights[0][0] = 0.25;
    weights[3][1] = 0.25;
    let [outer, inner, ..] = jimenez_down13(weights);
    for y in 0..height {
        rows.rotate_left(2);
        for (j, row) in rows.iter_mut().enumerate().skip(if y == 0 { 0 } else { 4 }) {
            let offset = (2 * y + j).saturating_sub(2).min(h - 1) * w;
            horizontal(&src[offset..offset + w], row);
        }
        let [a, b, c, d, e, f] = &rows;
        for i in 0..width {
            texels.push(std::array::from_fn(|j| {
                let outer_sum = (a[i][0][j] + f[i][0][j])
                    + (b[i][0][j] + e[i][0][j])
                    + 2. * (c[i][0][j] + d[i][0][j]);
                let inner_sum = b[i][1][j] + e[i][1][j] + c[i][1][j] + d[i][1][j];
                outer * outer_sum + inner * inner_sum
            }));
        }
    }
    Level {
        width,
        height,
        texels,
    }
}

#[inline]
fn tent(a: Texel, b: Texel, c: Texel) -> Texel {
    std::array::from_fn(|i| (a[i] + b[i] * 2. + c[i]) * 0.25)
}

impl Level {
    // A separable [1, 2, 1] tent commutes with the linear upsampling step.
    fn soften(&mut self) {
        let w = self.width;
        for row in self.texels.chunks_exact_mut(w) {
            let mut prev = row[0];
            for x in 0..w {
                let mid = row[x];
                row[x] = tent(prev, mid, row[(x + 1).min(w - 1)]);
                prev = mid;
            }
        }
        let mut prev = self.texels[..w].to_vec();
        for y in 0..self.height {
            let (row, next) = self.texels[y * w..].split_at_mut(w);
            for x in 0..w {
                let mid = row[x];
                row[x] = tent(prev[x], mid, next.get(x).copied().unwrap_or(mid));
                prev[x] = mid;
            }
        }
    }

    // Output pixel centres hit the coarse grid at n +/- a quarter texel.
    // The last pixel on an odd-size monitor stays in phase with the rest.
    fn expand(&self, w: usize, h: usize, mut store: impl FnMut(usize, Texel)) {
        let mut row = vec![[0.; 4]; self.width];
        for y in 0..h {
            let i = y / 2;
            let j = if y % 2 == 0 {
                i.saturating_sub(1)
            } else {
                (i + 1).min(self.height - 1)
            };
            let a = &self.texels[i * self.width..][..self.width];
            let b = &self.texels[j * self.width..][..self.width];
            for x in 0..self.width {
                row[x] = std::array::from_fn(|k| a[x][k] * 0.75 + b[x][k] * 0.25);
            }
            for x in 0..w {
                let u = x / 2;
                let v = if x % 2 == 0 {
                    u.saturating_sub(1)
                } else {
                    (u + 1).min(self.width - 1)
                };
                store(
                    y * w + x,
                    std::array::from_fn(|k| row[u][k] * 0.75 + row[v][k] * 0.25),
                );
            }
        }
    }
}

// The input here is a convex combination of BGRA8 samples. At 2^23 the
// spacing between adjacent f32 values is one, so the addition rounds to
// nearest, ties to even. Its low byte is the original channel's integer.
// Avoid four scalar rintf calls per output texel on baseline x64.
#[inline]
fn quantize(channel: f32) -> u8 {
    debug_assert!((-0.001..=255.001).contains(&channel));
    (8_388_608. + channel.max(0.)).to_bits() as u8
}

pub(crate) fn apply(data: &mut [u8], w: usize, h: usize, sigma: f32) {
    if w == 0 || h == 0 || !sigma.is_finite() || sigma <= 0. {
        return;
    }
    let (pixels, remainder) = data.as_chunks_mut::<4>();
    assert!(remainder.is_empty() && w.checked_mul(h) == Some(pixels.len()));
    let (n, mix) = levels(sigma, SIGMAS.len() - 1);
    let mut stack = vec![down(pixels, w, h)];
    for _ in 0..n {
        let p = stack.last().unwrap();
        if mix == 0. || (p.width, p.height) == (1, 1) {
            break;
        }
        let next = down(&p.texels, p.width, p.height);
        stack.push(next);
    }
    let mut current = stack.pop().unwrap();
    let mut weight = if stack.len() == n { mix } else { 1. };
    while let Some(mut fine) = stack.pop() {
        current.soften();
        current.expand(fine.width, fine.height, |i, colour| {
            let dst = &mut fine.texels[i];
            for c in 0..4 {
                dst[c] += (colour[c] - dst[c]) * weight;
            }
        });
        current = fine;
        weight = 1.;
    }
    // A downscaled display texture can ask for a sub-level blur. Crossfade
    // variance all the way to zero instead of clamping to a foggy minimum.
    let blend = (sigma / SIGMAS[0]).min(1.).powi(2);
    if blend == 1. {
        current.expand(w, h, |i, colour| {
            pixels[i] = colour.map(quantize);
        });
    } else {
        current.expand(w, h, |i, colour| {
            let src = pixels[i];
            pixels[i] = std::array::from_fn(|c| {
                let v = src[c] as f32;
                quantize(v + (colour[c] - v) * blend)
            });
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn liquid_u8_output_matches_scalar_rounding_including_half_values() {
        for n in 0..=(255 * 1024) {
            let v = n as f32 / 1024.;
            assert_eq!(quantize(v), v.round_ties_even() as u8);
        }
    }

    #[test]
    fn liquid_filter_matches_rune_at_each_half_texel() {
        for (w, h) in [(1usize, 1usize), (1, 7), (3, 1), (14, 19), (73, 22)] {
            let image: Vec<_> = (0..w * h)
                .map(|i| std::array::from_fn(|c| ((i * 131 + c * 79 + i / 7) % 256) as u8))
                .collect();
            let half = down(&image, w, h);
            for y in 0..half.height {
                for x in 0..half.width {
                    let tap = |(ox, oy): (isize, isize)| -> Texel {
                        let px = |u: isize, v: isize| {
                            let i = (2 * x as isize + ox + u).clamp(0, w as isize - 1) as usize;
                            let j = (2 * y as isize + oy + v).clamp(0, h as isize - 1) as usize;
                            image[j * w + i].map(f32::from)
                        };
                        std::array::from_fn(|c| {
                            (px(0, 0)[c] + px(1, 0)[c] + px(1, 1)[c] + px(0, 1)[c]) * 0.25
                        })
                    };
                    let taps = [
                        (-2, -2),
                        (0, -2),
                        (2, -2),
                        (-1, -1),
                        (1, -1),
                        (-2, 0),
                        (0, 0),
                        (2, 0),
                        (-1, 1),
                        (1, 1),
                        (-2, 2),
                        (0, 2),
                        (2, 2),
                    ]
                    .map(tap);
                    assert_eq!(half.texels[y * half.width + x], jimenez_down13(taps));
                }
            }
        }
    }

    #[test]
    fn liquid_rune_interpolates_the_measured_blur_width() {
        // A horizontal step gives a line-spread function after one
        // difference. Its weighted second moment measures the actual sigma.
        for sigma in [1.58_f32, 2.71875, 4.53, 9.62, 12.25, 19.51, 39.15] {
            let mut sample: Vec<_> = (0..1024)
                .flat_map(|x| [if x < 512 { 0u8 } else { 255 }; 4])
                .collect();
            apply(&mut sample, 1024, 1, sigma);
            let mut variance = 0.;
            let mut centre = 0.;
            for (x, data) in sample.as_chunks::<4>().0.windows(2).enumerate() {
                let amplitude = (data[1][0] as f32 - data[0][0] as f32) / 255.;
                assert!(amplitude >= 0.);
                centre += amplitude * (x as f32 - 511.);
                variance += amplitude * (x as f32 - 511.).powi(2);
            }
            assert!(centre.abs() < 0.02);
            let measured = variance.sqrt();
            assert!(
                (measured / sigma - 1.).abs() < 0.085,
                "{measured} vs {sigma}"
            );
        }
    }

    #[test]
    fn liquid_filter_respects_reflections_and_premultiplied_alpha() {
        for sigma in [0., 0.01, 0.78, 1.45, 1.58, 2.71875, 4.53, 12.25, 28., 63.] {
            let mut sample: Vec<_> = (0..128 * 64)
                .flat_map(|p| {
                    let x = p % 128;
                    let c = ((x.min(127 - x) * 19 + p / 128 * 29) % 256) as u8;
                    [c / 2, c, c / 4, c]
                })
                .collect();
            apply(&mut sample, 128, 64, sigma);
            for row in sample.chunks_exact(128 * 4) {
                let texels = row.as_chunks::<4>().0;
                for (a, b) in texels.iter().zip(texels.iter().rev()) {
                    assert_eq!(a, b);
                    assert!(a.iter().all(|v| *v <= a[3]));
                }
            }
        }
    }
}
