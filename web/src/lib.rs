//! LiquidDroid web bindings. Each instance owns its Rune state and its canvas.
//! A scene switch preserves the GPU device, decoded image and frame observer.
use ld::{
    AdaptiveQuality, ControlMotion, Emphasis, Glass, GlassCompositor, Material, Quality, Track,
    inputs::Field,
    label,
    navigation::{PageState, Tab, TabState},
    overlays::{Bounds, Detent, MenuItem, Presentation, SheetState},
    rune::{
        self, App, AppHandle, AppSpec, Color, Cx, El, Pixels, TextEdit, Tx, col, el, icon, row,
    },
    rune_kit::{
        DatePickerState, DateValue, DateWheelState, Hsv, SortableItem, SortableState, SwipeState,
        TimeValue, TimeWheelState, WheelOption, WheelPickerState,
    },
    symbols as ic,
};
use liquiddroid_glass as ld;
use std::{cell::Cell, rc::Rc, time::Duration};
use wasm_bindgen::prelude::*;

mod binding;
mod home_icons;
mod launcher;
mod lists;
mod overlays;
mod panes;
mod pickers;
mod scenes;

#[derive(Default)]
struct Stats {
    events: binding::Binding,
    panes: panes::Binding,
    optics: Rc<Cell<ld::WebOptics>>,
    draws: Cell<u32>,
    samples: Cell<u32>,
    cpu: Cell<f64>,
    fallback: Cell<bool>,
    // The browser positions an image behind the transparent CPU canvas.
    css_backdrop: Cell<bool>,
    quality: Cell<Quality>,
}

struct Demo {
    mobile: bool,
    backdrop: scenes::BackdropMotion,
    label: String,
    id: String,
    motion: ControlMotion,
    tabs: TabState,
    modal: Presentation,
    sheet: SheetState,
    page: PageState,
    value: f32,
    selected: usize,
    count: i32,
    on: bool,
    picked: bool,
    date: DatePickerState,
    displayed_month: Cell<Option<i32>>,
    extra_dates: Vec<DateValue>,
    wheel_date: DateWheelState,
    appointment_days: Rc<[WheelOption<DateValue>]>,
    time: TimeWheelState,
    duration: Option<Box<pickers::DurationWheels>>,
    wheel: WheelPickerState,
    year: WheelPickerState,
    year_value: usize,
    alpha: f32,
    color: Hsv,
    preview_color: Option<Hsv>,
    picking: Option<Hsv>,
    saved_colors: Vec<(Hsv, f32)>,
    search: TextEdit,
    places: Option<Box<ld::inputs::FloatingSearch>>,
    edit: TextEdit,
    sort: SortableState,
    swipe: SwipeState<usize>,
    starred: [bool; 4],
    rows: Vec<usize>,
    /// Elapsed time only while a running example is visible.
    active: bool,
    started: Option<f64>,
    seconds: f64,
    last: Option<f64>,
    reduced: Cell<bool>,
    control_width: Cell<f32>,
}

impl Demo {
    fn export_duration(&self) -> f64 {
        if self.mobile { 1.9 } else { 3. }
    }

    fn countdown_length(&self) -> u32 {
        let time = self.time.value();
        u32::from(time.hour()) * 3600 + u32::from(time.minute()) * 60
    }

