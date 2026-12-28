//! Opt-in primary-monitor picture. Never replace a slideshow, blank wallpaper, or newer choice.
use super::system::wide;
use crate::model::storage;
use std::{
    fs,
    path::{Path, PathBuf},
};
use windows::{
    Win32::{System::Com::*, UI::Shell::*},
    core::{PCWSTR, PWSTR},
};

fn owned(s: PWSTR) -> Option<String> {
    if s.is_null() {
        return None;
    }
    unsafe {
        let text = s.to_string().ok();
        CoTaskMemFree(Some(s.0.cast()));
        text
    }
}
struct Picture {
    api: IDesktopWallpaper,
    device: Vec<u16>,
    id: String,
    current: PathBuf,
}
impl Picture {
    fn read() -> Option<Self> {
        Self::read_at(0, 0)
    }
    fn read_at(left: i32, top: i32) -> Option<Self> {
        unsafe {
            let api: IDesktopWallpaper =
                CoCreateInstance(&DesktopWallpaper, None, CLSCTX_ALL).ok()?;
            if api.GetStatus().ok()?.0 & DSS_SLIDESHOW.0 != 0 {
                return None;
            }
            for i in 0..api.GetMonitorDevicePathCount().ok()? {
                let id = owned(api.GetMonitorDevicePathAt(i).ok()?)?;
                let device = wide(Path::new(&id));
                let key = PCWSTR(device.as_ptr());
                let Ok(rect) = api.GetMonitorRECT(key) else {
                    continue;
                };
                if rect.left != left || rect.top != top {
                    continue;
                }
                let current = PathBuf::from(owned(api.GetWallpaper(key).ok()?)?);
                if !current.is_absolute() || !current.is_file() {
                    return None;
                }
                return Some(Self {
                    api,
                    device,
                    id,
                    current,
                });
            }
        }
        None
    }
    fn set(&self, path: &Path) -> bool {
        let name = wide(path);
        unsafe {
            self.api
                .SetWallpaper(PCWSTR(self.device.as_ptr()), PCWSTR(name.as_ptr()))
                .is_ok()
        }
    }
}
pub struct Background {
    dir: PathBuf,
    active: bool,
}
impl Background {
    /// Resolve the Windows-selected file, never a desktop capture. Only the Fill
    /// mapping is known here. Unsupported layouts use the transparent fallback.
    pub fn source_path(left: i32, top: i32) -> Option<PathBuf> {
        let cur = Picture::read_at(left, top)?;
        if unsafe { cur.api.GetPosition().ok()? } != DWPOS_FILL {
            return None;
        }
        use std::path::{Component, Prefix};
        match cur.current.components().next()? {
            Component::Prefix(p) if matches!(p.kind(), Prefix::Disk(_)) => Some(cur.current),
            _ => None,
        }
    }
    pub fn new(dir: &Path) -> Self {
        Self {
            dir: dir.to_owned(),
            active: false,
        }
    }
    fn receipt(&self) -> PathBuf {
        self.dir.join("previous-picture.txt")
    }
    pub fn pending(&self) -> bool {
        self.receipt().is_file() && Picture::read().is_some_and(|p| self.prior(&p).is_some())
    }
    pub fn image(&self, i: usize) -> PathBuf {
        self.dir.join(format!("landscape-{i}.png"))
    }
    fn prior(&self, cur: &Picture) -> Option<PathBuf> {
        let text = fs::read_to_string(self.receipt()).ok()?;
        let current = (0..3).find(|i| self.image(*i) == cur.current)?;
        let prior = PathBuf::from(storage::restore_path(&text, &cur.id, current)?);
        (prior.is_absolute() && prior.is_file()).then_some(prior)
    }
    pub fn apply(&mut self, i: usize) -> bool {
        let Some(cur) = Picture::read() else {
            return false;
        };
        let target = self.image(i);
        let prev = self.prior(&cur).unwrap_or_else(|| cur.current.clone());
        if cur.current == target || !target.is_file() {
            return false;
        }
        let Some(path) = prev.to_str() else {
            return false;
        };
        let outgoing = (0..3).find(|j| self.image(*j) == cur.current);
        let old = fs::read(self.receipt()).ok();
        let journal = storage::receipt(path, &cur.id, i, outgoing);
        if storage::replace(&self.receipt(), journal.as_bytes()).is_err() {
            return false;
        }
        if !cur.set(&target) {
            if let Some(bytes) = old {
                let _ = storage::replace(&self.receipt(), &bytes);
            } else {
                let _ = fs::remove_file(self.receipt());
            }
            return false;
        }
        if outgoing.is_some() {
            let committed = storage::receipt(path, &cur.id, i, None);
            let _ = storage::replace(&self.receipt(), committed.as_bytes());
        }
        self.active = true;
        true
    }
    pub fn restore(&mut self) -> bool {
        let Some(cur) = Picture::read() else {
            return false;
        };
        let Some(previous) = self.prior(&cur) else {
            return false;
        };
        if !cur.set(&previous) {
            return false;
        }
        self.active = false;
        let _ = fs::remove_file(self.receipt());
        true
    }
}
impl Drop for Background {
    fn drop(&mut self) {
        if self.active {
            self.restore();
        }
    }
}
