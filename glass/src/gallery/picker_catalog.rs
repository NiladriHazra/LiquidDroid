//! The Rune tab can either edit its own controls or ask an Android host to
//! present a specific picker. The native-only path never needs a platform callback.
use super::*;
use rune::Haptic;
use std::time::{SystemTime, UNIX_EPOCH};

/// Rune's civil date has no time zone. Keep the standalone example aligned to
/// the UTC day and within its wheel bounds. The Android picker uses local time.
pub(super) fn initial_date(now: SystemTime) -> DateValue {
    let epoch = DateValue::new(1970, 1, 1).unwrap();
    let days = now.duration_since(UNIX_EPOCH).unwrap_or_default().as_secs() / 86_400;
    let last = DateValue::new(2100, 12, 31).unwrap();
    let bounded = days.min(epoch.days_until(last) as u64);
    epoch.add_days(bounded as i32).unwrap()
}

// The first string is the stable RG destination. Only the second is displayed.
type Entry = (&'static str, &'static str);
const COLOR: Entry = ("Color", "Colors");
const DATES: [Entry; 5] = [
    ("Date", "Date picker"),
    ("Time", "Time picker"),
    ("DateTime", "Date & Time"),
    ("MonthYear", "Month & Year"),
    ("Calendar", "Calendar"),
];
const DURATIONS: [Entry; 3] = [
    ("Timer", "Timer"),
    ("Countdown", "Countdown"),
    ("Wheels", "Wheels"),
];

pub(super) fn page(g: Glass, w: f32) -> El {
    col()
        .w(w)
        .gap(20.)
        .child(g.group("picker-colors", w, [destination(g, w, COLOR)]))
        .child(section(g, w, "picker-dates", "Date & time", &DATES))
        .child(section(g, w, "picker-durations", "Duration", &DURATIONS))
}

fn section(g: Glass, w: f32, key: &str, title: &str, rows: &[Entry]) -> El {
    col()
        .w(w)
        .gap(6.)
        .child(
            g.content_label(title, 17., 590., g.muted())
                .ml(18.)
                .max_w((w - 36.).max(1.))
                .wrap(),
        )
        .child(g.group(key, w, rows.iter().map(|&entry| destination(g, w, entry))))
}

fn destination(g: Glass, w: f32, (id, title): Entry) -> El {
    let colors = id == COLOR.0;
    let badge = colors && w >= 280. && g.text_scale <= 1.3;
    let available = (w - 60. - if badge { 44. } else { 0. }).max(1.);
    let mut words = col().w(available).gap(3.).child(
        g.content_label(title, 17., 440., g.ink())
            .wrap()
            .a11y_hidden(),
    );
    if colors {
        words = words.child(
            g.content_label(
                "Grid, spectrum, sliders and eyedropper",
                13.,
                430.,
                g.muted(),
            )
            .wrap()
            .a11y_hidden(),
        );
    }
    let arrow = icon(if g.rtl { &ic::BACK } else { &ic::NEXT }, 14.)
        .color(g.muted().alpha(0.64))
        .a11y_hidden();
    let mut item = row()
        .key(format!("picker-{id}"))
        .w(w)
        .min_h(if colors { 68. } else { 52. })
        .px(18.)
        .py(10.)
        .center_y()
        .gap(10.)
        .focusable(true)
        .role("button")
        .label(title)
        .press_fill(g.ink().alpha(0.09))
        .on_press(move |s: &mut Studio, tx: &mut Tx| {
            if s.hosted_pickers && s.tabs.selected() == 3 && bridge::open_picker(id) {
                tx.haptic(Haptic::Selection);
            }
        });
    if g.rtl {
        item = item.child(arrow).child(words);
        if badge {
            item = item.child(color_badge());
        }
        item
    } else {
        if badge {
            item = item.child(color_badge());
        }
        item.child(words).child(arrow)
    }
}

fn color_badge() -> El {
    el().size(34., 34.)
        .radius(17.)
        .linear_gradient(
            std::f32::consts::FRAC_PI_4,
            [
                (0., Color::srgb(0xff375f)),
                (0.48, Color::srgb(0xaf52de)),
                (1., Color::srgb(0x007aff)),
            ],
        )
        .center()
        .a11y_hidden()
        .child(icon(&ic::PICK, 20.).color(Color::WHITE))
}