    fn new(id: &str, today: DateValue) -> Self {
        let mut scene = Self {
            mobile: false,
            backdrop: Default::default(),
            id: id.to_owned(),
            label: String::new(),
            motion: Default::default(),
            tabs: Default::default(),
            modal: Default::default(),
            sheet: Default::default(),
            page: Default::default(),
            value: 0.62,
            selected: if id == "color" {
                1
            } else if id == "month-year" {
                today.month() as usize - 1
            } else {
                0
            },
            count: 3,
            on: matches!(id, "switch" | "app" | "material" | "portable"),
            picked: false,
            date: DatePickerState::new(Some(today)),
            displayed_month: Cell::default(),
            extra_dates: Vec::new(),
            wheel_date: DateWheelState::new(today),
            appointment_days: Rc::from([]),
            duration: None,
            time: TimeWheelState::new(if id == "countdown" {
                TimeValue::hm(0, 1).unwrap()
            } else {
                TimeValue::hm(8, 30).unwrap()
            }),
            wheel: WheelPickerState::at(if id == "month-year" {
                today.month() as usize - 1
            } else {
                0
            }),
            year: WheelPickerState::at((today.year() - 2000).clamp(0, 100) as usize),
            year_value: today.year().clamp(2000, 2100) as usize,
            alpha: 1.,
            color: Hsv::from_srgb8([41, 169, 255]),
            preview_color: None,
            picking: None,
            saved_colors: Vec::new(),
            search: TextEdit::new(""),
            places: None,
            edit: TextEdit::new("Evening walk"),
            sort: SortableState::new(),
            swipe: SwipeState::new(),
            starred: [false; 4],
            rows: vec![0, 1, 2],
            active: false,
            started: None,
            seconds: 0.,
            last: None,
            reduced: Cell::new(false),
            control_width: Cell::new(0.),
        };
        if id == "date-time" {
            scene.align_appointment(today);
        }
        scene
    }
}

struct Studio {
    demo: Demo,
    home: Option<launcher::Home>,
    photo: Option<Pixels>,
    today: DateValue,
    dark: bool,
    opaque: bool,
    reduce_motion: bool,
    quality: Option<Quality>,
    optics: ld::WebOptics,
    position: f32,
    stats: Rc<Stats>,
}

impl Default for Studio {
    fn default() -> Self {
        let today = DateValue::new(2026, 1, 1).unwrap();
        Self {
            demo: Demo::new("dock", today),
            home: None,
            photo: None,
            today,
            dark: true,
            opaque: false,
            reduce_motion: false,
            quality: None,
            optics: Default::default(),
            position: 0.5,
            stats: Default::default(),
        }
    }
}

