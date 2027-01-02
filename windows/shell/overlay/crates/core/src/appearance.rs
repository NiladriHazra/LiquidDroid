//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! Resolve appearance without decoding wallpaper or changing host settings.
use crate::config::{Look, Theme};

/// A saved preference can change without changing a single material.
/// Always update the radio state. Only discard monitor textures when the
/// effective palette or the diffusion has changed.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Refresh {
    Reuse,
    Style,
    Wallpaper,
}

pub fn dark(theme: Theme, windows_dark: bool) -> bool {
    match theme {
        Theme::Light => false,
        Theme::Dark => true,
        Theme::Auto => windows_dark,
    }
}

pub fn refresh(old: &Look, new: &Look, windows_dark: bool) -> Refresh {
    if old.glass != new.glass || dark(old.theme, windows_dark) != dark(new.theme, windows_dark) {
        return Refresh::Wallpaper;
    }
    if old.theme != new.theme {
        let mut resolved = old.clone();
        resolved.theme = new.theme;
        if resolved == *new {
            return Refresh::Reuse;
        }
    } else if old == new {
        return Refresh::Reuse;
    }
    Refresh::Style
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::Glass;

    #[test]
    fn liquid_matching_windows_theme_reuses_textures_but_obeys_a_later_change() {
        let mut look = Look::default();
        for system in [true, false] {
            let [fixed, other] = if system {
                [Theme::Dark, Theme::Light]
            } else {
                [Theme::Light, Theme::Dark]
            };
            assert_eq!(dark(Theme::Auto, system), system);
            for glass in Glass::ALL {
                look.glass = *glass;
                look.theme = fixed;
                let mut next = look.clone();
                next.theme = Theme::Auto;
                assert_eq!(refresh(&look, &next, system), Refresh::Reuse);
                assert_eq!(refresh(&next, &look, system), Refresh::Reuse);
                assert_eq!(refresh(&look, &next, !system), Refresh::Wallpaper);
                next.theme = other;
                assert_eq!(refresh(&look, &next, system), Refresh::Wallpaper);
            }
        }
    }

    #[test]
    fn liquid_coincident_preference_changes_still_refresh_the_right_layers() {
        let look = Look {
            theme: Theme::Light,
            glass: Glass::Wallpaper,
            ..Default::default()
        };
        let mut next = look.clone();
        assert_eq!(refresh(&look, &next, false), Refresh::Reuse);
        next.theme = Theme::Auto;
        next.tint = 0.82;
        assert_eq!(refresh(&look, &next, false), Refresh::Style);
        next.tint = look.tint;
        next.font = "Segoe UI".into();
        assert_eq!(refresh(&look, &next, false), Refresh::Style);
        next.glass = Glass::Clear;
        assert_eq!(refresh(&look, &next, false), Refresh::Wallpaper);
    }
}
