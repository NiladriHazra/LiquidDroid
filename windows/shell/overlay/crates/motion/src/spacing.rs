// SPDX-License-Identifier: MIT OR Apache-2.0
//! Time a bar group's visibility against the pane's actual Rune tracks.
//! Invoked only when a horizontal bar gains or loses a group.
use super::Animated;
use std::time::{Duration, Instant};

/// Composition animates a pivot and a width separately. One track can
/// continue its previous spring while the other reverses with momentum.
#[derive(Clone, Copy)]
pub struct Span {
    pub pivot: Animated,
    pub width: Animated,
    pub anchor: f32,
}

impl Span {
    /// Physical pixels and pixels per second for the left or right edge.
    fn edge(self, time: Instant, right: bool) -> (f32, f32) {
        let (x, vx) = self.pivot.at(time);
        let (w, vw) = self.width.at(time);
        let arm = if right {
            1. - self.anchor
        } else {
            -self.anchor
        };
        (x + arm * w, vx + arm * vw)
    }

    /// Use the side on which the two groups are separate. Fade out by the
    /// first approach and wait through the final approach before fading in.
    /// Even a positive starting gap can close briefly on an interrupted open.
    pub fn limit(
        self,
        now: Instant,
        left: f32,
        right: f32,
        scale: f32,
        arriving: bool,
    ) -> Option<Duration> {
        let end = [self.pivot, self.width]
            .into_iter()
            .filter(|track| !track.settled(now))
            .map(|track| track.start + Duration::from_secs_f32(track.spring.settle(0.0005)))
            .max()?;
        let free = |right| {
            if arriving {
                let arm = if right {
                    1. - self.anchor
                } else {
                    -self.anchor
                };
                self.pivot.target() + arm * self.width.target()
            } else {
                self.edge(now, right).0
            }
        };
        let on_left = free(true) <= left;
        let gap = |t| {
            let (x, v) = self.edge(t, on_left);
            if on_left {
                (left - x, -v)
            } else {
                (x - right, v)
            }
        };
        let space = if on_left {
            left - free(true)
        } else {
            free(false) - right
        };
        let clearance = (0.5 * space).clamp(0., 4. * scale);
        // Same horizon as Animated::at. Round toward the safe side by
        // at most one step. Treat an inward-to-outward velocity reversal
        // separately so a short dip between samples cannot be missed.
        const STEP: Duration = Duration::from_millis(2);
        let mut at = now;
        let mut before = gap(at);
        let mut last = None;
        while at <= end {
            let next = at + STEP;
            let after = gap(next);
            let mut near = before.0.min(after.0) < clearance;
            if !near && before.1 < 0. && after.1 > 0. {
                let (mut lo, mut hi) = (at, next);
                for _ in 0..10 {
                    let mid = lo + (hi - lo) / 2;
                    if gap(mid).1 < 0. {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                near = gap(hi).0 < clearance;
            }
            if near {
                if !arriving {
                    return Some(at - now);
                }
                last = Some(next - now);
            }
            at = next;
            before = after;
        }
        last
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{Motion, Speed, Style};

    // A trace of the panel's real pivot and width, not just two rectangles.
    fn motions() -> impl Iterator<Item = Motion> {
        [Speed::Normal, Speed::Snappy, Speed::Relaxed]
            .into_iter()
            .flat_map(|speed| {
                [Style::Springy, Style::Calm]
                    .into_iter()
                    .map(move |style| Motion {
                        speed,
                        style,
                        reduced: false,
                    })
            })
    }

    fn opening(
        motion: Motion,
        scale: f32,
        anchor: f32,
        right: bool,
        overlap: f32,
    ) -> (Span, Instant) {
        let start = Instant::now();
        // Fixed outer edge, 8 DIP gap to the group at [0, 100].
        let outer = if right { 188. } else { -88. };
        let position = |w| (outer + (anchor - if right { 1. } else { 0. }) * w) * scale;
        let mut pane = Span {
            pivot: Animated::new(position(80.)),
            width: Animated::new(80. * scale),
            anchor,
        };
        let w = 88. + overlap;
        pane.pivot.go(start, position(w), motion.panel());
        pane.width.go(start, w * scale, motion.panel());
        (pane, start)
    }

    #[test]
    fn liquid_appearing_and_leaving_islands_keep_a_gap() {
        for motion in motions() {
            for overlap in [40., 34.4, 36.67, 310.] {
                let (pane, now) = opening(motion, 1., 0.5, true, overlap);
                let fade = pane.limit(now, 0., 100., 1., false).unwrap();
                assert!(fade < motion.popover());
                assert!(pane.edge(now + fade, false).0 >= 104.);
            }
        }
    }

    #[test]
    fn liquid_returning_apps_wait_for_a_moving_neighbor_even_at_fixed_width() {
        // The 984 x 501 bar at 125%. The 182 px pill shifts right and
        // displaces Apps. Interrupt while its right edge is still clear.
        let motion = Motion::default();
        let start = Instant::now();
        let mut pane = Span {
            pivot: Animated::new(539.),
            width: Animated::new(182.),
            anchor: 0.5,
        };
        pane.pivot.go(start, 591., motion.panel());
        let now = start + Duration::from_millis(40);
        pane.pivot.go(now, 539., motion.retreat());
        let (end, speed) = pane.edge(now, true);
        assert!(end < 640. && speed > 0.);
        let wait = pane.limit(now, 640., 968., 1.25, true).unwrap();
        assert!(wait > Duration::ZERO);
        assert!(pane.edge(now + wait, true).0 <= 635.);
        assert!(pane.limit(now, 1200., 1310., 1.25, true).is_none());
        assert!(
            pane.limit(now + Duration::from_secs(1), 640., 968., 1.25, true)
                .is_none()
        );
    }

    #[test]
    fn liquid_reversals_wait_for_the_last_crossing_on_both_edges() {
        let mut cases = [0; 2];
        for motion in motions() {
            for scale in [1., 1.25, 1.5] {
                for right in [false, true] {
                    for anchor in [0., 0.5, 1.] {
                        for ms in [0, 5, 12, 22, 37, 58, 95, 220, 900] {
                            let (mut pane, start) = opening(motion, scale, anchor, right, 40.);
                            let now = start + Duration::from_millis(ms);
                            let initial = pane.pivot.at(start).0;
                            pane.pivot.go(now, initial, motion.retreat());
                            pane.width.go(now, 80. * scale, motion.retreat());
                            let gap = |delay| {
                                let x = pane.edge(now + delay, !right).0 / scale;
                                if right { x - 100. } else { -x }
                            };
                            let delay = pane
                                .limit(now, 0., 100. * scale, scale, true)
                                .unwrap_or_default();
                            if ms == 0 {
                                assert_eq!(delay, Duration::ZERO);
                            }
                            if !delay.is_zero() {
                                cases[(gap(Duration::ZERO) > 0.) as usize] += 1;
                            }
                            // An independent 4 kHz trace checks the entire eligible interval.
                            for i in 0..=3200 {
                                let t = Duration::from_micros(i * 250);
                                if t >= delay {
                                    assert!(
                                        gap(t) >= 3.999,
                                        "{motion:?} {scale} {ms} {delay:?} {t:?}"
                                    );
                                }
                            }
                            assert!(delay < Duration::from_millis(600));
                        }
                    }
                }
            }
        }
        assert!(cases.into_iter().all(|n| n > 0), "{cases:?}");
        eprintln!("delayed reversals by initial gap (covered, positive): {cases:?}");
    }
}
