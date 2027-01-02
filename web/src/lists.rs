use super::scenes::{PAUSE, PLAY, STOPS, caption, card, heading, stack};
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
    pub(super) fn search_panel(&self, g: Glass, w: f32, available: f32) -> El {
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
        // Give space to complete rows first. At 360 px tall, fixed card
        // insets would cut the last title in half. Allow the field to scroll
        // along with the results if the keyboard leaves less than one row.
        let rows = |n: usize| n as f32 * 54. + (n - 1) as f32 * 0.5 + 4.;
        let group = rows(LIMIT);
        let field_h = 52.;
        let minimum = field_h + 18.;
        let height = (1..=LIMIT)
            .rev()
            .map(rows)
            .find(|h| h + minimum <= available);
        let Some(height) = height else {
            return col()
                .key("search-viewport")
                .size(w, available.max(1.))
                .clip_rounded(22.)
                .scroll(rune::ScrollSpec::default())
                .child(card(g, w, stack(w).child(field).child(matches)));
        };
        let space = (available - field_h - height).min(50.);
        let gap = (space * 0.28).max(6.);
        let pad = (space - gap) * 0.5;
        let matches = if height < group {
            col()
                .key("tracks-viewport")
                .size(w, height)
                .clip_rounded(21.)
                .scroll(rune::ScrollSpec::default())
                .child(matches)
        } else {
            matches
        };
        let panel = col().w(w).items_center().py(pad).gap(gap);
        col().w(w).min_h(field_h + space + height).child(
            g.material(panel, 28., Material::RegularLarge)
                .child(field)
                .child(matches),
        )
    }
    fn swipe_track(
        &self,
        g: Glass,
        w: f32,
        id: usize,
        spring: rune::Spring,
        layout: rune::Spring,
    ) -> El {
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
        let mobile = self.demo.mobile;
        let title = if mobile { STOPS[id] } else { TRACKS[id] };
        let mark = match (mobile, starred) {
            (true, true) => "Unpin",
            (true, false) => "Pin",
            (false, true) => "Unsave",
            (false, false) => "Save",
        };
        let status = match (mobile, starred) {
            (true, true) => "Pinned",
            (true, false) => "Pacific Coast",
            (false, true) => "Saved",
            (false, false) => "",
        };
        let mut text = col().grow(1.).child(label(title, 17., 460., g.ink()));
        if mobile {
            text = text.child(label(status, 14., 440., g.muted()));
        }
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
            .drawn_rect_into(&self.stats.events.row_rect(id))
            .size(w, 56.)
            .px(16.)
            .center_y()
            .focusable(true)
            // Both the track and its action sit inside two clips. Keep
            // keyboard focus inside their bounds as the tray slides out.
            .focus_ring(2., -4., g.ink())
            .focus_ring_radius(16.)
            .role("button")
            .label(title)
            .a11y_value(status)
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
                } else if mobile {
                    s.demo.starred[id] = !s.demo.starred[id];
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
                text.offset(text_shift, 0.)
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
                .transition(rune::Transition::none())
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
            let mut presence = rune::Transition::opacity().hold_layout();
            presence.insertion.opacity_window = (0., 0.58);
            // Clear the retiring red action before the next subtitle
            // crosses its old slot. The surrounding rows keep travelling.
            presence.removal.opacity_window = (0.62, 1.);
            line.motion(layout)
                .frame_motion(layout)
                .transition(presence)
                .transition_motion(spring, spring)
        }
    }

    pub(super) fn lists(&self, g: Glass, w: f32) -> El {
        let d = &self.demo;
        let inner = w - 32.;
        let body = match d.id.as_str() {
            "search" | "unavailable" if d.mobile => self.mobile_places(g, w),
            "message" if d.mobile => {
                let mut thread = stack(w)
                    .child(g.message(
                        "question",
                        w,
                        "Meet at the beach?",
                        false,
                        true,
                        |s: &mut Studio| {
                            s.demo.selected = 0;
                            s.demo.picked = true;
                        },
                    ))
                    .child(g.message(
                        "answer",
                        w,
                        "Just before sunset",
                        true,
                        true,
                        |s: &mut Studio| {
                            s.demo.selected = 1;
                            s.demo.picked = true;
                        },
                    ));
                if d.picked {
                    let mut reply = g.message(
                        "reply",
                        w,
                        "See you there!",
                        false,
                        true,
                        |s: &mut Studio| s.demo.picked = false,
                    );
                    if !g.reduced_motion && self.optics.elasticity > 0. {
                        reply = reply
                            .motion(rune::Spring::new(0.3, 0.05))
                            .transition(rune::Transition::opacity());
                    }
                    thread = thread.child(reply);
                }
                thread
            }
            "editor" => {
                let content = stack(inner)
                    .child(g.field(
                        "title",
                        if d.mobile { "Name" } else { "Recording name" },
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
            "search" => self.search_panel(g, w, f32::INFINITY),
            "swipe" => {
                let inner = w - 20.;
                let motion = !g.reduced_motion && self.optics.elasticity > 0.;
                let spring = if motion {
                    rune::Spring::new(0.32, 0.04)
                } else {
                    rune::Spring::NONE
                };
                // Return each restored row and its hit box to the same slot
                // before a second swipe. Animate the new face separately.
                let total = if d.mobile { STOPS.len() } else { 3 };
                let full = d.rows.len() == total;
                let layout = if full { rune::Spring::NONE } else { spring };
                let rows = d
                    .rows
                    .iter()
                    .map(|&i| self.swipe_track(g, inner, i, spring, layout));
                let mut area = g.material(
                    col().w(w).items_center().py(10.).gap(10.),
                    30.,
                    Material::RegularLarge,
                );
                if d.rows.is_empty() {
                    area = area.child(caption(
                        g,
                        if d.mobile {
                            "No saved places"
                        } else {
                            "No recordings"
                        },
                    ));
                } else {
                    area = area.child(
                        inset_group(g, "swipe", inner, rows)
                            .clip_rounded(21.)
                            .frame_motion(layout),
                    );
                }
                if !full {
                    let restore = g.button(
                        "restore",
                        "Restore all",
                        inner.min(160.),
                        Emphasis::Regular,
                        move |s: &mut Studio| {
                            s.demo.rows = (0..total).collect();
                            s.demo.swipe = SwipeState::new();
                        },
                    );
                    area = area.child(if motion {
                        // Keep one stable button target. Let the last row
                        // clear this space before the button fades up.
                        let mut fade = rune::Transition::opacity();
                        fade.insertion.opacity_window = (0.66, 1.);
                        restore
                            .motion(spring)
                            .transition(fade)
                            .transition_motion(spring, rune::Anim::INSTANT)
                    } else {
                        restore
                    });
                }
                area
            }
            "reorder" => {
                let tracks: &[&str] = if d.mobile { &STOPS } else { &TRACKS };
                let items = d.rows.iter().map(|&i| {
                    SortableItem::new(
                        tracks[i],
                        tracks[i],
                        row()
                            .drawn_rect_into(&self.stats.events.row_rect(i))
                            .w_full()
                            .h(54.)
                            .center_y()
                            .child(caption(g, tracks[i]).grow(1.))
                            .child(icon(&ic::GRIP, 20.).color(g.muted()).a11y_hidden()),
                    )
                });
                card(
                    g,
                    w,
                    g.reorderable(
                        "mix",
                        if d.mobile { "Stops" } else { "Track order" },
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
                    ((d.seconds / d.export_duration()) as f32, "Cancel")
                } else if d.picked {
                    (1., "Replay")
                } else {
                    (0., "Start")
                };
                let state = if d.mobile {
                    let amount = if d.picked { 1. } else { 0.08 + v * 0.92 };
                    let text = if d.picked {
                        "Saved to Photos"
                    } else if d.active {
                        "Saving video"
                    } else {
                        "Ready to save"
                    };
                    // Keep the cancel and replay target at the same point
                    // while the spinner appears and the filename updates.
                    let mut status = row()
                        .w(inner)
                        .h(26.)
                        .center_y()
                        .child(caption(g, text).grow(1.));
                    if d.active && !d.reduced.get() {
                        status = status.child(g.activity());
                    }
                    col()
                        .w(inner)
                        .gap(8.)
                        .child(label(
                            format!("Coastline.mov  ·  {:.0}%", amount * 100.),
                            15.,
                            480.,
                            g.ink(),
                        ))
                        .child(g.progress("Export", amount, false))
                        .child(status)
                } else if d.active && d.reduced.get() {
                    caption(g, "Working…")
                } else {
                    g.progress("Preparing recording", v, false)
                };
                let mut group = stack(inner).child(state);
                if !d.mobile && d.active && !d.reduced.get() {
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
        };
        if !d.mobile {
            return body;
        }
        let title = match d.id.as_str() {
            "editor" => "Album name",
            "search" => "Places",
            "swipe" => "Saved places",
            "reorder" => "Road trip",
            "progress" => "Export",
            "message" => "Messages",
            _ => "Favorites",
        };
        let mut page = col().w(w).gap(14.).child(heading(g, w, title));
        if d.id == "reorder" {
            page = page.child(g.section_title("Stops"));
        }
        if d.id == "swipe" {
            page = page.child(g.section_title("California"));
        }
        page.child(body)
    }
    /// Use the same bottom action, expanding field and close spring as
    /// the Mobile scene. Only the results scroll when the keyboard opens.
    pub(super) fn places_screen(
        &self,
        g: Glass,
        cx: &Cx<Self>,
        w: f32,
        places: &ld::inputs::FloatingSearch,
    ) -> El {
        let (width, height) = cx.window_size();
        let [top, right, bottom, left] = cx.safe_area();
        let w = w.min((width - left - right - 36.).max(160.));
        let x = left + (width - left - right - w) * 0.5;
        let top = top.max(if height >= 610. {
            (height * 0.156).min(148.)
        } else {
            12.
        });
        let bottom = bottom.max(cx.keyboard_inset());
        let y = (height - bottom - 72.).max(0.);
        let content = self.lists(g, w);
        let list = col()
            .key("search-results")
            .absolute(x, top)
            .size(w, (y - top - 8.).max(1.))
            .scroll(rune::ScrollSpec::default())
            .child(content);
        let action = g.floating_search(
            "find-place",
            "Search places",
            w,
            places,
            |s: &mut Studio| s.demo.places.get_or_insert_default(),
        );
        el().size(width, height)
            .child(list)
            .child(action.absolute(x, y))
    }

    fn mobile_places(&self, g: Glass, w: f32) -> El {
        let d = &self.demo;
        let searching = d.id == "search";
        if !searching && !d.on {
            return card(
                g,
                w,
                g.unavailable(
                    "No favorites yet",
                    "Save a place to find it here.",
                    "Browse places",
                    |s: &mut Studio| s.demo.on = true,
                )
                .w(w - 32.),
            );
        }
        let mut page = col().w(w).gap(12.);
        if searching && d.on {
            page = page.child(
                g.search_token("favorites", "Favorites", |s: &mut Studio| s.demo.on = false),
            );
        }
        let query = d.query().trim().to_lowercase();
        let rows: Vec<_> = STOPS
            .iter()
            .enumerate()
            .filter(|(i, name)| {
                (!searching || !d.on || *i == 2 || d.starred[*i])
                    && name.to_lowercase().contains(&query)
            })
            .map(|(i, name)| {
                g.list_row(
                    &format!("place-{i}"),
                    w,
                    name,
                    if d.starred[i] { "Saved" } else { "" },
                    move |s: &mut Studio| {
                        s.demo.starred[i] = !s.demo.starred[i];
                    },
                )
            })
            .collect();
        if rows.is_empty() {
            page.child(card(
                g,
                w,
                g.unavailable(
                    "No matches",
                    "Try another place.",
                    "Clear search",
                    |s: &mut Studio| {
                        if let Some(places) = &mut s.demo.places {
                            places.editor.replace_text("");
                        }
                    },
                )
                .w(w - 32.),
            ))
        } else {
            page.child(g.section_title("California"))
                .child(g.group("places", w, rows))
        }
    }

    pub(super) fn mobile_tracks(&self, g: Glass, w: f32, height: Option<f32>) -> El {
        const NAMES: [&str; 18] = [
            "Coastline",
            "Sea breeze",
            "Pacific light",
            "Headlands",
            "Driftwood",
            "Blue hour",
            "Low tide",
            "Montara",
            "Cloud cover",
            "Waterline",
            "Harbor lights",
            "Sundown",
            "Afterglow",
            "Offshore",
            "Moonrise",
            "First light",
            "Cove",
            "Fog on the bridge",
        ];
        let mut tracks = col().w(w);
        if let Some(h) = height {
            tracks = tracks
                .key("tracks")
                .h(h - 24.)
                .scroll(rune::ScrollSpec::default())
                .always_bounce_y(true);
            tracks = g.scroll_edges(tracks, 12., 12.);
        }
        for (i, name) in NAMES.iter().enumerate() {
            let active = self.demo.picked && self.demo.selected == i;
            let action = if active { "Pause" } else { "Play" };
            let line = row()
                .key(format!("track-{i}"))
                .size(w, 58.)
                .center_y()
                .gap(16.)
                .px(18.)
                .focusable(true)
                .label(format!("{action} {name}"))
                .role("button")
                .press_fill(g.ink().alpha(0.08))
                .on_press(move |s: &mut Studio, _: &mut Tx| activate(s, i))
                .child(
                    icon(if active { &PAUSE } else { &PLAY }, 16.)
                        .color(g.ink())
                        .a11y_hidden(),
                )
                .child(label(*name, 18., 510., g.ink()).grow(1.).a11y_hidden())
                .child(label(format!("{:02}", i + 1), 15., 420., g.muted()).a11y_hidden());
            tracks = tracks.child(line);
        }
        if let Some(h) = height {
            g.material(col().size(w, h).py(12.), 28., Material::RegularLarge)
                .child(tracks)
        } else {
            tracks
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
        if d.mobile {
            if navigation {
                // The Mobile scaffold keeps its two-line toolbar fixed. Only
                // the list scrolls, so its title never overlaps a second copy.
                let (width, height) = cx.window_size();
                let [top, right, bottom, left] = cx.safe_area();
                let top = top.max(if height >= 610. { 92. } else { 8. });
                let bar = g
                    .panel(
                        col().w(width).h(top + 56.).pt(top).items_center().gap(2.),
                        0.,
                    )
                    .child(caption(g, "Library"))
                    .child(label("Field recordings", 13., 460., g.muted()));
                let viewport = col()
                    .key("library")
                    .size(w, (height - top - 56. - bottom).max(1.))
                    .scroll(rune::ScrollSpec::default())
                    .always_bounce_y(true)
                    .child(self.mobile_tracks(g, w, None));
                let x = left + (width - right - left - w) * 0.5;
                return el()
                    .size(width, height)
                    .child(g.scroll_edges(viewport, 22., 20.).absolute(x, top + 56.))
                    .child(bar.absolute(0., 0.));
            }
            let content = {
                let mut rows = Vec::new();
                for (i, title, time, quantity) in [
                    (0, "Sunset at Big Sur", "Just now", "4 photos"),
                    (1, "Point Lobos", "Yesterday", "12 photos"),
                    (2, "Carmel Beach", "Friday", "8 photos"),
                ] {
                    if i == 0 && !d.picked {
                        continue;
                    }
                    rows.push(g.list_row(
                        &format!("album-{i}"),
                        w,
                        title,
                        if d.starred[i] { quantity } else { time },
                        move |s: &mut Studio| s.demo.starred[i] = !s.demo.starred[i],
                    ));
                }
                stack(w)
                    .child(g.section_title("Pacific Coast"))
                    .child(g.group("album", w, rows))
                    .child(g.button(
                        "load",
                        if d.active { "Refreshing…" } else { "Refresh" },
                        146.,
                        Emphasis::Regular,
                        refresh,
                    ))
            };
            let mut layout = d.page;
            let (_, height) = cx.window_size();
            if height >= 610. {
                layout.top_inset = (height * 0.08).min(74.);
            }
            return g.scaffold_with_refresh(
                cx,
                "mobile-screen",
                "Shared album",
                &layout,
                |s: &mut Studio| &mut s.demo.page,
                Some(("Refresh", d.active)),
                refresh,
                content,
                None,
            );
        }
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
