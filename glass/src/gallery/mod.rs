//! Interactive sample. All content is synthetic. The gallery also runs headlessly.
mod art;
mod bridge;
mod catalog;
mod materials;
mod picker_catalog;
use crate::{
    Emphasis, Glass, GlassCompositor, Material, Quality, Track,
    inputs::Field,
    label,
    navigation::{Navigation, PageState, Tab, TabState},
    overlays::{Bounds, Detent, MenuItem, Presentation, SheetState},
    symbols as ic,
};
use rune::{App, AppSpec, Color, Cx, El, Phase, ScrollSpec, TextEdit, Tx, col, el, icon, row};
use rune_kit::{
    DatePickerState, DateValue, Hsv, SortableItem, SortableState, SwipeAction, SwipeActions,
    SwipeState, TimeValue, TimeWheelState, WheelOption, WheelPickerState,
};
use std::time::Duration;

const TABS: [Tab; 5] = [
    Tab {
        label: "Glass",
        icon: &ic::GLASS,
    },
    Tab {
        label: "Controls",
        icon: &ic::STUDIO,
    },
    Tab {
        label: "Lists",
        icon: &ic::LIST,
    },
    Tab {
        label: "Pickers",
        icon: &ic::PICK,
    },
    Tab {
        label: "Layers",
        icon: &ic::LAYERS,
    },
];
const SKIES: [&str; 3] = ["Sunrise", "Lagoon", "Twilight"];

#[derive(Clone, Copy, Debug, PartialEq)]
enum Popup {
    Alert,
    Menu,
    Submenu,
    Popover,
    Tooltip,
    Reactions(bool),
    Action,
    Edit,
}

#[derive(Clone, Copy)]
enum Calibration {
    Grid,
    #[cfg(not(target_os = "android"))]
    LargePanes,
}

pub struct Studio {
    custom: Option<bridge::Scene>,
    detached: bridge::Scene,
    glass: Glass,
    adaptive: bool,
    lagoon: art::Lagoon,
    recommendation: std::rc::Rc<std::cell::Cell<Quality>>,
    appearance: Option<bool>,
    chrome: Option<rune::ColorScheme>,
    page: PageState,
    tabs: TabState,
    detail: Navigation,
    catalog: catalog::Catalog,
    sky: usize,
    wallpaper: usize,
    regular_size: usize,
    calibration: Option<Calibration>,
    #[cfg(not(target_os = "android"))]
    export_wallpaper: bool,
    shift: f32,
    lens: [f32; 2],
    light: f32,
    volume: f32,
    intensity: f32,
    bands: i32,
    saved: bool,
    hosted_pickers: bool,
    picker: usize,
    time: TimeWheelState,
    date: DatePickerState,
    wheel_date: rune_kit::DateWheelState,
    last_date: DateValue,
    wheel: WheelPickerState,
    options: Vec<WheelOption<usize>>,
    color: Hsv,
    sort: SortableState,
    swipe: SwipeState<usize>,
    rows: Vec<&'static str>,
    search: TextEdit,
    name: TextEdit,
    draft: TextEdit,
    sheet: SheetState,
    popup: Option<Popup>,
    modal: Presentation,
    reaction: Option<usize>,
    refreshed: u32,
    motion: crate::ControlMotion,
    system_reduced: std::cell::Cell<bool>,
    last: Option<f64>,
}

impl Default for Studio {
    fn default() -> Self {
        let initial_date = picker_catalog::initial_date(std::time::SystemTime::now());
        Self {
            custom: None,
            detached: Default::default(),
            glass: Glass::default(),
            adaptive: cfg!(target_os = "android"),
            lagoon: Default::default(),
            recommendation: Default::default(),
            appearance: None,
            chrome: None,
            page: PageState::default(),
            tabs: TabState::default(),
            detail: Navigation::default(),
            catalog: Default::default(),
            sky: 1,
            wallpaper: 0,
            regular_size: 2,
            calibration: None,
            #[cfg(not(target_os = "android"))]
            export_wallpaper: false,
            shift: 0.,
            lens: [0.66, 0.33],
            light: 0.56,
            volume: 0.45,
            intensity: 0.5,
            bands: 16,
            saved: false,
            hosted_pickers: false,
            picker: 1,
            time: TimeWheelState::new(TimeValue::hm(8, 30).unwrap()),
            date: DatePickerState::new(Some(initial_date)),
            wheel_date: rune_kit::DateWheelState::new(initial_date),
            last_date: initial_date,
            wheel: WheelPickerState::at(1),
            options: ["Still", "Gentle", "Rolling", "Open ocean", "Storm"]
                .iter()
                .enumerate()
                .map(|(i, t)| WheelOption::new(i, *t))
                .collect(),
            color: Hsv::from_srgb8([0, 115, 255]),
            sort: SortableState::new(),
            swipe: SwipeState::new(),
            rows: vec!["North shore", "Quiet bay", "Last light"],
            search: TextEdit::new(""),
            name: TextEdit::new("Blue hour"),
            draft: TextEdit::new("Blue hour"),
            sheet: SheetState::default(),
            popup: None,
            modal: Presentation::default(),
            reaction: None,
            refreshed: 0,
            motion: Default::default(),
            system_reduced: Default::default(),
            last: None,
        }
    }
}
impl Studio {
    /// Users compare refraction on these samples. Under load, drop the extra
    /// passes on surrounding controls first. Explicit quality overrides and
    /// reduced transparency still apply to the whole screen.
    fn sample_glass(&self, mut g: Glass) -> Glass {
        if self.adaptive && g.quality == Quality::Frosted {
            g.quality = Quality::Balanced;
        }
        g
    }

