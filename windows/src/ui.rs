mod presentation;
mod windows;
use crate::{icons::Mark, model::*, paint::*, wallpaper};
use Action::*;
use tiny_skia::{Pixmap, PixmapPaint, Transform};

pub fn draw(f: &mut Resources, m: &Model, s: Surface, scale: f32, sampled: bool) -> Frame {
    let mut p = Canvas::new(f, m, s, scale, sampled);
    match s {
        Surface::Bar if !m.desktop() => (),
        Surface::Bar => bar(&mut p, m),
        Surface::Dock if !m.desktop() => windows::shelf(&mut p, m),
        Surface::Dock => dock(&mut p, m),
        Surface::Pop => {
            if let Some(panel) = m.visible_panel() {
                let r = area(12., 10., p.origin.w - 24., p.origin.h - 26.);
                if panel != Panel::Center {
                    p.glass(r, 30., true);
                }
                match panel {
                    Panel::Center => center(&mut p, m),
                    Panel::Quick => windows::quick(&mut p, m),
                    Panel::Home | Panel::Go => menu(&mut p, m, panel),
                    Panel::Search | Panel::Windows => list(&mut p, m, panel),
                    _ => settings(&mut p, m, panel),
                }
            }
        }
    }
    presentation::feedback(&mut p, m, s);
    p.finish()
}

fn bar(p: &mut Canvas, m: &Model) {
    p.glass(area(0., 0., m.w, BAR), 0., false);

    let fg = if p.prefs.solid { p.fg } else { WHITE };
    let mut button = |r: Area, a: Action, icon: Option<Mark>, text: &str, bold: bool| {
        if m.hover == Some(a) || m.panel.is_some() && m.panel.map(Open) == Some(a) {
            p.rect(r.inset(1.), 7., alpha(fg, 40));
        }
        if let Some(mark) = icon {
            p.mark(mark, r.x + r.w / 2., 16.8, 19., alpha(BLACK, 75));
            p.mark(mark, r.x + r.w / 2., 16., 19., fg);
        } else {
            p.center(r.x + r.w / 2., 16.8, text, 13.5, bold, alpha(BLACK, 100));
            p.center(r.x + r.w / 2., 16., text, 13.5, bold, fg);
        }
        p.touch(r, a);
    };
    button(
        area(7., 1., 35., 30.),
        Open(Panel::Home),
        Some(Mark::Drop),
        "",
        false,
    );
    let label = if m.status.active.is_empty() {
        "Desktop"
    } else {
        &m.status.active
    };
    let short: String = label.chars().take(18).collect();
    let w = if m.w >= 750. {
        (short.chars().count() as f32 * 8.6 + 18.).min(178.)
    } else {
        0.
    };
    if w > 0. {
        button(
            area(42., 1., w, 30.),
            Open(Panel::Windows),
            None,
            &short,
            true,
        );
    }
    if m.w > 600. {
        button(
            area(42. + w, 1., 46., 30.),
            Open(Panel::Go),
            None,
            "Go",
            false,
        );
        button(
            area(88. + w, 1., 77., 30.),
            Open(Panel::Windows),
            None,
            "Window",
            false,
        );
        if m.w > 860. {
            button(
                area(165. + w, 1., 75., 30.),
                Open(Panel::Settings),
                None,
                "Settings",
                false,
            );
        }
    }
    let mut x = m.w - 159.;
    button(
        area(x, 1., 151., 30.),
        System("ms-settings:dateandtime"),
        None,
        &m.status.clock,
        false,
    );
    for (mark, action) in [
        (Mark::Tune, Open(Panel::Center)),
        (Mark::Glass, Open(Panel::Search)),
        (Mark::Wifi, System("ms-settings:network-wifi")),
        (Mark::Audio, System("ms-settings:sound")),
    ] {
        x -= 36.;
        button(area(x, 1., 36., 30.), action, Some(mark), "", false);
    }
    if let Some(level) = m.status.battery {
        x -= 37.;
        p.mark(Mark::Battery, x + 17., 16., 24., fg);
        if level > 0 {
            p.rect(area(x + 8., 12., 15. * level as f32 / 100., 8.), 1.5, fg);
        }
        p.touch(area(x, 0., 36., BAR), System("ms-settings:powersleep"));
    }
    if !m.notice().is_empty() && m.w > 830. {
        let start = 260. + w;
        p.fit(start, 16., x - start - 5., m.notice(), 12., true, fg);
    }
}
fn dock(p: &mut Canvas, m: &Model) {
    let icons = m.icons();
    let first = icons.first().unwrap().1;
    let h = m.size() + 24.;
    let base = area(
        first.x - 13.,
        p.origin.h - h - 12.,
        p.origin.w - first.x * 2. + 26.,
        h,
    );
    p.glass(base, h * 0.40, false);
    let mut label = None;
    for (app, r) in icons {
        if app == App::Bin && r.x > first.x + 2. {
            p.rect(
                area(r.x - 10., base.y + 12., 1., h - 24.),
                0.,
                alpha(p.fg, 81),
            );
        }
        let pressure = m.pressure(Surface::Dock, Launch(app));
        let mut tile = r.inset(r.w * pressure * 0.056);
        tile.y += 3. * pressure;
        p.launcher(app, tile, &m.status);
        let a = Launch(app);
        p.touch(
            area(r.x - 5., r.y - 4., r.w + 10., base.y + h - r.y + 4.),
            a,
        );
        if m.hover == Some(a) {
            label = Some((r, app.name()));
        }
        if m.tasks
            .iter()
            .any(|t| t.title.to_lowercase().contains(&app.name().to_lowercase()))
        {
            p.dot(r.x + r.w / 2., base.y + base.h - 6.5, 2., p.fg);
        }
    }
    if let Some((r, name)) = label {
        let w = p.measure(name, 12., true) + 24.;
        let x = (r.x + r.w * 0.5 - w / 2.).clamp(9., p.origin.w - w - 9.);
        let y = (r.y - 39.).max(3.);
        p.rect(
            area(x, y, w, 26.),
            12.,
            if p.prefs.light {
                alpha(WHITE, 248)
            } else {
                (0x172132, 239)
            },
        );
        p.rim(area(x, y, w, 26.), 12., 0.9, alpha(WHITE, 78));
        p.center(x + w * 0.5, y + 13., name, 12., true, p.fg);
    }
}

