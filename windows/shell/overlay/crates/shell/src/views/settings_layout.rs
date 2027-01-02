//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! Settings occupies the usable work area after the shell bar and its
//! largest notification have been reserved. Dimensions are in DIPs.
pub const WIDTH: f32 = 880.;
pub const HEIGHT: f32 = 620.;
pub const INSET: f32 = 16.;
pub const TITLE: f32 = 42.;
pub const GAP: f32 = 8.;
pub const SECTION: f32 = 28.;
pub const DETAIL: f32 = 62.;
pub const SINGLE: f32 = 50.;
pub const PAD: f32 = 3.;

/// Give a near-fitting row the extra room it needs on first open.
/// Only the sample picture flexes. Keep text, targets, scroll range
/// calculation and the position of Glass independent of the selected finish.
pub fn theme_height(panel: f32) -> f32 {
    let mut available = panel - (2. * INSET + TITLE + GAP);
    // Glass, tint, accent, typeface, motion heading with its first choice,
    // speed, visualizer. Hiding Tint leaves the first three stops intact.
    for stride in [
        DETAIL,
        DETAIL,
        DETAIL,
        DETAIL,
        GAP + SECTION + SINGLE,
        SINGLE,
        DETAIL,
    ] {
        available -= stride;
        if (88. - PAD..=112.).contains(&available) {
            return available.max(88.);
        }
    }
    104.
}

pub fn bounds(
    (width, height): (f32, f32),
    bar_at_bottom: bool,
    margin: f32,
    bar_height: f32,
    gap: f32,
) -> (f32, f32, f32, f32) {
    let reserved = margin + bar_height + gap;
    let (top, bottom) = if bar_at_bottom {
        (margin, height - reserved)
    } else {
        (reserved, height - margin)
    };
    let w = WIDTH.min((width - 24.).max(1.));
    let h = HEIGHT.min((bottom - top).max(1.));
    let x = ((width - w) * 0.5).round();
    // Retain the optical centre on a large display. Clamp both edges
    // on shorter displays, including a fractional-DIP work area.
    let y = ((height - h) * 0.5 - 12.)
        .round()
        .clamp(top, (bottom - h).max(top));
    (x, y, w, h)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn settings_clear_either_edge_at_fractional_dpi() {
        for (px, py) in [(984., 501.), (1366., 768.), (1440., 900.), (2560., 1440.)] {
            for scale in [1., 1.25, 1.5, 1.75, 2.] {
                let area = (px / scale, py / scale);
                for lower in [true, false] {
                    let (x, y, w, h) = bounds(area, lower, 8., 62., 8.);
                    assert!(w > 0. && h > 0.);
                    assert!(x >= 11.5 && x + w <= area.0 - 11.5);
                    let (top, bottom) = (y, area.1 - y - h);
                    assert!(top >= 7.99 && bottom >= 7.99);
                    assert!((if lower { bottom } else { top }) >= 77.99);
                }
            }
        }
    }

    #[test]
    fn appearance_starts_on_complete_rows() {
        for (height, scale, rows) in [
            (501., 1., 4. * DETAIL),
            (501., 1.25, 2. * DETAIL),
            (501., 1.5, DETAIL),
            (900., 1., 5. * DETAIL + GAP + SECTION + 2. * SINGLE),
            (900., 1.5, 4. * DETAIL + GAP + SECTION + SINGLE),
        ] {
            let panel = bounds((960., height / scale), true, 8., 62., 8.).3;
            let visible = panel - 2. * INSET - TITLE - GAP;
            let end = theme_height(panel) + rows;
            assert!(end - PAD <= visible + 0.01 && end + PAD >= visible - 0.01);
        }
        for step in 0..=4000 {
            let stride = theme_height(step as f32 * 0.25);
            assert!((88.0..=112.0).contains(&stride));
            assert!(stride - 8. >= 80.);
        }
    }

    #[test]
    fn large_desktops_preserve_preferred_size_and_centre() {
        for lower in [true, false] {
            assert_eq!(
                bounds((1440., 900.), lower, 8., 62., 8.),
                (280., 128., WIDTH, HEIGHT)
            );
        }
    }
}
