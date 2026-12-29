//! An interactive optical sample inside this dialog. Only the project's Pearl
//! artwork is sampled. DWM is responsible for every other window.
use rune_motion::{Spring, SpringTrack};

pub const WIDTH: usize = 1170;
pub const HEIGHT: usize = 204;

pub struct Sample {
    source: Vec<u8>, // BGRX, decoded once by Windows Imaging Component.
    position: SpringTrack,
    touch: SpringTrack,
    press: SpringTrack,
    point: (f32, f32),
    // Regular and Clear share the same optical coordinates, with a
    // cached low-pass version of the original under the regular lens.
    frost: Vec<u8>,
    pub clear: bool,
}

pub struct Frame {
    pub colors: Vec<u32>,
    pub label_x: i32,
}

impl Sample {
    pub fn new(source: Vec<u8>) -> Self {
        assert_eq!(source.len(), WIDTH * HEIGHT * 4);
        Self {
            frost: frost(&source),
            source,
            touch: SpringTrack::at_rest(0.),
            press: SpringTrack::at_rest(0.),
            point: (0.5, 0.5),
            position: SpringTrack::at_rest(0.),
            clear: false,
        }
    }
    pub fn select(&mut self, now: f64, clear: bool, animate: bool) {
        self.clear = clear;
        self.position.retarget(
            now,
            f32::from(clear),
            animate.then(|| Spring::new(0.48, 0.18)),
            0.001,
        );
    }
    pub fn interact(&mut self, now: f64, point: Option<(f32, f32)>, down: bool, animated: bool) {
        if let Some(p) = point {
            self.point = p;
        }
        let hot = f32::from(point.is_some() && animated);
        let push = f32::from(down && animated);
        if hot != self.touch.target() || !animated {
            self.touch
                .retarget(now, hot, animated.then(|| Spring::new(0.23, 0.0)), 0.002);
        }
        if push != self.press.target() || !animated {
            self.press
                .retarget(now, push, animated.then(|| Spring::new(0.26, 0.08)), 0.002);
        }
    }
    pub fn moving(&self, now: f64) -> bool {
        self.position.is_moving(now) || self.touch.is_moving(now) || self.press.is_moving(now)
    }
    fn at(&self, u: f32, v: f32) -> &[u8] {
        let col = ((u * WIDTH as f32) as usize).min(WIDTH - 1);
        let row = ((v * HEIGHT as f32) as usize).min(HEIGHT - 1);
        let at = 4 * (row * WIDTH + col);
        &self.source[at..at + 3]
    }
    pub fn paint(&self, now: f64, width: usize, height: usize, pressed: bool) -> Frame {
        let (t, velocity, _) = self.position.sample(now);
        let t = t.clamp(-0.08, 1.08);
        let w = width as f32;
        let h = height as f32;
        let hot = self.touch.sample(now).0.clamp(0., 1.);
        let push = self.press.sample(now).0.clamp(0., 1.);
        let center = w * (0.27 + 0.46 * t + hot * (self.point.0 - 0.5) * 0.036);
        let stretch = stretch(velocity);
        let radius = h * (0.317 - push * 0.035 - if pressed { 0.008 } else { 0. });
        let stem = (w * (0.163 + 0.009 * push) - radius).max(0.);
        let mut row = [0.; 10];
        crate::dynamics::envelope(1. + t * 7., &mut row);
        let mut colors = vec![0u32; width * height];
        for (i, pixel) in colors.iter_mut().enumerate() {
            let x = (i % width) as f32 + 0.5;
            let y = (i / width) as f32 + 0.5;
            let u = x / w;
            let v = y / h;
            let original = self.at(u, v);
            let px = x - center;
            let py = y - h * 0.5;
            let (depth, nx, ny) = profile(px, py, radius, stem, stretch);
            if depth <= -1. {
                let shadow = 1. - 0.34 * (1. + depth / (radius * 0.54)).max(0.).powi(2);
                for (k, &c) in original.iter().enumerate() {
                    *pixel |= ((c as f32 * shadow) as u32) << (8 * k);
                }
                continue;
            }
            let bevel = (1. - depth / (radius * 0.55)).clamp(0., 1.);
            // A curved interface bends the source much more near grazing incidence.
            let shift = radius * (1. - (1. - bevel * bevel).sqrt()) * 1.52;
            let (dx, dy) = ((self.point.0 - u) * w / h, (self.point.1 - v));
            let local = hot * (1. - 0.42 * (dx * dx + dy * dy)).max(0.).powi(2);
            let shift = shift + local * bevel * h * 0.035;
            let sx = u - (nx * shift + px * 0.04) / w;
            let sy = v - (ny * shift + py * 0.04) / h;
            let sample = self.at(sx, sy);
            let i = 4 * ((sy * HEIGHT as f32) as usize).min(HEIGHT - 1) * WIDTH
                + 4 * ((sx * WIDTH as f32) as usize).min(WIDTH - 1);
            let frost = &self.frost[i..i + 3];
            let (rx, ry) = (-0.49 + local * dx * 1.9, -0.87 + local * dy * 1.9);
            let key = ((rx * nx + ry * ny) / (rx * rx + ry * ry).sqrt().max(0.001)).clamp(-1., 1.);
            let focus = key.abs().powi(4);
            let edge = (1. - depth.max(0.) / (h * 0.02).max(1.)).max(0.);
            let z = (u * 9.).min(8.999);
            let k = z as usize;
            let wave = row[k] + z.fract() * (row[k + 1] - row[k]);
            let light = (edge * (0.47 + 0.5 * focus)
                + bevel * (0.08 + 0.22 * wave)
                + local * (0.13 + 0.32 * edge)
                + 0.12 * bevel * (-key).max(0.))
            .min(1.);
            let rim = 1. - 0.29 * (1. - (bevel - 0.55).abs() * 4.).max(0.);
            // Preserve a readable center under the GDI label at both endpoints.
            let veil = ((0.58 - 0.42 * t) * (1. - bevel))
                .max(0.57 * (1. - (px.abs() / w - 0.059).max(0.) * 15.).max(0.) * (1. - bevel));
            let coverage = (depth + 0.5).clamp(0., 1.);
            for k in 0..3 {
                let f = (1. - t).clamp(0., 1.) * 0.74;
                let shade = (sample[k] as f32 * (1. - f) + frost[k] as f32 * f) * rim;
                let base = shade + (248. - shade) * veil;
                let lit = base + (255. - base) * light;
                let c = original[k] as f32 + (lit - original[k] as f32) * coverage;
                *pixel |= (c.round() as u32) << (8 * k);
            }
        }
        Frame {
            colors,
            label_x: center.round() as i32,
        }
    }
}

