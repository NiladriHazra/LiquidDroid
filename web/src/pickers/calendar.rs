//! Adaptive date grid. Keep Rune's keyboard navigation, date constraints,
//! range preview and accessibility tree while matching the gallery's day cells.
use super::*;
use ld::rune_kit::{
    glyphs,
    headless::{CalendarNavAction, DatePicker, RangeRole, Weekday},
};

impl Demo {
    pub(crate) fn align_month_chooser(&mut self) {
        self.wheel = WheelPickerState::at(usize::from(self.date.month() - 1));
        self.year = WheelPickerState::at((self.date.year() - 1900).clamp(0, 200) as usize);
    }
}

impl Studio {
    fn calendar_title(&self, g: Glass, height: f32, progress: f32) -> El {
        let title = self.demo.date.view_month().title();
        let toggle = row()
            .key("browse-month")
            .h(height)
            .grow(1.)
            .px(10.)
            .center_y()
            .gap(5.)
            .radius(height * 0.5)
            .role("button")
            .expanded(self.demo.modal.is_visible())
            .label(title.clone())
            .child(label(title, 17., 600., g.ink()).truncate().unselectable())
            .child(
                icon(&glyphs::CHEVRON_RIGHT, 16.)
                    .rotate(progress * std::f32::consts::FRAC_PI_2)
                    .rotate_motion(rune::Anim::INSTANT)
                    .color(g.accent())
                    .a11y_hidden(),
            );
        g.pressable(toggle).on_press(|s: &mut Studio, tx: &mut Tx| {
            let d = &mut s.demo;
            if !d.modal.is_visible() {
                d.align_month_chooser();
                tx.focus("month", false);
            } else {
                tx.focus("browse-month", false);
            }
            // The two sets of controls occupy the same pixels. Hand over
            // immediately and animate only the enclosing height and chevron.
            tx.instant();
            d.modal.set(!d.modal.is_visible());
            tx.haptic(rune::Haptic::Selection);
        })
    }

