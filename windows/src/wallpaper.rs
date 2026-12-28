//! Original layered, folded-light wallpapers. No desktop capture or external artwork.
use tiny_skia::Pixmap;
pub const NAMES: [&str; 3] = ["Tidal", "Saffron", "Iris"];
const COLORS: [[[f32; 3]; 7]; 3] = [
    [
        [13., 36., 100.],
        [29., 108., 198.],
        [107., 222., 249.],
        [211., 246., 250.],
        [5., 12., 55.],
        [14., 76., 185.],
        [34., 158., 224.],
    ],
    [
        [77., 23., 74.],
        [203., 60., 90.],
        [254., 152., 93.],
        [255., 230., 166.],
        [61., 13., 61.],
        [151., 29., 85.],
        [236., 75., 68.],
    ],
    [
        [31., 18., 82.],
        [99., 67., 199.],
        [188., 157., 255.],
        [255., 223., 249.],
        [23., 10., 64.],
        [72., 43., 166.],
        [135., 94., 244.],
    ],
];
fn mix(a: [f32; 3], b: [f32; 3], t: f32) -> [f32; 3] {
    let s = t.clamp(0., 1.);
    std::array::from_fn(|i| a[i] + s * (b[i] - a[i]))
}
pub fn color(index: usize, x: f32, y: f32, soft: f32) -> [f32; 3] {
    let [sky, mid, mist, ice, night, deep, blue] = COLORS[index];
    let u = if index == 1 { 1. - x } else { x };
    let v = y + 0.05 * (u * 4.5 + index as f32).sin();
    let mut c = mix(sky, mid, 0.27 + 0.62 * u + v);
    c = mix(c, mist, 0.93 - ((v - 0.4) * 2.).abs() + 0.32 * u);
    let roll = (u * 4.9 - 0.8).sin();
    let crest = 0.43 + 0.26 * roll - 0.14 * u;
    let ridge = 0.56 + 0.25 * (u * 5.1 + 0.66).sin();
    let near = 0.91 + 0.18 * (u * 6.2 - 0.8).sin() - 0.39 * u;
    let back = 0.33 + 0.29 * (u * 3.9 - 1.9).sin();
    for (line, edge, body, shade, width) in [
        (back, ice, mist, mid, 0.15),
        (crest, ice, blue, sky, 0.20),
        (ridge, mid, deep, night, 0.13),
        (near, mist, blue, sky, 0.17),
        (near + 0.16 + 0.1 * roll, blue, deep, night, 0.16),
    ] {
        let d = v - line;
        let glow = (1. - (d / 0.14).abs()).max(0.);
        c = mix(c, edge, glow * glow * 0.45);
        let mut band = mix(edge, body, (d / width).max(0.).sqrt());
        band = mix(band, shade, d / (width * 2.3) + u * 0.21);
        c = mix(c, band, d / soft + 0.5);
    }
    mix(
        c,
        ice,
        (1. - (u * 2.5 - 1.68).abs() - (v * 2.6 - 0.37).abs()).max(0.) * 0.21,
    )
}
pub fn render(index: usize, w: u32, h: u32) -> Pixmap {
    let mut p = Pixmap::new(w, h).unwrap();
    let mut seed = 17u32;
    for (n, px) in p.data_mut().as_chunks_mut::<4>().0.iter_mut().enumerate() {
        let c = color(
            index,
            (n % w as usize) as f32 / w as f32,
            (n / w as usize) as f32 / h as f32,
            1.25 / h as f32,
        );
        seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
        let noise = (seed >> 24) as f32 / 72. - 1.8;
        for i in 0..3 {
            px[i] = (c[i] + noise) as u8;
        }
        px[3] = 255;
    }
    p
}
