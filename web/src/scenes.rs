use super::*;
mod mobile;
pub(super) use mobile::{BackdropMotion, PAUSE, PLAY, STOPS, heading};

// Match the two states of the Android gallery's favorite button.
static FAVORITE: rune::Icon = rune::Icon {
    name: "ld-favorite-filled",
    view: 24.,
    body: r#"<path fill="currentColor" d="M12 22C8 19 1 13.5 1 8.4A6.2 6.2 0 0 1 12 4.5A6.2 6.2 0 0 1 23 8.4C23 13.5 16 19 12 22Z"/>"#,
};

static NOTIFICATIONS: rune::Icon = rune::Icon {
    name: "ld-notifications",
    view: 24.,
    body: r#"<path fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round" d="M5.5 9a6.5 6.5 0 1 1 13 0c0 5.5 2.5 5.3 2.5 7.4 0 1.3-2.6 1.6-9 1.6s-9-.3-9-1.6c0-2.1 2.5-1.9 2.5-7.4ZM10 20.5a2.6 2.6 0 0 0 4 0"/>"#,
};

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
        if d.mobile {
            // Native gallery pages begin at the same inset on each phone.
            // Keep controls centered on compact hosts and avoid a moving
            // search field or reply target as more rows become visible.
            if let Some(places) = d.places.as_deref() {
                return base.child(self.places_screen(g, cx, w, places));
            }
            let panel = match id {
                "editor" | "swipe" | "reorder" | "message" | "progress" | "unavailable" => {
                    Some(self.lists(g, w))
                }
                "list" => Some(self.mobile_tracks(g, w, Some((height - 20.).clamp(140., 364.)))),
                _ => self.mobile_example(g, w, height),
            };
            if let Some(panel) = panel {
                let page = matches!(
                    id,
                    "editor"
                        | "swipe"
                        | "reorder"
                        | "message"
                        | "progress"
                        | "unavailable"
                        | "native"
                        | "page-control"
                );
                let frame = if page && height >= 610. {
                    col()
                        .absolute(0., (height * 0.156).min(148.))
                        .w(width)
                        .items_center()
                } else {
                    centered
                };
                return base.child(frame.child(panel));
            }
        }
        let body = match id {
            "dock" | "tab-host" => {
                let dw = (width - 28.).clamp(180., 460.);
                // The spacing and hit targets belong to layout. Merge changes
                // the shared contour in the gap, never the width of a tab.
                let gap = 12.;
                let has_search = dw >= 4. * 44. + 12. + gap + 58.;
                let mut dock = g;
                let joined = has_search && dock.web.is_some_and(|m| m.samples_rail(g));
                if joined && let Some(m) = &mut dock.web {
                    m.search_gap = Some(gap);
                }
                let rail = dw - if has_search { 58. + gap } else { 0. };
                // Leave the close target under the pointer. On short hosts
                // the results scroll above the dock, clear of the keyboard.
                let height = (height - cx.keyboard_inset()).max(1.);
                let x = (width - dw) * 0.5;
                let y = if id == "dock" && height > 600. && height > width * 1.25 {
                    (height - 62.) * 0.5
                } else {
                    (height - 62. - (height * 0.095).clamp(16., 56.)).max(0.)
                };
                let mut area = base;
                if d.on {
                    area = area.on_escape(|s: &mut Studio, tx| {
                        s.demo.on = false;
                        tx.blur();
                        tx.focus("search-open", false);
                    });
                }
                if id == "tab-host" || d.on {
                    let title = [
                        "Explore the lake",
                        "Now playing",
                        "Saved places",
                        "All recordings",
                    ][d.tabs.selected()];
                    let slot = if d.on {
                        self.search_panel(g, w, (y - 24.).max(0.))
                    } else {
                        self.playlist(g, w, title, d.tabs.selected())
                    };
                    area = area.child(col().absolute(0., 0.).size(width, y).center().child(slot));
                }
                let bar = dock.tab_bar(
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
                    let button = el().size(58., 58.).center();
                    let button = if joined {
                        button
                    } else {
                        g.control_surface(button, 29., None)
                    };
                    line = line.child(
                        g.pressable(button.key("search-open").role("button").label(desc))
                            .on_press(|s: &mut Studio, tx: &mut Tx| {
                                press(s);
                                if s.demo.on {
                                    tx.focus("filter", false);
                                } else {
                                    tx.blur();
                                }
                            })
                            .child(icon(search, 24.).color(g.ink()).a11y_hidden()),
                    );
                }
                return area.child(line.absolute(x, y));
            }
            "app" | "theme" => {
                let title = if id == "app" {
                    "Dark mode"
                } else {
                    "Reduce transparency"
                };
                card(g, w, ctrl.switch("appearance", title, inner, d.on, toggle))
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
                    if d.mobile {
                        "Pinned"
                    } else {
                        "Pinned to notes"
                    }
                } else {
                    "Pin this note"
                };
                g.pressable(
                    g.material(
                        if d.mobile {
                            el().size(w, 144.).center()
                        } else {
                            el().size(w.min(290.), 125.).center()
                        },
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
                    d.description(if d.mobile {
                        "Save draft"
                    } else {
                        "Save changes"
                    })
                };
                let width = inner.min(if d.mobile { 210. } else { 212. });
                let button = g.button(
                    "save",
                    text,
                    width,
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
                );
                // Keep the same focus target and the same label position
                // while the progress indicator resolves to a checkmark.
                if width < 164. || !(d.active || d.picked) {
                    button
                } else {
                    let mark = if d.active {
                        ld::rune_kit::Loader::new()
                            .paused(g.reduced_motion)
                            .size(18.)
                            .color(Color::WHITE)
                            .essential(false)
                            .build(&g.kit())
                    } else {
                        icon(&ic::CHECK, 18.).color(Color::WHITE)
                    };
                    let offset = if d.active { 55. } else { 43. };
                    let x = width * 0.5 + if g.rtl { offset } else { -offset };
                    button.child(mark.absolute(x - 9., 16.).a11y_hidden())
                }
            }
            "icon" => {
                let (glyph, text) = [
                    (&ic::SUN, "Sun"),
                    (&ic::MOON, "Moon"),
                    (&ic::GLASS, "Glass"),
                ][d.selected];
                g.pressable(
                    g.control_surface(row().w(inner.min(184.)).h(58.).center().gap(9.), 29., None)
                        .key("labeled-icon")
                        .role("button")
                        .label(format!("{text}, next icon")),
                )
                .on_press(|s: &mut Studio, _: &mut Tx| s.demo.selected = (s.demo.selected + 1) % 3)
                .child(icon(glyph, 23.).color(g.ink()).a11y_hidden())
                .child(caption(g, text).a11y_hidden())
            }
            "icon-button" => g.icon_button(
                "like",
                if d.on { "Unsave" } else { "Save" },
                if d.on { &FAVORITE } else { &ic::HEART },
                press,
            ),
            "badge" => {
                let mut button = g.icon_button(
                    "notifications",
                    if d.on {
                        "Mark as unread"
                    } else {
                        "Read notifications"
                    },
                    &NOTIFICATIONS,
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
                    _ => (d.description("Brightness"), Track::Standard, 0.),
                };
                let inner = if d.mobile { w - 48. } else { inner };
                let slider = ctrl.slider("level", name, inner, d.value, track, step, set_value);
                if id == "volume-slider" {
                    card(g, w, slider)
                } else {
                    card(
                        g,
                        w,
                        stack(inner)
                            .child(caption(g, &format!("{name}  {:.0}%", d.value * 100.)).w(inner))
                            .child(slider),
                    )
                }
            }
            "stepper" => card(
                g,
                w,
                row()
                    .w(inner)
                    .center_y()
                    .child(caption(g, &format!("Copies  {}", d.count)).grow(1.))
                    .child(g.stepper(
                        "copies",
                        "Copies",
                        d.count,
                        1..=if d.mobile { 12 } else { 9 },
                        |s: &mut Studio, n| s.demo.count = n,
                    )),
            ),
            "segments" => {
                ctrl.glass_segments("mode", &["Day", "Week", "Month"], w, d.selected, select)
            }
            "material" | "native" => {
                let title = if id == "native" {
                    "Soundscape"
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
            "date-time" if d.selected != 2 => {
                let room = (width - 18.).clamp(w, 384.);
                self.pickers(g, room, height)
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
