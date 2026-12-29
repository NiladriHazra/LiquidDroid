use super::*;

pub(super) fn shelf(p: &mut Canvas, m: &Model) {
    let base = area(10., 11., 232., 58.);
    p.lenses(vec![crate::optics::Lens(
        base,
        28.,
        crate::optics::Material::Control,
    )]);
    let actions = [
        (Mark::Drop, Panel::Quick),
        (Mark::Glass, Panel::Search),
        (Mark::Windows, Panel::Windows),
        (Mark::Tune, Panel::Center),
        (Mark::Gear, Panel::Settings),
    ];
    for (i, (k, panel)) in actions.into_iter().enumerate() {
        let x = 39. + i as f32 * 44.;
        let a = Open(panel);
        let hot = m.hover == Some(a) || m.panel == Some(panel);
        if i == 0 {
            p.gradient(
                area(x - 20., 20., 40., 40.),
                20.,
                &[(0x59baff, 255), (0x136bea, 255)],
                0.15,
            );
            p.rim(area(x - 20., 20., 40., 40.), 20., 1., alpha(WHITE, 140));
        } else {
            let plate = if p.prefs.light {
                WHITE
            } else {
                (0x0c1628, 255)
            };
            p.dot(x, 40., 19., alpha(plate, if hot { 119 } else { 38 }));
            if hot {
                p.rim(area(x - 19., 21., 38., 38.), 19., 0.9, alpha(WHITE, 120));
            }
        }
        let pressed = m.pressure(Surface::Dock, a);
        if i != 0 && !p.prefs.solid {
            p.mark(
                k,
                x,
                40.8,
                22. - pressed * 3.,
                alpha(if p.prefs.light { WHITE } else { BLACK }, 125),
            );
        }
        p.mark(
            k,
            x,
            40.,
            22. - pressed * 3.,
            if i == 0 { WHITE } else { p.fg },
        );
        p.touch(area(x - 21., 19., 42., 42.), a);
    }
    if !m.notice().is_empty() {
        p.rect(area(5., 0., 242., 23.), 11., (0x16181b, 244));
        p.fit(14., 11., 223., m.notice(), 11., true, WHITE);
    }
}

pub(super) fn quick(p: &mut Canvas, m: &Model) {
    p.text(36., 44., "Glass for Windows", 18.5, true, p.fg);
    icon(p, m, 316., 44., Mark::Gear, Open(Panel::Settings));
    icon(p, m, 348., 44., Mark::Close, Dismiss);
    let query = Open(Panel::Search);
    p.tile(area(31., 74., 324., 44.), 22., m.hover == Some(query));
    p.mark(Mark::Glass, 54., 96., 17., p.fg);
    p.text(
        74.,
        96.,
        "Search apps, windows and settings",
        13.,
        false,
        p.fg,
    );
    p.touch(area(31., 74., 324., 44.), query);
    for (i, (k, label, a)) in [
        (Mark::Folder, "Files", Launch(App::Files)),
        (Mark::Windows, "Windows", Open(Panel::Windows)),
        (Mark::Screen, "Display", System("ms-settings:display")),
        (Mark::Tune, "Controls", Open(Panel::Center)),
    ]
    .into_iter()
    .enumerate()
    {
        let x = 69. + i as f32 * 83.;
        let r = area(x - 38., 137., 76., 72.);
        p.tile(r, 19., m.hover == Some(a));
        p.mark(k, x, 162., 22., p.fg);
        p.center(x, 190., label, 11.8, true, p.fg);
        p.touch(r, a);
    }
    p.text(35., 236., "Windows settings", 13.5, true, p.sub);
    for (i, (k, s, a)) in [
        (Mark::Audio, "Sound and output", System("ms-settings:sound")),
        (
            Mark::Grid,
            "Installed apps",
            System("ms-settings:appsfeatures"),
        ),
        (Mark::Gear, "More settings", Open(Panel::System)),
    ]
    .into_iter()
    .enumerate()
    {
        row(p, m, 248. + i as f32 * 39., k, s, a);
    }
    pill(
        p,
        m,
        area(32., 372., 193., 29.),
        if m.reservation.pending() {
            "Retry Glass desktop"
        } else {
            "Switch to Glass desktop"
        },
        Mode(Experience::Desktop),
        false,
    );
    pill(p, m, area(239., 372., 115., 29.), "Quit", Exit, false);
}
pub(super) fn settings_home(p: &mut Canvas, m: &Model) {
    let selected = m.prefs.mode == Experience::Desktop;
    for (i, title, desc, mode) in [
        (
            0,
            "Glass for Windows",
            "Keep the taskbar and add quick tools",
            Experience::Windows,
        ),
        (
            1,
            "Glass desktop",
            if m.reservation.pending() {
                "Menu bar unavailable. Select to retry."
            } else {
                "Add the menu bar and animated dock"
            },
            Experience::Desktop,
        ),
    ] {
        let on = selected == (i == 1);
        let y = 67. + i as f32 * 66.;
        let r = area(29., y, 338., 60.);
        let action = Mode(mode);
        p.tile(r, 18., m.hover == Some(action));
        if on {
            p.rim(r, 18., 1.6, BLUE);
        }
        p.dot(54., y + 30., 11., if on { BLUE } else { alpha(p.fg, 28) });
        if on {
            p.mark(Mark::Check, 54., y + 30., 14., WHITE);
        }
        p.text(76., y + 20., title, 14.5, true, p.fg);
        p.text(76., y + 40., desc, 12., false, p.sub);
        p.touch(r, action);
    }
    for (i, (k, s, a)) in [
        (Mark::Sun, "Appearance and motion", Open(Panel::Preferences)),
        (Mark::Grid, "Dock and launchers", Open(Panel::Dock)),
        (Mark::Picture, "Wallpapers", Open(Panel::Wallpaper)),
        (Mark::Windows, "Windows settings", Open(Panel::System)),
        (Mark::Power, "Quit LiquidDroid", Exit),
    ]
    .into_iter()
    .enumerate()
    {
        row(p, m, 209. + i as f32 * 42., k, s, a);
    }
}
pub(super) fn settings_pages(p: &mut Canvas, m: &Model) {
    for (i, &(title, uri)) in SETTINGS[..16].iter().enumerate() {
        let x = 29. + (i % 2) as f32 * 172.;
        let y = 69. + (i / 2) as f32 * 39.;
        let a = System(uri);
        let r = area(x, y, 165., 35.);
        p.tile(r, 13., m.hover == Some(a));
        let label = if uri == "ms-settings:easeofaccess-visualeffects" {
            "Visual effects"
        } else {
            title
        };
        p.fit(x + 11., y + 18., 146., label, 12., false, p.fg);
        p.touch(r, a);
    }
    pill(
        p,
        m,
        area(32., 390., 331., 32.),
        "Open Windows Settings",
        System("ms-settings:"),
        false,
    );
}
