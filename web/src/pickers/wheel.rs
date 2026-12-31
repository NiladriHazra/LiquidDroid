//! Match LiquidDroid's wheel pitch, continuous selection row and type while
//! leaving hit testing, momentum, keyboard and accessibility to Rune.
use super::*;
use ld::rune_kit::{Kit, WheelIndicatorStyle, WheelPicker};

impl Demo {
    /// Keep a small shared window around the chosen day. It moves only on
    /// commit, never under a moving finger, and costs no more at year 2100.
    pub(crate) fn align_appointment(&mut self, day: DateValue) {
        let min = DateValue::new(1900, 1, 1).unwrap();
        let max = DateValue::new(2100, 12, 31).unwrap();
        let first = self.appointment_days.first().map(|d| d.value);
        let last = self.appointment_days.last().map(|d| d.value);
        let left = first.is_none_or(|d| d > min && d.days_until(day) < 32);
        let right = last.is_none_or(|d| d < max && day.days_until(d) < 32);
        if left || right {
            let options: Vec<_> = (-128..=128)
                .filter_map(|offset| day.add_days(offset))
                .filter(|d| (min..=max).contains(d))
                .map(|d| {
                    let label = format!(
                        "{}, {} {}",
                        &d.weekday().full_name()[..3],
                        DateValue::month_short_name(d.month()),
                        d.day(),
                    );
                    WheelOption::new(d, label)
                })
                .collect();
            self.appointment_days = options.into();
        }
        let index = self.appointment_days[0].value.days_until(day) as usize;
        if self.wheel.selected_index() != Some(index) {
            self.wheel.snap_to_index(index);
        }
    }
}

pub(super) struct WheelStyle {
    pub(super) pitch: f32,
    pub(super) rows: usize,
    pub(super) kit: Kit,
    width: f32,
    glass: Glass,
}

impl WheelStyle {
    pub(super) fn new(glass: Glass, width: f32, available: f32) -> Self {
        let rows = if available >= 216. { 7 } else { 5 };
        let pitch = (available / rows as f32).clamp(26., 32.);
        let mut kit = glass.wheel_kit();
        // Scaling Kit itself would also force every column wider. Fit the
        // labels independently so the year and period remain visible.
        let size = glass.type_size(22.).min(pitch - 6.).min(width * 0.097);
        kit.ty.body = rune::TextStyle::new(size, 410.);
        kit.ty.body_medium = rune::TextStyle::new(size, 510.);
        Self {
            pitch,
            rows,
            kit,
            width,
            glass,
        }
    }

    pub(super) fn clear_band(&self) -> WheelIndicatorStyle {
        WheelIndicatorStyle::new()
            .fill(Color::BLACK.alpha(0.))
            .border_width(0.)
    }

    pub(super) fn band(&self, columns: El) -> El {
        let height = self.pitch * self.rows as f32;
        let marker = self.pitch + 2.;
        let ink = self.glass.ink();
        el().size(self.width, height)
            .center()
            .child(
                el().absolute(0., (height - marker) * 0.5)
                    .size(self.width, marker)
                    .radius(marker * 0.5)
                    .fill(ink.alpha(if self.glass.dark { 0.12 } else { 0.075 }))
                    .a11y_hidden(),
            )
            .child(columns)
    }

    pub(super) fn fit_appointment(&mut self, date_width: f32) {
        // Each native WheelPicker row keeps 8 points of internal padding.
        // Size against the text area so that even PM is never ellipsized.
        let column = (self.width - date_width - 4.) / 3.;
        let size =
            ((column - 17.) / 1.69).clamp(12., self.glass.type_size(22.).min(self.pitch - 6.));
        self.kit.ty.body = rune::TextStyle::new(size, 410.);
        self.kit.ty.body_medium = rune::TextStyle::new(size, 510.);
    }

    pub(super) fn appointment(&self, d: &Demo, time: El, date_width: f32) -> El {
        // Rune defaults to a 64 pt minimum per time column. In a single
        // date and time row that clips AM/PM below 420 pt. Split the space
        // left beside the date among three equally sized touch targets.
        let mut time = time.gap(2.);
        for column in &mut time.children {
            column.set_min_w(0.);
            column.set_w((self.width - date_width - 4.) / 3.);
        }
        let day = WheelPicker::shared(&d.wheel, d.appointment_days.clone())
            .key("appointment-day")
            .label("Day")
            .description(d.wheel_date.value().full_label())
            .width(date_width)
            .value(Some(d.wheel_date.value()))
            .text_style(rune::TextStyle::new(
                ((date_width - 18.) / 6.62).clamp(11., 22.),
                430.,
            ))
            .visible_count(self.rows)
            .item_height(self.pitch)
            .indicator(self.clear_band())
            .tilt(true)
            .min_opacity(0.24)
            .min_scale(0.82)
            .reduced_motion(self.glass.reduced_motion)
            .haptics(true)
            .on_edit(|s: &mut Studio| &mut s.demo.wheel)
            .on_change(|s: &mut Studio, selected| s.demo.set_date(selected))
            .build(&self.kit);
        self.band(row().w(self.width).center_y().child(day).child(time))
    }

    pub(super) fn column(
        &self,
        key: &str,
        label: &str,
        width: f32,
        items: &[WheelOption<usize>],
        selected: usize,
        state: &WheelPickerState,
        access: impl Fn(&mut Studio) -> &mut WheelPickerState + 'static,
        update: impl Fn(&mut Studio, usize) + 'static,
    ) -> El {
        WheelPicker::new(state, items)
            .key(key)
            .label(label)
            .width(width)
            .value(Some(selected))
            // Months and cities cycle. The bounded year list must stop at
            // 2000 and 2100 so a drag past either end cannot wrap a century.
            .looping(matches!(key, "month" | "city"))
            .visible_count(self.rows)
            .item_height(self.pitch)
            .tilt(true)
            .min_opacity(0.24)
            .min_scale(0.82)
            .indicator(self.clear_band())
            .reduced_motion(self.glass.reduced_motion)
            .haptics(true)
            .on_edit(access)
            .on_change(update)
            .build(&self.kit)
    }
}
