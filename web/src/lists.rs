use super::scenes::{caption, card, stack};
use super::*;
const TRACKS: [&str; 8] = [
    "Alpine lake",
    "Evening tide",
    "Daybreak",
    "Blue hour",
    "Pine forest",
    "Low clouds",
    "Fog bank",
    "Last light",
];

fn activate(s: &mut Studio, i: usize) {
    s.demo.picked = !s.demo.picked || s.demo.selected != i;
    s.demo.selected = i;
}

impl Studio {
    fn item(&self, g: Glass, w: f32, i: usize) -> El {
        let status = if self.demo.selected == i && self.demo.picked {
            "Selected"
        } else {
            ""
        };
        g.list_row(
            &format!("track-{i}"),
            w,
            TRACKS[i],
            status,
            move |s: &mut Studio| activate(s, i),
        )
    }
    pub(super) fn playlist(&self, g: Glass, w: f32, title: &str, start: usize) -> El {
        card(
            g,
            w,
            stack(w).child(caption(g, title)).child(g.group(
                "list",
                w,
                (start..start + 3).map(|i| self.item(g, w, i)),
            )),
        )
    }
    pub(super) fn search_panel(&self, g: Glass, w: f32) -> El {
        let needle = self.demo.search.text.trim().to_lowercase();
        let field = g.field(
            "filter",
            "Search recordings",
            w - 28.,
            Field::Search,
            &self.demo.search,
            |s: &mut Studio| &mut s.demo.search,
        );
        let items: Vec<_> = TRACKS
            .iter()
            .enumerate()
            .filter(|(_, t)| t.to_lowercase().contains(&needle))
            .take(3)
            .map(|(i, _)| self.item(g, w, i))
            .collect();
        let matches = if items.is_empty() {
            stack(w).child(caption(g, "No matches")).child(g.button(
                "clear",
                "Clear search",
                w.min(154.),
                Emphasis::Regular,
                |s: &mut Studio| s.demo.search = TextEdit::new(""),
            ))
        } else {
            g.group("results", w, items)
        };
        card(g, w, stack(w).child(field).child(matches))
    }
    pub(super) fn lists(&self, g: Glass, w: f32) -> El {
        let d = &self.demo;
        let inner = w - 32.;
        match d.id.as_str() {
            "editor" => {
                let content = stack(inner)
                    .child(g.field(
                        "title",
                        "Recording name",
                        inner,
                        Field::Text,
                        &d.edit,
                        |s: &mut Studio| &mut s.demo.edit,
                    ))
                    .child(g.footnote(
                        &format!("{} characters", d.edit.text.chars().count()),
                        inner,
                    ));
                card(g, w, content)
            }
            "search" => self.search_panel(g, w),
            "swipe" => {
                let rows = d.rows.iter().map(|&i| {
                    let controls =
                        SwipeActions::new()
                            .leading(
                                SwipeAction::new("save", "Save")
                                    .icon(&ic::HEART)
                                    .on_trigger(move |s: &mut Studio| activate(s, i)),
                            )
                            .trailing(SwipeAction::new("remove", "Remove").danger().on_trigger(
                                move |s: &mut Studio| s.demo.rows.retain(|&row| i != row),
                            ));
                    g.swipe_row(
                        &format!("swipe-{i}"),
                        i,
                        TRACKS[i],
                        self.item(g, w, i).fill(g.body()),
                        &d.swipe,
                        |s: &mut Studio| &mut s.demo.swipe,
                        controls,
                    )
                });
                let mut area = stack(w).child(g.group("swipe", w, rows).clip_rounded(24.));
                if d.rows.len() != 3 {
                    area = area.child(g.button(
                        "restore",
                        "Restore all",
                        160.,
                        Emphasis::Regular,
                        |s: &mut Studio| s.demo.rows = vec![0, 1, 2],
                    ));
                }
                area
            }
            "reorder" => {
                let items = d.rows.iter().map(|&i| {
                    SortableItem::new(
                        TRACKS[i],
                        TRACKS[i],
                        row()
                            .w_full()
                            .h(54.)
                            .center_y()
                            .child(caption(g, TRACKS[i]).grow(1.))
                            .child(icon(&ic::GRIP, 20.).color(g.muted()).a11y_hidden()),
                    )
                });
                card(
                    g,
                    w,
                    g.reorderable(
                        "mix",
                        "Track order",
                        items,
                        &d.sort,
                        |s: &mut Studio| &mut s.demo.sort,
                        |s: &mut Studio, from, to| {
                            let row = s.demo.rows.remove(from);
                            s.demo.rows.insert(to, row);
                        },
                    )
                    .w(inner),
                )
            }
            "message" => {
                let respond = |s: &mut Studio| s.demo.on = !s.demo.on;
                let mut thread = stack(inner)
                    .child(g.message("in", inner, "Meet at the lake?", false, true, respond))
                    .child(g.message("out", inner, "Right before sunset.", true, true, respond));
                if d.on {
                    thread = thread.child(g.reactions(
                        &[("♥", "Heart"), ("👍", "Like"), ("!", "Emphasis")],
                        |s: &mut Studio, i| {
                            s.demo.selected = i;
                            s.demo.picked = true;
                            s.demo.on = false;
                        },
                    ));
                } else {
                    let tag = if d.picked {
                        ["Heart", "Like", "Emphasis"][d.selected]
                    } else {
                        "React"
                    };
                    thread =
                        thread.child(g.button("reaction", tag, 124., Emphasis::Regular, respond));
                }
                card(g, w, thread)
            }
            "progress" => {
                let (v, text) = if d.active {
                    ((d.seconds / 3.) as f32, "Cancel")
                } else if d.picked {
                    (1., "Replay")
                } else {
                    (0., "Start")
                };
                let state = if d.active && d.reduced.get() {
                    caption(g, "Working…")
                } else {
                    g.progress("Preparing recording", v, false)
                };
                let mut group = stack(inner).child(state);
                if d.active && !d.reduced.get() {
                    group = group.child(g.activity());
                }
                card(
                    g,
                    w,
                    group.child(g.button(
                        "load",
                        text,
                        132.,
                        Emphasis::Regular,
                        |s: &mut Studio| {
                            s.demo.picked = false;
                            s.demo.active = !s.demo.active;
                            s.demo.seconds = 0.;
                            s.demo.started = None;
                        },
                    )),
                )
            }
            "unavailable" => {
                if d.on {
                    self.playlist(g, w, "Recent places", 0)
                } else {
                    card(
                        g,
                        w,
                        g.unavailable(
                            "No saved places",
                            "Save a place to see it here.",
                            "Show recent",
                            |s: &mut Studio| s.demo.on = true,
                        )
                        .w(inner),
                    )
                }
            }
            _ => unreachable!("list route"),
        }
    }
    pub(super) fn scaffold(&self, g: Glass, cx: &Cx<Self>, w: f32) -> El {
        let d = &self.demo;
        let refresh = |s: &mut Studio| {
            if !s.demo.active {
                s.demo.active = true;
                s.demo.started = None;
                s.demo.seconds = 0.;
            }
        };
        let reload = d.id == "refresh";
        let navigation = d.id == "scaffold";
        let n = if reload { d.count.min(8) as usize } else { 8 };
        let start = if navigation { d.tabs.selected() } else { 0 };
        let rows = (0..n).map(|j| self.item(g, w, (start + j) % 8));
        let mut content = stack(w).child(g.group("recent", w, rows));
        if reload {
            content = content.child(g.button(
                "load",
                if d.active { "Refreshing…" } else { "Refresh" },
                146.,
                Emphasis::Regular,
                refresh,
            ));
        }
        let tabs = navigation.then(|| {
            g.tab_bar(
                "nav",
                w,
                &super::scenes::TABS,
                &d.tabs,
                |s: &mut Studio| &mut s.demo.tabs,
                |s: &mut Studio, i| s.demo.tabs.select(i),
            )
        });
        g.scaffold_with_refresh(
            cx,
            "screen",
            if navigation {
                super::scenes::TABS[start].label
            } else {
                "Field recordings"
            },
            &d.page,
            |s: &mut Studio| &mut s.demo.page,
            reload.then_some(("Refresh", d.active)),
            refresh,
            content,
            tabs,
        )
    }
}