    pub(super) fn calendar(&self, g: Glass, w: f32, available: f32, name: &str) -> El {
        let model = &self.demo;
        let multiple = model.id == "calendar" && model.selected == 1;
        let dates = model.extra_dates.clone();
        let standalone = model.id == "calendar";
        let pad = if standalone { 14. } else { 10. };
        let width = w - 2. * pad;
        let col_w = width / 7.;
        let heading = if standalone {
            45.
        } else if width >= 292. {
            43.
        } else {
            37.
        };
        let weekday = if standalone { 31. } else { 24. };
        // Reserve six rows even in a four-week February. Neither the header
        // nor any time wheels underneath it should jump during navigation.
        let row_h = ((available - heading - weekday - 2. * pad) / 6.)
            .clamp(23., 45.)
            .min(col_w.max(32.));
        let cell = (row_h - 1.)
            .min(col_w - 1.)
            .min(if multiple { 34. } else { 44. });
        let ink = g.ink();
        let accent = g.accent();
        let hint = ink.alpha(if g.dark { 0.73 } else { 0.63 });
        let years = !standalone && width >= 314.;
        let button_w = if standalone {
            45.
        } else {
            (width / 8.5).clamp(32., 44.)
        };
        let day_size = (col_w * 0.74).min(row_h * 0.60).clamp(13., 20.);
        let mut header = row().w(width).h(heading).center_y();
        // A stable viewport keeps the title in the same focus scope during a
        // reversal. Leave space around its contents for keyboard focus rings.
        let inset = if standalone { 6. } else { 0. };
        let panel = g.panel(
            col()
                .key("calendar-panel")
                .w(w)
                .py(pad - inset)
                .items_center(),
            28.,
        );
        let viewport = |height, body: El| {
            el().size(width + 2. * inset, height + 2. * inset)
                .clip_rounded(0.)
                .child(body.absolute(inset, inset))
        };
        let progress = if standalone {
            model.modal.progress()
        } else {
            0.
        };
        let grid_height = heading + weekday + 6. * row_h;
        let mut display_height = grid_height;
        if standalone {
            // Keep the navigation actions, focus and grid semantics in Rune.
            // Mobile places the month button before both navigation arrows.
            header = header.child(self.calendar_title(g, heading, progress));
            if model.modal.mounted() {
                let wheels = WheelStyle::new(g, width, available - heading - 2. * pad);
                let wheel_height = wheels.pitch * wheels.rows as f32;
                display_height += (heading + wheel_height - grid_height) * progress;
                if model.modal.is_visible() {
                    let chooser = col()
                        .w(width)
                        .key("calendar")
                        .child(header.key("calendar-header"))
                        .child(wheels.months(model));
                    return panel.child(viewport(display_height, chooser)).on_key(
                        |s: &mut Studio, event, tx| {
                            if event.key != rune::Key::Escape {
                                return false;
                            }
                            tx.instant();
                            s.demo.modal.set(false);
                            tx.focus("browse-month", true);
                            true
                        },
                    );
                }
            }
        }
        let mut picker = DatePicker::new(&model.date)
            .key("calendar")
            .label(name)
            .today(self.today)
            .min(DateValue::new(1900, 1, 1).unwrap())
            .max(DateValue::new(2100, 12, 31).unwrap())
            .first_day_of_week(Weekday::Sunday)
            .year_navigation(years)
            .on_edit(|s: &mut Studio| &mut s.demo.date)
            .on_select_tx(move |s: &mut Studio, day, tx| {
                if multiple {
                    let dates = &mut s.demo.extra_dates;
                    match dates.binary_search(&day) {
                        Ok(i) => {
                            dates.remove(i);
                        }
                        Err(i) => dates.insert(i, day),
                    }
                    // The last focus target and the selected set are distinct.
                    s.demo.date.set_selected(None);
                }
                tx.haptic(rune::Haptic::Selection);
            })
            .on_range_anchor_tx(|_: &mut Studio, _, tx| tx.haptic(rune::Haptic::Selection))
            .on_select_range_tx(|_: &mut Studio, _, tx| {
                tx.haptic(rune::Haptic::Selection);
                // Publish all selected cells even if the pointer stays put
                // after committing a previously highlighted preview.
                tx.wake_after(Duration::ZERO);
            })
            .root_container(col().w(width))
            .header_container(header)
            .render_heading(move |month| {
                if standalone {
                    return el().size(0., 0.).a11y_hidden();
                }
                row().grow(1.).center().child(
                    label(month.title(), (width * 0.066).clamp(14., 18.), 590., ink).unselectable(),
                )
            })
            .render_nav(move |nav| {
                let glyph = match nav.action {
                    CalendarNavAction::PrevYear => &glyphs::CHEVRONS_LEFT,
                    CalendarNavAction::NextYear => &glyphs::CHEVRONS_RIGHT,
                    CalendarNavAction::PrevMonth => &glyphs::CHEVRON_LEFT,
                    CalendarNavAction::NextMonth => &glyphs::CHEVRON_RIGHT,
                };
                row()
                    .size(button_w, heading)
                    .center()
                    .radius(heading / 2.)
                    .hover(ink.alpha(0.06))
                    .press(ink.alpha(0.14))
                    .child(
                        icon(glyph, if standalone { 25. } else { 19. })
                            .color(if nav.active { accent } else { hint })
                            .a11y_hidden(),
                    )
            })
            .grid_container(col().w(width).multiselectable(multiple))
            .render_weekday(move |day| {
                let titles = ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"];
                let title = titles[day.col_index];
                el().size(col_w, weekday)
                    .pt(if standalone { 11. } else { 0. })
                    .center()
                    .child(
                        label(
                            if col_w < 38. { &title[..1] } else { title },
                            (col_w * 0.34).clamp(11., 13.),
                            600.,
                            hint,
                        )
                        .a11y_hidden(),
                    )
            })
            .render_empty_cell(move || el().size(col_w, row_h))
            .render_day(move |state| {
                let date = state.day.date;
                let endpoint = state.range_role.is_endpoint();
                let selected = if multiple {
                    dates.binary_search(&date).is_ok()
                } else {
                    state.selected
                };
                let marked = if state.range_role == RangeRole::None {
                    selected
                } else {
                    endpoint
                };
                let mut hit = el().size(col_w, row_h).center().radius(cell * 0.5);
                let strong = marked && (!state.range_preview || selected);
                let color = if strong {
                    if g.dark && !multiple {
                        Color::BLACK
                    } else {
                        Color::WHITE
                    }
                } else if state.today {
                    accent
                } else if state.day_disabled || !state.day.in_month {
                    ink.alpha(0.37)
                } else {
                    ink
                };
                if matches!(
                    state.range_role,
                    RangeRole::Start | RangeRole::Middle | RangeRole::End
                ) {
                    let left = if state.is_range_start() {
                        col_w * 0.5
                    } else {
                        0.
                    };
                    let right = if state.is_range_end() {
                        col_w * 0.5
                    } else {
                        col_w
                    };
                    hit = hit.child(
                        el().absolute(left, (row_h - cell) * 0.5)
                            .size(right - left, cell)
                            .fill(accent.alpha(if state.range_preview { 0.10 } else { 0.2 }))
                            .a11y_hidden(),
                    );
                }
                let mut dot = el().size(cell, cell).radius(cell * 0.5).center();
                if strong {
                    dot = dot.fill(
                        if standalone && !multiple && state.range_role == RangeRole::None {
                            ink
                        } else {
                            accent
                        },
                    );
                } else if marked {
                    dot = dot.border(1.4, accent);
                } else if state.today && !multiple {
                    dot = dot.fill(accent.alpha(0.12));
                }
                if !state.day_disabled {
                    hit = hit.hover(ink.alpha(0.055)).press(ink.alpha(0.14));
                }
                hit.child(
                    dot.a11y_hidden().child(
                        label(
                            date.day().to_string(),
                            day_size,
                            if marked { 600. } else { 400. },
                            color,
                        )
                        .unselectable(),
                    ),
                )
            })
            .build();
        if multiple && !model.extra_dates.is_empty() {
            // DatePicker marks only the last day in single-selection mode.
            // Reflect the whole set without moving the keyboard's roving stop.
            let selected: std::collections::HashSet<_> = model
                .extra_dates
                .iter()
                .map(|day| day.full_label())
                .collect();
            mark_selected(&mut picker, &selected);
        }
        if standalone {
            // Keep weekday names and the heading stationary. All six weeks
            // travel together, so two different dates never share a glyph.
            let month = model.date.year() * 12 + i32::from(model.date.month());
            let previous = model.displayed_month.replace(Some(month));
            let change = month - previous.unwrap_or(month);
            let slide =
                !g.reduced_motion && !model.modal.mounted() && (1..=3).contains(&change.abs());
            let edge = width * change.signum() as f32;
            if let Some(grid) = picker.children.get_mut(1).filter(|g| g.children.len() > 1) {
                let mut weeks = grid.children.split_off(1);
                if model.mobile {
                    // Like the Mobile pager, a date appears on exactly one
                    // page. Replace the entire padded cell, including its
                    // press and focus handlers, with a noninteractive space.
                    let view = model.date.view_month();
                    let start = view.first_day().weekday().num_days_from_sunday() as usize;
                    let days = start..start + usize::from(view.last_day().day());
                    for (index, cell) in weeks
                        .iter_mut()
                        .flat_map(|week| &mut week.children)
                        .enumerate()
                    {
                        if !days.contains(&index) {
                            *cell = el().size(col_w, row_h).a11y_hidden();
                        }
                    }
                }
                let mut page = col().w(width).key(format!("weeks-{month}"));
                page.children = weeks;
                let mut window = el().w(width).h(row_h * 6.).clip_rounded(0.);
                if slide {
                    let motion = rune::Curve::tween(0.22, rune::Easing::cubic(0.4, 0., 0.2, 1.));
                    page = page
                        .transition(rune::Transition::offset(edge, 0.))
                        .transition_motion(motion, motion);
                    window = window
                        .child_exit(rune::Transition::offset(-edge, 0.).fade_last(0.01))
                        .child_exit_motion(motion);
                } else {
                    page = page.transition(rune::Transition::none());
                }
                grid.children.push(window.child(page));
            }
            panel.child(viewport(display_height, picker))
        } else {
            panel.child(picker)
        }
    }
}

fn mark_selected(node: &mut El, selected: &std::collections::HashSet<String>) {
    if node.label_ref().is_some_and(|name| selected.contains(name)) {
        *node = std::mem::replace(node, el()).focus_selected(true);
        return;
    }
    for child in &mut node.children {
        mark_selected(child, selected);
    }
}
