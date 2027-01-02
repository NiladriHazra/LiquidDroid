// LiquidDroid Shell, GPL-3.0-only. There is no upstream binary updater here.
use smooth_core::release::Release;
#[allow(dead_code)]
pub enum Answer {
    Newest(Release),
    Nothing,
    Silence,
}
pub fn memory_file() -> std::path::PathBuf {
    crate::app::file("update.json")
}
pub fn clean() {}
pub fn look(_: &crate::jobs::Link) {}
