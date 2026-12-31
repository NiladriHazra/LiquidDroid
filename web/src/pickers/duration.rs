//! Duration wheels use integer seconds regardless of the visible units.
//! Only a mounted duration picker owns lists of options and wheel state.
use super::*;
use ld::rune_kit::WheelPicker;

pub(crate) struct DurationWheels {
    step: usize,
    selected: [usize; 3],
    columns: [WheelPickerState; 3],
    options: [Rc<[WheelOption<usize>]>; 3],
}

impl DurationWheels {
    pub(crate) fn new(countdown: bool) -> Box<Self> {
        let step = if countdown { 5 } else { 1 };
        let selected = if countdown { [1, 6, 0] } else { [1, 15, 30] };
        let values = |end: usize, stride: usize| -> Rc<[WheelOption<usize>]> {
            (0..end)
                .step_by(stride)
                .enumerate()
                .map(|(i, n)| WheelOption::new(i, n.to_string()))
                .collect()
        };
        Box::new(Self {
            step,
            selected,
            columns: selected.map(WheelPickerState::at),
            options: [
                values(24, 1),
                values(60, step),
                values(if countdown { 0 } else { 60 }, 1),
            ],
        })
    }

    pub(crate) fn seconds(&self) -> usize {
        let [hour, minute, second] = self.selected;
        hour * 3600 + minute * self.step * 60 + second
    }

    pub(crate) fn set(&mut self, seconds: usize) {
        let n = seconds.min(86_399);
        let rows = [
            n / 3600,
            n / 60 % 60 / self.step,
            if self.step == 1 { n % 60 } else { 0 },
        ];
        for (col, selected) in rows.into_iter().enumerate() {
            // An echoed edit in one column must not cancel a second fling.
            if selected != self.selected[col] {
                self.selected[col] = selected;
                self.columns[col] = WheelPickerState::at(selected);
            }
        }
    }

    pub(super) fn view(&self, g: Glass, width: f32, wheel: &WheelStyle) -> El {
        let count = if self.step == 1 { 3 } else { 2 };
        let w = width.min(320.) / count as f32;
        let height = wheel.rows as f32 * wheel.pitch;
        let digits = (w * 0.24).clamp(14., 22.).min(wheel.pitch - 6.);
        let unit = (w * 0.17).clamp(12., 17.).min(wheel.pitch - 7.);
        let ink = g.ink();
        let hours = match (w < 82., self.selected[0]) {
            (true, _) => "hr",
            (_, 1) => "hour",
            _ => "hours",
        };
        let mut row = row().center_y();
        let columns = [
            ("hours", "Hours", hours),
            ("minutes", "Minutes", "min"),
            ("seconds", "Seconds", "sec"),
        ];
        for (i, (key, name, suffix)) in columns.into_iter().take(count).enumerate() {
            // Keep the unit stationary. The entire column, including the
            // text on the right, remains a single draggable spinbutton.
            let offset = if i == 0 && w >= 82. {
                unit * 2.8
            } else {
                unit * 1.95
            };
            let units = el()
                .absolute((w - offset + digits * 1.3) * 0.5 + 3., 0.)
                .h(height)
                .center_y()
                .child(label(suffix, unit, 570., ink).a11y_hidden());
            let picker = WheelPicker::shared(&self.columns[i], self.options[i].clone())
                .key(key)
                .label(name)
                .value(Some(self.selected[i]))
                .width(w)
                .visible_count(wheel.rows)
                .item_height(wheel.pitch)
                .tilt(true)
                .min_opacity(0.24)
                .min_scale(0.82)
                .indicator(wheel.clear_band())
                .reduced_motion(g.reduced_motion)
                .haptics(true)
                .render_item(move |item, look| {
                    row_digits(&item.label, digits, offset, ink, look.selected)
                })
                .on_edit(move |s: &mut Studio| {
                    let d = &mut s.demo;
                    &mut d
                        .duration
                        .get_or_insert_with(|| Self::new(d.id == "countdown"))
                        .columns[i]
                })
                .on_change(move |s: &mut Studio, next| {
                    if let Some(value) = &mut s.demo.duration {
                        value.selected[i] = next;
                    }
                })
                .build(&wheel.kit);
            row = row.child(el().size(w, height).child(units).child(picker));
        }
        wheel.band(row)
    }
}

fn row_digits(digits: &str, size: f32, offset: f32, ink: Color, selected: bool) -> El {
    row()
        .center_y()
        .child(
            label(digits, size, if selected { 510. } else { 410. }, ink)
                .w(size * 1.3)
                .align(rune::Align::End),
        )
        .child(el().w(offset))
}
