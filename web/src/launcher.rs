//! A live Liquid Home sample. The launcher opens the same controls that
//! power the component catalog. All app and system actions stay inside Rune.
use super::home_icons as art;
use super::*;
use ld::dynamics::Spring;
use ld::rune_kit::headless::Slider;
use rune::{Drag, Icon, Phase};
use std::f32::consts::TAU;

// Stable bit positions for the 20 sample apps in the browser picker.
// The last two colors are the original Android background and foreground.
struct Shortcut(&'static str, &'static str, &'static Icon, u32, u32);
const ITEMS: &[Shortcut] = &[
    Shortcut("Calendar", "calendar", &art::CALENDAR, 0xffffff, 0x1865da),
    Shortcut("Clock", "time", &art::CLOCK, 0xdce8ff, 0x18315d),
    Shortcut("Contacts", "swipe", &art::CONTACTS, 0x2d72de, 0xffffff),
    Shortcut("Files", "reorder", &art::FILES, 0xfefaf4, 0x3480ed),
    Shortcut("Notes", "editor", &art::NOTES, 0xffdb6a, 0x563d06),
    Shortcut("Colors", "color", &art::PAINT, 0xefe3ff, 0x7954c3),
    Shortcut("Weather", "wheel", &art::WEATHER, 0x3277da, 0xffffff),
    Shortcut("Places", "page-control", &art::MAP, 0xdef6ed, 0x00865d),
    Shortcut("Photos", "wallpaper", &art::PHOTO, 0xfff3eb, 0xc74838),
    Shortcut("Timer", "timer", &art::TIMER, 0x343548, 0xffd167),
    Shortcut("Favorites", "icon-button", &art::HEART, 0xffe4ed, 0xd1365d),
    Shortcut("Library", "list", &art::BOOK, 0xffe1ca, 0xa84511),
    Shortcut("Sound", "material", &art::WAVE, 0x5346a3, 0xfdf4ff),
    Shortcut("Glass", "pane", &ic::GLASS, 0xdbf3ff, 0x06628d),
    Shortcut("Controls", "controls", &ic::STUDIO, 0x3a5475, 0xe7f2ff),
    Shortcut("Reminders", "date-time", &art::CHECK, 0xdaf4d6, 0x277146),
    Shortcut("Search", "search", &ic::SEARCH, 0xffffff, 0x1756b8),
    Shortcut("Music", "tab-host", &art::MUSIC, 0xf65d6a, 0xffffff),
    Shortcut("Messages", "message", &art::MESSAGE, 0x006dba, 0xffffff),
    Shortcut("Settings", "native", &art::GEAR, 0xdbe5f4, 0x324866),
];

#[derive(Clone, Copy, PartialEq)]
pub(super) enum Page {
    Home,
    Controls,
    Search,
    App(usize),
}
impl Page {
    pub(super) fn title(self) -> &'static str {
        match self {
            Self::Home => "Home",
            Self::Controls => "Control Center",
            Self::Search => "App Search",
            Self::App(i) => ITEMS[i].0,
        }
    }
    fn item(i: usize) -> Self {
        match ITEMS[i].1 {
            "controls" => Self::Controls,
            "search" => Self::Search,
            _ => Self::App(i),
        }
    }
}

pub(super) struct Home {
    pub(super) page: Page,
    // Keep a closing sheet mounted until its motion has finished.
    overlay: Page,
    entrance: Spring,
    pull: Option<Pull>,
    brightness: f32,
    volume: f32,
    switches: [bool; 6],
    was_online: bool,
    full: bool,
    selected_apps: u32,
    pub(super) hour: u8,
    pub(super) minute: u8,
}

impl Default for Home {
    fn default() -> Self {
        Self {
            page: Page::Home,
            overlay: Page::Controls,
            entrance: Spring::at(0.),
            pull: None,
            brightness: 0.76,
            volume: 0.33,
            switches: [true, true, false, false, false, true],
            was_online: true,
            full: true,
            selected_apps: 0,
            hour: 9,
            minute: 41,
        }
    }
}

