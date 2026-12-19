//! Time-based motion. All coordinates are logical points and time is in seconds.
//! The lens samples ahead of the visible body. Neither stage allocates or runs at idle.

#[derive(Clone, Copy, Debug, Default)]
pub struct Spring {
    x: f64,
    velocity: f64,
    target: f64,
}

impl Spring {
    pub fn at(x: f32) -> Self {
        let x = if x.is_finite() { x as f64 } else { 0.0 };
        Self {
            x,
            velocity: 0.0,
            target: x,
        }
    }
    pub fn retarget(&mut self, x: f32) {
        if x.is_finite() {
            self.target = x as f64;
        }
    }
    pub fn position(self) -> f32 {
        self.x as f32
    }
    pub fn speed(self) -> f32 {
        self.velocity as f32
    }
    pub fn active(self) -> bool {
        self.x != self.target || self.velocity != 0.0
    }
    /// Carry momentum from a released pointer into the settling spring.
    pub fn release(&mut self, target: f32, speed: f32) {
        self.retarget(target);
        self.velocity = if speed.is_finite() {
            speed.clamp(-6000., 6000.) as f64
        } else {
            0.
        };
    }
    pub fn finish(&mut self) {
        self.x = self.target;
        self.velocity = 0.0;
    }
    /// Exact underdamped solution with fixed damping ratio 0.8. A new target
    /// preserves the existing speed, including when a finger reverses direction.
    pub fn step(&mut self, seconds: f64, response: f64) {
        if !self.active() || !(seconds > 0.0 && seconds.is_finite()) {
            return;
        }
        if !response.is_finite() || response <= 0.0 || seconds > 2.0 {
            self.finish();
            return;
        }
        let omega = std::f64::consts::TAU / response.clamp(0.04, 2.0);
        let (decay, frequency) = (0.8 * omega, 0.6 * omega);
        let (sin, cos) = (frequency * seconds).sin_cos();
        let envelope = (-decay * seconds).exp();
        let delta = self.x - self.target;
        let scaled = sin / frequency;
        self.x = self.target + envelope * (delta * cos + (self.velocity + decay * delta) * scaled);
        self.velocity = envelope
            * (self.velocity * cos - (decay * self.velocity + omega * omega * delta) * scaled);
        if (self.x - self.target).abs() < 0.0001 && self.velocity.abs() < 0.001 {
            self.finish();
        }
    }
}

/// A sample of the magnifier. The two-axis stretch preserves area before lift.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct LensPose {
    pub center: f32,
    pub sample: f32,
    pub scale_x: f32,
    pub scale_y: f32,
    pub lift: f32,
}

/// One-dimensional lens for switches, tab bars, segments and sliders.
/// Positions and targets are logical points, including for normalized controls.
#[derive(Debug, Clone, Copy, Default)]
pub struct Lens {
    center: Spring,
    lift: Spring,
    sample: f64,
    held: bool,
}

impl Lens {
    pub fn at(x: f32) -> Self {
        let center = Spring::at(x);
        Self {
            center,
            sample: center.x,
            ..Default::default()
        }
    }
    pub fn target(&mut self, x: f32, held: bool) {
        self.center.retarget(x);
        self.held = held;
        self.lift.retarget(if held { 1. } else { 0. });
    }
    pub fn active(self) -> bool {
        self.center.active() || self.lift.active() || self.sample != self.center.target
    }
    pub fn advance(&mut self, dt: f64, reduced: bool) -> LensPose {
        if reduced || (dt.is_finite() && dt > 2.0) {
            self.center.finish();
            self.lift.finish();
            self.sample = self.center.target;
        } else if self.active() && dt.is_finite() && dt > 0.0 {
            // The leading sample follows the finger faster than the bezel.
            self.sample += (self.center.target - self.sample) * -(-dt / 0.019).exp_m1();
            if (self.sample - self.center.target).abs() < 0.0001 {
                self.sample = self.center.target;
            }
            self.center.step(dt, if self.held { 0.116 } else { 0.245 });
            self.lift.step(dt, if self.held { 0.155 } else { 0.225 });
        }
        self.pose(reduced)
    }
    pub fn pose(self, reduced: bool) -> LensPose {
        if reduced {
            let x = self.center.target as f32;
            return LensPose {
                center: x,
                sample: x,
                scale_x: 1.,
                scale_y: 1.,
                lift: 0.,
            };
        }
        let lift = self.lift.position().clamp(0., 1.);
        let stretch = 1.0 + 0.15 * (self.center.speed().abs() / 1100.).tanh();
        let zoom = 1.0 + lift * 0.105;
        LensPose {
            center: self.center.position(),
            sample: self.sample as f32,
            scale_x: zoom * stretch,
            scale_y: zoom / stretch,
            lift,
        }
    }
}

/// Stretch beyond a boundary with a finite asymptote and unit slope at zero.
pub fn rubber_band(distance: f32, limit: f32) -> f32 {
    if limit <= 0. || !distance.is_finite() || !limit.is_finite() {
        return 0.;
    }
    (distance as f64 / (1. + distance.abs() as f64 / limit as f64)) as f32
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn same_motion_at_different_display_rates() {
        let mut reference = Lens::at(31.);
        reference.target(265., true);
        let expected = reference.advance(0.1, false);
        for hz in [30, 60, 90, 120, 240] {
            let mut l = Lens::at(31.);
            l.target(265., true);
            for _ in 0..hz / 10 {
                l.advance(1. / hz as f64, false);
            }
            let p = l.pose(false);
            assert!((p.center - expected.center).abs() < 0.001);
            assert!((p.scale_x - expected.scale_x).abs() < 0.0001);
        }
    }
    #[test]
    fn jump_interrupt_cancel_and_rest() {
        let mut l = Lens::at(0.);
        l.target(50000., true);
        let p = l.advance(0.016, false);
        assert!(p.scale_x < 1.28 && p.scale_y > 0.85);
        assert!(p.sample > p.center);
        l.target(30., false);
        assert_eq!(l.pose(false), p);
        for _ in 0..240 {
            l.advance(1. / 120., false);
        }
        assert!(!l.active());
        assert_eq!(l.pose(false), Lens::at(30.).pose(false));
        l.target(50000., false);
        for _ in 0..240 {
            l.advance(1. / 120., false);
        }
        assert!(!l.active());
        assert_eq!(l.pose(false).center, 50000.);
    }
    #[test]
    fn reduced_motion_and_bad_input() {
        let mut l = Lens::at(4.);
        l.target(f32::NAN, true);
        assert_eq!(l.advance(f64::NAN, false).center, 4.);
        l.target(80., true);
        assert_eq!(l.advance(0., true), Lens::at(80.).pose(false));
        assert!(!l.active());
        l.target(7., false);
        l.advance(3., false);
        assert!(!l.active());
        assert_eq!(rubber_band(-10., 10.), -5.);
    }
}
