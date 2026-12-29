//! Compare the real Android Rune spring with two dynamic library calls.
mod engine;
use engine::{Input, Spring};
use std::{ffi::c_void, hint::black_box, time::Instant};

const WARMUPS: usize = 6;
const TRIALS: usize = 24;
const UPDATES: usize = 100_000;
const NAMES: [&str; 3] = ["rust", "rust_abi", "blood_abi"];

#[repr(C)]
#[derive(Default)]
struct BloodState {
    x: f64,
    velocity: f64,
    target: f64,
}

#[repr(C)]
#[derive(Default)]
struct Timespec {
    seconds: i64,
    nanos: i64,
}

unsafe extern "C" {
    fn clock_gettime(clock: i32, out: *mut Timespec) -> i32;
    fn ld_rust_new() -> *mut c_void;
    fn ld_rust_drop(state: *mut c_void);
    fn ld_rust_spring_v1(
        state: *mut c_void,
        action: i32,
        target: f32,
        speed: f32,
        seconds: f64,
        response: f64,
        out: *mut f32,
        len: usize,
    ) -> i32;
    fn ld_blood_spring_v1(
        state: *mut BloodState,
        action: i32,
        target: f32,
        speed: f32,
        seconds: f64,
        response: f64,
        out: *mut f32,
        len: usize,
    ) -> i32;
}

fn cpu_ns() -> i64 {
    #[cfg(target_os = "macos")]
    const THREAD_CPU: i32 = 16;
    #[cfg(any(target_os = "android", target_os = "linux"))]
    const THREAD_CPU: i32 = 3;
    let mut t = Timespec::default();
    // CLOCK_THREAD_CPUTIME_ID, 64-bit targets only.
    assert_eq!(unsafe { clock_gettime(THREAD_CPU, &mut t) }, 0);
    t.seconds * 1_000_000_000 + t.nanos
}

struct Engines {
    local: Spring,
    shared: *mut c_void,
    blood: BloodState,
}

