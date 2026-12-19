//! Adjust optical cost against a display's frame budget. The input is CPU
//! update and encode time from Rune, not a claim about GPU presentation.
use crate::Quality;
use rune::{FrameEncoded, FrameOutcome};

const SAMPLES: u32 = (1 << 24) - 1;
const COOLDOWN_MS: f64 = 2_000.;
const RECOVERY_MS: f64 = 3_000.;

/// One controller per rendering surface. Reading it or observing a frame
/// never requests a new frame or allocates. Explicit quality choices can
/// ignore the recommendation.
pub struct AdaptiveQuality {
    level: Quality,
    warmup: u8,
    high: u32,
    comfortable: u32,
    healthy_ms: f64,
    cooldown_ms: f64,
    refresh: f64,
}

impl Default for AdaptiveQuality {
    fn default() -> Self {
        Self {
            level: Quality::Balanced,
            warmup: 6,
            high: 0,
            comfortable: 0,
            healthy_ms: 0.,
            cooldown_ms: 0.,
            refresh: 0.,
        }
    }
}

impl AdaptiveQuality {
    pub fn quality(&self) -> Quality {
        self.level
    }

    /// Call from `App::on_frame_encoded`. Idle time and covered windows are
    /// deliberately excluded, as are frames with missing measurements.
    pub fn observe(&mut self, frame: &FrameEncoded) -> Quality {
        if matches!(frame.outcome(), FrameOutcome::Drawn)
            && let (Some(refresh), Some(update), Some(encode)) =
                (frame.refresh_hz(), frame.update_ms(), frame.encode_ms())
            && update >= 0.
            && encode >= 0.
        {
            self.sample(refresh, update + encode);
        }
        self.level
    }

    fn sample(&mut self, refresh: f64, work_ms: f64) {
        if !(20.0..=500.0).contains(&refresh) || !work_ms.is_finite() || work_ms < 0. {
            return;
        }
        if (refresh - self.refresh).abs() > 1. {
            // Demand fresh headroom at the new rate. Keep missed budgets so a
            // variable-refresh display cannot hide sustained overload.
            self.refresh = refresh;
            self.comfortable = 0;
            self.healthy_ms = 0.;
        }
        if self.warmup > 0 {
            self.warmup -= 1;
            return;
        }
        // Sliding masks catch bursts straddling a window boundary. Count only
        // observed display intervals, so idle time never buys a quality upgrade.
        let budget = 1000. / refresh;
        self.high = ((self.high << 1) | u32::from(work_ms > budget * 0.9)) & SAMPLES;
        self.comfortable = ((self.comfortable << 1) | u32::from(work_ms < budget * 0.55)) & SAMPLES;
        if self.high.count_ones() >= 6 {
            self.level = match self.level {
                Quality::Full => Quality::Balanced,
                _ => Quality::Frosted,
            };
            self.high = 0;
            self.comfortable = 0;
            self.cooldown_ms = COOLDOWN_MS;
            self.healthy_ms = 0.;
        } else if self.cooldown_ms > 0. {
            self.cooldown_ms = (self.cooldown_ms - budget).max(0.);
        } else if self.level != Quality::Full
            && self.high.count_ones() <= 1
            && self.comfortable.count_ones() >= 21
        {
            self.healthy_ms += budget;
            if self.healthy_ms >= RECOVERY_MS {
                self.level = match self.level {
                    Quality::Frosted => Quality::Balanced,
                    _ => Quality::Full,
                };
                self.healthy_ms = 0.;
                self.comfortable = 0;
            }
        } else {
            self.healthy_ms = 0.;
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    fn feed(q: &mut AdaptiveQuality, hz: f64, ms: f64, frames: usize) {
        for _ in 0..frames {
            q.sample(hz, ms);
        }
    }

    #[test]
    fn warmup_and_outliers_do_not_strip_optics() {
        let mut q = AdaptiveQuality::default();
        feed(&mut q, 60., 300., 6);
        for _ in 0..12 {
            q.sample(60., 200.);
            feed(&mut q, 60., 10., 23);
        }
        assert_eq!(q.quality(), Quality::Balanced);
        assert_eq!(q.high.count_ones(), 1);
        for (hz, cost) in [(0., 50.), (60., f64::NAN), (60., -1.), (f64::INFINITY, 0.)] {
            feed(&mut q, hz, cost, 400);
        }
        assert_eq!(q.high.count_ones(), 1);
        assert_eq!(q.quality(), Quality::Balanced);
    }

    #[test]
    fn recovers_gradually_without_oscillating() {
        for hz in [60, 90, 120, 240] {
            let mut q = AdaptiveQuality::default();
            feed(&mut q, hz as f64, 20., 12);
            assert_eq!(q.quality(), Quality::Frosted);
            feed(&mut q, hz as f64, 1., hz * 5 - 1);
            assert_eq!(q.quality(), Quality::Frosted);
            feed(&mut q, hz as f64, 1., 4);
            assert_eq!(q.quality(), Quality::Balanced);
            feed(&mut q, hz as f64, 1., hz * 3 + 22);
            assert_eq!(q.quality(), Quality::Full);
            feed(&mut q, hz as f64, 20., 6);
            assert_eq!(q.quality(), Quality::Balanced);
        }
    }
    #[test]
    fn overload_survives_window_edges_and_refresh_changes() {
        let mut q = AdaptiveQuality::default();
        feed(&mut q, 60., 3., 6 + 19);
        feed(&mut q, 60., 17., 5);
        assert_eq!(q.quality(), Quality::Balanced);
        q.sample(120., 8.);
        assert_eq!(q.quality(), Quality::Frosted);
    }
    #[test]
    fn a_switch_to_high_refresh_requires_new_headroom() {
        let mut q = AdaptiveQuality::default();
        feed(&mut q, 60., 7., 6 + 20 + 178);
        feed(&mut q, 120., 3., 24);
        assert_eq!(q.quality(), Quality::Balanced);
        feed(&mut q, 119.88, 8., 6);
        assert_eq!(q.quality(), Quality::Frosted);
    }
}
