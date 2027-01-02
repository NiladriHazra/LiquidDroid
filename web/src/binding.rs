//! Value bridge. Keep callbacks on the host thread. No timers, event polling or window globals.
use super::*;
use std::cell::RefCell;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(
        typescript_type = "(value: number | boolean | string, snapshot: boolean, layout: boolean) => void"
    )]
    pub type Change;
    #[wasm_bindgen(method, js_name = call)]
    fn report(this: &Change, ctx: &JsValue, value: &JsValue, snapshot: bool, layout: bool);
}
#[derive(PartialEq, Eq, Copy, Clone)]
struct CalendarLayout {
    year: i32,
    month: u8,
    wheels: bool,
    position: u8,
}

struct RowPosition {
    rect: rune::Live<[f32; 4]>,
    reported_y: f32,
}

#[derive(Default)]
pub(super) struct Binding {
    handler: RefCell<Option<Change>>,
    last: RefCell<Option<Value>>,
    calendar: Cell<Option<CalendarLayout>>,
    tray: Cell<Option<(usize, ld::rune_kit::SwipeSide)>>,
    rows: RefCell<Vec<RowPosition>>,
}
#[derive(PartialEq)]
enum Value {
    Number(f64),
    Flag(bool),
    Text(String),
}
impl Value {
    fn js(&self) -> JsValue {
        match self {
            Self::Number(n) => JsValue::from_f64(*n),
            Self::Flag(f) => JsValue::from_bool(*f),
            Self::Text(s) => JsValue::from_str(s),
        }
    }
}
// Round-trip the same local, timezone-free values exposed by current().
// Reject incomplete edits and invalid dates without disturbing either wheel.
fn date_input(text: &str) -> Option<DateValue> {
    let (year, rest) = text.split_once('-')?;
    let (month, day) = rest.split_once('-')?;
    if (year.len(), month.len(), day.len()) != (4, 2, 2)
        || ![year, month, day]
            .iter()
            .all(|s| s.bytes().all(|b| b.is_ascii_digit()))
    {
        return None;
    }
    let y = year.parse().ok()?;
    if !(1900..=2100).contains(&y) {
        return None;
    }
    DateValue::new(y, month.parse().ok()?, day.parse().ok()?)
}

fn iso_date(date: DateValue) -> String {
    format!("{:04}-{:02}-{:02}", date.year(), date.month(), date.day())
}

fn time_input(text: &str) -> Option<TimeValue> {
    let (hour, minute) = text.split_once(':')?;
    if hour.len() != 2
        || minute.len() != 2
        || !hour
            .bytes()
            .chain(minute.bytes())
            .all(|b| b.is_ascii_digit())
    {
        return None;
    }
    TimeValue::hm(hour.parse().ok()?, minute.parse().ok()?)
}

impl Demo {
    pub(super) fn set_date(&mut self, value: DateValue) {
        if self.id == "date-time" {
            self.align_appointment(value);
        }
        if self.date.selected() != Some(value) {
            self.date.set_selected(Some(value));
        }
        if self.wheel_date.value() != value {
            self.wheel_date.set_value(
                value,
                DateValue::new(1900, 1, 1).unwrap(),
                DateValue::new(2100, 12, 31).unwrap(),
                false,
            );
        }
    }

    fn set_calendar(&mut self, text: &str) {
        use ld::rune_kit::headless::{DatePickerEvent, DateRange, Weekday};
        let previous = self.date.view_month();
        if text.is_empty() {
            self.date.set_selected(None);
            self.date.set_selected_range(None);
            self.extra_dates.clear();
        } else if self.selected == 1 {
            if let Some(mut dates) = text.split(',').map(date_input).collect::<Option<Vec<_>>>() {
                dates.sort_unstable();
                dates.dedup();
                if let Some(last) = dates.last() {
                    self.date.focus_date(*last);
                }
                self.extra_dates = dates;
            }
        } else if self.date.is_range_mode() {
            if let Some((start, end)) = text.split_once('/') {
                if let (Some(a), Some(b)) = (date_input(start), date_input(end)) {
                    self.date.set_selected_range(Some(DateRange::new(a, b)));
                }
            } else if let Some(start) = date_input(text) {
                self.date.set_selected_range(None);
                let _ = self
                    .date
                    .step(DatePickerEvent::Select(start), Weekday::Sunday, None, None);
            }
        } else if let Some(date) = date_input(text) {
            self.set_date(date);
        }
        if self.modal.is_visible() && self.date.view_month() != previous {
            self.align_month_chooser();
        }
    }

