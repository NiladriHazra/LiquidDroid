//! Confirmation dialogs use intrinsic content height. Actions stack for
//! larger text and longer translations. Keep the complete modal scrollable
//! when the keyboard, landscape or increased font size leaves very little space.
use super::{Bounds, dim};
use crate::{Emphasis, Glass};
use rune::{Color, Direction, El, ScrollSpec, col, el, row};
use std::rc::Rc;

fn fits(action: &str, point: f32, width: f32) -> bool {
    let units = action
        .chars()
        .map(|c| match c {
            '\n' => f32::INFINITY,
            'i' | 'l' | 'j' | ' ' | '.' | ',' => 0.36,
            'm' | 'w' | 'M' | 'W' => 0.94,
            _ if c.is_ascii() => 0.66,
            _ => 1.1,
        })
        .sum::<f32>();
    units * point + 26. <= width
}

impl Glass {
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
        self.alert_with_role(
            bounds,
            progress,
            title,
            message,
            confirm,
            cancel,
            Emphasis::Prominent,
            on_result,
        )
    }
    /// Use destructive emphasis when an action could unexpectedly discard data.
    pub fn alert_with_role<S: 'static>(
        self,
        bounds: Bounds,
        progress: f32,
        title: &str,
        message: &str,
        confirm: &str,
        cancel: &str,
        role: Emphasis,
        on_result: impl Fn(&mut S, bool) + 'static,
    ) -> El {
        let point = self.type_size(17.);
        let w = (bounds.width - 40.).clamp(1., 330. + (point - 17.).max(0.) * 4.);
        let h = (bounds.height - 16.).max(1.);
        let half = (w - 42.) * 0.5;
        let stacked = point > 22. || !fits(confirm, point, half) || !fits(cancel, point, half);
        let width = if stacked { (w - 32.).max(1.) } else { half };
        let p = progress.clamp(0., 1.);
        let handler = Rc::new(on_result);
        let button = |key: &'static str, name: &str, ok: bool| {
            let cb = handler.clone();
            let (ink, back) = match (ok, role) {
                (true, Emphasis::Prominent) => (Color::WHITE, Color::srgb(0x006bdd)),
                (true, Emphasis::Destructive) => (
                    Color::srgb(if self.dark { 0xff7871 } else { 0xbd1d24 }),
                    self.ink().alpha(0.065),
                ),
                _ => (self.ink(), self.ink().alpha(0.065)),
            };
            let height = (point * 1.4 + 22.).max(50.);
            self.pressable(
                el().key(key)
                    .w(width)
                    .min_h(height)
                    .py(10.)
                    .center()
                    .role("button")
                    .label(name)
                    .radius(height * 0.5)
                    .fill(back),
            )
            .on_press(move |s: &mut S, tx: &mut rune::Tx| {
                cb(s, ok);
                tx.haptic(if ok {
                    crate::feedback::ACTIVATE
                } else {
                    rune::Haptic::Selection
                });
            })
            .child(
                self.content_label(name, 17., if ok { 570. } else { 510. }, ink)
                    .max_w((width - 20.).max(1.))
                    .wrap()
                    .a11y_hidden(),
            )
        };
        let yes = button("alert-confirm", confirm, true);
        let no = button("alert-cancel", cancel, false);
        let buttons = if stacked {
            col().gap(10.).child(yes).child(no)
        } else {
            row()
                .gap(10.)
                .dir(if self.rtl {
                    Direction::Rtl
                } else {
                    Direction::Ltr
                })
                .child(no)
                .child(yes)
        };
        let inner = (w - 48.).max(1.);
        let mut contents = col().w(w).items_center().pt(24.).pb(16.).gap(11.).child(
            self.content_label(title, 18., 650., self.ink())
                .w(inner)
                .wrap(),
        );
        if !message.is_empty() {
            contents = contents.child(
                self.content_label(message, 16., 420., self.muted())
                    .w(inner)
                    .wrap(),
            );
        }
        contents = contents.child(buttons.mt(14.));
        let surface = col()
            .key("alert")
            .w(w)
            .max_h(h)
            .shadow(6., 25., Color::BLACK.alpha(0.14))
            .role("alertdialog")
            .label(title)
            .modal(false, move |s: &mut S| handler(s, false));
        let alert = self
            .panel(surface, 32.)
            .opacity((p * 2.).min(1.))
            .scale(if self.reduced_motion {
                1.
            } else {
                1. + 0.16 * (1. - p)
            })
            .child(
                col()
                    .key("alert-scroll")
                    .w(w)
                    .max_h(h)
                    .clip_rounded(32.)
                    .scroll(ScrollSpec::default())
                    .child(contents),
            );
        dim(p * 0.29).child(
            el().absolute(bounds.x, bounds.y)
                .size(bounds.width, bounds.height)
                .center()
                .child(alert),
        )
    }
}

#[cfg(test)]
mod tests {
    use super::fits;
    #[test]
    fn short_pairs_fit_but_translations_or_larger_type_can_stack() {
        assert!(fits("Cancel", 17., 144.));
        assert!(!fits("Keep Both Files", 17., 144.));
        assert!(!fits("Delete", 34., 144.));
        assert!(!fits("Erase\nAll", 17., 144.));
        assert!(!fits("立即永久刪除全部", 17., 144.));
    }
}
