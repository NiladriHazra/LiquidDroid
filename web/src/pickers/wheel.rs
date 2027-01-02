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

    /// The Mobile gallery uses unpadded hours, five-minute stops and two
    /// period labels. Keep a single canonical TimeWheelState for all three
    /// so rolling past :55 also advances the hour and, at noon, the period.
    pub(super) fn clock(&self, d: &Demo, width: f32) -> El {
        thread_local! {
            static STOPS: [Rc<[WheelOption<u8>]>; 3] = [
                (1..=12).map(|h| WheelOption::new(h, h.to_string())).collect(),
                (0..60).step_by(5).map(|m| WheelOption::new(m, format!("{m:02}"))).collect(),
                vec![WheelOption::new(0, "AM"), WheelOption::new(1, "PM")].into(),
            ];
        }
        const KEYS: [&str; 3] = ["time-hour", "time-minute", "time-period"];
        let time = d.time.value();
        let current = [time.hour12().0, time.minute(), u8::from(time.is_pm())];
        let fields = [&d.time.hour, &d.time.minute, &d.time.period];
        let mut clock = row()
            .key("time")
            .role("group")
            .label("Time")
            .w(width)
            .gap(2.)
            .center_y();
        let span = (width - 4.) / 3.;
        for (i, name) in ["Hour", "Minute", "Period"].into_iter().enumerate() {
            let options = STOPS.with(|o| o[i].clone());
            let column = WheelPicker::shared(fields[i], options)
                .key(KEYS[i])
                .label(name)
                .width(span)
                .value(Some(current[i]))
                .looping(i != 2)
                .tabular_nums(i != 2)
                .item_height(self.pitch)
                .visible_count(self.rows)
                .indicator(self.clear_band())
                .min_opacity(0.23)
                .min_scale(0.82)
                .tilt(true)
                .haptics(true)
                .reduced_motion(self.glass.reduced_motion)
                .on_edit(move |s: &mut Studio| match i {
                    0 => &mut s.demo.time.hour,
                    1 => &mut s.demo.time.minute,
                    _ => &mut s.demo.time.period,
                })
                .on_change(move |s: &mut Studio, value| {
                    let t = &mut s.demo.time;
                    match i {
                        0 => t.set_hour_12(value),
                        1 => {
                            t.set_minute_with_rollover(value, 5, true, ld::rune_kit::HourCycle::H12)
                        }
                        _ => t.set_pm(value != 0),
                    };
                })
                .build(&self.kit);
            let rtl = self.glass.rtl;
            clock = clock.child(el().w(span).child(column).on_key(
                move |_: &mut Studio, event, tx| {
                    if event.mods != rune::Mods::NONE
                        || !matches!(event.key, rune::Key::Left | rune::Key::Right)
                    {
                        return false;
                    }
                    let forward = (event.key == rune::Key::Right) != rtl;
                    let Some(&key) = KEYS.get(if forward { i + 1 } else { i.wrapping_sub(1) })
                    else {
                        return false;
                    };
                    tx.focus(key, true);
                    true
                },
            ));
        }
        clock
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

    /// The calendar browses a view without committing a day. The standalone
    /// month picker uses the same wheel geometry but owns the bound value.
    pub(super) fn months(&self, d: &Demo) -> El {
        let browsing = d.id == "calendar";
        let first_year = if browsing { 1900 } else { 2000 };
        let months: Vec<_> = MONTHS
            .iter()
            .enumerate()
            .map(|(i, v)| WheelOption::new(i, *v))
            .collect();
        let years: Vec<_> = (first_year..=2100usize)
            .map(|y| WheelOption::new(y, y.to_string()))
            .collect();
        let month = self.column(
            "month",
            "Month",
            self.width * 0.6,
            &months,
            if browsing {
                usize::from(d.date.month() - 1)
            } else {
                d.selected
            },
            &d.wheel,
            |s: &mut Studio| &mut s.demo.wheel,
            move |s: &mut Studio, value| {
                let d = &mut s.demo;
                if browsing {
                    d.date.set_view_month(d.date.year(), value as u8 + 1);
                } else {
                    d.selected = value;
                }
            },
        );
        let year = self.column(
            "year",
            "Year",
            self.width * 0.4,
            &years,
            if browsing {
                d.date.year() as usize
            } else {
                d.year_value
            },
            &d.year,
            |s: &mut Studio| &mut s.demo.year,
            move |s: &mut Studio, value| {
                let d = &mut s.demo;
                if browsing {
                    d.date.set_view_month(value as i32, d.date.month());
                } else {
                    d.year_value = value;
                }
            },
        );
        self.band(row().w(self.width).center().child(month).child(year))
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
            // its endpoints so pulling past the limit never wraps a century.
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
