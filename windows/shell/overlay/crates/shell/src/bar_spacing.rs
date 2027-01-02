// SPDX-License-Identifier: GPL-3.0-only
//! Visibility and input share one delay. Inspect the actual tracks after
//! the other surfaces have been painted and retargeted, in physical pixels.
use crate::surface::Surface;
use smooth_core::{Rect, config::Island};
use smooth_motion::Motion;
use std::time::{Duration, Instant};

pub(crate) fn timing(
    bar: &[(Island, Surface)],
    id: Island,
    at: Rect,
    scale: f32,
    arriving: bool,
    motion: Motion,
) -> Duration {
    let mut time = if arriving {
        Duration::ZERO
    } else {
        motion.popover()
    };
    if motion.reduced {
        return time;
    }
    let now = Instant::now();
    for (neighbor, s) in bar {
        if *neighbor == id || !s.glass.visible() {
            continue;
        }
        if let Some(t) = s
            .glass
            .horizontal()
            .limit(now, at.x, at.right(), scale, arriving)
        {
            time = if arriving { time.max(t) } else { time.min(t) };
        }
    }
    time
}