    fn open(&mut self, p: Popup) {
        if p == Popup::Edit {
            self.draft.replace_text(self.name.text.clone());
        }
        self.popup = Some(p);
        self.modal.set(true);
    }
    fn close(&mut self) {
        self.modal.set(false);
    }
    fn select(&mut self, page: usize) {
        self.tabs.select(page);
        self.page = PageState::default();
    }
    // Update the other control only on a selection change. Writing the same
    // date each frame would undo calendar browsing and wheel momentum.
    fn sync_pickers(&mut self) -> bool {
        let wheel = self.wheel_date.value();
        if wheel != self.last_date {
            self.date.set_selected(Some(wheel));
            self.last_date = wheel;
            return true;
        }
        if let Some(selected) = self.date.selected().filter(|d| *d != self.last_date) {
            self.last_date = self.wheel_date.set_value(
                selected,
                DateValue::new(1900, 1, 1).unwrap(),
                DateValue::new(2100, 12, 31).unwrap(),
                false,
            );
            if self.last_date != selected {
                self.date.set_selected(Some(self.last_date));
            }
            return true;
        }
        false
    }
    fn poll(&mut self, now: f64, tx: &mut Tx) -> bool {
        // An idle poll can be seconds old on the first input after sleep.
        // Start newly armed springs with a fresh clock instead of snapping them to rest.
        let dt = self
            .last
            .replace(now)
            .map_or(0., |before| (now - before).clamp(0., 0.1));
        let mut updated = bridge::poll(self, dt, tx);
        let scheme = if let Some(scene) = &self.custom {
            scene.chrome()
        } else if self.tabs.selected() == 0
            && self.wallpaper == 3
            && !self.detail.mounted()
            && !self.catalog.navigation.mounted()
        {
            rune::ColorScheme::Dark
        } else {
            match self.appearance {
                Some(true) => rune::ColorScheme::Dark,
                Some(false) => rune::ColorScheme::Light,
                None => rune::ColorScheme::System,
            }
        };
        if self.chrome != Some(scheme) {
            self.chrome = Some(scheme);
            tx.set_color_scheme(scheme);
        }
        let reduced = self.system_reduced.get()
            || self
                .custom
                .as_ref()
                .map_or(self.glass.reduced_motion, bridge::Scene::reduces_motion);
        if self.motion.tick(dt, reduced) {
            updated = true;
            tx.wake_after(Duration::ZERO);
        }
        if self.custom.is_some() {
            if !updated {
                self.last = None;
            }
            return updated;
        }

        let mut changed = updated | self.sync_pickers() | self.tabs.tick(dt, reduced);
        changed |= self.sheet.tick(dt, reduced);
        changed |= self.detail.tick(dt, reduced);
        changed |= self.catalog.tick(dt, reduced);
        changed |= self.modal.tick(dt, reduced);
        if !self.modal.mounted() {
            self.popup = None;
        }
        if changed {
            tx.wake_after(Duration::ZERO);
        } else {
            self.last = None;
        }
        changed
    }
    fn controls(&self, g: Glass) -> crate::Controls<'_, Self> {
        g.controls(&self.motion, |s: &mut Studio| &mut s.motion)
    }
}
fn panel(g: Glass, w: f32, content: El) -> El {
    g.grouped(col().w(w).py(12.).items_center(), 26.)
        .child(content)
}
fn pair(g: Glass, w: f32, title: &str, right: El) -> El {
    if g.text_scale > 1.28 {
        return col()
            .w(w)
            .gap(8.)
            .child(g.text(title, crate::TextRole::Body).w(w).wrap())
            .child(right);
    }
    row()
        .w(w)
        .center_y()
        .child(g.content_label(title, 16., 510., g.ink()).grow(1.).wrap())
        .child(right)
}
fn studio(s: &Studio, g: Glass, w: f32) -> El {
    let inner = w - 36.;
    let settings = col()
        .w(inner)
        .child(pair(
            g,
            inner,
            "Sun position",
            g.value_pill(&format!("{}%", (100. * s.light).round() as i32)),
        ))
        .child(s.controls(g).slider(
            "light",
            "Sun position",
            inner,
            s.light,
            Track::Standard,
            0.,
            |s: &mut Studio, v, _| s.light = v,
        ))
        .child(pair(
            g,
            inner,
            "Reflections",
            g.stepper(
                "bands",
                "reflections",
                s.bands,
                2..=32,
                |s: &mut Studio, n| s.bands = n,
            ),
        ))
        .child(
            s.controls(g)
                .switch("save", "Favorite", inner, s.saved, |s: &mut Studio, v| {
                    s.saved = v
                }),
        );
    col()
        .w(w)
        .gap(14.)
        .child(art::scene(s, g, w))
        .child(
            s.controls(g)
                .segments("sky", &SKIES, w, s.sky, |s: &mut Studio, n| s.sky = n),
        )
        .child(panel(g, w, settings))
        .child(
            row()
                .gap(10.)
                .child(g.button(
                    "tune",
                    "Fine tune",
                    (w - 10.) * 0.5,
                    Emphasis::Regular,
                    |s: &mut Studio| s.sheet.show(Detent::Medium),
                ))
                .child(g.button(
                    "open-detail",
                    "Appearance",
                    (w - 10.) * 0.5,
                    Emphasis::Prominent,
                    |s: &mut Studio| s.detail.push(),
                )),
        )
        .child(g.section_title("Volume"))
        .child(s.controls(g).slider(
            "volume",
            "Volume",
            w,
            s.volume,
            Track::Volume,
            0.,
            |s: &mut Studio, v, _| s.volume = v,
        ))
        .child(g.section_title("Intensity"))
        .child(s.controls(g).adaptive_slider(
            "intensity",
            "Intensity",
            w,
            s.intensity,
            ["Soft", "Automatic", "Strong"],
            true,
            |s: &mut Studio, v, _| s.intensity = v,
        ))
}
fn lists(s: &Studio, g: Glass, w: f32) -> El {
    let needle = s.search.text.trim().to_lowercase();
    let mut group = Vec::new();
    for (id, name) in ["Sunrise", "Lagoon", "Twilight"].into_iter().enumerate() {
        if !name.to_lowercase().contains(&needle) {
            continue;
        }
        let body = g
            .list_row(
                &format!("scene-{id}"),
                w,
                name,
                if s.sky == id { "Selected" } else { "Set scene" },
                move |s: &mut Studio| {
                    s.sky = id;
                    s.select(1);
                },
            )
            .fill(g.body());
        let actions = SwipeActions::new()
            .leading(SwipeAction::new("apply", "Apply").on_trigger_tx(
                crate::feedback::swipe_action(move |s: &mut Studio| {
                    s.sky = id;
                    s.select(1);
                }),
            ))
            .trailing(SwipeAction::new("fav", "Favorite").on_trigger_tx(
                crate::feedback::swipe_action(move |s: &mut Studio| {
                    s.sky = id;
                    s.saved = true;
                }),
            ));
        group.push(g.swipe_row(
            &format!("swipe-{id}"),
            id,
            name,
            body,
            &s.swipe,
            |s: &mut Studio| &mut s.swipe,
            actions,
        ));
    }
    let items = s.rows.iter().map(|name| {
        SortableItem::new(
            *name,
            *name,
            row()
                .w_full()
                .h(54.)
                .center_y()
                .child(g.content_label(*name, 16., 480., g.ink()).grow(1.))
                .child(icon(&ic::GRIP, 21.).color(g.muted())),
        )
    });
    let ordering = g.reorderable(
        "order",
        "Saved order",
        items,
        &s.sort,
        |s: &mut Studio| &mut s.sort,
        |s: &mut Studio, a, b| {
            let item = s.rows.remove(a);
            s.rows.insert(b, item);
        },
    );
    let results = if group.is_empty() {
        g.unavailable(
            "No matching scenes",
            "Try a different name.",
            "Clear search",
            |s: &mut Studio| s.search.replace_text(""),
        )
    } else {
        g.group("scenes", w, group).clip_rounded(24.)
    };
    let mut list = col()
        .w(w)
        .gap(14.)
        .child(g.field(
            "search",
            "Search scenes",
            w,
            Field::Search,
            &s.search,
            |s: &mut Studio| &mut s.search,
        ))
        .child(results)
        .child(g.footnote("Swipe a scene to apply or favorite it.", w))
        .child(pair(
            g,
            w,
            "Drag to reorder",
            g.badge(&s.rows.len().to_string()),
        ))
        .child(panel(g, w, col().w(w - 32.).child(ordering)))
        .child(g.section_title("Conversation"))
        .child(g.message(
            "incoming",
            w,
            "Which light do you prefer?",
            false,
            true,
            |s: &mut Studio| s.open(Popup::Reactions(false)),
        ))
        .child(
            g.message("outgoing", w, SKIES[s.sky], true, true, |s: &mut Studio| {
                s.open(Popup::Reactions(true))
            }),
        );
    if let Some(i) = s.reaction {
        list = list.child(g.value_pill(REACTIONS[i].1));
    }
    list
}
fn pickers(s: &Studio, g: Glass, w: f32) -> El {
    if s.hosted_pickers {
        return picker_catalog::page(g, w);
    }
    let picker = g.picker(
        "waves",
        "Water",
        w - 24.,
        &s.options,
        s.picker,
        &s.wheel,
        |s: &mut Studio| &mut s.wheel,
        |s: &mut Studio, i| s.picker = i,
    );
    col()
        .w(w)
        .gap(14.)
        .child(pair(
            g,
            w,
            "Water",
            g.value_pill(&s.options[s.picker].label),
        ))
        .child(panel(g, w, picker))
        .child(pair(
            g,
            w,
            "Accent",
            g.color_well("color", "Accent", s.color, |s: &mut Studio| {
                s.open(Popup::Popover)
            }),
        ))
        .child(panel(
            g,
            w,
            g.color_picker(
                "spectrum",
                "Accent",
                w - 36.,
                s.color,
                |s: &mut Studio, c| s.color = c,
            ),
        ))
        .child(g.section_title("Calendar"))
        .child(g.calendar("date", "Date", w, &s.date, |s: &mut Studio| &mut s.date))
        .child(g.section_title("Date wheels"))
        .child(panel(
            g,
            w,
            g.date_wheel(
                "wheel-date",
                "Wheel date",
                &s.wheel_date,
                |s: &mut Studio| &mut s.wheel_date,
            ),
        ))
        .child(g.section_title("Time"))
        .child(panel(
            g,
            w,
            g.time_wheel("time", "Time", &s.time, true, |s: &mut Studio| &mut s.time),
        ))
}
fn layers(s: &Studio, g: Glass, w: f32) -> El {
    let rows = [
        ("Menu", Popup::Menu),
        ("Alert", Popup::Alert),
        ("Action sheet", Popup::Action),
        ("Popover", Popup::Popover),
        ("Tooltip", Popup::Tooltip),
    ];
    let rows = rows
        .into_iter()
        .map(|(title, p)| g.list_row(title, w, title, "", move |s: &mut Studio| s.open(p)));
    col()
        .w(w)
        .gap(15.)
        .child(g.group("present", w, rows))
        .child(g.button(
            "show-sheet",
            "Show bottom sheet",
            w,
            Emphasis::Prominent,
            |s: &mut Studio| s.sheet.show(Detent::Medium),
        ))
        .child(g.section_title("Preferences"))
        .child(g.group(
            "preferences",
            w,
            [
                g.list_row(
                    "name",
                    w,
                    "Collection name",
                    &s.name.text,
                    |s: &mut Studio| s.open(Popup::Edit),
                ),
                g.list_row(
                    "preferences-link",
                    w,
                    "Appearance",
                    "Motion, transparency and direction",
                    |s: &mut Studio| s.detail.push(),
                ),
            ],
        ))
        .child(g.section_title("Page control"))
        .child(g.page_control("pages", 3, s.sky, |s: &mut Studio, i| s.sky = i))
        .child(g.footnote(SKIES[s.sky], w))
}
const REACTIONS: [(&str, &str); 4] = [
    ("♥", "Love"),
    ("+", "Agree"),
    ("!", "Surprised"),
    ("?", "Question"),
];