fn icon(p: &mut Canvas, m: &Model, x: f32, y: f32, mark: Mark, a: Action) {
    if m.hover == Some(a) {
        p.dot(x, y, 14., alpha(p.fg, 38));
    }
    p.mark(mark, x, y, 17., p.fg);
    p.touch(area(x - 15., y - 15., 30., 30.), a);
}
fn pill(p: &mut Canvas, m: &Model, r: Area, label: &str, a: Action, accent: bool) {
    let hot = m.hover == Some(a);
    if accent {
        p.rect(r, r.h / 2., if hot { (0x389fff, 255) } else { BLUE });
    } else {
        p.tile(r, r.h / 2., hot);
    }
    p.center(
        r.x + r.w / 2.,
        r.y + r.h / 2.,
        label,
        13.,
        true,
        if accent { WHITE } else { p.fg },
    );
    p.touch(r, a);
}
#[allow(clippy::too_many_arguments)] // Bounds, glyph, label, binding and live value.
fn slider(
    p: &mut Canvas,
    m: &Model,
    x: f32,
    y: f32,
    w: f32,
    mark: Mark,
    name: &str,
    a: Action,
    value: u8,
) {
    p.text(x + 4., y + 8., name, 13.5, true, p.fg);
    let s = format!("{value}%");
    let tw = p.measure(&s, 12., false);
    p.text(x + w - 4. - tw, y + 8., &s, 12., false, p.sub);
    let r = area(x, y + 22., w, 28.);
    p.rect(r, 16., alpha(BLACK, 60));
    p.rim(r, 16., 0.8, alpha(WHITE, 55));
    let fill = w * (value as f32 * 0.01);
    if fill > 0. {
        p.rect(area(x, y + 22., fill, 28.), 16., WHITE);
    }
    p.mark(
        mark,
        x + 18.,
        y + 36.,
        17.,
        if fill > 21. { (0x435065, 255) } else { WHITE },
    );
    if m.hover == Some(a) {
        p.rim(r, 16., 1.4, WHITE);
    }
    p.touch(r, a);
    if a == Volume {
        p.touch(area(x, y, 86., 21.), Mute);
    }
}

