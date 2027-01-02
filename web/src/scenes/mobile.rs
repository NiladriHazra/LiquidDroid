//! Mobile gallery arrangements for the same Rune widgets. Measurements and
//! sample values follow FilmControls and FilmNative from the Android gallery.
//! The compact examples remain the default for existing embeds.
use super::*;

pub(crate) const STOPS: [&str; 4] = ["Monterey", "Carmel", "Big Sur", "Morro Bay"];
pub(crate) const PLAY: rune::Icon = rune::Icon {
    name: "ld-play",
    view: 24.,
    body: r#"<path fill="currentColor" d="M5 4Q5 1.7 7.2 3L21 11q1.8 1 0 2L7.2 21Q5 22.3 5 20Z"/>"#,
};
pub(crate) const PAUSE: rune::Icon = rune::Icon {
    name: "ld-pause",
    view: 24.,
    body: r#"<rect x="4" y="3" width="6" height="18" rx="1.5" fill="currentColor"/><rect x="14" y="3" width="6" height="18" rx="1.5" fill="currentColor"/>"#,
};
static HOUSE: rune::Icon = rune::Icon {
    name: "ld-house",
    view: 24.,
    body: r#"<path d="m2 11 9-8a1.5 1.5 0 0 1 2 0l9 8M5 9v10q0 2 2 2h3v-7h4v7h3q2 0 2-2V9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>"#,
};
static HOUSE_SELECTED: rune::Icon = rune::Icon {
    name: "ld-house-filled",
    view: 24.,
    body: r#"<path d="M1.6 11 10.8 3a1.9 1.9 0 0 1 2.4 0l9.2 8q.9 1.4-.7 1.4H20v7q0 2-2 2h-4v-7h-4v7H6q-2 0-2-2v-7H2.3q-1.6 0-.7-1.4Z" fill="currentColor"/>"#,
};
static STAR: rune::Icon = rune::Icon {
    name: "ld-star",
    view: 24.,
    body: r#"<path d="m12 2 3 6.8 7.4.6-5.6 4.9 1.7 7.1-6.5-3.9-6.5 3.9 1.7-7.1-5.6-4.9 7.4-.6Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>"#,
};

/// One interruptible 720 ms traversal, including while the canvas shares
/// the backing image with the CPU renderer. Stop scheduling once at rest.
#[derive(Default)]
pub(crate) struct BackdropMotion {
    from: f32,
    to: f32,
    position: f32,
    elapsed: f64,
}

impl BackdropMotion {
    pub(crate) fn move_to(&mut self, value: f32) {
        self.from = self.position;
        self.to = value;
        self.elapsed = 0.;
    }

    pub(crate) fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if self.to == self.position {
            return false;
        }
        self.elapsed += dt;
        let t = (self.elapsed / 0.72) as f32;
        self.position = if reduced || t >= 1. {
            self.to
        } else {
            self.from + (self.to - self.from) * t * t * (3. - 2. * t)
        };
        true
    }
}

impl Demo {
    pub(crate) fn host_shift(&self) -> Option<f32> {
        (self.mobile && self.id == "host").then_some(0.9 * (self.backdrop.position - 0.5))
    }
    pub(crate) fn use_mobile_example(&mut self) {
        self.mobile = true;
        match self.id.as_str() {
            "native" => {
                self.value = 0.25;
                self.on = true;
            }
            "slider" | "volume-slider" => self.value = 0.3,
            "wallpaper-layer" => self.value = 0.,
            "adaptive-slider" => self.value = 0.5,
            "calendar" | "date" | "date-time" | "time" | "month-year" => {
                // FilmPickers uses one appointment for every date/time column.
                let day = DateValue::new(2027, 6, 16).unwrap();
                self.date = DatePickerState::new(Some(day));
                self.wheel_date = DateWheelState::new(day);
                if self.id == "month-year" {
                    self.selected = 5;
                    self.wheel = WheelPickerState::at(5);
                    self.year_value = 2027;
                    self.year = WheelPickerState::at(27);
                } else if self.id == "date-time" {
                    self.align_appointment(day);
                }
                self.time.set_value(
                    TimeValue::hm(9, 30).unwrap(),
                    ld::rune_kit::HourCycle::H12,
                    5,
                    false,
                );
            }
            "color" => self.color = Hsv::from_srgb8([254, 98, 80]),
            "color-well" => self.color = Hsv::from_srgb8([94, 48, 235]),
            "wheel" => {
                self.selected = 4;
                self.wheel = WheelPickerState::at(self.selected);
            }
            "stepper" => self.count = 2,
            "material" | "app" | "portable" => self.on = false,
            "select" => self.selected = 1,
            "editor" => self.edit = TextEdit::new("Morning on the coast"),
            "reorder" | "swipe" => self.rows = (0..STOPS.len()).collect(),
            "search" => {
                self.on = true;
                self.places = Some(Box::default());
            }
            _ => {}
        }
    }
}

