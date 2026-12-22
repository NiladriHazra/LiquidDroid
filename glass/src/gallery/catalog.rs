//! A searchable component directory. Direct destinations share the live gallery
//! state. Pushed examples keep the search and scroll position when going back.
use super::*;
use crate::inputs::FloatingSearch;
use crate::{ButtonSize, TextRole};
use rune::Icon;

#[derive(Clone, Copy, Default, Debug, PartialEq)]
enum Destination {
    Tab(usize),
    #[default]
    Buttons,
    Type,
    Feedback,
    Tools,
    Settings,
    Sheets,
    Input,
    Editing,
    Merging,
    Study,
}

struct Entry {
    name: &'static str,
    caption: &'static str,
    icon: &'static Icon,
    terms: &'static str,
    destination: Destination,
}

impl Entry {
    fn matches(&self, query: &str) -> bool {
        if query.is_empty() {
            return true;
        }
        let title = self.name.to_ascii_lowercase();
        let caption = self.caption.to_ascii_lowercase();
        query
            .split_whitespace()
            .all(|word| title.contains(word) || caption.contains(word) || self.terms.contains(word))
    }
}

const LIBRARY: [Entry; 15] = {
    use Destination::*;
    [
        Entry {
            name: "Materials",
            caption: "Regular and Clear",
            icon: &ic::GLASS,
            terms: "glass clear regular backdrop wallpaper refraction",
            destination: Tab(0),
        },
        Entry {
            name: "Controls",
            caption: "Sliders and switches",
            icon: &ic::STUDIO,
            terms: "slider switch toggle volume stepper segments",
            destination: Tab(1),
        },
        Entry {
            name: "Buttons",
            caption: "Styles and sizes",
            icon: &ic::BUTTON,
            terms: "icon emphasis action destructive size",
            destination: Buttons,
        },
        Entry {
            name: "Navigation",
            caption: "Tabs and toolbars",
            icon: &ic::GRID,
            terms: "toolbar tabs badge search",
            destination: Tools,
        },
        Entry {
            name: "Lists",
            caption: "Swipe and reorder",
            icon: &ic::LIST,
            terms: "rows reorder swipe message conversation reaction section search",
            destination: Tab(2),
        },
        Entry {
            name: "Pickers",
            caption: "Date, time and color",
            icon: &ic::PICK,
            terms: "calendar time date color wheel",
            destination: Tab(3),
        },
        Entry {
            name: "Search",
            caption: "Tokens and filters",
            icon: &ic::SEARCH,
            terms: "token scope text field edit keyboard",
            destination: Input,
        },
        Entry {
            name: "Overlays",
            caption: "Alerts and menus",
            icon: &ic::LAYERS,
            terms: "alert dialog menu popover tooltip action sheet",
            destination: Tab(4),
        },
        Entry {
            name: "Sheets",
            caption: "Drag to resize",
            icon: &ic::SHEET,
            terms: "detent expand drag collapse bottom",
            destination: Sheets,
        },
        Entry {
            name: "Indicators",
            caption: "Progress and badges",
            icon: &ic::DIAL,
            terms: "activity progress spinner badge page",
            destination: Feedback,
        },
        Entry {
            name: "Typography",
            caption: "Text styles",
            icon: &ic::TYPE,
            terms: "font sizes heading text dynamic styles",
            destination: Type,
        },
        Entry {
            name: "Appearance",
            caption: "Theme and motion",
            icon: &ic::SUN,
            terms: "light dark preferences settings quality reduce motion transparency rtl contrast",
            destination: Settings,
        },
        Entry {
            name: "Magnifier",
            caption: "Zoom and edit",
            icon: &ic::MAGNIFIER,
            terms: "loupe zoom reading text editing selection copy paste",
            destination: Editing,
        },
        Entry {
            name: "Morphing",
            caption: "Merge and split",
            icon: &ic::MORPH,
            terms: "liquid merge split action group motion toolbar animation",
            destination: Merging,
        },
        Entry {
            name: "Glass study",
            caption: "Drag a lens",
            icon: &ic::AUTO,
            terms: "lens refraction texture photo regular clear light",
            destination: Study,
        },
    ]
};

