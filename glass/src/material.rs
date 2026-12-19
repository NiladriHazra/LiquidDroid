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

#[derive(Clone, Copy, Default, Debug)]
pub struct Glass {
    pub dark: bool,
    pub reduced_motion: bool,
    pub reduced_transparency: bool,
    pub quality: Quality,
    pub rtl: bool,
}

impl Glass {
    pub fn surface(self, base: El, radius: f32) -> El {
        self.material(base, radius, Material::Regular)
    }
    pub fn panel(self, base: El, radius: f32) -> El {
        self.material(base, radius, Material::Panel)
    }
    pub fn material(self, base: El, radius: f32, style: Material) -> El {
        let r = radius.max(0.);
        let base = base.radius(r).continuous_corners();
        let body = self.body();
        let edge = Color::WHITE.alpha(if self.dark { 0.22 } else { 0.88 });
        if self.reduced_transparency {
            return base.fill(body).border(0.7, self.ink().alpha(0.13));
        }
        let clear = style == Material::Clear;
        let panel = style == Material::Panel;
        let tint = match (style, self.dark) {
            (Material::Clear, _) => 0.12,
            (Material::Panel, true) => 0.79,
            (Material::Panel, false) => 0.72,
            (_, true) => 0.64,
            (_, false) => 0.52,
        };
        let blur = if clear {
            0.85
        } else if panel {
            12.
        } else {
            5.
        };
        if self.quality == Quality::Frosted || (panel && self.quality == Quality::Balanced) {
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
                blur,
                tint,
                f32::from(self.dark),
                if clear { 1. } else { 0. },
            ])
            .effect_bleed(3.0 * blur + if clear { 15. } else { 9. })
            .effect_backdrop(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(false)
            .effect_fallback(body.alpha(0.95))
            .effect_fallback_border(0.8, edge)
            .a11y_hidden();
        base.child(lens)
    }

    pub fn body(self) -> Color {
        Color::srgb(if self.dark { 0x20222b } else { 0xffffff })
    }
    pub fn ink(self) -> Color {
        Color::srgb(if self.dark { 0xfafbff } else { 0x10121c })
    }
    pub fn muted(self) -> Color {
        Color::srgb(if self.dark { 0xd6d6de } else { 0x454955 })
    }
    pub fn accent(self) -> Color {
        Color::srgb(if self.dark { 0x78bdff } else { 0x0059bf })
    }
    pub fn kit(self) -> Kit {
        let mut k = Kit::neutral(self.dark);
        k.c.bg_accent = self.accent();
        k.c.text_base = self.ink();
        k.c.text_muted = self.muted();
        k
    }
}