#[derive(Clone, Copy)]
struct Pull {
    start: f32,
    direction: f32,
}

const TRAVEL: f32 = 340.;
impl Home {
    pub(super) fn tick(&mut self, seconds: f64, reduce: bool) -> bool {
        if !self.entrance.active() {
            return false;
        }
        if reduce {
            self.entrance.finish()
        } else {
            self.entrance.step(seconds, 0.36);
        }
        true
    }
}

impl Studio {
    pub(super) fn visit(&mut self, page: Page, tx: &mut Tx) {
        let Some(home) = self.home.as_mut() else {
            return;
        };
        if home.page == page {
            return;
        }
        let quiet = self.demo.reduced.get();
        let id = match page {
            Page::App(i) => ITEMS[i].1,
            _ => "launcher",
        };
        let previous = home.page;
        home.page = page;
        home.pull = None;
        match page {
            Page::App(_) => home.entrance = Spring::at(0.),
            Page::Home => home.entrance.retarget(0.),
            _ => {
                if page != home.overlay {
                    home.overlay = page;
                    home.entrance = Spring::at(0.);
                }
                home.entrance.retarget(1.);
            }
        }
        if quiet {
            home.entrance.finish();
        }
        self.demo = Demo::new(id, self.today);
        if id == "time" {
            self.demo.time = TimeWheelState::new(TimeValue::hm(home.hour, home.minute).unwrap());
        }
        self.demo.reduced.set(quiet);
        match page {
            Page::Search => tx.focus("app-query", false),
            Page::Home => match previous {
                Page::App(i) => tx.focus(format!("home-app-{i}"), false),
                Page::Controls => tx.focus("home-status", false),
                _ => tx.focus("home-search", false),
            },
            _ => tx.blur(),
        }
        tx.wake_after(Duration::ZERO);
    }

    fn swipe(&mut self, d: &mut Drag, tx: &mut Tx) {
        let Some(home) = self.home.as_mut() else {
            return;
        };
        let page = home.page;
        if d.phase == Phase::Down {
            home.pull = None;
            return;
        }
        if matches!(page, Page::App(_)) {
            if d.phase == Phase::Up && !d.cancelled() && d.dy < -42. && d.start_y > d.h * 0.9 {
                self.visit(Page::Home, tx);
            }
            return;
        }
        if home.pull.is_none() {
            if d.cancelled() || d.dy.abs() < 8. || d.dx.abs() > d.dy.abs() {
                return;
            }
            let (overlay, direction) = match page {
                Page::Home if d.dy > 0. && d.start_x > d.w * 0.62 && d.start_y < TRAVEL * 0.77 => {
                    (Page::Controls, 1.)
                }
                Page::Home => (Page::Search, d.dy.signum()),
                Page::Controls if d.start_y < d.h * 0.20 || d.start_y > d.h * 0.76 => {
                    (Page::Controls, 1.)
                }
                Page::Search => (Page::Search, -d.dy.signum()),
                _ => return,
            };
            if home.overlay != overlay {
                home.entrance = Spring::at(0.);
                home.overlay = overlay;
            }
            home.pull = Some(Pull {
                start: home.entrance.position(),
                direction,
            });
        }
        let pull = home.pull.unwrap();
        let position = (pull.start + pull.direction * d.dy / TRAVEL).clamp(0., 1.);
        let quiet = self.demo.reduced.get();
        if !quiet {
            home.entrance = Spring::at(position);
        }
        if d.phase != Phase::Up {
            return;
        }
        home.pull = None;
        let was_open = page != Page::Home;
        let speed = (d.velocity()[1] * pull.direction).clamp(-2400., 2400.);
        // Match Liquid Home's distance, release speed and hysteresis in Layout.kt.
        let open = if d.cancelled() {
            was_open
        } else if home.overlay == Page::Search {
            if was_open {
                position > 0.86
            } else {
                position > 0.14
            }
        } else if speed.abs() >= 840. {
            speed > 0.
        } else {
            position >= if was_open { 0.7 } else { 0.3 }
        };
        let next = if open { home.overlay } else { Page::Home };
        home.entrance.release(
            if open { 1. } else { 0. },
            if d.cancelled() { 0. } else { speed / TRAVEL },
        );
        if quiet {
            home.entrance.finish();
        }
        self.visit(next, tx);
        tx.wake_after(Duration::ZERO);
    }
}

