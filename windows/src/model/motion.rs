//! Retargetable presentation state shared by Win32 and the interactive preview.
use super::*;

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub enum Experience {
    #[default]
    Windows,
    Desktop,
}
#[derive(Default, Clone, Copy, Debug, PartialEq, Eq)]
pub struct Accessibility {
    pub reduce: bool,
    pub opaque: bool,
    pub contrast: bool,
    pub dark: bool,
}
pub struct Interaction {
    pub exit: Option<Panel>,
    pub reveal: SpringTrack,
    pub dock: SpringTrack,
    pub pressure: SpringTrack,
    pub spot: (f32, f32),
    pub held: Option<(Surface, Hit)>,
    pub contact: Option<(Surface, Hit)>,
    pub focus: Option<Action>,
    pub keyboard: bool,
    pub access: Accessibility,
    pub switched: bool,
}
impl Default for Interaction {
    fn default() -> Self {
        Self {
            exit: None,
            reveal: SpringTrack::at_rest(0.),
            dock: SpringTrack::at_rest(1.),
            pressure: SpringTrack::at_rest(0.),
            spot: (0., 0.),
            held: None,
            contact: None,
            focus: None,
            keyboard: false,
            access: Accessibility::default(),
            switched: false,
        }
    }
}

impl Model {
    pub fn desktop(&self) -> bool {
        self.prefs.mode == Experience::Desktop && !self.reservation.pending()
    }
    pub fn reduced(&self) -> bool {
        self.prefs.reduce || self.motion.access.reduce
    }
    pub fn style(&self) -> Prefs {
        let mut p = self.prefs;
        p.reduce = self.reduced();
        p.solid |= self.motion.access.opaque || self.motion.access.contrast;
        if p.follow || self.motion.access.contrast {
            p.light = !self.motion.access.dark;
        }
        p
    }
    pub fn sync_access(&mut self, a: Accessibility) {
        self.motion.access = a;
        if self.reduced() {
            self.settle();
            self.aim(None);
            self.bounce = None;
        }
    }
    pub fn settle(&mut self) {
        self.motion.reveal = SpringTrack::at_rest(if self.panel.is_some() { 1. } else { 0. });
        self.motion.dock = SpringTrack::at_rest(self.motion.dock.target());
        self.motion.pressure = SpringTrack::at_rest(0.);
        self.motion.exit = None;
        self.motion.contact = None;
    }
    pub fn show_dock(&mut self, show: bool) {
        let spring = (!self.reduced())
            .then(|| Spring::new(if show { 0.36 } else { 0.22 }, if show { 0.12 } else { 0. }));
        self.motion
            .dock
            .retarget(self.time, if show { 1. } else { 0. }, spring, 0.002);
    }
    pub fn transition(&mut self, to: Option<Panel>) {
        let previous = self.panel;
        if previous == to {
            return;
        }
        let reduce = self.reduced();
        let reversing = to.is_some() && self.motion.exit == to;
        self.motion.switched = previous.is_some() && to.is_some();
        if self.motion.switched || (to.is_some() && !reversing) {
            self.motion.reveal = SpringTrack::at_rest(if self.motion.switched { 0.44 } else { 0. });
        }
        self.motion.exit = if to.is_none() && !reduce {
            previous
        } else {
            None
        };
        let spring = (!reduce).then(|| {
            if to.is_some() {
                Spring::new(0.34, 0.105)
            } else {
                Spring::new(0.20, 0.)
            }
        });
        self.motion
            .reveal
            .retarget(self.time, if to.is_some() { 1. } else { 0. }, spring, 0.002);
        self.motion.focus = None;
        self.motion.held = None;
        self.motion.contact = None;
        self.motion.pressure = SpringTrack::at_rest(0.);
    }
    pub fn visible_panel(&self) -> Option<Panel> {
        self.panel.or_else(|| {
            self.motion
                .exit
                .filter(|_| !self.reduced() && self.motion.reveal.sample(self.time).0 > 0.008)
        })
    }
    pub fn pop_moving(&self) -> bool {
        !self.reduced()
            && (self.motion.reveal.is_moving(self.time)
                || self.motion.contact.is_some_and(|(s, _)| s == Surface::Pop)
                    && self.motion.pressure.is_moving(self.time))
    }
    pub fn dock_visible(&self) -> bool {
        self.motion.dock.target() > 0. || self.motion.dock.sample(self.time).0 > 0.008
    }
    pub fn press(&mut self, s: Surface, h: Hit) {
        self.motion.spot = (h.0.x + h.0.w * 0.5, h.0.y + h.0.h * 0.5);
        self.motion.held = Some((s, h));
        self.motion.contact = Some((s, h));
        self.motion.keyboard = false;
        self.motion.focus = None;
        let spring = (!self.reduced()).then(|| Spring::new(0.14, 0.));
        self.motion.pressure.retarget(self.time, 1., spring, 0.003);
    }
    pub fn pressure(&self, s: Surface, a: Action) -> f32 {
        if self
            .motion
            .contact
            .is_some_and(|(source, (_, act))| source == s && act == a)
        {
            self.motion.pressure.sample(self.time).0.clamp(0., 1.)
        } else {
            0.
        }
    }
    pub fn release(&mut self, s: Surface, hover: Option<Action>) -> Option<Action> {
        let held = self.motion.held.take()?;
        let spring = (!self.reduced()).then(|| Spring::new(0.27, 0.16));
        self.motion.pressure.retarget(self.time, 0., spring, 0.003);
        (held.0 == s && hover == Some(held.1.1)).then_some(held.1.1)
    }
    pub fn cancel_input(&mut self) {
        self.motion.held = None;
        self.motion.contact = None;
        self.motion.pressure = SpringTrack::at_rest(0.);
        self.hover = None;
        self.aim(None);
    }
    pub fn focus_step(&mut self, hits: &[Hit], back: bool) {
        if hits.is_empty() {
            return;
        }
        self.motion.keyboard = true;
        let current = hits.iter().position(|(_, a)| self.motion.focus == Some(*a));
        let i = match (current, back) {
            (None, false) => 0,
            (None, true) => hits.len() - 1,
            (Some(i), true) => (i + hits.len() - 1) % hits.len(),
            (Some(i), false) => (i + 1) % hits.len(),
        };
        self.motion.focus = Some(hits[i].1);
    }
    pub fn focused(&self) -> Option<Action> {
        self.motion.focus.or_else(|| self.current())
    }
    pub fn adjust(&self, direction: i8) -> Option<(Action, u8)> {
        let a = self.motion.focus?;
        let level = match a {
            Action::Tint => self.prefs.tint,
            Action::Volume => self.status.volume?.0,
            _ => return None,
        };
        Some((a, level.saturating_add_signed(direction * 5).min(100)))
    }
}

#[cfg(any(windows, test))]
pub fn covers_monitor(client: [i32; 4], monitor: [i32; 4], framed: bool) -> bool {
    !framed
        && client[0] <= monitor[0]
        && client[1] <= monitor[1]
        && client[2] >= monitor[2]
        && client[3] >= monitor[3]
}
