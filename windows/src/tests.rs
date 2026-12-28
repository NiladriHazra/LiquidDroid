use crate::{model::*, paint::Resources, ui, wallpaper};
use std::path::PathBuf;
fn model() -> Model {
    Model::new(1280.,800.,Prefs{mode:Experience::Desktop,follow:false,..Prefs::default()})
}

#[test]
fn prefs_round_trip_and_clamp_corrupt_values() {
    let mut m = model();
    for a in [
        Action::Switch(Toggle::Reduce),
        Action::Switch(Toggle::Light),
        Action::Size(4),
        Action::Choose(2),
        Action::DockItem(4),
        Action::Tint,
    ] {
        assert_eq!(m.act(a, 81), None);
    }
    assert_eq!(Prefs::parse(&m.prefs.encode()), m.prefs);
    let p = Prefs::parse("size=1\ntint=150\npins=0\nwallpaper=88\nzoom=oops\ncmd=anything");
    assert_eq!(
        (p.size, p.tint, p.pins, p.wallpaper, p.zoom),
        (36, 100, 2, 2, true)
    );
}
#[test]
fn motion_tracks_retarget_without_jumping_and_settle() {
    let mut m = model();
    let center = m.bounds(Surface::Dock).w / 2.;
    m.aim(Some((center, 125.)));
    assert!(m.moving());
    m.time = 0.06;
    let before = m.lifts[5].sample(m.time);
    m.aim(None);
    let after = m.lifts[5].sample(m.time);
    assert!((before.0 - after.0).abs() < 1e-4 && (before.1 - after.1).abs() < 1e-3);
    m.time = 2.;
    assert!(!m.moving());
    m.prefs.reduce = true;
    m.aim(Some((center, 127.)));
    assert!(!m.moving());
    assert!(m.icons().iter().all(|(_, r)| r.w == m.size()));
}
#[test]
fn dock_layout_stays_centered_and_separated() {
    for width in [720., 800., 1366., 1920., 3840.] {
        for pins in [2, 3, 1026, 0x7ff] {
            let mut m = model();
            m.w = width;
            m.prefs.size = 68;
            m.prefs.pins = pins;
            let b = m.bounds(Surface::Dock);
            for i in 0..24 {
                m.aim(Some((i as f32 * b.w / 24., 120.)));
                m.time += 0.03;
                let icons = m.icons();
                let first = icons.first().unwrap().1;
                let last = icons.last().unwrap().1;
                assert!(first.x >= 12. && last.x + last.w <= b.w - 12.);
                assert!((first.x + last.x + last.w - b.w).abs() <= 1.1);
                assert!(
                    icons
                        .windows(2)
                        .all(|pair| pair[1].1.x - pair[0].1.x - pair[0].1.w >= 9.9)
                );
            }
        }
    }
}
#[test]
fn search_only_returns_catalogued_targets() {
    let mut m = model();
    m.open(Some(Panel::Search));
    m.apps.push(("Neo editor".into(), PathBuf::from("Neo.lnk")));
    m.tasks.push(Task {
        title: "Open Neo".into(),
        handle: 1,
        pid: 2,
        maximized: false,
    });
    for ch in "NeO".chars() {
        m.type_char(ch);
    }
    assert_eq!(m.current(), Some(Action::Shortcut(0)));
    m.select(999);
    assert_eq!(m.current(), Some(Action::Window(0, WindowOp::Focus)));
    m.type_char('!');
    assert_eq!(m.current(), None);
    m.type_char('\u{8}');
    assert_eq!(m.cursor, 0);
    m.query = "cmd.exe /c arbitrary".into();
    assert!(m.results().is_empty());
    m.open(Some(Panel::Windows));
    assert!(m.query.is_empty());
    assert_eq!(m.results().len(), 1);
}
#[test]
fn search_paging_and_hotspot_precedence() {
    let mut m = model();
    m.open(Some(Panel::Search));
    m.act(Action::Page(1), 0);
    assert_eq!(m.cursor, ROWS);
    m.act(Action::Page(-1), 0);
    assert_eq!(m.cursor, 0);
    let row = area(10., 10., 200., 32.);
    let child = area(179., 10., 31., 32.);
    let hits = [
        (row, Action::Window(0, WindowOp::Focus)),
        (child, Action::Window(0, WindowOp::Close)),
    ];
    assert_eq!(hit(&hits, 183., 16.), Some(hits[1]));
    assert_eq!(hit(&hits, 210., 16.), None);
    assert_eq!(
        [row.percent(-20.), row.percent(110.), row.percent(300.)],
        [0, 50, 100]
    );
}
#[test]
fn controls_change_state_or_request_explicit_host_action() {
    let mut m = model();
    m.act(Action::Open(Panel::Center), 0);
    let h = m.bounds(Surface::Pop).h;
    m.act(Action::Switch(Toggle::Shortcuts), 0);
    m.act(Action::Switch(Toggle::Sound), 0);
    assert_eq!(m.bounds(Surface::Pop).h, h - 156.);
    m.act(Action::Open(Panel::Center), 0);
    assert_eq!(m.panel, None);
    m.act(Action::Launch(App::Search), 0);
    assert_eq!(m.panel, Some(Panel::Search));
    assert_eq!(
        m.act(Action::Launch(App::Files), 0),
        Some(Action::Launch(App::Files))
    );
    assert_eq!(m.act(Action::Choose(1), 0), None);
    assert_eq!(m.act(Action::Apply, 0), Some(Action::Apply));
}

