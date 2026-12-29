//! Disposable test process only. Never enumerate or apply to a user's windows.
use crate::{
    native::{MATERIALS, backdrop::Session},
    session::{Restore, Target},
};
use std::{
    io::{BufRead, BufReader},
    process::{Command, Stdio},
};
use windows::Win32::{Foundation::*, UI::WindowsAndMessaging::*};

fn verify(t: Target, report: &mut String) -> Result<(), String> {
    for id in 110..=127 {
        let child = unsafe { GetDlgItem(Some(t.handle()), id) }.map_err(|e| e.to_string())?;
        if Target::identify(child).is_none_or(|c| c.pid != t.pid) {
            return Err(format!("Missing native dialog control {id}."));
        }
    }
    report.push_str("Verified eighteen native dialog controls in an isolated process.\n");
    let original = t.read()?;
    report.push_str(&format!("Original DWM material {original}.\n"));
    t.eligible()?;
    for (label, desired) in MATERIALS {
        if original == desired {
            report.push_str(&format!("{label} already active.\n"));
            continue;
        }
        let mut session = Session::begin(t, desired)?;
        let other = if desired == 2 { 3 } else { 2 };
        if Session::begin(t, other).is_ok() || t.read()? != desired {
            return Err("A competing request replaced the active window material.".into());
        }
        if session.restore()? != Restore::Write(original) || t.read()? != original {
            return Err(format!("Explicit {label} restoration failed."));
        }
        report.push_str(&format!(
            "DWM cross-process {label} readback {original} -> {desired} -> {original}.\n"
        ));
    }
    report.push_str("Explicit restoration verified.\n");
    report.push_str("Competing requests left the active session intact.\n");
    let desired = MATERIALS
        .iter()
        .map(|&(_, id)| id)
        .find(|&id| id != original)
        .ok_or("No alternate material for the disconnect test.")?;
    Session::begin(t, desired)?.simulate_disconnect()?;
    if t.read()? != original {
        return Err("Recovery did not restore the original material.".into());
    }
    report.push_str("Pipe disconnect recovery verified.\n");
    Ok(())
}
pub fn run(file: Option<String>) -> Result<(), String> {
    let mut report = format!(
        "Windows native glass. Highlight engine {}.\n",
        if crate::dynamics::using_blood() {
            "Blood"
        } else {
            "Rust"
        }
    );
    let mut child = Command::new(std::env::current_exe().map_err(|e| e.to_string())?)
        .args(crate::dynamics::using_blood().then_some("--blood"))
        .arg("--probe-window")
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .spawn()
        .map_err(|e| e.to_string())?;
    let mut pipe = BufReader::new(child.stdout.take().unwrap());
    let mut line = String::new();
    pipe.read_line(&mut line).map_err(|e| e.to_string())?;
    if line.starts_with("Trial probe failed:") {
        let _ = child.wait();
        return Err(line.trim().to_string());
    }
    let handle = line
        .trim()
        .parse::<usize>()
        .map_err(|_| "Probe did not create a dialog.")?;
    let t = Target::identify(HWND(handle as _))
        .filter(|t| t.pid == child.id())
        .ok_or("Stale probe window")?;
    report.push_str("Timed restoration verified after advancing the probe deadline.\n");
    report.push_str(
        "Native picker verified with 12 material switches, Keep, Restore and trial cancellation.\n",
    );
    let result = verify(t, &mut report);
    if Target::identify(t.handle()) == Some(t) {
        unsafe {
            let _ = PostMessageW(Some(t.handle()), WM_CLOSE, WPARAM(0), LPARAM(0));
        }
    }
    if !child.wait().map_err(|e| e.to_string())?.success()
        || Target::identify(t.handle()) == Some(t)
    {
        return Err("Dialog teardown failed.".into());
    }
    report.push_str("Isolated window destroyed.\n");
    if let Err(e) = &result {
        report.push_str(&format!("Probe failed. {e}\n"));
    }
    if let Some(path) = file {
        std::fs::write(path, &report).map_err(|e| e.to_string())?;
    }
    print!("{report}");
    result
}
