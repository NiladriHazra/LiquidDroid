//! Continuous reflection response shared by the Windows button and the isolated measurement
//! harness. One sample per light sample, one FFI call per input update.
use std::hint::black_box;
use std::time::Instant;

// Explicit opt-in keeps ordinary launches free of DLL loading and FFI overhead.
// This bit publishes no data. The DLL itself is initialized once by runtime().
#[cfg(feature = "blood")]
static BLOOD_ENABLED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

pub(crate) fn using_blood() -> bool {
    #[cfg(feature = "blood")]
    return BLOOD_ENABLED.load(std::sync::atomic::Ordering::Relaxed);
    #[cfg(not(feature = "blood"))]
    false
}

pub(crate) fn enable_blood() -> Result<(), String> {
    #[cfg(feature = "blood")]
    {
        let mut row = [-1.; 3];
        if !from_blood(1., &mut row) || row != [0.5, 1., 0.5] {
            return Err("Could not verify the bundled Blood library. Extract the full package or launch without --blood.".into());
        }
        BLOOD_ENABLED.store(true, std::sync::atomic::Ordering::Relaxed);
        Ok(())
    }
    #[cfg(not(feature = "blood"))]
    Err("This executable was built without Blood support.".into())
}

#[inline]
fn rust(cursor: f32, out: &mut [f32]) {
    for (i, v) in out.iter_mut().enumerate() {
        let distance = (cursor - i as f32).abs();
        let t = (1. - distance * 0.5).max(0.);
        *v = t * t * (3. - 2. * t);
    }
}

#[cfg(feature = "blood")]
type Row = unsafe extern "C" fn(f32, *mut f32, usize) -> i32;

#[cfg(all(windows, feature = "blood"))]
fn runtime() -> Option<Row> {
    use std::sync::OnceLock;
    use windows::{
        Win32::System::LibraryLoader::*,
        core::{HSTRING, s},
    };
    static API: OnceLock<Option<Row>> = OnceLock::new();
    *API.get_or_init(|| {
        // Resolve only the library next to this executable. Do not search the
        // process working directory or PATH. Hold it for the lifetime of API.
        let path = std::env::current_exe()
            .ok()?
            .with_file_name("liquid_motion.dll");
        let absolute = HSTRING::from(path.as_os_str());
        // SAFETY: full path to our packaged module, no borrowed handle survives
        // unloading. The versioned export's C prototype is checked in build.rs.
        unsafe {
            let lib = LoadLibraryExW(
                &absolute,
                None,
                LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32,
            )
            .ok()?;
            let proc = GetProcAddress(lib, s!("liquid_sheen_v1"))?;
            Some(std::mem::transmute::<
                unsafe extern "system" fn() -> isize,
                Row,
            >(proc))
        }
    })
}
#[cfg(all(not(windows), feature = "blood"))]
fn runtime() -> Option<Row> {
    unsafe extern "C" {
        fn liquid_sheen_v1(cursor: f32, out: *mut f32, len: usize) -> i32;
    }
    Some(liquid_sheen_v1)
}

#[cfg(feature = "blood")]
fn from_blood(cursor: f32, out: &mut [f32]) -> bool {
    let Some(row) = runtime() else {
        return false;
    };
    // SAFETY: the compiled package receives only a finite scalar and an
    // exclusive, contiguous, live slice. It stores no references across calls.
    unsafe { row(cursor, out.as_mut_ptr(), out.len()) == 1 }
}

#[inline]
pub(crate) fn envelope(cursor: f32, out: &mut [f32]) {
    if !cursor.is_finite() || out.is_empty() {
        out.fill(0.);
        return;
    }
    #[cfg(feature = "blood")]
    if using_blood() && out.len() <= 64 && from_blood(cursor, out) {
        return;
    }
    rust(cursor, out);
}

// Compare the same row of ten light samples. Include all FFI/runtime costs, alternate
// order each round and keep the cursor trace and allocation outside the timer.
pub(crate) fn benchmark(path: Option<&String>) -> Result<(), String> {
    enable_blood()?;
    debug_assert!(using_blood());
    let trace: Vec<f32> = (0..4096)
        .map(|i| (((i as f32) * 0.013).sin() * 6.) + 4.5)
        .collect();
    let mut expected = [0.; 10];
    let mut actual = [0.; 10];
    let mut max_error = 0f32;
    for &x in &trace {
        rust(x, &mut expected);
        envelope(x, &mut actual);
        for (a, b) in actual.into_iter().zip(expected) {
            max_error = max_error.max((a - b).abs());
            if !(0.0..=1.0).contains(&a) || max_error > 1e-6 {
                return Err("Motion parity mismatch".into());
            }
        }
    }
    fn time(trace: &[f32], f: impl Fn(f32, &mut [f32])) -> f64 {
        let mut row = [0.; 10];
        let start = Instant::now();
        for _ in 0..20 {
            for &x in trace {
                f(black_box(x), black_box(&mut row));
                black_box(row);
            }
        }
        start.elapsed().as_secs_f64() * 1e9 / (20 * trace.len()) as f64
    }
    let mut ns = [Vec::new(), Vec::new()];
    for round in 0..24 {
        for pass in 0..2 {
            let i = (round + pass) % 2;
            let sample = if i == 0 {
                time(&trace, rust)
            } else {
                time(&trace, envelope)
            };
            if round >= 4 {
                ns[i].push(sample)
            }
        }
    }
    let mut report = format!(
        "{} {}. 10 samples, 4096 positions, 20 sweeps per trial, 4 warmups, 20 paired trials. Max absolute difference {max_error:.9}.\n",
        std::env::consts::OS,
        std::env::consts::ARCH
    );
    for (name, mut samples) in ["Rust", "Blood via C ABI"].into_iter().zip(ns) {
        let raw = format!("{samples:.3?}");
        samples.sort_by(f64::total_cmp);
        let median = (samples[9] + samples[10]) / 2.;
        report.push_str(&format!(
            "{name}: median {median:.2} ns/row, p95 {:.2} ns/row\n{raw}\n",
            samples[18]
        ));
    }
    print!("{report}");
    if let Some(file) = path {
        std::fs::write(file, report).map_err(|e| e.to_string())?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn envelope_is_continuous_bounded_and_symmetric() {
        let mut prev = 1.;
        let mut result = [0.; 9];
        for i in 0..8193 {
            let d = i as f32 / 4096.;
            envelope(d, &mut result);
            assert!((result[0] - prev).abs() < 0.0002);
            assert!(result[0] <= prev + 1e-7);
            assert!((result[0] + result[2] - 1.).abs() < 1e-6);
            assert!(result.iter().all(|v| (0.0..=1.0).contains(v)));
            let mut reference = [0.; 9];
            rust(d, &mut reference);
            for (a, b) in result.iter().zip(reference) {
                assert!((a - b).abs() < 1e-6);
            }
            prev = result[0];
        }
        assert_eq!(prev, 0.);
        for d in [f32::NAN, f32::INFINITY, -8., 100.] {
            envelope(d, &mut result);
            assert_eq!(result, [0.; 9]);
        }
        envelope(0., &mut []);
        let mut many = [-1.; 65];
        envelope(32., &mut many);
        assert_eq!(many[32], 1.);
        assert_eq!(many[0], 0.);
    }
    #[cfg(feature = "blood")]
    #[test]
    fn required_library_is_really_executed() {
        let mut row = [-1.; 4];
        assert!(from_blood(1., &mut row));
        assert_eq!(row, [0.5, 1., 0.5, 0.]);
    }
}
