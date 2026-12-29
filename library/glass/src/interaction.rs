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
    segment: Option<SegmentPress>,
}

// Touching a different segment tints the label without moving the lens.
struct SegmentPress {
    key: Rc<str>,
    index: usize,
    from: f32,
    elapsed: f32,
    held: bool,
}
impl SegmentPress {
    fn duration(&self) -> f32 {
        if self.held { 0.060 } else { 0.140 }
    }
    fn amount(&self) -> f32 {
        let t = (self.elapsed / self.duration()).clamp(0., 1.);
        let target = if self.held { 1. } else { 0. };
        self.from + (target - self.from) * rune::Easing::cubic(0.4, 0., 0.2, 1.).eval(t)
    }
}
impl ControlMotion {
    /// Advance from the same poll callback as navigation and sheets. Returns
    /// true when another frame is needed, including the final resting frame.
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        let mut tinted = false;
        if let Some(press) = &mut self.segment {
            let end = press.duration();
            if press.elapsed < end {
                press.elapsed = if reduced {
                    end
                } else {
                    (press.elapsed + dt.max(0.) as f32).min(end)
                };
                tinted = true;
            }
            if !press.held && press.elapsed >= end {
                self.segment = None;
            }
        }
        if self.focus.is_none() {
            return tinted;
        }
        let was_active = self.lens.active();
        self.lens.advance(dt, reduced);
        if !self.down && !self.lens.active() {
            self.focus = None;
        }
        was_active || tinted
    }
    pub fn cancel(&mut self) {
        *self = Self::default();
    }
    /// Move the same thumb as a tap when the host changes a switch binding.
    /// Call once on a change, then advance with the existing poll callback.
    /// No input, haptics or change events are generated.
    pub fn switch_value(&mut self, key: &str, from: bool, to: bool) {
        let x = |v: bool| {
            if v {
                crate::controls::SWITCH_TRAVEL
            } else {
                0.
            }
        };
        self.release_value(key, LensProfile::Switch, x(from), x(to));
    }
    /// Move the selection of an equal-width segment row after an external
    /// value change. Positions are in the control's logical coordinate space.
    pub fn segment_value(&mut self, key: &str, width: f32, count: usize, from: usize, to: usize) {
        if count == 0 || !width.is_finite() || width <= 0. {
            return;
        }
        let cell = width.max(1.) / count as f32;
        let x = |i: usize| (i.min(count - 1) as f32) * cell;
        self.release_value(key, LensProfile::Segment, x(from), x(to));
    }
    fn release_value(&mut self, key: &str, profile: LensProfile, from: f32, to: f32) {
        if from == to || self.down {
            return;
        }
        // Use the gesture release path so a second update during motion
        // retargets the live spring with its current velocity.
        Driver {
            binding: Some((Rc::from(key), |state: &mut Self| state)),
            profile,
        }
        .release(self, from, to);
    }
    pub fn preview(&self, key: &str, reduced: bool) -> Option<LensPose> {
        (self.focus.as_deref() == Some(key)).then(|| self.lens.pose(reduced))
    }
    pub(crate) fn segment_press(&self, key: &str, index: usize) -> f32 {
        self.segment
            .as_ref()
            .filter(|p| p.key.as_ref() == key && p.index == index)
            .map_or(0., SegmentPress::amount)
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
    pub fn observe_segment(&self, element: El, index: usize, secondary: rune::Color) -> El {
        let Some((key, get)) = self.binding.clone() else {
            let easing = rune::Easing::cubic(0.4, 0., 0.2, 1.);
            return element.press_color(secondary).press_motion(
                rune::Curve::tween(0.060, easing),
                rune::Curve::tween(0.140, easing),
            );
        };
        // A scroll container delays generic button visuals. Observe the
        // actual press without claiming a drag or committing a selection.
        element
            .pressing_tracks_bounds()
            .on_pressing_change(move |s: &mut S, held, tx: &mut Tx| {
                let motion = get(s);
                let from = motion.segment_press(&key, index);
                if !held && from == 0. {
                    return;
                }
                motion.segment = Some(SegmentPress {
                    key: key.clone(),
                    index,
                    from,
                    elapsed: if held { 1. / 120. } else { 0. },
                    held,
                });
                tx.wake_after(std::time::Duration::ZERO);
            })
    }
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

#[cfg(test)]
mod value_tests {
    use super::*;

    #[test]
    fn switch_binding_reverses_a_moving_thumb_without_a_jump() {
        let mut motion = ControlMotion::default();
        motion.switch_value("audio", false, false);
        assert!(!motion.tick(0., false));
        motion.switch_value("audio", false, true);
        assert!(motion.tick(0.033, false));
        let mid = motion.preview("audio", false).unwrap().center;
        assert!(mid > 0. && mid < crate::controls::SWITCH_TRAVEL);
        motion.switch_value("audio", true, false);
        assert_eq!(motion.preview("audio", false).unwrap().center, mid);
        for _ in 0..120 {
            motion.tick(1. / 60., false);
        }
        assert!(motion.preview("audio", false).is_none());
        assert!(!motion.tick(0.1, false));
    }

    #[test]
    fn segment_updates_validate_geometry_and_honor_reduced_motion() {
        let mut motion = ControlMotion::default();
        motion.segment_value("period", f32::NAN, 3, 1, 2);
        motion.segment_value("period", 96., 0, 1, 2);
        assert!(!motion.tick(0., false));
        motion.segment_value("period", 300., 3, 1, 2);
        assert_eq!(motion.preview("period", false).unwrap().center, 100.);
        assert_eq!(motion.preview("period", true).unwrap().center, 200.);
        assert!(motion.tick(0., true));
        assert!(!motion.tick(0., true));
        assert!(motion.preview("period", false).is_none());
    }
}
