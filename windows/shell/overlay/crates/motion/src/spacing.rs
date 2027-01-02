// SPDX-License-Identifier: MIT OR Apache-2.0
//! LiquidDroid additions to Smooth, 2027-01-02.
//! Time an island's fade against a neighboring island's own spring.
use super::Spring;
use std::time::Duration;

/// Signed distances in DIPs from the nearest moving edge of the bar.
/// Call only for the arrival or departure of a group, never per frame.
pub fn crossing(spring: Spring, from: f32, to: f32) -> Duration {
    // Stay inside the gap despite physical-pixel rounding. A clear endpoint
    // closer than four DIPs gives up half its smaller gap instead.
    let clearance = 0.5 * from.max(to).clamp(0., 8.);
    let mut lo = 0.;
    let mut hi = if spring.zeta < 1. {
        // Only the first approach is monotone for an underdamped spring.
        std::f32::consts::PI / (spring.omega * (1. - spring.zeta * spring.zeta).sqrt())
    } else {
        spring.settle(1e-6)
    };
    for _ in 0..14 {
        let mid = 0.5 * (lo + hi);
        if (spring.sample(from, 0., to, mid).0 >= clearance) == (to > from) {
            hi = mid;
        } else {
            lo = mid;
        }
    }
    Duration::from_secs_f32(if to > from { hi } else { lo })
}

#[test]
fn liquid_appearing_and_leaving_islands_keep_a_gap() {
    use super::{Motion, Speed, Style};
    for speed in [Speed::Normal, Speed::Snappy, Speed::Relaxed] {
        for style in [Style::Springy, Style::Calm] {
            let motion = Motion {
                speed,
                style,
                reduced: false,
            };
            // Memory at 984 x 501, Apps at 125% / 150%, then a long move.
            for overlap in [40., 34.4, 36.67, 310.] {
                for spring in [motion.panel().unwrap(), motion.retreat().unwrap()] {
                    let leave = crossing(spring, 8., -overlap).as_secs_f32();
                    let enter = crossing(spring, -overlap, 8.).as_secs_f32();
                    assert!(leave > 0. && leave < enter && enter < 0.6);
                    for i in 0..=600 {
                        let t = i as f32 / 480.;
                        if t <= leave {
                            assert!(spring.sample(8., 0., -overlap, t).0 > 3.9);
                        }
                        if t >= enter {
                            assert!(spring.sample(-overlap, 0., 8., t).0 > 3.9);
                        }
                    }
                }
            }
        }
    }
}