impl Studio {
    fn poll(&mut self, now: f64, tx: &mut Tx) -> bool {
        let d = &mut self.demo;
        let dt = d.last.replace(now).map_or(0., |t| (now - t).clamp(0., 0.1));
        let reduced = d.reduced.get();
        // Keep timers on wall time. Only lens and presentation springs respond
        // to the host's motion preference. A zero response settles immediately.
        let elasticity = self.optics.elasticity;
        let reduced = reduced || elasticity <= 0.;
        let dt = dt * (2. / (1. + f64::from(elasticity)));
        // Bitwise OR ensures all springs advance on the same clock.
        let mut changed = d.motion.tick(dt, reduced)
            | d.tabs.tick(dt, reduced)
            | d.modal.tick(dt, reduced)
            | d.backdrop.tick(dt, reduced)
            | d.sheet.tick(dt, reduced);
        if let Some(search) = &mut d.places {
            changed |= search.tick(dt, reduced);
        }
        if let Some(home) = &mut self.home {
            changed |= home.tick(dt, reduced);
        }
        if d.active {
            let interval = match d.id.as_str() {
                "timer" | "countdown" => 1.,
                "refresh" => 0.75,
                "button" => 0.55,
                "progress" => d.export_duration(),
                _ => 3.,
            };
            // Timers count real wall time, including a suspended tab.
            let start = *d.started.get_or_insert(now - d.seconds);
            let elapsed = (now - start).max(0.);
            let before = d.seconds;
            d.seconds = elapsed;
            if matches!(d.id.as_str(), "timer" | "countdown") {
                changed |= before.floor() != elapsed.floor();
                if d.id == "countdown" && elapsed >= f64::from(d.countdown_length()) {
                    d.active = false;
                    d.seconds = f64::from(d.countdown_length());
                } else {
                    tx.wake_after(Duration::from_secs_f64((1. - elapsed.fract()).max(0.005)));
                }
            } else if elapsed >= interval {
                d.active = false;
                d.seconds = 0.;
                d.picked = true;
                d.started = None;
                if d.id == "refresh" {
                    d.count += 1;
                }
                changed = true;
            } else if d.id == "progress" && !reduced {
                changed = true;
            } else {
                tx.wake_after(Duration::from_secs_f64(interval - elapsed));
            }
        }
        if changed {
            tx.wake_after(Duration::ZERO);
        } else {
            d.last = None;
        }
        changed
    }
    fn view(&self, cx: &mut Cx<Self>) -> El {
        self.stats.events.notify(&self.demo, self.home.as_ref());
        let (w, h) = cx.window_size();
        let mut g = Glass::from_system(cx);
        g.dark = if self.demo.id == "app" {
            self.demo.on
        } else {
            self.dark
        };
        g.reduced_motion |= self.reduce_motion;
        g.reduced_transparency |= self.opaque || self.demo.id == "theme" && self.demo.on;
        let mut optics = self.optics;
        if g.reduced_motion || g.reduced_transparency {
            optics.follow = false;
        }
        self.stats.optics.set(optics);
        g.web = Some(ld::WebOptics {
            software: self.stats.fallback.get(),
            composite_panels: self.stats.css_backdrop.get()
                && self.home.is_none()
                && optics.composite_panels,
            composite_rails: matches!(
                self.demo.id.as_str(),
                "dock" | "segments" | "tab-host" | "scaffold"
            ),
            ..optics
        });
        g.quality = self.quality.unwrap_or(self.stats.quality.get());
        cx.reduced_motion(g.reduced_motion);
        cx.press_on_return();
        self.demo.reduced.set(g.reduced_motion);
        // Reusing the canvas must not move the old editor's hit target into
        // a different scene. Within one scene, keep Rune's normal animation.
        let mut base = el().key(self.demo.id.clone()).size(w, h).clip_rounded(0.);
        if !self.stats.css_backdrop.get() {
            base = base.fill(Color::srgb(0x1d364c));
        }
        if let Some(pixels) = self.photo.as_ref() {
            let shift = self.demo.host_shift();
            let offset = (w * if shift.is_some() { 0.4 } else { 0.15 }).round();
            let slide = if let Some(delta) = shift {
                (self.position + delta).clamp(0., 1.)
            } else if !self.demo.mobile
                && matches!(self.demo.id.as_str(), "wallpaper-layer" | "host")
            {
                (self.position + self.demo.value) / 2.
            } else if self.demo.id == "page-control" {
                (self.position + self.demo.selected as f32 / 3.) / 2.
            } else {
                self.position
            };
            base = base.child(
                el().absolute(-offset * slide, 0.)
                    .size(w + offset, h)
                    .pixels_fit(pixels, rune::SurfaceFit::Fill)
                    .a11y_hidden(),
            );
        }
        if !self.demo.mobile && self.demo.id == "wallpaper" && self.demo.selected > 0 {
            base = base.child(
                el().absolute(0., 0.)
                    .size(w, h)
                    .fill(Color::srgb(0x142151).alpha(self.demo.selected as f32 * 0.34))
                    .a11y_hidden(),
            );
        }
        self.stats.panes.begin(self.demo.host_shift().unwrap_or(0.));
        let tree = match &self.home {
            Some(home) => self.launcher(home, g, cx, base, w, h),
            None => {
                let mut scene = self.scene(g, cx, base, w, h);
                Glass::mobile_typography(&mut scene);
                scene
            }
        };
        if self.stats.css_backdrop.get() {
            self.stats.panes.collect(&tree);
        }
        tree
    }
    fn controls(&self, g: Glass) -> ld::Controls<'_, Self> {
        g.controls(&self.demo.motion, |s: &mut Self| &mut s.demo.motion)
    }
}

#[wasm_bindgen]
pub struct Surface {
    app: AppHandle<Studio>,
    #[cfg(target_arch = "wasm32")]
    island: rune::IslandHandle,
    stats: Rc<Stats>,
}

