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
        self.integrate(seconds, response, 0.8, 0.0001);
    }
    fn integrate(&mut self, seconds: f64, response: f64, damping: f64, tolerance: f64) {
        if !self.active() || !(seconds > 0.0 && seconds.is_finite()) {
            return;
        }
        if !response.is_finite() || response <= 0.0 || seconds > 2.0 {
            self.finish();
            return;
        }
        let omega = std::f64::consts::TAU / response.clamp(0.04, 2.0);
        let decay = damping * omega;
        let frequency = (1. - damping * damping).max(0.).sqrt() * omega;
        let (scaled, cos) = if frequency == 0. {
            // lim sin(wt)/w = t at critical damping.
            (seconds, 1.)
        } else {
            let (sin, cos) = (frequency * seconds).sin_cos();
            (sin / frequency, cos)
        };
        let envelope = (-decay * seconds).exp();
        let delta = self.x - self.target;
        self.x = self.target + envelope * (delta * cos + (self.velocity + decay * delta) * scaled);
        self.velocity = envelope
            * (self.velocity * cos - (decay * self.velocity + omega * omega * delta) * scaled);
        if (self.x - self.target).abs() < tolerance && self.velocity.abs() < 10. * tolerance {
            self.finish();
        }
    }
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub(crate) enum LensProfile {
    #[default]
    Free,
    Switch,
    Slider,
    Segment,
    Tab,
}

