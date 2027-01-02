// LiquidDroid Shell, GPL-3.0-only. Keep Explorer as the only notification-area host.
// No protocol interception. Shared view types also support the synthetic renderer.
use crate::image::Pixels;
use windows::Win32::Foundation::RECT;
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Icon {
    pub hwnd: isize,
    pub uid: u32,
    pub pin_key: String,
    pub tip: String,
    pub image: Option<std::sync::Arc<Pixels>>,
    pub hidden: bool,
}
impl Icon {
    pub fn available(&self) -> bool {
        !self.hidden && self.image.is_some()
    }
    pub fn of_windows(&self) -> bool {
        false
    }
}
#[derive(Clone, Debug, PartialEq)]
pub enum Event {
    Icons(Vec<Icon>),
    Balloon {
        hwnd: isize,
        title: String,
        body: String,
    },
}
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Click {
    Left,
    Double,
    Right,
    Middle,
}
pub fn stop() {}
pub fn owner_pid(_: &Icon) -> u32 {
    0
}
pub fn double_click_time() -> std::time::Duration {
    std::time::Duration::from_millis(450)
}
pub fn click(_: &Icon, _: Click, _: i32, _: i32, _: RECT) {}