#[test]
fn wallpapers_are_opaque_deterministic_and_distinct() {
    let a = wallpaper::render(0, 48, 32);
    assert_eq!(a.data(), wallpaper::render(0, 48, 32).data());
    for i in 1..3 {
        let b = wallpaper::render(i, 48, 32);
        assert_ne!(b.data(), a.data());
        assert!(b.data().as_chunks::<4>().0.iter().all(|px| px[3] == 255));
    }
}
#[test]
fn render_and_hit_test_every_surface() {
    let mut f = Resources::load().expect("Install the platform fonts described in README");
    let mut m = model();
    m.status.volume = Some((40, false));
    m.backdrop = Some(1);
    m.tasks.push(Task {
        title: "Project".into(),
        handle: 1,
        pid: 3,
        maximized: false,
    });
    for panel in [
        Panel::Home,
        Panel::Go,
        Panel::Windows,
        Panel::Center,
        Panel::Search,
        Panel::Settings,
        Panel::Wallpaper,
        Panel::Dock,
        Panel::Edit,
    ] {
        m.open(Some(panel));m.settle();
        let b = m.bounds(Surface::Pop);
        let frame = ui::draw(&mut f, &m, Surface::Pop, 1., true);
        assert!(!frame.hits.is_empty());
        for &(r, _) in &frame.hits {
            assert!(
                r.x >= 0. && r.y >= 0. && r.x + r.w <= b.w && r.y + r.h <= b.h,
                "{panel:?}: {r:?}"
            );
        }
        if panel == Panel::Center {
            assert!(frame.hits.iter().any(|(_, a)| *a == Action::Volume));
            assert!(
                frame
                    .hits
                    .iter()
                    .any(|(_, a)| *a == Action::Open(Panel::Edit))
            );
        }
        assert!(
            frame
                .pixels
                .data()
                .as_chunks::<4>()
                .0
                .iter()
                .all(|p| p[..3].iter().all(|c| *c <= p[3]))
        );
    }
    let dock = ui::draw(&mut f, &m, Surface::Dock, 1.25, false);
    assert_eq!(dock.hits.len(), APPS.len());
    assert_eq!(dock.pixels.data()[3], 0);
    for (i, (_, r)) in m.icons().iter().enumerate() {
        assert_eq!(
            hit(&dock.hits, r.x + 5., r.y + 5.).unwrap().1,
            Action::Launch(APPS[i])
        );
    }
    let frame = ui::draw(&mut f, &m, Surface::Bar, 1.5, false);
    assert_eq!(frame.pixels.width(), 1920);
}