    fn set_time(&mut self, value: TimeValue) {
        let step = if self.mobile { 5 } else { 1 };
        let value = TimeValue::hm(value.hour(), value.minute() / step * step).unwrap();
        if self.time.value() != value {
            self.time
                .set_value(value, ld::rune_kit::HourCycle::H12, step, false);
        }
    }

    pub(super) fn query(&self) -> &str {
        self.places
            .as_ref()
            .map_or(&self.search.text, |p| &p.editor.text)
    }

    fn current(&self) -> Value {
        use Value::*;
        match self.id.as_str() {
            "scaffold" if self.mobile => Number(if self.picked {
                self.selected as f64
            } else {
                -1.
            }),
            "dock" | "tab-host" | "scaffold" => Number(self.tabs.selected() as f64),
            "switch" | "app" | "theme" | "pane" | "icon-button" | "badge" | "unavailable"
            | "host" => Flag(self.on),
            "button" | "progress" => Text(
                if self.active {
                    "busy"
                } else if self.picked {
                    "complete"
                } else {
                    "idle"
                }
                .to_owned(),
            ),
            "stepper" | "refresh" => Number(self.count as f64),
            "slider" | "adaptive-slider" | "volume-slider" | "wallpaper-layer" => {
                Number(self.value as f64)
            }
            "color" | "color-well" => {
                let [r, g, b] = self.color.to_srgb8();
                let a = (self.alpha * 255.).round() as u8;
                if a == 255 {
                    Text(format!("#{r:02x}{g:02x}{b:02x}"))
                } else {
                    Text(format!("#{r:02x}{g:02x}{b:02x}{a:02x}"))
                }
            }
            "search" => Text(self.query().to_owned()),
            "editor" => Text(self.edit.text.clone()),
            "alert" => Flag(self.picked),
            "sheet" => Flag(self.sheet.target() != Detent::Closed),
            "popover" => Flag(self.modal.is_visible()),
            "timer" | "countdown" => Number(if let Some(duration) = &self.duration {
                duration.seconds() as f64
            } else if self.id == "timer" {
                self.seconds.floor()
            } else {
                (f64::from(self.countdown_length()) - self.seconds.floor()).max(0.)
            }),
            "calendar" if self.selected == 1 => Text(
                self.extra_dates
                    .iter()
                    .copied()
                    .map(iso_date)
                    .collect::<Vec<_>>()
                    .join(","),
            ),
            "calendar" if self.date.is_range_mode() => {
                Text(if let Some(anchor) = self.date.range_anchor() {
                    iso_date(anchor)
                } else if let Some(range) = self.date.selected_range() {
                    format!("{}/{}", iso_date(range.start), iso_date(range.end))
                } else {
                    String::new()
                })
            }
            "calendar" | "date" | "date-time" | "time" => {
                let date = if self.id == "calendar" || self.id == "date-time" && self.selected == 2
                {
                    self.date.selected()
                } else {
                    Some(self.wheel_date.value())
                };
                let date = date.map(iso_date).unwrap_or_default();
                let t = self.time.value();
                let time = format!("{:02}:{:02}", t.hour(), t.minute());
                Text(match self.id.as_str() {
                    "time" => time,
                    "date-time" => format!("{date}T{time}"),
                    _ => date,
                })
            }
            "month-year" => Text(format!("{}-{:02}", self.year_value, self.selected + 1)),
            "reorder" | "swipe" => Text(
                self.rows
                    .iter()
                    .map(|i| i.to_string())
                    .collect::<Vec<_>>()
                    .join(","),
            ),
            "native" | "material" => Text(format!(
                "{}:{:.3}:{}:{}",
                self.selected, self.value, self.on, self.picked
            )),
            "message" | "list" | "actions" | "menu-item" | "menu-separator" if !self.picked => {
                Number(-1.)
            }
            _ => Number(self.selected as f64),
        }
    }
    pub(super) fn description<'a>(&'a self, fallback: &'a str) -> &'a str {
        if self.label.is_empty() {
            fallback
        } else {
            &self.label
        }
    }
}
impl Binding {
    pub(super) fn reset(&self) {
        self.last.replace(None);
        self.calendar.set(None);
        self.tray.set(None);
        self.rows.borrow_mut().clear();
    }

