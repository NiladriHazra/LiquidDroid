//! Value bridge. Keep callbacks on the host thread. No timers, event polling or window globals.
use super::*;
use std::cell::RefCell;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(typescript_type = "(value: number | boolean | string) => void")]
    pub type Change;
    #[wasm_bindgen(method, js_name = call)]
    fn report(this: &Change, ctx: &JsValue, value: &JsValue);
}
#[derive(Default)]
pub(super) struct Binding {
    handler: RefCell<Option<Change>>,
    last: RefCell<Option<Value>>,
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
impl Demo {
    fn current(&self) -> Value {
        use Value::*;
        match self.id.as_str() {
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
            "search" => Text(self.search.text.clone()),
            "editor" => Text(self.edit.text.clone()),
            "alert" => Flag(self.picked),
            "sheet" => Flag(self.sheet.target() != Detent::Closed),
            "popover" => Flag(self.modal.is_visible()),
            "timer" | "countdown" => Number(if self.id == "timer" {
                self.seconds.floor()
            } else {
                60. - self.seconds.floor()
            }),
            "calendar" | "date" | "date-time" | "time" => {
                let date = if self.id == "calendar" {
                    self.date.selected()
                } else {
                    Some(self.wheel_date.value())
                };
                let date = date
                    .map(|t| format!("{:04}-{:02}-{:02}", t.year(), t.month(), t.day()))
                    .unwrap_or_default();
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
    }
    pub(super) fn notify(&self, d: &Demo, home: Option<&launcher::Home>) {
        if let Some(handler) = self.handler.borrow().as_ref() {
            let value = match home {
                Some(h) => Value::Text(h.page.title().to_owned()),
                None => d.current(),
            };
            let mut prev = self.last.borrow_mut();
            if prev.as_ref() != Some(&value) {
                handler.report(&JsValue::NULL, &value.js());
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
                "dock" | "tab-host" | "scaffold" => {
                    let next = (n as usize).min(3);
                    if next == d.tabs.selected() {
                        return false;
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
                "stepper" => d.count = (n as i32).clamp(1, 9),
                "slider" | "adaptive-slider" | "volume-slider" | "wallpaper-layer" => {
                    let next = n.clamp(0., 1.) as f32;
                    if next == d.value {
                        return false;
                    }
                    d.value = next;
                    tx.wake_after(Duration::ZERO);
                }
                "page-control" => d.selected = (n as usize).min(3),
                "wheel" => {
                    d.selected = (n as usize).min(5);
                    d.wheel = WheelPickerState::at(d.selected);
                }
                "date-time" => d.selected = (n as usize).min(1),
                "icon" | "material" | "native" | "portable" | "select" | "menu" | "menu-item"
                | "menu-separator" | "wallpaper" => d.selected = (n as usize).min(2),
                _ => d.on = n != 0.,
            }
            true
        });
    }
    /// A benchmark pose is separate from the binding. Round-tripping through
    /// RGB loses the selected hue at zero saturation, even for a cancelled run.
    pub fn preview_color(&self, phase: Option<f32>) {
        self.app.update(move |s, _| {
            if s.demo.id == "color" {
                s.demo.preview_color = phase.map(|t| {
                    let (y, x) = (std::f32::consts::TAU * t).sin_cos();
                    Hsv::new(360. * t, 0.5 + 0.45 * x, 0.55 + 0.4 * y)
                });
            }
        });
    }

    pub fn set_text(&self, value: String) {
        self.app.update(move |s, _| match s.demo.id.as_str() {
            "search" => s.demo.search = TextEdit::new(value),
            "editor" => s.demo.edit = TextEdit::new(value),
            "color" | "color-well" => {
                let rgba = s.demo.id == "color" && value.len() == 9;
                if let Some(bits) = value
                    .strip_prefix('#')
                    .filter(|v| v.len() == 6 || rgba)
                    .and_then(|v| u32::from_str_radix(v, 16).ok())
                {
                    let [r, g, b, a] = if rgba { bits } else { bits << 8 | 255 }.to_be_bytes();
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
