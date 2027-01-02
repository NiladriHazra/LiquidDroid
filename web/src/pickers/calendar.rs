//! Adaptive date grid. Keep Rune's keyboard navigation, date constraints,
//! range preview and accessibility tree while matching the gallery's day cells.
use super::*;
use ld::rune_kit::{
    glyphs,
    headless::{CalendarNavAction, DatePicker, RangeRole, Weekday},
};

impl Studio {
    pub(super) fn calendar(&self, g: Glass, w: f32, available: f32, name: &str) -> El {
        let model = &self.demo;
        let multiple = model.id == "calendar" && model.selected == 1;
        let dates = model.extra_dates.clone();
        let width = w - 20.;
        let col_w = width / 7.;
        let heading = if width >= 292. { 43. } else { 37. };
        let weekday = 24.;
        // Reserve six rows even in a four-week February. Neither the header
        // nor any time wheels underneath it should jump during navigation.
        let row_h = ((available - heading - weekday - 24.) / 6.)
            .clamp(23., 44.)
            .min(col_w);
        let cell = (row_h - 3.).min(col_w - 2.);
        let ink = g.ink();
        let accent = g.accent();
        let hint = ink.alpha(if g.dark { 0.73 } else { 0.63 });
        let years = width >= 314.;
        let button_w = (width / 8.5).clamp(32., 44.);
        let day_size = (row_h * 0.54).clamp(13., 20.);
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
            .grid_container(col().multiselectable(multiple))
            .header_container(row().w(width).h(heading).center_y())
            .render_heading(move |month| {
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
                        icon(glyph, 19.)
                            .color(if nav.active { accent } else { hint })
                            .a11y_hidden(),
                    )
            })
            .grid_container(col().w(width).multiselectable(multiple))
            .render_weekday(move |day| {
                let titles = ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"];
                el().size(col_w, weekday).center().child(
                    label(
                        titles[day.col_index],
                        (col_w * 0.29).clamp(9., 12.),
                        560.,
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
                    if g.dark { Color::BLACK } else { Color::WHITE }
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
                    dot = dot.fill(accent);
                } else if marked || state.today {
                    dot = dot.border(1.4, accent);
                }
                if !state.day_disabled {
                    hit = hit.hover(ink.alpha(0.055)).press(ink.alpha(0.14));
                }
                hit.child(
                    dot.a11y_hidden().child(
                        label(
                            date.day().to_string(),
                            day_size,
                            if marked { 560. } else { 420. },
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
        g.panel(col().key("calendar-panel").w(w).py(12.).items_center(), 28.)
            .child(picker)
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
