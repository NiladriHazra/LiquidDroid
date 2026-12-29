use rune_motion::{Spring, SpringTrack};
use std::path::PathBuf;

mod motion;
#[cfg(any(windows, test))]
pub mod pacing;
mod reservation;
#[cfg(any(windows, test))]
pub mod storage;
pub use motion::*;
pub use reservation::Reservation;

pub const SETTINGS: &[(&str, &str)] = &[
    ("Display and scaling", "ms-settings:display"),
    ("Sound and output", "ms-settings:sound"),
    ("Bluetooth devices", "ms-settings:bluetooth"),
    ("Wi-Fi networks", "ms-settings:network-wifi"),
    ("Network and internet", "ms-settings:network-status"),
    ("Taskbar", "ms-settings:taskbar"),
    ("Windows Update", "ms-settings:windowsupdate"),
    ("Storage", "ms-settings:storagesense"),
    ("Installed apps", "ms-settings:appsfeatures"),
    ("Printers and scanners", "ms-settings:printers"),
    ("Personalization", "ms-settings:personalization"),
    ("Themes", "ms-settings:themes"),
    ("Colors and transparency", "ms-settings:colors"),
    (
        "Visual effects and animations",
        "ms-settings:easeofaccess-visualeffects",
    ),
    ("Accessibility", "ms-settings:easeofaccess"),
    ("Clipboard history", "ms-settings:clipboard"),
    ("Power and battery", "ms-settings:powersleep"),
    ("Notifications", "ms-settings:notifications"),
    ("About this PC", "ms-settings:about"),
];

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum App {
    Files,
    Search,
    Web,
    Mail,
    Calendar,
    Notes,
    Paint,
    Calculator,
    Terminal,
    Settings,
    Bin,
}
pub const APPS: [App; 11] = [
    App::Files,
    App::Search,
    App::Web,
    App::Mail,
    App::Calendar,
    App::Notes,
    App::Paint,
    App::Calculator,
    App::Terminal,
    App::Settings,
    App::Bin,
];
impl App {
    pub fn name(self) -> &'static str {
        match self {
            Self::Files => "File Explorer",
            Self::Search => "Search",
            Self::Web => "Browser",
            Self::Mail => "Mail",
            Self::Calendar => "Calendar",
            Self::Notes => "Notepad",
            Self::Paint => "Paint",
            Self::Calculator => "Calculator",
            Self::Terminal => "Terminal",
            Self::Settings => "Settings",
            Self::Bin => "Recycle Bin",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Panel {
    Home,
    Quick,
    Preferences,
    System,
    Go,
    Windows,
    Center,
    Search,
    Settings,
    Wallpaper,
    Dock,
    Edit,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum WindowOp {
    Focus,
    Minimize,
    Maximize,
    Close,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Toggle {
    Follow,
    Zoom,
    Reduce,
    Light,
    Solid,
    Shortcuts,
    Sound,
    Media,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MediaOp {
    Previous,
    Play,
    Next,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Action {
    Mode(Experience),
    Open(Panel),
    Dismiss,
    Exit,
    Launch(App),
    Shortcut(usize),
    System(&'static str),
    Window(usize, WindowOp),
    Switch(Toggle),
    DockItem(usize),
    Size(i8),
    Tint,
    Volume,
    Mute,
    Player(MediaOp),
    Choose(usize),
    Apply,
    Restore,
    Page(i8),
}
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Task {
    pub title: String,
    pub handle: isize,
    pub pid: u32,
    pub maximized: bool,
}
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Media {
    pub title: String,
    pub artist: String,
    pub playing: bool,
}
#[derive(Default, Debug, PartialEq)]
pub struct Status {
    pub active: String,
    pub clock: String,
    pub day: String,
    pub month: String,
    pub weekday: String,
    pub battery: Option<u8>,
    pub network: Option<String>,
    pub volume: Option<(u8, bool)>,
    pub media: Option<Media>,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Prefs {
    pub mode: Experience,
    pub follow: bool,
    pub size: u8,
    pub tint: u8,
    pub zoom: bool,
    pub reduce: bool,
    pub light: bool,
    pub solid: bool,
    pub shortcuts: bool,
    pub sound: bool,
    pub media: bool,
    pub pins: u16,
    pub wallpaper: usize,
}
impl Default for Prefs {
    fn default() -> Self {
        Self {
            mode: Experience::Windows,
            follow: true,
            size: 52,
            tint: 40,
            zoom: true,
            reduce: false,
            light: true,
            solid: false,
            shortcuts: true,
            sound: true,
            media: true,
            pins: 0x7ff,
            wallpaper: 0,
        }
    }
}
impl Prefs {
    #[cfg(any(windows, test))]
    pub fn encode(self) -> String {
        let mut out = format!(
            "size={}\ntint={}\npins={}\nwallpaper={}\n",
            self.size, self.tint, self.pins, self.wallpaper
        );
        for (key, b) in [
            ("desktop", self.mode == Experience::Desktop),
            ("follow", self.follow),
            ("zoom", self.zoom),
            ("reduce", self.reduce),
            ("light", self.light),
            ("solid", self.solid),
            ("shortcuts", self.shortcuts),
            ("sound", self.sound),
            ("media", self.media),
        ] {
            out.push_str(&format!("{key}={b}\n"));
        }
        out
    }
    #[cfg(any(windows, test))]
    pub fn parse(s: &str) -> Self {
        let mut p = Self::default();
        for (k, v) in s.lines().filter_map(|l| l.split_once('=')) {
            match k {
                "desktop" if v == "true" => p.mode = Experience::Desktop,
                "follow" => p.follow = v.parse().unwrap_or(p.follow),
                "size" => p.size = v.parse().unwrap_or(p.size).clamp(36, 68),
                "tint" => p.tint = v.parse().unwrap_or(p.tint).min(100),
                "pins" => p.pins = (v.parse().unwrap_or(p.pins) & 0x7ff) | 2,
                "wallpaper" => p.wallpaper = v.parse().unwrap_or(0).min(2),
                "zoom" => p.zoom = v.parse().unwrap_or(p.zoom),
                "reduce" => p.reduce = v.parse().unwrap_or(p.reduce),
                "light" => p.light = v.parse().unwrap_or(p.light),
                "solid" => p.solid = v.parse().unwrap_or(p.solid),
                "shortcuts" => p.shortcuts = v.parse().unwrap_or(p.shortcuts),
                "sound" => p.sound = v.parse().unwrap_or(p.sound),
                "media" => p.media = v.parse().unwrap_or(p.media),
                _ => (),
            }
        }
        p
    }
    pub fn flag(&mut self, key: Toggle) -> &mut bool {
        match key {
            Toggle::Follow => &mut self.follow,
            Toggle::Zoom => &mut self.zoom,
            Toggle::Reduce => &mut self.reduce,
            Toggle::Light => &mut self.light,
            Toggle::Solid => &mut self.solid,
            Toggle::Shortcuts => &mut self.shortcuts,
            Toggle::Sound => &mut self.sound,
            Toggle::Media => &mut self.media,
        }
    }
}

#[derive(Clone, Copy, Default, Debug, PartialEq)]
pub struct Area {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
}
impl Area {
    pub fn contains(self, x: f32, y: f32) -> bool {
        x >= self.x && x < self.x + self.w && y >= self.y && y < self.y + self.h
    }
    pub fn percent(self, x: f32) -> u8 {
        (((x - self.x) / self.w).clamp(0., 1.) * 100.).round() as u8
    }
    pub fn inset(self, p: f32) -> Self {
        area(self.x + p, self.y + p, self.w - 2. * p, self.h - 2. * p)
    }
}
pub const fn area(x: f32, y: f32, w: f32, h: f32) -> Area {
    Area { x, y, w, h }
}
pub type Hit = (Area, Action);
pub fn hit(hits: &[Hit], x: f32, y: f32) -> Option<Hit> {
    hits.iter().rev().find(|(r, _)| r.contains(x, y)).copied()
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Surface {
    Bar,
    Dock,
    Pop,
}
pub const SURFACES: [Surface; 3] = [Surface::Bar, Surface::Dock, Surface::Pop];
pub const BAR: f32 = 32.;
pub const ROWS: usize = 7;

pub struct Model {
    pub motion: Interaction,
    pub w: f32,
    pub h: f32,
    pub prefs: Prefs,
    pub reservation: Reservation,
    pub status: Status,
    pub panel: Option<Panel>,
    pub hover: Option<Action>,
    pub tasks: Vec<Task>,
    pub apps: Vec<(String, PathBuf)>,
    pub query: String,
    pub cursor: usize,
    pub note: String,
    pub notice_until: f64,
    pub can_restore: bool,
    pub backdrop: Option<usize>,
    pub lifts: [SpringTrack; APPS.len()],
    pub bounce: Option<(App, f64)>,
    pub time: f64,
}
impl Model {
    pub fn new(w: f32, h: f32, prefs: Prefs) -> Self {
        Self {
            motion: Interaction::default(),
            w,
            h,
            prefs,
            reservation: Reservation::default(),
            status: Status::default(),
            panel: None,
            hover: None,
            tasks: vec![],
            apps: vec![],
            query: String::new(),
            cursor: 0,
            note: String::new(),
            notice_until: 0.,
            can_restore: false,
            backdrop: None,
            lifts: [SpringTrack::at_rest(0.); APPS.len()],
            bounce: None,
            time: 0.,
        }
    }
    pub fn notify(&mut self, s: impl Into<String>) {
        self.note = s.into();
        self.notice_until = self.time + 3.5;
    }
    pub fn notice(&self) -> &str {
        if self.time < self.notice_until {
            &self.note
        } else {
            ""
        }
    }
    pub fn open(&mut self, p: Option<Panel>) {
        self.transition(p);
        self.panel = p;
        self.hover = None;
        if p.is_some() {
            self.query.clear();
            self.cursor = 0;
        }
    }
    pub fn results(&self) -> Vec<(&str, Action)> {
        let mut list: Vec<(&str, Action)> = Vec::new();
        if self.visible_panel() != Some(Panel::Windows) {
            for a in APPS {
                if a != App::Search {
                    list.push((a.name(), Action::Launch(a)));
                }
            }
            list.extend([
                ("Control Center", Action::Open(Panel::Center)),
                ("Wallpapers", Action::Open(Panel::Wallpaper)),
                ("Windows Settings", Action::System("ms-settings:")),
                ("Dock", Action::Open(Panel::Dock)),
            ]);
        }
        list.extend(
            self.tasks
                .iter()
                .enumerate()
                .map(|(i, t)| (t.title.as_str(), Action::Window(i, WindowOp::Focus))),
        );
        if self.visible_panel() == Some(Panel::Search) {
            list.extend(
                SETTINGS
                    .iter()
                    .map(|&(title, uri)| (title, Action::System(uri))),
            );
            list.extend(
                self.apps
                    .iter()
                    .enumerate()
                    .map(|(i, (s, _))| (s.as_str(), Action::Shortcut(i))),
            );
            let q = self.query.to_lowercase();
            if !q.is_empty() {
                list.retain(|(s, _)| s.to_lowercase().contains(&q));
                list.sort_by_cached_key(|(s, _)| s.to_lowercase().find(&q));
            }
        }
        list
    }
    pub fn type_char(&mut self, ch: char) {
        if self.panel != Some(Panel::Search) {
            return;
        }
        if ch == '\u{8}' {
            self.query.pop();
        } else if !ch.is_control() && self.query.len() < 128 {
            self.query.push(ch);
        }
        self.cursor = 0;
    }
    pub fn select(&mut self, delta: i32) {
        let len = self.results().len();
        self.cursor = self
            .cursor
            .saturating_add_signed(delta as isize)
            .min(len.saturating_sub(1));
    }
    pub fn current(&self) -> Option<Action> {
        matches!(self.panel, Some(Panel::Search | Panel::Windows))
            .then(|| self.results().get(self.cursor).map(|r| r.1))
            .flatten()
    }
    pub fn act(&mut self, a: Action, pct: u8) -> Option<Action> {
        use Action::*;
        match a {
            Mode(mode) => {
                if self.prefs.mode != mode || self.reservation.pending() {
                    if mode == Experience::Windows {
                        self.reservation = Reservation::default();
                        if self.note == reservation::UNAVAILABLE {
                            self.note.clear();
                        }
                    }
                    self.prefs.mode = mode;
                    self.cancel_input();
                    self.motion.dock = SpringTrack::at_rest(0.);
                    self.show_dock(true);
                    self.open(None);
                    self.motion.exit = None;
                    self.motion.reveal = SpringTrack::at_rest(0.);
                }
            }
            Dismiss => self.open(None),
            Open(p) => self.open((self.panel != Some(p)).then_some(p)),
            Launch(App::Search) => self.open(Some(Panel::Search)),
            Launch(App::Settings) => self.open(Some(Panel::Settings)),
            Switch(t) => {
                if t == Toggle::Light {
                    self.prefs.light = self.style().light;
                    self.prefs.follow = false;
                }
                let b = self.prefs.flag(t);
                *b = !*b;
                if self.reduced() {
                    self.settle();
                    self.aim(None);
                }
            }
            Size(d) => self.prefs.size = self.prefs.size.saturating_add_signed(d).clamp(36, 68),
            DockItem(i) if i < APPS.len() && i != 1 => self.prefs.pins ^= 1 << i,
            Tint => self.prefs.tint = pct.min(100),
            Choose(i) if i < 3 => self.prefs.wallpaper = i,
            Page(d) => self.select(d as i32 * ROWS as i32),
            _ => return Some(a),
        }
        None
    }
    pub fn pins(&self) -> impl Iterator<Item = (usize, App)> + '_ {
        APPS.iter()
            .copied()
            .enumerate()
            .filter(|(i, _)| self.prefs.pins & (1 << i) != 0)
    }
    pub fn size(&self) -> f32 {
        (self.prefs.size as f32)
            .min(((self.w - 66.) / (self.pins().count() + 1) as f32 - 10.).max(16.))
    }
    pub fn bounds(&self, s: Surface) -> Area {
        match s {
            Surface::Bar if !self.desktop() => Area::default(),
            Surface::Dock if !self.desktop() => area(self.w - 252., self.h - 82., 252., 82.),
            Surface::Bar => area(0., 0., self.w, BAR),
            Surface::Dock => {
                let w = ((self.size() + 10.) * self.pins().count() as f32 + 128.)
                    .max(170.)
                    .min(self.w);
                area(((self.w - w) * 0.5).round(), self.h - 175., w, 175.)
            }
            Surface::Pop => {
                let (x, w, h) = match self.visible_panel() {
                    Some(Panel::Quick) => (self.w - 386., 386., 427.),
                    Some(Panel::Preferences | Panel::System) => (self.w - 396., 396., 452.),
                    Some(Panel::Search) => ((self.w - 556.) / 2., 556., 394.),
                    Some(Panel::Windows) => (156., 456., 366.),
                    Some(Panel::Go) => (94., 264., 254.),
                    Some(Panel::Home) => (0., 260., 254.),
                    Some(Panel::Center) => (
                        self.w - 362.,
                        362.,
                        336. + if self.prefs.shortcuts { 80. } else { 0. }
                            + if self.prefs.sound { 76. } else { 0. },
                    ),
                    Some(Panel::Settings | Panel::Wallpaper | Panel::Dock | Panel::Edit) => {
                        (self.w - 396., 396., 452.)
                    }
                    None => return Area::default(),
                };
                let y = if self.visible_panel() == Some(Panel::Search) {
                    ((self.h - h) * 0.32).max(BAR)
                } else {
                    BAR - 4.
                };
                let (x, y) = if !self.desktop() && self.visible_panel() != Some(Panel::Search) {
                    (self.w - w, (self.h - h - 73.).max(0.))
                } else {
                    (x, y)
                };
                area(x.clamp(0., (self.w - w).max(0.)).round(), y.round(), w, h)
            }
        }
    }
    pub fn aim(&mut self, pointer: Option<(f32, f32)>) {
        let b = self.bounds(Surface::Dock);
        let step = self.size() + 10.;
        let count = self.pins().count();
        let left = (b.w - count.saturating_sub(1) as f32 * step) * 0.5;
        let mut target = [0.; APPS.len()];
        if let Some((x, y)) = pointer
            && self.desktop()
            && self.prefs.zoom
            && !self.reduced()
            && y > b.h - self.size() - 60.
        {
            let mut weights = [0.; APPS.len()];
            crate::dynamics::envelope((x - left) / step, &mut weights[..count]);
            for ((i, _), z) in self.pins().zip(weights) {
                target[i] = z;
            }
        }
        let reduce = self.reduced();
        for (track, t) in self.lifts.iter_mut().zip(target) {
            if (track.target() - t).abs() > 0.001 || reduce {
                track.retarget(
                    self.time,
                    t,
                    (!reduce).then(|| Spring::new(0.23, 0.08)),
                    0.002,
                );
            }
        }
    }
    pub fn moving(&self) -> bool {
        if self.reduced() {
            return false;
        }
        self.motion.reveal.is_moving(self.time)
            || self.motion.dock.is_moving(self.time)
            || self.motion.pressure.is_moving(self.time)
            || self.lifts.iter().any(|t| t.is_moving(self.time))
            || self
                .bounce
                .is_some_and(|(_, t)| self.time - t < 0.48 && !self.prefs.reduce)
    }
    pub fn icons(&self) -> Vec<(App, Area)> {
        let mut icons = vec![];
        let b = self.bounds(Surface::Dock);
        let size = self.size();
        let mut x = 0.;
        for (i, app) in self.pins() {
            if app == App::Bin && x > 0. {
                x += 10.;
            }
            let z = self.lifts[i].sample(self.time).0.clamp(0., 1.);
            let width = size * (1. + 0.43 * z);
            let hop = match self.bounce {
                Some((a, t)) if a == app && !self.reduced() => {
                    let phase = ((self.time - t) as f32 / 0.48).clamp(0., 1.);
                    (phase * std::f32::consts::PI * 2.).sin().abs() * 16. * (1. - phase)
                }
                _ => 0.,
            };
            icons.push((app, area(x, b.h - 25. - width - z * 3. - hop, width, width)));
            x += width + 10.;
        }
        for (_, r) in &mut icons {
            r.x += ((b.w - x + 10.) * 0.5).round();
        }
        icons
    }
}