pub(super) struct Catalog {
    pub(super) standalone: bool,
    pub(super) navigation: Navigation,
    detail: Navigation,
    pub(super) query: FloatingSearch,
    selected: usize,
    hits: i32,
    progress: f32,
    page: usize,
    tool: usize,
    separated: bool,
    topic: TextEdit,
    scope: usize,
    include_saved: bool,
    loupe: crate::Magnifier,
    note: TextEdit,
    gap: crate::dynamics::Spring,
    photo: usize,
    study: [f32; 2],
    clear: bool,
}

impl Default for Catalog {
    fn default() -> Self {
        Self {
            standalone: false,
            navigation: Navigation::default(),
            detail: Navigation::default(),
            query: FloatingSearch::default(),
            selected: 2,
            hits: 0,
            progress: 0.62,
            page: 0,
            tool: 0,
            separated: false,
            topic: TextEdit::new(""),
            scope: 0,
            include_saved: false,
            loupe: Default::default(),
            note: TextEdit::new("A day at the lagoon"),
            gap: crate::dynamics::Spring::at(0.18),
            photo: 3,
            study: [0.5, 0.45],
            clear: false,
        }
    }
}

impl Catalog {
    #[cfg(test)]
    pub(super) fn study_sample(&self) -> ([f32; 2], bool) {
        (self.study, self.clear)
    }
    pub(super) fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        let spacing = self.gap.active();
        if spacing {
            if reduced {
                self.gap.finish();
            } else {
                self.gap.step(dt, 0.38);
            }
        }
        spacing
            | self.navigation.tick(dt, reduced)
            | self.detail.tick(dt, reduced)
            | self.query.tick(dt, reduced)
            | self.loupe.tick(dt, reduced)
    }
}

fn screen(
    g: Glass,
    b: Bounds,
    size: (f32, f32),
    key: &str,
    title: &str,
    content: El,
    back: impl Fn(&mut Studio) + 'static,
) -> El {
    let w = (b.width - 36.).clamp(1., 550.);
    let x = b.x + (b.width - w) * 0.5;
    let body = col()
        .absolute(x, b.y + 61.)
        .size(w, (b.height - 61.).max(1.))
        .key(key)
        .scroll(ScrollSpec::default())
        .pt(8.)
        .pb(if key == "library" { 102. } else { 32. })
        .gap(18.)
        .child(g.text(title, TextRole::LargeTitle).w(w).wrap())
        .child(content);
    el().size(size.0, size.1)
        .fill(g.grouped_background())
        .child(g.scroll_edges(body, 18., 38.))
        .child(
            g.icon_button(
                &format!("{key}-back"),
                "Back",
                if g.rtl { &ic::NEXT } else { &ic::BACK },
                back,
            )
            .absolute(if g.rtl { x + w - 48. } else { x }, b.y + 8.),
        )
        .child(
            g.icon_button(
                &format!("{key}-theme"),
                "Change appearance",
                if g.dark { &ic::SUN } else { &ic::MOON },
                move |s: &mut Studio| s.appearance = Some(!g.dark),
            )
            .absolute(if g.rtl { x } else { x + w - 48. }, b.y + 8.),
        )
}

fn open(s: &mut Studio, index: usize) {
    let destination = LIBRARY[index].destination;
    match destination {
        Destination::Tab(tab) => {
            s.select(tab);
            s.catalog.navigation.pop();
        }
        Destination::Sheets => s.sheet.show(Detent::Medium),
        _ => {
            s.catalog.selected = index;
            s.catalog.detail.push();
        }
    }
}

/// A direct example owns the entire host surface and has no intermediate
/// directory underneath it. An ordinary navigation push still pops locally.
pub(super) fn start_at(s: &mut Studio, id: u8) {
    let target = match id {
        1 => Destination::Buttons,
        2 => Destination::Editing,
        3 => Destination::Merging,
        4 => Destination::Study,
        _ => return,
    };
    if let Some(index) = LIBRARY.iter().position(|item| item.destination == target) {
        s.catalog.selected = index;
        s.catalog.standalone = true;
    }
}

fn close_detail(s: &mut Studio) {
    if s.catalog.standalone {
        bridge::close_example();
    } else {
        s.catalog.detail.pop();
    }
}

#[test]
fn gallery_links_land_directly_without_mounting_an_intermediate_page() {
    for (id, name) in [
        (1, "Buttons"),
        (2, "Magnifier"),
        (3, "Morphing"),
        (4, "Glass study"),
    ] {
        let mut s = Studio::default();
        start_at(&mut s, id);
        assert_eq!(LIBRARY[s.catalog.selected].name, name);
        assert!(s.catalog.standalone);
        assert!(!s.catalog.navigation.mounted() && !s.catalog.detail.mounted());
    }
}

