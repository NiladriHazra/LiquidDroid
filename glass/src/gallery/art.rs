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
        .on_press(crate::feedback::action(|s: &mut Studio| {
            s.lens = [1. - s.lens[0], 1. - s.lens[1]];
        }))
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

/// The renderer owns decoding and uploads. Keep one handle per window.
#[derive(Default)]
pub(super) struct Lagoon {
    cache: Option<rune::ImageCache>,
    image: std::cell::OnceCell<rune::Image>,
    host: Option<rune::Image>,
    waiting_for_host: bool,
}
impl Lagoon {
    pub(super) fn setup(&mut self, wake: rune::Waker) {
        self.cache = Some(rune::ImageCache::new(wake));
    }
    pub(super) fn set_host(&mut self, bytes: Option<Vec<u8>>) {
        let limits = rune::ImageLimits::new()
            .with_max_encoded_bytes(4_194_304)
            .with_max_side(4096)
            .with_max_pixels(8_000_000)
            .with_max_alloc(32_000_000)
            .with_first_frame_only(true)
            .with_mips(false);
        self.host = self.cache.as_ref().zip(bytes).map(|(cache, bytes)| {
            let image = cache.load_with_limits(bytes, limits);
            image.warm();
            image
        });
        self.waiting_for_host = self.host.is_some();
    }
    /// A decoder wake alone does not make the view dirty. Publish readiness
    /// once so the next frame does not have to wait for another touch.
    pub(super) fn host_changed(&mut self) -> bool {
        if self.waiting_for_host
            && self
                .host
                .as_ref()
                .is_some_and(|i| i.is_ready() || i.error().is_some())
        {
            self.waiting_for_host = false;
            return true;
        }
        false
    }
    pub(super) fn has_host(&self) -> bool {
        self.host.as_ref().is_some_and(|i| i.error().is_none())
    }
    pub(super) fn host(&self, w: f32, h: f32, g: Glass) -> Option<El> {
        let image = self
            .host
            .as_ref()
            .filter(|image| image.is_ready() && image.error().is_none())?;
        let scrim = if g.dark { Color::BLACK } else { Color::WHITE };
        Some(
            el().size(w, h)
                .child(
                    el().absolute(0., 0.)
                        .size(w, h)
                        .pixels_fit(image.pixels(), rune::SurfaceFit::Fill)
                        .a11y_hidden(),
                )
                .child(
                    el().absolute(0., 0.)
                        .size(w, h)
                        .linear_gradient(
                            PI,
                            [
                                (0., scrim.alpha(0.76)),
                                (0.14, scrim.alpha(0.56)),
                                (0.25, scrim.alpha(0.04)),
                                (0.94, scrim.alpha(0.04)),
                                (1., scrim.alpha(0.48)),
                            ],
                        )
                        .a11y_hidden(),
                ),
        )
    }
    /// Start decode and GPU upload without waiting on the UI thread.
    pub(super) fn prepare(&self) -> Option<&rune::Image> {
        let cache = self.cache.as_ref()?;
        Some(self.image.get_or_init(|| {
            let image = cache.load(&include_bytes!("../../assets/lagoon.jpg")[..]);
            image.warm();
            // A one-frame desktop export has no asynchronous wake cycle.
            #[cfg(not(target_os = "android"))]
            if std::env::args().any(|s| s == "--snap") {
                image.wait().expect("Decode gallery photo");
            }
            image
        }))
    }
    pub(super) fn view(&self, w: f32, h: f32, g: Glass, shift: f32) -> El {
        let base = el().size(w, h).clip_rounded(0.).linear_gradient(
            PI,
            [
                (0., Color::srgb(0x055693)),
                (0.4, Color::srgb(0x2caebb)),
                (1., Color::srgb(0xe6c6ac)),
            ],
        );
        let Some(image) = self.prepare() else {
            return base;
        };
        let margin = w * 0.09;
        let x = margin * (shift * 0.5 - 1.);
        base.child(
            el().absolute(x, 0.)
                .size(w + margin * 2., h)
                .pixels_fit(image.pixels(), rune::SurfaceFit::Fill)
                .a11y_hidden(),
        )
        .child(
            el().absolute(0., 0.)
                .size(w, h)
                .linear_gradient(
                    PI,
                    [
                        (0., Color::BLACK.alpha(0.29)),
                        (0.18, Color::BLACK.alpha(if g.dark { 0.15 } else { 0. })),
                        (0.90, Color::BLACK.alpha(if g.dark { 0.33 } else { 0. })),
                        (1., Color::BLACK.alpha(0.43)),
                    ],
                )
                .a11y_hidden(),
        )
    }
}
#[test]
fn preparing_the_photo_reuses_the_same_handle_on_first_draw() {
    let mut photos = Lagoon::default();
    assert!(photos.prepare().is_none());
    photos.setup(std::sync::Arc::new(|| {}));
    assert!(photos.image.get().is_none());
    let warmed = photos.prepare().unwrap();
    assert_eq!(warmed.wait().unwrap(), [852, 1846]);
    let _ = photos.view(390., 844., Glass::default(), 0.);
    assert!(std::ptr::eq(warmed, photos.prepare().unwrap()));
    assert!(!photos.has_host());
}

