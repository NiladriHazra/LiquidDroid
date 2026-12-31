//! Swatch values and transfer curves adapted from Glasmio's Android color
//! picker at 53cd0dd (Apache-2.0, see NOTICES.md). The web implementation
//! uses Rune's curve solver and one shared, immutable sRGB texture.
use super::{Hsv, Pixels, Spectrum, rune::CubicBezier};

const HUE: CubicBezier = CubicBezier::new(0.47, 0., 0.68, 1.);
const SHADE: CubicBezier = CubicBezier::new(0.42, 0.1, 0.83, 0.95);

fn inverse(c: CubicBezier) -> CubicBezier {
    CubicBezier::new(c.y1, c.x1, c.y2, c.x2)
}

// Each sixth of the height takes one RGB channel from zero to one or
// back again. Mirror the easing where a channel is decreasing.
fn phase(y: f32, curve: CubicBezier) -> f32 {
    let position = y.clamp(0., 1.) * 6.;
    let sector = position.floor();
    let t = position - sector;
    let offset = if sector as u32 % 2 == 0 {
        curve.eval(t)
    } else {
        1. - curve.eval(1. - t)
    };
    (sector + offset) / 6.
}

fn shade(x: f32, curve: CubicBezier) -> f32 {
    let half = if x >= 0.5 { 1. } else { 0. };
    (half + curve.eval(x * 2. - half)) * 0.5
}

impl Spectrum {
    pub(super) fn at(x: f32, y: f32) -> Self {
        Self {
            // Keep the bottom row distinct from the wrapped red at the top.
            hue: (phase(y, HUE) * 360.).min(360. - 60. / 255.),
            light: 1. - shade(x, SHADE),
            saturation: 1.,
        }
    }

    pub(super) fn cursor(self) -> (f32, f32) {
        (
            shade(1. - self.light, inverse(SHADE)),
            phase(self.hue / 360., inverse(HUE)),
        )
    }
}

/// Copy once on first use in a software picker. Canvas uses the exact
/// immutable texels that Rune samples on the GPU and fallback paths.
#[super::wasm_bindgen]
pub fn spectrum_pixels() -> Vec<u8> {
    PLANE.with(|pixels| pixels.rgba())
}

fn texture() -> Pixels {
    // Sample both endpoints and every primary exactly. Solve the curves
    // per column/row only, then reuse the image through every drag and resize.
    const W: usize = 257;
    const H: usize = 385;
    let lights: [f32; W] = std::array::from_fn(|x| 1. - shade(x as f32 / (W - 1) as f32, SHADE));
    let mut bytes = Vec::with_capacity(W * H * 4);
    for y in 0..H {
        let hue = Spectrum::at(0.5, y as f32 / (H - 1) as f32).hue;
        let channels = Hsv::new(hue, 1., 1.).to_srgb8();
        for light in lights {
            let chroma = 2. * light.min(1. - light);
            let offset = (light - chroma * 0.5) * 255.;
            bytes.extend(channels.map(|c| (offset + c as f32 * chroma + 0.5) as u8));
            bytes.push(255);
        }
    }
    Pixels::from_rgba(W as u32, H as u32, bytes)
}

thread_local! {
    pub(super) static PLANE: Pixels = texture();
}

// Keep white and black exact for hex input and output.
#[rustfmt::skip]
pub(super) const GRID: [[u32; 12]; 10] = [

    [0xffffff, 0xebebeb, 0xd6d6d6, 0xc2c2c2, 0xadadad, 0x999999, 0x858585, 0x707070, 0x5c5c5c, 0x474747, 0x333333, 0x000000],
    [0x00374a, 0x011d57, 0x11053b, 0x2e063d, 0x3c071b, 0x5c0701, 0x5a1c00, 0x583300, 0x563d00, 0x666100, 0x4f5504, 0x263e0f],
    [0x004d65, 0x012f7b, 0x1a0a52, 0x450d59, 0x551029, 0x831100, 0x7b2900, 0x7a4a00, 0x785800, 0x8d8602, 0x6f760a, 0x38571a],
    [0x016e8f, 0x0042a9, 0x2c0977, 0x61187c, 0x791a3d, 0xb51a00, 0xad3e00, 0xa96800, 0xa67b01, 0xc4bc00, 0x9ba50e, 0x4e7a27],
    [0x008cb4, 0x0056d6, 0x371a94, 0x7a219e, 0x99244f, 0xe22400, 0xda5100, 0xd38301, 0xd19d01, 0xf5ec00, 0xc3d117, 0x669d34],
    [0x00a1d8, 0x0061fd, 0x4d22b2, 0x982abc, 0xb92d5d, 0xff4015, 0xff6a00, 0xffab01, 0xfcc700, 0xfefb41, 0xd9ec37, 0x76bb40],
    [0x01c7fc, 0x3a87fd, 0x5e30eb, 0xbe38f3, 0xe63b7a, 0xfe6250, 0xfe8648, 0xfeb43f, 0xfecb3e, 0xfff76b, 0xe4ef65, 0x96d35f],
    [0x52d6fc, 0x74a7ff, 0x864ffd, 0xd357fe, 0xee719e, 0xff8c82, 0xfea57d, 0xfec777, 0xfed977, 0xfff994, 0xeaf28f, 0xb1dd8b],
    [0x93e3fc, 0xa7c6ff, 0xb18cfe, 0xe292fe, 0xf4a4c0, 0xffb5af, 0xffc5ab, 0xfed9a8, 0xfde4a8, 0xfffbb9, 0xf1f7b7, 0xcde8b5],
    [0xcbf0ff, 0xd2e2fe, 0xd8c9fe, 0xefcafe, 0xf9d3e0, 0xffdad8, 0xffe2d6, 0xfeecd4, 0xfef1d5, 0xfdfbdd, 0xf6fadb, 0xdeeed4],
];
