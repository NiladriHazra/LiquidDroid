//! Platform-neutral text styles in logical points. Content scales with Android's
//! system font preference. Fixed-height chrome uses a separately fitted label.
use crate::{Glass, label};
use rune::{Color, El, TextStyle};

pub(crate) fn platform_style(size: f32, weight: f32) -> TextStyle {
    let style = TextStyle::new(size, weight);
    // Rune resolves the installed family, with its built-in sans fallback.
    // No device fonts or font data cross the Kotlin bridge.
    #[cfg(target_os = "android")]
    let style = style
        .family(rune::Family::Named("Roboto"))
        .tracking(tracking(size));
    style
}

// Spacing is specified in logical points. Preserve space for small
// captions while tightening body text and opening large display titles.
#[cfg(any(target_os = "android", target_arch = "wasm32"))]
fn tracking(size: f32) -> f32 {
    match size.round() as i32 {
        ..=11 => 0.06,
        12 => 0.,
        13..=14 => -0.08,
        15 => -0.23,
        16 => -0.31,
        17..=19 => -0.43,
        20..=21 => -0.45,
        22..=25 => -0.26,
        26..=31 => 0.38,
        _ => 0.40,
    }
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum TextRole {
    LargeTitle,
    Title,
    Title2,
    Title3,
    Headline,
    #[default]
    Body,
    Callout,
    Subheadline,
    Footnote,
    Caption,
    Caption2,
}
impl TextRole {
    pub fn metrics(self) -> (f32, f32) {
        match self {
            Self::LargeTitle => (34., 700.),
            Self::Title => (28., 600.),
            Self::Title2 => (22., 500.),
            Self::Title3 => (20., 500.),
            Self::Headline => (17., 590.),
            Self::Body => (17., 400.),
            Self::Callout => (16., 400.),
            Self::Subheadline => (15., 400.),
            Self::Footnote => (13., 400.),
            Self::Caption => (12., 400.),
            Self::Caption2 => (11., 400.),
        }
    }
}
impl Glass {
    /// Use the Android label metrics on a Web control tree before Rune
    /// measures it. Keep the change local to these nodes. Another canvas
    /// on the same page can still use its own faces and text scales.
    #[cfg(target_arch = "wasm32")]
    pub fn mobile_typography(node: &mut El) {
        if let Some(text) = node.text.as_deref() {
            let style = text.style;
            if style.family == rune::Family::Sans {
                node.set_font(
                    style
                        .family(rune::Family::Named("Roboto"))
                        .tracking(tracking(style.size)),
                );
            }
        }
        for child in &mut node.children {
            Self::mobile_typography(child);
        }
    }

    pub fn type_size(self, size: f32) -> f32 {
        let factor = if self.text_scale.is_finite() {
            self.text_scale.clamp(0.8, 2.5)
        } else {
            1.
        };
        size * if size >= 24. {
            1. + 0.55 * (factor - 1.)
        } else {
            factor
        }
    }
    pub fn style(self, role: TextRole) -> TextStyle {
        let (size, weight) = role.metrics();
        let size = self.type_size(size);
        let style = platform_style(size, weight);
        #[cfg(not(target_os = "android"))]
        let style = style.tracking(size * if size >= 24. { -0.019 } else { -0.009 });
        style
    }
    pub fn text(self, value: impl Into<String>, role: TextRole) -> El {
        rune::text(value.into())
            .font(self.style(role))
            .color(self.ink())
    }
    pub(crate) fn content_label(
        self,
        value: impl Into<String>,
        size: f32,
        weight: f32,
        color: Color,
    ) -> El {
        label(value, self.type_size(size), weight, color)
    }
    pub(crate) fn chrome_label(
        self,
        value: impl Into<String>,
        size: f32,
        weight: f32,
        color: Color,
    ) -> El {
        label(value, self.type_size(size).min(size * 1.2), weight, color)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn system_scale_applies_to_content_and_titles() {
        let g = Glass::default();
        assert_eq!(g.type_size(17.), 17.);
        let g = Glass {
            text_scale: 2.,
            ..g
        };
        assert_eq!(g.type_size(17.), 34.);
        assert!(g.type_size(34.) > 34. && g.type_size(34.) < 68.);
        let g = Glass {
            text_scale: f32::NAN,
            ..g
        };
        assert_eq!(g.type_size(17.), 17.);
    }
}
