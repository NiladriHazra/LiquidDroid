#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
mod dynamics;
mod icons;
mod model;
#[cfg(windows)]
mod native;
mod optics;
mod paint;
mod preview;
#[cfg(windows)]
mod smoke;
mod ui;
mod wallpaper;

fn main() -> Result<(), String> {
    let mut args: Vec<_> = std::env::args().collect();
    if args.get(1).is_some_and(|arg| arg == "--blood") {
        dynamics::enable_blood()?;
        args.remove(1);
    }
    match args.get(1).map(String::as_str) {
        Some("--snapshot") => preview::snapshot(
            args.get(2).ok_or("Supply a PNG filename")?,
            args.get(3).map_or("center", String::as_str),
            args.get(4).map(String::as_str),
        ),
        #[cfg(windows)]
        Some("--smoke-windows") => smoke::run(args.get(2)),
        Some("--bench-motion") => dynamics::benchmark(args.get(2)),
        Some("--bench") => preview::benchmark(args.get(2)),
        #[cfg(feature = "preview")]
        Some("--preview") => preview::interactive(false),
        #[cfg(feature = "preview")]
        Some("--smoke-preview") => preview::interactive(true),
        #[cfg(windows)]
        None => {
            let result=native::run();
            if let Err(message)=&result {
                use windows::{core::{HSTRING, w}, Win32::UI::WindowsAndMessaging::{MB_ICONERROR, MessageBoxW}};
                unsafe{ MessageBoxW(None,&HSTRING::from(message),w!("LiquidDroid"),MB_ICONERROR); }
            }
            result
        }
        #[cfg(all(not(windows), feature = "preview"))]
        None => preview::interactive(false),
        _ => Err("Use Windows 11 or run with --features preview -- --preview, --snapshot PATH [view] or --bench [PATH]".into()),
    }
}

#[cfg(test)]
mod tests;
