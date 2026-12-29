//! Liquid Home's glass recipe for Rune's web renderer. Position, clipping,
//! pressed light, accessibility and motion come from the regular scene.
use crate::{Glass, Material, Quality, material::LENS};
use rune::{BackdropBlur, Color, El, Live, el};

/// Software glass keeps its live rect on the actual Rune node. There is no
/// global registry, and no layout callback causing another view commit.
#[doc(hidden)]
pub struct WebPane {
    rect: Live<[f32; 4]>,
    material: [f32; 4],
}

impl WebPane {
    // An unlaid-out rectangle can never have a negative height. Carry the
    // material here only between constructing this El and collecting the
    // finished tree. Rune writes the drawn rect into the same slot at paint.
    const UNLAID: f32 = -1.;

    /// Collect in paint order, including opacity inherited from fading panels.
    pub fn collect(root: &El, out: &mut Vec<Self>) {
        out.clear();
        Self::visit(root, 1., out);
    }

    fn visit(node: &El, parent_alpha: f32, out: &mut Vec<Self>) {
        let alpha = parent_alpha * node.vis.opacity;
        if alpha <= 0. {
            return;
        }
        if let Some(rect) = node.handlers.get().and_then(|h| h.drawn_rect.as_ref()) {
            let [radius, depth, sigma, height] = rect.get();
            if height == Self::UNLAID {
                out.push(Self {
                    rect: rect.clone(),
                    material: [radius, depth, sigma, alpha],
                });
            }
        }
        for child in &node.children {
            Self::visit(child, alpha, out);
        }
    }

    pub fn append(&self, out: &mut Vec<f32>) {
        let rect = self.rect.get();
        if rect[2] > 0. && rect[3] > 0. {
            out.extend_from_slice(&rect);
            out.extend_from_slice(&self.material);
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct WebOptics {
    /// The launcher strength, from 0 (flat face) through 1 (deep edge).
    pub strength: f32,
    /// Radius in logical points for a typical control.
    pub frost: f32,
    /// Keep CPU mode independent of the system's transparency preference.
    pub software: bool,
    /// Override the adaptive recipe for the launcher's icons and widgets.
    pub depth: Option<f32>,
    /// User-selectable transmission and optics, independent of the material preset.
    pub tint: [f32; 4],
    pub bevel: f32,
    pub zoom: f32,
    pub dispersion: f32,
    pub shine: f32,
    pub light_angle: f32,
    pub shadow: f32,
    pub saturation: f32,
    pub brightness: f32,
    pub elasticity: f32,
    pub merge: f32,
    pub follow: bool,
    pub pointer: [f32; 2],
}

impl Default for WebOptics {
    fn default() -> Self {
        Self {
            strength: 0.78,
            frost: 2.4,
            software: false,
            depth: None,
            tint: [0., 0., 0., 0.],
            bevel: 20.,
            zoom: 1.,
            dispersion: 0.16,
            shine: 1.,
            light_angle: 0.,
            shadow: 0.5,
            saturation: 1.15,
            brightness: 1.,
            elasticity: 1.,
            merge: 3.,
            follow: false,
            pointer: [0., 0.],
        }
    }
}

impl WebOptics {
    pub(crate) fn software_surface(
        self,
        glass: Glass,
        base: El,
        radius: f32,
        depth: f32,
        sigma: f32,
    ) -> El {
        let geometry = Live::new([radius, depth, sigma, WebPane::UNLAID]);
        self.coat(glass, base.drawn_rect_into(&geometry), depth)
    }
    pub(crate) fn settings(self) -> [[f32; 4]; 3] {
        [
            self.tint,
            [self.bevel, self.zoom, self.dispersion, self.shine],
            [
                self.light_angle,
                self.shadow,
                self.saturation,
                self.brightness,
            ],
        ]
    }

    // A directional rim, color transmission and vertical falloff for the
    // software path. Deliberately no scene readback or clock-driven shimmer.
    pub(crate) fn coat(self, glass: Glass, base: El, depth: f32) -> El {
        let p = self.strength;
        let [r, g, b, amount] = self.tint;
        let tint = ((255. * r) as u32) << 16 | ((255. * g) as u32) << 8 | (255. * b) as u32;
        let body = if amount > 0. {
            Color::srgb(tint)
        } else if glass.dark {
            Color::srgb(0x102139)
        } else {
            Color::srgb(0xf8fbff)
        };
        let veil = (0.15 + 0.44 * depth + self.frost * 0.013 + amount * 0.21).min(0.90);
        let top = if glass.dark {
            Color::srgb(0x597899)
        } else {
            Color::WHITE
        };
        base.linear_gradient(
            std::f32::consts::PI,
            [
                (0., top.alpha(veil + 0.07)),
                (0.33, body.alpha(veil)),
                (0.87, body.alpha((veil - 0.06).max(0.12))),
                (1., body.alpha(veil)),
            ],
        )
        .border_linear_gradient(
            1.05,
            2.64 + self.light_angle,
            [
                (
                    0.,
                    Color::WHITE.alpha(((0.50 + p * 0.46) * self.shine).min(1.)),
                ),
                (0.32, Color::WHITE.alpha(0.20)),
                (0.62, Color::WHITE.alpha(0.09)),
                (
                    1.,
                    Color::WHITE.alpha(((0.44 + p * 0.50) * self.shine).min(1.)),
                ),
            ],
        )
    }

    pub(crate) fn surface(
        self,
        glass: Glass,
        base: El,
        radius: f32,
        style: Material,
        thin: bool,
    ) -> El {
        let clear = matches!(style, Material::Clear | Material::ClearLarge);
        let depth = self.depth.unwrap_or(match style {
            Material::Panel => 0.95,
            Material::Clear | Material::ClearLarge => 0.10,
            Material::RegularSmall => 0.68,
            _ if thin => 0.50,
            _ => 0.78,
        });
        let sigma = if clear {
            self.frost * 0.18
        } else if style == Material::Panel {
            self.frost * 1.7
        } else {
            self.frost
        };
        if self.software {
            return self.software_surface(glass, base, radius, depth, sigma);
        }
        if glass.quality == Quality::Frosted {
            return self.coat(
                glass,
                base.backdrop_blur(BackdropBlur::new(sigma.max(7.))),
                depth,
            );
        }
        // A negative veil distinguishes this slot from native materials. Keep
        // plate shadows outside the transmitted region only on floating panes.
        let tag = if matches!(
            style,
            Material::RegularSmall | Material::RegularLarge | Material::ClearLarge
        ) {
            -1.
        } else {
            0.
        };
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(radius)
            .continuous_corners()
            .effect(LENS | 0x800)
            .effect_data([depth, -1. - self.strength, f32::from(glass.dark), tag])
            .effect_bleed(if tag < 0. { 17. } else { 2. })
            .effect_backdrop(true)
            .effect_applies_opacity(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(true)
            .effect_fallback(glass.body().alpha(0.40 + depth * 0.30))
            .effect_fallback_border(1., Color::WHITE.alpha(0.55))
            .a11y_hidden();
        let base = if sigma > 0.1 {
            base.backdrop_blur(BackdropBlur::new(sigma))
        } else {
            base
        };
        base.child(lens)
    }
}