fn frosted(mut g: Glass, depth: f32) -> Glass {
    if let Some(web) = g.web.as_mut() {
        web.depth = Some(depth);
        // Keep adjacent tiles independent. The launcher reads the unblurred
        // wall, with diffusion concentrated at the rounded lip.
        web.frost *= 0.32;
    }
    g
}
fn link(g: Glass, face: El, key: &str, title: &str, page: Page) -> El {
    g.pressable(face.key(key).role("button").label(title))
        .on_press(move |s: &mut Studio, tx: &mut Tx| s.visit(page, tx))
}
fn centered(x: f32, y: f32, w: f32, h: f32, child: El) -> El {
    el().absolute(x, y).size(w, h).center().child(child)
}
fn line(x: f32, y: f32, angle: f32, len: f32, width: f32, color: Color) -> El {
    el().absolute(x - width * 0.5, y - len * 0.5)
        .size(width, len)
        .radius(width * 0.5)
        .fill(color)
        .rotate(angle)
        .a11y_hidden()
}
fn clock(side: f32, hour: u8, minute: u8, ink: Color) -> El {
    let r = side * 0.5;
    let mut clock = el()
        .size(side, side)
        .radius(r)
        .border(0.75, ink.alpha(0.34))
        .fill(ink.alpha(0.045))
        .a11y_hidden();
    for i in 0..60 {
        let a = TAU * i as f32 / 60.;
        let major = i % 5 == 0;
        let d = r * if major { 0.875 } else { 0.925 };
        let w = if major { 0.030 } else { 0.013 };
        clock = clock.child(line(
            r + a.sin() * d,
            r - a.cos() * d,
            a,
            r * if major { 0.16 } else { 0.06 },
            (w * r).max(0.7),
            if major { ink } else { ink.alpha(0.65) },
        ));
    }
    for (a, len, w) in [
        (TAU * (hour as f32 + minute as f32 / 60.) / 12., 0.51, 0.073),
        (TAU * minute as f32 / 60., 0.72, 0.047),
    ] {
        let d = r * (len - 0.09) * 0.5;
        clock = clock.child(line(
            r + a.sin() * d,
            r - a.cos() * d,
            a,
            r * (len + 0.09),
            r * w,
            ink,
        ));
    }
    clock.child(
        el().absolute(r * 0.932, r * 0.932)
            .size(r * 0.136, r * 0.136)
            .radius(r)
            .fill(Color::srgb(0x516782))
            .border(r * 0.04, ink),
    )
}
fn month(side: f32, date: DateValue, ink: Color, selection: Color) -> El {
    let first = date.first_of_month().weekday().num_days_from_sunday() as usize;
    let n = date.last_of_month().day() as usize;
    let rows = (n + first).div_ceil(7);
    let cell = (side * 0.86) / 7.;
    let step = side * 0.70 / (rows + 1) as f32;
    let month = pickers::MONTHS[date.month() as usize - 1];
    let mut out = el()
        .size(side, side)
        .a11y_hidden()
        .child(label(month, side * 0.103, 670., ink).absolute(side * 0.092, side * 0.065));
    for (i, c) in ["S", "M", "T", "W", "T", "F", "S"].iter().enumerate() {
        out = out.child(centered(
            side * 0.07 + cell * i as f32,
            side * 0.22,
            cell,
            step,
            label(*c, side * 0.058, 620., ink.alpha(0.82)),
        ));
    }
    for day in 1..=n {
        let index = day + first - 1;
        let selected = day as u8 == date.day();
        let size = cell.min(step);
        let mut button = el().size(size, size).center().radius(size * 0.5);
        if selected {
            button = button.fill(ink)
        }
        out = out.child(centered(
            side * 0.07 + cell * (index % 7) as f32,
            side * 0.22 + step * (1 + index / 7) as f32,
            cell,
            step,
            button.child(label(
                day.to_string(),
                side * 0.064,
                580.,
                if selected { selection } else { ink },
            )),
        ));
    }
    out
}
fn text_on_wall(text: &str, size: f32) -> El {
    label(text, size, 590., Color::WHITE)
        .text_shadow(0., 1., 3., Color::BLACK.alpha(0.78))
        .a11y_hidden()
}
fn glyph(pic: &'static Icon, size: f32, ink: Color) -> El {
    el().size(size, size)
        .a11y_hidden()
        .child(
            icon(pic, size)
                .absolute(0., 1.45)
                .color(Color::srgb(0x05183d).alpha(0.21)),
        )
        .child(icon(pic, size).absolute(0., 0.).color(ink))
}
#[wasm_bindgen]
impl Surface {
    /// Bit i applies the clear icon treatment to the i-th sample app.
    /// Selections survive a switch to the full launcher treatment.
    pub fn launcher_skin(&self, full: bool, selected: u32) {
        self.app.update_if(move |s, _| {
            let Some(home) = s.home.as_mut() else {
                return false;
            };
            let selected = selected & ((1 << ITEMS.len()) - 1);
            if home.full == full && home.selected_apps == selected {
                return false;
            }
            home.full = full;
            home.selected_apps = selected;
            true
        });
    }
}

