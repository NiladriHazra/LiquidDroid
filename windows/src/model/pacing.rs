//! Pick a deadline without raising the system timer resolution. Tests use a
//! simulated clock and the Win32 host supplies monotonic elapsed time.
use std::time::Duration;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Deadline {
    Animation,
    Status,
}
#[derive(Default)]
pub struct Pace {
    frame: Option<Duration>,
    status: Option<Duration>,
    interval: Duration,
}
impl Pace {
    pub fn update(&mut self, now: Duration, hz: u32, animated: bool, idle: Option<Duration>) {
        let period = Duration::from_secs_f64(
            1. / if (24..=500).contains(&hz) {
                hz as f64
            } else {
                60.
            },
        );
        if !animated {
            self.frame = None;
        } else if self.interval != period || self.frame.is_none() {
            self.frame = Some(now + period);
        }
        self.interval = period;
        self.status = idle.map(|d| self.status.map_or(now + d, |old| old.min(now + d)));
    }
    pub fn due(&mut self, now: Duration) -> Option<Deadline> {
        if self.status.is_some_and(|at| at <= now) {
            self.status = None;
            return Some(Deadline::Status);
        }
        if let Some(next) = self.frame
            && next <= now
        {
            // Drop missed frames instead of painting a burst to catch up.
            let following = next + self.interval;
            self.frame = Some(if following > now {
                following
            } else {
                now + self.interval
            });
            return Some(Deadline::Animation);
        }
        None
    }
    pub fn remaining(&self, now: Duration) -> Option<Duration> {
        self.frame
            .into_iter()
            .chain(self.status)
            .min()
            .map(|t| t.saturating_sub(now))
    }
}
