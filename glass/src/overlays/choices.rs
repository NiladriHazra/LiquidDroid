//! Short, bottom-aligned choices with a separate cancellation target.
use super::{Bounds, dim};
use crate::Glass;
use rune::{Align, BackGestureEvent, Color, Direction, El, Haptic, ScrollSpec, Tx, col, el};
use std::rc::Rc;

const GAP: f32 = 10.;
const RADIUS: f32 = 28.;

impl Glass {
    /// Present after the page, with the progress of a [`super::Presentation`].
    /// Returns the original zero-based index, or `None` on Cancel, Back, Escape
    /// or a tap outside. Keep the sheet mounted until the exit finishes.
    ///
    /// Pass an empty title or message to omit that line. A destructive action
    /// keeps its position in the list. Cancel never participates in indexing.
    pub fn action_sheet<S: 'static>(
        self,
        bounds: Bounds,
        progress: f32,
        title: &str,
        message: &str,
        actions: &[impl AsRef<str>],
        destructive: Option<usize>,
        cancel: &str,
        on_result: impl Fn(&mut S, Option<usize>) + 'static,
    ) -> El {
        let w = (bounds.width - 24.).clamp(1., 480.);
        let h = (bounds.height - 20.).max(1.);
        let inner = (w - 36.).max(1.);
        let point = self.type_size(18.);
        let row_height = (point * 1.45 + 24.).ceil().max(56.);
        let dir = if self.rtl {
            Direction::Rtl
        } else {
            Direction::Ltr
        };
        let callback = Rc::new(on_result);
        let button = |key: String, name: &str, index: Option<usize>| {
            let cb = callback.clone();
            let color = if index.is_some() && index == destructive {
                Color::srgb(if self.dark { 0xff7871 } else { 0xbd1d24 })
            } else {
                self.ink()
            };
            let weight = if index.is_none() { 620. } else { 470. };
            let row = el()
                .key(key)
                .w(w)
                .min_h(row_height)
                .py(10.)
                .center()
                .role("button")
                .label(name)
                .focusable(true);
            // Full-quality glass adds an optical child. Add the label last so the
            // lens never captures, obscures or refracts the button's own text.
            let row = if index.is_none() {
                self.pressable(self.panel(row.shadow(4., 15., Color::BLACK.alpha(0.11)), RADIUS))
            } else {
                row
            };
            row.press_fill(self.ink().alpha(0.115))
                .hover_fill(self.ink().alpha(0.055))
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    tx.haptic(Haptic::Selection);
                    cb(s, index);
                })
                .child(
                    self.content_label(name, 18., weight, color)
                        .w(inner)
                        .align(Align::Center)
                        .wrap()
                        .a11y_hidden(),
                )
        };

        let mut choices = col().w(w).items_center().dir(dir);
        let has_header = !title.is_empty() || !message.is_empty();
        if has_header {
            let mut header = col().w(inner).py(17.).gap(5.);
            if !title.is_empty() {
                header = header.child(
                    self.content_label(title, 15., 610., self.ink())
                        .w(inner)
                        .align(Align::Center)
                        .wrap()
                        .a11y_hidden(),
                );
            }
            if !message.is_empty() {
                header = header.child(
                    self.content_label(message, 14., 440., self.muted())
                        .w(inner)
                        .align(Align::Center)
                        .wrap(),
                );
            }
            choices = choices.child(header);
        }
        for (i, action) in actions.iter().enumerate() {
            if i != 0 || has_header {
                choices = choices.child(
                    el().size(inner, 0.65)
                        .fill(self.ink().alpha(if self.dark { 0.23 } else { 0.17 }))
                        .a11y_hidden(),
                );
            }
            choices = choices.child(button(
                format!("action-sheet-{i}"),
                action.as_ref(),
                Some(i),
            ));
        }
        let cancel_button = button("action-sheet-cancel".into(), cancel, None);

        // Normally keep Cancel reachable without scrolling. If even one
        // action would not fit or Cancel may wrap, let everything scroll
        // together. Never truncate a label to make the footer fit.
        let pin_cancel = h >= row_height * 2. + GAP
            && !cancel.contains('\n')
            && cancel.chars().count() as f32 * point * 1.1 <= inner;
        let group = col().w(w).shadow(6., 22., Color::BLACK.alpha(0.13));
        let list = col().key("action-sheet-list").w(w).child(choices);
        let mut frame = col().key("action-sheet").w(w).max_h(h).gap(GAP).dir(dir);
        if pin_cancel {
            let max = h - row_height - GAP;
            let actions = self.panel(group.max_h(max), RADIUS).child(
                list.max_h(max)
                    .clip_rounded(RADIUS)
                    .scroll(ScrollSpec::default()),
            );
            frame = frame.child(actions).child(cancel_button);
        } else {
            let actions = self.panel(group, RADIUS).child(list.clip_rounded(RADIUS));
            frame = frame
                .scroll(ScrollSpec::default())
                .child(actions)
                .child(cancel_button);
        }
        let p = progress.clamp(0., 1.);
        let travel = if self.reduced_motion { 0. } else { 1. - p };
        let dismiss = callback.clone();
        let mut frame = frame
            .role("dialog")
            .modal(true, move |s: &mut S| dismiss(s, None))
            .on_back_gesture(move |s: &mut S, event, _| {
                if matches!(event, BackGestureEvent::Committed) {
                    callback(s, None);
                }
                true
            })
            .origin(0.5, 1.)
            .scale(1. - 0.05 * travel)
            .opacity((p * 1.7).min(1.));
        if !title.is_empty() {
            frame = frame.label(title);
        }
        dim(0.27 * p).child(
            col()
                .absolute(bounds.x, bounds.y + h.min(112.) * travel)
                .size(bounds.width, bounds.height)
                .items_center()
                .justify_end()
                .pb(8.)
                .child(frame),
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use rune::{Cx, Env, Runtime, TouchPhase};

    #[derive(Default)]
    struct Example {
        results: Vec<Option<usize>>,
    }

    fn view(_: &Example, cx: &mut Cx<Example>) -> El {
        let g = Glass {
            rtl: true,
            ..Glass::from_system(cx)
        };
        g.action_sheet(
            Bounds::from_window(cx),
            1.,
            "Recording",
            "Changes apply to this device.",
            &["Share", "Remove", "Duplicate"],
            Some(1),
            "Cancel",
            |s: &mut Example, action| s.results.push(action),
        )
    }

    #[test]
    fn rtl_preserves_destructive_index_and_separates_cancel() {
        for (key, value) in [("action-sheet-1", Some(1)), ("action-sheet-cancel", None)] {
            let mut ui = Runtime::new(Example::default(), view, (390., 844.), Env::new(false, 1.));
            ui.frame(0.);
            let (_, last) = ui.find("action-sheet-2").unwrap();
            let (_, cancel) = ui.find("action-sheet-cancel").unwrap();
            assert!(cancel - last > 60. && cancel < 844.);
            let (x, y) = ui.find(key).unwrap();
            ui.touch(1, TouchPhase::Started, x, y, 0.1);
            ui.frame(1. / 60.);
            ui.touch(1, TouchPhase::Ended, x, y, 0.15);
            ui.frame(1. / 60.);
            assert_eq!(ui.state.results, [value]);
        }
    }

    #[test]
    fn compact_landscape_keeps_cancel_above_the_bottom_edge_and_back_cancels() {
        let mut ui = Runtime::new(Example::default(), view, (560., 250.), Env::new(true, 1.));
        ui.set_system_text_scale(1.8);
        ui.frame(0.);
        let (_, cancel_y) = ui.find("action-sheet-cancel").unwrap();
        assert!((175. ..250.).contains(&cancel_y), "cancel at {cancel_y}");
        assert!(ui.back_gesture(BackGestureEvent::Committed));
        assert_eq!(ui.state.results, [None]);
    }
}