impl Home {
    fn chrome(&self, mut g: Glass) -> Glass {
        g.reduced_transparency |= !self.full;
        g
    }

    fn tile(&self, g: Glass, i: usize, size: f32, show_title: bool) -> El {
        let Shortcut(name, _, pic, background, foreground) = ITEMS[i];
        let key = format!("home-app-{i}");
        let base = el().size(size, size).center();
        let face = if self.full || self.selected_apps & (1 << i) != 0 {
            let color = if g.dark {
                Color::srgb(0xf4faff)
            } else {
                g.ink()
            };
            let depth = if !g.dark {
                0.89
            } else if !show_title {
                0.36
            } else {
                0.04
            };
            frosted(g, depth)
                .surface(base, size * 0.252)
                .child(glyph(pic, size * 0.64, color))
        } else {
            base.radius(size * 0.5).fill(Color::srgb(background)).child(
                icon(pic, size * 0.61)
                    .color(Color::srgb(foreground))
                    .a11y_hidden(),
            )
        };
        let mut tile = col().w(size).items_center().gap(size * 0.07).child(face);
        if show_title {
            tile = tile.child(text_on_wall(name, (size * 0.198).clamp(10., 14.)));
        }
        link(g, tile, &key, name, Page::item(i))
    }

    fn grid(&self, g: Glass, w: f32, h: f32, today: DateValue) -> El {
        let side = (w * 0.406).min(h * 0.19);
        let center = w * 0.5;
        let y = h * 0.082;
        let mut grid = el().size(w, h);
        for i in 0..2 {
            let x = if i == 0 {
                center - w * 0.025 - side
            } else {
                center + w * 0.025
            };
            let widget = frosted(self.chrome(g), if g.dark { 0.48 } else { 0.95 })
                .surface(el().size(side, side).center(), side * 0.17)
                .child(if i == 0 {
                    clock(side * 0.85, self.hour, self.minute, g.ink())
                } else {
                    month(side, today, g.ink(), g.body())
                });
            let name = if i == 0 { "Clock" } else { "Calendar" };
            let desc = if i == 0 {
                format!("Clock widget, {}:{:02}", self.hour, self.minute)
            } else {
                format!(
                    "Calendar widget, {} {}",
                    pickers::MONTHS[today.month() as usize - 1],
                    today.day()
                )
            };
            grid = grid.child(link(
                g,
                col()
                    .absolute(x, y)
                    .w(side)
                    .gap(3.)
                    .items_center()
                    .child(widget)
                    .child(text_on_wall(name, (w * 0.032).clamp(10., 14.))),
                name,
                &desc,
                Page::item(1 - i),
            ));
        }
        let top = h * 0.315;
        let cell = w * 0.23;
        let step = h * 0.115;
        let size = (w * 0.157).min(step * 0.70);
        for i in 0..16 {
            let x = center + cell * ((i % 4) as f32 - 1.5) - size * 0.5;
            grid = grid.child(
                self.tile(g, i, size, true)
                    .absolute(x, top + (i / 4) as f32 * step),
            );
        }
        let search_height = (h * 0.039).clamp(28., 36.);
        let search_width = search_height * 2.95;
        // Extra hit space around the small visible search capsule.
        let pill = frosted(self.chrome(g), 0.76)
            .surface(
                row().size(search_width, search_height).center().gap(4.),
                search_height * 0.5,
            )
            .child(icon(&ic::SEARCH, 14.).color(g.ink()).a11y_hidden())
            .child(label("Search", 13., 560., g.ink()).a11y_hidden());
        grid = grid.child(link(
            g,
            centered(
                center - search_width * 0.5,
                h * 0.806 - 22.,
                search_width,
                44.,
                pill,
            ),
            "home-search",
            "Search apps",
            Page::Search,
        ));
        let dw = w * 0.916;
        let dh = (h * 0.115).min(w * 0.26);
        let tray = el().absolute((w - dw) * 0.5, h * 0.846).size(dw, dh);
        let mut dock = if self.full {
            frosted(g, 0.28).surface(tray, dh * 0.36)
        } else {
            // The native launcher uses a plain slate dock. In software,
            // the icon lenses sit beneath the foreground canvas, so let
            // their wallpaper samples through the plain coat.
            let alpha = if !g.reduced_transparency && g.web.is_some_and(|web| web.software) {
                0.64
            } else {
                1.
            };
            tray.radius(dh * 0.36)
                .fill(Color::srgb(0x2c3d52).alpha(alpha))
        };
        for i in 0..4 {
            let x = dw * 0.5 + (dw - 12.) * 0.25 * (i as f32 - 1.5) - size * 0.5;
            dock = dock.child(
                self.tile(g, 16 + i, size, false)
                    .absolute(x, (dh - size) * 0.5),
            );
        }
        grid.child(dock)
    }

