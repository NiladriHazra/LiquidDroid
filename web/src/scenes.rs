use super::*;

pub(super) const NAMES: &[&str] = &[
    "app",
    "theme",
    "host",
    "pane",
    "wallpaper",
    "wallpaper-layer",
    "portable",
    "button",
    "icon",
    "icon-button",
    "badge",
    "switch",
    "slider",
    "adaptive-slider",
    "volume-slider",
    "stepper",
    "segments",
    "material",
    "select",
    "calendar",
    "month-year",
    "date",
    "time",
    "date-time",
    "timer",
    "countdown",
    "wheel",
    "color-well",
    "color",
    "toolbar",
    "dock",
    "tab-host",
    "scaffold",
    "list",
    "alert",
    "sheet",
    "menu",
    "menu-item",
    "menu-separator",
    "native",
    "editor",
    "swipe",
    "reorder",
    "progress",
    "refresh",
    "message",
    "page-control",
    "popover",
    "search",
    "actions",
    "unavailable",
];
pub(super) fn known(id: &str) -> bool {
    id == "launcher" || NAMES.contains(&id)
}

pub(super) const TABS: [Tab; 4] = [
    Tab {
        label: "Explore",
        icon: &ic::GRID,
    },
    Tab {
        label: "Listen",
        icon: &ic::SOUND,
    },
    Tab {
        label: "Saved",
        icon: &ic::HEART,
    },
    Tab {
        label: "Library",
        icon: &ic::LAYERS,
    },
];
const PLACES: [&str; 4] = ["Alpine lake", "Summer rain", "Pine forest", "Blue hour"];

pub(super) fn card(g: Glass, w: f32, body: El) -> El {
    g.material(
        col().w(w).py(18.).items_center(),
        28.,
        Material::RegularLarge,
    )
    .child(body)
}
pub(super) fn stack(w: f32) -> El {
    col().w(w).items_center().gap(14.)
}
pub(super) fn caption(g: Glass, text: &str) -> El {
    label(text, 17., 570., g.ink())
}
fn titled(g: Glass, w: f32, title: &str, control: El) -> El {
    card(g, w, stack(w - 32.).child(caption(g, title)).child(control))
}
fn set_value(s: &mut Studio, n: f32, _: bool) {
    s.demo.value = n;
}
fn select(s: &mut Studio, n: usize) {
    s.demo.selected = n;
}
fn toggle(s: &mut Studio, v: bool) {
    s.demo.on = v;
}
fn press(s: &mut Studio) {
    s.demo.on = !s.demo.on;
}