fn center(p: &mut Canvas, m: &Model) {
    use crate::optics::{
        Lens,
        Material::{Control, Regular},
    };
    let fg = p.fg;
    let left = |i: usize| area(16., 12. + 60. * i as f32, 160., 51.);
    let media = area(185., 12., 160., 111.);
    let mini = |i: usize| area(185. + 84. * i as f32, 132., 76., 51.);
    let shortcut = |i: usize| area(16. + 84. * i as f32, 192., 76., 71.);
    let start = 192. + if m.prefs.shortcuts { 80. } else { 0. };
    let wide = |y: f32| area(16., y, 329., 67.);
    let edit = area(
        118.,
        start + 76. + if m.prefs.sound { 76. } else { 0. } + 4.,
        126.,
        34.,
    );
    let mut lenses = vec![
        Lens(media, 30., Regular),
        Lens(wide(start), 33.5, Regular),
        Lens(edit, 17., Regular),
    ];
    for i in 0..3 {
        lenses.push(Lens(left(i), 25.5, Control));
    }
    for i in 0..2 {
        lenses.push(Lens(mini(i), 25.5, Control));
    }
    if m.prefs.shortcuts {
        for i in 0..4 {
            lenses.push(Lens(shortcut(i), 32., Control));
        }
    }
    if m.prefs.sound {
        lenses.push(Lens(wide(start + 76.), 33.5, Regular));
    }
    p.lenses(lenses);
    let hot = |p: &mut Canvas, r: Area, a: Action| {
        if m.hover == Some(a) {
            p.rect(r.inset(1.), r.h.min(64.) / 2., alpha(WHITE, 67));
        }
        p.touch(r, a);
    };
    for (i, (mark, label, sub, a)) in [
        (
            Mark::Wifi,
            "Wi-Fi",
            m.status.network.as_deref().unwrap_or("Networks"),
            System("ms-settings:network-wifi"),
        ),
        (
            Mark::Bluetooth,
            "Bluetooth",
            "Devices",
            System("ms-settings:bluetooth"),
        ),
        (
            Mark::Moon,
            "Focus",
            "Notifications",
            System("ms-settings:quiethours"),
        ),
    ]
    .into_iter()
    .enumerate()
    {
        let r = left(i);
        hot(p, r, a);
        let active = i == 0 && m.status.network.is_some();
        let cx = r.x + 26.;
        let cy = r.y + 25.5;
        p.dot(
            cx,
            cy,
            18.,
            if active {
                (0x007aff, 255)
            } else {
                alpha(fg, 23)
            },
        );
        p.mark(mark, cx, cy, 20., if active { WHITE } else { fg });
        p.text(r.x + 52., r.y + 17.5, label, 13.6, true, fg);
        p.fit(r.x + 52., r.y + 34., 95., sub, 11.8, false, p.sub);
    }
    if m.prefs.media {
        let info = m.status.media.as_ref();
        p.gradient(
            area(200., 27., 36., 36.),
            9.,
            &[(0xff7e68, 255), (0xf1155d, 255)],
            0.15,
        );
        p.mark(Mark::Note, 218., 45., 24., WHITE);
        p.fit(
            245.,
            37.,
            88.,
            info.map_or("Media", |i| &i.title),
            13.2,
            true,
            fg,
        );
        p.fit(
            245.,
            53.,
            88.,
            info.map_or("Not playing", |i| &i.artist),
            11.8,
            false,
            p.sub,
        );
        for (x, mark, cmd) in [
            (222., Mark::Prev, MediaOp::Previous),
            (
                265.,
                if info.is_some_and(|i| i.playing) {
                    Mark::Pause
                } else {
                    Mark::Play
                },
                MediaOp::Play,
            ),
            (308., Mark::Next, MediaOp::Next),
        ] {
            if info.is_some() {
                let a = Player(cmd);
                if m.hover == Some(a) {
                    p.dot(x, 90., 17., alpha(fg, 35));
                }
                p.mark(
                    mark,
                    x,
                    90.,
                    if cmd == MediaOp::Play { 24. } else { 21. },
                    fg,
                );
                p.touch(area(x - 18., 72., 36., 36.), a);
            } else {
                p.mark(mark, x, 90., 20., alpha(fg, 100));
            }
        }
    } else {
        p.center(265., 47., &m.status.month, 14., true, p.sub);
        p.center(265., 82., &m.status.day, 36., false, fg);
    }
    for (i, (mark, a)) in [
        (Mark::Screen, System("ms-settings:display")),
        (Mark::Gear, Open(Panel::Settings)),
    ]
    .into_iter()
    .enumerate()
    {
        let r = mini(i);
        hot(p, r, a);
        p.mark(mark, r.x + 38., r.y + 25.5, 23., fg);
    }
    if m.prefs.shortcuts {
        for (i, (mark, name, a)) in [
            (Mark::Sun, "Theme", Switch(Toggle::Light)),
            (Mark::Windows, "Windows", Open(Panel::Windows)),
            (Mark::Picture, "Wallpaper", Open(Panel::Wallpaper)),
            (
                Mark::Keyboard,
                "Keyboard",
                System("ms-settings:easeofaccess-keyboard"),
            ),
        ]
        .into_iter()
        .enumerate()
        {
            let r = shortcut(i);
            hot(p, r, a);
            p.mark(mark, r.x + 38., r.y + 27., 23., fg);
            p.center(r.x + 38., r.y + 51., name, 11., false, fg);
        }
    }
    slider(
        p,
        m,
        33.,
        start + 6.,
        295.,
        Mark::Drop,
        "Glass tint",
        Tint,
        m.prefs.tint,
    );
    if m.prefs.sound {
        if let Some((v, muted)) = m.status.volume {
            slider(
                p,
                m,
                33.,
                start + 82.,
                295.,
                if muted { Mark::Mute } else { Mark::Audio },
                if muted { "Unmute" } else { "Sound" },
                Volume,
                v,
            );
        } else {
            let r = wide(start + 76.);
            hot(p, r, System("ms-settings:sound"));
            p.center(180., r.y + 33.5, "Open sound settings", 14., true, fg);
        }
    }
    hot(p, edit, Open(Panel::Edit));
    p.center(181., edit.y + 17., "Edit Controls", 13., true, fg);
}
fn row(p: &mut Canvas, m: &Model, y: f32, k: Mark, label: &str, a: Action) {
    let r = area(22., y, p.origin.w - 44., 42.);
    if m.hover == Some(a) {
        p.rect(r, 12., alpha(p.fg, 34));
    }
    p.mark(k, 46., y + 21., 19., p.fg);
    p.text(67., y + 21., label, 14., false, p.fg);
    let x = p.origin.w - 49.;
    if let Switch(t) = a {
        let on = *m.style().flag(t);
        p.rect(
            area(x - 18., y + 10., 38., 22.),
            11.,
            if on { BLUE } else { alpha(BLACK, 78) },
        );
        p.dot(x + if on { 9. } else { -7. }, y + 21., 9., WHITE);
    } else if matches!(a, Open(_)) {
        p.mark(Mark::Right, x, y + 21., 14., p.sub);
    }
    p.touch(r, a);
}
fn menu(p: &mut Canvas, m: &Model, panel: Panel) {
    let items = if panel == Panel::Home {
        [
            (Mark::Glass, "Search", Open(Panel::Search)),
            (Mark::Tune, "Control Center", Open(Panel::Center)),
            (Mark::Gear, "Settings", Open(Panel::Settings)),
            (Mark::Picture, "Wallpapers", Open(Panel::Wallpaper)),
            (Mark::Power, "Quit LiquidDroid", Exit),
        ]
    } else {
        [
            (Mark::Folder, "File Explorer", Launch(App::Files)),
            (Mark::Glass, "Search", Open(Panel::Search)),
            (Mark::Grid, "All apps", System("shell:AppsFolder")),
            (Mark::Terminal, "Terminal", Launch(App::Terminal)),
            (Mark::Trash, "Recycle Bin", Launch(App::Bin)),
        ]
    };
    for (i, (k, s, a)) in items.into_iter().enumerate() {
        row(p, m, 19. + 42. * i as f32, k, s, a);
    }
}
fn list(p: &mut Canvas, m: &Model, panel: Panel) {
    let search = panel == Panel::Search;
    let fg = p.fg;
    let w = p.origin.w;
    let top = if search { 79. } else { 56. };
    if search {
        p.mark(Mark::Glass, 50., 44., 27., fg);
        p.fit(
            78.,
            44.,
            w - 151.,
            if m.query.is_empty() {
                "Search apps, windows and settings"
            } else {
                &m.query
            },
            23.,
            false,
            if m.query.is_empty() { p.sub } else { fg },
        );
        p.rect(area(31., 71., w - 62., 1.), 0., alpha(fg, 42));
    } else {
        p.text(36., 34., "Windows", 18., true, fg);
    }
    icon(p, m, w - 41., top / 2. + 4., Mark::Close, Dismiss);
    let results = m.results();
    let start = m.cursor / ROWS * ROWS;
    let n = results.len();
    if n == 0 {
        p.center(
            w / 2.,
            160.,
            if search {
                "No matching apps, windows or settings"
            } else {
                "No other windows"
            },
            15.,
            false,
            p.sub,
        );
    }
    for (i, (title, a)) in results.into_iter().enumerate().skip(start).take(ROWS) {
        let y = top + 38. * (i - start) as f32;
        let r = area(23., y, w - 46., 37.);
        if m.cursor == i || m.hover == Some(a) {
            p.rect(
                r,
                11.,
                if m.cursor == i {
                    alpha(BLUE, 208)
                } else {
                    alpha(fg, 32)
                },
            );
        }
        let ink = if m.cursor == i { WHITE } else { fg };
        let (mark, label) = match a {
            Window(..) => (Mark::Windows, "Window"),
            Shortcut(_) => (Mark::Grid, "Start menu"),
            Open(Panel::Center) => (Mark::Tune, "Control"),
            Open(Panel::Wallpaper) => (Mark::Picture, "Settings"),
            Open(Panel::Dock) => (Mark::Grid, "Settings"),
            System(_) => (Mark::Gear, "Settings"),
            _ => (Mark::Star, "App"),
        };
        if let Launch(app) = a {
            p.launcher(app, area(34., y + 6., 24., 24.), &m.status);
        } else {
            p.mark(mark, 46., y + 18., 18., ink);
        }
        p.fit(68., y + 18., w - 220., title, 14., false, ink);
        p.touch(r, a);
        if search {
            p.text(w - 122., y + 18., label, 12., false, alpha(ink, 185));
        } else if let Window(idx, _) = a {
            for (x, k, op) in [
                (w - 112., Mark::Minus, WindowOp::Minimize),
                (
                    w - 79.,
                    if m.tasks[idx].maximized {
                        Mark::Down
                    } else {
                        Mark::Up
                    },
                    WindowOp::Maximize,
                ),
                (w - 46., Mark::Close, WindowOp::Close),
            ] {
                icon(p, m, x, y + 18., k, Window(idx, op));
            }
        }
    }
    let foot = top + ROWS as f32 * 38. + 14.;
    p.text(
        38.,
        foot,
        &format!("{} of {n}", if n > 0 { m.cursor + 1 } else { 0 }),
        12.,
        false,
        p.sub,
    );
    if start > 0 {
        icon(p, m, w - 82., foot, Mark::Up, Page(-1));
    }
    if start + ROWS < n {
        icon(p, m, w - 46., foot, Mark::Down, Page(1));
    }
    if !search {
        p.center(
            w * 0.5,
            foot,
            "Minimize    Resize    Close",
            11.5,
            false,
            p.sub,
        );
    }
}