#[test]
fn cached_dock_updates_date_theme_and_backdrop() {
    let mut f = Resources::load().expect("Install the platform fonts described in README");
    let mut m = model();
    m.status.day = "17".into();
    m.backdrop = Some(0);
    f.source(
        Some(crate::optics::Field::new(
            &wallpaper::render(0, 320, 200),
            m.w,
        )),
        None,
    );
    let draw = |f: &mut Resources, m: &Model| ui::draw(f, m, Surface::Dock, 1., true).pixels;
    let first = draw(&mut f, &m);
    assert_eq!(first.data(), draw(&mut f, &m).data());
    m.status.day = "18".into();
    let next = draw(&mut f, &m);
    assert_ne!(first.data(), next.data());
    m.backdrop = Some(1);
    f.source(
        Some(crate::optics::Field::new(
            &wallpaper::render(1, 320, 200),
            m.w,
        )),
        None,
    );
    let changed = draw(&mut f, &m);
    assert_ne!(next.data(), changed.data());
    m.prefs.light = !m.prefs.light;
    assert_ne!(changed.data(), draw(&mut f, &m).data());
}

#[test]
fn lens_bends_the_lip_and_preserves_the_flat_center() {
    use crate::optics::shift;
    assert_eq!(shift(0., 18., 32.5), 32.5);
    assert_eq!(shift(18., 18., 32.5), 0.);
    assert_eq!(shift(500., 18., 32.5), 0.);
    for distance in 0..18 {
        assert!(shift(distance as f32, 18., 32.5) > shift(distance as f32 + 1., 18., 32.5));
    }
}

#[test]
fn regular_scatter_removes_more_detail_than_clear() {
    use crate::optics::Field;
    let mut src = tiny_skia::Pixmap::new(128, 80).unwrap();
    for (i, pixel) in src.data_mut().as_chunks_mut::<4>().0.iter_mut().enumerate() {
        let v = if (i % 128) < 64 { 0 } else { 255 };
        *pixel = [v, v, v, 255];
    }
    let field = Field::new(&src, 128.);
    let contrast = |blur| field.sample(0.54, 0.5, blur)[0] - field.sample(0.46, 0.5, blur)[0];
    assert!(contrast(false) > 0.95 && contrast(true) < 0.45);
    assert_eq!(field.sample(-1., -2., false), [0.; 3]);
    assert_eq!(field.sample(1.3, 4., true), [1.; 3]);
}
#[test]
fn center_has_separate_transparent_gaps_and_solid_fallback() {
    let mut resources = Resources::load().unwrap();
    let mut m = model();
    m.open(Some(Panel::Center));m.settle();
    let first = ui::draw(&mut resources, &m, Surface::Pop, 1., false);
    let pixel = |f: &crate::paint::Frame, x: usize, y: usize| {
        f.pixels.data()[4 * (x + y * f.pixels.width() as usize) + 3]
    };
    assert!(pixel(&first, 181, 55) < pixel(&first, 85, 55));
    m.prefs.solid = true;
    let solid = ui::draw(&mut resources, &m, Surface::Pop, 1., false);
    assert_eq!(pixel(&solid, 90, 55), 255);
    assert_eq!(pixel(&solid, 0, 0), 0);
}

#[test]
fn windows_default_mode_leaves_work_area_and_preserves_dock_customization(){
    let mut m=Model::new(1200.,800.,Prefs::default());
    assert!(!m.desktop());
    assert_eq!(m.bounds(Surface::Bar),Area::default());
    assert_eq!(Prefs::parse("desktop=perhaps").mode,Experience::Windows);
    m.act(Action::Size(8),0);m.act(Action::DockItem(5),0);
    let original=m.prefs;
    m.act(Action::Mode(Experience::Desktop),0);
    assert!(m.desktop()&&m.bounds(Surface::Bar).h>0.);
    assert_eq!(Prefs::parse(&m.prefs.encode()),m.prefs);
    m.act(Action::Mode(Experience::Windows),0);
    assert_eq!(m.prefs,original);
}

