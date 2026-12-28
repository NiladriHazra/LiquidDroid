//! Persist a complete revision or leave the previous file readable.
use std::{
    fs,
    io::{self, Write},
    path::Path,
};

pub fn replace(path: &Path, contents: &[u8]) -> io::Result<()> {
    let temp = path.with_extension(format!("{}.part", std::process::id()));
    let mut file = fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&temp)?;
    let result = (|| {
        file.write_all(contents)?;
        file.sync_all()?;
        drop(file);
        fs::rename(&temp, path)
    })();
    if result.is_err() {
        let _ = fs::remove_file(temp);
    }
    result
}

// A crash either side of SetWallpaper must leave a usable receipt. A successful
// switch narrows the accepted selection to the single committed image.
pub fn receipt(original: &str, display: &str, target: usize, outgoing: Option<usize>) -> String {
    let mut text = format!("{original}\n{target}\n{display}");
    if let Some(i) = outgoing {
        text.push_str(&format!("\n{i}"));
    }
    text
}
pub fn restore_path<'a>(text: &'a str, display: &str, current: usize) -> Option<&'a str> {
    let mut lines = text.lines();
    let path = lines.next()?;
    let target = lines.next()?.parse::<usize>().ok()?;
    // Older two-line receipts referred only to the primary monitor.
    let device = lines.next().unwrap_or(display);
    let outgoing = lines.next().map(|n| n.parse::<usize>()).transpose().ok()?;
    (current < 3
        && target < 3
        && display == device
        && !path.is_empty()
        && lines.next().is_none()
        && (target == current || outgoing == Some(current)))
    .then_some(path)
}
