// SPDX-License-Identifier: GPL-3.0-only
//! Keep the moving island's path clear while preserving Smooth's groups,
//! final layout and spring. Time only a group's first or last appearance.
use crate::surface::{Surface, px};
use smooth_core::{Rect, config::Island};
use smooth_motion::{Motion, spacing::crossing};
use std::time::{Duration, Instant};

#[derive(Default)]
pub(crate) struct Fades {
    arrive: Vec<(Island, Duration)>,
    leave: Vec<(Island, Duration)>,
}

impl Fades {
    pub fn bar(
        bar: &[(Island, Surface)],
        places: &[(Island, Rect)],
        scale: f32,
        opening: bool,
        motion: Motion,
    ) -> Self {
        let mut result = Self::default();
        if bar.is_empty()
            || motion.reduced
            || bar.len() == places.len()
                && bar
                    .iter()
                    .zip(places)
                    .all(|(old, new)| old.0 == new.0 && old.1.glass.visible())
        {
            return result;
        }
        let now = Instant::now();
        let before: Vec<_> = bar
            .iter()
            .filter(|(_, s)| s.glass.visible())
            .map(|(i, s)| (*i, s.glass.shape(now).rect.scale(1. / scale)))
            .collect();
        let after: Vec<_> = places
            .iter()
            .map(|(i, r)| (*i, px(*r, scale).scale(1. / scale)))
            .collect();
        let find = |row: &[(Island, Rect)], i| row.iter().find(|p| p.0 == i).map(|p| p.1);
        for (here, there, arriving) in [(&after, &before, true), (&before, &after, false)] {
            for &(id, at) in here {
                if find(there, id).is_some() {
                    continue;
                }
                let mut wait = Duration::ZERO;
                let mut fade = motion.popover();
                for &(neighbor, a) in &before {
                    let Some(b) = find(&after, neighbor) else {
                        continue;
                    };
                    let free = if arriving { b } else { a };
                    // Use the side at the nonintersecting end even if the
                    // other end covers this entire group.
                    let gap = |r: Rect| {
                        if free.x >= at.right() {
                            r.x - at.right()
                        } else {
                            at.x - r.right()
                        }
                    };
                    let (from, to) = (gap(a), gap(b));
                    let spring = if !opening && b.w <= a.w + 0.01 && b.h <= a.h + 0.01 {
                        motion.retreat()
                    } else {
                        motion.panel()
                    };
                    let Some(spring) = spring else { continue };
                    if arriving && from <= 0. && to > 0. {
                        wait = wait.max(crossing(spring, from, to));
                    } else if !arriving && to <= 0. {
                        fade = if from <= 0. {
                            Duration::ZERO
                        } else {
                            fade.min(crossing(spring, from, to))
                        };
                    }
                }
                if arriving {
                    result.arrive.push((id, wait));
                } else {
                    result.leave.push((id, fade));
                }
            }
        }
        result
    }

    pub fn after(&self, island: Island) -> Duration {
        self.arrive
            .iter()
            .find(|p| p.0 == island)
            .map_or(Duration::ZERO, |p| p.1)
    }

    pub fn out(&self, island: Island, motion: Motion) -> Duration {
        self.leave
            .iter()
            .find(|p| p.0 == island)
            .map_or(motion.popover(), |p| p.1)
    }
}
