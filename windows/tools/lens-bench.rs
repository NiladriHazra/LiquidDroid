//! Private developer benchmark. Never reads screen pixels or sends native input.
//! Include as a test module so it runs against the exact production renderer.
use crate::lens::{HEIGHT, Sample, WIDTH};
use std::{hint::black_box, time::Instant};

#[test]
#[ignore = "run with cargo test --release --locked trace_lens -- --ignored --nocapture"]
fn trace_lens() {
    let mut pixels = vec![0; WIDTH * HEIGHT * 4];
    for (i, p) in pixels.as_chunks_mut::<4>().0.iter_mut().enumerate() {
        p[0] = (i / WIDTH * 3) as u8;
        p[1] = (i % WIDTH / 3) as u8;
        p[2] = if (i % WIDTH / 24).is_multiple_of(2) {
            233
        } else {
            14
        };
    }
    let mut lens = Sample::new(pixels);
    for (w, h) in [(550, 84), (825, 126), (1100, 168)] {
        let (mut input, mut paint) = (Vec::new(), Vec::new());
        for i in 0..260 {
            let now = i as f64 / 60.;
            let point = Some(((i as f32 * 0.05).sin() * 0.38 + 0.5, 0.41));
            let start = Instant::now();
            if i % 30 == 0 {
                lens.select(now, i % 60 == 0, true);
            }
            lens.interact(now, point, i % 30 < 12, true);
            let a = start.elapsed();
            let start = Instant::now();
            black_box(lens.paint(now, w, h, i % 30 < 12));
            let b = start.elapsed();
            if i >= 20 {
                input.push(a.as_nanos());
                paint.push(b.as_nanos());
            }
        }
        for (phase, mut times) in [("input", input), ("paint", paint)] {
            times.sort_unstable();
            println!(
                "{w}x{h} {phase} n={} ns p50={} p95={} max={}",
                times.len(),
                times[119],
                times[227],
                times[239]
            );
        }
        assert!(!lens.moving(12.));
    }
}