#[test]
fn host_backdrop_decodes_once_falls_back_on_failure_and_detaches() {
    let mut photos = Lagoon::default();
    photos.setup(std::sync::Arc::new(|| {}));
    let g = Glass::default();
    photos.set_host(Some(include_bytes!("../../assets/lagoon.jpg").to_vec()));
    let image = photos.host.as_ref().unwrap();
    let [w, h] = image.wait().unwrap();
    assert!(w > 300 && h > 600);
    assert!(photos.host_changed());
    assert!(!photos.host_changed());
    assert!(photos.host(390., 844., g).is_some());
    assert!(photos.image.get().is_none());
    photos.set_host(Some(vec![0xff, 0xd8, 0xff, 0xe0]));
    assert!(photos.host.as_ref().unwrap().wait().is_err());
    assert!(photos.host_changed());
    assert!(!photos.has_host());
    assert!(photos.host(390., 844., g).is_none());
    photos.set_host(None);
    assert!(!photos.host_changed());
    assert!(photos.host.is_none());
}

pub(super) fn wallpaper(w: f32, h: f32, g: Glass, s: &Studio) -> El {
    if s.wallpaper == 3 {
        return s.lagoon.view(w, h, g, s.shift);
    }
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
    // Rune can present a software frame before its GPU shaders are ready.
    // Mirror the palette to prevent a bright flash during that handoff.
    let palette = match (wallpaper, g.dark) {
        (2, _) => {
            let [a, b, _, _, e] = SKIES[sky.min(2)];
            [a, b, e]
        }
        (1, true) => [0x06172a, 0x205897, 0x0d1435],
        (1, false) => [0xb8def4, 0x65bdee, 0x4149a6],
        (_, true) => [0x202e48, 0x3a5983, 0x121f38],
        (_, false) => [0xc7ad8c, 0xecdac5, 0x666474],
    }
    .map(Color::srgb);
    el().size(w, h)
        .linear_gradient(PI, [(0., palette[0]), (0.47, palette[1]), (1., palette[2])])
        .child(
            el().absolute(0., 0.)
                .size(w, h)
                .shader(ElementShader::new(shader).uniforms(ShaderUniforms::default().vec4(values)))
                .cache()
                .a11y_hidden(),
        )
}

/// A stripe outside the reach of shallow glass, plus two corners on
/// opposite sides of the continuous-corner half-height threshold.
#[cfg(not(target_os = "android"))]
pub(super) fn large_panes(w: f32, h: f32, g: Glass) -> El {
    let mut base = el()
        .size(w, h)
        .fill(Color::BLACK)
        .child(el().absolute(65., 0.).size(24., h).fill(Color::WHITE));
    for (i, (style, radius)) in [
        (Material::Clear, 30.),
        (Material::ClearLarge, 30.),
        (Material::RegularLarge, 46.),
        (Material::RegularLarge, 48.),
    ]
    .into_iter()
    .enumerate()
    {
        base = base.child(
            g.material(
                el().key(format!("large-{i}"))
                    .absolute(35., 48. + i as f32 * 200.)
                    .size(320., 144.),
                radius,
                style,
            ),
        );
    }
    base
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
        base = base.child(
            g.material(
                el().key(format!("calibration-{i}"))
                    .absolute(35., 110. + i as f32 * 210.)
                    .size(320., 160.)
                    .on_drag(|_: &mut Studio, _, _| {}),
                34.,
                style,
            ),
        );
    }
    base.child(g.magnifier(
        "grid-zoom",
        Bounds {
            x: 0.,
            y: 0.,
            width: w,
            height: h,
        },
        &crate::Magnifier::at([195., 798.]),
        2.,
    ))
}