    pub(super) fn row_rect(&self, id: usize) -> rune::Live<[f32; 4]> {
        let mut rows = self.rows.borrow_mut();
        if id >= rows.len() {
            rows.resize_with(id + 1, || RowPosition {
                rect: rune::Live::new([0.; 4]),
                reported_y: 0.,
            });
        }
        rows[id].rect.clone()
    }

    // Rune can animate a reflow without rebuilding the view. Follow real
    // paints, even if the list value has already reached its final state.
    // Bound the mirror's lag to a few points without waking idle canvases.
    pub(super) fn rows_drawn(&self) {
        let mut moved = false;
        for row in self.rows.borrow_mut().iter_mut() {
            let [_, y, _, h] = row.rect.get();
            if h > 0. && (row.reported_y - y).abs() >= 3. {
                row.reported_y = y;
                moved = true;
            }
        }
        if moved
            && let (Some(handler), Some(value)) =
                (self.handler.borrow().as_ref(), self.last.borrow().as_ref())
        {
            handler.report(&JsValue::NULL, &value.js(), false, true);
        }
    }

    pub(super) fn notify(&self, d: &Demo, home: Option<&launcher::Home>) {
        if let Some(handler) = self.handler.borrow().as_ref() {
            let value = match home {
                Some(h) => Value::Text(h.page.title().to_owned()),
                None => d.current(),
            };
            // Paging or changing between the grid and wheels replaces the
            // accessible controls without committing a new selection.
            let calendar = (d.id == "calendar").then(|| CalendarLayout {
                year: d.date.year(),
                month: d.date.month(),
                wheels: d.modal.is_visible(),
                // The centered panel travels up to 39 px. Refresh in steps
                // so a tap during the spring hits the right 32 px wheel row
                // without publishing all 42 cells on every animation frame.
                position: (d.modal.progress() * 5.).round() as u8,
            });
            // Revealing an action changes hit targets but not the list
            // value. Refresh once on open or close, never on each drag.
            let tray = d.swipe.open_row().map(|(&id, side)| (id, side));
            let changed_calendar = self.calendar.replace(calendar) != calendar;
            let changed_tray = self.tray.replace(tray) != tray;
            let mut prev = self.last.borrow_mut();
            let changed = prev.as_ref() != Some(&value);
            let layout = changed_calendar
                || changed_tray
                || changed && matches!(d.id.as_str(), "swipe" | "reorder");
            if layout || changed {
                handler.report(&JsValue::NULL, &value.js(), prev.is_none(), layout);
                *prev = Some(value);
            }
        }
    }
}
#[wasm_bindgen]
impl Surface {
    /// The host supplies local time on minute boundaries. A suspended or
    /// hidden preview needs no repeating timer in the renderer.
    pub fn clock(&self, year: i32, month: u8, day: u8, hour: u8, minute: u8) {
        let Some(today) = DateValue::new(year, month, day) else {
            return;
        };
        if hour > 23 || minute > 59 {
            return;
        }
        self.app.update_if(move |s, _| {
            let Some(home) = &mut s.home else {
                return false;
            };
            if s.today == today && home.hour == hour && home.minute == minute {
                return false;
            }
            s.today = today;
            home.hour = hour;
            home.minute = minute;
            true
        });
    }
    pub fn observe(&self, handler: Change) {
        self.stats.events.handler.replace(Some(handler));
        self.stats.events.reset();
        self.app.update(|_, _| {});
    }
    pub fn duration_wheels(&self, visible: bool) {
        self.app.update_if(move |s, _| {
            let d = &mut s.demo;
            if !matches!(d.id.as_str(), "timer" | "countdown") || d.duration.is_some() == visible {
                return false;
            }
            d.active = false;
            d.started = None;
            d.seconds = 0.;
            d.duration = visible.then(|| pickers::DurationWheels::new(d.id == "countdown"));
            s.stats.events.reset();
            true
        });
    }
    /// Swap the example as one transaction. No in-flight tab, sheet or drag
    /// from the previous layout should change the new example.
    pub fn mobile_gallery(&self, enabled: bool) {
        self.app.update_if(move |s, tx| {
            if s.demo.mobile == enabled || s.home.is_some() {
                return false;
            }
            tx.instant();
            s.stats.events.reset();
            s.stats.panes.reset();
            let mut next = Demo::new(&s.demo.id, s.today);
            next.label = std::mem::take(&mut s.demo.label);
            if enabled {
                next.use_mobile_example();
            }
            s.demo = next;
            true
        });
    }

