//! Compact glass in display space. Adapted from LiquidDroid controls.rs
//! (Apache-2.0). Windows label protection and tests, 2027-01-02.
use smooth_shapes::color::{Color, rgb};

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Control {
    Button,
    Tile,
    Selected {
        ink: [u8; 3],
    },
    Track,
    Accent {
        ink: [u8; 3],
        white_text: bool,
    },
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

    /// Selected tiles and levels have their own chrome and size. Keep an
    /// accent cue, but retain the incident field over the entire face.
    pub fn accent(c: Color, label: Color) -> Self {
        let white_text = label.luminance() > 0.5;
        let other = if white_text {
            Color::BLACK
        } else {
            Color::WHITE
        };
        let mut ink = bgr(c);
        for step in 1..=100 {
            if color(ink).contrast(label) >= 4.7 {
                break;
            }
            ink = bgr(c.mix(other, step as f32 * 0.01));
        }
        Self::Accent { ink, white_text }
    }

    /// Wide tiles keep the theme text even while selected. Bring an
    /// extreme Windows accent into the same exposure range as the glass.
    pub fn selected(accent: Color, dark: bool) -> Self {
        let y = 0.2126 * accent.r + 0.7152 * accent.g + 0.0722 * accent.b;
        let tint = if dark && y > 0.35 {
            accent.mix(Color::BLACK, 1. - 0.35 / y)
        } else if !dark && y < 0.52 {
            accent.mix(Color::WHITE, (0.52 - y) / (1. - y))
        } else {
            accent
        };
        Self::Selected { ink: bgr(tint) }
    }

    pub fn segment_wash(dark: bool) -> Color {
        if dark {
            Color::BLACK.alpha(0.42)
        } else {
            rgb(0x767680).alpha(31. / 255.)
        }
    }
}

/// Transmit local light and fine detail. Limit the incident chroma
/// relative to the accent's own chroma, so the state stays recognisable
/// even against a complementary red or blue photograph.
#[inline]
fn wash(base: [f32; 3], ink: [u8; 3], amount: f32, white_symbol: bool) -> [f32; 3] {
    let scene = base.map(|c| c.clamp(0., 255.));
    let center = 0.0722 * scene[0] + 0.7152 * scene[1] + 0.2126 * scene[2];
    let span = |p: [f32; 3]| p[0].max(p[1]).max(p[2]) - p[0].min(p[1]).min(p[2]);
    let ink = ink.map(f32::from);
    let limit = 0.12 * span(ink) * amount;
    let incident = span(scene) * (1. - amount);
    let transmit = limit / (limit * limit + incident * incident).max(0.001).sqrt();
    // Make value changes visible through the accent without amplifying
    // chroma. White symbols have a bounded base from the dark shoulder.
    let level = if white_symbol {
        (center + (center - 82.) * 0.54).clamp(0., 96.)
    } else {
        center
    };
    std::array::from_fn(|i| {
        let light = level + transmit * (scene[i] - center);
        light + amount * (ink[i] - light)
    })
}

