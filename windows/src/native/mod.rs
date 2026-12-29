//! Single-threaded Win32 message loop. Worker threads own no HWNDs or render state.
mod appbar;
mod audio;
mod backdrop;
mod background;
mod events;
pub(super) mod surfaces;
mod system;
mod wake;
use self::{background::Background, surfaces::*};
use crate::{model::*, optics, paint::Resources, ui, wallpaper};
use std::{
    fs,
    mem::size_of,
    path::{Path, PathBuf},
    sync::mpsc,
    thread,
    time::{Duration, Instant},
};
use windows::{
    Win32::{
        System::WinRT::*,
        UI::{Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
    },
    core::{PCWSTR, w},
};

const IDLE: usize = 1;
const ANIM: usize = 2;
const MOUSE_LEAVE: u32 = 0x02a3;
struct Apartment;
impl Drop for Apartment {
    fn drop(&mut self) {
        unsafe { RoUninitialize() }
    }
}
struct Host {
    live: Option<backdrop::Backdrops>,
    composition_failed: bool,
    win: Windows,
    model: Model,
    fonts: Resources,
    hits: [Vec<Hit>; 3],
    dirty: [bool; 3],
    focus: bool,
    drag: Option<Hit>,
    pending_slide: Option<u8>,
    audio: Option<audio::Audio>,
    pointer: Option<usize>,
    fullscreen: bool,
    previous_focus: Option<(isize, u32)>,
    settings: PathBuf,
    saved: Prefs,
    background: Background,
    refraction: Option<mpsc::Receiver<Option<optics::Field>>>,
    painting: Option<mpsc::Receiver<Option<usize>>>,
    services: system::Services,
    shortcuts: Option<mpsc::Receiver<Vec<(String, PathBuf)>>>,
}
impl Host {
    fn read_backdrop(&mut self) {
        self.refraction = None;
        self.fonts.source(None, None);
        self.dirty = [true; 3];
        let screen = self.win.screen;
        let Some(path) = Background::source_path(screen.left, screen.top) else {
            return;
        };
        let (tx, rx) = mpsc::channel();
        self.refraction = Some(rx);
        let screen_width = (screen.right - screen.left).max(1) as f32;
        let screen_height = (screen.bottom - screen.top).max(1) as f32;
        let ratio = (2048. / screen_width).min(1600. / screen_height).min(1.);
        let w = (screen_width * ratio).round() as u32;
        let h = (screen_height * ratio).round() as u32;
        let points = screen_width / self.win.scale;
        thread::spawn(move || {
            let field = optics::photo(&path, w, h, 0.5)
                .ok()
                .map(|bg| optics::Field::new(&bg, points));
            let _ = tx.send(field);
        });
    }
    fn flush(&mut self) {
        if self.saved != self.model.prefs {
            if storage::replace(&self.settings, self.model.prefs.encode().as_bytes()).is_ok() {
                self.saved = self.model.prefs;
            } else {
                self.model.notify("Could not save preferences");
                self.dirty[0] = true;
            }
        }
    }
    fn paint(&mut self) -> windows::core::Result<()> {
        for s in SURFACES {
            let i = s as usize;
            if !self.dirty[i] {
                continue;
            }
            self.dirty[i] = false;
            if self.fullscreen
                || (s == Surface::Bar && !self.model.desktop())
                || (s == Surface::Pop && self.model.visible_panel().is_none())
                || (s == Surface::Dock && !self.model.dock_visible())
            {
                if s == Surface::Pop
                    && let Some((ptr, id)) = self.previous_focus.take()
                {
                    unsafe {
                        let old = windows::Win32::Foundation::HWND(ptr as _);
                        if id != 0
                            && system::identity(old) == id
                            && GetForegroundWindow() == self.win.pop()
                            && IsWindow(Some(old)).as_bool()
                            && IsWindowVisible(old).as_bool()
                        {
                            let _ = SetForegroundWindow(old);
                        }
                    }
                }
                if let Some(live) = &mut self.live {
                    live.hide(i);
                }
                self.win.hide(i);
                self.hits[i].clear();
                continue;
            }
            let frame = ui::draw(
                &mut self.fonts,
                &self.model,
                s,
                self.win.scale,
                self.model.backdrop.is_some(),
            );
            self.win.present(
                s,
                self.model.bounds(s),
                &frame,
                s == Surface::Pop && self.focus,
            )?;
            if let Some(live) = &mut self.live
                && !self.composition_failed
                && live
                    .present(
                        i,
                        self.win.handles[i],
                        self.win.point(self.model.bounds(s)),
                        &frame,
                        self.win.scale,
                    )
                    .is_err()
            {
                // Keep the layered surface operational if a driver declines the
                // brush or loses its target midway through an animation.
                self.composition_failed = true;
                for index in 0..3 {
                    live.hide(index);
                }
                self.fonts.windows.clear();
                self.dirty = [true; 3];
                return self.paint();
            }
            self.hits[i] = frame.hits;
        }
        self.focus = false;
        Ok(())
    }
    fn refresh_panel(&mut self) {
        if matches!(self.model.panel, Some(Panel::Windows | Panel::Search)) {
            self.model.tasks = system::tasks();
            self.model.select(0);
        }
        if self.model.panel == Some(Panel::Center) {
            self.read_audio();
            let _ = self.services.request.try_send(None);
        }
        self.focus = self.model.panel.is_some();
        if self.focus {
            let prev = unsafe { GetForegroundWindow() };
            if !prev.is_invalid() && !self.win.handles.contains(&prev) {
                self.previous_focus = Some((prev.0 as isize, system::identity(prev)));
            }
        }
    }
    fn read_audio(&mut self) {
        if !self.model.prefs.sound || self.drag.is_some() {
            return;
        }
        if self.audio.is_none() {
            self.audio = audio::Audio::open();
        }
        if !self
            .audio
            .as_mut()
            .is_some_and(|a| a.submit(audio::Intent::Read))
        {
            self.audio = None;
            self.model.status.volume = None;
            self.dirty[2] = true;
        }
    }
    fn audio_reply(&mut self) {
        let Some(audio) = self.audio.as_mut() else {
            return;
        };
        let writing = audio.writing();
        let Some(reply) = audio.poll() else { return };
        let changed = !matches!(reply, audio::Reply::Current(_));
        if changed
            && (matches!(self.drag, Some((_, Action::Volume)))
                || matches!(
                    self.model.motion.held,
                    Some((_, (_, Action::Volume | Action::Mute)))
                ))
        {
            self.cancel_pointer();
        }
        if changed && matches!(self.model.motion.focus, Some(Action::Volume | Action::Mute)) {
            self.model.motion.focus = None;
        }
        if changed && writing {
            self.model.notify(if reply == audio::Reply::Unavailable {
                "Audio output unavailable"
            } else {
                "Audio output changed"
            });
            self.dirty[0] = true;
            self.dirty[1] = true;
        }
        let levels = match reply {
            audio::Reply::Current(_)
                if matches!(self.drag, Some((_, Action::Volume)))
                    && self.pending_slide.is_some() =>
            {
                return;
            }
            audio::Reply::Current(v) | audio::Reply::Replaced(v) => Some(v),
            audio::Reply::Unavailable => None,
        };
        if self.model.status.volume != levels {
            self.model.status.volume = levels;
            self.dirty[2] |= self.model.panel == Some(Panel::Center);
        }
    }
    fn change_audio(&mut self, a: Action, pct: u8) {
        let Some((level, muted)) = self.model.status.volume else {
            return;
        };
        // Multiple physical pixels can map to the same integer level. Keep
        // the explicit release sample, even when the driver quantizes a value.
        if a == Action::Volume && self.drag.is_some() && level == pct {
            return;
        }
        let (intent, preview) = if a == Action::Mute {
            (audio::Intent::Toggle, (level, !muted))
        } else {
            (audio::Intent::Set(pct), (pct, muted))
        };
        if self
            .audio
            .as_mut()
            .is_some_and(|audio| audio.submit(intent))
        {
            self.model.status.volume = Some(preview);
        } else {
            self.audio = None;
            self.model.status.volume = None;
            self.model.notify("Audio output unavailable");
            self.dirty[0] = true;
            self.dirty[1] = true;
        }
        self.dirty[2] = true;
    }
    fn apply(&mut self) {
        if self.painting.is_some() {
            return;
        }
        let idx = self.model.prefs.wallpaper;
        let file = self.background.image(idx);
        let (tx, rx) = mpsc::channel();
        self.painting = Some(rx);
        self.model.notify("Preparing wallpaper…");
        thread::spawn(move || {
            let temp = file.with_extension("new.png");
            let ok = file.is_file()
                || (wallpaper::render(idx, 2560, 1600).save_png(&temp).is_ok()
                    && fs::rename(temp, file).is_ok());
            let _ = tx.send(ok.then_some(idx));
        });
    }
    fn tick(&mut self) {
        // A status tick also recovers a lost wake in a saturated message queue.
        self.audio_reply();
        if self.model.panel == Some(Panel::Center) {
            self.read_audio();
        }
        self.fullscreen_check();
        if let Some(rx) = &self.refraction
            && let Some(field) = match rx.try_recv() {
                Ok(field) => Some(field),
                Err(mpsc::TryRecvError::Disconnected) => Some(None),
                Err(_) => None,
            }
        {
            self.refraction = None;
            let screen = self.win.screen;
            let dpi = self.win.scale;
            self.fonts.source(
                field,
                Some((
                    (screen.right - screen.left) as f32 / dpi,
                    (screen.bottom - screen.top) as f32 / dpi,
                )),
            );
            self.fonts.offset = (
                (self.win.origin.x - screen.left) as f32 / dpi,
                (self.win.origin.y - screen.top) as f32 / dpi,
            );
            self.dirty = [true; 3];
        }
        let m = &mut self.model;
        let old = (
            m.status.clock.clone(),
            m.status.active.clone(),
            m.status.battery,
        );
        system::refresh(&mut m.status);
        if old.0 != m.status.clock || old.1 != m.status.active || old.2 != m.status.battery {
            self.dirty[0] = true;
        }
        if old.0 != m.status.clock {
            self.dirty[1] = true;
        }
        if !m.note.is_empty() && m.notice().is_empty() {
            m.note.clear();
            self.dirty[0] = true;
            self.dirty[1] = true;
        }
        if let Some(rx) = &self.shortcuts {
            match rx.try_recv() {
                Ok(apps) => {
                    m.apps = apps;
                    self.shortcuts = None;
                    self.dirty[2] = true;
                }
                Err(mpsc::TryRecvError::Disconnected) => self.shortcuts = None,
                Err(_) => (),
            }
        }
        if m.panel == Some(Panel::Center) {
            let _ = self.services.request.try_send(None);
        }
        while let Ok((media, network, refused)) = self.services.replies.try_recv() {
            if refused {
                m.notify("Player unavailable");
                self.dirty[0] = true;
                self.dirty[1] = true;
            }
            if m.status.media != media || m.status.network != network {
                m.status.media = media;
                m.status.network = network;
                self.dirty[2] = true;
            }
        }
        if let Some(rx) = &self.painting
            && let Some(index) = match rx.try_recv() {
                Ok(index) => Some(index),
                Err(mpsc::TryRecvError::Disconnected) => Some(None),
                Err(_) => None,
            }
        {
            self.painting = None;
            if index.is_some_and(|i| self.background.apply(i)) {
                m.backdrop = index;
                m.can_restore = true;
                m.notify("Wallpaper applied until exit");
                self.read_backdrop();
            } else {
                m.notify("Choose a static Windows picture first");
            }
            self.dirty = [true; 3];
        }
    }
    fn action(&mut self, a: Action, pct: u8) -> bool {
        use Action::*;
        let before = self.model.panel;
        let old_mode = self.model.prefs.mode;
        let was_waiting = self.model.reservation.pending();
        let was_solid = self.model.style().solid;
        if let Launch(app) = a {
            self.model.bounce = Some((app, self.model.time));
            self.model.aim(None);
        }
        let mut close = false;
        if let Some(cmd) = self.model.act(a, pct) {
            let ok = match cmd {
                Exit => return false,
                Apply => {
                    self.apply();
                    true
                }
                Restore => {
                    let ok = self.background.restore();
                    self.model.can_restore = self.background.pending();
                    if ok {
                        self.model.backdrop = None;
                        self.model.notify("Restored original picture");
                        self.read_backdrop();
                    }
                    ok
                }
                Mute | Volume => {
                    self.change_audio(cmd, pct);
                    return true;
                }
                Player(op) => self.services.request.try_send(Some(op)).is_ok(),
                Window(i, op) => {
                    let ok = self
                        .model
                        .tasks
                        .get(i)
                        .is_some_and(|t| system::control(t, op));
                    close = ok;
                    ok
                }
                System(uri) => {
                    close = true;
                    system::execute(Path::new(uri))
                }
                Launch(app) => {
                    close = true;
                    system::launch(app)
                }
                Shortcut(i) => {
                    close = true;
                    self.model
                        .apps
                        .get(i)
                        .is_some_and(|(_, p)| system::execute(p))
                }
                _ => false,
            };
            if !ok {
                self.model.notify("Action unavailable in Windows");
            }
        }
        if was_solid != self.model.style().solid {
            self.effects();
        }
        if self.model.prefs.mode != old_mode
            || (was_waiting && matches!(a, Mode(Experience::Desktop)))
        {
            self.relayout(true);
        }
        if close {
            self.previous_focus = None;
            self.model.open(None);
        }
        if before != self.model.panel {
            if self.drag.is_some() {
                self.cancel_pointer();
            }
            self.refresh_panel();
        }
        if self.model.reduced() || !self.model.prefs.zoom {
            self.model.aim(None);
        }
        if self.drag.is_none() {
            self.flush();
        }
        self.dirty = [true; 3];
        true
    }
    fn cancel_pointer(&mut self) {
        self.drag = None;
        self.pending_slide = None;
        self.model.cancel_input();
        self.pointer = None;
        unsafe {
            if self.win.handles.contains(&GetCapture()) {
                let _ = ReleaseCapture();
            }
        }
        self.flush();
        self.dirty = [true; 3];
    }
    fn update_scene(&mut self) {
        self.scene_changed();
        if self.model.desktop() && !self.fullscreen {
            let old = self.model.status.active.clone();
            let clock = self.model.status.clock.clone();
            system::refresh(&mut self.model.status);
            self.dirty[0] |= old != self.model.status.active || clock != self.model.status.clock;
            self.dirty[1] |= clock != self.model.status.clock;
        }
    }
    fn scene_changed(&mut self) {
        self.fullscreen_check();
        let visible = !self.fullscreen
            && !self.model.style().solid
            && !self.composition_failed
            && self.live.is_some();
        let windows = if visible {
            events::coverage(self.win.screen, self.win.origin, self.win.scale)
        } else {
            vec![]
        };
        if windows != self.fonts.windows {
            for surface in SURFACES {
                let b = self.model.bounds(surface);
                let overlaps = |items: &[Area]| {
                    items
                        .iter()
                        .filter_map(|&w| crate::paint::intersection(b, w))
                        .collect::<Vec<_>>()
                };
                if overlaps(&windows) != overlaps(&self.fonts.windows) {
                    self.dirty[surface as usize] = true;
                }
            }
            self.fonts.windows = windows;
        }
    }
    fn effects(&mut self) {
        let enabled = !self.model.style().solid && events::available();
        if enabled && self.live.is_none() {
            self.live = backdrop::Backdrops::new().ok();
        }
        self.composition_failed = !enabled || self.live.is_none();
        if let Some(live) = &mut self.live {
            for i in 0..3 {
                live.hide(i);
            }
        }
        self.scene_changed();
        self.dirty = [true; 3];
    }
    fn fullscreen_check(&mut self) {
        let full = system::covers_screen(self.win.screen);
        if full != self.fullscreen {
            self.fullscreen = full;
            if full {
                self.model.open(None);
                self.model.settle();
                self.cancel_pointer();
            }
            self.dirty = [true; 3];
        }
    }
    fn relayout(&mut self, force: bool) {
        let previous = (
            self.model.desktop(),
            self.model.w,
            self.model.h,
            self.win.scale,
            self.win.origin,
            self.win.screen,
        );
        if force {
            self.model.reservation = Reservation::default();
        }
        // During a display transition even the primary work area can be absent.
        // Retain the previous logical bounds until the next display notification.
        let _ = arrange(&mut self.win, &mut self.model);
        if force
            || previous
                != (
                    self.model.desktop(),
                    self.model.w,
                    self.model.h,
                    self.win.scale,
                    self.win.origin,
                    self.win.screen,
                )
        {
            self.cancel_pointer();
            self.read_backdrop();
            self.effects();
        }
    }
    fn mouse(&mut self, msg: &MSG, i: usize) -> bool {
        let x = (msg.lParam.0 as i16) as f32 / self.win.scale;
        let y = ((msg.lParam.0 >> 16) as i16) as f32 / self.win.scale;
        let surface = SURFACES[i];
        if msg.message == MOUSE_LEAVE {
            if self.pointer == Some(i) {
                self.pointer = None;
                self.model.hover = None;
                self.dirty[i] = true;
                self.model.aim(None);
            }
            return true;
        }
        if self.pointer != Some(i) {
            if let Some(prev) = self.pointer {
                self.dirty[prev] = true;
            }
            self.pointer = Some(i);
            let mut tracker = TRACKMOUSEEVENT {
                cbSize: size_of::<TRACKMOUSEEVENT>() as u32,
                dwFlags: TME_LEAVE,
                hwndTrack: msg.hwnd,
                dwHoverTime: 0,
            };
            unsafe {
                let _ = TrackMouseEvent(&raw mut tracker);
            }
        }
        let target = hit(&self.hits[i], x, y);
        let action = target.map(|(_, a)| a);
        if self.model.hover != action {
            self.model.hover = action;
            self.dirty[i] = true;
        }
        self.model.aim((i == 1).then_some((x, y)));
        if msg.message == WM_LBUTTONUP {
            if self.drag.is_some() && unsafe { GetCapture() } != msg.hwnd {
                self.cancel_pointer();
                return true;
            }
            let slide = self.drag.take();
            self.pending_slide = None;
            let release = self.model.release(surface, action);
            unsafe {
                let _ = ReleaseCapture();
            }
            self.dirty[i] = true;
            if let Some((r, a)) = slide {
                return self.action(a, r.percent(x));
            }
            if let Some(a) = release {
                return self.action(a, 0);
            }
            self.flush();
            return true;
        }
        if let Some((r, _)) = self.drag {
            if unsafe { GetCapture() } != msg.hwnd {
                self.cancel_pointer();
            } else {
                // Coalesce raw pointer reports until the next display tick. Mouse-up
                // always sends its own exact value, even between frames.
                self.pending_slide = Some(r.percent(x));
                return true;
            }
        }
        if msg.message == WM_LBUTTONDOWN
            && let Some((r, cmd)) = target
        {
            self.model.press(surface, (r, cmd));
            self.model.motion.spot = (x, y);
            self.dirty[i] = true;
            unsafe {
                let _ = SetCapture(msg.hwnd);
            }
            if matches!(cmd, Action::Tint | Action::Volume) {
                self.drag = target;
                return self.action(cmd, r.percent(x));
            }
        }
        true
    }
    fn key(&mut self, key: u16) -> bool {
        if self.model.panel.is_none() {
            return true;
        }
        self.dirty[2] = true;
        let list = matches!(self.model.panel, Some(Panel::Search | Panel::Windows));
        match VIRTUAL_KEY(key) {
            VK_ESCAPE => return self.action(Action::Dismiss, 0),
            VK_TAB => self
                .model
                .focus_step(&self.hits[2], unsafe { GetKeyState(VK_SHIFT.0 as i32) < 0 }),
            VK_UP | VK_DOWN if !list => self.model.focus_step(&self.hits[2], key == VK_UP.0),
            VK_LEFT | VK_RIGHT => {
                if let Some((a, v)) = self.model.adjust(if key == VK_LEFT.0 { -1 } else { 1 }) {
                    return self.action(a, v);
                }
            }
            VK_UP | VK_DOWN | VK_NEXT | VK_PRIOR => {
                self.model.motion.focus = None;
                self.model.select(match VIRTUAL_KEY(key) {
                    VK_UP => -1,
                    VK_DOWN => 1,
                    VK_NEXT => ROWS as i32,
                    _ => -(ROWS as i32),
                });
            }
            VK_RETURN | VK_SPACE if key != VK_SPACE.0 || !list => {
                if let Some(a) = self.model.focused()
                    && !matches!(a, Action::Volume | Action::Tint)
                {
                    return self.action(a, 0);
                }
            }
            _ => (),
        }
        true
    }
    fn next_status(&self, poll: bool) -> Option<Duration> {
        if self.refraction.is_some() || self.painting.is_some() || self.shortcuts.is_some() {
            return Some(Duration::from_millis(180));
        }
        if poll
            || self.fullscreen
            || !self.model.note.is_empty()
            || self.model.panel == Some(Panel::Center)
            || self.audio.as_ref().is_some_and(audio::Audio::writing)
        {
            return Some(Duration::from_secs(1));
        }
        if self.model.desktop() && !self.fullscreen {
            let time = unsafe { windows::Win32::System::SystemInformation::GetLocalTime() };
            return Some(Duration::from_millis(
                60_000 - u64::from(time.wSecond) * 1000 - u64::from(time.wMilliseconds) + 4,
            ));
        }
        None
    }
    fn retry_in(&self) -> Option<Duration> {
        if self.drag.is_some() || self.model.motion.held.is_some() {
            return None;
        }
        self.model.reservation.wait(Instant::now())
    }
    fn pump(&mut self) -> windows::core::Result<()> {
        let start = Instant::now();
        let bar = self.win.handles[0];
        self.model.motion.dock = rune_motion::SpringTrack::at_rest(0.);
        self.model.show_dock(true);
        let mut fast = self.model.moving();
        let mut scene_pending = false;
        let mut wake = wake::Wake::new();
        let watch = events::Watch::new(bar);
        self.effects();
        self.paint()?;
        // All HWNDs and COM objects used here belong to this STA.
        unsafe {
            loop {
                let poll = !watch.complete();
                let msg = wake.next(
                    start,
                    bar,
                    self.win.hz,
                    fast || self.pending_slide.is_some() || scene_pending,
                    self.next_status(poll)
                        .into_iter()
                        .chain(self.retry_in())
                        .min(),
                )?;
                if msg.message == WM_QUIT {
                    break;
                }
                self.model.time = start.elapsed().as_secs_f64();
                let index = self.win.handles.iter().position(|h| *h == msg.hwnd);
                let mut keep = true;
                match msg.message {
                    QUIT if index.is_some() => break,
                    WM_HOTKEY if msg.hwnd == bar => match msg.wParam.0 {
                        1 if !self.fullscreen => keep = self.action(Action::Open(Panel::Search), 0),
                        2 => break,
                        3 => {
                            self.model.show_dock(self.model.motion.dock.target() == 0.);
                            self.dirty[1] = true;
                        }
                        4 => {
                            self.win.select_pointer_screen();
                            self.relayout(true);
                        }
                        5 if !self.fullscreen => {
                            keep = self.action(
                                Action::Open(if self.model.desktop() {
                                    Panel::Settings
                                } else {
                                    Panel::Quick
                                }),
                                0,
                            )
                        }
                        _ => (),
                    },
                    audio::READY if msg.hwnd.is_invalid() => self.audio_reply(),
                    WM_TIMER if msg.hwnd == bar && msg.wParam.0 == IDLE => {
                        if self.retry_in() == Some(Duration::ZERO) {
                            self.relayout(false);
                        }
                        if poll || self.fullscreen {
                            self.scene_changed();
                        }
                        self.tick();
                    }
                    WM_TIMER if msg.hwnd == bar && msg.wParam.0 == ANIM => {
                        if scene_pending {
                            scene_pending = false;
                            events::ack();
                            self.update_scene();
                        }
                        if let Some(pct) = self.pending_slide.take()
                            && let Some((_, action)) = self.drag
                        {
                            if GetCapture() != self.win.pop() {
                                self.cancel_pointer();
                            } else {
                                keep = self.action(action, pct);
                            }
                        }
                        self.dirty[1] |= fast;
                        if self.model.pop_moving() || self.model.motion.exit.is_some() {
                            self.dirty[2] = true;
                        }
                        if self
                            .model
                            .motion
                            .contact
                            .is_some_and(|(s, _)| s == Surface::Bar)
                        {
                            self.dirty[0] = true;
                        }
                    }
                    WM_MOUSEMOVE | MOUSE_LEAVE | WM_LBUTTONDOWN | WM_LBUTTONUP
                        if index.is_some() =>
                    {
                        keep = self.mouse(&msg, index.unwrap())
                    }
                    WM_MOUSEWHEEL if msg.hwnd == self.win.pop() => {
                        self.model.select(if (msg.wParam.0 >> 16) as i16 > 0 {
                            -1
                        } else {
                            1
                        });
                        self.dirty[2] = true;
                    }
                    WM_KEYDOWN if msg.hwnd == self.win.pop() => {
                        let key = msg.wParam.0 as u16;
                        // Keep arrow-key repetition for adjustment. Toggle mute
                        // only once per physical Space/Enter press.
                        let repeat = msg.lParam.0 & (1 << 30) != 0;
                        if !(repeat
                            && matches!(VIRTUAL_KEY(key), VK_RETURN | VK_SPACE)
                            && self.model.motion.focus == Some(Action::Mute))
                        {
                            keep = self.key(key);
                        }
                        let _ = TranslateMessage(&msg);
                    }
                    WM_CHAR if msg.hwnd == self.win.pop() => {
                        if let Some(c) = char::from_u32(msg.wParam.0 as u32) {
                            self.model.type_char(c);
                            self.dirty[2] = true;
                        }
                    }
                    DISMISS
                        if msg.hwnd == self.win.pop()
                            && GetForegroundWindow() != self.win.pop() =>
                    {
                        self.cancel_pointer();
                        self.model.open(None);
                        self.dirty = [true; 3];
                    }
                    PICTURE_CHANGED if msg.hwnd == bar => self.read_backdrop(),
                    LOST if index.is_some()
                        && self.model.motion.held.is_some()
                        && GetCapture() != msg.hwnd =>
                    {
                        self.cancel_pointer()
                    }
                    EXPLORER if msg.hwnd == bar => {
                        self.win.detach();
                        self.relayout(self.model.reservation.pending());
                    }
                    DISPLAY if msg.hwnd == bar => self.relayout(self.model.reservation.pending()),
                    ACCESS if msg.hwnd == bar => {
                        self.tick();
                        self.model.sync_access(system::accessibility());
                        self.effects();
                    }
                    POSITION if index.is_some() => self.relayout(false),
                    FULLSCREEN if msg.hwnd == bar => self.update_scene(),
                    // Keep WinEvents coalesced until the frame that actually
                    // enumerates top-level windows, including during a drag.
                    events::SCENE if msg.hwnd == bar => scene_pending = true,
                    _ => {
                        let _ = TranslateMessage(&msg);
                        DispatchMessageW(&msg);
                    }
                }
                if !keep {
                    break;
                }
                let animate = self.model.moving() && !self.fullscreen;
                if fast && !animate {
                    self.model.motion.exit = None;
                    self.dirty = [true; 3];
                }
                fast = animate;
                // Coalesce redundant motion input until the next display tick.
                if msg.message == WM_MOUSEMOVE && (fast || self.pending_slide.is_some()) {
                    continue;
                }
                self.paint()?;
            }
        }
        self.flush();
        Ok(())
    }
}

fn arrange(win: &mut Windows, model: &mut Model) -> windows::core::Result<()> {
    let waiting = model.reservation.pending();
    (model.w, model.h) = model.reservation.place(
        model.prefs.mode == Experience::Desktop,
        Instant::now(),
        |desktop| win.layout(desktop),
    )?;
    if !waiting && model.reservation.pending() {
        model.notify("Menu bar unavailable. Quick tools active.");
    } else if waiting && model.desktop() {
        model.notify("Glass desktop restored");
    }
    Ok(())
}

pub fn run() -> Result<(), String> {
    unsafe {
        RoInitialize(RO_INIT_SINGLETHREADED).map_err(|e| e.to_string())?;
    }
    let _apartment = Apartment;
    if unsafe { FindWindowW(w!("LiquidDroid.Desktop.Surface.v1"), PCWSTR::null()) }.is_ok() {
        return Err("LiquidDroid is already running".into());
    }
    let dir = system::data_dir()?;
    let settings = dir.join("preferences.txt");
    let saved = fs::read_to_string(&settings)
        .map(|s| Prefs::parse(&s))
        .unwrap_or_default();
    let fonts = Resources::load()?;
    let mut win = Windows::new().map_err(|e| e.to_string())?;
    let mut model = Model::new(0., 0., saved);
    arrange(&mut win, &mut model).map_err(|e| e.to_string())?;
    model.sync_access(system::accessibility());
    let background = Background::new(&dir);
    model.can_restore = background.pending();
    model.tasks = system::tasks();
    system::refresh(&mut model.status);
    if model.can_restore {
        model.open(Some(Panel::Wallpaper));
        model.notify("Previous session • restore your picture");
    }
    let bar = win.handles[0];
    for (id, vk) in [(1, VK_SPACE), (2, VK_Q), (3, VK_D), (4, VK_M), (5, VK_G)] {
        if unsafe {
            RegisterHotKey(
                Some(bar),
                id,
                MOD_CONTROL | MOD_ALT | MOD_NOREPEAT,
                vk.0 as u32,
            )
        }
        .is_err()
        {
            model.notify("Shortcut in use • open the menu instead");
        }
    }
    let mut host = Host {
        live: None,
        composition_failed: false,
        win,
        model,
        fonts,
        hits: Default::default(),
        dirty: [true; 3],
        focus: false,
        drag: None,
        pending_slide: None,
        audio: None,
        pointer: None,
        fullscreen: false,
        previous_focus: None,
        settings,
        saved,
        background,
        refraction: None,
        painting: None,
        services: system::services(),
        shortcuts: Some(system::shortcuts()),
    };
    host.read_backdrop();
    let result = host.pump().map_err(|e| e.to_string());
    unsafe {
        for id in 1..=5 {
            let _ = UnregisterHotKey(Some(bar), id);
        }
    }
    result
}