    pub fn set_number(&self, n: f64) {
        if !n.is_finite() {
            return;
        }
        self.app.update_if(move |s, tx| {
            if let Some(home) = &s.home {
                use launcher::Page;
                let next = match n {
                    0. => Page::Home,
                    1. => Page::Controls,
                    2. => Page::Search,
                    _ => return false,
                };
                if next == home.page {
                    return false;
                }
                s.visit(next, tx);
                return true;
            }
            let d = &mut s.demo;
            let animate = d.control_width.get() > 0. && !d.reduced.get();
            match d.id.as_str() {
                "wallpaper" | "wallpaper-layer" | "portable" | "host" if d.mobile => {
                    let value = if d.id == "wallpaper-layer" {
                        n.clamp(0., 1.) as f32
                    } else {
                        f32::from(n != 0.)
                    };
                    d.on = value >= 0.5;
                    d.value = value;
                    d.selected = usize::from(d.on);
                    d.backdrop.move_to(value);
                }
                "scaffold" if d.mobile => {
                    d.selected = (n as usize).min(17);
                    d.picked = n >= 0.;
                }
                "icon" if d.mobile => d.selected = usize::from(n != 0.),
                "alert" => {
                    let deleted = n != 0.;
                    if d.picked == deleted {
                        return false;
                    }
                    d.picked = deleted;
                    d.modal.set(false);
                }
                "popover" => {
                    let visible = n != 0.;
                    if d.modal.is_visible() == visible {
                        return false;
                    }
                    d.modal.set(visible);
                    tx.wake_after(Duration::ZERO);
                }
                "sheet" => {
                    let visible = n != 0.;
                    if (d.sheet.target() != Detent::Closed) == visible {
                        return false;
                    }
                    if visible {
                        d.sheet.show(Detent::Medium);
                    } else {
                        d.sheet.dismiss();
                    }
                    tx.wake_after(Duration::ZERO);
                }
                "menu-item" | "menu-separator" | "actions" => {
                    let last = if d.id == "menu-separator" || d.mobile {
                        1
                    } else {
                        2
                    };
                    let next = (n as usize).min(last);
                    if d.selected == next && d.picked == (n >= 0.) {
                        return false;
                    }
                    d.selected = next;
                    d.picked = n >= 0.;
                }
                "dock" | "tab-host" | "scaffold" => {
                    let last = if d.mobile && d.id == "tab-host" { 1 } else { 3 };
                    let next = (n as usize).min(last);
                    if next == d.tabs.selected() {
                        return false;
                    }
                    if animate && d.mobile && d.id == "tab-host" {
                        d.motion.segment_value(
                            "library",
                            d.control_width.get(),
                            2,
                            d.tabs.selected(),
                            next,
                        );
                    }
                    d.tabs.select(next);
                }
                "switch" => {
                    let next = n != 0.;
                    if next == d.on {
                        return false;
                    }
                    if animate {
                        d.motion.switch_value("surround", d.on, next);
                    }
                    d.on = next;
                }
                "segments" => {
                    let next = (n as usize).min(2);
                    if next == d.selected {
                        return false;
                    }
                    if animate {
                        d.motion
                            .segment_value("mode", d.control_width.get(), 3, d.selected, next);
                    }
                    d.selected = next;
                }
                "stepper" => d.count = (n as i32).clamp(1, if d.mobile { 12 } else { 9 }),
                "slider" | "adaptive-slider" | "volume-slider" | "wallpaper-layer" => {
                    let mut next = n.clamp(0., 1.) as f32;
                    let discrete = d.mobile && d.id == "adaptive-slider";
                    if discrete {
                        next = (next * 2.).round() * 0.5;
                    }
                    if next == d.value {
                        return false;
                    }
                    if animate && discrete {
                        let travel = (d.control_width.get() - 48.).max(112.) - 6.;
                        d.motion.segment_value(
                            "level",
                            travel,
                            3,
                            (d.value * 2.) as usize,
                            (next * 2.) as usize,
                        );
                    }
                    d.value = next;
                    tx.wake_after(Duration::ZERO);
                }
                "page-control" => d.selected = (n as usize).min(3),
                "wheel" => {
                    d.selected = (n as usize).min(pickers::CITIES.len() - 1);
                    d.wheel = WheelPickerState::at(d.selected);
                }
                "timer" | "countdown" if d.duration.is_some() => {
                    d.duration.as_mut().unwrap().set(n as usize);
                }
                "countdown" => {
                    // The duration wheel selects whole minutes. The readout
                    // and value callback keep their original seconds unit.
                    let minutes = (n / 60.).round().clamp(1., 1439.) as u32;
                    d.time.set_value(
                        TimeValue::hm((minutes / 60) as u8, (minutes % 60) as u8).unwrap(),
                        ld::rune_kit::HourCycle::H24,
                        1,
                        false,
                    );
                    d.active = false;
                    d.started = None;
                    d.seconds = 0.;
                }
                "color" => {
                    let sheet = n != 0.;
                    if d.on == sheet {
                        return false;
                    }
                    d.on = sheet;
                    d.modal.set(sheet);
                    d.modal.tick(0., true);
                }
                "calendar" => {
                    use ld::rune_kit::headless::DateSelectionMode;
                    let next = (n as usize).min(2);
                    if next == d.selected {
                        return false;
                    }
                    d.selected = next;
                    d.date.set_selection_mode(if next == 2 {
                        DateSelectionMode::Range
                    } else {
                        DateSelectionMode::Single
                    });
                    d.set_calendar("");
                }
                "date-time" => {
                    let next = (n as usize).min(2);
                    if next == d.selected {
                        return false;
                    }
                    if next == 2 {
                        d.set_date(d.wheel_date.value());
                    } else if d.selected == 2
                        && let Some(day) = d.date.selected()
                    {
                        d.set_date(day);
                    }
                    d.selected = next;
                }
                "icon" | "material" | "native" | "portable" | "select" | "menu" | "wallpaper" => {
                    d.selected = (n as usize).min(2)
                }
                _ => d.on = n != 0.,
            }
            true
        });
    }
    /// A benchmark pose is separate from the binding. Round-tripping through
    /// RGB loses the selected hue at zero saturation, even for a cancelled run.
    pub fn preview_color(&self, phase: Option<f32>) {
        self.app.update_if(move |s, tx| {
            if s.demo.id == "color" {
                // Arm one follow-up frame so the next value does not wait
                // behind another host wake. Stop when the sweep ends.
                if phase.is_some() {
                    tx.wake_after(Duration::ZERO);
                }
                s.demo.preview_color = phase.map(|t| {
                    let (y, x) = (std::f32::consts::TAU * t).sin_cos();
                    Hsv::new(360. * t, 0.5 + 0.45 * x, 0.55 + 0.4 * y)
                });
                return true;
            }
            false
        });
    }