fn settings(s: &Studio, g: Glass, w: f32) -> El {
    let inner = w - 32.;
    let k = if s.adaptive {
        3
    } else {
        match s.glass.quality {
            Quality::Frosted => 0,
            Quality::Balanced => 1,
            Quality::Full => 2,
        }
    };
    let toggles = col()
        .w(inner)
        .child(
            s.controls(g)
                .switch("dark", "Dark mode", inner, g.dark, |s: &mut Studio, v| {
                    s.appearance = Some(v)
                }),
        )
        .child(s.controls(g).switch(
            "reduce",
            "Reduce motion",
            inner,
            g.reduced_motion,
            |s: &mut Studio, v| s.glass.reduced_motion = v,
        ))
        .child(s.controls(g).switch(
            "solid",
            "Reduce transparency",
            inner,
            g.reduced_transparency,
            |s: &mut Studio, v| s.glass.reduced_transparency = v,
        ))
        .child(
            s.controls(g)
                .switch("rtl", "Right to left", inner, g.rtl, |s: &mut Studio, v| {
                    s.glass.rtl = v
                }),
        );
    col()
        .w(w)
        .gap(16.)
        .child(g.section_title("Glass quality"))
        .child(s.controls(g).segments(
            "quality",
            &["Frosted", "Balanced", "Full", "Auto"],
            w,
            k,
            |s: &mut Studio, i| {
                s.adaptive = i == 3;
                if !s.adaptive {
                    s.glass.quality = [Quality::Frosted, Quality::Balanced, Quality::Full][i];
                }
            },
        ))
        .child(g.footnote(
            [
                "Blur and tint without lens distortion.",
                "Refraction on floating controls, blur on panels.",
                "Refraction on controls and panels.",
                match g.quality {
                    Quality::Frosted => "Frosted while rendering is under load.",
                    Quality::Balanced => "Balanced while measuring frame times.",
                    Quality::Full => "Full detail while frame times are low.",
                },
            ][k],
            w,
        ))
        .child(panel(g, w, toggles))
        .child(g.section_title("Preview"))
        .child(art::scene(s, g, w))
}
fn popup(s: &Studio, g: Glass, b: Bounds, kind: Popup, cx: &Cx<Studio>) -> El {
    let anchor = match kind {
        Popup::Menu | Popup::Submenu => b.anchor(cx, "Menu"),
        Popup::Tooltip => b.anchor(cx, "Tooltip"),
        Popup::Popover => b.anchor(
            cx,
            if s.tabs.selected() == 3 {
                "color"
            } else {
                "Popover"
            },
        ),
        Popup::Reactions(outgoing) => b.anchor(cx, if outgoing { "outgoing" } else { "incoming" }),
        _ => {
            let [x, y] = b.center();
            [x, y, 0., 0.]
        }
    };
    let p = s.modal.progress();
    let close = |s: &mut Studio| s.close();
    match kind {
        Popup::Alert => g.alert(
            b,
            p,
            "Reset scene?",
            "Light, reflections and volume will return to their starting values.",
            "Reset",
            "Cancel",
            |s: &mut Studio, ok| {
                if ok {
                    s.light = 0.56;
                    s.bands = 16;
                    s.volume = 0.45;
                    s.intensity = 0.5;
                }
                s.close();
            },
        ),
        Popup::Menu => g.menu_items(
            "menu",
            b,
            anchor,
            p,
            &[
                MenuItem::new("Choose scene").icon(&ic::LAYERS).submenu(),
                MenuItem::new("Rename collection").icon(&ic::EDIT),
                MenuItem::new("Reset scene")
                    .icon(&ic::RESET)
                    .destructive()
                    .separated(),
            ],
            |s: &mut Studio, i| match i {
                Some(0) => s.open(Popup::Submenu),
                Some(1) => s.open(Popup::Edit),
                Some(2) => s.open(Popup::Alert),
                _ => s.close(),
            },
        ),
        Popup::Submenu => g.menu_items(
            "scenes",
            b,
            anchor,
            p,
            &[
                MenuItem::new("Back").icon(if g.rtl { &ic::NEXT } else { &ic::BACK }),
                MenuItem::new(SKIES[0]).checked(s.sky == 0).separated(),
                MenuItem::new(SKIES[1]).checked(s.sky == 1),
                MenuItem::new(SKIES[2]).checked(s.sky == 2),
            ],
            |s: &mut Studio, i| match i {
                Some(0) => s.open(Popup::Menu),
                Some(i) => {
                    s.sky = i - 1;
                    s.close();
                    s.select(1);
                }
                None => s.close(),
            },
        ),
        Popup::Tooltip => g.popover(
            b,
            anchor,
            [260., 72.],
            "Tip",
            label("Drag the lens over the sun.", 15., 550., g.ink()),
            close,
        ),
        Popup::Popover => picker_catalog::color_editor(s, g, b, anchor),
        Popup::Reactions(_) => g.popover(
            b,
            anchor,
            [228., 64.],
            "React",
            g.reactions(&REACTIONS, |s: &mut Studio, i| {
                s.reaction = Some(i);
                s.close();
            }),
            close,
        ),
        Popup::Edit => {
            let w = (b.width - 40.).min(330.);
            let good = valid_name(&s.draft.text);
            let mut content = col()
                .w(w - 32.)
                .items_center()
                .gap(12.)
                .child(label("Collection name", 18., 650., g.ink()))
                .child(g.field(
                    "collection",
                    "Name",
                    w - 32.,
                    if good { Field::Text } else { Field::Invalid },
                    &s.draft,
                    |s: &mut Studio| &mut s.draft,
                ));
            if !good {
                content = content.child(label("Use 1 to 24 characters", 14., 500., g.ink()));
            }
            let buttons = row()
                .gap(8.)
                .child(g.button(
                    "cancel",
                    "Cancel",
                    (w - 40.) * 0.5,
                    Emphasis::Regular,
                    close,
                ))
                .child(g.button(
                    "save-name",
                    "Save",
                    (w - 40.) * 0.5,
                    Emphasis::Prominent,
                    |s: &mut Studio| {
                        if valid_name(&s.draft.text) {
                            s.name.replace_text(s.draft.text.trim());
                            s.close();
                        }
                    },
                ));
            g.popover(
                b,
                anchor,
                [w, 226.],
                "Collection name",
                content.child(buttons),
                close,
            )
        }
        Popup::Action => {
            let mut actions = col().gap(6.);
            let w = b.sheet_width();
            for (i, name) in SKIES.iter().enumerate() {
                actions = actions.child(g.button(
                    &format!("choose-{i}"),
                    name,
                    w - 32.,
                    Emphasis::Regular,
                    move |s: &mut Studio| {
                        s.sky = i;
                        s.select(1);
                        s.close();
                    },
                ));
            }
            actions =
                actions.child(g.button("cancel", "Cancel", w - 32., Emphasis::Prominent, close));
            g.popover(
                b,
                [anchor[0], b.y + b.height],
                [w, 252.],
                "Choose scene",
                actions,
                close,
            )
        }
    }
}
fn valid_name(value: &str) -> bool {
    (1..=24).contains(&value.trim().chars().count())
}

