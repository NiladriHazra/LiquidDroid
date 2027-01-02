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
    /// The Web host has a readable backdrop and can composite panel colors
    /// and shadows into its cached tiles. Keep the Rune coat until then.
    pub composite_panels: bool,
    /// Only an exposed rail can be flattened into the wallpaper layer.
    /// A rail inside a dialog or picker must remain above its parent.
    pub composite_rails: bool,
    /// Gap from the tab bar to a paired, separately actionable search button.
    pub search_gap: Option<f32>,
    /// Override the adaptive recipe for the launcher's icons and widgets.
    pub depth: Option<f32>,
    /// User-selectable transmission and optics, independent of the material preset.
    pub tint: [f32; 4],
    /// An automatic color still has a user-adjustable density.
    pub auto_opacity: Option<f32>,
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
            composite_panels: false,
            composite_rails: false,
            search_gap: None,
            depth: None,
            tint: [0., 0., 0., 0.],
            auto_opacity: None,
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
    // Match the Web-only record tags in web-light.wgsl and soft.js.
    pub(crate) const RAIL: f32 = -1.375;
    pub(crate) const PAIR: f32 = -1.4375;

    /// Only exposed Web rails use the shared optical pass. Keep the
    /// launcher and nested panes on their own material paths.
    #[doc(hidden)]
    pub fn samples_rail(self, glass: Glass) -> bool {
        self.composite_rails
            && self.depth.is_none()
            && !glass.reduced_transparency
            && if self.software {
                self.composite_panels
            } else {
                glass.quality != Quality::Frosted
            }
    }

    pub(crate) fn software_surface(
        self,
        glass: Glass,
        base: El,
        radius: f32,
        depth: f32,
        sigma: f32,
    ) -> El {
        // A negative depth marks panels whose whole background is drawn
        // in the Web host. Small controls still need their own foreground
        // when they overlap the panel or its children.
        let composite = self.composite_panels
            && self.depth.is_none()
            && (depth >= 0.75 || self.composite_rails && depth >= 0.68);
        let tag = if composite { -depth } else { depth };
        let geometry = Live::new([radius, tag, sigma, WebPane::UNLAID]);
        let base = base.drawn_rect_into(&geometry);
        if composite {
            base
        } else {
            self.coat(glass, base, depth)
        }
    }
    pub(crate) fn tab_lens(self, glass: Glass, base: El, radius: f32, lift: f32) -> El {
        let accent = Color::srgb(if glass.dark { 0x81baff } else { 0xffffff });
        if self.software || glass.quality == Quality::Frosted {
            // A negative diffusion marks the raised lens and encodes its
            // pressure. The previous pane is the rail, already rasterized.
            let base = if self.software {
                // Keep the sign at rest as well. Zero diffusion belongs
                // to a regular, optically clear pane in the flat buffer.
                let geometry = Live::new([radius, 0., -lift.max(f32::EPSILON), WebPane::UNLAID]);
                base.drawn_rect_into(&geometry)
            } else {
                base
            };
            // An exposed software rail already contains the coat. The
            // lens sees it through the displaced sample, including its rim.
            if self.software && self.composite_panels && self.composite_rails {
                return base;
            }
            // The software tile sits beneath Rune's translucent rail coat.
            // Return a little of the lost contrast on the front face.
            let sky = accent.alpha(if glass.dark { 0.12 } else { 0.21 });
            let shade = Color::srgb(0x03091c).alpha(0.43 * lift * self.shadow);
            return base
                .linear_gradient(
                    std::f32::consts::PI,
                    [(0.055, shade), (0.17, sky), (0.83, sky), (0.945, shade)],
                )
                .border_linear_gradient(
                    0.85,
                    2.62 + self.light_angle,
                    [
                        (0., Color::WHITE.alpha(0.24 * self.shine)),
                        (0.39, Color::BLACK.alpha(0.36 * lift)),
                        (0.79, Color::BLACK.alpha(0.42 * lift)),
                        (1., Color::WHITE.alpha(0.17 * self.shine)),
                    ],
                );
        }
        // This pass depends on the rail's completed backdrop. Do not
        // coalesce it with the rail, which reads only the wallpaper.
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(radius)
            .effect(LENS | 0x801)
            .effect_data([lift, -1. - self.strength, f32::from(glass.dark), 1.25])
            .effect_bleed(17.)
            .effect_backdrop(true)
            .effect_applies_opacity(true)
            .effect_backdrop_bounded(true)
            .effect_fallback(accent.alpha(0.26))
            .a11y_hidden();
        base.child(lens)
    }

    pub(crate) fn settings(self) -> [[f32; 4]; 4] {
        [
            self.tint,
            [self.bevel, self.zoom, self.dispersion, self.shine],
            [
                self.light_angle,
                self.shadow,
                self.saturation,
                self.brightness,
            ],
            [self.frost, self.auto_opacity.unwrap_or(-1.), self.merge, 0.],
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
        let overlay = self.depth.is_none();
        let veil = if overlay {
            (0.064 + 0.36 * depth + self.frost * 0.008 + amount * 0.21).min(0.90)
        } else {
            (0.15 + 0.44 * depth + self.frost * 0.013 + amount * 0.21).min(0.90)
        };
        let veil = self
            .auto_opacity
            .map_or(veil, |opacity| (veil * opacity / 0.7).min(0.9));
        let top = if glass.dark {
            Color::srgb(0x597899)
        } else {
            Color::WHITE
        };
        // The software backdrop underneath this coat already draws the lit
        // edge. A second opaque border would flatten it into a white outline.
        let top = if overlay { body.mix(top, 0.56) } else { top };
        base.linear_gradient(
            std::f32::consts::PI,
            [
                (0., top.alpha(veil + 0.07)),
                (if overlay { 0.21 } else { 0.33 }, body.alpha(veil)),
                (0.87, body.alpha((veil - 0.06).max(0.12_f32.min(veil)))),
                (1., body.alpha(veil)),
            ],
        )
        .border_linear_gradient(
            if overlay { 0.65 } else { 1.05 },
            2.64 + self.light_angle,
            [
                (
                    0.,
                    Color::WHITE.alpha(
                        ((if overlay {
                            0.16 + p * 0.07
                        } else {
                            0.50 + p * 0.46
                        }) * self.shine)
                            .min(1.),
                    ),
                ),
                (
                    0.32,
                    Color::WHITE.alpha(if overlay { 0.035 * self.shine } else { 0.20 }),
                ),
                (
                    0.62,
                    Color::WHITE.alpha(if overlay { 0.018 * self.shine } else { 0.09 }),
                ),
                (
                    1.,
                    Color::WHITE.alpha(
                        ((if overlay {
                            0.09 + p * 0.08
                        } else {
                            0.44 + p * 0.50
                        }) * self.shine)
                            .min(1.),
                    ),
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
        let rail = self.depth.is_none() && self.composite_rails && style == Material::RegularSmall;
        let pair = self.search_gap.filter(|_| rail);
        let sigma = if rail {
            self.frost * 0.086 * (0.25 + self.auto_opacity.unwrap_or(self.tint[3]))
        } else if clear {
            self.frost * 0.18
        } else if style == Material::Panel {
            self.frost * 1.7
        } else if self.depth.is_none() && (style == Material::RegularSmall || thin) {
            self.frost * 0.34
        } else {
            self.frost
        };
        if self.software {
            // A paired rail carries its current gap in the diffusion slot.
            // Both pieces share the same frost, light and shadow.
            if let Some(gap) = pair {
                return base.drawn_rect_into(&Live::new([
                    radius,
                    Self::PAIR,
                    gap,
                    WebPane::UNLAID,
                ]));
            }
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
        // -0.25 and -1.25 keep the same shadow ranges as 0 and -1.
        // Leave the separate launcher material presets on their own recipe.
        let tag = if pair.is_some() {
            Self::PAIR
        } else if rail {
            Self::RAIL
        } else if self.depth.is_none() {
            tag - 0.25
        } else {
            tag
        };
        let lens = el()
            .absolute(0., 0.)
            .w_full()
            .h_full()
            .radius(radius)
            .continuous_corners()
            .effect(LENS | 0x800)
            .effect_data([
                pair.unwrap_or(depth),
                -1. - self.strength,
                f32::from(glass.dark),
                tag,
            ])
            .effect_bleed(if tag < -0.5 { 17. } else { 2. })
            .effect_backdrop(true)
            .effect_applies_opacity(true)
            .effect_backdrop_bounded(true)
            .effect_backdrop_coalesce(true)
            .effect_fallback(glass.body().alpha(0.40 + depth * 0.30))
            .effect_fallback_border(1., Color::WHITE.alpha(0.55))
            .a11y_hidden();
        let base = if sigma > 0.1 && pair.is_none() {
            base.backdrop_blur(BackdropBlur::new(sigma))
        } else {
            base
        };
        base.child(lens)
    }
}