fn grid(s: &Studio, g: Glass, w: f32) -> El {
    let query = s.catalog.query.editor.text.trim().to_lowercase();
    let columns = if w < 305. || g.text_scale > 1.34 {
        1
    } else if w >= 510. && g.text_scale <= 1.1 {
        3
    } else {
        2
    };
    let gap = 10.;
    let tile = (w - gap * (columns - 1) as f32) / columns as f32;
    let inner = (tile - 28.).max(1.);
    // Stack the symbol above the title when it would crowd the longest names.
    let inline = inner >= 30. + 6. * g.type_size(16.);
    let mut container = col().w(w).gap(16.);
    let mut items = row().w(w).gap(gap).flex_wrap().dir(if g.rtl {
        rune::Direction::Rtl
    } else {
        rune::Direction::Ltr
    });
    let mut count = 0;
    for (index, entry) in LIBRARY.iter().enumerate() {
        if !entry.matches(&query) {
            continue;
        }
        count += 1;
        let heading = if inline {
            row().center_y().gap(8.)
        } else {
            col().items_start().gap(5.)
        }
        .w(inner)
        .child(icon(entry.icon, 22.).color(g.accent()).a11y_hidden())
        .child(
            g.content_label(entry.name, 16., 600., g.ink())
                .w(if inline { inner - 30. } else { inner })
                .wrap()
                .a11y_hidden(),
        );
        let content = col()
            .w(tile)
            .min_h(if columns == 1 { 82. } else { 76. })
            .padding(14.)
            .gap(6.)
            .items_start()
            .child(heading)
            .child(
                g.content_label(entry.caption, 13., 400., g.muted())
                    .w(inner)
                    .wrap()
                    .a11y_hidden(),
            );
        let item = g
            .pressable(g.grouped(content, 22.))
            .key(format!("entry-{index}"))
            .role("button")
            .label(entry.name)
            .on_press(move |s: &mut Studio, tx: &mut Tx| {
                tx.blur();
                open(s, index);
                tx.haptic(crate::feedback::ACTIVATE);
            });
        items = items.child(item);
    }
    if count == 0 {
        container = container.child(g.unavailable_keyed(
            "clear-filter",
            "No components found",
            "Try a name like slider or sheet.",
            "Clear search",
            |s: &mut Studio| s.catalog.query.editor.replace_text(""),
        ));
    } else {
        container = container.child(items);
    }
    container
}

pub(super) fn example(s: &Studio, g: Glass, b: Bounds, size: (f32, f32)) -> El {
    let w = (b.width - 36.).clamp(1., 550.);
    let item = &LIBRARY[s.catalog.selected];
    let demo = match item.destination {
        Destination::Buttons => buttons(s, g, w),
        Destination::Type => typography(g, w),
        Destination::Feedback => feedback(s, g, w),
        Destination::Tools => tools(s, g, w),
        Destination::Input => search(s, g, w),
        Destination::Editing => editing(s, g, w),
        Destination::Merging => merging(s, g, w),
        Destination::Settings => settings(s, g, w),
        _ => el(),
    };
    if item.destination == Destination::Study {
        study(s, g, b, size)
    } else {
        screen(g, b, size, "example", item.name, demo, close_detail)
    }
}

pub(super) fn present(s: &Studio, g: Glass, b: Bounds, size: (f32, f32), page: El) -> El {
    if !s.catalog.navigation.mounted() {
        return page;
    }
    let w = (b.width - 36.).clamp(1., 550.);
    let mut index = screen(g, b, size, "library", "Components", grid(s, g, w), |s| {
        s.catalog.navigation.pop()
    })
    .child(
        g.floating_search(
            "catalog-filter",
            "Search components",
            w,
            &s.catalog.query,
            |s: &mut Studio| &mut s.catalog.query,
        )
        .absolute(b.x + (b.width - w) * 0.5, b.y + (b.height - 72.).max(0.)),
    );
    if s.catalog.detail.mounted() {
        let detail = example(s, g, b, size);
        index = g.navigation(
            size,
            &s.catalog.detail,
            |s: &mut Studio| &mut s.catalog.detail,
            index,
            detail,
        );
    }
    g.navigation(
        size,
        &s.catalog.navigation,
        |s: &mut Studio| &mut s.catalog.navigation,
        page,
        index,
    )
}

