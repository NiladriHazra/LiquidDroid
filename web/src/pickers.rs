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
    fn palette(&self, g: Glass, w: f32, height: f32) -> El {
        let d = &self.demo;
        let active = d.preview_color.unwrap_or(d.color);
        let [r, green, b] = active.to_srgb8();
        let rgb = u32::from_be_bytes([0, r, green, b]);
        let inner = w - 28.;
        let controls = self.controls(g);
        let body_h = (height - 188.).clamp(146., 258.);
        let segments = controls.glass_segments(
            "palette-mode",
            &["Grid", "Spectrum", "Sliders"],
            inner,
            d.selected,
            |s: &mut Studio, i| s.demo.selected = i,
        );
        let body = match d.selected {
            0 => {
                let mut grid = col().size(inner, body_h).clip_rounded(12.);
                // Keep each swatch reachable on small canvases. The first row
                // is neutral, then come shades and progressively lighter tints.
                let columns = ((inner / 24.) as usize).clamp(6, 12);
                let rows = ((body_h / 24.) as usize).clamp(5, 10);
                for y in 0..rows {
                    let mut line = row().w(inner);
                    for x in 0..columns {
                        let t = x as f32 / columns as f32;
                        let level = (y as f32 - 1.) / (rows - 2) as f32;
                        let value = if y == 0 {
                            Hsv::new(0., 0., 1. - x as f32 / (columns - 1) as f32)
                        } else {
                            Hsv::new(
                                192. + t * 360.,
                                1. - (level - 0.52).max(0.) * 1.75,
                                0.34 + level * 1.3,
                            )
                        };
                        let [a, b, c] = value.to_srgb8();
                        let swatch = u32::from_be_bytes([0, a, b, c]);
                        let mut tile = el()
                            .key(format!("swatch-{x}-{y}"))
                            .size(inner / columns as f32, body_h / rows as f32)
                            .role("button")
                            .label(format!("#{swatch:06X}"))
                            .fill(Color::srgb(swatch));
                        if swatch == rgb {
                            tile = tile.radius(5.).border(
                                2.,
                                if value.v > 0.75 && value.s < 0.5 {
                                    Color::BLACK
                                } else {
                                    Color::WHITE
                                },
                            );
                        }
                        line = line.child(
                            g.pressable(tile)
                                .on_press(move |s: &mut Studio, _: &mut Tx| s.demo.color = value),
                        );
                    }
                    grid = grid.child(line);
                }
                grid
            }
            2 => {
                let mut sliders = col().size(inner, body_h).center();
                for (i, name) in ["Red", "Green", "Blue"].into_iter().enumerate() {
                    let n = active.to_srgb8()[i];
                    let mask = 255 << (16 - 8 * i);
                    let control = controls.color_channel(
                        name,
                        name,
                        (inner - 99.).max(48.),
                        n as f32 / 255.,
                        [Color::srgb(rgb & !mask), Color::srgb(rgb | mask)],
                        false,
                        move |s: &mut Studio, level, _| {
                            let mut channels = s.demo.color.to_srgb8();
                            channels[i] = (level * 255.).round() as u8;
                            s.demo.color = Hsv::from_srgb8(channels);
                        },
                    );
                    sliders = sliders.child(
                        row()
                            .center_y()
                            .w(inner)
                            .child(label(name, 13., 530., g.ink()).w(48.))
                            .child(control)
                            .child(el().w(11.))
                            .child(
                                label(n.to_string(), 14., 530., g.ink())
                                    .w(40.)
                                    .a11y_hidden(),
                            ),
                    );
                }
                sliders
            }
            _ => ld::rune_kit::ColorPicker::new(active)
                .size(inner, body_h - 30.)
                .on_change(|s: &mut Studio, hsv, _| s.demo.color = hsv)
                .build(&g.kit())
                .key("spectrum"),
        };
        let opacity = controls.color_channel(
            "alpha",
            "Opacity",
            (inner - 121.).max(48.),
            d.alpha,
            [Color::srgb(rgb).alpha(0.), Color::srgb(rgb)],
            true,
            |s: &mut Studio, level, _| s.demo.alpha = level,
        );
        let sample = el()
            .size(24., 24.)
            .radius(12.)
            .fill(Color::srgb(rgb).alpha(d.alpha))
            .border(1., g.ink().alpha(0.28))
            .a11y_hidden();
        let title = row()
            .w(inner)
            .center_y()
            .gap(8.)
            .child(sample)
            .child(caption(g, "Colors").grow(1.))
            .child(label(format!("#{rgb:06X}"), 14., 520., g.ink()));
        let footer = row()
            .w(inner)
            .center_y()
            .child(label("Opacity", 13., 530., g.ink()).w(60.))
            .child(opacity)
            .child(el().w(11.))
            .child(
                label(format!("{:.0}%", d.alpha * 100.), 14., 520., g.ink())
                    .w(50.)
                    .a11y_hidden(),
            );
        g.material(
            col().w(w).py(12.).gap(8.).items_center(),
            28.,
            Material::RegularLarge,
        )
        .child(title)
        .child(segments)
        .child(body)
        .child(footer)
    }

    pub(super) fn pickers(&self, g: Glass, w: f32, height: f32) -> El {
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
                .build(&g.wheel_kit())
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
                d.preview_color.unwrap_or(d.color),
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
            "color" => self.palette(g, w, height),
            _ => unreachable!("picker route"),
        }
    }
}