/// Display-space grade. Saturation and exposure operate on the incident
/// sample before the highlight. Keep the bright edge out of text contrast
/// protection so it doesn't turn grey when a white window is behind it.
#[inline]
pub(super) fn compact(bg: [f32; 3], style: Control, dark: bool, clear: f32, spec: f32) -> [f32; 3] {
    // Accent controls need a field dark enough for white symbols even
    // on light glass, and light enough for black symbols on dark glass.
    let dark = match style {
        Control::Accent { white_text, .. } => white_text,
        _ => dark,
    };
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
        let tile = matches!(style, Control::Tile | Control::Selected { .. });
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
            let shoulder = (value - if tile { 61. } else { 65. }).max(0.);
            value - shoulder * (shoulder / (shoulder + 27.))
        } else if tile {
            // Keep the secondary labels on a light card readable over
            // a black background, without flattening the darkest tones.
            151. + y * 0.37
        } else {
            // A black wallpaper can otherwise leak through a light button.
            value.max(134.)
        };
        let sat = if dark {
            // Saturated magenta can have a low display-space Y yet high
            // linear luminance. Compress chroma without shifting its hue.
            let peak = bg[0].max(bg[1]).max(bg[2]);
            let sat = sat * neutral / value;
            if tile {
                let low = bg[0].min(bg[1]).min(bg[2]);
                sat.min((139. - neutral) / (peak - y).max(1.))
                    .min(0.58 * neutral / (y - low).max(1.))
            } else {
                sat.min((168. - neutral) / (peak - y).max(1.))
            }
        } else {
            sat
        };
        let sat = if !dark && tile {
            let peak = bg[0].max(bg[1]).max(bg[2]);
            sat.min((255. - neutral) / (peak - y).max(1.))
        } else {
            sat
        };
        let base = bg.map(|c| neutral + sat * (c - y));
        match style {
            Control::Accent { ink, .. } => {
                let mut accent = wash(base, ink, 0.48, dark);
                // A blend of two bright complementary hues can be too
                // dim for black text. sRGB decoding is convex, so a
                // lower bound on display-space luma also protects the
                // linear-light contrast ratio after byte quantization.
                if !dark {
                    let luma = 0.0722 * accent[0] + 0.7152 * accent[1] + 0.2126 * accent[2];
                    if luma < 126. {
                        let lift = (126. - luma) / (255. - luma);
                        accent = accent.map(|v| v + lift * (255. - v));
                    }
                }
                (accent, spec * 0.85)
            }
            Control::Selected { ink } => (wash(base, ink, 0.24, false), spec * 0.76),
            Control::Track => {
                let track = base.map(|v| {
                    if dark {
                        0.65 * v
                    } else {
                        134. + 0.72 * (v - 134.)
                    }
                });
                (track, spec * 0.72)
            }
            _ => (base, spec),
        }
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
                    check(face(Control::Tile, 0.22), p.dim);
                    check(face(Control::Tile, 0.22), p.faint);
                    check(face(Control::Track, 0.38), p.text);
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
                let tile = Control::accent(p.accent, p.on_accent);
                for b in [0., 128., 255.] {
                    for g in [0., 128., 255.] {
                        for r in [0., 128., 255.] {
                            let v = compact([b, g, r], style, dark, 0.38, 0.);
                            check(color(v.map(|v| (v + 0.5) as u8)), p.on_accent);
                            let value = compact([b, g, r], tile, dark, 0.38, 0.);
                            check(color(value.map(|v| (v + 0.5) as u8)), p.on_accent);
                            let wide = compact(
                                [b, g, r],
                                Control::selected(p.accent, dark),
                                dark,
                                0.22,
                                0.,
                            );
                            let selected = color(wide.map(|v| (v + 0.5) as u8));
                            check(selected, p.dim);
                            check(selected, p.text);
                        }
                    }
                }
            }
        }
        eprintln!("button and selector faces dark={dark} minimum={min:.4}");
    }
}

#[test]
fn liquid_active_controls_keep_the_scene_and_indicate_selection() {
    let accent = Control::accent(rgb(0x146de6), Color::WHITE);
    let at = |input, kind| compact(input, kind, true, 0.38, 0.);
    let a = at([32., 20., 14.], accent);
    let b = at([130., 88., 55.], accent);
    assert!(b[0] - a[0] > 23. && b[1] - a[1] > 9.);
    assert!(a[0] > a[2] + 70. && b[0] > b[2] + 70.);
    let tile = at([130., 88., 55.], Control::Tile);
    let track = at([130., 88., 55.], Control::Track);
    assert!(tile[0] > track[0] + 20.);
}

#[test]
fn liquid_selection_survives_opposing_red_and_blue_light() {
    use smooth_shapes::color::Palette;
    let mut worst = 0_f32;
    for dark in [true, false] {
        for accent in [0x146de6, 0xff1313, 0x1559ff, 0x00d6ac, 0xfcda16] {
            let p = Palette::new(dark, rgb(accent), 0.48);
            for (kind, clear) in [
                (Control::accent(p.accent, p.on_accent), 0.38),
                (Control::selected(p.accent, dark), 0.22),
            ] {
                // Full byte range including the RGB cube corners. Match
                // the 4,096-sample reference for each accent and face.
                let channels = || (0..=255).step_by(17).map(|v| v as f32);
                for r in channels() {
                    for g in channels() {
                        for b in channels() {
                            let v = compact([b, g, r], kind, dark, clear, 0.);
                            let c = color(v.map(|c| (c + 0.5) as u8));
                            let delta = (c.hsl().0 - p.accent.hsl().0).abs();
                            let delta = delta.min(360. - delta);
                            worst = worst.max(delta);
                            assert!(
                                delta <= 11.,
                                "{c:?} over {r} {g} {b} accent {:?} drift {delta}",
                                p.accent
                            );
                        }
                    }
                }
            }
        }
    }
    eprintln!("maximum selected hue error {worst:.2} degrees");
}