/// Keep the lens free of labels, so the same patch of the photograph can be
/// inspected under both materials. The drag is normalized for rotation.
fn study(s: &Studio, g: Glass, b: Bounds, (w, h): (f32, f32)) -> El {
    let g = s.sample_glass(g);
    let image = match s.catalog.photo {
        3 => s.lagoon.view(w, h, g, 0.),
        i => art::backdrop(w, h, g, i, s.sky, s.light, s.bands, 0.),
    };
    let inset = 14.;
    let size = (b.width * 0.715).min(b.height * 0.47).clamp(48., 340.);
    let range = [
        (b.width - size - inset * 2.).max(1.),
        (b.height - size - 158.).max(1.),
    ];
    let [x, y] = s.catalog.study;
    let clear = s.catalog.clear;
    let style = if clear {
        Material::Clear
    } else {
        Material::Regular
    };
    let lens = g
        .material(
            el().size(size, size)
                .shadow(5., 17., Color::BLACK.alpha(0.13)),
            size * 0.5,
            style,
        )
        .key("study-lens")
        .instant_changes()
        .label(if clear {
            "Clear glass, switch to regular"
        } else {
            "Regular glass, switch to clear"
        })
        .role("button")
        .focusable(true)
        .on_press(move |s: &mut Studio, tx: &mut Tx| {
            s.catalog.clear = !clear;
            tx.haptic(crate::feedback::toggle(!clear));
        })
        .on_drag(move |s: &mut Studio, d, _| {
            if d.phase == Phase::Down {
                d.data_xy = s.catalog.study;
            }
            if d.cancelled() {
                s.catalog.study = d.data_xy;
                return;
            }
            s.catalog.study = [
                (d.data_xy[0] + d.dx / range[0]).clamp(0., 1.),
                (d.data_xy[1] + d.dy / range[1]).clamp(0., 1.),
            ];
        });
    let bar_w = (b.width - 40.).clamp(100., 304.);
    let bar = el()
        .size(bar_w, 56.)
        .center()
        .child(s.controls(g).glass_segments(
            "study-material",
            &["Regular", "Clear"],
            bar_w,
            usize::from(clear),
            |s: &mut Studio, i| s.catalog.clear = i == 1,
        ));
    let left = b.x + 18.;
    let right = b.x + b.width - 66.;
    el().size(w, h)
        .child(image.absolute(0., 0.).inert())
        .child(
            g.pressable(lens)
                .absolute(b.x + inset + x * range[0], b.y + 69. + y * range[1]),
        )
        .child(
            g.icon_button(
                "example-back",
                "Back",
                if g.rtl { &ic::NEXT } else { &ic::BACK },
                close_detail,
            )
            .absolute(if g.rtl { right } else { left }, b.y + 9.),
        )
        .child(
            g.icon_button(
                "study-photo",
                "Change background",
                &ic::SHUFFLE,
                |s: &mut Studio| s.catalog.photo = (s.catalog.photo + 1) % 4,
            )
            .absolute(if g.rtl { left } else { right }, b.y + 9.),
        )
        .child(bar.absolute(
            b.x + (b.width - bar_w) * 0.5,
            b.y + (b.height - 74.).max(0.),
        ))
}

#[cfg(any(test, not(target_os = "android")))]
pub(super) fn open_study(s: &mut Studio, clear: bool) {
    s.appearance = Some(false);
    s.catalog.navigation.push();
    s.catalog.navigation.tick(0., true);
    s.catalog.selected = LIBRARY
        .iter()
        .position(|e| e.destination == Destination::Study)
        .unwrap();
    s.catalog.detail.push();
    s.catalog.detail.tick(0., true);
    s.catalog.clear = clear;
}