fn view(s: &Studio, cx: &mut Cx<Studio>) -> El {
    s.system_reduced.set(cx.system_reduced_motion());
    if let Some(scene) = &s.custom {
        return scene.view(cx, &s.motion, s.recommendation.get(), &s.lagoon);
    }
    let mut g = s.glass;
    if s.adaptive {
        g.quality = s.recommendation.get();
    }
    g.dark = s.appearance.unwrap_or_else(|| bridge::system_dark(cx));
    g.text_scale = cx.system_text_scale();
    g.reduced_motion |= cx.system_reduced_motion();
    g.reduced_transparency |= cx.system_reduced_transparency() || cx.system_increased_contrast();
    cx.reduced_motion(g.reduced_motion);
    cx.press_on_return();
    let (width, height) = cx.window_size();
    let b = Bounds::from_window(cx);
    let w = (b.width - 36.).clamp(1., 550.);
    if let Some(scene) = s.calibration {
        return match scene {
            Calibration::Grid => art::grid(width, height, g),
            #[cfg(not(target_os = "android"))]
            Calibration::LargePanes => art::large_panes(width, height, g),
        };
    }
    #[cfg(not(target_os = "android"))]
    if s.export_wallpaper {
        return art::wallpaper(width, height, g, s);
    }
    if s.catalog.standalone {
        return catalog::example(s, g, b, (width, height));
    }
    let idx = s.tabs.selected();
    let mut root = if idx == 0 {
        art::wallpaper(width, height, g, s)
    } else {
        el().size(width, height).fill(g.grouped_background())
    };
    let bar = g.tab_bar_badged(
        "tabs",
        w,
        &TABS,
        &["", "", if s.saved { "1" } else { "" }],
        &s.tabs,
        |s: &mut Studio| &mut s.tabs,
        |s: &mut Studio, i| s.select(i),
    );
    let mut page = if idx == 0 {
        materials::page(s, g, b, (width, height), w, bar)
    } else {
        let body = match idx {
            1 => studio(s, g, w),
            2 => lists(s, g, w),
            3 => pickers(s, g, w),
            _ => layers(s, g, w),
        };
        g.scaffold_with_refresh(
            cx,
            &format!("page-{idx}"),
            TABS[idx].label,
            &s.page,
            |s: &mut Studio| &mut s.page,
            (!(idx == 3 && s.hosted_pickers)).then_some(("Pull to refresh", false)),
            |s: &mut Studio| {
                s.refreshed += 1;
                s.sky = (s.sky + 1) % 3;
            },
            body,
            Some(bar),
        )
    };
    if s.page.collapse < 0.2 {
        page = page.child(
            g.icon_button(
                "theme",
                "Change appearance",
                if g.dark { &ic::SUN } else { &ic::MOON },
                move |s: &mut Studio| s.appearance = Some(!g.dark),
            )
            .absolute(b.x + (b.width + w) * 0.5 - 48., b.y + 9.),
        );
    }
    if s.detail.mounted() {
        let detail = el().size(width, height).fill(g.grouped_background()).child(
            col()
                .absolute(b.x + (b.width - w) * 0.5, b.y)
                .size(w, b.height)
                .scroll(ScrollSpec::default())
                .pt(16.)
                .gap(22.)
                .pb(32.)
                .child(
                    row()
                        .gap(14.)
                        .center_y()
                        .child(g.icon_button("back", "Back", &ic::BACK, |s: &mut Studio| {
                            s.detail.pop()
                        }))
                        .child(
                            g.content_label("Appearance", 26., 700., g.ink())
                                .max_w((w - 64.).max(1.))
                                .wrap(),
                        ),
                )
                .child(settings(s, g, w)),
        );
        page = g.navigation(
            (width, height),
            &s.detail,
            |s: &mut Studio| &mut s.detail,
            page,
            detail,
        );
    }
    page = catalog::present(s, g, b, (width, height), page);
    root = root.child(page);
    if s.sheet.mounted() {
        let w = b.sheet_width() - 32.;
        let inner = w - 32.;
        let rail = col()
            .w(inner)
            .gap(2.)
            .child(pair(
                g,
                inner,
                "Sun position",
                g.value_pill(&format!("{:.0}%", s.light * 100.)),
            ))
            .child(s.controls(g).slider(
                "sheet-light",
                "Sun position",
                inner,
                s.light,
                Track::Standard,
                0.,
                |s: &mut Studio, v, _| s.light = v,
            ))
            .child(el().w(inner).h(0.5).fill(g.ink().alpha(0.13)))
            .child(s.controls(g).switch(
                "sheet-save",
                "Favorite",
                inner,
                s.saved,
                |s: &mut Studio, v| s.saved = v,
            ));
        let mut content = col()
            .w(w)
            .gap(14.)
            .pt(6.)
            .pb(18.)
            .child(
                s.controls(g)
                    .segments("sheet-sky", &SKIES, w, s.sky, |s: &mut Studio, i| s.sky = i),
            )
            .child(
                col()
                    .w(w)
                    .items_center()
                    .py(12.)
                    .radius(24.)
                    .fill(g.ink().alpha(0.052))
                    .child(rail),
            );
        if s.sheet.fraction() > 0.6 {
            let reveal = ((s.sheet.fraction() - 0.6) * 4.).clamp(0., 1.);
            content = content.child(art::scene(s, g, w).opacity(reveal));
        }
        let apply = g.button(
            "finish",
            "Apply scene",
            w,
            Emphasis::Prominent,
            |s: &mut Studio| {
                s.wallpaper = 2;
                s.select(0);
                s.sheet.dismiss();
            },
        );
        root = root.child(g.bottom_sheet_with_footer(
            "sheet",
            "Fine tune",
            b,
            &s.sheet,
            |s: &mut Studio| &mut s.sheet,
            content,
            Some(apply),
        ));
    }
    if let Some(kind) = s.popup {
        root = root.child(popup(s, g, b, kind, cx));
    }
    root
}

