//! Search starts as a trailing action and expands inside the bottom safe area.
use super::{Field, Glass};
use crate::{dynamics::Spring, symbols};
use rune::{BackGestureEvent, Color, El, TextEdit, Tx, el, icon, row};

/// Keep this in the host model. When the user closes the search, the filter
/// clears. Moving focus to a search result leaves the query intact.
#[derive(Default)]
pub struct FloatingSearch {
    pub editor: TextEdit,
    open: bool,
    width: Spring,
}

impl FloatingSearch {
    pub fn new(query: &str) -> Self {
        let open = !query.is_empty();
        Self {
            editor: TextEdit::new(query),
            open,
            width: Spring::at(f32::from(open)),
        }
    }
    pub fn is_open(&self) -> bool {
        self.open
    }
    pub fn mounted(&self) -> bool {
        self.open || self.width.active()
    }
    pub fn open(&mut self) {
        self.open = true;
        self.width.retarget(1.);
    }
    pub fn close(&mut self) {
        self.editor.replace_text("");
        self.editor.focused = false;
        self.open = false;
        self.width.retarget(0.);
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if !self.width.active() {
            return false;
        }
        if reduced {
            self.width.finish();
        } else {
            self.width.step(dt, 0.32);
        }
        true
    }
}

impl Glass {
    /// Occupies a 56-point row. Reserve the last 56 points for the closed
    /// action. When opening, the field expands to consume the rest of the row.
    pub fn floating_search<S: 'static>(
        self,
        key: &str,
        name: &str,
        width: f32,
        state: &FloatingSearch,
        access: impl Fn(&mut S) -> &mut FloatingSearch + Copy + 'static,
    ) -> El {
        let w = width.max(56.);
        let target = if self.rtl { 0. } else { w - 56. };
        // Follow the keyboard's reported position immediately. The width
        // spring below already supplies the field's independent animation.
        let mut container = el().size(w, 56.).instant_changes();
        if !state.mounted() {
            let editor_key = format!("{key}-input");
            let base = el()
                .key(key)
                .size(56., 56.)
                .absolute(target, 0.)
                .center()
                .shadow(2., 9., Color::BLACK.alpha(0.11));
            let button = self
                .pressable(self.surface(base, 28.))
                .role("button")
                .label(name)
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    access(s).open();
                    tx.haptic(crate::feedback::ACTIVATE);
                    tx.focus(&editor_key, false);
                })
                .child(icon(&symbols::SEARCH, 24.).color(self.ink()).a11y_hidden());
            return container.child(button);
        }

        let progress = if self.reduced_motion {
            f32::from(state.is_open())
        } else {
            state.width.position().clamp(0., 1.)
        };
        let editing = state.is_open();
        let full = (w - 64.).max(56.);
        let span = 56. + (full - 56.) * progress;
        let left = if self.rtl {
            (w - full) * progress
        } else {
            target * (1. - progress)
        };
        let field = self.panel(
            row()
                .key(format!("{key}-input"))
                .absolute(left, 0.)
                .size(span, 56.)
                .center_y()
                .shadow(1.5, 8., Color::BLACK.alpha(0.10))
                .clip_rounded(28.),
            28.,
        );
        let field = if editing {
            let body = self
                .editor(
                    name,
                    full,
                    Field::Search,
                    &state.editor,
                    move |s: &mut S| &mut access(s).editor,
                )
                .opacity((progress * 2.5).clamp(0.05, 1.));
            field.child(if self.rtl {
                body.dir(rune::Direction::Rtl)
            } else {
                body
            })
        } else {
            field.child(
                icon(&symbols::SEARCH, 21.)
                    .color(self.muted())
                    .ml(17.)
                    .a11y_hidden(),
            )
        };

        if editing {
            container = container
                .on_escape(move |s: &mut S, tx: &mut Tx| {
                    tx.blur();
                    access(s).close();
                })
                .on_back_gesture(move |s: &mut S, event, tx| {
                    if matches!(event, BackGestureEvent::Committed) {
                        tx.blur();
                        access(s).close();
                    }
                    true
                });
        }
        let button = self.surface(
            el().key(format!("{key}-close"))
                .absolute(target, 0.)
                .size(56., 56.)
                .center()
                .shadow(2., 9., Color::BLACK.alpha(0.1)),
            28.,
        );
        let cancel = self
            .pressable(button)
            .role("button")
            .label("Close search")
            .scale(0.82 + 0.18 * progress)
            .opacity(progress)
            .on_press(move |s: &mut S, tx: &mut Tx| {
                if access(s).is_open() {
                    tx.haptic(crate::feedback::ACTIVATE);
                }
                tx.blur();
                access(s).close();
            })
            .child(icon(&symbols::CLOSE, 22.).color(self.ink()).a11y_hidden());
        container.child(cancel).child(field)
    }
}