fn merging(s: &Studio, g: Glass, w: f32) -> El {
    use crate::ToolbarAction;
    let y = 295.;
    let image = match s.catalog.photo {
        3 => s.lagoon.view(w, y, g, 0.),
        i => art::backdrop(w, y, g, i, s.sky, s.light, s.bands, 0.),
    };
    let actions = [
        ToolbarAction {
            label: "Change background",
            icon: &ic::SHUFFLE,
        },
        ToolbarAction {
            label: if s.saved {
                "Remove favorite"
            } else {
                "Favorite"
            },
            icon: if s.saved { &ic::CHECK } else { &ic::HEART },
        },
        ToolbarAction {
            label: "Switch appearance",
            icon: if g.dark { &ic::SUN } else { &ic::MOON },
        },
    ];
    let progress = s.catalog.gap.position().clamp(0., 1.);
    let distance = progress * 55. - 8.;
    let group = g.action_group(
        "fluid-tools",
        "Photo actions",
        w,
        distance,
        &actions,
        move |s: &mut Studio, i| match i {
            0 => s.catalog.photo = (s.catalog.photo + 1) % 4,
            1 => s.saved = !s.saved,
            _ => s.appearance = Some(!g.dark),
        },
    );
    let card = el()
        .size(w, y)
        .clip_rounded(30.)
        .child(image)
        .child(group.absolute(0., y * 0.5 - 28.));
    let inner = w - 32.;
    let controls = col()
        .w(inner)
        .gap(2.)
        .child(pair(
            g,
            inner,
            "Spacing",
            g.value_pill(&format!("{distance:.0} pt")),
        ))
        .child(s.controls(g).slider(
            "fluid-gap",
            "Spacing",
            inner,
            progress,
            Track::Standard,
            0.,
            |s: &mut Studio, v, _| s.catalog.gap = crate::dynamics::Spring::at(v),
        ));
    let open = progress < 0.5;
    let instructions = "Adjust the spacing, then try changing the photo or saving a favorite.";
    col()
        .w(w)
        .gap(16.)
        .child(card)
        .child(panel(g, w, controls))
        .child(g.button(
            "fluid-toggle",
            if open {
                "Separate buttons"
            } else {
                "Bring together"
            },
            w,
            Emphasis::Prominent,
            move |s: &mut Studio| s.catalog.gap.retarget(if open { 0.9 } else { 0.08 }),
        ))
        .child(g.footnote(instructions, w))
}

fn editing(s: &Studio, g: Glass, w: f32) -> El {
    let lens = &s.catalog.loupe;
    let h = 294.;
    let card = el()
        .size(w, h)
        .radius(28.)
        .clip_rounded(28.)
        .child(s.lagoon.view(w, h, g, 0.))
        .child(el().absolute(0., 0.).size(w, h).linear_gradient(
            std::f32::consts::PI,
            [(0., Color::BLACK.alpha(0.)), (1., Color::BLACK.alpha(0.63))],
        ))
        .child(label("Anse du Sud", 23., 650., Color::WHITE).absolute(22., h - 78.))
        .child(label("Indian Ocean", 15., 520., Color::WHITE).absolute(22., h - 42.));
    col()
        .w(w)
        .gap(14.)
        .child(g.magnifying_area(
            "loupe",
            "Magnify the beach photograph",
            [w, h],
            2.,
            card,
            lens,
            |s: &mut Studio| &mut s.catalog.loupe,
        ))
        .child(g.footnote(
            "Hold and drag over the photo to magnify. Tap to pin the lens or hide it.",
            w,
        ))
        .child(g.section_title("Caption"))
        .child(g.field(
            "caption",
            "Photo caption",
            w,
            Field::Text,
            &s.catalog.note,
            |s: &mut Studio| &mut s.catalog.note,
        ))
        .child(g.selection_bar(
            "caption-actions",
            w,
            &s.catalog.note,
            |s: &mut Studio| &mut s.catalog.note,
            Default::default(),
        ))
}

