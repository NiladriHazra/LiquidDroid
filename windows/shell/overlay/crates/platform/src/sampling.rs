//! Sample the *area* covered by a device pixel before the glass filter.
//!
//! Taking the first pixel in a cell aliases thin lettering and regular
//! patterns into broad bands. Nothing downstream can blur those away.
//! Input and output use premultiplied BGRA. No intermediate screen image.

const UNIT: u32 = 4096;
const ROUND: u32 = UNIT * UNIT / 2;

#[derive(Debug)]
struct Span {
    from: usize,
    first: usize,
    end: usize,
}

struct Axis {
    spans: Vec<Span>,
    taps: Vec<u32>,
}

impl Axis {
    fn cover(src: usize, dst: usize, step: f64) -> Self {
        // One-pixel footprints give linear interpolation on enlargement.
        // On reduction integrate over the pixel. Quantise cumulative area,
        // so that every row sums to UNIT without a biased closing tap.
        let width = step.max(1.).min(src as f64);
        let half = (src as f64 - width) * 0.5;
        let mut spans = Vec::with_capacity(dst);
        let mut taps = Vec::with_capacity(src + dst * 2);
        for i in 0..dst {
            let mid = i as f64 + 0.5 - dst as f64 * 0.5;
            let x = (half + mid * step).clamp(0., 2. * half);
            let from = x.floor() as usize;
            let to = ((x + width).ceil() as usize).min(src);
            let first = taps.len();
            let mut last = 0;
            for k in from + 1..to {
                let total = ((k as f64 - x) * UNIT as f64 / width).round() as u32;
                taps.push(total - last);
                last = total;
            }
            taps.push(UNIT - last);
            spans.push(Span {
                from,
                first,
                end: taps.len(),
            });
        }
        Self { spans, taps }
    }

    fn row(&self, data: &[u8], out: &mut [[u32; 4]]) {
        for (s, pixel) in self.spans.iter().zip(out) {
            let mut sums = [0u32; 4];
            let start = s.from * 4;
            let input = data[start..start + (s.end - s.first) * 4].chunks_exact(4);
            for (&w, color) in self.taps[s.first..s.end].iter().zip(input) {
                for j in 0..4 {
                    sums[j] += w * color[j] as u32;
                }
            }
            *pixel = sums;
        }
    }
}

/// Same centre-crop as the desktop Fill setting. The two scanline buffers
/// and one set of taps replace a full intermediate bitmap per monitor.
pub fn cover(input: &[u8], source: (u32, u32), target: (u32, u32)) -> Vec<u8> {
    let (iw, ih) = (source.0 as usize, source.1 as usize);
    let (w, h) = (target.0 as usize, target.1 as usize);
    assert!(iw > 0 && ih > 0 && w > 0 && h > 0 && input.len() == iw * ih * 4);
    if source == target {
        return input.to_vec();
    }
    let step = (iw as f64 / w as f64).min(ih as f64 / h as f64);
    let x = Axis::cover(iw, w, step);
    let y = Axis::cover(ih, h, step);
    let mut line = vec![[0u32; 4]; w];
    let mut sums = vec![[0u32; 4]; w];
    let mut row = None;
    let mut out = Vec::with_capacity(w * h * 4);
    for s in &y.spans {
        sums.fill([ROUND; 4]);
        for (i, &tap) in y.taps[s.first..s.end].iter().enumerate() {
            let at = (s.from + i) * iw * 4;
            if row != Some(at) {
                x.row(&input[at..at + iw * 4], &mut line);
                row = Some(at);
            }
            // 255 * 4096² + 4096² / 2 fits in u32. No rounding until
            // both axes have contributed, including the alpha channel.
            for (a, b) in sums.iter_mut().zip(&line) {
                for j in 0..4 {
                    a[j] += b[j] * tap;
                }
            }
        }
        for p in &sums {
            out.extend(p.map(|c| (c >> 24) as u8));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn liquid_half_scale_preserves_fine_structure() {
        let mut source = vec![];
        for y in 0..196 {
            for x in 0..320 {
                let tone = if (x + y) & 1 == 0 { 0 } else { 255 };
                source.extend([tone; 4]);
            }
        }
        let dst = cover(&source, (320, 196), (160, 98));
        assert_eq!(dst, [128; 4].repeat(160 * 98));
    }

    #[test]
    fn liquid_lens_sampling_is_centered_and_linear() {
        let f = |v: &[u8], w, h| {
            cover(
                &v.iter().flat_map(|&n| [n; 4]).collect::<Vec<_>>(),
                (v.len() as u32, 1),
                (w, h),
            )
            .chunks_exact(4)
            .map(|p| p[0])
            .collect::<Vec<_>>()
        };
        assert_eq!(f(&[0, 255], 4, 2), [0, 64, 191, 255, 0, 64, 191, 255]);
        assert_eq!(f(&[24, 48, 96, 192], 2, 1), [48, 96]);
        assert_eq!(f(&[0, 255, 0], 2, 1), [128, 128]);
        assert_eq!(f(&[255], 1, 5), [255; 5]);
    }

    #[test]
    fn liquid_fractional_resize_has_no_colour_or_alpha_drift() {
        for src in [(1, 1), (3, 2), (17, 91), (321, 273), (1080, 1920)] {
            let pixel = [240, 128, 0, 255];
            let input = pixel.repeat(src.0 * src.1);
            for dst in [(3, 1), (1, 3), (12, 12), (259, 562), (113, 57)] {
                let output = cover(
                    &input,
                    (src.0 as u32, src.1 as u32),
                    (dst.0 as u32, dst.1 as u32),
                );
                assert_eq!(output, pixel.repeat(dst.0 * dst.1));
            }
        }
    }
}