#[test]
fn reversing_a_panel_preserves_velocity_and_collapse_finishes(){
    let mut m=model();
    m.open(Some(Panel::Center));
    m.time=0.095;
    let (v,vel,_)=m.motion.reveal.sample(m.time);
    assert!(v>0.1 && v<1.);
    m.open(None);
    assert_eq!(m.visible_panel(),Some(Panel::Center));
    let (q,r,_)=m.motion.reveal.sample(m.time);
    assert!((q-v).abs()<0.001 && (r-vel).abs()<0.001);
    m.time+=0.06;
    let before=m.motion.reveal.sample(m.time).0;
    m.open(Some(Panel::Center));
    assert!((m.motion.reveal.sample(m.time).0-before).abs()<0.001);
    m.time+=1.;assert!(!m.moving());
    m.open(None);m.time+=1.;assert_eq!(m.visible_panel(),None);
}

#[test]
fn system_accessibility_is_live_and_never_persisted_as_a_user_override(){
    let mut m=Model::new(1100.,700.,Prefs::default());
    let saved=m.prefs;
    m.open(Some(Panel::Quick));m.show_dock(false);
    m.sync_access(Accessibility{opaque:true,reduce:true,dark:true,contrast:false});
    assert!(m.style().solid&&m.reduced()&&!m.style().light&&!m.moving());
    assert!(!m.dock_visible());
    m.open(None);assert_eq!(m.visible_panel(),None);
    m.show_dock(true);assert!(m.dock_visible()&&!m.moving());
    m.sync_access(Accessibility::default());
    assert_eq!(m.style(),saved);assert_eq!(m.prefs,saved);
}

#[test]
fn release_outside_never_activates_and_tab_wraps(){
    let mut m=model();m.open(Some(Panel::Settings));m.settle();
    let choices=[(area(30.,40.,120.,40.),Action::Exit),(area(30.,100.,120.,40.),Action::Tint)];
    m.press(Surface::Pop,choices[0]);m.time=0.1;
    assert!(m.motion.pressure.sample(m.time).0>0.4);
    assert_eq!(m.release(Surface::Pop,Some(Action::Tint)),None);
    m.focus_step(&choices,true);assert_eq!(m.focused(),Some(Action::Tint));
    assert_eq!(m.adjust(1),Some((Action::Tint,m.prefs.tint+5)));
    m.focus_step(&choices,false);assert_eq!(m.focused(),Some(Action::Exit));
    m.press(Surface::Pop,choices[0]);m.cancel_input();
    assert_eq!(m.release(Surface::Pop,Some(Action::Exit)),None);
}

#[test]
fn fullscreen_entire_client_must_cover_the_selected_monitor(){
    let monitor=[-1920,-240,0,840];
    assert!(covers_monitor(monitor,monitor,false));
    assert!(!covers_monitor([0,0,2560,1600],monitor,false));
    assert!(!covers_monitor([-1920,-240,0,796],monitor,false));
    assert!(!covers_monitor(monitor,monitor,true));
}
#[test]
fn compact_popups_are_visible_clickable_and_stay_on_screen(){
    let mut f=Resources::load().unwrap();
    let mut m=Model::new(800.,600.,Prefs::default());
    for panel in [Panel::Quick,Panel::Settings,Panel::Preferences,Panel::System,Panel::Center,Panel::Search]{
        m.open(Some(panel));m.settle();
        let r=m.bounds(Surface::Pop);assert!(r.x>=0.&&r.y>=0.&&r.x+r.w<=m.w&&r.y+r.h<=m.h);
        let frame=ui::draw(&mut f,&m,Surface::Pop,1.,false);
        for &(b,a) in &frame.hits{
            let actual=hit(&frame.hits,b.x+b.w/2.,b.y+b.h/2.).map(|h|h.1);
            assert_eq!(actual,Some(a),"{panel:?}");
        }
        m.open(None);
        assert!(ui::draw(&mut f,&m,Surface::Pop,1.,false).hits.is_empty());
    }
}