impl Studio {
    pub(super) fn scene(
        &self,
        mut g: Glass,
        cx: &mut Cx<Self>,
        base: El,
        width: f32,
        height: f32,
    ) -> El {
        let d = &self.demo;
        let w = (width - 36.).clamp(160., 384.);
        d.control_width.set(w);
        let inner = w - 32.;
        let ctrl = self.controls(g);
        let id = d.id.as_str();
        let centered = col().absolute(0., 0.).size(width, height).center();
        let body = match id {
            "dock" | "tab-host" => {
                let dw = (width - 28.).clamp(180., 460.);
                let has_search = width >= 330.;
                let gap = (13. - self.optics.merge).max(0.);
                let rail = dw - if has_search { 58. + gap } else { 0. };
                let mut area = base;
                if id == "tab-host" || d.on {
                    let title = [
                        "Explore the lake",
                        "Now playing",
                        "Saved places",
                        "All recordings",
                    ][d.tabs.selected()];
                    let slot = if d.on {
                        self.search_panel(g, w)
                    } else {
                        self.playlist(g, w, title, d.tabs.selected())
                    };
                    area = area.child(
                        col()
                            .absolute(0., 0.)
                            .size(width, height - 100.)
                            .center()
                            .child(slot),
                    );
                }
                let bar = g.tab_bar(
                    "primary",
                    rail,
                    &TABS,
                    &d.tabs,
                    |s: &mut Studio| &mut s.demo.tabs,
                    |s: &mut Studio, i| {
                        s.demo.tabs.select(i);
                        s.demo.on = false;
                    },
                );
                let mut line = row().size(dw, 62.).center_y().gap(gap).child(bar);
                if has_search {
                    let search = if d.on { &ic::CLOSE } else { &ic::SEARCH };
                    let desc = if d.on {
                        "Close search"
                    } else {
                        "Search recordings"
                    };
                    line = line.child(
                        g.pressable(
                            g.control_surface(el().size(58., 58.).center(), 29., None)
                                .key("search-open")
                                .role("button")
                                .label(desc),
                        )
                        .on_press(|s: &mut Studio, _: &mut Tx| press(s))
                        .child(icon(search, 24.).color(g.ink()).a11y_hidden()),
                    );
                }
                let x = (width - dw) * 0.5;
                let y = height - 62. - (height * 0.095).clamp(16., 56.);
                return area.child(line.absolute(x, y));
            }
            "app" | "theme" => {
                let title = if id == "app" {
                    "Glass appearance"
                } else {
                    "Transparency"
                };
                let mut content =
                    stack(inner).child(ctrl.switch("appearance", title, inner, d.on, toggle));
                if id == "app" {
                    content = content
                        .child(ctrl.glass_segments(
                            "section",
                            &["Focus", "Music", "Sleep"],
                            inner,
                            d.selected,
                            select,
                        ))
                        .child(ctrl.slider(
                            "sound",
                            "Volume",
                            inner,
                            d.value,
                            Track::Volume,
                            0.,
                            set_value,
                        ));
                } else {
                    content = content.child(g.button(
                        "sample",
                        if d.picked { "Following" } else { "Follow" },
                        inner,
                        Emphasis::Prominent,
                        |s: &mut Studio| s.demo.picked = !s.demo.picked,
                    ));
                }
                card(g, w, content)
            }
            "host" | "wallpaper" | "wallpaper-layer" => {
                let name = match id {
                    "host" => "Live backdrop",
                    "wallpaper" => "Wallpapers",
                    _ => "Photo position",
                };
                let slot = if id == "wallpaper-layer" {
                    ctrl.slider(
                        "photo",
                        "Photo position",
                        inner,
                        d.value,
                        Track::Standard,
                        0.,
                        set_value,
                    )
                } else if id == "wallpaper" {
                    ctrl.glass_segments(
                        "sky",
                        &["Sunset", "Dusk", "Night"],
                        inner,
                        d.selected,
                        select,
                    )
                } else {
                    g.button(
                        "shift",
                        if d.on { "Move left" } else { "Move right" },
                        inner,
                        Emphasis::Regular,
                        |s: &mut Studio| {
                            press(s);
                            s.demo.value = if s.demo.on { 1. } else { 0. };
                        },
                    )
                };
                titled(g, w, name, slot)
            }
            "portable" => {
                if d.selected == 0 {
                    g.reduced_transparency = true;
                }
                if d.selected == 1 {
                    g.quality = Quality::Frosted;
                }
                titled(
                    g,
                    w,
                    ["Solid surface", "Frosted surface", "Optical glass"][d.selected],
                    g.controls(&d.motion, |s: &mut Studio| &mut s.demo.motion)
                        .glass_segments(
                            "backdrop",
                            &["Solid", "Blur", "Lens"],
                            inner,
                            d.selected,
                            select,
                        ),
                )
            }
            "pane" => {
                let tag = if d.on {
                    "Pinned to notes"
                } else {
                    "Pin this note"
                };
                g.pressable(
                    g.material(
                        el().size(w.min(290.), 125.).center(),
                        30.,
                        Material::ClearLarge,
                    )
                    .role("button")
                    .label(tag)
                    .key("pin"),
                )
                .on_press(|s: &mut Studio, _: &mut Tx| press(s))
                .child(caption(g, tag).a11y_hidden())
            }
            "button" => {
                let text = if d.active {
                    "Saving…"
                } else if d.picked {
                    "Saved"
                } else {
                    d.description("Save changes")
                };
                g.button(
                    "save",
                    text,
                    inner.min(212.),
                    Emphasis::Prominent,
                    |s: &mut Studio| {
                        if !s.demo.active {
                            if s.demo.picked {
                                s.demo.picked = false;
                            } else {
                                s.demo.active = true;
                            }
                        }
                    },
                )
            }
            "icon" => {
                let glyph = [&ic::SUN, &ic::MOON, &ic::GLASS][d.selected];
                card(
                    g,
                    w,
                    stack(inner)
                        .child(icon(glyph, 54.).color(g.ink()).a11y_hidden())
                        .child(ctrl.glass_segments(
                            "icons",
                            &["Sun", "Moon", "Glass"],
                            inner,
                            d.selected,
                            select,
                        )),
                )
            }
            "icon-button" => g.icon_button(
                "like",
                if d.on { "Unsave" } else { "Save" },
                if d.on { &ic::CHECK } else { &ic::HEART },
                press,
            ),
            "badge" => {
                let mut button = g.icon_button(
                    "notifications",
                    if d.on {
                        "Mark as unread"
                    } else {
                        "Read messages"
                    },
                    &ic::BUBBLE,
                    press,
                );
                if !d.on {
                    button = button.child(g.badge("3").absolute(31., -4.));
                }
                button
            }
            "switch" => card(
                g,
                w,
                ctrl.switch(
                    "surround",
                    d.description("Spatial audio"),
                    inner,
                    d.on,
                    toggle,
                ),
            ),
            "slider" | "adaptive-slider" | "volume-slider" => {
                let (name, track, step) = match id {
                    "volume-slider" => ("Volume", Track::Volume, 0.),
                    "adaptive-slider" => ("Light", Track::Adaptive, 0.1),
                    _ => (d.description("Intensity"), Track::Standard, 0.),
                };
                titled(
                    g,
                    w,
                    &format!("{name}  {:.0}%", d.value * 100.),
                    ctrl.slider("level", name, inner, d.value, track, step, set_value),
                )
            }
            "stepper" => card(
                g,
                w,
                row()
                    .w(inner)
                    .center_y()
                    .child(caption(g, &format!("{} copies", d.count)).grow(1.))
                    .child(
                        g.stepper("copies", "Copies", d.count, 1..=9, |s: &mut Studio, n| {
                            s.demo.count = n
                        }),
                    ),
            ),
            "segments" => {
                ctrl.glass_segments("mode", &["Day", "Week", "Month"], w, d.selected, select)
            }
            "material" | "native" => {
                let title = if id == "native" {
                    "Listening room"
                } else {
                    "Sound settings"
                };
                let mut content = stack(inner)
                    .child(caption(g, title))
                    .child(ctrl.switch("wide", "Spatial audio", inner, d.on, toggle))
                    .child(ctrl.glass_segments(
                        "rooms",
                        &["Studio", "Hall", "Live"],
                        inner,
                        d.selected,
                        select,
                    ))
                    .child(ctrl.slider(
                        "sound",
                        "Volume",
                        inner,
                        d.value,
                        Track::Volume,
                        0.,
                        set_value,
                    ));
                if id == "native" {
                    content = content.child(g.button(
                        "apply",
                        if d.picked { "Applied" } else { "Apply preset" },
                        inner,
                        Emphasis::Prominent,
                        |s: &mut Studio| s.demo.picked = !s.demo.picked,
                    ));
                }
                card(g, w, content)
            }
            "toolbar" => {
                let buttons = [
                    ("Save", &ic::HEART),
                    ("Shuffle", &ic::SHUFFLE),
                    ("Edit", &ic::EDIT),
                    ("Share", &ic::MORE),
                ];
                g.toolbar(
                    w.min(228.),
                    buttons.iter().enumerate().map(|(i, (name, glyph))| {
                        g.icon_button(
                            name,
                            name,
                            if d.selected == i + 1 {
                                &ic::CHECK
                            } else {
                                glyph
                            },
                            move |s: &mut Studio| {
                                s.demo.selected = if s.demo.selected == i + 1 { 0 } else { i + 1 }
                            },
                        )
                    }),
                )
            }
            "page-control" => {
                let content = stack(inner)
                    .child(caption(g, PLACES[d.selected]))
                    .child(g.page_control("slides", 4, d.selected, select));
                card(g, w, content)
            }
            "calendar" | "month-year" | "date" | "time" | "date-time" | "timer" | "countdown"
            | "wheel" | "color-well" | "color" => self.pickers(g, w, height),
            "editor" | "search" | "swipe" | "reorder" | "message" | "progress" | "unavailable" => {
                self.lists(g, w)
            }
            "scaffold" | "list" | "refresh" => {
                // Match the responsive body and footer widths of scaffold_with_refresh.
                let [_, right, _, left] = cx.safe_area();
                let usable = (width - left - right - 36.).clamp(1., 550.);
                let shade = if g.dark {
                    Color::srgb(0x030b16)
                } else {
                    Color::srgb(0xf9fcff)
                };
                let backdrop = el()
                    .absolute(0., 0.)
                    .size(width, height)
                    .fill(shade.alpha(0.42))
                    .a11y_hidden();
                return base.child(backdrop).child(self.scaffold(g, cx, usable));
            }
            "alert" | "sheet" | "menu" | "menu-item" | "menu-separator" | "actions" | "popover"
            | "select" => return self.overlay(g, cx, base, centered, w),
            _ => unreachable!("only catalog scenes can be mounted"),
        };
        base.child(centered.child(body))
    }
}
