//! Present these after page content, in the same Rune root as the sampled scene.
use crate::{
    Emphasis, Glass,
    detents::destination,
    dynamics::{Spring, rubber_band},
    label,
};
use rune::{Color, El, Haptic, Phase, ScrollSpec, Tx, col, el, row};
use std::rc::Rc;

/// Current sheet geometry expressed as a fraction of the maximum height.
/// Only the grabber owns vertical pan. The body retains independent scrolling.
#[derive(Default, Clone, Copy, Debug)]
pub struct SheetState {
    height: Spring,
    detent: usize,
    dragging: bool,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Detent {
    Closed,
    Medium,
    Large,
}

impl SheetState {
    const STOPS: [f32; 3] = [0., 0.56, 1.];
    pub fn show(&mut self, to: Detent) {
        self.detent = to as usize;
        self.dragging = false;
        self.height.retarget(Self::STOPS[self.detent]);
    }
    pub fn dismiss(&mut self) {
        self.show(Detent::Closed);
    }
    pub fn mounted(self) -> bool {
        self.detent != 0 || self.height.active() || self.dragging
    }
    pub fn fraction(self) -> f32 {
        self.height.position().max(0.)
    }
    pub fn target(self) -> Detent {
        [Detent::Closed, Detent::Medium, Detent::Large][self.detent]
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if self.dragging || !self.height.active() {
            return false;
        }
        if reduced {
            self.height.finish();
        } else {
            self.height.step(dt, 0.335);
        }
        true
    }
    fn pull(&mut self, start: f32, dy: f32, available: f32) {
        self.dragging = true;
        let raw = start * available - dy;
        let height = if raw > available {
            available + rubber_band(raw - available, 55.)
        } else {
            raw.max(0.)
        };
        self.height = Spring::at(height / available);
    }
    fn release(&mut self, start: f32, dy: f32, velocity: f32, available: f32, cancelled: bool) {
        let stops = Self::STOPS.map(|v| v * available);
        let offset = dy + (Self::STOPS[self.detent] - start) * available;
        self.detent = destination(self.detent, &stops, offset, velocity, cancelled);
        self.dragging = false;
        let speed = if cancelled {
            0.
        } else {
            (-velocity / available).clamp(-4., 4.)
        };
        self.height.release(Self::STOPS[self.detent], speed);
    }
}

/// A reversible envelope for alerts and anchored menus. The critical response
/// reaches 99.9% in 404 ms for alerts, including when the display rate changes.
#[derive(Clone, Copy, Default, Debug)]
pub struct Presentation {
    progress: f32,
    start: f32,
    elapsed: f64,
    visible: bool,
}
impl Presentation {
    pub fn set(&mut self, visible: bool) {
        if visible != self.visible {
            self.visible = visible;
            self.start = self.progress;
            self.elapsed = 0.;
        }
    }
    pub fn mounted(self) -> bool {
        self.visible || self.progress > 0.
    }
    pub fn progress(self) -> f32 {
        self.progress
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        let goal = f32::from(self.visible);
        if self.progress == goal {
            return false;
        }
        self.elapsed += dt.max(0.);
        let x = self.elapsed * 22.8549844663;
        self.progress = if reduced || self.elapsed >= 0.404 {
            goal
        } else {
            goal + (self.start - goal) * ((1. + x) * (-x).exp()) as f32
        };
        true
    }
}

/// A point or the whole visible rectangle of the invoking control.
#[derive(Clone, Copy)]
pub struct AnchorRect([f32; 4]);
impl From<[f32; 2]> for AnchorRect {
    fn from([x, y]: [f32; 2]) -> Self {
        Self([x, y, 0., 0.])
    }
}
impl From<[f32; 4]> for AnchorRect {
    fn from(rect: [f32; 4]) -> Self {
        Self(rect)
    }
}

/// Safe area and keyboard are already subtracted from the presentation bounds.
#[derive(Clone, Copy, Debug)]
pub struct Bounds {
    pub x: f32,
    pub y: f32,
    pub width: f32,
    pub height: f32,
}
impl Bounds {
    pub fn from_window<S: 'static>(cx: &rune::Cx<S>) -> Self {
        let (w, h) = cx.window_size();
        let [top, right, bottom, left] = cx.safe_area();
        Self {
            x: left,
            y: top,
            width: (w - left - right).max(1.),
            height: (h - top - bottom.max(cx.keyboard_inset())).max(1.),
        }
    }
    pub fn center(self) -> [f32; 2] {
        [self.x + self.width * 0.5, self.y + self.height * 0.5]
    }
    pub fn sheet_width(self) -> f32 {
        (self.width - 16.).clamp(1., 560.)
    }
    /// The current position includes the calling scroll viewport's offset.
    pub fn anchor<S: 'static>(self, cx: &rune::Cx<S>, key: &str) -> [f32; 4] {
        cx.window_layout(key)
            .filter(|r| r[2] > 0. && r[3] > 0. && r.iter().all(|x| x.is_finite()))
            .unwrap_or_else(|| {
                let [x, y] = self.center();
                [x, y, 0., 0.]
            })
    }

    pub fn anchored(self, anchor: impl Into<AnchorRect>, size: [f32; 2]) -> [f32; 2] {
        let [w, h] = size;
        let [left, top, width, height] = anchor.into().0;
        let x = (left + width * 0.5 - w / 2.)
            .clamp(self.x + 8., (self.x + self.width - w - 8.).max(self.x + 8.));
        let below = top + height + 10.;
        let y = if below + h + 8. <= self.y + self.height {
            below
        } else {
            top - h - 10.
        };
        [
            x,
            y.clamp(
                self.y + 8.,
                (self.y + self.height - h - 8.).max(self.y + 8.),
            ),
        ]
    }
}

