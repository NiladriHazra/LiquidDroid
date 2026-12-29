//! LiquidDroid optical profile, GPL-3.0-only. Derived from the project's
//! Android Optics.kt. One texture per display scale, never a repaint loop.
use std::sync::OnceLock;
use windows::Win32::System::LibraryLoader::*;
use windows::core::{HSTRING, s};

const N: usize = 257;
type Table = [f32; 4 * N];

fn rust_profile() -> Table {
    let bell = |x: f32| (1. - x * x).clamp(0., 1.).powi(2);
    let mut out = [0.; 4 * N];
    for (i, p) in out.chunks_exact_mut(4).enumerate() {
        let z = i as f32 / (N - 1) as f32;
        let u = 1. - z;
        p.copy_from_slice(&[
            u * u / (2. - u * u),
            bell((z - 0.058) * 8.5),
            bell((z - 0.24) * 4.2),
            bell((z - 0.52) * 2.1),
        ]);
    }
    out
}

fn blood_profile() -> Option<Table> {
    let path = std::env::current_exe()
        .ok()?
        .with_file_name("liquid_motion.dll");
    let path = HSTRING::from(path.as_os_str());
    let mut out = [0.; 4 * N];
    // The build verifies the exported C signature. Resolve only our own
    // adjacent DLL and system dependencies. Its pointer stays local.
    let ok = unsafe {
        let module = LoadLibraryExW(
            &path,
            None,
            LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32,
        )
        .ok()?;
        let api = GetProcAddress(module, s!("liquid_optics_v1"))?;
        let f = std::mem::transmute::<
            unsafe extern "system" fn() -> isize,
            unsafe extern "C" fn(*mut f32, usize) -> i32,
        >(api);
        f(out.as_mut_ptr(), out.len()) == 1
    };
    (ok && out
        .iter()
        .zip(rust_profile())
        .all(|(&a, b)| (a - b).abs() < 0.00001))
    .then_some(out)
}
fn table() -> &'static (Table, bool) {
    static PROFILE: OnceLock<(Table, bool)> = OnceLock::new();
    PROFILE.get_or_init(|| {
        blood_profile()
            .map(|v| (v, true))
            .unwrap_or_else(|| (rust_profile(), false))
    })
}
pub fn blood() -> bool {
    table().1
}
fn sample(z: f32) -> [f32; 4] {
    let t = z.clamp(0., 1.) * 256.;
    let i = (t as usize).min(255);
    let map = &table().0;
    std::array::from_fn(|k| map[i * 4 + k] + (map[i * 4 + k + 4] - map[i * 4 + k]) * (t - i as f32))
}

// A local signed distance field supplies normals, directional return,
// shadow just inside the bevel and a wider secondary caustic. Each
// channel is premultiplied. Leave all pixels under the text untouched.
pub fn edge(w: u32, h: u32, r: f32, dpi: f32) -> Vec<u8> {
    let mut out = vec![0u8; (w * h * 4) as usize];
    let (a, b) = (w as f32 * 0.5, h as f32 * 0.5);
    let r = r.min(a.min(b));
    let band = (12. * dpi).min(r * 0.9).max(1.);
    for (i, p) in out.chunks_exact_mut(4).enumerate() {
        let (x, y) = (
            (i as u32 % w) as f32 + 0.5 - a,
            (i as u32 / w) as f32 + 0.5 - b,
        );
        let (u, v) = (x.abs() - a + r, y.abs() - b + r);
        if u.max(v) < r - band - 1. {
            continue;
        }
        let len = (u.max(0.).powi(2) + v.max(0.).powi(2)).sqrt().max(0.0001);
        let d = r - len;
        if d < -0.5 || d >= band {
            continue;
        }
        let (nx, ny) = (u.max(0.) * x.signum() / len, v.max(0.) * y.signum() / len);
        let k = -0.49 * nx - 0.87 * ny;
        let [lip, key, shade, bounce] = sample(d / band);
        let light = (0.08 + 0.87 * k.powi(4) + 0.10 * ny.abs()) * (0.58 * key + 0.34 * lip)
            + 0.16 * (-k).max(0.) * bounce;
        let ink = 0.19 * shade * (1. - 0.7 * k.max(0.)) + 0.08 * lip;
        let aa = (d + 0.5).clamp(0., 1.);
        let weight = light * (1. - ink);
        for (c, tint) in p.iter_mut().zip([1., 0.985, 0.945]) {
            *c = (255. * aa * weight * tint).round() as u8;
        }
        p[3] = (255. * aa * (ink + weight)).round() as u8;
    }
    out
}
#[test]
fn liquid_bevel_does_not_wash_out_content() {
    for dpi in [1., 1.25, 1.5, 2., 3.] {
        let n = (54. * dpi) as u32;
        let image = edge(n, n, n as f32 / 2., dpi);
        let px = |x: u32, y: u32| image[((y * n + x) * 4 + 3) as usize];
        assert!(px(n / 2, (dpi * 0.5) as u32) > 80);
        assert_eq!(px(n / 2, n / 2), 0);
        assert_eq!(px(0, 0), 0);
        assert!(
            image
                .chunks_exact(4)
                .all(|p| p[0] <= p[3] && p[1] <= p[3] && p[2] <= p[3])
        );
    }
}