pub(super) fn color_editor(s: &Studio, g: Glass, b: Bounds, anchor: [f32; 4]) -> El {
    let w = b.sheet_width().min(360.);
    let h = (b.height - 16.).clamp(1., 350.);
    let inner = (w - 32.).max(1.);
    let close = |s: &mut Studio| s.close();
    let picker = g.color_picker(
        "accent-editor",
        "Accent",
        inner,
        s.color,
        |s: &mut Studio, color| {
            s.color = color;
        },
    );
    let preview = row()
        .w(inner)
        .center_y()
        .gap(10.)
        .child(
            el().size(24., 24.)
                .radius(12.)
                .fill(s.color.to_color())
                .border(1., g.ink().alpha(0.16))
                .a11y_hidden(),
        )
        .child(
            g.content_label(s.color.hex(), 16., 510., g.ink())
                .grow(1.)
                .wrap(),
        )
        .child(g.button_sized(
            "dismiss",
            "Done",
            80.,
            Emphasis::Regular,
            crate::ButtonSize::Medium,
            close,
        ));
    let body = col()
        .size(w, h)
        .scroll(ScrollSpec::default())
        .padding(16.)
        .gap(16.)
        .child(picker)
        .child(preview);
    g.popover(b, anchor, [w, h], "Accent", body, close)
}

#[cfg(test)]
mod tests {
    use super::*;
    use rune::{Env, Runtime, TouchPhase};

    fn gallery(hosted: bool) -> Runtime<Studio> {
        let state = Studio {
            hosted_pickers: hosted,
            tabs: TabState::new(3),
            ..Studio::default()
        };
        let mut ui = Runtime::new(state, view, (390., 1024.), Env::new(false, 1.));
        ui.poll = Some(Studio::poll);
        ui.frame(0.);
        ui
    }

    fn press(ui: &mut Runtime<Studio>, key: &str, time: f64, finish: TouchPhase) {
        let (x, y) = ui.find(key).unwrap_or_else(|| panic!("missing {key}"));
        ui.touch(1, TouchPhase::Started, x, y, time);
        ui.frame(1. / 60.);
        ui.touch(1, finish, x, y, time + 0.03);
        ui.frame(1. / 60.);
    }

    #[test]
    fn native_picker_rows_only_emit_committed_destinations() {
        let mut ui = gallery(true);
        assert!(ui.find("color").is_none());
        bridge::take_events();
        press(&mut ui, "picker-Color", 0.1, TouchPhase::Cancelled);
        assert!(bridge::take_events().is_empty());
        for (index, name) in [
            "Color",
            "Date",
            "Time",
            "DateTime",
            "MonthYear",
            "Calendar",
            "Timer",
            "Countdown",
            "Wheels",
        ]
        .iter()
        .enumerate()
        {
            press(
                &mut ui,
                &format!("picker-{name}"),
                0.25 + index as f64 * 0.15,
                TouchPhase::Ended,
            );
            let mut packet = 1_i32.to_be_bytes().to_vec();
            packet.extend_from_slice(&(name.len() as u32).to_be_bytes());
            packet.extend_from_slice(name.as_bytes());
            assert_eq!(bridge::take_events(), packet);
            ui.frame(1. / 60.);
            assert!(bridge::take_events().is_empty());
        }
    }

    #[test]
    fn local_well_opens_the_editor_without_emitting_a_host_action() {
        let mut ui = gallery(false);
        assert!(ui.find("picker-Color").is_none());
        bridge::take_events();
        press(&mut ui, "color", 0.1, TouchPhase::Ended);
        assert_eq!(ui.state.popup, Some(Popup::Popover));
        assert!(ui.find("accent-editor").is_some());
        assert!(bridge::take_events().is_empty());
    }

    #[test]
    fn local_calendar_uses_the_utc_day_within_its_wheel_bounds() {
        let day = |days: u64| initial_date(UNIX_EPOCH + Duration::from_secs(days * 86_400));
        assert_eq!(day(19_782), DateValue::new(2024, 2, 29).unwrap());
        assert_eq!(day(19_783), DateValue::new(2024, 3, 1).unwrap());
        assert_eq!(day(50_000), DateValue::new(2100, 12, 31).unwrap());
    }
}
