use super::*;

/// The same pair of samples over four independent backdrops. Horizontal
/// movement changes the source behind both samples without moving the labels.
fn sample(g: Glass, w: f32, h: f32, style: Material, photo: bool) -> El {
    let clear = matches!(style, Material::Clear | Material::ClearLarge);
    let (name, detail) = match style {
        Material::RegularSmall => ("常规小面板", "紧凑型表面"),
        Material::RegularMedium => ("常规中面板", "悬浮控件"),
        Material::Clear => ("通透", "最小扩散"),
        Material::ClearLarge => ("通透大面板", "更深的折射"),
        _ => ("常规大面板", "大面积表面"),
    };
    let base = el()
        .key(if clear { "clear" } else { "regular" })
        .size(w, h)
        .center()
        .role("button")
        .focusable(true)
        .label(format!("{name} 玻璃，更换壁纸"))
        .on_press(|s: &mut Studio, tx: &mut Tx| {
            s.wallpaper = (s.wallpaper + 1) % 4;
            tx.haptic(rune::Haptic::Selection);
        })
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
    let pane = g.material(el().size(w, h).center(), 32., style);
    let ink = if clear && photo && !g.reduced_transparency {
        Color::srgb(0x10141b)
    } else {
        g.ink()
    };
    let line = |text: &str, size: f32, weight: f32, alpha: f32| {
        let caption = g
            .content_label(text, size, weight, ink.alpha(alpha))
            .max_w((w - 48.).max(1.))
            .truncate()
            .a11y_hidden();
        if clear && !g.reduced_transparency {
            let shadow = if !g.dark || photo {
                Color::WHITE
            } else {
                Color::BLACK
            };
            caption.text_shadow(0., 0.5, 4., shadow.alpha(0.62))
        } else {
            caption
        }
    };
    let captions = col()
        .w((w - 48.).max(1.))
        .items_start()
        .gap(8.)
        .child(line(name, 22., 500., 1.))
        .child(line(detail, 15., 400., 0.71));
    g.pressable_pane(base, pane.child(captions))
}

pub(super) fn page(s: &Studio, g: Glass, b: Bounds, window: (f32, f32), w: f32, bar: El) -> El {
    // Photo can be selected immediately. Start decoding when its selector
    // is visible, without loading the gallery artwork in a host's own scene.
    #[cfg(target_os = "android")]
    let _ = s.lagoon.prepare();
    let (width, height) = window;
    let x = b.x + (b.width - w) * 0.5;
    let h = (g.type_size(22.) + g.type_size(15.) + 64.).max(148.);
    let styles = [
        Material::RegularSmall,
        Material::RegularMedium,
        Material::RegularLarge,
    ];
    let grade = s.regular_size.min(styles.len() - 1);
    let grade_picker = el()
        .size(w, 50.)
        .center()
        .child(s.controls(g).glass_segments(
            "grade",
            &["小", "中", "大"],
            w,
            grade,
            |s: &mut Studio, n| s.regular_size = n,
        ));
    let clear = if styles[grade] == Material::RegularLarge {
        Material::ClearLarge
    } else {
        Material::Clear
    };
    let specimen = s.sample_glass(g);
    let hero = col()
        .w(w)
        .gap(20.)
        .pt(14.)
        .pb(20.)
        .child(sample(specimen, w, h, styles[grade], s.wallpaper >= 2))
        .child(sample(specimen, w, h, clear, s.wallpaper >= 2))
        .child(grade_picker)
        .child(g.button(
            "open-detail",
            "外观",
            w,
            Emphasis::Regular,
            |s: &mut Studio| s.detail.push(),
        ))
        .child(g.button(
            "tune",
            "微调",
            w,
            Emphasis::Prominent,
            |s: &mut Studio| s.sheet.show(Detent::Medium),
        ));
    let labels = ["珍珠", "冰川", "海岸", "照片"];
    let strip = el()
        .size(w - 60., 52.)
        .center()
        .child(s.controls(g).glass_segments(
            "wallpaper",
            &labels,
            w - 60.,
            s.wallpaper,
            |s: &mut Studio, n| s.wallpaper = n,
        ));

    let heart = g.icon_button(
        "favorite",
        if s.saved {
            "取消收藏"
        } else {
            "收藏"
        },
        if s.saved { &ic::CHECK } else { &ic::HEART },
        |s: &mut Studio| s.saved = !s.saved,
    );
    let content = hero.child(row().gap(12.).center_y().child(strip).child(heart));
    el().size(width, height)
        .child(
            g.scroll_edges(
                col()
                    // Keep the scroll viewport wider than the plate. The
                    // exterior shadow must be free to reach the safe edges.
                    .absolute(b.x, b.y + 64.)
                    .size(b.width, (b.height - 64.).max(1.))
                    .items_center()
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
                    "材质",
                    17.,
                    500.,
                    if s.wallpaper == 3 {
                        Color::WHITE
                    } else {
                        g.ink()
                    },
                )),
        )
        .child(
            g.icon_button("catalog", "全部组件", &ic::GRID, |s: &mut Studio| {
                s.catalog.navigation.push()
            })
            .absolute(x, b.y + 9.),
        )
        .child(bar.absolute(x, b.y + (b.height - 74.).max(0.)))
}
