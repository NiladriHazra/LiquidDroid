//! Decode bounded action trees once. A branch is a range into the same array
//! as its parent, with a separate return button that never emits a host event.
use super::*;
use std::collections::BTreeSet;

struct Entry {
    id: i32,
    title: String,
    icon: Option<&'static rune::Icon>,
    flags: u8,
    count: usize,
}
impl Entry {
    fn item(&self) -> MenuItem<'_> {
        MenuItem {
            title: &self.title,
            glyph: self.icon,
            checked: match self.flags & 24 {
                8 => Some(false),
                16 => Some(true),
                _ => None,
            },
            enabled: self.flags & 1 != 0,
            destructive: self.flags & 2 != 0,
            submenu: self.count > 0,
            separator: self.flags & 4 != 0,
        }
    }
}

pub(super) struct Actions {
    entries: Vec<Entry>,
    roots: Vec<usize>,
    parent: Option<usize>,
}

impl Actions {
    pub(super) fn parse(spec: &Spec) -> Option<Self> {
        if spec.initial.trim().is_empty()
            || spec.options.is_empty()
            || !spec.options.len().is_multiple_of(5)
        {
            return None;
        }
        let mut keys = BTreeSet::new();
        let mut entries = Vec::with_capacity(spec.options.len() / 5);
        let mut roots = vec![];
        let mut remaining = 0;
        for row in spec.options.chunks_exact(5) {
            let id: i32 = row[0].parse().ok()?;
            let flags = row[3].parse::<u8>().ok()?;
            let count = row[4].parse::<usize>().ok()?;
            if id <= 0 || !keys.insert(id) || row[1].trim().is_empty() || flags >= 24 || count > 50
            {
                return None;
            }
            let icon = if row[2].is_empty() {
                None
            } else {
                Some(symbol(&row[2])?)
            };
            if remaining == 0 {
                roots.push(entries.len());
                remaining = count;
            } else {
                if count != 0 {
                    return None;
                }
                remaining -= 1;
            }
            entries.push(Entry {
                id,
                title: row[1].clone(),
                icon,
                flags,
                count,
            });
        }
        (remaining == 0).then_some(Self {
            entries,
            roots,
            parent: None,
        })
    }

    pub(super) fn reset(&mut self) {
        self.parent = None;
    }

    pub(super) fn advance(&mut self, index: usize) -> Option<i32> {
        let at = if let Some(p) = self.parent {
            if index == 0 {
                self.parent = None;
                return None;
            }
            if index > self.entries[p].count {
                return None;
            }
            p + index
        } else {
            *self.roots.get(index)?
        };
        let next = &self.entries[at];
        if next.flags & 1 == 0 {
            return None;
        }
        if next.count > 0 {
            self.parent = Some(at);
            None
        } else {
            Some(next.id)
        }
    }

    pub(super) fn overlay(
        &self,
        spec: &Spec,
        g: Glass,
        b: Bounds,
        anchor: [f32; 4],
        progress: f32,
    ) -> El {
        let id = spec.id;
        let parent = self.parent;
        let mut rows = Vec::new();
        if let Some(p) = parent {
            let icon = if g.rtl { &ic::NEXT } else { &ic::BACK };
            rows.push(MenuItem::new(&spec.initial).icon(icon));
            rows.extend(
                self.entries[p + 1..=p + self.entries[p].count]
                    .iter()
                    .map(Entry::item),
            );
        } else {
            rows.extend(self.roots.iter().map(|i| self.entries[*i].item()));
        }
        g.menu_page(
            if parent.is_some() { "submenu" } else { "popup" },
            b,
            anchor.into(),
            progress,
            &rows,
            parent.map(|_| 0),
            move |s: &mut Studio, index| {
                let scene = s.scene();
                if scene.open != Some(id) || !scene.visible.is_visible() {
                    return;
                }
                let Some(index) = index else {
                    scene.dismiss();
                    return;
                };
                let Some(Model::Actions(menu)) = scene.nodes.get_mut(&id).map(|n| &mut n.model)
                else {
                    return;
                };
                if menu.parent == parent
                    && let Some(key) = menu.advance(index)
                {
                    scene.dismiss();
                    scene.event(id, key);
                }
            },
        )
    }
}
