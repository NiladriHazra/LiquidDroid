//! In-scene optical materials. Text and controls are painted after the lens slot.
use crate::dynamics::LensProfile;
use rune::{BackdropBlur, Color, El, el};
use rune_kit::Kit;

pub(crate) const LENS: u32 = 0x52440000;

#[derive(Clone, Copy, Default, Debug, PartialEq, Eq)]
pub enum Quality {
    /// Keep the highlight and pooled Gaussian blur, omit the refraction pass.
    Frosted,
    /// Use the bounded optical pass on floating controls and cheaper in-line panels.
    #[default]
    Balanced,
    /// Apply optical glass to large surfaces as well.
    Full,
}

#[derive(Clone, Copy, Default, Debug, PartialEq, Eq)]
pub enum Material {
    #[default]
    Regular,
    Clear,
    Panel,
    RegularSmall,
    RegularMedium,
    RegularLarge,
    /// Deep refraction for a broad floating pane. Keeps fine texture visible.
    ClearLarge,
}

impl Material {
    // In logical points. The background is filtered before the optical
    // shader, so one unit should stay one point across display densities.
    fn diffusion(self, control: bool) -> f32 {
        if control {
            return 3.5;
        }
        match self {
            Self::Clear => 0.78,
            Self::ClearLarge => 1.45,
            Self::Regular | Self::RegularSmall | Self::RegularMedium | Self::RegularLarge => 12.25,
            Self::Panel => 12.,
        }
    }

    // Negative tags request a shadow outside the actual contour. Do not
    // tint the interior or treat a smaller recipe as more transparent.
    fn optical_tag(self, control: bool) -> f32 {
        match self {
            Self::Clear => 1.,
            Self::RegularSmall => -1.,
            Self::RegularMedium => -2.,
            Self::ClearLarge => -3.,
            Self::RegularLarge => -4.,
            _ if control => 0.38,
            _ => 0.,
        }
    }

