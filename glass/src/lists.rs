//! Grouped rows, swipe and reorder controls share the same presentation metrics.
use crate::{Glass, label};
use rune::{El, Tx, col, el, icon, row};
use rune_kit::{
    SortableItem, SortableList, SortableState, SwipeActions, SwipeRow, SwipeState, glyphs,
};

impl Glass {
    pub fn group(self, key: &str, w: f32, rows: impl IntoIterator<Item = El>) -> El {
        let mut body = self.grouped(col().key(key).w(w).py(2.), 24.);
        for (i, r) in rows.into_iter().enumerate() {
            if i != 0 {
                body = body.child(
                    el().w((w - 32.).max(0.))
                        .ml(16.)
                        .h(0.5)
                        .fill(self.ink().alpha(0.14)),
                );
            }
            body = body.child(r);
        }
        body
    }

    pub fn section_title(self, title: &str) -> El {
        self.content_label(title, 17., 620., self.ink())
            .wrap()
            .ml(5.)
    }
    pub fn footnote(self, note: &str, w: f32) -> El {
        self.content_label(note, 13., 430., self.muted())
            .w((w - 12.).max(1.))
            .ml(6.)
            .wrap()
    }
    pub fn value_pill(self, value: &str) -> El {
        el().h(28.)
            .px(11.)
            .radius(14.)
            .fill(self.ink().alpha(0.08))
            .center()
            .child(label(value, 13., 560., self.muted()))
    }
    pub fn list_row<S: 'static>(
        self,
        key: &str,
        w: f32,
        title: &str,
        description: &str,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        let mut words = col()
            .w((w - 58.).max(1.))
            .gap(3.)
            .child(self.content_label(title, 17., 440., self.ink()).wrap());
        if !description.is_empty() {
            words = words.child(
                self.content_label(description, 13., 430., self.muted())
                    .wrap(),
            );
        }
        let chevron = if self.rtl {
            &glyphs::CHEVRON_LEFT
        } else {
            &glyphs::CHEVRON_RIGHT
        };
        let mark = icon(chevron, 16.)
            .color(self.muted().alpha(0.64))
            .a11y_hidden();
        let body = row()
            .key(key)
            .w(w)
            .min_h(54.)
            .px(16.)
            .py(11.)
            .gap(10.)
            .center_y()
            .focusable(true)
            .role("button")
            .press_fill(self.ink().alpha(0.09))
            .on_press(crate::feedback::action(press));
        if self.rtl {
            body.child(mark).child(words)
        } else {
            body.child(words).child(mark)
        }
    }

    pub fn swipe_row<S: 'static>(
        self,
        key: &str,
        id: usize,
        title: &str,
        content: El,
        state: &SwipeState<usize>,
        access: impl Fn(&mut S) -> &mut SwipeState<usize> + 'static,
        actions: SwipeActions,
    ) -> El {
        SwipeRow::new(key, id, state, content)
            .label(title)
            .role("listitem")
            .direction(if self.rtl {
                rune::Direction::Rtl
            } else {
                rune::Direction::Ltr
            })
            .actions(actions)
            .bind(access)
            .reduced_motion(self.reduced_motion)
            .build(&self.kit())
    }

    pub fn reorderable<S: 'static>(
        self,
        key: &str,
        title: &str,
        items: impl IntoIterator<Item = SortableItem>,
        state: &SortableState,
        access: impl Fn(&mut S) -> &mut SortableState + 'static,
        on_move: impl Fn(&mut S, usize, usize) + 'static,
    ) -> El {
        SortableList::new(key)
            .label(title)
            .gap(4.)
            .items(items)
            .state(state, access)
            .on_move_tx(move |s: &mut S, mv, tx| {
                on_move(s, mv.from_index, mv.to_index);
                tx.haptic(rune::Haptic::Selection);
            })
            .build(&self.kit())
    }

    pub fn section_index<S: 'static>(self, sections: &[(&str, &str)]) -> El {
        let mut rail = col().items_center();
        for &(title, key) in sections {
            let target = key.to_string();
            rail = rail.child(
                el().size(44., 44.)
                    .center()
                    .focusable(true)
                    .label(title)
                    .on_press(move |_: &mut S, tx: &mut Tx| {
                        tx.scroll_into_view(target.clone());
                        tx.haptic(rune::Haptic::Selection);
                    })
                    .child(label(title, 14., 650., self.accent()).a11y_hidden()),
            );
        }
        rail
    }

    /// Long press, secondary click or keyboard activation expose the same menu.
    pub fn message<S: 'static>(
        self,
        key: &str,
        w: f32,
        body: &str,
        outgoing: bool,
        tail: bool,
        menu: impl Fn(&mut S) + 'static + Copy,
    ) -> El {
        let end = outgoing != self.rtl;
        let fill = if outgoing {
            rune::Color::srgb(0x0067d7)
        } else if self.dark {
            rune::Color::srgb(0x36363b)
        } else {
            rune::Color::srgb(0xe8e8ed)
        };
        let ink = if outgoing {
            rune::Color::WHITE
        } else {
            self.ink()
        };
        let width = (w * 0.8).min(345.);
        let mut bubble = el()
            .max_w(width)
            .min_h(44.)
            .px(14.)
            .py(10.)
            .radius(22.)
            .fill(fill);
        if tail {
            bubble = bubble.corners(if end {
                [22., 22., 5., 22.]
            } else {
                [22., 22., 22., 5.]
            });
        }
        let bubble = bubble
            .key(key)
            .focusable(true)
            .label(body)
            .role("button")
            .on_long_press(move |s: &mut S, _, tx| {
                tx.haptic(crate::feedback::CONTEXT);
                menu(s);
            })
            .on_secondary_press(move |s: &mut S, _, tx| {
                menu(s);
                tx.haptic(crate::feedback::CONTEXT);
            })
            .on_press(crate::feedback::action(menu))
            .child(
                self.content_label(body, 17., 420., ink)
                    .max_w((width - 28.).max(1.))
                    .wrap()
                    .a11y_hidden(),
            );
        let line = row().w(w);
        let line = if end { line.justify_end() } else { line };
        line.child(bubble)
    }
    pub fn reactions<S: 'static>(
        self,
        options: &[(&str, &str)],
        select: impl Fn(&mut S, usize) + 'static + Copy,
    ) -> El {
        let mut bar = row().h(52.).center_y().gap(3.);
        for (i, &(glyph, name)) in options.iter().enumerate() {
            bar = bar.child(
                self.pressable(el().size(48., 48.).center().radius(24.))
                    .label(name)
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        select(s, i);
                        tx.haptic(rune::Haptic::Selection);
                    })
                    .child(label(glyph, 23., 640., self.ink()).a11y_hidden()),
            );
        }
        bar
    }
}