#[wasm_bindgen]
impl Surface {
    /// Replace the sample, keeping an already configured canvas and context alive.
    pub fn show(&self, id: String) -> Result<(), JsValue> {
        if !scenes::known(&id) {
            return Err(JsValue::from_str("Unknown LiquidDroid component"));
        }
        self.app.update(move |s, tx| {
            tx.instant();
            s.stats.events.reset();
            s.stats.panes.reset();
            s.demo = Demo::new(&id, s.today);
            s.home = (id == "launcher").then(launcher::Home::default);
        });
        Ok(())
    }
    /// Native-scale RGBA pixels, copied once on a wallpaper change.
    pub fn backdrop(&self, w: u32, h: u32, pixels: Vec<u8>) -> Result<(), JsValue> {
        if w == 0
            || h == 0
            || w > 4096
            || h > 4096
            || w * h > 8_000_000
            || pixels.len() != w as usize * h as usize * 4
        {
            return Err(JsValue::from_str("Invalid wallpaper dimensions"));
        }
        self.app
            .update(move |s, _| s.photo = Some(Pixels::from_rgba(w, h, pixels)));
        Ok(())
    }
    pub fn configure(&self, dark: bool, opaque: bool, reduced: bool, quality: u8) {
        self.app.update(move |s, _| {
            s.dark = dark;
            s.opaque = opaque;
            s.reduce_motion = reduced;
            s.quality = match quality {
                1 => Some(Quality::Frosted),
                2 => Some(Quality::Balanced),
                3 => Some(Quality::Full),
                _ => None,
            };
        });
    }
    pub fn lens(&self, strength: f32, frost: f32) {
        if strength.is_finite() && frost.is_finite() {
            self.app.update_if(move |s, _| {
                if s.optics.strength == strength && s.optics.frost == frost {
                    return false;
                }
                s.optics.strength = strength.clamp(0., 1.);
                s.optics.frost = frost.clamp(0., 14.);
                true
            });
        }
    }
    /// All optical preferences arrive together, at most once per animation frame.
    /// No surface device or scene recreation for a slider drag.
    pub fn optics(&self, values: Vec<f32>, follow: bool, auto: Option<f32>) -> Result<(), JsValue> {
        if values.len() != 16
            || !values.iter().all(|v| v.is_finite())
            || auto.is_some_and(|v| !v.is_finite())
        {
            return Err(JsValue::from_str("Invalid glass settings"));
        }
        self.app.update_if(move |s, tx| {
            let next = ld::WebOptics {
                strength: values[0].clamp(0., 2.),
                frost: values[1].clamp(0., 24.),
                tint: [values[2], values[3], values[4], values[5]].map(|v| v.clamp(0., 1.)),
                auto_opacity: auto.map(|v| v.clamp(0., 1.)),
                bevel: values[6].clamp(0., 48.),
                zoom: values[7].clamp(0.75, 1.5),
                dispersion: values[8].clamp(0., 1.),
                shine: values[9].clamp(0., 2.),
                light_angle: values[10].to_radians(),
                shadow: values[11].clamp(0., 1.),
                saturation: values[12].clamp(0., 2.),
                brightness: values[13].clamp(0.5, 1.5),
                elasticity: values[14].clamp(0., 2.),
                merge: values[15].clamp(0., 16.),
                follow,
                ..s.optics
            };
            if next == s.optics {
                return false;
            }
            s.optics = next;
            tx.wake_after(Duration::ZERO);
            true
        });
        Ok(())
    }
    pub fn light(&self, x: f32, y: f32) {
        self.app.update_if(move |s, tx| {
            let next = [x, y];
            if s.optics.pointer == next
                || !s.optics.follow
                || s.opaque
                || s.reduce_motion
                || !x.is_finite()
                || !y.is_finite()
            {
                return false;
            }
            s.optics.pointer = next;
            tx.wake_after(Duration::ZERO);
            true
        });
    }
    pub fn pan(&self, position: f32) {
        if position.is_finite() {
            let next = position.clamp(0., 1.);
            self.app.update_if(move |s, tx| {
                if s.position == next {
                    return false;
                }
                s.position = next;
                // A one-shot wake lets the next browser update join the next
                // Rune frame. No repeating timer once the input stops.
                tx.wake_after(Duration::ZERO);
                true
            });
        }
    }
    pub fn frames(&self) -> u32 {
        self.stats.draws.get()
    }
    pub fn measured(&self) -> u32 {
        self.stats.samples.get()
    }
    pub fn cpu_ms(&self) -> f64 {
        self.stats.cpu.get()
    }
    pub fn cpu_fallback(&self) -> bool {
        self.stats.fallback.get()
    }
    pub fn close(&self) {
        self.stats.panes.close();
        #[cfg(target_arch = "wasm32")]
        self.island.unmount();
        #[cfg(not(target_arch = "wasm32"))]
        self.app.quit();
    }
}