fn favorite(s: &mut Studio) {
    s.demo.selected = usize::from(s.demo.selected == 0);
}

pub(crate) fn heading(g: Glass, w: f32, title: &str) -> El {
    label(title, 34., 720., g.ink()).w(w)
}

fn surface(g: Glass, w: f32, title: &str, tap: fn(&mut Studio)) -> El {
    g.pressable(g.material(
        el().key("feature").size(w, 144.).center(),
        28.,
        Material::ClearLarge,
    ))
    .role("button")
    .label(title)
    .on_press(move |s: &mut Studio, _: &mut Tx| tap(s))
    .child(caption(g, title).a11y_hidden())
}

impl Studio {
    pub(super) fn mobile_example(&self, g: Glass, w: f32, height: f32) -> Option<El> {
        let d = &self.demo;
        let ctrl = self.controls(g);
        let inner = (w - 48.).max(112.);
        Some(match d.id.as_str() {
            "host" | "portable" | "wallpaper" | "wallpaper-layer" => {
                let text = match d.id.as_str() {
                    "host" => "Live backdrop",
                    "wallpaper" => "Wallpaper",
                    "wallpaper-layer" => "Floating glass",
                    _ => "Frosted glass",
                };
                let width = w.min(230.);
                let travel = 42_f32.min((w - width) * 0.5);
                let offset = if d.id == "host" {
                    0.
                } else {
                    travel * (2. * d.backdrop.position - 1.)
                };
                g.pressable(g.material(
                    el().size(width, 116.).center(),
                    32.,
                    Material::RegularLarge,
                ))
                .key("floating-pane")
                .offset(offset, 0.)
                .role("button")
                .label(text)
                .on_press(|s: &mut Studio, _: &mut Tx| {
                    let d = &mut s.demo;
                    d.on = !d.on;
                    d.selected = usize::from(d.on);
                    d.value = f32::from(d.on);
                    d.backdrop.move_to(d.value);
                })
                .child(caption(g, text).a11y_hidden())
            }
            "dock" => {
                let tabs = [
                    Tab {
                        label: "Home",
                        icon: if d.tabs.selected() == 0 {
                            &HOUSE_SELECTED
                        } else {
                            &HOUSE
                        },
                    },
                    Tab {
                        label: "Saved",
                        icon: &STAR,
                    },
                    Tab {
                        label: "Audio",
                        icon: &home_icons::WAVE,
                    },
                    Tab {
                        label: "Settings",
                        icon: &home_icons::GEAR,
                    },
                ];
                // FilmControls adds 18 dp at the page edge. LiquidDock adds
                // another 20 dp on each side for a portrait navigation bar.
                let width = (w - 40.).max(248.).min(w);
                g.tab_bar(
                    "destinations",
                    width,
                    &tabs,
                    &d.tabs,
                    |s: &mut Studio| &mut s.demo.tabs,
                    |s: &mut Studio, i| s.demo.tabs.select(i),
                )
            }
            "icon" => {
                let active = d.selected == 1;
                let glyph = if active { &FAVORITE } else { &ic::HEART };
                let ink = if active {
                    Color::srgb(0xde214f)
                } else {
                    g.ink()
                };
                g.pressable(g.material(
                    row().size(w.min(220.), 88.).center().gap(10.),
                    30.,
                    Material::RegularLarge,
                ))
                .key("favorites")
                .role("button")
                .label("Favorites")
                .a11y_value(if active { "On" } else { "Off" })
                .on_press(|s: &mut Studio, _: &mut Tx| favorite(s))
                .child(icon(glyph, 28.).color(ink).a11y_hidden())
                .child(caption(g, "Favorites").a11y_hidden())
            }
            "icon-button" | "badge" => {
                let badge = d.id == "badge";
                let name = match (badge, d.on) {
                    (true, false) => "Notifications, new activity",
                    (true, true) => "Notifications, mark unread",
                    (false, false) => "Favorite",
                    (false, true) => "Unfavorite",
                };
                let glyph = if badge {
                    &NOTIFICATIONS
                } else if d.on {
                    &FAVORITE
                } else {
                    &ic::HEART
                };
                let mut button = g
                    .pressable(g.control_surface(el().size(72., 72.).center(), 36., None))
                    .key("toggle")
                    .role("button")
                    .label(name)
                    .on_press(|s: &mut Studio, _: &mut Tx| press(s))
                    .child(
                        icon(glyph, if badge { 26. } else { 32. })
                            .color(g.ink())
                            .a11y_hidden(),
                    );
                if badge && !d.on {
                    button = button.child(
                        el().absolute(43., 20.)
                            .size(10., 10.)
                            .radius(5.)
                            .fill(Color::srgb(0xff3b30))
                            .a11y_hidden(),
                    );
                }
                button
            }
            "toolbar" => {
                let title = col()
                    .grow(1.)
                    .gap(2.)
                    .child(caption(g, "Now playing"))
                    .child(label("Coastline", 14., 440., g.muted()));
                let button = g.icon_button(
                    "favorite",
                    if d.selected == 0 {
                        "Favorite"
                    } else {
                        "Unfavorite"
                    },
                    if d.selected == 0 {
                        &ic::HEART
                    } else {
                        &FAVORITE
                    },
                    favorite,
                );
                g.material(
                    row().size(w, 72.).px(14.).center_y(),
                    30.,
                    Material::RegularLarge,
                )
                .child(title)
                .child(button)
            }
            "tab-host" => {
                let page = d.tabs.selected();
                // Keep each page's playback state, even when it is off screen.
                let playing = d.starred[page];
                let mode = ctrl.glass_segments(
                    "library",
                    &["Library", "Saved"],
                    w,
                    page,
                    |s: &mut Studio, n| s.demo.tabs.select(n),
                );
                let play = g.icon_button(
                    "play-track",
                    if playing { "Pause" } else { "Play" },
                    if playing { &PAUSE } else { &PLAY },
                    move |s: &mut Studio| s.demo.starred[page] = !s.demo.starred[page],
                );
                let player = g
                    .material(
                        row().size(w, 112.).px(24.).center_y(),
                        28.,
                        Material::RegularLarge,
                    )
                    .child(caption(g, ["Coastline", "Sea breeze"][page]).grow(1.))
                    .child(play);
                col().w(w).gap(16.).child(mode).child(player)
            }
            "adaptive-slider" => card(
                g,
                w,
                ctrl.adaptive_slider(
                    "level",
                    "Brightness",
                    inner,
                    d.value,
                    ["Soft", "Auto", "Strong"],
                    true,
                    set_value,
                ),
            ),
            "material" => {
                let inner = w - 40.;
                let notification =
                    ctrl.switch("notifications", "Notifications", inner, d.on, toggle);
                let reset = if d.on {
                    g.button(
                        "reset",
                        "Reset",
                        inner,
                        Emphasis::Prominent,
                        |s: &mut Studio| {
                            s.demo.motion.switch_value("notifications", true, false);
                            s.demo.on = false;
                        },
                    )
                } else {
                    el().size(inner, 50.)
                        .radius(25.)
                        .center()
                        .fill(g.muted().alpha(0.14))
                        .child(label("Reset", 17., 550., g.muted()))
                };
                card(g, w, stack(inner).child(notification).child(reset))
            }
            "native" => {
                let sounds = surface(g, w, if d.on { "Ocean waves" } else { "Paused" }, |s| {
                    s.demo.motion.switch_value("sounds", s.demo.on, !s.demo.on);
                    press(s);
                });
                let volume = ctrl.slider(
                    "sound",
                    "Volume",
                    inner,
                    d.value,
                    Track::Volume,
                    0.,
                    set_value,
                );
                let panel = stack(inner)
                    .child(caption(g, "Volume").w(inner))
                    .child(volume)
                    .child(ctrl.switch("sounds", "Play sounds", inner, d.on, toggle));
                let mut content = stack(w);
                if height >= 412. {
                    content = content.child(heading(g, w, "Soundscape"));
                }
                content.child(sounds).child(card(g, w, panel))
            }
            "page-control" => stack(w)
                .child(heading(g, w, "Postcards"))
                .child(surface(g, w, STOPS[d.selected], |s| {
                    s.demo.selected = (s.demo.selected + 1) % STOPS.len()
                }))
                .child(card(
                    g,
                    w,
                    g.page_control("stops", STOPS.len(), d.selected, select),
                )),
            _ => return None,
        })
    }
}
