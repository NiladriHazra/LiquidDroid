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

// A list inside a card uses its parent's sampled glass. Keep one optical
// plane for all of the rows and let the hairlines and highlights sit above it.
fn inset_group(g: Glass, key: &str, w: f32, rows: impl IntoIterator<Item = El>) -> El {
    let group = g.group(key, w, rows);
    if g.reduced_transparency {
        group
    } else {
        group.fill(g.grouped_fill().alpha(if g.dark { 0.32 } else { 0.45 }))
    }
}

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
            stack(w).child(caption(g, title)).child(inset_group(
                g,
                "list",
                w,
                (start..start + 3).map(|i| self.item(g, w, i)),
            )),
        )
    }
    pub(super) fn search_panel(&self, g: Glass, w: f32) -> El {
        const LIMIT: usize = 3;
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
            .take(LIMIT)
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
            inset_group(g, "results", w, items)
        };
        // Center the full search panel once. Reserve any unused rows outside
        // the glass so the input stays under the pointer as results narrow.
        // Field and gap, three ListRows with hairlines, group and card insets.
        let rows = LIMIT as f32;
        let group = rows * 54. + (rows - 1.) * 0.5 + 4.;
        col().w(w).min_h(52. + 14. + group + 36.).child(card(
            g,
            w,
            stack(w).child(field).child(matches),
        ))
    }
    fn swipe_track(&self, g: Glass, w: f32, id: usize, spring: rune::Spring) -> El {
        use ld::rune_kit::{SwipeEffect, SwipeEvent, SwipeRowBounds, SwipeSide};
        use rune::{Key, Phase};

        // The kit row only accepts touch swipes. Share its headless state
        // machine across mouse, pen, touch, keyboard and assistive actions.
        let swipe = &self.demo.swipe;
        let rtl = g.rtl;
        let bounds = SwipeRowBounds::new(w, 1, 1, swipe.config());
        let offset = swipe.physical_offset_for(&id, rtl);
        let reveal = move |s: &mut Studio, side| {
            let width = bounds.tray_width(side);
            drop(s.demo.swipe.step(SwipeEvent::Open { id, side, width }));
        };
        let commit = move |s: &mut Studio, side, tx: &mut Tx| {
            let d = &mut s.demo;
            drop(d.swipe.close());
            match side {
                SwipeSide::Leading => d.starred[id] = !d.starred[id],
                SwipeSide::Trailing => d.rows.retain(|&row| row != id),
            }
            if spring != rune::Spring::NONE {
                tx.animated();
                tx.motion(spring);
            }
        };
        let starred = self.demo.starred[id];
        let mark = if starred { "Unsave" } else { "Save" };
        let slide = if swipe.is_dragging(&id) {
            rune::Spring::NONE
        } else {
            spring
        };
        // Keep the hit bounds and accessibility focus fixed while sliding the
        // contents. Stop the label short of the leading edge when revealing
        // the destructive action, so users can still read its target.
        let text_shift = if offset >= 0. {
            offset
        } else {
            (offset * 0.08).max(-8.)
        };
        let face = row()
            .key(format!("track-{id}"))
            .size(w, 56.)
            .px(16.)
            .center_y()
            .focusable(true)
            // Both the track and its action sit inside two clips. Keep
            // keyboard focus inside their bounds as the tray slides out.
            .focus_ring(2., -4., g.ink())
            .focus_ring_radius(16.)
            .role("button")
            .label(TRACKS[id])
            .a11y_value(if starred { "Saved" } else { "" })
            .a11y_action("save", mark, move |s: &mut Studio, tx| {
                commit(s, SwipeSide::Leading, tx)
            })
            .a11y_action("remove", "Remove", move |s: &mut Studio, tx| {
                commit(s, SwipeSide::Trailing, tx)
            })
            .on_secondary_press(move |s: &mut Studio, _, _| reveal(s, SwipeSide::Trailing))
            .on_press(move |s: &mut Studio| {
                if s.demo.swipe.open_row().is_some() {
                    drop(s.demo.swipe.close());
                } else {
                    reveal(s, SwipeSide::Trailing);
                }
            })
            .on_key(move |s: &mut Studio, event, _| {
                if event.mods != rune::Mods::NONE {
                    return false;
                }
                match event.key {
                    Key::Left | Key::Right => reveal(
                        s,
                        if (event.key == Key::Left) != rtl {
                            SwipeSide::Trailing
                        } else {
                            SwipeSide::Leading
                        },
                    ),
                    Key::Escape if s.demo.swipe.is_open(&id) => drop(s.demo.swipe.close()),
                    _ => return false,
                }
                true
            })
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(4.)
            .on_drag(move |s: &mut Studio, d, tx| {
                let logical_dx = if rtl { -d.dx } else { d.dx };
                let now = tx.clock();
                let event = match d.phase {
                    Phase::Down => SwipeEvent::DragStart { id, bounds, now },
                    Phase::Move => SwipeEvent::DragMove {
                        id,
                        logical_dx,
                        bounds,
                        now,
                    },
                    Phase::Up if d.cancelled() => SwipeEvent::DragCancel { id },
                    Phase::Up => SwipeEvent::DragEnd {
                        id,
                        logical_dx,
                        bounds,
                        now,
                    },
                };
                for change in s.demo.swipe.step(event) {
                    if let SwipeEffect::Committed { side, .. } = change {
                        commit(s, side, tx);
                    }
                }
            })
            .press_fill(g.ink().alpha(0.07))
            .child(
                label(TRACKS[id], 17., 460., g.ink())
                    .grow(1.)
                    .offset(text_shift, 0.)
                    .offset_motion(slide)
                    .a11y_hidden(),
            )
            .child(
                icon(if starred { &ic::HEART } else { &ic::MORE }, 20.)
                    .opacity((1. - offset.abs() / 44.).max(0.))
                    .color(if starred {
                        Color::srgb(0xff375f)
                    } else {
                        g.muted()
                    })
                    .a11y_hidden(),
            );
        let mut line = el()
            .key(format!("swipe-{id}"))
            .size(w, 56.)
            .clip_soft(0.)
            .child(face);
        if offset != 0. {
            let side = if swipe.offset_for(&id) > 0. {
                SwipeSide::Leading
            } else {
                SwipeSide::Trailing
            };
            let (action, fill) = if side == SwipeSide::Leading {
                (mark, Color::srgb(0x0766de))
            } else {
                ("Remove", Color::srgb(0xd92b36))
            };
            let open = swipe.is_open(&id);
            let tray = el()
                .key(format!("action-{id}"))
                .absolute(if offset > 0. { 0. } else { w - offset.abs() }, 0.)
                .size(offset.abs(), 56.)
                .clip_soft(0.)
                .fill(fill)
                .center()
                .role("button")
                .label(action)
                .child(
                    label(action, 14., 540., Color::WHITE)
                        .opacity(((offset.abs() - 43.) / 25.).clamp(0., 1.))
                        .a11y_hidden(),
                );
            line = line.child(if open {
                g.pressable(tray)
                    .focus_ring(2., -4., Color::WHITE)
                    .focus_ring_radius(12.)
                    .on_press(move |s: &mut Studio, tx: &mut Tx| commit(s, side, tx))
            } else {
                tray.a11y_hidden()
            });
        }
        if spring == rune::Spring::NONE {
            line
        } else {
            line.motion(spring)
                .transition(rune::Transition::opacity().hold_layout())
        }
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
                let inner = w - 20.;
                let motion = !g.reduced_motion && self.optics.elasticity > 0.;
                let spring = if motion {
                    rune::Spring::new(0.32, 0.04)
                } else {
                    rune::Spring::NONE
                };
                let rows = d
                    .rows
                    .iter()
                    .map(|&i| self.swipe_track(g, inner, i, spring));
                let mut area = g.material(
                    col().w(w).items_center().py(10.).gap(10.),
                    30.,
                    Material::RegularLarge,
                );
                if d.rows.is_empty() {
                    area = area.child(caption(g, "No recordings"));
                } else {
                    area = area.child(inset_group(g, "swipe", inner, rows).clip_rounded(21.));
                }
                if d.rows.len() != 3 {
                    let restore = g.button(
                        "restore",
                        "Restore all",
                        inner.min(160.),
                        Emphasis::Regular,
                        |s: &mut Studio| {
                            s.demo.rows = vec![0, 1, 2];
                            s.demo.swipe = SwipeState::new();
                        },
                    );
                    area = area.child(if motion {
                        restore
                            .motion(spring)
                            .transition(rune::Transition::opacity())
                    } else {
                        restore
                    });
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
                    // Canvas text is shaped by Rune, so a platform emoji font
                    // cannot be assumed. Keep reactions sharp at every scale.
                    static LIKE: rune::Icon = rune::Icon {
                        name: "web-like",
                        view: 24.,
                        body: r#"<path d="M3 10h4v11H3zM7 11c3-2 5-5 5-9 2-.2 3.5 1.5 3 4l-.7 3h5a2 2 0 0 1 2 2.5l-1.6 7.3A3 3 0 0 1 16.8 21H10l-3-1" fill="none" stroke="currentColor" stroke-linejoin="round" stroke-width="1.9"/>"#,
                    };
                    static EMPHASIS: rune::Icon = rune::Icon {
                        name: "web-emphasis",
                        view: 24.,
                        body: r#"<path d="M8 4v10M16 4v10M8 19v.2M16 19v.2" fill="none" stroke="currentColor" stroke-width="3.2" stroke-linecap="round"/>"#,
                    };
                    let mut reactions = row().h(52.).center_y().gap(6.);
                    for (i, (name, glyph)) in [
                        ("Heart", &ic::HEART),
                        ("Like", &LIKE),
                        ("Emphasis", &EMPHASIS),
                    ]
                    .into_iter()
                    .enumerate()
                    {
                        reactions = reactions.child(g.icon_button(
                            name,
                            name,
                            glyph,
                            move |s: &mut Studio| {
                                s.demo.selected = i;
                                s.demo.picked = true;
                                s.demo.on = false;
                            },
                        ));
                    }
                    thread = thread.child(reactions);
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
        let recent = g.group("recent", w, rows).fill(Color::BLACK.alpha(0.));
        // Add the labels after the refractive child so the GPU never
        // captures or dims the text it is about to present.
        let mut content = stack(w).child(
            g.material(col().w(w), 24., Material::RegularLarge)
                .child(recent),
        );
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
