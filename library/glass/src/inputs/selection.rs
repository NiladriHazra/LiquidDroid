//! Explicit editing commands. Clipboard access only happens on activation.
//! Guard asynchronous edits against a replaced field or a moved selection.
use crate::Glass;
use rune::{Direction, El, TextEdit, Tx, el, row};

#[derive(Clone, Copy, Debug)]
pub struct SelectionLabels<'a> {
    pub select_all: &'a str,
    pub cut: &'a str,
    pub copy: &'a str,
    pub paste: &'a str,
}
impl Default for SelectionLabels<'static> {
    fn default() -> Self {
        Self {
            select_all: "Select All",
            cut: "Cut",
            copy: "Copy",
            paste: "Paste",
        }
    }
}

#[derive(Clone, Copy)]
enum Action {
    All,
    Cut,
    Copy,
    Paste,
}
struct PendingEdit {
    model: u64,
    range: (usize, usize),
    before: String,
}
impl PendingEdit {
    fn begin(edit: &TextEdit) -> Option<Self> {
        if edit.is_secure() || edit.is_composing() {
            return None;
        }
        Some(Self {
            model: edit.model_id(),
            range: edit.range(),
            before: edit.text.clone(),
        })
    }
    fn finish(self, edit: &mut TextEdit, replacement: &str) -> bool {
        if edit.is_secure()
            || edit.is_composing()
            || self.model != edit.model_id()
            || self.range != edit.range()
            || self.before != edit.text
        {
            return false;
        }
        edit.insert(replacement);
        true
    }
}

impl Glass {
    /// Place beside a field. Async Cut deletes text only after a successful
    /// clipboard write. Paste ignores empty content and stale requests.
    pub fn selection_bar<S: 'static>(
        self,
        key: &str,
        w: f32,
        edit: &TextEdit,
        access: impl Fn(&mut S) -> &mut TextEdit + Copy + 'static,
        labels: SelectionLabels<'_>,
    ) -> El {
        if edit.is_secure() {
            return el();
        }
        let mut strip = row().key(key).w(w).center_y().scroll_x().dir(if self.rtl {
            Direction::Rtl
        } else {
            Direction::Ltr
        });
        for (suffix, title, action) in [
            ("all", labels.select_all, Action::All),
            ("cut", labels.cut, Action::Cut),
            ("copy", labels.copy, Action::Copy),
            ("paste", labels.paste, Action::Paste),
        ] {
            let enabled = !edit.is_composing()
                && match action {
                    Action::All => !edit.text.is_empty(),
                    Action::Cut | Action::Copy => edit.anchor != edit.focus,
                    Action::Paste => true,
                };
            let color = if enabled {
                self.accent()
            } else {
                self.muted().alpha(0.59)
            };
            let mut item = el()
                .key(format!("{key}-{suffix}"))
                .min_h(48.)
                .min_w(48.)
                .px(11.)
                .center()
                .radius(19.)
                .label(title)
                .role("button")
                .disabled(!enabled)
                .focusable(enabled)
                .preserve_focus_on_press(true)
                .child(self.chrome_label(title, 15., 530., color).a11y_hidden());
            if enabled {
                item = item.press_fill(self.ink().alpha(0.08)).on_press(
                    move |s: &mut S, tx: &mut Tx| {
                        let edit = access(s);
                        if edit.is_secure() || edit.is_composing() {
                            return;
                        }
                        match action {
                            Action::All => {
                                let changed = edit.selected().len() != edit.text.len();
                                edit.set_selection(0, edit.text.len());
                                if changed {
                                    tx.haptic(rune::Haptic::Selection);
                                }
                            }
                            Action::Copy if !edit.selected().is_empty() => {
                                tx.copy_then(
                                    edit.selected().to_owned(),
                                    |_: &mut S, result, tx| {
                                        if result.is_ok() {
                                            tx.haptic(crate::feedback::ACTIVATE);
                                        }
                                    },
                                );
                            }
                            Action::Cut if !edit.selected().is_empty() => {
                                let Some(check) = PendingEdit::begin(edit) else {
                                    return;
                                };
                                tx.copy_then(
                                    edit.selected().to_owned(),
                                    move |s: &mut S, result, tx| {
                                        if result.is_ok() && check.finish(access(s), "") {
                                            tx.haptic(crate::feedback::ACTIVATE);
                                        }
                                    },
                                );
                            }
                            Action::Paste => {
                                let Some(check) = PendingEdit::begin(edit) else {
                                    return;
                                };
                                tx.read_clipboard(move |s: &mut S, content, tx| {
                                    let text = content.text();
                                    if !text.is_empty() && check.finish(access(s), text) {
                                        tx.haptic(crate::feedback::ACTIVATE);
                                    }
                                });
                            }
                            _ => {}
                        }
                    },
                );
            }
            strip = strip.child(item);
        }
        self.grouped(strip, 24.)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn outstanding_cut_cannot_delete_a_reused_key_or_a_new_selection() {
        let field = || {
            let mut e = TextEdit::new("Sun 🌅");
            e.set_selection(4, 8);
            e
        };
        let mut a = field();
        let mut b = field();
        assert!(!PendingEdit::begin(&a).unwrap().finish(&mut b, ""));
        let pending = PendingEdit::begin(&a).unwrap();
        a.set_caret(0);
        assert!(!pending.finish(&mut a, ""));
        let pending = PendingEdit::begin(&a).unwrap();
        a.replace_text("Changed");
        a.set_caret(0);
        assert!(!pending.finish(&mut a, "New"));
        assert_eq!(a.text, "Changed");
        assert!(PendingEdit::begin(&b).unwrap().finish(&mut b, "🌙"));
        assert_eq!(b.text, "Sun 🌙");
        assert!(PendingEdit::begin(&b).unwrap().finish(&mut b, "!"));
        assert_eq!(b.text, "Sun 🌙!");
    }
    #[test]
    fn secure_edits_never_expose_commands() {
        let mut secret = TextEdit::new("private");
        let pending = PendingEdit::begin(&secret).unwrap();
        secret.set_secure(true);
        assert!(PendingEdit::begin(&secret).is_none());
        assert!(!pending.finish(&mut secret, ""));
    }
}