    fn search(&self, studio: &Studio, g: Glass, w: f32, h: f32) -> El {
        let width = w - 32.;
        let mut input = ld::rune_kit::TextInput::new(&studio.demo.search)
            .label("Filter apps")
            .placeholder("Filter apps")
            .height(48.)
            .plain()
            .leading_icon(&ld::rune_kit::glyphs::SEARCH)
            .leading_icon_size(19.)
            .on_edit(|s: &mut Studio| &mut s.demo.search)
            .on_submit(|s: &mut Studio, tx| {
                let needle = s.demo.search.text.trim().to_lowercase();
                if let Some(index) = ITEMS
                    .iter()
                    .position(|app| app.1 != "search" && app.0.to_lowercase().contains(&needle))
                {
                    s.visit(Page::item(index), tx);
                }
            });
        if !studio.demo.search.text.is_empty() {
            input = input.clear_button().on_action(|s: &mut Studio, tx| {
                s.demo.search.replace_text_recorded("");
                tx.focus("app-query", false);
            });
        }
        let field = self
            .chrome(g)
            .panel(row().key("app-query").size(width, 52.).center_y(), 26.)
            .child(el().w(width - 24.).ml(12.).child(input.build(&g.kit())));
        let mut body = col().w(width).gap(10.).child(field);
        let needle = studio.demo.search.text.trim().to_lowercase();
        let mut options = ITEMS
            .iter()
            .enumerate()
            .filter(|(_, app)| app.1 != "search" && app.0.to_lowercase().contains(&needle));
        let mut buttons = el().size(width, h * 0.78);
        let step = (h * 0.72 / 5.).min(width * 0.3);
        let size = (width * 0.165).min(step * 0.71);
        let mut found = 0;
        for (n, (i, _)) in options.by_ref().enumerate() {
            let x = width * 0.25 * ((n % 4) as f32 + 0.5) - size * 0.5;
            buttons = buttons.child(
                self.tile(g, i, size, true)
                    .absolute(x, step * (n / 4) as f32 + 8.),
            );
            found += 1;
        }
        if found == 0 {
            buttons = buttons.child(centered(
                0.,
                26.,
                width,
                44.,
                text_on_wall("No matching apps", 16.),
            ));
        }
        body = body.child(buttons);
        body
    }
}

