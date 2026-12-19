//! Synthetic foreground and backdrop with fine detail that exposes optical displacement.
use super::*;
use rune::{ElementShader, ShaderSpec, ShaderUniforms};
pub(super) fn coast_spec() -> ShaderSpec {
    static SPEC: std::sync::OnceLock<ShaderSpec> = std::sync::OnceLock::new();
    SPEC.get_or_init(|| ShaderSpec::new(include_str!("coast.wgsl")))
        .clone()
}
pub(super) fn ribbon_spec() -> ShaderSpec {
    static SPEC: std::sync::OnceLock<ShaderSpec> = std::sync::OnceLock::new();
    SPEC.get_or_init(|| ShaderSpec::new(include_str!("ribbon.wgsl")))
        .clone()
}
use std::f32::consts::PI;

const SKIES: [[u32; 5]; 3] = [
    [0x704879, 0xec7974, 0xffd681, 0xd34f31, 0x442647],
    [0x145ace, 0x48c0f4, 0xb9f4ef, 0x0b8ae5, 0x002f88],
    [0x17154e, 0x6853e1, 0xf0a8eb, 0x5642ae, 0x1c1558],
];

pub(super) fn scene(s: &Studio, g: Glass, w: f32) -> El {
    let index = s.sky;
    let [a, b, c, d, e] = SKIES[index].map(Color::srgb);
    let h = (w * 0.66).clamp(190., 270.);
    let uniforms = ShaderUniforms::default().vec4([s.light, s.sky as f32, s.bands as f32, w / h]);
    let art = el()
        .size(w, h)
        .clip_rounded(32.)
        .radius(32.)
        .linear_gradient(PI, [(0., a), (0.33, b), (0.59, c), (0.61, d), (1., e)])
        .child(
            el().absolute(0., 0.)
                .size(w, h)
                .shader(ElementShader::new(coast_spec()).uniforms(uniforms)),
        );
    let diameter = 90.;
    let mut lens_g = g;
    lens_g.dark = false;
    let lens = lens_g
        .material(
            el().size(diameter, diameter)
                .key("sample-lens")
                .absolute(s.lens[0] * (w - diameter), s.lens[1] * (h - diameter))
                .shadow(4., 13., Color::BLACK.alpha(0.15)),
            diameter * 0.5,
            Material::Clear,
        )
        .role("button")
        .label("Move glass lens")
        .focusable(true)
        .on_press(|s: &mut Studio| s.lens = [1. - s.lens[0], 1. - s.lens[1]])
        .on_drag(move |s: &mut Studio, drag, _| {
            if drag.phase == Phase::Down {
                drag.data_xy = s.lens;
            }
            if drag.cancelled() {
                s.lens = drag.data_xy;
                return;
            }
            let [x, y] = drag.data_xy;
            s.lens = [
                (x + drag.dx / (w - diameter)).clamp(0., 1.),
                (y + drag.dy / (h - diameter)).clamp(0., 1.),
            ];
        });
    art.child(lens).child(
        label("Drag the lens", 13., 600., Color::WHITE)
            .absolute(20., h - 34.)
            .a11y_hidden(),
    )
}

pub(super) fn pearl_spec() -> ShaderSpec {
    static SPEC: std::sync::OnceLock<ShaderSpec> = std::sync::OnceLock::new();
    SPEC.get_or_init(|| ShaderSpec::new(include_str!("pearl.wgsl")))
        .clone()
}

pub(super) fn wallpaper(w: f32, h: f32, g: Glass, s: &Studio) -> El {
    backdrop(w, h, g, s.wallpaper, s.sky, s.light, s.bands, s.shift)
}
pub(super) fn backdrop(
    w: f32,
    h: f32,
    g: Glass,
    wallpaper: usize,
    sky: usize,
    light: f32,
    bands: i32,
    shift: f32,
) -> El {
    let shader = match wallpaper {
        1 => ribbon_spec(),
        2 => coast_spec(),
        _ => pearl_spec(),
    };
    let values = match wallpaper {
        2 => [light, sky as f32, bands as f32, w / h.max(1.)],
        _ => [f32::from(g.dark), sky as f32, w / h.max(1.), shift],
    };
    el().size(w, h).fill(g.grouped_background()).child(
        el().absolute(0., 0.)
            .size(w, h)
            .shader(ElementShader::new(shader).uniforms(ShaderUniforms::default().vec4(values)))
            .cache()
            .a11y_hidden(),
    )
}

/// A known spatial frequency makes it possible to distinguish refraction
/// from a translucent overlay without relying on subjective screenshots.
pub(super) fn grid(w: f32, h: f32, g: Glass) -> El {
    let mut base = el().size(w, h).fill(Color::srgb(0xb0ccd7));
    for x in (0..w as usize).step_by(16) {
        base = base.child(
            el().absolute(x as f32, 0.)
                .size(4., h)
                .fill(Color::srgb(0x184559)),
        );
    }
    for y in (0..h as usize).step_by(32) {
        base = base.child(el().absolute(0., y as f32).size(w, 3.).fill(Color::WHITE));
    }
    for (i, style) in [Material::Clear, Material::Regular, Material::Panel]
        .into_iter()
        .enumerate()
    {
        base = base.child(g.material(
            el().absolute(35., 110. + i as f32 * 210.).size(320., 160.),
            34.,
            style,
        ));
    }
    base
}
