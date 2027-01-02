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

    /// A physical-pixel border. The sampled perimeter already contains
    /// specular light, so only the unlit parts need a gentle contour.
    /// A user who turns the border off keeps just the optical light.
    pub fn rim(self, p: &Palette) -> [(f32, Color); 4] {
        let levels = match (self, p.dark) {
            (Self::Live, _) => [0.34, 0.09, 0.21, p.rim.0.a * 0.3],
            (Self::Regular, true) => [0.17, 0.024, 0.12, 0.025],
            (Self::Regular, false) => [0.34, 0.055, 0.22, 0.05],
            (Self::Clear, _) => [0.12, 0.018, 0.084, 0.02],
        };
        std::array::from_fn(|i| {
            let alpha = if p.rim.0.a == 0. { 0. } else { levels[i] };
            ([0., 0.48, 0.85, 1.][i], p.rim.0.alpha(alpha))
        })
    }

    /// Surface dye is independent of the edge rays. Map the whole Tint
    /// range without clipping its low end. Live needs more protection
    /// because the incoming compositor image can be pure white or black.
    /// The wallpaper modes already compress highlights in grade().
    pub fn tint(self, p: &Palette) -> (Color, Color) {
        let v = p.tint.0.a;
        // Undo Smooth's opaque-panel floor before mapping the slider.
        // Wallpaper already has bounded luminance. A second deep wash
        // here used to hide almost all contrast on a dark desktop.
        let t = ((v - 0.531) / 0.4355).clamp(0., 1.);
        let a = match (self, p.dark) {
            (Self::Live, true) => 0.66 + 0.18 * v,
            (Self::Live, false) => 0.120 + 0.87 * v,
            (Self::Regular, true) => 0.055 + t * (0.17 + 0.47 * t),
            (Self::Regular, false) => 0.70 * v - 0.30,
            (Self::Clear, true) => 0.042 + t * (0.11 + 0.37 * t),
            (Self::Clear, false) => 0.25 + 0.53 * v,
        };
        let depth = if p.dark { 0.032 } else { 0.058 };
        (p.tint.0.alpha(a), p.tint.1.alpha((a + depth).min(0.97)))
    }

    /// Meter the blurred wallpaper once for the display. A moving panel,
    /// an open menu and the buttons inside it must all see the same light.
    /// A local estimate erased long shadows in bright photographs.
    pub fn expose(wide: &mut [u8], thin: &mut [u8]) {
        debug_assert_eq!(wide.len(), thin.len());
        let luma = |p: &[u8]| p[0] as f32 * 0.0722 + p[1] as f32 * 0.7152 + p[2] as f32 * 0.2126;
        let total: f64 = wide.chunks_exact(4).map(|p| luma(p) as f64).sum();
        let mean = (total / (wide.len() / 4).max(1) as f64) as f32;
        if mean <= 41. {
            return;
        }

        // Keep some slope even on a uniformly bright desktop. The shoulder
        // in grade() then has room for detail both above and below the mean.
        let high = mean - 41.;
        let amount = high / (high + 6.);
        let target = mean - 0.98 * high * amount;
        let toe = 0.14 + 0.22 * ((170. - mean) / 68.).clamp(0., 1.);
        let width2 = 20. * 20. * amount;
        // Smooth positive part f(x) = (x + sqrt(x*x + width2)) / 2.
        // Its inverse at the desired midpoint keeps uniform greys in order
        // as the shadow slope changes. The toe also bounds the dark end.
        let center = (target - toe * mean) / (1. - toe);
        let offset = mean - center + 0.25 * width2 / center;
        for point in wide.chunks_exact_mut(4).chain(thin.chunks_exact_mut(4)) {
            let light = luma(point);
            let d = light - offset;
            let shoulder = 0.5 * (d + (d * d + width2).sqrt());
            let level = (toe * light + (1. - toe) * shoulder).min(light);
            let sat = (level / light.max(1.)).max(0.51);
            for c in &mut point[..3] {
                *c = (level + (*c as f32 - light) * sat + 0.5) as u8;
            }
        }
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
                // Preserve the slope of the incident field on a dark
                // desktop. Only compress the highlights. Limit saturation
                // along the ray from grey, preserving the hue of neon
                // backgrounds without clipping individual primaries.
                (Self::Clear | Self::Regular, true) => {
                    let (toe, slope, knee, ceiling) = if self == Self::Clear {
                        (0.032, 1.15, 0.142, 0.302)
                    } else {
                        (0.046, 1.06, 0.148, 0.308)
                    };
                    let low = toe + slope * y.min(knee);
                    let x = (y - knee).max(0.) * slope;
                    let span = ceiling - toe - slope * knee;
                    let level = low + span * x / (span + x);
                    let positive = (r.max(g).max(b) - y).max(0.001);
                    let negative = (y - r.min(g).min(b)).max(0.001);
                    let sat = 1.22_f32
                        .min((0.47 - level) / positive)
                        .min(level / negative);
                    (level, sat)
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

#[test]
fn liquid_regular_keeps_dark_wallpaper_detail_at_default_tint() {
    use smooth_shapes::color::rgb;
    let p = Palette::new(true, rgb(0x146de6), 0.48);
    for finish in [Finish::Regular, Finish::Clear] {
        let (top, bottom) = finish.tint(&p);
        for dye in [top, bottom] {
            let display = |input| {
                let mut px = [input, input, input, 255];
                finish.grade(&mut px, true);
                px[0] as f32 * (1. - dye.a) + 255. * dye.r * dye.a
            };
            // Two neighbouring dark bands must survive both grade and tint.
            let span = display(60) - display(20);
            assert!(span >= 23., "{finish:?} span {span}");
            assert!(display(245) < 86.);
        }
    }
}

#[test]
fn liquid_sunlit_wallpaper_retains_local_detail_under_dark_glass() {
    let ramp = |start, end| {
        (start..=end)
            .flat_map(|v| [v, v, v, 255])
            .collect::<Vec<u8>>()
    };
    // Mean 185 with large, *constant* width bands. Local metering used to
    // render the two sides nearly identically, even on a wide display.
    let mut wide = [
        [165, 165, 165, 255].repeat(512),
        [205, 205, 205, 255].repeat(512),
    ]
    .concat();
    let mut thin = ramp(0, 255).repeat(4);
    Finish::expose(&mut wide, &mut thin);
    assert_eq!(&wide[..4], &thin[4 * 165..4 * 166]);
    assert_eq!(&wide[512 * 4..513 * 4], &thin[4 * 205..4 * 206]);
    Finish::Regular.grade(&mut wide, true);
    Finish::Regular.grade(&mut thin, true);
    assert!(wide[512 * 4] - wide[0] >= 10);
    let mut last = 0;
    for px in thin[..256 * 4].chunks_exact(4) {
        assert!(px[0] == px[1] && px[1] == px[2] && px[3] == 255);
        assert!(px[0] >= last);
        last = px[0];
    }
    let mut dark = [30, 30, 30, 255].repeat(256);
    let mut thin = ramp(0, 255);
    Finish::expose(&mut dark, &mut thin);
    assert_eq!(thin, ramp(0, 255));
}

#[test]
fn liquid_uniform_wallpaper_keeps_its_tone_order() {
    let mut last = 0;
    let mut levels = [0; 256];
    for gray in 0..=255u8 {
        let mut wide = [gray, gray, gray, 255];
        let mut thin = wide;
        Finish::expose(&mut wide, &mut thin);
        assert_eq!(wide, thin);
        assert!(wide[0] >= last && wide[0] <= gray && wide[3] == 255);
        last = wide[0];
        levels[gray as usize] = last;
    }
    assert_eq!(levels[41], 41);
    assert!(levels[255] > levels[128]);
}

#[test]
fn liquid_low_contrast_bands_survive_default_dark_glass() {
    use smooth_shapes::color::rgb;
    let p = Palette::new(true, rgb(0x146de6), 0.48);
    let dye = Finish::Regular.tint(&p).1;
    for (lo, hi, min) in [(32, 52, 10.), (150, 200, 14.), (185, 225, 10.)] {
        let mut wide = [lo, lo, lo, 255, hi, hi, hi, 255];
        let mut thin = wide;
        Finish::expose(&mut wide, &mut thin);
        Finish::Regular.grade(&mut wide, true);
        let span = (wide[4] - wide[0]) as f32 * (1. - dye.a);
        assert!(span >= min, "{lo}..{hi} span {span}");
    }
}

#[test]
fn liquid_normal_contour_respects_border_off() {
    use smooth_shapes::color::rgb;
    for dark in [true, false] {
        for finish in [Finish::Regular, Finish::Clear, Finish::Live] {
            let mut p = Palette::new(dark, rgb(0x146de6), 0.48);
            let [key, low, back, _] = finish.rim(&p).map(|(_, c)| c.a);
            assert!(key > back && back > low && low > 0.);
            p.rim.0.a = 0.;
            assert!(finish.rim(&p).iter().all(|(_, c)| c.a == 0.));
        }
    }
}