#[wasm_bindgen]
pub fn mount(
    canvas_id: String,
    id: String,
    year: i32,
    month: u8,
    day: u8,
    software: bool,
    typeface: Option<String>,
) -> Result<Surface, JsValue> {
    if !scenes::known(&id) {
        return Err(JsValue::from_str("Unknown LiquidDroid component"));
    }
    let today =
        DateValue::new(year, month, day).ok_or_else(|| JsValue::from_str("Invalid date"))?;
    let stats = Rc::new(Stats::default());
    stats.fallback.set(software);
    stats.css_backdrop.set(software);
    let (init, frame, cpu) = (stats.clone(), stats.clone(), stats.clone());
    let mut budget = AdaptiveQuality::default();
    let spec = AppSpec {
        poll: Some(Studio::poll),
        ..AppSpec::new("LiquidDroid", (720., 440.), Studio::default, Studio::view)
    };
    let launcher = id == "launcher";
    let app = App::new(spec)
        .init(move || Studio {
            demo: Demo::new(&id, today),
            home: (id == "launcher").then(launcher::Home::default),
            today,
            stats: init,
            ..Studio::default()
        })
        .transparent(software)
        .cpu_first(if software {
            rune::CpuFirst::Only
        } else {
            rune::CpuFirst::Auto
        })
        .on_gpu_fallback(move |_| cpu.fallback.set(true))
        .on_frame_encoded(move |f| {
            frame.quality.set(budget.observe(f));
            if matches!(f.outcome(), rune::FrameOutcome::Drawn) {
                frame.draws.set(frame.draws.get().wrapping_add(1));
                frame.panes.notify();
                frame.events.rows_drawn();
                if let (Some(update), Some(encode)) = (f.update_ms(), f.encode_ms()) {
                    frame.samples.set(frame.samples.get().wrapping_add(1));
                    frame.cpu.set(frame.cpu.get() + (update + encode) as f64);
                }
            }
        })
        .compositor(GlassCompositor::default().web(stats.optics.clone()));
    let app = match typeface {
        // An isolated launcher never uses Roboto. A host can still reuse
        // that canvas for the gallery via show(). Let Rune register the
        // family now and request it on the first run of Mobile text.
        Some(url) if launcher => app.font_url_on_demand("Roboto", &url),
        Some(url) => app.font_url(&url),
        None => app,
    };
    // No component owns the document's event loop. Closing the first
    // canvas must leave siblings live and allow another mount on its node.
    #[cfg(target_arch = "wasm32")]
    {
        let (app, island) =
            rune::web::mount_island(canvas_id, app).map_err(|e| JsValue::from_str(&e))?;
        Ok(Surface { app, island, stats })
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        let handle = app.handle();
        app.canvas_id(canvas_id)
            .try_run()
            .map_err(|e| JsValue::from_str(&e))?;
        Ok(Surface { app: handle, stats })
    }
}
