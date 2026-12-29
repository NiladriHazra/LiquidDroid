use crate::{
    backdrop::Session,
    fixture::{self, Fixture},
    session::{Restore, Target},
    timing::percentiles,
};
use std::{fmt::Write, fs, time::Instant};
use windows::{
    Win32::{
        Graphics::Dwm::*,
        System::Threading::{GetCurrentProcess, GetProcessHandleCount},
        UI::WindowsAndMessaging::GetPropW,
    },
    core::w,
};

const AUTO: i32 = DWMSBT_AUTO.0;
const MICA: i32 = DWMSBT_MAINWINDOW.0;
const ALT: i32 = DWMSBT_TABBEDWINDOW.0;
const ACRYLIC: i32 = DWMSBT_TRANSIENTWINDOW.0;
const MATERIALS: [(&str, i32); 3] = [("Acrylic", ACRYLIC), ("Mica", MICA), ("Mica Alt", ALT)];
const ROUNDS: usize = 40;
const WARMUPS: usize = 3;
const RACES: usize = 12;

fn handles() -> Result<u32, String> {
    let mut count = 0;
    unsafe { GetProcessHandleCount(GetCurrentProcess(), &mut count) }.map_err(|e| e.to_string())?;
    Ok(count)
}
fn marker(t: Target) -> usize {
    unsafe { GetPropW(t.handle(), w!("LiquidDroid.WindowMaterial.Owner.v1")).0 as usize }
}
fn check(t: Target, value: i32, token: usize) -> Result<(), String> {
    let actual = t.read()?;
    if actual != value || marker(t) != token {
        return Err(format!(
            "Expected material {value}, read {actual}. Marker matches: {}",
            marker(t) == token
        ));
    }
    Ok(())
}

