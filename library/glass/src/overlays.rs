//! Present these after page content, in the same Rune root as the sampled scene.
use crate::{
    Glass,
    detents::destination,
    dynamics::{Spring, rubber_band},
    label,
};
use rune::{Color, El, Haptic, Phase, ScrollSpec, col, el};
mod alert;
mod choices;
mod menu;
pub use menu::MenuItem;

/// Current sheet geometry expressed as a fraction of the maximum height.
/// Vertical movement on the medium sheet expands it. The large detent lets
/// the content scroll independently. The handle always controls the sheet.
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
    /// False during the exit animation, even while the overlay is mounted.
    pub fn is_visible(self) -> bool {
        self.visible
    }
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

fn sheet_pan<S: 'static>(
    base: El,
    available: f32,
    access: impl Fn(&mut S) -> &mut SheetState + Copy + 'static,
) -> El {
    base.touch_drag_axis(false)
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
                    if !d.cancelled() && sheet.detent != from {
                        tx.haptic(Haptic::Selection);
                    }
                }
            }
        })
}

impl Glass {
    fn overlay_shadow(self, base: El, offset: f32, blur: f32, alpha: f32) -> El {
        // Only omit the built-in shadow when a Web tile supplies it.
        #[cfg(target_arch = "wasm32")]
        if !self.reduced_transparency
            && self
                .web
                .is_some_and(|w| w.software && w.composite_panels && w.depth.is_none())
        {
            return base;
        }
        base.shadow(offset, blur, Color::BLACK.alpha(alpha))
    }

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
        self.bottom_sheet_with_footer(key, title, bounds, state, access, content, None)
    }

    /// A fixed primary action rests outside the body scroll area. Supply a
    /// control up to 56 points tall. Compact keyboards preserve the scroll area.
    pub fn bottom_sheet_with_footer<S: 'static>(
        self,
        key: &str,
        title: &str,
        bounds: Bounds,
        state: &SheetState,
        access: impl Fn(&mut S) -> &mut SheetState + Copy + 'static,
        content: El,
        footer: Option<El>,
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
            .on_press(move |s: &mut S, tx: &mut rune::Tx| {
                tx.haptic(Haptic::Selection);
                let sh = access(s);
                sh.show(if sh.detent == 2 {
                    Detent::Medium
                } else {
                    Detent::Large
                });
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
        let handle = sheet_pan(handle, available, access);
        let inner = (w - 32.).max(1.);
        let reserve = if footer.is_some() { 68. } else { 0. };
        let height = (h - 80. - reserve).max(1.);
        let mut body = col()
            .key(format!("{key}-body"))
            .size(inner, height)
            .clip_rounded(0.);
        if state.target() == Detent::Large || available < 284. {
            // A nested vertical scroller gets first refusal at full height.
            body = body.child(
                col()
                    .key(format!("{key}-scroll"))
                    .size(inner, height)
                    .scroll(ScrollSpec::default())
                    .child(content),
            );
        } else {
            body = body.child(content);
        }
        let body = sheet_pan(body, available, access);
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
        let sheet = if let Some(action) = footer {
            let opacity = ((h - 86.) / 76.).clamp(0., 1.);
            sheet.child(
                el().key(format!("{key}-footer"))
                    .absolute(16., h - 76.)
                    .size(inner, 68.)
                    .center()
                    .opacity(opacity)
                    .child(action),
            )
        } else {
            sheet
        };
        dim(state.fraction().min(0.7) * 0.46).child(sheet)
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
