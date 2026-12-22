//! A tab accessory moves inline on a deliberate scroll. Only the visible
//! tab presentation is interactive while the two states crossfade.
use super::{PageState, Tab};
use crate::{Glass, dynamics::Spring};
use rune::{Color, El, Icon, ScrollSource, Tx, el, icon};

#[derive(Clone, Copy, Debug, Default)]
pub(super) struct Minimization {
    compact: bool,
    held: bool,
    anchor: f32,
    offset: f32,
    motion: Spring,
}

impl Minimization {
    pub(super) fn scroll(&mut self, y: f32, extent: f32, source: ScrollSource) -> bool {
        if !y.is_finite() || !extent.is_finite() {
            return false;
        }
        let y = y.clamp(0., extent.max(0.));
        self.offset = y;
        if self.held {
            self.anchor = y;
            return false;
        }
        let previous = self.compact;
        if y <= 8. || extent < 44. {
            self.expand();
        } else if source != ScrollSource::Direct {
            self.anchor = y;
        } else if self.compact {
            self.anchor = self.anchor.max(y);
            if self.anchor - y >= 20. {
                self.expand();
            }
        } else {
            self.anchor = self.anchor.min(y);
            if y - self.anchor >= 36. {
                self.compact = true;
                self.motion.retarget(1.);
                self.anchor = y;
            }
        }
        previous != self.compact
    }
    fn expand(&mut self) {
        self.compact = false;
        self.motion.retarget(0.);
        self.anchor = self.offset;
    }
    fn pressed(&mut self, value: bool) {
        self.held = value;
        self.anchor = self.offset;
        if !value && self.offset <= 8. {
            self.expand();
        }
    }
    fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if self.held || !self.motion.active() {
            return false;
        }
        if reduced {
            self.motion.finish();
        } else {
            self.motion.step(dt, 0.34);
        }
        true
    }
}

impl PageState {
    /// Enable before sending scroll offsets. Set it to false to reset the bar.
    pub fn set_accessory(&mut self, enabled: bool) {
        if enabled {
            self.accessory.get_or_insert_with(Default::default);
        } else {
            self.accessory = None;
        }
    }
    pub fn expand_tabs(&mut self) {
        if let Some(bar) = &mut self.accessory {
            bar.expand();
        }
    }
    pub fn accessory_progress(&self) -> f32 {
        self.accessory
            .map_or(0., |a| a.motion.position().clamp(0., 1.))
    }
    /// Advance this on the same clock as TabState. Wake again while true.
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        self.accessory.as_mut().is_some_and(|a| a.tick(dt, reduced))
    }
}

/// A compact secondary action such as playback or a recording control.
#[derive(Clone, Copy)]
pub struct TabAccessory<'a> {
    pub title: &'a str,
    pub icon: &'static Icon,
    pub action: &'a str,
    pub action_icon: &'static Icon,
    pub expand_label: &'a str,
}

