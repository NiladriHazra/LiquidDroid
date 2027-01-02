//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! Settings occupies the usable work area after the shell bar and its
//! largest notification have been reserved. Dimensions are in DIPs.
pub const WIDTH: f32 = 880.;
pub const HEIGHT: f32 = 620.;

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
    fn large_desktops_preserve_preferred_size_and_centre() {
        for lower in [true, false] {
            assert_eq!(
                bounds((1440., 900.), lower, 8., 62., 8.),
                (280., 128., WIDTH, HEIGHT)
            );
        }
    }
}
