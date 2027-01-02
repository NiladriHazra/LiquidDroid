//! Material for the utility's primary native buttons. GDI draws the
//! system-font label and focus ring afterward at the actual monitor DPI.
use rune_motion::{Spring, SpringTrack};

pub struct Light(SpringTrack);
impl Default for Light {
    fn default() -> Self {
        Self(SpringTrack::at_rest(0.))
    }
}
impl Light {
    pub fn select(&mut self, time: f64, option: usize, reduce: bool) {
        let x = (option.min(2) as f32) * 4.5;
        self.0
            .retarget(time, x, (!reduce).then(|| Spring::new(0.34, 0.04)), 0.002);
    }
    pub fn moving(&self, time: f64) -> bool {
        self.0.is_moving(time)
    }
    fn row(&self, time: f64) -> [f32; 10] {
        let mut row = [0.; 10];
        crate::dynamics::envelope(self.0.sample(time).0, &mut row);
        row
    }
}
fn smooth(x: f32) -> f32 {
    let x = x.clamp(0., 1.);
    x * x * (3. - 2. * x)
}
pub struct Button {
    pub width: usize,
    pub height: usize,
    pub dpi: u32,
    pub face: u32,
    pub accent: u32,
    pub pressed: bool,
    pub primary: bool,
}
impl Button {
    // COLORREF inputs, opaque BGRA output. Never read a window's pixels.
    pub fn paint(&self, light: &Light, now: f64) -> Vec<u32> {
        let row = light.row(now);
        let scale = self.dpi.max(48) as f32 / 96.;
        let w = self.width as f32 / (scale * 2.);
        let h = self.height as f32 / (scale * 2.);
        let radius = (h * 0.84).min(w);
        let mut bits = vec![0; self.width * self.height];
        for (i, pixel) in bits.iter_mut().enumerate() {
            let x = (i % self.width) as f32 + 0.5;
            let u = x / self.width as f32;
            let x = x / scale - w;
            let y = ((i / self.width) as f32 + 0.5) / scale - h;
            let a = x.abs() - w + radius;
            let b = y.abs() - h + radius;
            let r = (a.max(0.).powi(2) + b.max(0.).powi(2)).sqrt();
            let d = radius - r - a.max(b).min(0.);
            let (nx, ny) = if r > 0. {
                (a.max(0.) * x.signum() / r, b.max(0.) * y.signum() / r)
            } else if a > b {
                (x.signum(), 0.)
            } else {
                (0., y.signum())
            };
            let key = -0.56 * nx - 0.83 * ny;
            let surface = (0.5 + d * scale).clamp(0., 1.);
            let edge = (0.5 + (1. - d) * scale).clamp(0., 1.);
            let lip = smooth(1. - d / 5.);
            // Bend the native accent gradient at the bevel, never the text.
            let z = (u * 9. - nx * lip).clamp(0., 9.);
            let k = (z as usize).min(8);
            let wave = row[k] + (row[k + 1] - row[k]) * (z - k as f32);
            let shine = edge * (0.16 + 0.57 * key.max(0.)) + wave * lip * 0.24;
            let shade = (if self.pressed { 0.16 } else { 0. }) + edge * 0.24 * (-key).max(0.);
            let tint = if self.primary {
                0.21 + wave * 0.09 + lip * 0.20 + (y / h) * 0.06
            } else {
                0.05 + wave * 0.035 + lip * 0.15
            };
            for n in 0..3 {
                let face = ((self.face >> (n * 8)) & 255) as f32;
                let accent = ((self.accent >> (n * 8)) & 255) as f32;
                let c = (face + (accent - face) * tint) * (1. - shade);
                let c = face + (c + (255. - c) * shine - face) * surface;
                *pixel |= (c.round().clamp(0., 255.) as u32) << (16 - n * 8);
            }
        }
        bits
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn reduced_motion_settles_immediately_and_idle_has_no_frames() {
        let mut l = Light::default();
        l.select(1., 2, false);
        assert!(l.moving(1.04));
        let during = l.row(1.04);
        l.select(1.04, 0, false);
        assert_eq!(l.row(1.04), during);
        l.select(1.06, 1, true);
        assert!(!l.moving(1.06));
        assert_eq!(l.row(1.06), l.row(5.));
    }
    #[test]
    fn native_button_keeps_center_legible_and_edges_directional_at_each_dpi() {
        for dpi in [96, 120, 144, 168, 192, 240, 288] {
            let b = Button {
                width: 120 * dpi / 96,
                height: 32 * dpi / 96,
                dpi: dpi as u32,
                face: 0xf0f0f0,
                accent: 0xd77800,
                pressed: false,
                primary: true,
            };
            let l = Light::default();
            let image = b.paint(&l, 0.);
            assert_eq!(image.len(), b.width * b.height);
            assert_eq!(image[0], b.face);
            let green = |i: usize| ((image[i] >> 8) & 255) as i32;
            let mid = b.width / 2;
            assert!(green(mid) > green(image.len() - mid) + 15);
            assert!(green(b.height / 2 * b.width + mid) >= 180);
            let pressed = Button { pressed: true, ..b };
            assert_ne!(image, pressed.paint(&l, 0.));
        }
    }
}
