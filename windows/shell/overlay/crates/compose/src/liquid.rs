//! LiquidDroid optical profile, GPL-3.0-only. Derived from the project's
//! Android Optics.kt. One texture per display scale, never a repaint loop.
use std::sync::OnceLock;
use windows::core::{s, HSTRING};
use windows::Win32::System::LibraryLoader::*;

const N: usize = 257;
type Table = [f32; 4 * N];

fn rust_profile() -> Table {
    let bell = |x: f32| (1. - x * x).clamp(0., 1.).powi(2);
    let mut out = [0.; 4 * N];
    for (i, p) in out.chunks_exact_mut(4).enumerate() {
        let z = i as f32 / (N - 1) as f32;
        let u = 1. - z;
        p.copy_from_slice(&[
            u * u / (1. + (1. - u * u).sqrt()),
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
pub(crate) fn sample(z: f32) -> [f32; 4] {
    let t = z.clamp(0., 1.) * 256.;
    let i = (t as usize).min(255);
    let map = &table().0;
    let mut out: [f32; 4] = std::array::from_fn(|k| {
        map[i * 4 + k] + (map[i * 4 + k + 4] - map[i * 4 + k]) * (t - i as f32)
    });
    // The slope at the outermost pixel is singular. Linear interpolation
    // would over-bend high DPI pixels at grazing incidence.
    if i < 4 {
        let v = 1. - t / 256.;
        out[0] = v * v / (1. + (1. - v * v).sqrt());
    }
    out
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
        // On a diagonal both axes can be inside the straight cutoff
        // while the length of the vector still intersects the curved lip.
        if u.min(v) <= 0. && u.max(v) < r - band - 1. {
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
        let reflect = crate::material::gloss(d / dpi, ny.abs(), (nx.abs() + ny.abs()) / dpi);
        let light = reflect * 0.34
            + (0.075 + 0.83 * k.powi(4) + 0.08 * ny.abs()) * (0.23 * key + 0.14 * lip)
            + 0.047 * (-k).max(0.) * bounce;
        let ink = 0.056 * shade * (1. - 0.70 * k.max(0.)) + 0.020 * lip;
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
        assert!(image
            .chunks_exact(4)
            .all(|p| p[0] <= p[3] && p[1] <= p[3] && p[2] <= p[3]));
    }
}

#[test]
fn liquid_bevel_does_not_cut_a_square_into_a_broad_corner() {
    let w = 400;
    for dpi in [1., 1.25, 1.5, 2.] {
        let r = 32. * dpi;
        let edge = edge(w, w, r, dpi);
        let x = ((32. - 31.3 / 2_f32.sqrt()) * dpi) as usize;
        let at = (x * w as usize + x) * 4;
        // This is precisely the diagonal excluded by the old axial shortcut.
        assert!(edge[at + 3] > 10, "diagonal at {dpi}x");
    }
}
