#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod dynamics;
#[cfg(any(windows, test))]
mod lens;
#[cfg(any(windows, test))]
mod material;
#[cfg(windows)]
mod native;
#[cfg(any(windows, test))]
mod session;
#[cfg(windows)]
mod smoke;
#[cfg(any(windows, test))]
mod work_area;

fn main() -> Result<(), String> {
    let mut args = std::env::args().skip(1).peekable();
    if args.peek().is_some_and(|arg| arg == "--blood") {
        dynamics::enable_blood()?;
        args.next();
    }
    match args.next().as_deref() {
        Some("--bench-motion") => dynamics::benchmark(args.next().as_ref()),
        #[cfg(windows)]
        Some("--smoke-windows") => smoke::run(args.next()),
        #[cfg(windows)]
        Some("--probe-window") => native::run(true),
        #[cfg(windows)]
        Some("--restore-guard") => native::backdrop::guard(),
        #[cfg(windows)]
        None => native::run(false),
        _ => Err("Use the Windows 11 x64 MSVC build of liquiddroid-glass.exe".into()),
    }
}

#[cfg(test)]
#[path = "../tools/lens-bench.rs"]
mod lens_bench;
