//! In-scene optical materials. Text and controls are painted after the lens slot.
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
}

#[derive(Clone, Copy, Debug)]
pub struct Glass {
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
            dark: false,
            reduced_motion: false,
            reduced_transparency: false,
            quality: Quality::Balanced,
            rtl: false,
            text_scale: 1.,
        }
    }
}

impl Glass {
    pub fn from_system<S: 'static>(cx: &rune::Cx<S>) -> Self {
        Self {
            dark: cx.system_dark(),
            reduced_motion: cx.system_reduced_motion(),
            reduced_transparency: cx.system_reduced_transparency()
                || cx.system_increased_contrast(),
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
        let clear = style == Material::Clear;
        let panel = style == Material::Panel;
        let tint = match (style, self.dark) {
            (Material::Clear, _) => 0.025,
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
        let blur = if thin {
            2.15
        } else if clear {
            0.8
        } else if panel {
            12.
        } else {
            5.
        };
        if self.quality == Quality::Frosted || (panel && self.quality == Quality::Balanced) {
            if color.is_some() {
                return base.fill(body).border(0.7, edge);
            }
            return base
                .backdrop_blur(BackdropBlur::new(blur).saturate(if self.dark { 1.3 } else { 1.2 }))
                .fill(body.alpha(tint))
                .border(0.75, edge);
        }
        // Absolute first child: content added by callers receives neither blur nor distortion.
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(r)
            .effect(LENS | (style as u32) | (u32::from(self.dark) << 4))
            .effect_data([
                // All sRGB24 values + 1 are exactly representable in f32.
                // Negative values request tint without a second compositing pass.
                color.map_or(blur, |v| -((v + 1) as f32)),
                tint,
                f32::from(self.dark),
                if clear {
                    1.
                } else if thin {
                    0.38
                } else {
                    0.
                },
            ])
            .effect_bleed(2.)
            .effect_backdrop(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(true)
            .effect_fallback(body.alpha(0.95))
            .effect_fallback_border(0.8, edge)
            .a11y_hidden();
        let base = if clear && r <= 24. && self.quality == Quality::Balanced {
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