fn settings(p: &mut Canvas, m: &Model, panel: Panel) {
    let fg = p.fg;
    let title = match panel {
        Panel::Dock => "Dock",
        Panel::Wallpaper => "Wallpapers",
        Panel::Edit => "Edit Controls",
        Panel::System => "Windows settings",
        Panel::Preferences => "Appearance and motion",
        _ => "Settings",
    };
    icon(
        p,
        m,
        42.,
        39.,
        Mark::Left,
        Open(if panel == Panel::Settings && !m.desktop() {
            Panel::Quick
        } else if matches!(panel, Panel::Settings | Panel::Edit) {
            Panel::Center
        } else {
            Panel::Settings
        }),
    );
    p.center(198., 39., title, 17., true, fg);
    icon(p, m, 353., 39., Mark::Close, Dismiss);
    match panel {
        Panel::Settings => windows::settings_home(p, m),
        Panel::System => windows::settings_pages(p, m),
        Panel::Wallpaper => {
            for (i, name) in wallpaper::NAMES.into_iter().enumerate() {
                let x = 34. + i as f32 * 112.;
                let r = area(x, 73., 104., 67.);
                let thumb = wallpaper::render(i, (r.w * p.scale) as u32, (r.h * p.scale) as u32);
                p.pix.draw_pixmap(
                    (x * p.scale) as i32,
                    (r.y * p.scale) as i32,
                    thumb.as_ref(),
                    &PixmapPaint::default(),
                    Transform::identity(),
                    None,
                );
                if i == m.prefs.wallpaper {
                    p.rim(r.inset(-2.), 2., 2.4, BLUE);
                }
                p.center(x + 52., 159., name, 13., true, fg);
                p.touch(area(x, 70., 104., 104.), Choose(i));
            }
            p.text(
                35.,
                204.,
                "Use on the primary display until exit.",
                14.,
                true,
                fg,
            );
            p.text(
                35.,
                228.,
                "Choose a static picture in Windows first.",
                13.,
                false,
                p.sub,
            );
            pill(
                p,
                m,
                area(34., 258., 328., 40.),
                "Apply wallpaper",
                Apply,
                true,
            );
            if m.can_restore {
                pill(
                    p,
                    m,
                    area(34., 309., 328., 40.),
                    "Restore previous picture",
                    Restore,
                    false,
                );
            }
            pill(
                p,
                m,
                area(34., if m.can_restore { 366. } else { 309. }, 328., 40.),
                "Windows personalization",
                System("ms-settings:personalization-background"),
                false,
            );
        }
        Panel::Dock => {
            p.text(35., 84., "Icon size", 14., true, fg);
            icon(p, m, 246., 84., Mark::Minus, Size(-4));
            p.center(290., 84., &format!("{} px", m.prefs.size), 13., false, fg);
            icon(p, m, 338., 84., Mark::Plus, Size(4));
            row(
                p,
                m,
                108.,
                Mark::Glass,
                "Magnify icons",
                Switch(Toggle::Zoom),
            );
            p.text(35., 181., "Show in Dock", 14., true, fg);
            for (j, (i, a)) in APPS
                .iter()
                .enumerate()
                .filter(|(_, a)| **a != App::Search)
                .enumerate()
            {
                let x = 34. + (j % 2) as f32 * 169.;
                let y = 203. + (j / 2) as f32 * 42.;
                let on = m.prefs.pins & (1 << i) != 0;
                p.dot(x + 10., y + 18., 10., if on { BLUE } else { alpha(fg, 39) });
                if on {
                    p.mark(Mark::Check, x + 10., y + 18., 14., WHITE);
                }
                p.text(x + 30., y + 18., a.name(), 13.3, false, fg);
                p.touch(area(x, y, 164., 37.), DockItem(i));
            }
        }
        Panel::Edit => {
            row(
                p,
                m,
                75.,
                Mark::Grid,
                "Shortcuts",
                Switch(Toggle::Shortcuts),
            );
            row(
                p,
                m,
                122.,
                Mark::Note,
                "Show media instead of date",
                Switch(Toggle::Media),
            );
            row(
                p,
                m,
                169.,
                Mark::Audio,
                "Sound slider",
                Switch(Toggle::Sound),
            );
            slider(
                p,
                m,
                35.,
                241.,
                326.,
                Mark::Drop,
                "Glass tint",
                Tint,
                m.prefs.tint,
            );
            pill(
                p,
                m,
                area(34., 366., 328., 40.),
                "Done",
                Open(Panel::Center),
                true,
            );
        }
        _ => {
            for (i, (k, s, a)) in [
                (
                    Mark::Windows,
                    "Follow Windows appearance",
                    Switch(Toggle::Follow),
                ),
                (Mark::Sun, "Light appearance", Switch(Toggle::Light)),
                (Mark::Moon, "Reduce motion", Switch(Toggle::Reduce)),
                (Mark::Drop, "Reduce transparency", Switch(Toggle::Solid)),
                (Mark::Tune, "Edit Control Center", Open(Panel::Edit)),
                (
                    Mark::Screen,
                    "Windows visual effects",
                    System("ms-settings:easeofaccess-visualeffects"),
                ),
                (
                    Mark::Gear,
                    "Colors and transparency",
                    System("ms-settings:colors"),
                ),
            ]
            .into_iter()
            .enumerate()
            {
                row(p, m, 64. + 44. * i as f32, k, s, a);
            }
        }
    }
}

pub fn composite(
    background: &Pixmap,
    frames: &[Option<Frame>; 3],
    m: &Model,
    scale: f32,
) -> Pixmap {
    let mut result = background.clone();
    for s in SURFACES {
        if let Some(frame) = &frames[s as usize] {
            let r = m.bounds(s);
            result.draw_pixmap(
                (r.x * scale).round() as i32,
                (r.y * scale).round() as i32,
                frame.pixels.as_ref(),
                &PixmapPaint::default(),
                Transform::identity(),
                None,
            );
        }
    }
    result
}