fn dim(level: f32) -> El {
    el().absolute(0., 0.)
        .w_full()
        .h_full()
        .fill(Color::BLACK.alpha(level.clamp(0., 1.)))
}

impl Glass {
    /// Call from a root whose size matches the Rune window. Supply the same `SheetState`
    /// to the view and the mutable accessor. See `SheetState::tick` for the poll hook.
    pub fn bottom_sheet<S: 'static>(
        self,
        key: &str,
        title: &str,
        bounds: Bounds,
        state: &SheetState,
        access: impl Fn(&mut S) -> &mut SheetState + Copy + 'static,
        content: El,
    ) -> El {
        if !state.mounted() {
            return el().absolute(0., 0.);
        }
        let w = bounds.sheet_width();
        let available = (bounds.height - 18.).max(1.);
        let h = (available * state.fraction()).max(1.);
        let x = bounds.x + (bounds.width - w) * 0.5;
        let y = bounds.y + bounds.height - h - 8.;
        let handle = el()
            .key(format!("{key}-handle"))
            .size(w, 72.)
            .center()
            .label(if state.detent == 2 {
                "Collapse sheet"
            } else {
                "Expand sheet"
            })
            .role("button")
            .focusable(true)
            .on_press(move |s: &mut S| {
                let sh = access(s);
                sh.show(if sh.detent == 2 {
                    Detent::Medium
                } else {
                    Detent::Large
                });
            })
            .claims_drag_axis(false)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                let sheet = access(s);
                match d.phase {
                    Phase::Down => {
                        d.data = sheet.fraction();
                        sheet.pull(d.data, 0., available);
                    }
                    Phase::Move => sheet.pull(d.data, d.dy, available),
                    Phase::Up => {
                        let from = sheet.detent;
                        sheet.release(d.data, d.dy, d.velocity()[1], available, d.cancelled());
                        if sheet.detent != from {
                            tx.haptic(Haptic::Selection);
                        }
                    }
                }
            })
            .child(
                el().absolute((w - 38.) * 0.5, 7.)
                    .size(38., 5.)
                    .radius(2.5)
                    .fill(self.ink().alpha(0.22)),
            )
            .child(
                label(title, 17., 620., self.ink())
                    .max_w(w - 118.)
                    .offset(0., 4.)
                    .a11y_hidden(),
            );
        let close = self
            .icon_button(
                &format!("{key}-close"),
                "Close",
                &crate::symbols::CLOSE,
                move |s: &mut S| access(s).dismiss(),
            )
            .absolute(if self.rtl { 14. } else { w - 62. }, 15.);
        let body = col()
            .key(format!("{key}-body"))
            .size((w - 32.).max(1.), (h - 80.).max(1.))
            .scroll(ScrollSpec::default())
            .child(content);
        let sheet = self
            .panel(
                col()
                    .key(key)
                    .absolute(x, y)
                    .size(w, h)
                    .instant_entrances()
                    .clip_rounded(32.)
                    .items_center(),
                32.,
            )
            .role("dialog")
            .label(title)
            .modal(true, move |s: &mut S| access(s).dismiss())
            .on_back_gesture(move |s: &mut S, event, tx| {
                // Predictive back already supplies an eased progress value.
                tx.instant();
                use rune::BackGestureEvent::*;
                let sheet = access(s);
                match event {
                    Started { .. } => sheet.dragging = true,
                    Progressed { progress, .. } => {
                        if !self.reduced_motion {
                            sheet.height = Spring::at(
                                SheetState::STOPS[sheet.detent] * (1. - 0.65 * progress),
                            );
                        }
                    }
                    Cancelled => sheet.show(sheet.target()),
                    Committed => sheet.dismiss(),
                }
                true
            })
            // A moving panel can temporarily lose the pooled blur. Bound the
            // maximum contrast of underlying text throughout the gesture.
            .child(
                el().absolute(0., 0.)
                    .size(w, h)
                    .radius(32.)
                    .fill(self.body().alpha(if self.dark { 0.68 } else { 0.78 }))
                    .a11y_hidden(),
            )
            .child(handle)
            .child(body)
            .child(close);
        dim(state.fraction().min(0.7) * 0.46).child(sheet)
    }

    pub fn alert<S: 'static>(
        self,
        bounds: Bounds,
        progress: f32,
        title: &str,
        message: &str,
        confirm: &str,
        cancel: &str,
        on_result: impl Fn(&mut S, bool) + 'static,
    ) -> El {
        let f = Rc::new(on_result);
        let dismiss = f.clone();
        let no = f.clone();
        let w = (bounds.width - 40.).clamp(1., 330.);
        let p = progress.clamp(0., 1.);
        let h = (191. + 100. * (self.text_scale - 1.).max(0.)).min(bounds.height);
        let [x, y] = bounds.center();
        let action_w = ((w - 42.) * 0.5).max(48.);
        let buttons = row()
            .gap(10.)
            .dir(if self.rtl {
                rune::Direction::Rtl
            } else {
                rune::Direction::Ltr
            })
            .child(
                self.pressable(
                    el().size(action_w, 50.)
                        .center()
                        .key("alert-cancel")
                        .role("button")
                        .label(cancel)
                        .radius(25.)
                        .fill(self.ink().alpha(0.065)),
                )
                .on_press(move |s: &mut S| no(s, false))
                .child(label(cancel, 17., 530., self.ink()).a11y_hidden()),
            )
            .child(self.button(
                "alert-confirm",
                confirm,
                action_w,
                Emphasis::Prominent,
                move |s: &mut S| f(s, true),
            ));
        let alert = self
            .panel(
                col()
                    .key("alert")
                    .size(w, h)
                    .absolute(x - w * 0.5, y - h * 0.5)
                    .items_center()
                    .clip_rounded(32.)
                    .role("alertdialog")
                    .label(title)
                    .modal(false, move |s: &mut S| dismiss(s, false)),
                32.,
            )
            .scale(if self.reduced_motion {
                1.
            } else {
                1. + 0.2 * (1. - p)
            })
            .child(
                col()
                    .size(w, h)
                    .scroll(ScrollSpec::default())
                    .items_center()
                    .pt(23.)
                    .pb(15.)
                    .gap(11.)
                    .child(
                        self.content_label(title, 18., 650., self.ink())
                            .w(w - 48.)
                            .wrap(),
                    )
                    .child(
                        self.content_label(message, 16., 420., self.muted())
                            .w(w - 48.)
                            .min_h(58.)
                            .wrap(),
                    )
                    .child(buttons),
            );
        dim(p * 0.29).child(alert)
    }

    /// A menu can be cascaded by updating items in the selection callback.
    pub fn menu<S: 'static>(
        self,
        key: &str,
        bounds: Bounds,
        anchor: impl Into<AnchorRect>,
        progress: f32,
        items: &[impl AsRef<str>],
        select: impl Fn(&mut S, Option<usize>) + 'static,
    ) -> El {
        let cb = Rc::new(select);
        let cancel = cb.clone();
        let w = (bounds.width - 24.).clamp(1., 254.);
        let row_h = (self.type_size(16.) * 1.5 + 26.).max(52.);
        let h = (items.len() as f32 * row_h + 16.).min((bounds.height - 16.).max(1.));
        let anchor = anchor.into();
        let [x, y] = bounds.anchored(anchor, [w, h]);
        let mut content = col()
            .key("menu-list")
            .size(w, h)
            .scroll(ScrollSpec::default())
            .py(8.)
            .items_center();
        for (i, option) in items.iter().enumerate() {
            let f = cb.clone();
            let title = option.as_ref();
            let item = row()
                .key(format!("{key}-{i}"))
                .size((w - 16.).max(1.), row_h)
                .radius(17.)
                .center_y()
                .role("menuitem")
                .focusable(true)
                .label(title)
                .press_fill(self.ink().alpha(0.14))
                .hover_fill(self.ink().alpha(0.085))
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    tx.haptic(Haptic::Selection);
                    f(s, Some(i));
                })
                .child(
                    self.content_label(title, 16., 510., self.ink())
                        .max_w((w - 46.).max(1.))
                        .truncate()
                        .ml(14.)
                        .a11y_hidden(),
                );
            content = content.child(item);
        }
        let p = progress.clamp(0., 1.);
        let frame = self
            .panel(
                col().key(key).absolute(x, y).size(w, h).clip_rounded(25.),
                25.,
            )
            .role("menu")
            .origin(
                ((anchor.0[0] + anchor.0[2] * 0.5 - x) / w).clamp(0., 1.),
                if y < anchor.0[1] { 1. } else { 0. },
            )
            .opacity((p * 2.25).min(1.))
            .scale(if self.reduced_motion {
                1.
            } else {
                0.71 + p * 0.29
            })
            .modal(true, move |s: &mut S| cancel(s, None))
            .child(content);
        dim(0.055 * p).child(frame)
    }

    pub fn popover<S: 'static>(
        self,
        bounds: Bounds,
        anchor: impl Into<AnchorRect>,
        size: [f32; 2],
        name: &str,
        content: El,
        dismiss: impl Fn(&mut S) + 'static,
    ) -> El {
        let w = size[0].min((bounds.width - 16.).max(1.));
        let h = size[1].min((bounds.height - 16.).max(1.));
        let [x, y] = bounds.anchored(anchor, [w, h]);
        self.panel(col().absolute(x, y).size(w, h).key("popover").center(), 24.)
            .role("dialog")
            .label(name)
            .modal(true, dismiss)
            .child(content)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn interruption_preserves_alert_and_sheet_position() {
        let mut p = Presentation::default();
        p.set(true);
        p.tick(0.1, false);
        let start = p.progress();
        p.set(false);
        assert_eq!(p.progress(), start);
        p.tick(0.404, false);
        assert!(!p.mounted());
        let mut sheet = SheetState::default();
        sheet.show(Detent::Medium);
        sheet.tick(0., true);
        sheet.pull(0.56, -100., 600.);
        assert!(sheet.fraction() > 0.56);
        sheet.release(0.56, -100., -1600., 600., true);
        sheet.tick(0., true);
        assert_eq!(sheet.fraction(), 0.56);
        sheet.release(0.56, 80., 1800., 600., false);
        sheet.tick(0., true);
        assert!(!sheet.mounted());
    }
    #[test]
    fn popovers_flip_and_clamp() {
        let b = Bounds {
            x: 0.,
            y: 40.,
            width: 320.,
            height: 600.,
        };
        assert_eq!(b.anchored([318., 620.], [180., 100.]), [132., 510.]);
        assert_eq!(b.anchored([0., 45.], [180., 100.]), [8., 55.]);
        assert_eq!(
            b.anchored([16., 100., 288., 54.], [222., 130.]),
            [49., 164.]
        );
        assert_eq!(
            b.anchored([16., 495., 288., 54.], [222., 130.]),
            [49., 355.]
        );
    }
}