fn level(g: Glass, width: f32, height: f32, value: f32, volume: bool) -> El {
    let (key, title, pic) = if volume {
        ("home-volume", "Media volume", &ic::SOUND)
    } else {
        ("home-brightness", "Home brightness", &ic::SUN)
    };
    let pct = format!("{:.0}%", value * 100.);
    let content = |ink: Color| {
        row()
            .size(width, height)
            .center_y()
            .px(12.)
            .gap(8.)
            .child(icon(pic, 21.).color(ink))
            .child(label(title, 13., 530., ink).grow(1.).truncate())
            .child(label(pct.clone(), 13., 600., ink))
            .a11y_hidden()
    };
    let radius = height * 0.5;
    // Two text polarities clipped to the same logical progress. The label
    // stays readable while the fill crosses a glyph in either direction.
    let light = Color::srgb(0xf4faff);
    let dark = Color::srgb(0x12243f);
    let (paper, ink) = if g.dark { (light, dark) } else { (dark, light) };
    let track = frosted(g, 0.70)
        .surface(el().size(width, height), radius)
        .child(content(paper).absolute(0., 0.))
        .child(
            el().absolute(0., 0.)
                .size(width, height)
                .clip_rounded(radius)
                .child(
                    el().absolute(0., 0.)
                        .size(value * width, height)
                        .clip_rounded(0.)
                        .fill(paper.alpha(0.95))
                        .child(content(ink).absolute(0., 0.)),
                ),
        );
    Slider::new(key, value)
        .knob_size(0.)
        .knobless(true)
        .label(title)
        .value_text(pct)
        .keyboard_step(0.05)
        .content(el().size(width, height.max(48.)).center().child(track))
        .on_change(move |s: &mut Studio, v, _| {
            if let Some(home) = &mut s.home {
                if volume {
                    home.volume = v;
                } else {
                    home.brightness = v;
                }
            }
        })
        .build()
        .touch_drag_axis(true)
        .claims_drag_axis(true)
        .drag_threshold(3.)
}

