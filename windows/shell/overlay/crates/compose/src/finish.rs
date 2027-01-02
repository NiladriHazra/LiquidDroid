//! Display-space glass and contrast, independent of the Windows renderer.
//! LiquidDroid modifications to Smooth, 2027-01-02. GPL-3.0-only.
use smooth_shapes::color::{Color, Palette};

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Finish {
    // System compositor provides the blurred face in this mode.
    #[default]
    Live,
    Regular,
    Clear,
}

impl Finish {
    /// Diffusion in DIPs, before transmission. A system brush supplies its
    /// own diffusion. Live only needs a soft copy for the glass perimeter.
    pub fn diffusion(self) -> f32 {
        match self {
            Self::Clear => 1.45,
            Self::Regular => 12.25,
            Self::Live => 5.,
        }
    }

    /// Surface dye is independent of the edge rays. Map the whole Tint
    /// range without clipping its low end. Live needs more protection
    /// because the incoming compositor image can be pure white or black.
    /// The wallpaper modes already compress highlights in grade().
    pub fn tint(self, p: &Palette) -> (Color, Color) {
        let v = p.tint.0.a;
        let a = match (self, p.dark) {
            (Self::Live, true) => 0.737 + 0.24 * v,
            (Self::Live, false) => 0.120 + 0.87 * v,
            (Self::Regular, true) => v - 0.24,
            (Self::Regular, false) => 0.70 * v - 0.30,
            (Self::Clear, true) => 0.245 + 0.72 * v,
            (Self::Clear, false) => 0.25 + 0.53 * v,
        };
        (p.tint.0.alpha(a), p.tint.1.alpha((a + 0.058).min(0.97)))
    }

    /// BGRA, sRGB display space. Separate chroma from luminance before
    /// reducing highlights. One pass per wallpaper or theme, never per tick.
    pub fn grade(self, data: &mut [u8], dark: bool) {
        for px in data.chunks_exact_mut(4) {
            let [b, g, r] = [px[0], px[1], px[2]].map(|v| v as f32 * (1. / 255.));
            let y = 0.2126 * r + 0.7152 * g + 0.0722 * b;
            let (level, saturation) = match (self, dark) {
                (Self::Live, true) => (y, 1.68),
                (Self::Live, false) => (y, 1.49),
                (Self::Clear, false) => (0.125 + y * 0.955, 1.06),
                // Preserve local contrast in Clear, then soften the broad
                // highlight in Regular. Both curves have a positive slope
                // even on white. The specular lip is added after this pass.
                (Self::Clear, true) => {
                    let gain = 0.49 - 0.12 * y;
                    (0.083 + y * gain, 1.46 * gain)
                }
                (Self::Regular, true) => {
                    let gain = 0.305 / (0.53 + y);
                    (0.088 + y * gain, 1.45 * gain)
                }
                (Self::Regular, false) => (0.550 + y * 0.472, 0.928),
            };
            for (component, c) in px.iter_mut().zip([b, g, r]) {
                let value = (level + saturation * (c - y)) * 255.;
                *component = (value + 0.5) as u8;
            }
        }
    }
}

#[test]
fn liquid_grade_preserves_color_and_opaque_alpha() {
    for dark in [false, true] {
        for finish in [Finish::Regular, Finish::Clear, Finish::Live] {
            let mut px = [80, 140, 185, 255, 145, 145, 145, 255];
            finish.grade(&mut px, dark);
            assert!(px[0] < px[1] && px[1] < px[2]);
            assert_eq!(px[3], 255);
            assert!(px[4..7].windows(2).all(|pair| pair[0] == pair[1]));
        }
    }
}

#[test]
fn liquid_desktop_labels_keep_contrast_at_minimum_tint() {
    use smooth_shapes::color::rgb;
    let over = |base: Color, top: Color| base.mix(top, top.a).alpha(1.);
    // Flat parts of the surface only. The lit perimeter contains no text.
    // For Live, feed the full possible compositor range without grading.
    for dark in [false, true] {
        for finish in [Finish::Live, Finish::Regular, Finish::Clear] {
            let mut minimum = f32::MAX;
            for accent in [0x146de6, 0x00ffc8, 0xffcc00, 0xc252ff, 0x808080] {
                let p = Palette::new(dark, rgb(accent), 0.30);
                let (top, bottom) = finish.tint(&p);
                let samples = [0, 32, 64, 96, 128, 160, 192, 224, 255];
                for r in samples {
                    for g in samples {
                        for b in samples {
                            let mut pixel = [b, g, r, 255];
                            if finish != Finish::Live {
                                finish.grade(&mut pixel, dark);
                            }
                            let source = rgb(u32::from_le_bytes(pixel));
                            for tint in [top, bottom] {
                                let face = over(source, tint);
                                let card = over(face, p.card);
                                let raised = over(face, p.raised);
                                for (surface, ink) in
                                    [(face, p.faint), (card, p.faint), (raised, p.text)]
                                {
                                    let ratio = surface.contrast(over(surface, ink));
                                    minimum = minimum.min(ratio);
                                    assert!(
                                        ratio >= 4.5,
                                        "{finish:?} dark={dark}, {r} {g} {b}, ratio={ratio}"
                                    );
                                }
                            }
                        }
                    }
                }
            }
            eprintln!("{finish:?} dark={dark} minimum={minimum:.4}");
        }
    }
}

#[test]
fn liquid_tint_slider_has_no_dead_zone_and_light_stays_ordered() {
    use smooth_shapes::color::rgb;
    for dark in [false, true] {
        for finish in [Finish::Live, Finish::Regular, Finish::Clear] {
            assert!(finish.diffusion() > 0.);
            let mut previous = 0.;
            for n in 30..=95 {
                let p = Palette::new(dark, rgb(0x146de6), n as f32 / 100.);
                let (a, b) = finish.tint(&p);
                assert!(previous < a.a && a.a <= b.a && b.a <= 1.);
                previous = a.a;
            }
            let mut last = 0;
            for y in 0..=255 {
                let mut px = [y, y, y, 255];
                finish.grade(&mut px, dark);
                assert!(px[0] >= last);
                last = px[0];
            }
        }
    }
}
