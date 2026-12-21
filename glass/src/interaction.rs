//! Transient motion lives in the host state. A pointer can leave an element
//! without committing its preview or starting a second animation clock.
use crate::{
    Glass,
    dynamics::{Lens, LensPose, LensProfile},
};
use rune::{El, Tx};
use std::rc::Rc;

#[derive(Default)]
pub struct ControlMotion {
    focus: Option<Rc<str>>,
    lens: Lens,
    down: bool,
    drag: bool,
}
impl ControlMotion {
    /// Advance from the same poll callback as navigation and sheets. Returns
    /// true when another frame is needed, including the final resting frame.
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if self.focus.is_none() {
            return false;
        }
        let was_active = self.lens.active();
        self.lens.advance(dt, reduced);
        if !self.down && !self.lens.active() {
            self.focus = None;
        }
        was_active
    }
    pub fn cancel(&mut self) {
        *self = Self::default();
    }
    pub fn preview(&self, key: &str, reduced: bool) -> Option<LensPose> {
        (self.focus.as_deref() == Some(key)).then(|| self.lens.pose(reduced))
    }
}
pub struct Controls<'a, S> {
    pub(crate) glass: Glass,
    pub(crate) bind: Option<(&'a ControlMotion, fn(&mut S) -> &mut ControlMotion)>,
}
impl Glass {
    /// Bind once per view. Buttons and tab bars have their own motion.
    pub fn controls<S>(
        self,
        motion: &ControlMotion,
        access: fn(&mut S) -> &mut ControlMotion,
    ) -> Controls<'_, S> {
        Controls {
            glass: self,
            bind: Some((motion, access)),
        }
    }
    pub(crate) fn plain<S>(self) -> Controls<'static, S> {
        Controls {
            glass: self,
            bind: None,
        }
    }
}

pub(crate) struct Driver<S> {
    binding: Option<(Rc<str>, fn(&mut S) -> &mut ControlMotion)>,
    profile: LensProfile,
}
impl<S> Clone for Driver<S> {
    fn clone(&self) -> Self {
        Self {
            binding: self.binding.clone(),
            profile: self.profile,
        }
    }
}
impl<S: 'static> Controls<'_, S> {
    pub(crate) fn driver(&self, key: &str, profile: LensProfile) -> (Driver<S>, Option<LensPose>) {
        match self.bind {
            Some((motion, access)) => (
                Driver {
                    binding: Some((Rc::from(key), access)),
                    profile,
                },
                motion.preview(key, self.glass.reduced_motion),
            ),
            None => (
                Driver {
                    binding: None,
                    profile,
                },
                None,
            ),
        }
    }
}
impl<S: 'static> Driver<S> {
    fn aim(&self, s: &mut S, initial: f32, to: f32, down: bool, drag: bool) {
        let Some((key, get)) = &self.binding else {
            return;
        };
        let state = get(s);
        if state.focus.as_deref() != Some(key.as_ref()) {
            if !down && initial == to {
                return;
            }
            state.focus = Some(key.clone());
            state.lens = Lens::for_control(initial, self.profile);
        }
        state.down = down;
        state.drag = drag;
        state.lens.target(to, down);
    }
    pub fn follow(&self, s: &mut S, initial: f32, to: f32) {
        self.aim(s, initial, to, true, true);
    }
    pub fn release(&self, s: &mut S, initial: f32, to: f32) {
        self.aim(s, initial, to, false, false);
    }
    pub fn observe(&self, element: El, start: f32) -> El {
        if self.binding.is_none() {
            return element;
        }
        let handle = self.clone();
        element.on_pressing_change(move |s: &mut S, down, tx: &mut Tx| {
            if down {
                handle.aim(s, start, start, true, false);
            } else if let Some((key, get)) = &handle.binding {
                let state = get(s);
                // A drag claims the pointer and completes via its own up/cancel.
                if state.focus.as_deref() != Some(key.as_ref()) || state.drag || !state.down {
                    return;
                }
                handle.release(s, start, start);
            }
            tx.wake_after(std::time::Duration::ZERO);
        })
    }
}
