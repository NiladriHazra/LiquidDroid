//! A failed Explorer handshake changes what can be shown, never what gets saved.
#[cfg(any(windows, test))]
use std::time::{Duration, Instant};

pub(super) const UNAVAILABLE: &str = "Menu bar unavailable. Quick tools active.";

#[cfg(any(windows, test))]
impl super::Model {
    pub fn arrange<E>(
        &mut self,
        force: bool,
        now: Instant,
        layout: impl FnMut(bool) -> Result<(f32, f32), E>,
    ) -> Result<(), E> {
        // An explicit retry restarts the deadlines, but remains a recovery
        // until Explorer confirms the new placement.
        let waiting = self.reservation.pending();
        if force {
            self.reservation = Reservation::default();
        }
        (self.w, self.h) =
            self.reservation
                .place(self.prefs.mode == super::Experience::Desktop, now, layout)?;
        if (!waiting || force) && self.reservation.pending() {
            self.notify(UNAVAILABLE);
        } else if waiting && self.desktop() {
            self.notify("Glass desktop restored");
        }
        Ok(())
    }
}

#[derive(Default)]
pub struct Reservation {
    failures: usize,
    #[cfg(any(windows, test))]
    retry: Option<Instant>,
}

impl Reservation {
    pub fn pending(&self) -> bool {
        self.failures != 0
    }

    #[cfg(any(windows, test))]
    pub fn wait(&self, now: Instant) -> Option<Duration> {
        self.retry.map(|t| t.saturating_duration_since(now))
    }

    // Work-area notifications from our own ABM_REMOVE must not restart backoff.
    // After the last attempt sleep until a new Explorer, display or user request.
    #[cfg(any(windows, test))]
    pub fn place<T, E>(
        &mut self,
        desktop: bool,
        now: Instant,
        mut layout: impl FnMut(bool) -> Result<T, E>,
    ) -> Result<T, E> {
        const DELAYS_MS: [u64; 5] = [250, 500, 1000, 2000, 4000];
        if !desktop {
            *self = Self::default();
        } else if !self.pending() || self.wait(now) == Some(Duration::ZERO) {
            if let Ok(size) = layout(true) {
                *self = Self::default();
                return Ok(size);
            }
            self.retry = DELAYS_MS
                .get(self.failures)
                .map(|ms| now + Duration::from_millis(*ms));
            self.failures += 1;
        }
        layout(false)
    }
}