impl Home {
    fn panel(&self, g: Glass, w: f32, h: f32) -> El {
        let width = w * 0.90;
        let gap = (h * 0.018).clamp(7., 14.);
        let large = (w * 0.071).clamp(19., 27.);
        let mut block = col().w(width).gap(gap);
        let heading = row()
            .size(width, 44.)
            .center_y()
            .child(text_on_wall("Control Center", large).grow(1.))
            .child(link(
                g,
                frosted(g, 0.7)
                    .surface(el().size(42., 42.).center(), 21.)
                    .child(icon(&ic::CLOSE, 20.).color(g.ink()).a11y_hidden()),
                "close-center",
                "Close Control Center",
                Page::Home,
            ));
        let card = frosted(g, 0.58)
            .surface(col().w(width).px(15.).py(15.).gap(14.), 24.)
            .child(
                row()
                    .w(width - 30.)
                    .gap(12.)
                    .center_y()
                    .child(
                        el().size(52., 52.)
                            .center()
                            .radius(13.)
                            .fill(g.ink().alpha(0.14))
                            .border(0.8, g.ink().alpha(0.25))
                            .child(icon(&art::MUSIC, 26.).color(g.ink())),
                    )
                    .child(
                        col()
                            .gap(3.)
                            .child(label("Not playing", 17., 640., g.ink()))
                            .child(label("Media preview", 13., 510., g.ink().alpha(0.82))),
                    ),
            )
            .child(link(
                g,
                el().size(width - 30., 39.)
                    .center()
                    .radius(20.)
                    .fill(g.ink())
                    .child(label("Open music", 14., 620., g.body()).a11y_hidden()),
                "open-music",
                "Open music",
                Page::item(17),
            ));
        block = block
            .child(heading)
            .child(card)
            .child(level(
                g,
                width,
                (w * 0.14).clamp(40., 54.),
                self.brightness,
                false,
            ))
            .child(level(
                g,
                width,
                (w * 0.14).clamp(40., 54.),
                self.volume,
                true,
            ))
            .child(
                row()
                    .size(width, 34.)
                    .center_y()
                    .gap(3.)
                    .child(text_on_wall("Preview levels only", 12.).grow(1.))
                    .child(
                        g.pressable(
                            el().size(66., 34.)
                                .center()
                                .radius(17.)
                                .fill(Color::WHITE.alpha(0.16))
                                .key("reset-levels")
                                .role("button")
                                .label("Reset levels"),
                        )
                        .on_press(|s: &mut Studio| {
                            if let Some(home) = &mut s.home {
                                home.volume = 0.33;
                                home.brightness = 0.76;
                            }
                        })
                        .child(text_on_wall("Reset", 14.)),
                    ),
            );
        let shortcuts = [
            ("Wi-Fi", &art::WIFI),
            ("Bluetooth", &art::BLUETOOTH),
            ("Airplane", &art::PLANE),
            ("Focus", &ic::MOON),
            ("Battery", &art::BATTERY),
            ("Alerts", &art::BELL),
            ("Timer", &art::TIMER),
            ("Settings", &art::GEAR),
        ];
        let side = width * 0.19;
        let slot = width * 0.25;
        let mut grid = el().size(width, slot * 2.38);
        for (i, (name, pic)) in shortcuts.into_iter().enumerate() {
            let on = self.switches.get(i).copied().unwrap_or(false);
            let base = el().size(side, side).center().radius(side * 0.5);
            let face = if on {
                base.fill(Color::WHITE.alpha(0.96))
            } else {
                frosted(g, 0.56).surface(base, side * 0.5)
            };
            let face = face.child(
                icon(pic, side * 0.45)
                    .color(if on { Color::srgb(0x0866dc) } else { g.ink() })
                    .a11y_hidden(),
            );
            let pos_x = (i % 4) as f32 * slot;
            let pos_y = (i / 4) as f32 * slot * 1.18;
            let cell = col()
                .absolute(pos_x, pos_y)
                .w(slot)
                .gap(5.)
                .items_center()
                .child(face)
                .child(text_on_wall(name, (w * 0.0335).clamp(10., 13.)));
            let key = format!("tile-{i}");
            let control = if i < 6 {
                g.pressable(cell.key(key).role("switch").label(name).checked(on))
                    .on_press(move |s: &mut Studio| {
                        if let Some(home) = &mut s.home {
                            home.switches[i] = !home.switches[i];
                            if i == 2 {
                                if home.switches[i] {
                                    home.was_online = home.switches[0];
                                    home.switches[0] = false;
                                } else {
                                    home.switches[0] = home.was_online;
                                }
                            }
                        }
                    })
            } else {
                link(g, cell, &key, name, Page::item(if i == 6 { 9 } else { 19 }))
            };
            grid = grid.child(control);
        }
        block.child(grid)
    }
    fn status(&self, g: Glass, w: f32, h: f32) -> El {
        let time = format!("{}:{:02}", self.hour, self.minute);
        let bar = row()
            .absolute(w * 0.066, 0.)
            .size(w * 0.87, h * 0.053)
            .center_y()
            .gap(4.)
            .child(text_on_wall(&time, 14.).grow(1.));
        let mut bar = bar;
        for sym in [
            if self.switches[2] {
                &art::PLANE
            } else {
                &art::SIGNAL
            },
            &art::WIFI,
            &art::BATTERY,
        ] {
            if core::ptr::eq(sym, &art::WIFI) && !self.switches[0] {
                continue;
            }
            bar = bar.child(icon(sym, 16.).color(Color::WHITE).a11y_hidden());
        }
        if self.page == Page::Controls {
            bar.a11y_hidden()
        } else {
            link(g, bar, "home-status", "Open Control Center", Page::Controls)
        }
    }
}

