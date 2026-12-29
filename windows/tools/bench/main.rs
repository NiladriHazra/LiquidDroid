//! Isolated Windows integration harness. Use the production implementation,
//! including its child guard dispatch. No application binaries or mock sessions.
#[cfg(windows)]
#[allow(dead_code)]
#[path = "../../src/native/backdrop.rs"]
mod backdrop;
#[cfg(windows)]
mod fixture;
#[cfg(any(test, windows))]
#[allow(dead_code)]
#[path = "../../src/session.rs"]
mod session;
#[cfg(windows)]
mod stress;
#[cfg(any(test, windows))]
mod timing;

#[cfg(windows)]
fn main() -> Result<(), String> {
    match std::env::args().nth(1).as_deref() {
        Some("--restore-guard") => backdrop::guard(),
        Some("--fixture") => fixture::run(),
        Some("--stress") => stress::run(),
        _ => Err("Use --stress on a disposable Windows 11 desktop.".into()),
    }
}
#[cfg(not(windows))]
fn main() {
    eprintln!("The DWM stress run requires a Windows 11 x64 test desktop.");
    std::process::exit(2);
}