// Two sliding sums, one per axis. This cost is paid when the dialog
// loads the fixed-size gallery image, never on motion or redraw.
fn frost(source: &[u8]) -> Vec<u8> {
    fn pass(input: &[u8], width: usize, height: usize) -> Vec<u8> {
        const R: usize = 10;
        let mut dst = vec![0u8; input.len()];
        for y in 0..height {
            for k in 0..3 {
                let at = |x: usize| input[4 * (width * y + x.min(width - 1)) + k] as i32;
                let mut sum = (0..=2 * R).map(|i| at(i.saturating_sub(R))).sum::<i32>();
                for x in 0..width {
                    dst[4 * (height * x + y) + k] = (sum / 21) as u8;
                    sum += at(x + R + 1) - at(x.saturating_sub(R));
                }
            }
        }
        dst
    }
    pass(&pass(source, WIDTH, HEIGHT), HEIGHT, WIDTH)
}

fn stretch(velocity: f32) -> f32 {
    // At the peak of the toggle spring the back edge briefly sticks. Keep
    // the extension bounded even when the spring reverses before settling.
    (velocity * 0.20).clamp(-1., 1.)
}

// Smooth union of the main capsule and a trailing droplet. Both the distance
// and surface normal use the same blend, so the highlight crosses the neck.
fn profile(x: f32, y: f32, radius: f32, stem: f32, stretch: f32) -> (f32, f32, f32) {
    let dx = x - x.clamp(-stem, stem);
    let a = (dx * dx + y * y).sqrt().max(0.0001);
    let front = radius - a;
    if stretch.abs() < 0.001 {
        return (front, dx / a, y / a);
    }
    let tail = x + stretch * (stem + 1.72 * radius);
    let b = (tail * tail + y * y).sqrt().max(0.0001);
    let rear = radius * 0.69 * stretch.abs() - b;
    let softness = radius * 0.88;
    let k = (0.5 + 0.5 * (rear - front) / softness).clamp(0., 1.);
    let nx = (1. - k) * dx / a + k * tail / b;
    let ny = (1. - k) * y / a + k * y / b;
    let length = (nx * nx + ny * ny).sqrt().max(0.0001);
    (
        front + k * (rear - front) + softness * k * (1. - k),
        nx / length,
        ny / length,
    )
}