impl Studio {
    pub(super) fn launcher(
        &self,
        home: &Home,
        g: Glass,
        cx: &mut Cx<Self>,
        mut base: El,
        w: f32,
        h: f32,
    ) -> El {
        let t = home.entrance.position().clamp(0., 1.);
        if let Page::App(i) = home.page {
            let g = home.chrome(g);
            base = base.child(
                el().absolute(0., 0.)
                    .size(w, h)
                    .fill(Color::srgb(0x000f27).alpha(0.24))
                    .a11y_hidden(),
            );
            base = self.scene(g, cx, base, w, h);
            let head = row()
                .absolute(12., h * 0.062)
                .size(w - 24., 42.)
                .gap(11.)
                .center_y()
                .child(link(
                    g,
                    frosted(g, 0.86)
                        .surface(el().size(42., 42.).center(), 21.)
                        .child(icon(&ic::BACK, 19.).color(g.ink()).a11y_hidden()),
                    "home-back",
                    "Return home",
                    Page::Home,
                ))
                .child(text_on_wall(ITEMS[i].0, 19.));
            base = base.child(head);
        } else {
            let on_home = home.page == Page::Home;
            if t < 1. || on_home {
                let mut grid = home
                    .grid(g, w, h, self.today)
                    .key("home-grid")
                    .absolute(0., 0.);
                if !on_home {
                    grid = grid.inert().a11y_hidden();
                }
                if t > 0. {
                    grid = grid.scale(1. - 0.06 * t).opacity(1. - t);
                }
                base = base.child(grid);
            }
            if t > 0. || !on_home {
                let mut overlay = if home.overlay == Page::Controls {
                    home.panel(home.chrome(g), w, h)
                        .key("control-center")
                        .absolute(w * 0.05, h * 0.055 - 120. * (1. - t))
                } else {
                    home.search(self, g, w, h)
                        .key("app-library")
                        .absolute(16., h * 0.065 + 72. * (1. - t))
                };
                if on_home {
                    overlay = overlay.inert().a11y_hidden();
                }
                base = base
                    .child(
                        el().absolute(0., 0.)
                            .size(w, h)
                            .fill(
                                Color::srgb(0x000f27)
                                    .alpha(t * if home.full { 0.24 } else { 0.85 }),
                            )
                            .a11y_hidden(),
                    )
                    .child(overlay.opacity(t));
            }
        }
        if home.brightness < 0.76 {
            base = base.child(
                el().absolute(0., 0.)
                    .size(w, h)
                    .fill(Color::BLACK.alpha((0.76 - home.brightness) * 0.69))
                    .a11y_hidden(),
            );
        }
        let next = if home.page == Page::Home {
            Page::Search
        } else {
            Page::Home
        };
        let indicator = link(
            g,
            centered(
                w * 0.25,
                h - 32.,
                w * 0.5,
                32.,
                el().size(w * 0.29, 4.)
                    .radius(2.)
                    .fill(Color::WHITE.alpha(0.9))
                    .a11y_hidden(),
            ),
            "home-pill",
            if next == Page::Home {
                "Home"
            } else {
                "Browse apps"
            },
            next,
        );
        let root = base
            .child(home.status(g, w, h))
            .child(indicator)
            .touch_drag_axis(false)
            .drag_threshold(8.)
            .on_drag(Studio::swipe);
        // Preserve vertical drags inside wheel pickers and other sample apps.
        if matches!(home.page, Page::App(_)) {
            root
        } else {
            root.claims_drag_axis(false)
        }
    }
}
