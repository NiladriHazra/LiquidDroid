//! List composition on the same Rune surface as the other scene controls.
use super::*;
use crate::TextRole;

pub(super) fn role(value: &str) -> Option<TextRole> {
    use TextRole::*;
    [
        LargeTitle,
        Title,
        Title2,
        Title3,
        Headline,
        Body,
        Callout,
        Subheadline,
        Footnote,
        Caption,
        Caption2,
    ]
    .get(value.parse::<usize>().ok()?)
    .copied()
}

pub(super) fn valid_actions(options: &[String]) -> bool {
    options.len() == 4
        && options.chunks_exact(2).all(|a| {
            matches!(a[1].as_str(), "0" | "1")
                && (a[0].is_empty() && a[1] == "0" || !a[0].trim().is_empty())
        })
        && (!options[0].is_empty() || !options[2].is_empty())
}

pub(super) fn swipe(spec: &Spec, key: &str, w: f32, g: Glass, state: &SwipeState<usize>) -> El {
    let id = spec.id;
    let action = |key: &str, offset: usize, code: u8| {
        let a = SwipeAction::new(key, &spec.options[offset]).on_trigger_tx(
            crate::feedback::swipe_action(move |s: &mut Studio| s.scene().event(id, code)),
        );
        if spec.options[offset + 1] == "1" {
            a.danger()
        } else {
            a
        }
    };
    let mut actions = SwipeActions::new();
    if !spec.options[0].is_empty() {
        actions = actions.leading(action("leading", 0, 1));
    }
    if !spec.options[2].is_empty() {
        actions = actions.trailing(action("trailing", 2, 2));
    }
    let row = g
        .list_row(key, w, &spec.name, &spec.initial, move |s: &mut Studio| {
            s.scene().event(id, 0)
        })
        .fill(g.body());
    g.swipe_row(
        &format!("{key}-swipe"),
        id as usize,
        &spec.name,
        row,
        state,
        |s: &mut Studio| &mut s.scene().swipe,
        actions,
    )
}

#[derive(Default)]
pub(super) struct Order {
    pub(super) rows: Vec<(i32, String)>,
    sort: SortableState,
}

impl Order {
    pub(super) fn parse(options: &[String]) -> Option<Self> {
        if options.is_empty() || !options.len().is_multiple_of(2) {
            return None;
        }
        let mut rows = Vec::with_capacity(options.len() / 2);
        for pair in options.chunks_exact(2) {
            let id = pair[0].parse::<i32>().ok()?;
            if id <= 0 || pair[1].trim().is_empty() || rows.iter().any(|(key, _)| *key == id) {
                return None;
            }
            rows.push((id, pair[1].clone()));
        }
        Some(Self {
            rows,
            ..Self::default()
        })
    }