impl Drop for Engines {
    fn drop(&mut self) {
        unsafe { ld_rust_drop(self.shared) }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
struct Output {
    status: i32,
    pair: [f32; 2],
}

impl Engines {
    fn new() -> Self {
        let shared = unsafe { ld_rust_new() };
        assert!(!shared.is_null());
        Self {
            local: Spring::at(0.),
            shared,
            blood: BloodState::default(),
        }
    }

    #[inline]
    fn update<const KIND: usize>(&mut self, i: Input) -> Output {
        let mut pair = [0.; 2];
        // Both shared libraries receive disjoint live state and two output floats.
        let status = match KIND {
            0 => engine::step(&mut self.local, i, &mut pair),
            1 => unsafe {
                ld_rust_spring_v1(
                    self.shared,
                    i.action,
                    i.target,
                    i.speed,
                    i.seconds,
                    i.response,
                    pair.as_mut_ptr(),
                    pair.len(),
                )
            },
            2 => unsafe {
                ld_blood_spring_v1(
                    &mut self.blood,
                    i.action,
                    i.target,
                    i.speed,
                    i.seconds,
                    i.response,
                    pair.as_mut_ptr(),
                    pair.len(),
                )
            },
            _ => unreachable!(),
        };
        assert!(matches!(status, 1 | 2), "bad return or FFI trap");
        Output { status, pair }
    }
}

fn traces(hz: usize) -> (Vec<Input>, Vec<Input>, Vec<Input>) {
    let tick = Input {
        action: 0,
        target: 0.,
        speed: 0.,
        seconds: 1. / hz as f64,
        response: 0.225,
    };
    let snap = Input {
        action: 3,
        seconds: 0.,
        ..tick
    };
    let aim = |target| Input {
        action: 1,
        target,
        ..tick
    };
    let mut motion = vec![snap, aim(96.)];
    motion.extend(vec![tick; hz / 12]);
    motion.push(aim(-72.)); // Reverse before arrival. Existing velocity must survive.
    motion.push(Input {
        seconds: 3. * tick.seconds,
        ..tick
    });
    motion.extend(vec![tick; hz / 20]);
    motion.push(Input {
        action: 2,
        target: 42.,
        speed: -830.,
        ..tick
    });
    motion.push(Input {
        seconds: 5. * tick.seconds,
        ..tick
    });
    // Stop the motion slice on the actual production transition to idle.
    let mut s = Spring::at(0.);
    for &i in &motion {
        engine::step(&mut s, i, &mut [0.; 2]);
    }
    assert!(s.active());
    while s.active() {
        assert!(motion.len() < 2 * hz, "spring failed to settle");
        motion.push(tick);
        engine::step(&mut s, tick, &mut [0.; 2]);
    }
    let idle = vec![tick; hz];
    let edges = vec![
        Input {
            action: 2,
            speed: 9000.,
            seconds: 0.,
            ..aim(-5.)
        },
        Input {
            response: 0.01,
            ..tick
        },
        Input {
            response: 5.,
            ..tick
        },
        Input {
            target: f32::NAN,
            seconds: f64::NAN,
            ..aim(0.)
        },
        Input {
            action: 2,
            speed: -9000.,
            ..aim(7.)
        },
        Input {
            action: 2,
            speed: f32::INFINITY,
            seconds: -1.,
            ..aim(8.)
        },
        Input {
            seconds: 2.1,
            ..tick
        },
        Input {
            response: 0.,
            ..aim(12.)
        },
        Input {
            response: f64::NAN,
            ..aim(13.)
        },
        aim(90.),
        Input {
            target: 28.,
            ..snap
        },
        tick,
    ];
    (motion, idle, edges)
}

fn verify(hz: usize, motion: &[Input], idle: &[Input], edges: &[Input]) {
    let mut engines = Engines::new();
    let mut max_error = [0f32; 2];
    let mut mismatches = [0; 2];
    for (frame, &i) in motion.iter().chain(idle).chain(edges).enumerate() {
        let expected = engines.update::<0>(i);
        let abi = engines.update::<1>(i);
        let blood = engines.update::<2>(i);
        assert_eq!(
            expected, abi,
            "Rust shared library mismatch at {hz} Hz frame {frame}"
        );
        assert_eq!(
            blood.status, expected.status,
            "activity mismatch at {hz} Hz frame {frame}"
        );
        if (motion.len() - 1..motion.len() + idle.len()).contains(&frame) {
            assert_eq!(
                expected,
                Output {
                    status: 1,
                    pair: [42., 0.]
                }
            );
        }
        for k in 0..2 {
            let err = (expected.pair[k] - blood.pair[k]).abs();
            assert!(
                err.is_finite() && err <= 1e-5,
                "output mismatch at {hz} Hz frame {frame}: {expected:?} {blood:?}"
            );
            mismatches[k] += usize::from(expected.pair[k].to_bits() != blood.pair[k].to_bits());
            max_error[k] = max_error[k].max(err);
        }
    }
    println!(
        "trace hz={hz} motion={} idle={} edges={} max_error={max_error:?} bit_differences={mismatches:?}",
        motion.len(),
        idle.len(),
        edges.len()
    );
}

fn trial<const KIND: usize>(frames: &[Input]) -> (f64, f64) {
    let mut state = Engines::new(); // All initialization and destruction outside timing.
    // The last motion sample ended at 42. Start idle at that exact state.
    // Motion starts with a reset and is independent of the previous sample.
    let settled = state.update::<KIND>(Input {
        action: 3,
        target: 42.,
        speed: 0.,
        seconds: 0.,
        response: 0.225,
    });
    assert_eq!(settled.pair, [42., 0.]);
    assert_eq!(settled.status, 1);
    let loops = UPDATES.div_ceil(frames.len());
    let updates = (loops * frames.len()) as f64;
    let wall = Instant::now();
    let start = cpu_ns();
    for _ in 0..loops {
        for &i in frames {
            black_box(state.update::<KIND>(black_box(i)));
        }
    }
    let cpu = cpu_ns() - start;
    let elapsed = wall.elapsed().as_nanos();
    (cpu as f64 / updates, elapsed as f64 / updates)
}

fn measure(hz: usize, label: &str, frames: &[Input]) {
    let mut results = [[(0., 0.); TRIALS]; 3];
    // All six orderings per block, each implementation first and last equally often.
    let orders = [
        [0, 1, 2],
        [2, 1, 0],
        [1, 2, 0],
        [0, 2, 1],
        [2, 0, 1],
        [1, 0, 2],
    ];
    for n in 0..WARMUPS + TRIALS {
        for kind in orders[n % orders.len()] {
            let sample = match kind {
                0 => trial::<0>(frames),
                1 => trial::<1>(frames),
                _ => trial::<2>(frames),
            };
            if n >= WARMUPS {
                results[kind][n - WARMUPS] = sample;
            }
        }
    }
    for (name, rows) in NAMES.into_iter().zip(results) {
        for (n, (cpu, wall)) in rows.iter().enumerate() {
            println!("sample,{hz},{label},{name},{n},{cpu:.6},{wall:.6}");
        }
        let stats = |mut x: [f64; TRIALS]| {
            x.sort_by(f64::total_cmp);
            (
                (x[TRIALS / 2 - 1] + x[TRIALS / 2]) * 0.5,
                x[(TRIALS * 95 - 1) / 100],
            )
        };
        let (cpu, cp95) = stats(rows.map(|r| r.0));
        let (wall, wp95) = stats(rows.map(|r| r.1));
        println!("summary,{hz},{label},{name},{cpu:.3},{cp95:.3},{wall:.3},{wp95:.3}");
    }
}

fn main() {
    assert_eq!(std::mem::size_of::<usize>(), 8);
    println!(
        "platform={} arch={} warmups={WARMUPS} trials={TRIALS} min_updates={UPDATES}",
        std::env::consts::OS,
        std::env::consts::ARCH
    );
    let runs = [60, 120].map(|hz| (hz, traces(hz)));
    for (hz, (motion, idle, edges)) in &runs {
        verify(*hz, motion, idle, edges);
    }
    for (hz, (motion, idle, _)) in &runs {
        measure(*hz, "motion", motion);
        measure(*hz, "idle", idle);
    }
}