struct Sample {
    material: &'static str,
    apply: u128,
    restore: u128,
}
fn cycle(t: Target, (material, id): (&'static str, i32)) -> Result<Sample, String> {
    check(t, AUTO, 0)?;
    let start = Instant::now();
    let mut session = Session::begin(t, id)?;
    let apply = start.elapsed().as_nanos();
    check(t, id, session.change.owner)?;
    let start = Instant::now();
    let action = session.restore()?;
    let restore = start.elapsed().as_nanos();
    if action != Restore::Write(AUTO) {
        return Err(format!("Wrong restore decision {action:?}"));
    }
    check(t, AUTO, 0)?;
    Ok(Sample {
        material,
        apply,
        restore,
    })
}

fn reject(t: Target, name: &str) -> Result<(), String> {
    let before = t.read().ok();
    if t.eligible().is_ok()
        || Session::begin(t, ACRYLIC).is_ok()
        || marker(t) != 0
        || t.read().ok() != before
    {
        return Err(format!("Failed unsupported-window invariant: {name}"));
    }
    Ok(())
}

fn contention(f: &mut Fixture, t: Target) -> Result<usize, String> {
    let mut owner_wins = 0;
    for _ in 0..RACES {
        // Start both callers without waiting for a reply. Neither releases its
        // marker until the other has returned. Scheduler order is unspecified.
        f.send(fixture::CLAIM)?;
        let attempt = Session::begin(t, ACRYLIC);
        match (attempt, f.receive()?) {
            (Ok(mut s), 0) => {
                check(t, ACRYLIC, s.change.owner)?;
                if s.restore()? != Restore::Write(AUTO) {
                    return Err("Contested restore failed".into());
                }
            }
            (Err(_), 1) => {
                owner_wins += 1;
                if t.read()? != ALT || marker(t) == 0 {
                    return Err("Invalid winning claim".into());
                }
                f.send(fixture::RELEASE)?;
                if f.receive()? != AUTO as usize {
                    return Err("Contested restore failed in fixture".into());
                }
            }
            _ => return Err("Competition requires exactly one successful claim".into()),
        }
        check(t, AUTO, 0)?;
    }
    Ok(owner_wins)
}

fn changes(f: &mut Fixture, t: Target) -> Result<Target, String> {
    let mut s = Session::begin(t, ACRYLIC)?;
    f.send(fixture::OWNER_MICA)?;
    if f.receive()? != MICA as usize || s.restore()? != Restore::Leave {
        return Err("Application material was overwritten".into());
    }
    check(t, MICA, 0)?;
    // Exercise recovery to a non-default original and verify the last write.
    Session::begin(t, ALT)?.simulate_disconnect()?;
    check(t, MICA, 0)?;
    f.send(fixture::OWNER_AUTO)?;
    if f.receive()? != AUTO as usize {
        return Err("Owner reset failed".into());
    }
    let mut s = Session::begin(t, ACRYLIC)?;
    f.send(fixture::REPLACE)?;
    let replacement = f.target()?;
    if s.restore()? != Restore::Gone {
        return Err("Destroyed frame was not retired".into());
    }
    check(replacement, AUTO, 0)?;
    if replacement.hwnd != t.hwnd && Session::begin(t, ALT).is_ok() {
        return Err("Stale frame accepted".into());
    }
    // A fresh frame in the same process must still be usable.
    cycle(replacement, MATERIALS[1])?;
    Ok(replacement)
}

pub fn run() -> Result<(), String> {
    let mut fixture = Fixture::start()?;
    let frame = fixture.target()?;
    let unsupported = [
        (fixture.target()?, "hidden"),
        (fixture.target()?, "tool"),
        (fixture.target()?, "borderless"),
    ];
    frame.eligible()?;
    check(frame, AUTO, 0)?;
    for (t, name) in unsupported {
        reject(t, name)?;
    }
    println!("Eligible frame accepted. Hidden, tool and borderless frames rejected.");
    let mut samples = Vec::with_capacity(ROUNDS * 3);
    let mut counts = Vec::with_capacity(ROUNDS + 1);
    for round in 0..(WARMUPS + ROUNDS) {
        if round == WARMUPS {
            counts.push(handles()?);
        }
        for i in 0..3 {
            let sample = cycle(frame, MATERIALS[(round + i) % 3])
                .map_err(|e| format!("Round {round}, sample {i}: {e}"))?;
            if round >= WARMUPS {
                samples.push(sample);
            }
        }
        if round >= WARMUPS {
            counts.push(handles()?);
        }
        for (t, name) in unsupported {
            reject(t, name)?;
        }
    }
    println!("{} measured round trips passed.", samples.len());
    let wins = contention(&mut fixture, frame)?;
    let last = changes(&mut fixture, frame)?;
    fixture.stop()?;
    for t in [
        frame,
        last,
        unsupported[0].0,
        unsupported[1].0,
        unsupported[2].0,
    ] {
        if Target::identify(t.handle()) == Some(t) {
            return Err("Test window remained after exit".into());
        }
    }
    report(&samples, &counts, wins).map_err(|e| e.to_string())
}

fn report(samples: &[Sample], counts: &[u32], wins: usize) -> std::io::Result<()> {
    let mut csv = String::from("cycle,material,apply_ns,restore_ns\n");
    for (i, s) in samples.iter().enumerate() {
        writeln!(csv, "{i},{},{},{}", s.material, s.apply, s.restore).unwrap();
    }
    let mut md = format!(
        "## Windows x64 DWM stress\n\n{} measured Apply/Restore cycles after {} warmups. All materials read back correctly and all markers cleared.\n\n",
        samples.len(),
        WARMUPS * 3
    );
    md.push_str(
        "|Material|Operation|Samples|p50 µs|p95 µs|Max µs|\n|---|---|---:|---:|---:|---:|\n",
    );
    for (name, _) in MATERIALS {
        for op in ["Apply", "Restore"] {
            let times: Vec<_> = samples
                .iter()
                .filter(|s| s.material == name)
                .map(|s| if op == "Apply" { s.apply } else { s.restore })
                .collect();
            let n = times.len();
            let [mid, tail, max] = percentiles(times).map(|x| x as f64 / 1000.);
            writeln!(md, "|{name}|{op}|{n}|{mid:.2}|{tail:.2}|{max:.2}|").unwrap();
        }
    }
    writeln!(
        md,
        "\n- Controller handles before / peak sampled / after: {} / {} / {}.",
        counts[0],
        counts.iter().max().unwrap(),
        counts.last().unwrap()
    )
    .unwrap();
    writeln!(md,"- {RACES} overlapping requests from two processes, one winner each. Window owner won {wins}.").unwrap();
    md.push_str("- Hidden, tool and borderless frames rejected. Owner change respected. Pipe disconnect restored Mica. Closed window retired, replacement usable. Teardown verified.\n\n");
    md.push_str("Timings measure production session calls including DWM readback. Apply includes recovery process creation. Restore signals the helper without waiting for exit. These are not presentation timings or evidence of visible glass.\n");
    fs::create_dir_all("evidence")?;
    fs::write("evidence/cycles.csv", csv)?;
    fs::write("evidence/summary.md", &md)?;
    print!("{md}");
    Ok(())
}