impl LensProfile {
    fn step_lift(self, spring: &mut Spring, seconds: f64, up: bool) {
        match self {
            Self::Free => spring.step(seconds, if up { 0.155 } else { 0.225 }),
            Self::Slider | Self::Switch if up => spring.integrate(seconds, 0.27, 0.625, 0.001),
            Self::Slider | Self::Switch => spring.integrate(seconds, 0.50, 0.70, 0.001),
            Self::Tab | Self::Segment => spring.integrate(seconds, 0.25, 1., 0.001),
        }
    }
    pub(crate) fn extent(self, width: f32, height: f32, lift: f32) -> (f32, f32) {
        let (dw, dh) = match self {
            Self::Switch => (width * (58. / 37. - 1.), height * (38.333333 / 24. - 1.)),
            Self::Slider => (width * 0.55, height * 0.55),
            Self::Segment => (24., 16.),
            Self::Tab => (16., 16.),
            Self::Free => (0., 0.),
        };
        (width + dw * lift, height + dh * lift)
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
    profile: LensProfile,
    remaining: f64,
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
        let resting = !self.lift.active() && self.lift.position() == 0.;
        self.center.retarget(x);
        if held {
            self.lift.retarget(1.);
        }
        if held && !self.held && self.profile != LensProfile::Free {
            self.remaining = 0.22;
            // The first poll after accepting a press can have zero elapsed
            // time. Lead only a resting lift by 8.33 ms so its first paint
            // already has displacement and velocity. Never restart a spring
            // in flight or advance a gesture's center or commit time.
            if resting {
                self.profile.step_lift(&mut self.lift, 1. / 120., true);
            }
        }
        self.held = held;
        if !held && self.remaining <= 0. && !self.waiting_for_center() {
            self.lift.retarget(0.);
        }
    }
    pub(crate) fn for_control(x: f32, profile: LensProfile) -> Self {
        Self {
            profile,
            ..Self::at(x)
        }
    }
    fn waiting_for_center(&self) -> bool {
        matches!(self.profile, LensProfile::Segment | LensProfile::Tab)
            && (self.center.target - self.center.x).abs() > 8.
            && self.lift.target > 0.
    }
    pub fn active(self) -> bool {
        self.center.active()
            || self.lift.active()
            || self.sample != self.center.target
            || self.remaining > 0.
    }
    pub fn advance(&mut self, dt: f64, reduced: bool) -> LensPose {
        if reduced || (dt.is_finite() && dt > 2.0) {
            self.center.finish();
            self.remaining = 0.;
            self.lift.retarget(if self.held { 1. } else { 0. });
            self.lift.finish();
            self.sample = self.center.target;
        } else if self.active() && dt.is_finite() && dt > 0.0 {
            // The leading sample follows the finger faster than the bezel.
            self.sample += (self.center.target - self.sample) * -(-dt / 0.019).exp_m1();
            if (self.sample - self.center.target).abs() < 0.0001 {
                self.sample = self.center.target;
            }
            match self.profile {
                LensProfile::Switch => self.center.integrate(dt, 0.30, 0.75, 0.022),
                LensProfile::Slider => self.center.integrate(dt, 0.19869, 1., 0.001),
                LensProfile::Tab if cfg!(target_arch = "wasm32") && !self.held => {
                    // A cancelled tab may be returning across several cells.
                    // Ease the return without slowing the captured pointer.
                    self.center.integrate(dt, 0.435, 0.87, 0.05)
                }
                LensProfile::Segment | LensProfile::Tab => {
                    self.center
                        .integrate(dt, if self.held { 0.20 } else { 0.40 }, 0.85, 0.05)
                }
                LensProfile::Free => self.center.step(dt, if self.held { 0.116 } else { 0.245 }),
            }
            // Split a frame at the minimum lifetime. Only the visual effect
            // waits for lift. Selection and haptics complete on pointer up.
            let rise = dt.min(self.remaining);
            self.remaining -= rise;
            if self.held || self.waiting_for_center() {
                self.profile.step_lift(&mut self.lift, dt, true);
            } else {
                self.profile.step_lift(&mut self.lift, rise, true);
                if self.remaining <= 0. {
                    self.lift.retarget(0.);
                    self.profile.step_lift(&mut self.lift, dt - rise, false);
                }
            }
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
        let lift = self.lift.position().clamp(
            0.,
            if self.profile == LensProfile::Free {
                1.
            } else {
                1.15
            },
        );
        let stretch = 1.0 + 0.15 * (self.center.speed().abs() / 1100.).tanh();
        let zoom = if self.profile == LensProfile::Free {
            1.0 + lift * 0.105
        } else {
            1.
        };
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
    fn optical_extents_do_not_apply_a_second_zoom() {
        let (w, h) = LensProfile::Switch.extent(37., 24., 1.);
        assert!((w - 58.).abs() < 0.001 && (h - 38.33333).abs() < 0.001);
        let (w, h) = LensProfile::Slider.extent(37., 24., 1.);
        assert!((w - 57.35).abs() < 0.001 && (h - 37.2).abs() < 0.001);
        assert_eq!(LensProfile::Tab.extent(64., 50., 1.), (80., 66.));
        assert_eq!(LensProfile::Segment.extent(80., 32., 1.), (104., 48.));
    }
    #[test]
    fn idle_contact_is_visible_at_zero_elapsed_time_without_stealing_momentum() {
        for profile in [
            LensProfile::Switch,
            LensProfile::Slider,
            LensProfile::Segment,
            LensProfile::Tab,
        ] {
            let mut lens = Lens::for_control(10., profile);
            lens.target(10., true);
            let first = lens.advance(0., false);
            assert!(
                first.lift > 0. && first.lift < 0.05,
                "{profile:?} {first:?}"
            );
            assert_eq!(first.center, 10.);
            assert_eq!(lens.pose(true).lift, 0.);
            assert_eq!(lens.remaining, 0.22);
            assert!(lens.advance(1. / 120., false).lift > 2. * first.lift);
            lens.target(10., false);
            lens.advance(0.25, false);
            let speed = lens.lift.speed();
            lens.target(10., true);
            assert!(speed.abs() > 0.);
            assert_eq!(lens.lift.speed(), speed);
        }
        let mut free = Lens::at(10.);
        free.target(10., true);
        assert_eq!(free.pose(false).lift, 0.);
    }
    #[test]
    fn quick_tap_retains_lift_and_commits_position_independently() {
        for profile in [LensProfile::Slider, LensProfile::Switch] {
            for hz in [30, 60, 90, 120, 240] {
                let mut lens = Lens::for_control(0., profile);
                lens.target(0., true);
                let dt = 1. / hz as f64;
                lens.advance(dt, false);
                lens.target(22., false);
                for _ in 1..hz / 5 {
                    lens.advance(dt, false);
                }
                let p = lens.pose(false);
                assert!(p.center > 20. && p.lift > 1., "{hz}: {p:?}");
                for _ in 0..hz {
                    lens.advance(dt, false);
                }
                assert!(!lens.active(), "{hz}: {lens:?}");
                assert_eq!(lens.pose(false).lift, 0.);
            }
        }
    }
    #[test]
    fn interrupting_a_drag_with_reduced_motion_leaves_no_idle_work() {
        for profile in [
            LensProfile::Slider,
            LensProfile::Switch,
            LensProfile::Tab,
            LensProfile::Segment,
        ] {
            for hz in [60, 120] {
                let dt = 1. / hz as f64;
                for reduce in [false, true] {
                    let mut lens = Lens::for_control(0., profile);
                    lens.target(96., true);
                    for _ in 0..hz / 10 {
                        lens.advance(dt, false);
                    }
                    assert!(lens.active());
                    lens.target(48., false);
                    // Simulate a live preference change on the release frame.
                    let release = lens.advance(0., reduce);
                    if reduce {
                        assert_eq!(release, Lens::at(48.).pose(false));
                    }
                    let mut steps = 0;
                    while lens.active() && steps < 2 * hz {
                        lens.advance(dt, reduce);
                        steps += 1;
                    }
                    assert_eq!(steps == 0, reduce);
                    assert!(!lens.active());
                    for _ in 0..hz {
                        assert_eq!(lens.advance(dt, false), Lens::at(48.).pose(false));
                        assert!(!lens.active());
                    }
                    println!("{profile:?} {hz} Hz reduced={reduce} settling steps={steps}");
                }
            }
        }
    }
    #[test]
    fn long_hold_releases_right_away_and_reduced_motion_skips_wait() {
        let mut lens = Lens::for_control(15., LensProfile::Slider);
        lens.target(20., true);
        lens.advance(1., false);
        lens.target(20., false);
        assert!(lens.advance(0.1, false).lift < 0.7);
        lens.target(40., true);
        lens.advance(0.05, false);
        lens.target(10., false);
        assert_eq!(lens.advance(0., true), Lens::at(10.).pose(false));
        assert!(!lens.active());
    }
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
