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
}

struct Entry {
    name: &'static str,
    icon: &'static Icon,
    terms: &'static str,
    destination: Destination,
}

const LIBRARY: [Entry; 12] = {
    use Destination::*;
    [
        Entry {
            name: "Materials",
            icon: &ic::GLASS,
            terms: "glass clear regular backdrop wallpaper refraction",
            destination: Tab(0),
        },
        Entry {
            name: "Controls",
            icon: &ic::STUDIO,
            terms: "slider switch toggle volume stepper segments",
            destination: Tab(1),
        },
        Entry {
            name: "Buttons",
            icon: &ic::BUTTON,
            terms: "icon emphasis action destructive size",
            destination: Buttons,
        },
        Entry {
            name: "Navigation",
            icon: &ic::LAYERS,
            terms: "toolbar tabs badge search",
            destination: Tools,
        },
        Entry {
            name: "Lists",
            icon: &ic::LIST,
            terms: "rows reorder swipe message conversation reaction section search",
            destination: Tab(2),
        },
        Entry {
            name: "Pickers",
            icon: &ic::PICK,
            terms: "calendar time date color wheel",
            destination: Tab(3),
        },
        Entry {
            name: "Search",
            icon: &ic::SEARCH,
            terms: "token scope text field edit keyboard",
            destination: Input,
        },
        Entry {
            name: "Overlays",
            icon: &ic::MORE,
            terms: "alert dialog menu popover tooltip action sheet",
            destination: Tab(4),
        },
        Entry {
            name: "Sheets",
            icon: &ic::SHEET,
            terms: "detent expand drag collapse bottom",
            destination: Sheets,
        },
        Entry {
            name: "Indicators",
            icon: &ic::DIAL,
            terms: "activity progress spinner badge page",
            destination: Feedback,
        },
        Entry {
            name: "Typography",
            icon: &ic::TYPE,
            terms: "font sizes heading text dynamic styles",
            destination: Type,
        },
        Entry {
            name: "Appearance",
            icon: &ic::SUN,
            terms: "light dark preferences settings quality reduce motion transparency rtl contrast",
            destination: Settings,
        },
    ]
};

pub(super) struct Catalog {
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
}

impl Default for Catalog {
    fn default() -> Self {
        Self {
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
        }
    }
}

impl Catalog {
    pub(super) fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        self.navigation.tick(dt, reduced)
            | self.detail.tick(dt, reduced)
            | self.query.tick(dt, reduced)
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

fn grid(s: &Studio, g: Glass, w: f32) -> El {
    let query = s.catalog.query.editor.text.trim().to_lowercase();
    let columns = if w < 305. || g.text_scale > 1.34 {
        1
    } else if w >= 510. && g.text_scale <= 1.1 {
        3
    } else {
        2
    };
    let tile = (w - 12. * (columns - 1) as f32) / columns as f32;
    let mut container = col().w(w).gap(16.);
    let mut items = row().w(w).gap(12.).flex_wrap().dir(if g.rtl {
        rune::Direction::Rtl
    } else {
        rune::Direction::Ltr
    });
    let mut count = 0;
    for (index, entry) in LIBRARY.iter().enumerate() {
        if !query.is_empty()
            && !entry.name.to_lowercase().contains(&query)
            && !entry.terms.contains(&query)
        {
            continue;
        }
        count += 1;
        let content = col()
            .w(tile)
            .min_h(if columns == 1 { 94. } else { 126. })
            .padding(17.)
            .gap(12.)
            .justify_between()
            .items_start()
            .child(icon(entry.icon, 28.).color(g.accent()).a11y_hidden())
            .child(
                g.content_label(entry.name, 16., 600., g.ink())
                    .w((tile - 34.).max(1.))
                    .wrap()
                    .a11y_hidden(),
            );
        let item = g
            .pressable(g.grouped(content, 27.))
            .key(format!("entry-{index}"))
            .role("button")
            .label(entry.name)
            .on_press(move |s: &mut Studio, tx: &mut Tx| {
                tx.blur();
                open(s, index);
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
        let item = &LIBRARY[s.catalog.selected];
        let demo = match item.destination {
            Destination::Buttons => buttons(s, g, w),
            Destination::Type => typography(g, w),
            Destination::Feedback => feedback(s, g, w),
            Destination::Tools => tools(s, g, w),
            Destination::Input => search(s, g, w),
            Destination::Settings => settings(s, g, w),
            _ => el(),
        };
        let detail = screen(g, b, size, "example", item.name, demo, |s| {
            s.catalog.detail.pop()
        });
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
        .on_press(move |s: &mut Studio| s.catalog.tool = target)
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
