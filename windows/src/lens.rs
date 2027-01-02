//! An interactive optical sample inside this dialog. Only the project's Lagoon
//! artwork is sampled. DWM is responsible for every other window.
use rune_motion::{Spring, SpringTrack};

pub const WIDTH: usize = 852;
pub const HEIGHT: usize = 136;

pub struct Sample {
    source: Vec<u8>, // BGRX, decoded once by Windows Imaging Component.
    position: SpringTrack,
    touch: SpringTrack,
    press: SpringTrack,
    point: (f32, f32),
    // Regular and Clear share the same optical coordinates, with a
    // cached low-pass version of the original under the regular lens.
    frost: Vec<u8>,
    thin: Vec<u8>,
    pub clear: bool,
    origin: Option<f32>,
    dragging: bool,
}

pub struct Frame {
    pub colors: Vec<u32>,
    pub label_x: i32,
}

impl Sample {
    pub fn new(source: Vec<u8>) -> Self {
        assert_eq!(source.len(), WIDTH * HEIGHT * 4);
        Self {
            frost: frost::<18>(&source),
            thin: frost::<2>(&source),
            source,
            touch: SpringTrack::at_rest(0.),
            press: SpringTrack::at_rest(0.),
            point: (0.5, 0.5),
            position: SpringTrack::at_rest(0.),
            clear: false,
            origin: None,
            dragging: false,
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
    // Keep native Button click semantics until a horizontal drag is clear.
    // During capture position tracks the finger even with animations disabled.
    pub fn begin(&mut self, x: f32) {
        self.origin = Some(x);
        self.dragging = false;
    }
    pub fn drag(&mut self, now: f64, x: f32) -> bool {
        let Some(origin) = self.origin else {
            return false;
        };
        if !self.dragging && (x - origin).abs() < 0.012 {
            return false;
        }
        self.dragging = true;
        self.position
            .retarget(now, ((x - 0.27) / 0.46).clamp(0., 1.), None, 0.001);
        true
    }
    pub fn release(&mut self, now: f64, x: Option<f32>, animate: bool) -> Option<bool> {
        self.origin = None;
        if !std::mem::take(&mut self.dragging) {
            return None;
        }
        let clear = x.map_or(self.clear, |u| u >= 0.5);
        self.select(now, clear, animate);
        Some(clear)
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
        // Most of the artwork is outside the lens. Reject whole runs
        // before evaluating the droplet SDF or computing a square root.
        let reach_x = if stretch.abs() < 0.001 {
            stem + 1.5 * radius
        } else {
            stem + 3.2 * radius
        };
        let dip = h / 87.;
        let span = (0.5 * radius / dip).min(20.);
        let reach = (1.5 * radius).min(80. * dip) * (1. + 1.5 * push);
        let clear = t.clamp(0., 1.);
        for (j, line) in colors.chunks_exact_mut(width).enumerate() {
            let y = j as f32 + 0.5;
            let py = y - h * 0.5;
            for (i, pixel) in line.iter_mut().enumerate() {
                let x = i as f32 + 0.5;
                let u = x / w;
                let v = y / h;
                let original = self.at(u, v);
                let px = x - center;
                if px.abs() > reach_x || py.abs() > radius * 1.5 {
                    *pixel = u32::from_le_bytes([original[0], original[1], original[2], 0]);
                    continue;
                }
                let (depth, nx, ny) = profile(px, py, radius, stem, stretch);
                if depth <= -1. {
                    let shadow = 1. - 0.13 * (1. + depth / (radius * 0.48)).max(0.).powi(2);
                    for (k, &c) in original.iter().enumerate() {
                        *pixel |= ((c as f32 * shadow) as u32) << (8 * k);
                    }
                    continue;
                }
                // Display-space port of library/glass/src/lens.wgsl. A ray
                // inside the bevel moves *towards* the centre of the source.
                // Dividing by 1 + sqrt avoids cancellation on the flat face.
                let d = depth.max(0.) / dip;
                let bevel = 1. - (d / span).clamp(0., 1.);
                let b2 = bevel * bevel;
                let sag = b2 / (1. + (1. - b2).sqrt());
                let (dx, dy) = ((self.point.0 - u) * w, (self.point.1 - v) * h);
                let distance = (dx * dx + dy * dy) / reach.powi(2);
                let contact = if hot > 0. && distance < 5. {
                    let t = ((5. - distance) / 1.5).clamp(0., 1.);
                    hot * (-0.564 * distance).exp2() * (t * t * (3. - 2. * t))
                } else {
                    0.
                };
                let front = contact * (0.5 - (nx * dx + ny * dy) / reach).clamp(0., 1.);
                let offset = sag * radius * (1. + front * 0.17);
                let sx = u - nx * offset / w;
                let sy = v - ny * offset / h;
                let split = b2 * dip * 0.60;
                let delta = (
                    nx * split * WIDTH as f32 / w,
                    ny * split * HEIGHT as f32 / h,
                );
                let sampler = Sampler::at(sx, sy, delta);
                let a = if clear == 1. {
                    [0.; 3]
                } else {
                    sampler.color(&self.frost)
                };
                let b = if clear == 0. {
                    a
                } else {
                    sampler.color(&self.thin)
                };
                let bg: [f32; 3] = std::array::from_fn(|k| a[k] + (b[k] - a[k]) * clear);
                let luma = bg[0] * 0.0722 + bg[1] * 0.7152 + bg[2] * 0.2126;
                let level = (0.52 - 0.395 * clear) * 255. + (0.504 + 0.451 * clear) * luma;
                let sat = 0.96 + 0.10 * clear;
                // Protect the small native black label over a dark rock. The
                // lift falls to zero before the lip and on brighter photos.
                let inner = ((stem + 0.3 * radius - px.abs()) / radius).clamp(0., 1.)
                    * ((radius - py.abs()) / (radius * 0.5)).clamp(0., 1.);
                let level = level + (157. - level).max(0.) * inner;
                let pitch = (nx.abs() + ny.abs()).max(0.001) / dip;
                let reflection = gloss(d, ny.abs(), pitch);
                let z = (u * 9.).min(8.999);
                let k = z as usize;
                let wave = row[k] + z.fract() * (row[k + 1] - row[k]);
                let sheen = reflection * (0.90 + 0.10 * wave);
                let light = contact * 0.14 + front * (0.29 * b2 * b2 + 0.23 * sheen);
                let coverage = (0.5 + depth / (dip * pitch)).clamp(0., 1.);
                for k in 0..3 {
                    let c = level + (bg[k] - luma) * sat;
                    let exposed =
                        c + sheen * (c * (-0.088 + 0.355 * clear) + 255. * (0.147 + 0.053 * clear));
                    let glint = (exposed / (0.60 - 0.30 * clear)).clamp(0., 306.);
                    let lit = (exposed + light * (glint - exposed)).clamp(0., 255.);
                    let color = original[k] as f32 + (lit - original[k] as f32) * coverage;
                    *pixel |= ((color + 0.5) as u32) << (8 * k);
                }
            }
        }
        Frame {
            colors,
            label_x: center.round() as i32,
        }
    }
}

fn gloss(depth: f32, vertical: f32, pixel: f32) -> f32 {
    if depth >= 8. {
        return 0.;
    }
    let fall = (0.5 + (1. - depth) / pixel).clamp(0., 1.);
    let direct = if depth < 1. {
        fall * (1. - 0.75 * depth)
    } else {
        0.
    };
    let key = direct * ((vertical - 0.173648) / 0.826352).clamp(0., 1.);
    let diffuse = ((vertical - 0.615661) / 0.384339).clamp(0., 1.) * (1. - depth * 0.125);
    (key + diffuse / (1. + 11.333333 * (1. - diffuse))).min(1.)
}

// Texel centres and interpolation match the Android sampler. Avoid a
// one-texel jitter when the pointer moves the highlight slowly. Both
// diffusion layers share coordinates and weights while the lens moves.
struct Sampler {
    at: usize,
    dx: f32,
    dy: f32,
    delta: (f32, f32),
}
impl Sampler {
    fn at(u: f32, v: f32, delta: (f32, f32)) -> Self {
        let x = (u * WIDTH as f32 - 0.5).clamp(0., WIDTH as f32 - 1.);
        let y = (v * HEIGHT as f32 - 0.5).clamp(0., HEIGHT as f32 - 1.);
        let i = (x as usize).min(WIDTH - 2);
        let j = (y as usize).min(HEIGHT - 2);
        let dx = x - i as f32;
        let dy = y - j as f32;
        Self {
            at: (j * WIDTH + i) * 4,
            dx,
            dy,
            delta,
        }
    }
    fn color(&self, src: &[u8]) -> [f32; 3] {
        let Self { at, dx, dy, delta } = *self;
        std::array::from_fn(|c| {
            let top = src[at + c] as f32;
            let lower = at + c + WIDTH * 4;
            let bottom = src[lower] as f32;
            let da = src[at + c + 4] as f32 - top;
            let db = src[lower + 4] as f32 - bottom;
            let a = top + dx * da;
            let b = bottom + dx * db;
            if delta == (0., 0.) {
                return a + dy * (b - a);
            }
            let slope = (da + dy * (db - da)) * delta.0 + (b - a) * delta.1;
            a + dy * (b - a) + (c as f32 - 1.) * slope.clamp(-9., 9.)
        })
    }
}

// Three separable box passes approximate the two gallery diffusion
// radii at the strip's 1.55 source pixels per DIP. Only paid at load.
fn frost<const R: usize>(source: &[u8]) -> Vec<u8> {
    fn blur<const R: usize>(src: &[u8], out: &mut [u8], w: usize, h: usize) {
        for y in 0..h {
            for c in 0..3 {
                let get = |x: usize| src[4 * (w * y + x.min(w - 1)) + c] as i32;
                let mut sum = (0..=2 * R).map(|i| get(i.saturating_sub(R))).sum::<i32>();
                for x in 0..w {
                    out[4 * (h * x + y) + c] = ((sum + R as i32) / (2 * R + 1) as i32) as u8;
                    sum += get(x + R + 1) - get(x.saturating_sub(R));
                }
            }
        }
    }
    let mut temp = vec![0; source.len()];
    let mut result = vec![0; source.len()];
    for i in 0..3 {
        blur::<R>(
            if i == 0 { source } else { &result },
            &mut temp,
            WIDTH,
            HEIGHT,
        );
        blur::<R>(&temp, &mut result, HEIGHT, WIDTH);
    }
    result
}
fn stretch(velocity: f32) -> f32 {
    // At the peak of the toggle spring the back edge briefly sticks. Keep
    // the extension bounded even when the spring reverses before settling.
    (velocity * 0.20).clamp(-1., 1.)
}

// Smooth union of the main capsule and a trailing droplet. Both the distance
// and surface normal use the same blend, so the highlight crosses the neck.
fn profile(x: f32, y: f32, radius: f32, stem: f32, stretch: f32) -> (f32, f32, f32) {
    if stretch.abs() < 0.001 && x.abs() <= stem && y.abs() >= 0.0001 {
        return (radius - y.abs(), 0., y.signum());
    }
    let dx = x - x.clamp(-stem, stem);
    let a = (dx * dx + y * y).sqrt().max(0.0001);
    let front = radius - a;
    if stretch.abs() < 0.001 {
        return (front, dx / a, y / a);
    }
    let tail = x + stretch * (stem + 1.72 * radius);
    // When even the horizontal distance puts the trail outside the
    // smooth-union band, it cannot affect depth or the surface normal.
    if tail.abs() >= radius * (0.69 * stretch.abs() + 0.88) - front {
        return (front, dx / a, y / a);
    }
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
        for (i, p) in bits.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            p[2] = if i % WIDTH > WIDTH / 4 { 240 } else { 0 };
            p[0] = if i / WIDTH < HEIGHT / 3 { 240 } else { 0 };
        }
        Sample::new(bits)
    }
    #[test]
    fn drag_is_direct_and_cancel_restores_the_committed_side() {
        let mut lens = fixture();
        lens.begin(0.27);
        assert!(!lens.drag(0., 0.275));
        assert!(lens.drag(0.1, 0.5));
        assert_eq!(lens.paint(0.1, 600, 100, true).label_x, 300);
        assert_eq!(lens.release(0.2, None, false), Some(false));
        assert_eq!(lens.paint(0.2, 600, 100, false).label_x, 162);
        assert!(!lens.moving(0.2));
        lens.begin(0.22);
        assert!(lens.drag(1., 0.68));
        assert_eq!(lens.release(1.1, Some(0.68), true), Some(true));
        assert!(lens.clear);
        assert!(!lens.moving(3.));
        assert_eq!(lens.release(3., None, false), None);
    }
    #[test]
    fn lens_bends_a_line_without_altering_the_uncovered_background() {
        let mut sample = fixture();
        let w = 600;
        let image = sample.paint(0., w, 100, false);
        assert_eq!(image.colors[2], 240);
        assert_eq!(image.colors[98 * w + 590], 240 << 16);
        // Without refraction the blue stripe would dim monotonically
        // towards the bottom. The upper rim brings the darker centre
        // above the stripe. The probe stays outside the text mask.
        for (clear, minimum) in [(false, 35), (true, 150)] {
            sample.select(1., clear, false);
            let frame = sample.paint(1., w, 100, false);
            let blue = |y: usize| frame.colors[y * w + frame.label_x as usize + 58] & 255;
            assert_eq!(blue(17), 240);
            assert!(blue(19) + minimum < blue(26));
            assert!(blue(35) < blue(26));
        }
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
    fn sampling_uses_the_same_bilinear_weights_and_opposing_dispersion() {
        let mut art = vec![0u8; WIDTH * HEIGHT * 4];
        for (i, level) in [(0, 20u8), (1, 60), (WIDTH, 100), (WIDTH + 1, 140)] {
            art[4 * i..4 * i + 3].fill(level);
        }
        let (u, v) = (1. / WIDTH as f32, 1. / HEIGHT as f32);
        let center = Sampler::at(u, v, (0., 0.));
        assert_eq!(center.color(&art), [80.; 3]);
        let bevel = Sampler::at(u, v, (0.05, 0.));
        assert_eq!(bevel.color(&art), [78., 80., 82.]);
        assert_eq!(Sampler::at(u, v, (1., 1.)).color(&art), [71., 80., 89.]);
        assert_eq!(Sampler::at(-0.1, -0.1, (0., 0.)).color(&art), [20.; 3]);
    }

    #[test]
    fn trail_outside_the_union_leaves_the_front_normal_unchanged() {
        for x in [50., 65., 84., 98., 115.] {
            for y in [-31., -0.5, 0.5, 5., 12., 39.] {
                for sign in [-1., 1.] {
                    let rest = profile(x * sign, y, 24., 78., 0.);
                    let moving = profile(x * sign, y, 24., 78., sign);
                    assert_eq!(rest, moving);
                    let (_, nx, ny) = moving;
                    assert!((nx.hypot(ny) - 1.).abs() < 1e-5);
                }
            }
        }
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