// Static, app-owned image material. Live backdrops stay in the compositor.
// Only a narrow perimeter is sampled. Share one image per monitor and reuse
// the texture across every frame of a move, expansion or collapse.
use crate::Bitmap;
use smooth_shapes::Rect;
use std::rc::Rc;
pub fn refract(
    wall: &Bitmap,
    screen: (f32, f32),
    r: Rect,
    radius: f32,
    scale: f32,
) -> Option<Rc<Bitmap>> {
    let (w, h) = (r.w.round() as usize, r.h.round() as usize);
    if w < 2
        || h < 2
        || w > 4096
        || h > 4096
        || w * h > 2_000_000
        || screen.0 <= 0.
        || screen.1 <= 0.
        || wall.w == 0
        || wall.h == 0
    {
        return None;
    }
    let (a, b) = (r.w * 0.5, r.h * 0.5);
    let radius = radius.min(a.min(b));
    let band = (14. * scale).min(0.84 * radius).max(1.);
    let mut data = vec![0u8; w * h * 4];
    let get = |x: f32, y: f32, k: usize| {
        let u = (x / screen.0 * wall.w as f32 - 0.5).clamp(0., (wall.w - 1) as f32);
        let v = (y / screen.1 * wall.h as f32 - 0.5).clamp(0., (wall.h - 1) as f32);
        let row = |y: u32| {
            let start = y as usize * wall.w as usize;
            let c = |x: u32| wall.bgra[(start + x as usize) * 4 + k] as f32;
            let x = u as u32;
            c(x) + (c((x + 1).min(wall.w - 1)) - c(x)) * u.fract()
        };
        let y = v as u32;
        row(y) + (row((y + 1).min(wall.h - 1)) - row(y)) * v.fract()
    };
    for j in 0..h {
        let y = j as f32 + 0.5 - b;
        let t = (y.abs() - b + radius).max(0.);
        let mut i = 0;
        while i < w {
            let x = i as f32 + 0.5 - a;
            let q = (x.abs() - a + radius).max(0.);
            if q == 0. && t < radius - band && x < 0. {
                i = ((r.w - radius).floor() as usize).max(i + 1);
                continue;
            }
            let len = (q * q + t * t).sqrt().max(0.001);
            let d = radius - len;
            if (-0.5..band).contains(&d) {
                let normal = (x.signum() * q / len, y.signum() * t / len);
                let lip = sample(d / band)[0];
                let alpha = (lip * 2.6).min(1.) * (d + 0.5).clamp(0., 1.);
                let n = (j * w + i) * 4;
                for k in 0..3 {
                    // Caustic and sub-pixel spectral split use the same normal.
                    let shift = (11.4 + (k as f32 - 1.) * 0.62) * scale * lip;
                    let sx = r.x + a + x * 0.982 - normal.0 * shift;
                    let sy = r.y + b + y * 0.982 - normal.1 * shift;
                    data[n + k] = (get(sx, sy, k) * alpha).round() as u8;
                }
                data[n + 3] = (255. * alpha).round() as u8;
            }
            i += 1;
        }
    }
    Some(Bitmap::new(w as u32, h as u32, data))
}

#[test]
fn liquid_edge_moves_real_source_details_without_filling_the_center() {
    let mut data = vec![255; 200 * 100 * 4];
    data[..27 * 200 * 4].fill(0);
    let wall = Bitmap::new(200, 100, data);
    let r = smooth_shapes::rect(20., 20., 160., 60.);
    let lens = refract(&wall, (200., 100.), r, 22., 1.).unwrap();
    assert!(lens.bgra[80 * 4] > 180);
    assert_eq!(lens.bgra[4 * (30 * 160 + 80) + 3], 0);
}