#[cfg(any(test, not(target_os = "android")))]
pub(super) fn open_magnifier(s: &mut Studio) {
    s.appearance = Some(false);
    s.catalog.navigation.push();
    s.catalog.navigation.tick(0., true);
    s.catalog.selected = 12;
    s.catalog.detail.push();
    s.catalog.detail.tick(0., true);
    s.catalog.loupe = crate::Magnifier::at([138., 230.]);
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn open_merging(s: &mut Studio) {
    open_magnifier(s);
    s.catalog.selected = 13;
}
#[cfg(not(target_os = "android"))]
pub(super) fn open_separated(s: &mut Studio) {
    open_merging(s);
    s.catalog.gap = crate::dynamics::Spring::at(0.9);
}
fn buttons(s: &Studio, g: Glass, w: f32) -> El {
    let mut list = col().w(w).gap(14.).child(pair(
        g,
        w,
        "Actions",
        g.value_pill(&s.catalog.hits.to_string()),
    ));
    for (title, size, fraction) in [
        ("Small", ButtonSize::Small, 0.44),
        ("Medium", ButtonSize::Medium, 0.68),
        ("Large", ButtonSize::Large, 1.),
    ] {
        list = list.child(g.button_sized(
            title,
            title,
            w * fraction,
            Emphasis::Regular,
            size,
            |s: &mut Studio| s.catalog.hits = s.catalog.hits.saturating_add(1),
        ));
    }
    list.child(g.button(
        "add",
        "Add one",
        w,
        Emphasis::Prominent,
        |s: &mut Studio| s.catalog.hits = s.catalog.hits.saturating_add(1),
    ))
    .child(g.button(
        "reset",
        "Reset count",
        w,
        Emphasis::Destructive,
        |s: &mut Studio| s.catalog.hits = 0,
    ))
    .child(g.section_title("Icon buttons"))
    .child(
        row()
            .gap(14.)
            .child(
                g.icon_button("subtract", "Decrease", &ic::MINUS, |s: &mut Studio| {
                    s.catalog.hits = (s.catalog.hits - 1).max(0)
                }),
            )
            .child(
                g.icon_button("plus", "Increase", &ic::PLUS, |s: &mut Studio| {
                    s.catalog.hits = s.catalog.hits.saturating_add(1)
                }),
            )
            .child(g.icon_button(
                "mark",
                "Favorite",
                if s.saved { &ic::CHECK } else { &ic::HEART },
                |s: &mut Studio| s.saved = !s.saved,
            )),
    )
}

fn typography(g: Glass, w: f32) -> El {
    use TextRole::*;
    let mut body = col().w(w - 36.).gap(16.);
    for (name, style) in [
        ("Large title", LargeTitle),
        ("Title", Title),
        ("Title 2", Title2),
        ("Title 3", Title3),
        ("Headline", Headline),
        ("Body", Body),
        ("Callout", Callout),
        ("Subheadline", Subheadline),
        ("Footnote", Footnote),
        ("Caption", Caption),
        ("Caption 2", Caption2),
    ] {
        body = body.child(g.text(name, style).max_w(w - 36.).wrap());
    }
    col()
        .w(w)
        .gap(16.)
        .child(panel(g, w, body))
        .child(g.footnote("Adjust the system font size to preview larger text.", w))
}

fn feedback(s: &Studio, g: Glass, w: f32) -> El {
    let x = s.catalog.progress;
    let value = format!("{:.0}%", x * 100.);
    let inner = w - 36.;
    col()
        .w(w)
        .gap(18.)
        .child(panel(
            g,
            w,
            col()
                .w(inner)
                .gap(14.)
                .child(pair(g, inner, "Progress", g.value_pill(&value)))
                .child(g.progress("Download", x, false))
                .child(pair(g, inner, "Circular", g.progress("Download", x, true)))
                .child(pair(g, inner, "Activity", g.activity()))
                .child(pair(
                    g,
                    inner,
                    "Badge",
                    g.badge(&(s.catalog.page + 1).to_string()),
                )),
        ))
        .child(s.controls(g).slider(
            "progress-control",
            "Download progress",
            w,
            x,
            Track::Standard,
            0.,
            |s: &mut Studio, v, _| s.catalog.progress = v,
        ))
        .child(g.section_title("Page control"))
        .child(
            g.page_control("indicator-pages", 4, s.catalog.page, |s: &mut Studio, i| {
                s.catalog.page = i;
                s.catalog.progress = (i + 1) as f32 / 4.;
            }),
        )
}

fn tools(s: &Studio, g: Glass, w: f32) -> El {
    let item = |key: &'static str, name: &'static str, glyph: &'static Icon, target: usize| {
        g.pressable(
            el().key(key)
                .size(48., 48.)
                .center()
                .role("button")
                .label(name),
        )
        .on_press(move |s: &mut Studio, tx: &mut Tx| {
            if s.catalog.tool != target {
                s.catalog.tool = target;
                tx.haptic(rune::Haptic::Selection);
            }
        })
        .child(
            icon(glyph, 23.)
                .color(if s.catalog.tool == target {
                    g.accent()
                } else {
                    g.ink()
                })
                .a11y_hidden(),
        )
    };
    let tools = [
        item("browse", "Browse", &ic::GRID, 0),
        item("recent", "Recent", &ic::LIST, 1),
        item("favorites", "Favorites", &ic::HEART, 2),
    ];
    let split = s.catalog.separated;
    let mut strip = row().w(w).gap(if split { 20. } else { 4. }).center_y();
    let search = item("find", "Search", &ic::SEARCH, 3);
    strip = if split {
        strip
            .child(g.toolbar(164., tools))
            .child(g.toolbar(56., [search]))
    } else {
        strip.child(g.toolbar(216., tools.into_iter().chain([search])))
    };
    let names = [
        "Browse",
        "Recent",
        "Favorites",
        "Search",
        "Shared",
        "Offline",
    ];
    col()
        .w(w)
        .gap(16.)
        .child(s.controls(g).switch(
            "separate",
            "Separate search",
            w,
            split,
            |s: &mut Studio, v| s.catalog.separated = v,
        ))
        .child(strip)
        .child(g.section_title("Scrollable tabs"))
        .child(
            g.scrollable_tabs(w, &names, s.catalog.tool, |s: &mut Studio, i| {
                s.catalog.tool = i
            }),
        )
        .child(
            g.surface(el().size(w, 156.).center(), 32.)
                .child(g.text(names[s.catalog.tool], TextRole::Title2)),
        )
}

