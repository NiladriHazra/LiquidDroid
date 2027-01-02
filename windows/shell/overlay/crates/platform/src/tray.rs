// LiquidDroid Shell, GPL-3.0-only. Keep Explorer as the only notification-area host.
// No protocol interception. Shared view types also support the synthetic renderer.
use crate::image::Pixels;
use std::{collections::HashMap, sync::Arc};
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
    /// The small pictures programs put on their taskbar buttons, most often a number.
    Badges(Badges),
    /// How far they are with something, by window.
    Progress(HashMap<isize, Progress>),
    /// An old-style balloon: icon owner, title, text.
    Balloon {
        hwnd: isize,
        title: String,
        body: String,
        /// Unknown when it was there before us.
        icon: Option<Icon>,
    },
}

/// By window.
pub type Badges = HashMap<isize, Arc<Pixels>>;

/// How far a program is, such as with copying files, as it tells its taskbar button.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Progress {
    pub percent: u8,
    pub pace: Pace,
}
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Pace {
    Going,
    Paused,
    Failed,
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

#[derive(Default)]
pub struct Hover;
impl Hover {
    pub fn to(&mut self, _: &Icon, _: i32, _: i32, _: RECT) {}
    pub fn rest(&mut self) {}
    pub fn end(&mut self) {}
}
pub fn balloon_clicked(_: &Icon) -> bool {
    false
}
pub(crate) fn badges_wanted() -> bool {
    false
}
pub fn window_pid(w: isize) -> u32 {
    crate::wins::pid(windows::Win32::Foundation::HWND(w as *mut _))
}
