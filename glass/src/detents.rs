/// Exponential-deceleration projection horizon in seconds (~0.996/ms decay).
const PROJECTION_SECONDS: f64 = 0.25;

/// Projects a bottom-sheet gesture release onto the nearest detent index.
///
/// `heights` must be ascending (e.g. closed `0.0` to expanded). `dy` (points)
/// and `velocity_y` (points/second) are positive downward.
pub fn destination(
    current: usize,
    heights: &[f32],
    dy: f32,
    velocity_y: f32,
    cancelled: bool,
) -> usize {
    if heights.is_empty() {
        return 0;
    }
    let cur = current.min(heights.len() - 1);
    if cancelled || heights.len() == 1 {
        return cur;
    }

    let base = heights[cur];
    let (min_h, max_h) = (heights[0], heights[heights.len() - 1]);
    if !base.is_finite() || !min_h.is_finite() || !max_h.is_finite() || min_h > max_h {
        return cur;
    }

    let dy = if dy.is_finite() { dy as f64 } else { 0.0 };
    let vy = if velocity_y.is_finite() {
        velocity_y as f64
    } else {
        0.0
    };
    let (lo, hi) = (min_h as f64, max_h as f64);

    // Clamp release height to detent bounds so overstretch does not mask reversal flicks.
    let released = (base as f64 - dy).clamp(lo, hi);
    let projected = (released - vy * PROJECTION_SECONDS).clamp(lo, hi);

    let mut best = cur;
    let mut best_dist = (base as f64 - projected).abs();
    for (i, &h) in heights.iter().enumerate() {
        if !h.is_finite() {
            continue;
        }
        let dist = (h as f64 - projected).abs();
        let better = dist < best_dist
            || (dist == best_dist
                && ((vy > 0.0 && i < best)
                    || (vy < 0.0 && i > best)
                    || (vy == 0.0 && i.abs_diff(cur) < best.abs_diff(cur))));
        if better {
            best = i;
            best_dist = dist;
        }
    }
    best
}

#[cfg(test)]
mod tests {
    use super::*;

    const DETENTS: [f32; 3] = [0.0, 320.0, 720.0];

    #[test]
    fn slow_pulls_follow_nearest_midpoint() {
        // Stay when dragged less than halfway down or up.
        assert_eq!(destination(1, &DETENTS, 120.0, 20.0, false), 1);
        assert_eq!(destination(1, &DETENTS, -150.0, -20.0, false), 1);
        // Transition once past the midpoint.
        assert_eq!(destination(1, &DETENTS, 180.0, 20.0, false), 0);
        assert_eq!(destination(1, &DETENTS, -220.0, -20.0, false), 2);
        // Exact midpoint with zero velocity stays on current detent.
        assert_eq!(destination(1, &DETENTS, 160.0, 0.0, false), 1);
        // Exact midpoint with subtle velocity breaks in travel direction.
        assert_eq!(destination(1, &DETENTS, 150.0, 40.0, false), 0);
    }

    #[test]
    fn flicks_project_across_and_reverse_cleanly() {
        // Short drag with decisive downward/upward flick crosses a detent.
        assert_eq!(destination(1, &DETENTS, 20.0, 800.0, false), 0);
        assert_eq!(destination(1, &DETENTS, -20.0, -900.0, false), 2);
        // Medium flick from expanded lands on middle; fast flick skips to closed.
        assert_eq!(destination(2, &DETENTS, 30.0, 1000.0, false), 1);
        assert_eq!(destination(2, &DETENTS, 40.0, 2400.0, false), 0);
        // Reversal flick after dragging past midpoint recovers current detent.
        assert_eq!(destination(1, &DETENTS, 220.0, -700.0, false), 1);
        // Reversal flick after overstretching above expanded still steps down.
        assert_eq!(destination(2, &DETENTS, -250.0, 1200.0, false), 1);
        // Extreme flicks clamp to valid endpoint indices.
        assert_eq!(destination(0, &DETENTS, -10.0, -10000.0, false), 2);
        assert_eq!(destination(2, &DETENTS, 10.0, 10000.0, false), 0);
    }

    #[test]
    fn cancellation_and_edge_cases() {
        // Cancelled gestures always snap back to starting detent (clamped).
        assert_eq!(destination(1, &DETENTS, 300.0, 2000.0, true), 1);
        assert_eq!(destination(2, &DETENTS, 700.0, 4000.0, true), 2);
        assert_eq!(destination(9, &DETENTS, 100.0, 500.0, true), 2);
        // Empty, single-detent, and non-finite inputs never panic.
        assert_eq!(destination(0, &[], 50.0, 500.0, false), 0);
        assert_eq!(destination(3, &[0.0], 50.0, 500.0, false), 0);
        assert_eq!(destination(1, &DETENTS, f32::NAN, f32::INFINITY, false), 1);
    }
}
