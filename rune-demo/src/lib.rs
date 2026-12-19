//! A complete Rune scene using in-window backdrop blur over synthetic data.
//! The Android entry point owns its surface. This is not a Compose modifier.
use rune::{AppSpec, Color, Cx, El, ScrollSpec, TextStyle, col, el, row, text, tok::motion};

const WEEK: [&str; 7] = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const METRICS: [&str; 3] = ["Sleep", "Steps", "Resting HR"];
const SAMPLES: [[u32; 7]; 3] = [
    [398, 430, 370, 476, 438, 514, 482],
    [6270, 9610, 4120, 10260, 7810, 12470, 9420],
    [57, 54, 61, 56, 58, 52, 55],
];

struct Panel {
    metric: usize,
    day: usize,
    dark: bool,
}

fn format_value(metric: usize, value: u32) -> String {
    match metric {
        0 => format!("{}h {:02}m", value / 60, value % 60),
        1 if value >= 1000 => format!("{},{:03}", value / 1000, value % 1000),
        1 => value.to_string(),
        _ => format!("{value} bpm"),
    }
}

fn copy(label: impl Into<String>, size: f32, weight: f32, color: Color) -> El {
    text(label.into())
        .font(TextStyle::new(size, weight))
        .color(color)
}

fn scene(panel: &Panel, cx: &mut Cx<Panel>) -> El {
    cx.press_on_return();
    cx.reduced_motion(cx.system_reduced_motion());
    let [top, right, bottom, left] = cx.safe_area();
    let (width, height) = cx.window_size();
    let w = (width - left - right - 32.0).clamp(248.0, 520.0);
    let x = left + (width - left - right - w) * 0.5;
    let dark = panel.dark;
    let tone = |light, night| Color::srgb(if dark { night } else { light });
    let ink = tone(0x152237, 0xf5f9ff);
    let quiet = tone(0x465a74, 0xbdc9dd);
    let paper = tone(0xf3f6fb, 0x0b1120);
    let rim = Color::WHITE.alpha(if dark { 0.16 } else { 0.78 });
    let glass = tone(0xffffff, 0x18253d).alpha(if dark { 0.71 } else { 0.65 });
    let accent = [
        tone(0x6645d4, 0xbba1ff),
        tone(0x077d72, 0x59dfce),
        tone(0xc12e60, 0xff8da9),
    ][panel.metric];
    let light = [0xa08bff, 0x43ceb3, 0xff8299][panel.metric];
    let tint = Color::srgb(light);
    let values = SAMPLES[panel.metric];
    let average = (values.iter().sum::<u32>() + 3) / 7;
    let peak = *values.iter().max().unwrap();
    let current = values[panel.day];
    let value = format_value(panel.metric, current);
    let caption = format!("{} · {} Dec", WEEK[panel.day], 7 + panel.day);
    let metric = METRICS[panel.metric];
    let layer = |width: f32, height: f32, radius: f32| {
        col()
            .size(width, height)
            .radius(radius)
            .continuous_corners()
            .backdrop_blur(16.0)
            .fill(glass)
            .border(1.0, rim)
            .shadow(
                8.0,
                24.0,
                Color::srgb(0x091b45).alpha(if dark { 0.24 } else { 0.09 }),
            )
    };

    let mut tabs = row()
        .key("metrics")
        .size(w, 54.0)
        .padding(3.0)
        .radius(27.0)
        .backdrop_blur(12.0)
        .fill(glass)
        .border(1.0, rim);
    for (index, name) in METRICS.iter().enumerate() {
        let active = panel.metric == index;
        tabs = tabs.child(
            el().key(format!("metric-{index}"))
                .size((w - 8.0) / 3.0, 46.0)
                .radius(23.0)
                .center()
                .role("tab")
                .label(*name)
                .checked(active)
                .focusable(true)
                .on_press(move |s: &mut Panel| s.metric = index)
                .motion(motion::SNAPPY)
                .fill(ink.alpha(if active { 1.0 } else { 0.0 }))
                .child(
                    copy(
                        *name,
                        if w < 330.0 { 13.0 } else { 14.0 },
                        600.0,
                        if active { paper } else { ink },
                    )
                    .a11y_hidden(),
                ),
        );
    }

    let graph_width = w - 26.0;
    let slot = graph_width / 7.0;
    let plot_height = 178.0;
    let max_scale = (peak as f32 * 1.12).ceil();
    let mut plot = row().key("week").size(graph_width, plot_height + 38.0);
    let mean_y = plot_height * (1.0 - average as f32 / max_scale);
    plot = plot.child(
        el().absolute(0.0, mean_y)
            .size(graph_width, 1.0)
            .fill(ink.alpha(0.20)),
    );
    for (i, sample) in values.iter().copied().enumerate() {
        let active = i == panel.day;
        let h = plot_height * sample as f32 / max_scale;
        let bar_w = (slot * 0.54).min(29.0);
        let bar = el()
            .key(format!("bar-{i}"))
            .absolute((slot - bar_w) / 2.0, plot_height - h)
            .size(bar_w, h)
            .radius(bar_w / 2.0)
            .motion(motion::SNAPPY)
            .gradient(
                tint.alpha(if active { 1.0 } else { 0.42 }),
                accent.alpha(if active { 1.0 } else { 0.20 }),
            )
            .border(1.0, rim.alpha(if active { 0.75 } else { 0.25 }));
        let mark = if active {
            bar.child(
                el().absolute(bar_w / 2.0 - 4.0, 7.0)
                    .size(8.0, 8.0)
                    .radius(4.0)
                    .fill(Color::WHITE),
            )
        } else {
            bar
        };
        let spoken = format!(
            "{} {} December, {metric}, {}",
            WEEK[i],
            7 + i,
            format_value(panel.metric, sample)
        );
        plot = plot.child(
            col()
                .key(format!("day-{i}"))
                .size(slot, plot_height + 38.0)
                .focusable(true)
                .role("radio")
                .label(spoken)
                .checked(active)
                .on_press(move |s: &mut Panel| s.day = i)
                .child(mark)
                .child(
                    el().absolute(0.0, plot_height + 6.0)
                        .size(slot, 32.0)
                        .center()
                        .child(
                            copy(
                                WEEK[i],
                                13.0,
                                if active { 730.0 } else { 490.0 },
                                if active { ink } else { quiet },
                            )
                            .a11y_hidden(),
                        ),
                ),
        );
    }

    let score = layer(w, 398.0, 32.0)
        .key("score")
        .child(
            col()
                .absolute(22.0, 22.0)
                .gap(3.0)
                .child(copy(caption, 15.0, 570.0, quiet))
                .child(copy(value, 46.0, 680.0, ink).key("reading")),
        )
        .child(el().absolute(12.0, 110.0).child(plot))
        .child(
            el().absolute(22.0, 335.0)
                .size(w - 44.0, 1.0)
                .fill(ink.alpha(0.12)),
        )
        .child(
            row()
                .absolute(22.0, 346.0)
                .size(w - 44.0, 34.0)
                .center_y()
                .child(copy("Daily average", 15.0, 510.0, quiet))
                .child(el().grow(1.0))
                .child(copy(format_value(panel.metric, average), 18.0, 670.0, ink)),
        );

    let theme_button = el()
        .key("theme")
        .size(80.0, 48.0)
        .radius(24.0)
        .center()
        .backdrop_blur(10.0)
        .fill(glass)
        .border(1.0, rim)
        .role("switch")
        .label("Dark mode")
        .checked(dark)
        .focusable(true)
        .on_press(|s: &mut Panel| s.dark = !s.dark)
        .child(copy(if dark { "Light" } else { "Dark" }, 14.0, 610.0, ink).a11y_hidden());
    let content = col()
        .w_full()
        .pl(x)
        .pt(top + 26.0)
        .pb(bottom + 24.0)
        .gap(18.0)
        .child(
            row()
                .size(w, 68.0)
                .center_y()
                .child(
                    col()
                        .gap(3.0)
                        .child(copy(
                            "Weekly view",
                            if w < 330.0 { 26.0 } else { 32.0 },
                            680.0,
                            ink,
                        ))
                        .child(copy("7–13 December", 15.0, 490.0, quiet)),
                )
                .child(el().grow(1.0))
                .child(theme_button),
        )
        .child(tabs)
        .child(score)
        .child(
            el().size(w, 32.0)
                .center()
                .child(copy("Sample data", 14.0, 510.0, quiet)),
        );
    let wash = |origin: [f32; 2], color: Color| {
        el().absolute(0.0, 0.0).size(width, height).radial_gradient(
            origin,
            275.0,
            [
                (0.0, color.alpha(if dark { 0.34 } else { 0.46 })),
                (1.0, color.alpha(0.0)),
            ],
        )
    };
    el().w_full()
        .h_full()
        .fill(paper)
        .child(wash([0.9, 0.19], tint))
        .child(wash([0.07, 0.48], Color::srgb(0x64c5f4)))
        .child(
            col()
                .key("scroll")
                .w_full()
                .h_full()
                .scroll(ScrollSpec::default())
                .child(content),
        )
}