#[cfg(test)]
mod tests {
    use super::*;
    fn fixture() -> Sample {
        let mut bits = vec![0u8; WIDTH * HEIGHT * 4];
        for (i, p) in bits.chunks_exact_mut(4).enumerate() {
            p[2] = if i % WIDTH > WIDTH / 4 { 240 } else { 0 };
            p[0] = if i / WIDTH < HEIGHT / 3 { 240 } else { 0 };
        }
        Sample::new(bits)
    }
    #[test]
    fn lens_bends_a_line_without_altering_the_uncovered_background() {
        let sample = fixture();
        let w = 600;
        let image = sample.paint(0., w, 100, false);
        assert_eq!(image.colors[2], 240);
        assert_eq!(image.colors[98 * w + 590], 240 << 16);
        // On the upper bevel the bright blue stripe bends to the dark center.
        let blue = |x: usize, y: usize| image.colors[y * w + x] & 255;
        assert!(blue(220, 21) + 35 < blue(310, 21));
        assert!(blue(220, 19) > blue(220, 21));
    }
    #[test]
    fn reversal_keeps_velocity_and_reduced_motion_settles_without_a_timer() {
        let mut sample = fixture();
        sample.select(1., true, true);
        assert!(sample.moving(1.06));
        let before = sample.paint(1.06, 600, 100, false);
        sample.select(1.06, false, true);
        assert_eq!(before.colors, sample.paint(1.06, 600, 100, false).colors);
        sample.select(1.07, true, false);
        assert!(!sample.moving(1.07));
        let settled = sample.paint(1.07, 600, 100, false);
        assert_eq!(settled.label_x, 438);
        assert_eq!(settled.colors, sample.paint(2., 600, 100, false).colors);
    }
    #[test]
    fn real_pointer_pressure_and_release_converge_without_idle_frames() {
        let mut lens = fixture();
        let rest = lens.paint(0., 550, 84, false);
        lens.interact(0., Some((0.26, 0.23)), true, true);
        let down = lens.paint(0.12, 550, 84, true);
        assert_ne!(down.colors, rest.colors);
        assert_eq!(down.colors[5], rest.colors[5]);
        lens.interact(0.12, None, false, true);
        assert!(lens.moving(0.13));
        assert!(!lens.moving(2.));
        assert_eq!(rest.colors, lens.paint(2., 550, 84, false).colors);
        lens.interact(3., Some((0.8, 0.3)), true, false);
        assert!(!lens.moving(3.));
        assert_eq!(rest.colors, lens.paint(3., 550, 84, false).colors);
    }
    #[test]
    fn only_the_trailing_edge_stretches() {
        let mut sample = fixture();
        sample.select(0., true, true);
        let peak = (1..20)
            .map(|i| stretch(sample.position.sample(i as f64 * 0.016).1))
            .fold(0., f32::max);
        // Verify actual sampled motion, including the narrow neck that
        // connects the droplet to the moving control.
        assert!((78..=126).all(|x| profile(-(x as f32), 0., 24., 78., peak).0 > 0.));
        assert_eq!(stretch(sample.position.sample(2.).1), 0.);
        let rest = profile(-111., 0., 24., 78., 0.).0;
        assert!(rest < 0.);
        assert!(profile(-111., 0., 24., 78., 1.).0 > 0.);
        assert_eq!(rest, profile(-111., 0., 24., 78., -1.).0);
    }
}