impl Glass {
    /// Put this element in the scaffold footer and reserve an extra 64 points
    /// below the content. The accessory keeps the same key during minimization.
    pub fn tab_accessory<S: 'static>(
        self,
        key: &str,
        w: f32,
        bar: El,
        selected: Tab<'_>,
        accessory: TabAccessory<'_>,
        page: &PageState,
        access: impl Fn(&mut S) -> &mut PageState + Copy + 'static,
        on_action: impl Fn(&mut S) + 'static,
    ) -> El {
        let p = if w >= 188. {
            page.accessory_progress()
        } else {
            0.
        };
        let moving = p > 0. && p < 1.;
        let mut wrap = el().size(w, 66.).instant_changes();
        if p < 0.65 {
            let bar = if moving {
                let bar = bar.opacity((1. - p / 0.65).clamp(0., 1.));
                if p > 0.29 {
                    bar.inert().a11y_hidden()
                } else {
                    bar
                }
            } else {
                bar
            };
            wrap = wrap.child(bar.absolute(0., 8. * p));
        }
        let pressed = move |s: &mut S, down: bool, tx: &mut Tx| {
            if let Some(bar) = &mut access(s).accessory {
                bar.pressed(down);
                if !down {
                    tx.wake_after(std::time::Duration::ZERO);
                }
            }
        };
        if p > 0.30 {
            let x = if self.rtl { w - 54. } else { 0. };
            let button = self
                .surface(el().size(54., 54.).center(), 27.)
                .key(format!("{key}-expand"))
                .label(format!("{}, {}", accessory.expand_label, selected.label))
                .role("button")
                .on_pressing_change(pressed)
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    let tabs = access(s);
                    if tabs.accessory.as_ref().is_some_and(|bar| bar.compact) {
                        tabs.expand_tabs();
                        tx.haptic(crate::feedback::ACTIVATE);
                    }
                    tx.wake_after(std::time::Duration::ZERO);
                })
                .child(icon(selected.icon, 24.).color(self.accent()).a11y_hidden());
            let button = self.pressable(button).absolute(x, 6.);
            let button = if moving {
                let button = button.opacity(((p - 0.30) / 0.45).clamp(0., 1.));
                if p < 0.45 {
                    button.inert().a11y_hidden()
                } else {
                    button
                }
            } else {
                button
            };
            wrap = wrap.child(button);
        }
        let width = (w - 62. * p).max(1.);
        let x = if self.rtl { 0. } else { w - width };
        let y = -62. + 68. * p;
        let mut strip = self
            .surface(
                el().size(width, 54.)
                    .shadow(2., 7., Color::BLACK.alpha(0.09)),
                27.,
            )
            .absolute(x, y)
            .key(key)
            .instant_changes();
        let glyph = width >= 149.;
        let start = if glyph { 53. } else { 13. };
        if glyph {
            let ix = if self.rtl { width - 44. } else { 10. };
            strip = strip.child(
                el().absolute(ix, 10.)
                    .size(34., 34.)
                    .center()
                    .radius(9.)
                    .fill(self.accent().alpha(0.15))
                    .child(icon(accessory.icon, 19.).color(self.accent()).a11y_hidden()),
            );
        }
        if width >= 100. {
            let tx = if self.rtl { 54. } else { start };
            strip = strip.child(
                self.chrome_label(accessory.title, 15., 610., self.ink())
                    .absolute(tx, 17.)
                    .truncate()
                    .max_w((width - 54. - start).max(1.))
                    .a11y_hidden(),
            );
        }
        let hit = el()
            .size(50., 50.)
            .radius(25.)
            .center()
            .key(format!("{key}-action"))
            .role("button")
            .label(format!("{}, {}", accessory.action, accessory.title))
            .press_fill(self.ink().alpha(0.10))
            .on_pressing_change(pressed)
            .on_press(crate::feedback::action(on_action))
            .child(
                icon(accessory.action_icon, 23.)
                    .color(self.ink())
                    .a11y_hidden(),
            );
        let play_x = if self.rtl { 2. } else { (width - 52.).max(0.) };
        wrap.child(strip.child(self.pressable(hit).absolute(play_x, 2.)))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use ScrollSource::*;
    #[test]
    fn bounce_does_not_toggle_and_momentum_returns_to_top() {
        let mut a = Minimization::default();
        assert!(!a.scroll(-100., 300., Direct));
        assert!(!a.scroll(95., 28., Direct));
        assert!(!a.scroll(0., 300., Direct));
        assert!(!a.scroll(19., 300., Direct));
        assert!(a.scroll(40., 300., Direct));
        assert!(a.compact);
        assert!(!a.scroll(355., 300., Direct));
        assert!(!a.scroll(295., 300., EdgeReturn));
        assert!(a.compact);
        assert!(a.scroll(0., 300., Momentum));
        assert!(!a.compact);
    }
    #[test]
    fn press_reversal_and_reduced_motion() {
        let mut a = Minimization::default();
        assert!(a.scroll(64., 400., Direct));
        assert!(a.tick(1. / 60., false));
        let now = a.motion.position();
        a.pressed(true);
        assert!(!a.scroll(39., 400., Direct));
        assert!(!a.tick(1. / 60., false));
        assert_eq!(a.motion.position(), now);
        a.pressed(false);
        assert!(!a.scroll(27., 400., Direct));
        assert!(a.scroll(18., 400., Direct));
        assert!(a.tick(0., true));
        assert_eq!(a.motion.position(), 0.);
        assert!(!a.tick(1. / 60., false));
    }
}