fn search(s: &Studio, g: Glass, w: f32) -> El {
    let c = &s.catalog;
    let query = c.topic.text.trim().to_lowercase();
    let mut page = col()
        .w(w)
        .gap(14.)
        .child(g.field(
            "example-search",
            "Search places",
            w,
            Field::Search,
            &c.topic,
            |s: &mut Studio| &mut s.catalog.topic,
        ))
        .child(s.controls(g).segments(
            "search-scope",
            &["All", "Coasts", "Peaks"],
            w,
            c.scope,
            |s: &mut Studio, v| s.catalog.scope = v,
        ));
    if c.include_saved {
        page = page.child(g.search_token("remove-saved", "Saved", |s: &mut Studio| {
            s.catalog.include_saved = false
        }));
    } else {
        page = page.child(g.button_sized(
            "only-saved",
            "Show saved",
            146.,
            Emphasis::Regular,
            ButtonSize::Small,
            |s: &mut Studio| s.catalog.include_saved = true,
        ));
    }
    let mut results = Vec::new();
    for (i, (name, group, saved)) in [
        ("North shore", 1, true),
        ("Snow peak", 2, false),
        ("Coral bay", 1, false),
        ("High ridge", 2, true),
        ("Glass beach", 1, true),
    ]
    .into_iter()
    .enumerate()
    {
        if (c.scope == 0 || c.scope == group)
            && (!c.include_saved || saved)
            && name.to_lowercase().contains(&query)
        {
            results.push(g.list_row(
                &format!("place-{i}"),
                w,
                name,
                if saved { "Saved" } else { "" },
                move |s: &mut Studio| s.catalog.topic.replace_text(name),
            ));
        }
    }
    if results.is_empty() {
        page.child(g.unavailable_keyed(
            "reset-search",
            "No places found",
            "Try a different place or clear filters.",
            "Clear filters",
            |s: &mut Studio| {
                s.catalog.include_saved = false;
                s.catalog.scope = 0;
                s.catalog.topic.replace_text("");
            },
        ))
    } else {
        page.child(g.group("places", w, results))
    }
}
#[cfg(test)]
impl Catalog {
    pub(super) fn hits(&self) -> i32 {
        self.hits
    }
}

#[test]
fn directory_search_finds_visible_captions_and_combines_terms() {
    for entry in &LIBRARY {
        assert!(
            entry.matches(&entry.caption.to_ascii_lowercase()),
            "{}",
            entry.name
        );
    }
    for (query, expected) in [
        ("switches  slider", "Controls"),
        ("filters saved", ""),
        ("filters search", "Search"),
        ("glass drag", "Glass study"),
        ("alert menus", "Overlays"),
    ] {
        let mut hits = LIBRARY.iter().filter(|entry| entry.matches(query));
        assert_eq!(
            hits.next().map_or("", |entry| entry.name),
            expected,
            "{query}"
        );
        assert!(hits.next().is_none(), "{query}");
    }
}
