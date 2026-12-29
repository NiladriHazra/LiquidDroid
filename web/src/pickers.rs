use super::scenes::{caption, card, stack};
use super::*;
pub(super) const MONTHS: [&str; 12] = [
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
];
const WEATHER: [&str; 6] = ["Still", "Breeze", "Mist", "Light rain", "Storm", "Snow"];

impl Studio {
    pub(super) fn pickers(&self, g: Glass, w: f32) -> El {
        let d = &self.demo;
        let inner = w - 28.;
        // The Rune date wheel uses compact month columns. Full names otherwise
        // truncate even on a wide screen because the picker has fixed stops.
        let date = || {
            ld::rune_kit::DateWheel::new(&d.wheel_date)
                .key("date")
                .label("Date")
                .short_months(true)
                .item_height(40.)
                .visible_count(5)
                .reduced_motion(g.reduced_motion)
                .haptics(true)
                .on_edit(|s: &mut Studio| &mut s.demo.wheel_date)
                .build(&g.kit())
        };
        let time = || {
            g.time_wheel("time", "Time", &d.time, true, |s: &mut Studio| {
                &mut s.demo.time
            })
        };
        let spectrum = || {
            g.color_picker(
                "spectrum",
                "Accent color",
                inner,
                d.color,
                |s: &mut Studio, v| s.demo.color = v,
            )
        };
        let wheel_panel = |body: El| g.panel(col().w(w).py(12.).items_center(), 28.).child(body);
        match d.id.as_str() {
            "calendar" => g.calendar("calendar", "Visit date", w, &d.date, |s: &mut Studio| {
                &mut s.demo.date
            }),
            "date" => wheel_panel(date()),
            "time" => wheel_panel(time()),
            "date-time" => wheel_panel(
                stack(inner)
                    .child(self.controls(g).glass_segments(
                        "edit",
                        &["Date", "Time"],
                        inner,
                        d.selected,
                        |s: &mut Studio, i| s.demo.selected = i,
                    ))
                    .child(if d.selected == 0 { date() } else { time() }),
            ),
            "timer" | "countdown" => {
                let reverse = d.id == "countdown";
                let elapsed = d.seconds.floor() as u32;
                let remaining = if reverse {
                    60u32.saturating_sub(elapsed)
                } else {
                    elapsed
                };
                let run = if d.active {
                    "Pause"
                } else if reverse && remaining == 0 {
                    "Again"
                } else if d.seconds > 0. {
                    "Resume"
                } else {
                    "Start"
                };
                let face = label(
                    format!("{:02}:{:02}", remaining / 60, remaining % 60),
                    48.,
                    520.,
                    g.ink(),
                );
                let buttons = row()
                    .center_y()
                    .gap(8.)
                    .child(g.button(
                        "reset",
                        "Reset",
                        (inner - 8.) / 2.,
                        Emphasis::Regular,
                        |s: &mut Studio| {
                            s.demo.active = false;
                            s.demo.started = None;
                            s.demo.seconds = 0.;
                        },
                    ))
                    .child(g.button(
                        "play",
                        run,
                        (inner - 8.) / 2.,
                        Emphasis::Prominent,
                        |s: &mut Studio| {
                            let d = &mut s.demo;
                            if d.id == "countdown" && d.seconds >= 60. {
                                d.seconds = 0.;
                            }
                            d.started = None;
                            d.active = !d.active;
                        },
                    ));
                card(g, w, stack(inner).child(face).child(buttons))
            }
            "month-year" => {
                let months: Vec<_> = MONTHS
                    .iter()
                    .enumerate()
                    .map(|(i, v)| WheelOption::new(i, *v))
                    .collect();
                let years: Vec<_> = (2000usize..=2100)
                    .map(|y| WheelOption::new(y, y.to_string()))
                    .collect();
                let month = g.picker(
                    "month",
                    "Month",
                    inner * 0.6,
                    &months,
                    d.selected,
                    &d.wheel,
                    |s: &mut Studio| &mut s.demo.wheel,
                    |s: &mut Studio, i| s.demo.selected = i,
                );
                let year = g.picker(
                    "year",
                    "Year",
                    inner * 0.4,
                    &years,
                    d.year_value,
                    &d.year,
                    |s: &mut Studio| &mut s.demo.year,
                    |s: &mut Studio, i| s.demo.year_value = i,
                );
                wheel_panel(row().w(inner).center().child(month).child(year))
            }
            "wheel" => {
                let options: Vec<_> = WEATHER
                    .iter()
                    .enumerate()
                    .map(|(i, v)| WheelOption::new(i, *v))
                    .collect();
                wheel_panel(g.picker(
                    "weather",
                    "Weather",
                    inner,
                    &options,
                    d.selected,
                    &d.wheel,
                    |s: &mut Studio| &mut s.demo.wheel,
                    |s: &mut Studio, i| s.demo.selected = i,
                ))
            }
            "color-well" => {
                let well = g.color_well(
                    "sample",
                    "Change accent color",
                    d.color,
                    |s: &mut Studio| s.demo.on = !s.demo.on,
                );
                let mut b = stack(inner).child(
                    row()
                        .w(inner)
                        .center_y()
                        .child(caption(g, "Accent color").grow(1.))
                        .child(well),
                );
                if d.on {
                    b = b.child(spectrum());
                }
                card(g, w, b)
            }
            "color" => card(g, w, spectrum()),
            _ => unreachable!("picker route"),
        }
    }
}
