//! Compact glass in display space. Adapted from LiquidDroid controls.rs
//! (Apache-2.0). Windows label protection and tests, 2027-01-02.
use smooth_shapes::color::{Color, rgb};

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Control {
    Button,
    Tinted {
        ink: [u8; 3],
        limit: [u8; 3],
        white_text: bool,
    },
    Segments,
}

fn bgr(c: Color) -> [u8; 3] {
    [c.b, c.g, c.r].map(|v| (v * 255. + 0.5) as u8)
}

fn color([b, g, r]: [u8; 3]) -> Color {
    rgb(u32::from_le_bytes([b, g, r, 0]))
}

impl Control {
    /// Each channel increases monotonically with the incident sample.
    /// Select a safe extreme once per control, then clamp only the pixels
    /// that cross it. The edge reflection stays outside the text zone.
    pub fn tinted(c: Color, label: Color) -> Self {
        let ink = bgr(c);
        let white_text = label.luminance() > 0.5;
        let extreme = if white_text { 255 } else { 0 };
        let other = if white_text {
            Color::BLACK
        } else {
            Color::WHITE
        };
        let free = Self::Tinted {
            ink,
            limit: [extreme; 3],
            white_text,
        };
        let peak = compact([extreme as f32; 3], free, false, 0.38, 0.);
        let peak = color(peak.map(|c| (c + 0.5) as u8));
        let mut limit = bgr(peak);
        for step in 1..=100 {
            if color(limit).contrast(label) >= 4.52 {
                break;
            }
            limit = bgr(peak.mix(other, step as f32 * 0.01));
        }
        Self::Tinted {
            ink,
            limit,
            white_text,
        }
    }

    pub fn segment_wash(dark: bool) -> Color {
        if dark {
            Color::BLACK.alpha(0.42)
        } else {
            rgb(0x767680).alpha(31. / 255.)
        }
    }
}

/// Display-space grade. Saturation and exposure operate on the incident
/// sample before the highlight. Keep the bright edge out of text contrast
/// protection so it doesn't turn grey when a white window is behind it.
#[inline]
pub(super) fn compact(bg: [f32; 3], style: Control, dark: bool, clear: f32, spec: f32) -> [f32; 3] {
    let y = bg[0] * 0.0722 + bg[1] * 0.7152 + bg[2] * 0.2126;
    let (base, reflection) = if let Control::Tinted {
        ink,
        limit,
        white_text,
    } = style
    {
        let coverage = 0.86 + 0.14 * 0.36 * (y / 255.);
        (
            std::array::from_fn(|i| {
                let c = bg[i] * 0.0896 + ink[i] as f32 * coverage;
                if white_text {
                    c.min(limit[i] as f32)
                } else {
                    c.max(limit[i] as f32)
                }
            }),
            spec * 0.52,
        )
    } else {
        let reduce = y * (0.40 / 255.);
        let gain = 1. - reduce;
        let (slope, sat, black) = if dark {
            (gain, gain * (1.3 + 0.39 * reduce), 0.125)
        } else {
            (0.504, 0.96, 0.125 + 0.395 * (1. - clear))
        };
        let mix = |x: f32, z: f32| x + (z - x) * clear;
        let value = black * 255. + y * mix(slope, 0.955);
        let sat = mix(sat, 1.06);
        let neutral = if dark {
            // Small desktop labels stay white as the incident field goes
            // from black to daylight. Roll off the shoulder continuously.
            let shoulder = (value - 65.).max(0.);
            value - shoulder * (shoulder / (shoulder + 27.))
        } else {
            // A black wallpaper can otherwise leak through a light button.
            value.max(134.)
        };
        let sat = if dark {
            // Saturated magenta can have a low display-space Y yet high
            // linear luminance. Compress chroma without shifting its hue.
            let peak = bg[0].max(bg[1]).max(bg[2]);
            (sat * neutral / value).min((168. - neutral) / (peak - y).max(1.))
        } else {
            sat
        };
        let base = bg.map(|c| neutral + sat * (c - y));
        (base, spec)
    };
    let slope = 1. + reflection * (-0.088 + 0.355 * clear);
    let lift = reflection * (0.147 + 0.053 * clear) * 255.;
    base.map(|c| c * slope + lift)
}

#[test]
fn liquid_control_tint_and_dark_rolloff_are_monotone() {
    let mut last = 0.;
    for i in 0..=255 {
        let gray = [i as f32; 3];
        let value = compact(gray, Control::Button, true, 0.38, 0.)[0];
        assert!(value >= last && value < 92.);
        last = value;
        let blue = compact(
            gray,
            Control::tinted(rgb(0x086ae8), Color::WHITE),
            false,
            0.38,
            0.,
        );
        assert!(blue[0] > blue[1] && blue[1] > blue[2]);
        let lit = compact(
            gray,
            Control::tinted(rgb(0x086ae8), Color::WHITE),
            false,
            0.38,
            1.,
        );
        for c in 0..3 {
            assert!(lit[c] > blue[c]);
        }
    }
}

#[test]
fn liquid_button_labels_keep_contrast_over_saturated_inputs() {
    use smooth_shapes::color::Palette;
    let over = |base: Color, top: Color| base.mix(top, top.a).alpha(1.);
    for dark in [false, true] {
        let p = Palette::new(dark, rgb(0x146de6), 0.30);
        let mut min = f32::MAX;
        let mut check = |face: Color, label: Color| {
            let ratio = face.contrast(over(face, label));
            min = min.min(ratio);
            assert!(ratio >= 4.5, "{face:?} {label:?} {ratio}");
        };
        for b in (0..=255).step_by(15) {
            for g in (0..=255).step_by(15) {
                for r in (0..=255).step_by(15) {
                    let face = |kind, clear| {
                        let bg = [b as f32, g as f32, r as f32];
                        color(compact(bg, kind, dark, clear, 0.).map(|v| (v + 0.5) as u8))
                    };
                    check(face(Control::Button, 0.38), p.text);
                    let track = over(face(Control::Segments, 0.), Control::segment_wash(dark));
                    check(track, p.dim);
                    check(over(track, p.raised), p.text);
                }
            }
        }
        for h in (0..360).step_by(5) {
            for l in [0.16, 0.32, 0.48, 0.64, 0.80] {
                let accent = Color::from_hsl(h as f32, 0.95, l);
                let p = Palette::new(dark, accent, 0.30);
                let style = Control::tinted(p.accent, p.on_accent);
                for b in [0., 128., 255.] {
                    for g in [0., 128., 255.] {
                        for r in [0., 128., 255.] {
                            let v = compact([b, g, r], style, dark, 0.38, 0.);
                            check(color(v.map(|v| (v + 0.5) as u8)), p.on_accent);
                        }
                    }
                }
            }
        }
        eprintln!("button and selector faces dark={dark} minimum={min:.4}");
    }
}