    pub fn set_text(&self, value: String) {
        self.app.update(move |s, tx| match s.demo.id.as_str() {
            "calendar" => s.demo.set_calendar(&value),
            "month-year" => {
                if let Some(date) = date_input(&format!("{value}-01"))
                    && date.year() >= 2000
                {
                    let d = &mut s.demo;
                    let month = usize::from(date.month() - 1);
                    let year = date.year() as usize;
                    if d.selected != month {
                        d.selected = month;
                        d.wheel = WheelPickerState::at(month);
                    }
                    if d.year_value != year {
                        d.year_value = year;
                        d.year = WheelPickerState::at(year - 2000);
                    }
                }
            }
            "date" => {
                if let Some(date) = date_input(&value) {
                    s.demo.set_date(date);
                }
            }
            "time" => {
                if let Some(time) = time_input(&value) {
                    s.demo.set_time(time);
                }
            }
            "date-time" => {
                if let Some((date, time)) = value.split_once('T')
                    && let (Some(date), Some(time)) = (date_input(date), time_input(time))
                {
                    s.demo.set_date(date);
                    s.demo.set_time(time);
                }
            }
            "search" => {
                if let Some(places) = &mut s.demo.places {
                    if !value.is_empty() && !places.is_open() {
                        places.open();
                    }
                    places.editor.replace_text(&value);
                } else {
                    s.demo.search = TextEdit::new(value);
                }
            }
            "editor" => s.demo.edit = TextEdit::new(value),
            "color" | "color-well" => {
                let rgba = s.demo.id == "color" && value.len() == 9;
                if let Some(bits) = value
                    .strip_prefix('#')
                    .filter(|v| v.len() == 6 || rgba)
                    .and_then(|v| u32::from_str_radix(v, 16).ok())
                {
                    let [r, g, b, a] = if rgba { bits } else { bits << 8 | 255 }.to_be_bytes();
                    tx.wake_after(Duration::ZERO);
                    s.demo.alpha = a as f32 / 255.;
                    s.demo.color = Hsv::from_srgb8([r, g, b]);
                }
            }
            _ => {}
        });
    }
    pub fn set_label(&self, label: String) {
        self.app.update(move |s, _| s.demo.label = label);
    }
}