    fn support(self) -> f32 {
        match self {
            Self::RegularSmall => 17.,
            Self::RegularMedium | Self::RegularLarge | Self::ClearLarge => 57.,
            _ => 2.,
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Glass {
    /// Opt in per scene. Native recipes and their calibration stay unchanged.
    #[cfg(target_arch = "wasm32")]
    pub web: Option<crate::WebOptics>,
    pub dark: bool,
    pub reduced_motion: bool,
    pub reduced_transparency: bool,
    pub quality: Quality,
    pub rtl: bool,
    pub text_scale: f32,
}
impl Default for Glass {
    fn default() -> Self {
        Self {
            #[cfg(target_arch = "wasm32")]
            web: None,
            dark: false,
            reduced_motion: false,
            reduced_transparency: false,
            quality: Quality::Balanced,
            rtl: false,
            text_scale: 1.,
        }
    }
}

pub(crate) fn system_reduced<S: 'static>(cx: &rune::Cx<S>) -> bool {
    cx.system_increased_contrast() || cx.system_reduced_transparency()
}

impl Glass {
    pub fn from_system<S: 'static>(cx: &rune::Cx<S>) -> Self {
        Self {
            dark: cx.system_dark(),
            reduced_motion: cx.system_reduced_motion(),
            reduced_transparency: system_reduced(cx),
            text_scale: cx.system_text_scale(),
            ..Default::default()
        }
    }
    pub fn surface(self, base: El, radius: f32) -> El {
        self.material(base, radius, Material::Regular)
    }
    pub fn panel(self, base: El, radius: f32) -> El {
        self.material(base, radius, Material::Panel)
    }
    pub fn material(self, base: El, radius: f32, style: Material) -> El {
        self.make_material(base, radius, style, false, None)
    }
    /// A thin optical layer for controls. Tint is applied to the transmitted
    /// image in the compositor, before surface reflections are painted.
    pub fn control_surface(self, base: El, radius: f32, tint: Option<u32>) -> El {
        self.make_material(
            base,
            radius,
            Material::Regular,
            true,
            tint.map(|v| v & 0xffffff),
        )
    }
    /// Thumb and indicator lenses read the rail beneath them. Their resting
    /// paint fades on top of the optical pass, so it is never in the sample.
    pub(crate) fn moving_lens(
        self,
        base: El,
        r: f32,
        profile: LensProfile,
        lift: f32,
        color: Color,
    ) -> El {
        if self.reduced_transparency {
            return base.fill(color);
        }
        #[cfg(target_arch = "wasm32")]
        if let Some(optics) = self.web {
            if matches!(profile, LensProfile::Tab) && optics.depth.is_none() {
                return optics.tab_lens(self, base, r, lift.clamp(0., 1.));
            }
            if optics.software {
                return optics.software_surface(self, base, r, 0.30, optics.frost * 0.4);
            }
        }
        if self.quality == Quality::Frosted {
            return self.material(base, r, Material::Clear);
        }
        let rest = (1. - lift).clamp(0., 1.);
        let (tag, below, sigma) = match profile {
            LensProfile::Switch => (4u32, 50. - 41. * lift, 6. * rest),
            LensProfile::Slider => (5, 0., 6. * rest),
            LensProfile::Segment => (6, 9. * lift, 0.),
            LensProfile::Tab => (7, 9. * lift, if rest > 0. { 2. } else { 0. }),
            LensProfile::Free => return base.fill(color),
        };
        // The expanded copy is only needed along the outgoing ray. Keep
        // the bilinear support in bounds and skip the pyramid at full lift.
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(r)
            .effect(LENS | 0x400 | tag)
            .effect_data([lift, below, f32::from(self.dark), tag as f32])
            .effect_bleed((below.abs() + 2.).max(17.))
            .effect_backdrop(true)
            // The shader multiplies the entire lens by the slot's opacity.
            // Keep the first translucent frame on the rail's render target.
            .effect_applies_opacity(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(true)
            .effect_fallback(color)
            .a11y_hidden();
        let base = if sigma > 0.05 {
            base.backdrop_blur(BackdropBlur::new(sigma))
        } else {
            base
        };
        base.child(lens)
    }

    fn make_material(
        self,
        base: El,
        radius: f32,
        style: Material,
        thin: bool,
        color: Option<u32>,
    ) -> El {
        let r = radius.max(0.);
        let base = base.radius(r).continuous_corners();
        let body = color.map_or_else(|| self.body(), Color::srgb);
        let edge = Color::WHITE.alpha(if self.dark { 0.22 } else { 0.88 });
        if self.reduced_transparency {
            return base.fill(body).border(0.7, self.ink().alpha(0.13));
        }
        #[cfg(target_arch = "wasm32")]
        if let Some(optics) = self.web
            && color.is_none()
        {
            return optics.surface(self, base, r, style, thin);
        }
        let panel = style == Material::Panel;
        let tint = match (style, self.dark) {
            (Material::Clear | Material::ClearLarge, _) => 0.025,
            (Material::Panel, true) => 0.79,
            (Material::Panel, false) => 0.72,
            (_, true) => {
                if thin {
                    0.28
                } else {
                    0.34
                }
            }
            (_, false) => {
                if thin {
                    0.22
                } else {
                    0.20
                }
            }
        };
        let blur = style.diffusion(thin);
        if self.quality == Quality::Frosted || (panel && self.quality == Quality::Balanced) {
            if color.is_some() {
                return base.fill(body).border(0.7, edge);
            }
            return base
                .backdrop_blur(BackdropBlur::new(blur).saturate(if self.dark { 1.3 } else { 1.2 }))
                .fill(body.alpha(tint))
                .border(0.75, edge);
        }
        // A second, wider sample on full-quality Clear panels keeps low
        // frequencies soft without applying the wider blur to fine detail.
        // The large lens gets its full diffusion from the pooled source.
        let scatter = style == Material::Clear && self.quality == Quality::Full;
        // Absolute first child: content added by callers receives neither blur nor distortion.
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(r)
            .continuous_corners()
            .effect(LENS | (style as u32) | (u32::from(self.dark) << 4))
            .effect_data([
                // All sRGB24 values + 1 are exactly representable in f32.
                // Negative values request tint without a second compositing pass.
                color.map_or(if scatter { 0. } else { blur }, |v| -((v + 1) as f32)),
                tint,
                f32::from(self.dark),
                style.optical_tag(thin),
            ])
            .effect_bleed(style.support())
            .effect_backdrop(true)
            .effect_applies_opacity(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(true)
            .effect_fallback(body.alpha(0.95))
            .effect_fallback_border(0.8, edge)
            .a11y_hidden();
        let base = if style == Material::Clear && r <= 24. && self.quality == Quality::Balanced {
            base
        } else {
            base.backdrop_blur(BackdropBlur::new(blur))
        };
        base.child(lens)
    }

    pub fn body(self) -> Color {
        Color::srgb(if self.dark { 0x1c1c1e } else { 0xffffff })
    }
    pub fn ink(self) -> Color {
        Color::srgb(if self.dark { 0xfafbff } else { 0x0a0a0c })
    }
    pub fn muted(self) -> Color {
        Color::srgb(if self.dark { 0xd6d6de } else { 0x56565e })
    }
    pub fn accent(self) -> Color {
        Color::srgb(if self.dark { 0x78bdff } else { 0x0066db })
    }
    /// Wheel bands sit over translucent glass. Rune estimates contrast against
    /// an opaque base, so use the primary foreground for the selected stop.
    pub fn wheel_kit(self) -> Kit {
        let kit = self.kit();
        #[cfg(target_arch = "wasm32")]
        {
            let mut kit = kit;
            kit.c.text_accent = self.ink();
            kit.c.text_muted = self.ink().alpha(0.82);
            kit
        }
        #[cfg(not(target_arch = "wasm32"))]
        kit
    }

    pub fn kit(self) -> Kit {
        let mut k = Kit::neutral(self.dark);
        k.c.bg_accent = self.accent();
        k.c.text_base = self.ink();
        k.c.text_muted = self.muted();
        if self.text_scale != 1. {
            k.with_text_scale(self.text_scale)
        } else {
            k
        }
    }
}

impl Glass {
    pub fn grouped_background(self) -> Color {
        Color::srgb(if self.dark { 0x000000 } else { 0xf2f2f7 })
    }
    pub fn grouped_fill(self) -> Color {
        Color::srgb(if self.dark { 0x1c1c1e } else { 0xffffff })
    }
    pub fn grouped(self, element: El, radius: f32) -> El {
        element
            .radius(radius)
            .continuous_corners()
            .fill(self.grouped_fill())
    }
}