    pub(super) fn view(&self, id: i32, key: &str, title: &str, g: Glass) -> El {
        let items = self.rows.iter().map(|(item, name)| {
            let text = name.clone();
            let grip_key = format!("{key}-grip-{item}");
            let grip_label = format!("Move {name}");
            SortableItem::with_handle(format!("{key}-{item}"), name, move |handle| {
                let grip = handle.bind(
                    el().key(grip_key)
                        .label(grip_label)
                        .size(48., 48.)
                        .center()
                        .child(icon(&ic::GRIP, 21.).color(g.muted())),
                );
                let label = g.content_label(text, 16., 480., g.ink()).grow(1.).wrap();
                let body = row().w_full().min_h(52.).center_y();
                if g.rtl {
                    body.child(grip).child(label)
                } else {
                    body.child(label).child(grip)
                }
            })
        });
        g.reorderable(
            key,
            title,
            items,
            &self.sort,
            move |s: &mut Studio| s.scene().sort(id),
            move |s: &mut Studio, from, to| s.scene().move_row(id, from, to),
        )
    }
}
impl Scene {
    fn sort(&mut self, id: i32) -> &mut SortableState {
        match self.nodes.get_mut(&id).map(|n| &mut n.model) {
            Some(Model::Order(o)) => &mut o.sort,
            _ => self.orphans.sort.get_or_insert_with(Box::default),
        }
    }
    fn move_row(&mut self, id: i32, from: usize, to: usize) {
        let Some(Model::Order(order)) = self.nodes.get_mut(&id).map(|n| &mut n.model) else {
            return;
        };
        if from == to || from >= order.rows.len() || to >= order.rows.len() {
            return;
        }
        let moved = order.rows.remove(from);
        order.rows.insert(to, moved);
        emit(id, &format!("{from},{to}"));
    }
    /// Protect related text and controls together. One low-cost fill keeps
    /// busy photographs from bleeding into labels or dimming the whole image.
    pub(super) fn content(
        &self,
        w: f32,
        g: Glass,
        motion: &crate::ControlMotion,
        on_image: bool,
    ) -> El {
        // Match a standard 44 pt title row above the first control. Over
        // artwork the title sits directly on the photo at its natural height.
        let leading = if on_image {
            0.
        } else {
            let (size, _) = crate::TextRole::LargeTitle.metrics();
            (44. - 1.25 * g.type_size(size)).max(0.)
        };
        let mut body = col().w(w).pt(leading).gap(14.);
        let mut card = None;
        let inset = ((w - 282.) * 0.5).clamp(0., 16.);
        for &id in &self.order {
            let kind = self.nodes[&id].spec.kind;
            if on_image && !matches!(kind, 2 | 17..=19 | 23 | 25 | 26 | 38 | 42 | 43) {
                let group = card.take().unwrap_or_else(|| {
                    col()
                        .w(w)
                        .gap(12.)
                        .px(inset)
                        .py(14.)
                        .radius(26.)
                        .continuous_corners()
                        .fill(
                            g.body()
                                .alpha(if g.reduced_transparency { 1. } else { 0.89 }),
                        )
                        .border(0.65, g.ink().alpha(0.11))
                });
                card = Some(group.child(self.entry(id, w - inset * 2., g, motion)));
            } else {
                if let Some(group) = card.take() {
                    body = body.child(group);
                }
                body = body.child(self.entry(id, w, g, motion));
            }
        }
        if let Some(group) = card {
            body = body.child(group);
        }
        body
    }
    pub(super) fn entry(&self, id: i32, w: f32, g: Glass, motion: &crate::ControlMotion) -> El {
        let item = &self.nodes[&id];
        let Some(children) = self.groups.get(&id) else {
            return item.view(w, g, motion, &self.swipe);
        };
        let rows = children.iter().map(|key| {
            let n = &self.nodes[key];
            if matches!(n.spec.kind, 15 | 33) {
                n.view(w, g, motion, &self.swipe)
            } else {
                let inset = 16f32.min(w * 0.2);
                col()
                    .w(w)
                    .px(inset)
                    .py(7.)
                    .child(n.view(w - 2. * inset, g, motion, &self.swipe))
            }
        });
        col()
            .w(w)
            .gap(8.)
            .child(g.section_title(&item.spec.name))
            .child(g.group(&format!("rd-{id}"), w, rows).clip_rounded(24.))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn invalid_ids_or_partial_action_pairs_are_rejected() {
        for invalid in [&["1", "a", "1", "b"][..], &["0", "a"], &["9", " "], &["7"]] {
            assert!(
                Order::parse(
                    &invalid
                        .iter()
                        .copied()
                        .map(String::from)
                        .collect::<Vec<_>>()
                )
                .is_none()
            );
        }
        assert!(role("11").is_none());
        assert!(!valid_actions(&["", "0", "", "0"].map(String::from)));
        assert!(!valid_actions(
            &["Save", "0", "Delete", "-"].map(String::from)
        ));
    }
    #[test]
    fn kotlin_groups_and_order_reconcile_with_move_acknowledgements() {
        EVENTS.with_borrow_mut(Vec::clear);
        let mut first = library();
        assert_eq!(first.order, [4, 5, 6]);
        assert_eq!(first.groups[&4], [1, 2, 3]);
        first.move_row(6, 0, 2);
        first.move_row(6, 0, 20);
        first.move_row(1, 1, 0);
        let batch = EVENTS.take();
        assert_eq!(batch, b"\x00\x00\x00\x06\x00\x00\x00\x030,2");
        let mut same = library();
        same.reconcile(&mut first);
        let Model::Order(order) = &same.nodes[&6].model else {
            panic!()
        };
        assert_eq!(order.rows[2].0, 10);
        let mut acknowledged = library();
        let n = acknowledged.nodes.get_mut(&6).unwrap();
        n.spec.options.rotate_left(2);
        *n = Node::new(n.spec.clone()).unwrap();
        acknowledged.reconcile(&mut same);
        let Model::Order(order) = &acknowledged.nodes[&6].model else {
            panic!()
        };
        assert_eq!(order.rows[2].0, 10);
    }
}