pub fn launch() {
    rune::run(AppSpec {
        scenes: &[
            ("dark", |p: &mut Panel| p.dark = true),
            ("steps", |p: &mut Panel| {
                p.metric = 1;
                p.day = 5;
            }),
            ("heart", |p: &mut Panel| {
                p.metric = 2;
                p.day = 2;
                p.dark = true;
            }),
        ],
        ..AppSpec::new(
            "RuneDroid Liquid Glass",
            (390.0, 760.0),
            || Panel {
                metric: 0,
                day: 6,
                dark: false,
            },
            scene,
        )
    });
}

#[cfg(target_os = "android")]
rune::android_main!(launch);

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn metric_day_and_appearance_are_independent() {
        let mut ui = rune::Runtime::new(
            Panel {
                metric: 0,
                day: 6,
                dark: false,
            },
            scene,
            (390.0, 760.0),
            rune::Env {
                system_dark: false,
                scale: 1.0,
            },
        );
        ui.frame(0.0);
        for (key, metric, day, dark) in [
            ("metric-1", 1, 6, false),
            ("day-5", 1, 5, false),
            ("theme", 1, 5, true),
            ("metric-2", 2, 5, true),
        ] {
            let (x, y) = ui.find(key).unwrap_or_else(|| panic!("Missing {key}"));
            ui.pointer_down(x, y);
            ui.pointer_up(x, y);
            ui.frame(0.016);
            assert_eq!(
                (ui.state.metric, ui.state.day, ui.state.dark),
                (metric, day, dark)
            );
        }
    }

    #[test]
    fn sample_values_keep_their_units() {
        assert_eq!(format_value(0, SAMPLES[0][6]), "8h 02m");
        assert_eq!(format_value(1, SAMPLES[1][5]), "12,470");
        assert_eq!(format_value(2, SAMPLES[2][2]), "61 bpm");
    }
}
