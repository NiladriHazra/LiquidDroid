use super::*;

/// The same pair of samples over four independent backdrops. Horizontal
/// movement changes the source behind both samples without moving the labels.
fn sample(g: Glass, w: f32, h: f32, style: Material, photo: bool) -> El {
    let clear = style == Material::Clear;
    let name = if clear { "Clear" } else { "Regular" };
    let base = el()
        .key(if clear { "clear" } else { "regular" })
        .size(w, h)
        .center()
        .shadow(4., 13., Color::BLACK.alpha(if clear { 0.13 } else { 0.16 }))
        .role("button")
        .focusable(true)
        .label(format!("{name} glass, change wallpaper"))
        .on_press(|s: &mut Studio| s.wallpaper = (s.wallpaper + 1) % 4)
        .touch_drag_axis(true)
        .claims_drag_axis(true)
        .drag_threshold(4.)
        .on_drag(move |s: &mut Studio, d, _| {
            if d.phase == Phase::Down {
                d.data = if s.wallpaper == 2 { s.light } else { s.shift };
            }
            let adjust = if d.cancelled() { 0. } else { d.dx / w.max(1.) };
            if s.wallpaper == 2 {
                s.light = (d.data + adjust).clamp(0., 1.);
            } else {
                s.shift = (d.data + adjust * 3.).clamp(-2., 2.);
            }
        });
    let pane = g.material(base, 34., style);
    let white = clear && !g.reduced_transparency && (g.dark || photo);
    let mut caption = label(name, 21., 600., if white { Color::WHITE } else { g.ink() });
    if clear && !g.reduced_transparency {
        // Give the glyphs contrast without darkening the entire optical surface.
        let shadow = if white { Color::BLACK } else { Color::WHITE };
        caption = caption
            .text_shadow(0., 0.75, 3., shadow.alpha(0.70))
            .text_shadow(0., 0., 10., shadow.alpha(0.43));
    }
    g.pressable(pane).child(caption.a11y_hidden())
}

pub(super) fn page(s: &Studio, g: Glass, b: Bounds, window: (f32, f32), w: f32, bar: El) -> El {
    let (width, height) = window;
    let x = b.x + (b.width - w) * 0.5;
    let usable = (b.height - 156.).max(1.);
    let h = ((usable - 257.) * 0.5).clamp(108., 196.);
    let hero = col()
        .w(w)
        .gap(18.)
        .pt(14.)
        .pb(20.)
        .child(sample(g, w, h, Material::Regular, s.wallpaper >= 2))
        .child(sample(g, w, h, Material::Clear, s.wallpaper >= 2))
        .child(g.button(
            "open-detail",
            "Appearance",
            w,
            Emphasis::Regular,
            |s: &mut Studio| s.detail.push(),
        ))
        .child(g.button(
            "tune",
            "Fine tune",
            w,
            Emphasis::Prominent,
            |s: &mut Studio| s.sheet.show(Detent::Medium),
        ));
    let labels = ["Pearl", "Glacier", "Coast", "Photo"];
    let strip = g
        .surface(el().size(w - 60., 52.).center(), 26.)
        .child(s.controls(g).segments(
            "wallpaper",
            &labels,
            w - 74.,
            s.wallpaper,
            |s: &mut Studio, n| s.wallpaper = n,
        ));

    let heart = g.icon_button(
        "favorite",
        if s.saved {
            "Remove favorite"
        } else {
            "Favorite"
        },
        if s.saved { &ic::CHECK } else { &ic::HEART },
        |s: &mut Studio| s.saved = !s.saved,
    );
    let content = hero.child(row().gap(12.).center_y().child(strip).child(heart));
    el().size(width, height)
        .child(
            g.scroll_edges(
                col()
                    .absolute(x, b.y + 64.)
                    .size(w, (b.height - 64.).max(1.))
                    .scroll(ScrollSpec::default())
                    .key("materials-scroll")
                    .child(content.pb(116.)),
                12.,
                108.,
            ),
        )
        .child(
            el().absolute(x, b.y + 9.)
                .size(w, 48.)
                .center()
                .child(label(
                    "Materials",
                    17.,
                    640.,
                    if s.wallpaper == 3 {
                        Color::WHITE
                    } else {
                        g.ink()
                    },
                )),
        )
        .child(
            g.icon_button("catalog", "All components", &ic::GRID, |s: &mut Studio| {
                s.catalog.navigation.push()
            })
            .absolute(x, b.y + 9.),
        )
        .child(bar.absolute(x, b.y + (b.height - 80.).max(0.)))
}
