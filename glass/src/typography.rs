//! Platform-neutral text styles in logical points. Content scales with Android's
//! system font preference. Fixed-height chrome uses a separately fitted label.
use crate::{Glass, label};
use rune::{Color, El, TextStyle};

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
            Self::Title => (28., 640.),
            Self::Title2 => (22., 600.),
            Self::Title3 => (20., 600.),
            Self::Headline => (17., 620.),
            Self::Body => (17., 430.),
            Self::Callout => (16., 430.),
            Self::Subheadline => (15., 440.),
            Self::Footnote => (13., 430.),
            Self::Caption => (12., 460.),
            Self::Caption2 => (11., 470.),
        }
    }
}
impl Glass {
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
        TextStyle::new(self.type_size(size), weight)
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