pub fn launch() {
    let spec = AppSpec::<Studio> {
        scenes: &[
            #[cfg(not(target_os = "android"))]
            ("pearl-light", |s| {
                s.appearance = Some(false);
                s.export_wallpaper = true;
            }),
            #[cfg(not(target_os = "android"))]
            ("pearl-dark", |s| {
                s.appearance = Some(true);
                s.export_wallpaper = true;
            }),
            #[cfg(not(target_os = "android"))]
            ("places", |s| s.custom = Some(bridge::places())),
            #[cfg(not(target_os = "android"))]
            ("library", |s| s.custom = Some(bridge::library())),
            #[cfg(not(target_os = "android"))]
            ("accessory", |s| s.custom = Some(bridge::accessory())),
            #[cfg(not(target_os = "android"))]
            ("actions", |s| s.custom = Some(bridge::actions(None, false))),
            #[cfg(not(target_os = "android"))]
            ("choice-sheet", |s| {
                s.custom = Some(bridge::actions(Some(2), false))
            }),
            #[cfg(not(target_os = "android"))]
            ("action-menu", |s| {
                s.custom = Some(bridge::actions(Some(1), false))
            }),
            #[cfg(not(target_os = "android"))]
            ("submenu", |s| {
                s.custom = Some(bridge::actions(Some(1), true))
            }),
            #[cfg(not(target_os = "android"))]
            ("reading", |s| s.custom = Some(bridge::reading())),
            #[cfg(not(target_os = "android"))]
            ("loupe", catalog::open_magnifier),
            #[cfg(not(target_os = "android"))]
            ("study", |s| catalog::open_study(s, false)),
            #[cfg(not(target_os = "android"))]
            ("study-clear", |s| catalog::open_study(s, true)),
            #[cfg(not(target_os = "android"))]
            ("merging", catalog::open_merging),
            #[cfg(not(target_os = "android"))]
            ("separated", catalog::open_separated),
            #[cfg(not(target_os = "android"))]
            ("tuning", |s| {
                s.custom = Some(bridge::tuning());
            }),
            #[cfg(not(target_os = "android"))]
            ("mixer", |s| {
                s.custom = Some(bridge::example());
            }),
            #[cfg(not(target_os = "android"))]
            ("large-panes", |s| {
                s.calibration = Some(Calibration::LargePanes);
                s.appearance = Some(false);
                s.glass.quality = Quality::Full;
            }),
            ("grid", |s| {
                s.calibration = Some(Calibration::Grid);
                s.appearance = Some(false);
            }),
            ("grid-frost", |s| {
                s.calibration = Some(Calibration::Grid);
                s.appearance = Some(false);
                s.glass.quality = Quality::Frosted;
            }),
            ("grid-solid", |s| {
                s.calibration = Some(Calibration::Grid);
                s.appearance = Some(false);
                s.glass.reduced_transparency = true;
            }),
            ("dark", |s| s.appearance = Some(true)),
            ("light", |s| s.appearance = Some(false)),
            ("controls", |s| {
                s.tabs = TabState::new(1);
                s.appearance = Some(false);
            }),
            ("lists", |s| {
                s.tabs = TabState::new(2);
                s.appearance = Some(false);
            }),
            ("pickers", |s| {
                s.tabs = TabState::new(3);
                s.appearance = Some(false);
            }),
            ("layers", |s| {
                s.tabs = TabState::new(4);
                s.appearance = Some(false);
            }),
            ("catalog", |s| {
                s.appearance = Some(false);
                s.catalog.navigation.push();
                s.catalog.navigation.tick(0., true);
            }),
            ("menu", |s| {
                s.tabs = TabState::new(4);
                s.appearance = Some(false);
                s.open(Popup::Menu);
                s.modal.tick(0., true);
            }),
            ("glacier", |s| {
                s.wallpaper = 1;
                s.appearance = Some(false);
            }),
            ("photo", |s| {
                s.wallpaper = 3;
                s.appearance = Some(false);
            }),
            ("photo-dark", |s| {
                s.wallpaper = 3;
                s.appearance = Some(true);
            }),
            ("coast", |s| {
                s.wallpaper = 2;
                s.appearance = Some(false);
            }),
            ("sheet", |s| {
                s.sheet.show(Detent::Medium);
                s.sheet.tick(0., true);
            }),
            ("alert", |s| {
                s.open(Popup::Alert);
                s.modal.tick(0., true);
            }),
            ("alert-light", |s| {
                s.appearance = Some(false);
                s.open(Popup::Alert);
                s.modal.tick(0., true);
            }),
            ("sheet-large", |s| {
                s.appearance = Some(false);
                s.sheet.show(Detent::Large);
                s.sheet.tick(0., true);
            }),
            ("opaque", |s| s.glass.reduced_transparency = true),
            ("rtl", |s| s.glass.rtl = true),
            ("full", |s| s.glass.quality = Quality::Full),
            ("frosted", |s| s.glass.quality = Quality::Frosted),
        ],
        setup: Some(|s, wake| s.lagoon.setup(wake)),
        poll: Some(Studio::poll),
        ..AppSpec::new(
            "RuneDroid Liquid Glass",
            (390., 844.),
            Studio::default,
            view,
        )
    };
    let recommendation = std::rc::Rc::new(std::cell::Cell::new(Quality::Balanced));
    let initial_quality = recommendation.clone();
    let mut budget = crate::AdaptiveQuality::default();
    App::new(spec)
        .init(move || Studio {
            recommendation: initial_quality,
            ..Studio::default()
        })
        .on_frame_encoded(move |frame| {
            #[cfg(target_os = "android")]
            if matches!(frame.outcome(), rune::FrameOutcome::Drawn) {
                bridge::DRAWN_FRAMES.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
            }
            recommendation.set(budget.observe(frame));
        })
        .prewarm_shaders([art::pearl_spec(), art::coast_spec(), art::ribbon_spec()])
        .compositor(GlassCompositor::default())
        .run();
}

#[cfg(test)]
mod tests;
