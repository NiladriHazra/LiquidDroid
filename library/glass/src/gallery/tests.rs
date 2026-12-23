use super::*;
use rune::{
    Env, Runtime,
    TouchPhase::{self, *},
};

const DT: f64 = 1. / 60.;
struct Device {
    ui: Runtime<Studio>,
    time: f64,
}
impl Device {
    fn new(s: Studio) -> Self {
        let mut ui = Runtime::new(s, view, (390., 844.), Env::new(false, 1.));
        ui.poll = Some(Studio::poll);
        ui.frame(0.);
        Self { ui, time: 0. }
    }
    fn center(&self, key: &str) -> (f32, f32) {
        self.ui
            .find(key)
            .unwrap_or_else(|| panic!("missing control {key}"))
    }
    fn touch(&mut self, phase: TouchPhase, point: (f32, f32)) {
        self.time += DT;
        self.ui.touch(1, phase, point.0, point.1, self.time);
        self.ui.frame(DT);
    }
    fn tap(&mut self, key: &str) {
        let p = self.center(key);
        self.touch(Started, p);
        self.touch(Ended, p);
        self.wait(3);
    }
    fn drag(&mut self, start: (f32, f32), end: (f32, f32), cancel: bool) {
        self.touch(Started, start);
        for f in 1..=9 {
            let t = f as f32 / 9.;
            self.touch(
                Moved,
                (
                    start.0 + t * (end.0 - start.0),
                    start.1 + t * (end.1 - start.1),
                ),
            );
        }
        self.touch(if cancel { Cancelled } else { Ended }, end);
        self.wait(2);
    }
    fn wait(&mut self, frames: u32) {
        for _ in 0..frames {
            self.ui.frame(DT);
            self.time += DT;
        }
    }
}

#[test]
fn calendar_and_wheels_share_one_date_without_repeated_writes() {
    let mut s = Studio::default();
    let leap = DateValue::new(2024, 2, 29).unwrap();
    s.date.set_selected(Some(leap));
    assert!(s.sync_pickers());
    assert_eq!(s.wheel_date.value(), leap);
    assert!(!s.sync_pickers());
    s.wheel_date.set_year(
        2025,
        DateValue::new(1900, 1, 1).unwrap(),
        DateValue::new(2100, 12, 31).unwrap(),
    );
    assert!(s.sync_pickers());
    assert_eq!(s.date.selected(), DateValue::new(2025, 2, 28));
    assert!(!s.sync_pickers());
}

#[test]
fn haptics_only_follow_successful_activations_and_selection_changes() {
    use crate::feedback::ACTIVATE;
    use rune::Haptic::Selection;
    let mut d = Device::new(Studio::default());
    let p = d.center("favorite");
    d.touch(Started, p);
    assert!(d.ui.take_haptics().is_empty());
    d.touch(Cancelled, p);
    assert!(d.ui.take_haptics().is_empty());
    d.tap("favorite");
    assert_eq!(d.ui.take_haptics(), [ACTIVATE]);
    d.tap("clear");
    assert_eq!(d.ui.take_haptics(), [Selection]);
    d.tap("tabs-1");
    assert_eq!(d.ui.take_haptics(), [Selection]);
    d.tap("tabs-1");
    assert!(d.ui.take_haptics().is_empty());
    d.tap("save");
    assert_eq!(d.ui.take_haptics(), [Selection]);
    d.tap("save");
    assert_eq!(d.ui.take_haptics(), [ACTIVATE]);
    d.tap("sky-2");
    assert_eq!(d.ui.take_haptics(), [Selection]);
    d.tap("sky-2");
    assert!(d.ui.take_haptics().is_empty());
}

#[test]
fn haptics_for_continuous_sliders_only_fire_on_commit() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.ui.take_haptics();
    let p = d.center("light");
    let start = (p.0 + 15., p.1);
    let end = (p.0 + 100., p.1);
    d.drag(start, end, true);
    assert!(d.ui.take_haptics().is_empty());
    d.drag(start, end, false);
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
    d.wait(30);
    assert!(d.ui.take_haptics().is_empty());
}

#[test]
fn haptics_for_alert_actions_do_not_repeat_during_presentation() {
    use crate::feedback::ACTIVATE;
    let mut d = Device::new(Studio::default());
    d.tap("tabs-4");
    d.ui.take_haptics();
    d.tap("Alert");
    d.wait(30);
    assert_eq!(d.ui.take_haptics(), [ACTIVATE]);
    d.tap("alert-cancel");
    d.wait(30);
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
    d.tap("Alert");
    d.wait(30);
    d.tap("alert-confirm");
    d.wait(30);
    assert_eq!(d.ui.take_haptics(), [ACTIVATE, ACTIVATE]);
}

#[test]
fn haptics_for_swipe_tray_taps_and_full_swipes_do_not_stack() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-2");
    d.ui.take_haptics();
    let p = d.center("scene-0");
    d.drag(p, (p.0 - 90., p.1), false);
    d.wait(50);
    assert!(d.ui.take_haptics().is_empty());
    d.tap("swipe-0-action-fav");
    assert!(d.ui.state.saved);
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    d.wait(50);
    let p = d.center("scene-1");
    d.drag((p.0 + 145., p.1), (p.0 - 145., p.1), false);
    d.wait(50);
    assert_eq!(d.ui.state.sky, 1);
    assert_eq!(
        d.ui.take_haptics(),
        [rune::Haptic::Impact(rune::ImpactStrength::Medium)]
    );
}

#[test]
fn haptics_for_picker_commits_follow_the_selection() {
    fn pickers(s: &Studio, _: &mut Cx<Studio>) -> El {
        let g = Glass::default();
        col()
            .w(390.)
            .child(g.calendar("date", "Date", 360., &s.date, |s: &mut Studio| &mut s.date))
            .child(
                g.color_picker("color", "Color", 340., s.color, |s: &mut Studio, c| {
                    s.color = c
                }),
            )
    }
    let mut state = Studio::default();
    state.date = DatePickerState::new(DateValue::new(2024, 2, 27));
    let mut ui = Runtime::new(state, pickers, (390., 980.), Env::new(false, 1.));
    ui.frame(0.);
    let mut d = Device { ui, time: 0. };
    assert!(d.ui.take_haptics().is_empty());
    d.tap("date-day-2024-02-29");
    assert_eq!(d.ui.state.date.selected(), DateValue::new(2024, 2, 29));
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
    let before = d.ui.state.color.hex();
    d.tap("swatch1");
    assert_ne!(d.ui.state.color.hex(), before);
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
}

#[test]
fn touch_tabs_route_once_and_cancel_returns_to_selection() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-2");
    assert_eq!(d.ui.state.tabs.selected(), 2);
    assert!(d.ui.find("search").is_some());
    let a = d.center("tabs-2");
    let b = d.center("tabs-4");
    d.drag(a, b, true);
    assert_eq!(d.ui.state.tabs.selected(), 2);
    d.drag(a, b, false);
    assert_eq!(d.ui.state.tabs.selected(), 4);
    d.tap("tabs-3");
    assert_eq!(d.ui.state.tabs.selected(), 3);
}

#[test]
fn track_slider_switch_and_segments_by_touch() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.tap("save");
    assert!(d.ui.state.saved);
    let p = d.center("save");
    d.drag((p.0 + 110., p.1), (p.0 + 60., p.1), true);
    assert!(d.ui.state.saved);
    d.drag((p.0 + 110., p.1), (p.0 + 60., p.1), false);
    assert!(!d.ui.state.saved);
    d.tap("sky-2");
    assert_eq!(d.ui.state.sky, 2);
    let p = d.center("light");
    d.drag((p.0 + 15., p.1), (p.0 + 100., p.1), false);
    assert!(
        (0.78..0.91).contains(&d.ui.state.light),
        "light={}",
        d.ui.state.light
    );
}

#[test]
fn segment_drag_preserves_off_center_grab_and_restores_on_cancel() {
    for rtl in [false, true] {
        let mut s = Studio::default();
        s.glass.rtl = rtl;
        let mut d = Device::new(s);
        d.tap("tabs-1");
        d.wait(42);
        let center = d.center("sky-1");
        let start = (center.0 + 32., center.1);
        d.touch(Started, start);
        d.touch(Moved, (start.0 + 17., start.1));
        d.wait(24);
        let resting = d.center("sky-selection").0;
        assert!(
            (resting - center.0 - 17.).abs() < 1.5,
            "rtl={rtl} center={center:?} x={resting}"
        );
        let end = d.center("sky-2");
        d.touch(Moved, end);
        d.touch(Cancelled, end);
        d.wait(65);
        assert_eq!(d.ui.state.sky, 1);
        assert!((d.center("sky-selection").0 - center.0).abs() < 1.);
        d.drag(center, end, false);
        assert_eq!(d.ui.state.sky, 2);
        d.wait(65);
        assert!((d.center("sky-selection").0 - end.0).abs() < 1.);
    }
}

#[test]
fn an_unselected_segment_responds_on_down_without_committing_a_tap() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.ui.frame(9.);
    let pos = d.center("sky-0");
    d.touch(Started, pos);
    assert!(d.ui.state.motion.segment_press("sky", 0) > 0.);
    assert_eq!(d.ui.state.motion.segment_press("sky", 1), 0.);
    d.wait(5);
    assert!(d.ui.state.motion.segment_press("sky", 0) > 0.98);
    assert_eq!(d.ui.state.sky, 1);
    assert!(d.ui.state.motion.preview("sky", false).is_none());
    d.touch(Cancelled, pos);
    d.wait(12);
    assert_eq!(d.ui.state.sky, 1);
    assert_eq!(d.ui.state.motion.segment_press("sky", 0), 0.);
}

#[test]
fn segment_drag_starting_in_an_unselected_cell_does_not_steal_the_indicator() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    let start = d.center("sky-0");
    let end = d.center("sky-2");
    d.drag(start, end, false);
    assert_eq!(d.ui.state.sky, 1);
    d.tap("sky-0");
    assert_eq!(d.ui.state.sky, 0);
}

#[test]
fn slider_and_sheet_follow_every_sample_after_touch_slop() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.wait(55);
    let start = d.center("light-thumb");
    d.touch(Started, start);
    // Rune waits for eight points on a scrollable surface to distinguish a
    // horizontal adjustment from vertical scrolling or an unsteady tap.
    d.touch(Moved, (start.0 + 7., start.1));
    assert!((d.center("light-thumb").0 - start.0).abs() < 1.);
    let mut slider_lag = 0_f32;
    for offset in [9., 17., 27., 37., 47., 57., 67., 77., 87.] {
        let point = (start.0 + offset, start.1);
        d.touch(Moved, point);
        slider_lag = slider_lag.max((point.0 - d.center("light-thumb").0).abs());
    }
    d.touch(Ended, (start.0 + 87., start.1));
    d.tap("tabs-0");
    d.wait(55);
    d.tap("tune");
    d.wait(55);
    let grip = d.center("sheet-handle");
    d.touch(Started, grip);
    let mut sheet_lag = 0_f32;
    for offset in [10., 22., 34., 46., 58., 70., 82., 94., 106.] {
        let point = (grip.0, grip.1 - offset);
        d.touch(Moved, point);
        sheet_lag = sheet_lag.max((point.1 - d.center("sheet-handle").1).abs());
    }
    d.touch(Ended, (grip.0, grip.1 - 106.));
    assert!(
        slider_lag < 2. && sheet_lag < 2.,
        "max drag difference in points, slider {slider_lag}, sheet {sheet_lag}"
    );
}

#[test]
fn vertical_scroll_starting_on_slider_preserves_value() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.wait(55);
    let start = d.center("light-thumb");
    let original = d.ui.state.light;
    d.ui.take_haptics();
    d.drag(start, (start.0 + 21., start.1 - 125.), false);
    assert!(d.ui.take_haptics().is_empty());
    assert_eq!(d.ui.state.light, original);
    assert!(d.center("light-thumb").1 < start.1 - 35.);
}

#[test]
fn sheet_drags_between_stops_and_returns_on_cancellation() {
    let mut d = Device::new(Studio::default());
    d.tap("tune");
    d.wait(60);
    assert_eq!(d.ui.state.sheet.target(), Detent::Medium);
    let p = d.center("sheet-handle");
    d.drag(p, (p.0, p.1 - 280.), false);
    d.wait(60);
    assert_eq!(d.ui.state.sheet.target(), Detent::Large);
    let p = d.center("sheet-handle");
    d.drag(p, (p.0, p.1 + 450.), true);
    d.wait(60);
    assert_eq!(d.ui.state.sheet.target(), Detent::Large);
    d.tap("sheet-close");
    d.wait(60);
    assert!(!d.ui.state.sheet.mounted());
}

#[test]
fn sheet_body_expands_but_a_horizontal_slider_keeps_control() {
    let mut d = Device::new(Studio::default());
    d.tap("tune");
    d.wait(60);
    let slider = d.center("sheet-light");
    let (x, y) = d.center("finish");
    d.drag(slider, (slider.0 + 85., slider.1), false);
    d.wait(60);
    assert!(d.ui.state.light > 0.7);
    assert_eq!(d.ui.state.sheet.target(), Detent::Medium);
    let (cx, cy) = d.center("sheet-body");
    let start = (cx, cy + 114.);
    d.drag(start, (start.0, start.1 - 260.), false);
    d.wait(60);
    assert_eq!(d.ui.state.sheet.target(), Detent::Large);
    let after = d.center("finish");
    assert!((x - after.0).abs() < 1. && (y - after.1).abs() < 1.);
}

#[test]
fn accessibility_type_stacks_alert_actions_in_logical_order() {
    let mut s = Studio::default();
    s.open(Popup::Alert);
    s.modal.tick(0., true);
    let mut ui = Runtime::new(s, view, (320., 680.), Env::new(false, 1.));
    ui.poll = Some(Studio::poll);
    ui.set_system_text_scale(1.75);
    ui.frame(0.);
    let mut d = Device { ui, time: 0. };
    let (xc, yc) = d.center("alert-confirm");
    let (xn, yn) = d.center("alert-cancel");
    assert!(
        (xc - xn).abs() < 1. && yn > yc + 50. && yn < 650.,
        "confirm {xc},{yc} cancel {xn},{yn}"
    );
    d.tap("alert-cancel");
    d.wait(40);
    assert!(d.ui.state.popup.is_none());
}

#[test]
fn modal_confirm_cancel_and_submenu_select() {
    let mut d = Device::new(Studio {
        light: 0.1,
        ..Studio::default()
    });
    d.tap("tabs-4");
    d.tap("Alert");
    d.wait(30);
    assert_eq!(d.ui.state.popup, Some(Popup::Alert));
    d.tap("alert-cancel");
    d.wait(30);
    assert_eq!(d.ui.state.light, 0.1);
    assert_eq!(d.ui.state.popup, None);
    d.tap("Alert");
    d.wait(30);
    d.tap("alert-confirm");
    d.wait(30);
    assert_eq!(d.ui.state.light, 0.56);
    d.tap("Menu");
    d.wait(30);
    d.tap("menu-0");
    assert_eq!(d.ui.state.popup, Some(Popup::Submenu));
    d.tap("scenes-3");
    d.wait(30);
    assert_eq!(d.ui.state.sky, 2);
    assert_eq!(d.ui.state.tabs.selected(), 1);
}

#[test]
fn push_preferences_and_return_without_motion() {
    let mut d = Device::new(Studio::default());
    d.tap("open-detail");
    d.wait(55);
    assert!(d.ui.state.detail.mounted());
    d.tap("reduce");
    d.tap("solid");
    d.tap("rtl");
    assert!(
        d.ui.state.glass.reduced_motion
            && d.ui.state.glass.reduced_transparency
            && d.ui.state.glass.rtl
    );
    d.tap("back");
    assert!(!d.ui.state.detail.mounted());
    let studio = d.center("tabs-0");
    assert!(studio.0 > 280.);
    d.tap("tabs-4");
    assert_eq!(d.ui.state.tabs.selected(), 4);
}

#[test]
fn lens_drag_cancels_without_moving_the_page() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    let original = d.ui.state.lens;
    let p = d.center("sample-lens");
    d.drag(p, (p.0 - 60., p.1 + 40.), true);
    assert_eq!(d.ui.state.lens, original);
    d.drag(p, (p.0 - 60., p.1 + 40.), false);
    assert!(d.ui.state.lens[0] < original[0] && d.ui.state.lens[1] > original[1]);
    assert_eq!(d.ui.state.page.collapse, 0.);
}

#[test]
fn press_lifts_the_thumb_and_cancel_releases_it_after_idle() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-1");
    d.ui.frame(9.);
    let (x, y) = d.center("save");
    d.touch(Started, (x + 105., y));
    let contact = d.ui.state.motion.preview("save", false).expect("contact");
    assert!(contact.lift > 0. && contact.lift < 0.25, "{contact:?}");
    assert_eq!(contact.center, 0.);
    assert!(!d.ui.state.saved);
    d.wait(5);
    let p =
        d.ui.state
            .motion
            .preview("save", false)
            .expect("lift on down");
    assert!(p.lift > 0.5);
    d.touch(Moved, (x + 116., y));
    d.wait(5);
    let p = d.ui.state.motion.preview("save", false).unwrap();
    assert!(p.center > 3. && p.center < 18., "{p:?}");
    assert!(!d.ui.state.saved);
    d.touch(Cancelled, (x + 116., y));
    d.wait(55);
    assert!(!d.ui.state.saved);
    assert_eq!(d.ui.state.motion.preview("save", false), None);
}

#[test]
fn rtl_slider_uses_the_same_direction_for_paint_and_input() {
    let mut s = Studio::default();
    s.glass.rtl = true;
    let mut d = Device::new(s);
    d.tap("tabs-1");
    let p = d.center("light");
    d.drag((p.0 - 15., p.1), (p.0 - 108., p.1), false);
    assert!(d.ui.state.light > 0.83, "light={}", d.ui.state.light);
    d.wait(55);
    let thumb = d.center("light-thumb");
    assert!(thumb.0 < p.0 - 86., "RTL thumb {thumb:?}, center {p:?}");
    assert_eq!(d.ui.state.motion.preview("light", false), None);
}

#[test]
fn automatic_quality_preserves_the_study_lenses_and_explicit_preferences() {
    let mut s = Studio {
        adaptive: true,
        ..Studio::default()
    };
    let g = Glass {
        quality: Quality::Frosted,
        ..Glass::default()
    };
    assert_eq!(s.sample_glass(g).quality, Quality::Balanced);
    assert_eq!(g.quality, Quality::Frosted);
    assert!(
        s.sample_glass(Glass {
            reduced_transparency: true,
            ..g
        })
        .reduced_transparency
    );
    assert_eq!(
        s.sample_glass(Glass {
            quality: Quality::Full,
            ..g
        })
        .quality,
        Quality::Full
    );
    s.adaptive = false;
    assert_eq!(s.sample_glass(g).quality, Quality::Frosted);
}

#[test]
fn compact_segment_track_keeps_the_whole_touch_area() {
    for rtl in [false, true] {
        let mut s = Studio::default();
        s.glass.rtl = rtl;
        let mut d = Device::new(s);
        for (idx, offset) in [(3, -23.), (1, 23.)] {
            let (x, y) = d.center(&format!("wallpaper-{idx}"));
            // The contact is inside the hit target but outside the painted 32 dp track.
            let touch = (x, y + offset);
            d.touch(Started, touch);
            d.touch(Ended, touch);
            d.wait(65);
            assert_eq!(d.ui.state.wallpaper, idx);
            let (cx, cy) = d.center("wallpaper-selection");
            assert!((x - cx).abs() < 1. && (y - cy).abs() < 1.);
        }
    }
}

#[test]
fn wallpaper_changes_and_preserves_the_material_layers() {
    let mut d = Device::new(Studio::default());
    let p = d.center("regular");
    d.drag(p, (p.0 - 63., p.1), false);
    assert!(d.ui.state.shift < 0.);
    for idx in [0, 1, 2] {
        d.tap(&format!("grade-{idx}"));
        assert_eq!(d.ui.state.regular_size, idx);
        assert_eq!(d.ui.state.wallpaper, 0);
    }
    d.tap("clear");
    assert_eq!(d.ui.state.wallpaper, 1);
    d.tap("wallpaper-2");
    assert_eq!(d.ui.state.wallpaper, 2);
    d.tap("favorite");
    assert!(d.ui.state.saved);
    d.tap("tabs-1");
    assert!(d.ui.find("light").is_some());
}

#[test]
fn kotlin_mixer_drives_the_native_controls() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::example()),
        ..Studio::default()
    });
    d.tap("rd-1");
    let (x, y) = d.center("rd-2");
    d.drag((x, y), (x + 70., y), false);
    d.tap("rd-3-2");
    assert!(d.ui.find("rd-3-selection").is_some());
}

#[test]
fn merged_buttons_keep_logical_targets_through_a_split() {
    let mut s = Studio::default();
    catalog::open_merging(&mut s);
    let mut d = Device::new(s);
    let left = d.center("fluid-tools-0");
    let middle = d.center("fluid-tools-1");
    assert!(middle.0 - left.0 >= 48.);
    d.tap("fluid-tools-1");
    assert!(d.ui.state.saved);
    d.tap("fluid-toggle");
    d.wait(3);
    d.tap("fluid-tools-1");
    assert!(!d.ui.state.saved);
    d.wait(65);
    assert!(d.center("fluid-tools-0").0 < left.0 - 20.);
    assert!((d.center("fluid-tools-1").0 - middle.0).abs() < 0.2);
    d.tap("fluid-tools-1");
    assert!(d.ui.state.saved);
    d.tap("fluid-tools-2");
    assert_eq!(d.ui.state.appearance, Some(true));
}

#[test]
fn glass_study_preserves_the_sample_when_switching_or_cancelling() {
    let mut s = Studio::default();
    catalog::open_study(&mut s, false);
    let mut d = Device::new(s);
    let center = d.center("study-lens");
    d.drag(center, (center.0 + 30., center.1 + 120.), true);
    d.wait(30);
    assert_eq!(d.ui.state.catalog.study_sample(), ([0.5, 0.45], false));
    // The presented center is rounded to subpixels during the press spring.
    let restored = d.center("study-lens");
    assert!((center.0 - restored.0).hypot(center.1 - restored.1) < 0.05);
    d.drag(center, (center.0 - 28., center.1 - 94.), false);
    d.wait(30);
    let moved = d.center("study-lens");
    assert!(moved.1 < center.1 - 75.);
    let sample = d.ui.state.catalog.study_sample().0;
    d.tap("study-material-1");
    d.wait(35);
    assert_eq!(d.ui.state.catalog.study_sample(), (sample, true));
    d.tap("study-lens");
    d.wait(35);
    assert_eq!(d.ui.state.catalog.study_sample(), (sample, false));
    d.tap("example-back");
    d.wait(60);
    assert!(d.ui.find("study-lens").is_none());
}

#[test]
fn android_menu_back_returns_to_parent_and_skips_disabled_rows() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::actions(None, false)),
        ..Default::default()
    });
    bridge::take_events();
    d.tap("rd-1");
    d.wait(35);
    d.tap("popup-1");
    d.wait(35);
    d.tap("submenu-1");
    assert!(d.ui.find("submenu-0").is_some());
    assert!(d.ui.back_gesture(rune::BackGestureEvent::Committed));
    d.wait(30);
    assert!(d.ui.find("popup-1").is_some());
    assert!(bridge::take_events().is_empty());
    d.tap("popup-1");
    d.wait(30);
    d.tap("submenu-2");
    d.wait(32);
    assert_eq!(bridge::take_events(), [0, 0, 0, 1, 0, 0, 0, 2, b'2', b'1']);
    assert!(d.ui.find("popup-1").is_none());
}

#[test]
fn kotlin_action_sheet_dismissal_and_first_action_are_distinct() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::actions(None, false)),
        ..Default::default()
    });
    bridge::take_events();
    for key in ["action-sheet-cancel", "action-sheet-0"] {
        d.tap("rd-2");
        d.wait(32);
        d.tap(key);
        d.wait(32);
    }
    assert_eq!(
        bridge::take_events(),
        [0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 1, b'0']
    );
}

#[test]
fn refresh_requires_an_action_and_fires_once_on_release() {
    for enabled in [false, true] {
        let scene = if enabled {
            bridge::actions(None, false)
        } else {
            bridge::example()
        };
        let mut d = Device::new(Studio {
            custom: Some(scene),
            ..Default::default()
        });
        bridge::take_events();
        d.touch(Started, (120., 384.));
        for step in 1..=10 {
            d.touch(Moved, (120., 384. + 32. * step as f32));
        }
        assert!(bridge::take_events().is_empty());
        assert_eq!(d.ui.find("refresh-indicator").is_some(), enabled);
        d.touch(Ended, (120., 704.));
        d.wait(60);
        let events = bridge::take_events();
        if enabled {
            assert_eq!(events, [0, 0, 0, 3, 0, 0, 0, 0]);
        } else {
            assert!(events.is_empty());
        }
    }
}

#[test]
fn minimizing_navigation_keeps_its_accessory_action_and_expands_on_tap() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::accessory()),
        ..Default::default()
    });
    let expanded = d.center("rd-40-action");
    let tab = d.center("navigation-0");
    assert!(tab.1 - expanded.1 > 50.);
    d.drag((120., 530.), (120., 240.), false);
    d.wait(75);
    let compact = d.center("rd-40-action");
    assert!(compact.1 > expanded.1 + 56.);
    let button = d.center("rd-40-expand");
    assert!((button.1 - compact.1).abs() < 1.);
    assert!(d.ui.take_haptics().is_empty());
    d.tap("rd-40-action");
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    assert!(d.ui.find("rd-40-expand").is_some());
    d.tap("rd-40-expand");
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    d.wait(60);
    assert!(d.ui.find("rd-40-expand").is_none());
    assert_eq!(d.center("navigation-0"), tab);
}

#[test]
fn magnifier_pins_moves_and_dismisses_on_cancel() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::reading()),
        ..Default::default()
    });
    let p = d.center("rd-1");
    assert!(d.ui.find("rd-1-lens").is_none());
    d.tap("rd-1");
    d.wait(48);
    let center = d.center("rd-1-lens");
    assert!(center.1 < p.1);
    d.tap("rd-1");
    d.wait(48);
    assert!(d.ui.find("rd-1-lens").is_none());
    d.touch(Started, p);
    d.wait(44);
    d.touch(Moved, (p.0 + 70., p.1 + 15.));
    d.wait(32);
    let moved = d.center("rd-1-lens");
    assert!(moved.0 > center.0 + 45.);
    d.touch(Cancelled, p);
    d.wait(45);
    assert!(d.ui.find("rd-1-lens").is_none());
}

#[test]
fn selection_action_keeps_keyboard_focus_and_replaces_text() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::reading()),
        ..Default::default()
    });
    d.tap("rd-2");
    d.wait(5);
    d.ui.take_haptics();
    d.tap("rd-2-selection-all");
    d.wait(5);
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
    assert!(d.ui.ime_area().is_some());
    d.ui.ime(rune::Ime::Commit("Twilight".into()));
    d.wait(5);
    assert_eq!(d.ui.state.custom.as_mut().unwrap().edit(2).text, "Twilight");
}

#[test]
fn kotlin_row_drags_are_confined_to_the_grip() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::library()),
        ..Default::default()
    });
    d.tap("rd-1");
    d.wait(10);
    let start = d.center("rd-6-grip-10");
    let end = d.center("rd-6-grip-30");
    d.ui.take_haptics();
    d.drag(start, end, true);
    d.wait(50);
    assert!(d.ui.take_haptics().is_empty());
    assert!((d.center("rd-6-grip-10").1 - start.1).abs() < 1.);
    d.drag(start, end, false);
    d.wait(60);
    assert_eq!(d.ui.take_haptics(), [rune::Haptic::Selection]);
    assert!(d.center("rd-6-grip-10").1 > d.center("rd-6-grip-20").1);
}

#[test]
fn adaptive_capsule_obeys_grab_offset_and_cancel() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::tuning()),
        ..Studio::default()
    });
    let (x, y) = d.center("rd-1-thumb");
    d.drag((x + 35., y), (x + 75., y), false);
    d.wait(60);
    assert!((d.center("rd-1-thumb").0 - x).abs() < 1.);
    d.drag((x, y), (x - 114., y), true);
    d.wait(60);
    assert!((d.center("rd-1-thumb").0 - x).abs() < 1.);
    d.drag((x, y), (x + 116., y), false);
    d.wait(60);
    assert!((d.center("rd-1-thumb").0 - x - 116.).abs() < 1.);
    assert!(d.ui.state.motion.preview("rd-1", false).is_none());
    let (x2, y2) = d.center("rd-2-thumb");
    d.drag((x2, y2), (x2 + 100., y2), false);
    d.wait(60);
    assert!((d.center("rd-2-thumb").0 - x2 - 79.25).abs() < 1.);
}

#[test]
fn predictive_back_tracks_cancels_and_commits_each_surface() {
    use rune::{BackGestureEvent as Back, BackSwipeEdge as Edge};
    for (trigger, key, edge) in [
        ("tune", "sheet-handle", Edge::Left),
        ("open-detail", "back", Edge::Right),
    ] {
        let mut d = Device::new(Studio::default());
        d.tap(trigger);
        d.wait(75);
        let initial = d.center(key);
        for commit in [false, true] {
            assert!(d.ui.back_gesture(Back::Started {
                touch_y: 300.,
                edge
            }));
            assert!(d.ui.back_gesture(Back::Progressed {
                progress: 0.55,
                touch_y: 300.,
                edge
            }));
            d.wait(2);
            let position = d.center(key);
            if trigger == "tune" {
                assert!(
                    (position.1 - initial.1 - 165.365).abs() < 1.,
                    "{initial:?} -> {position:?}"
                );
            } else {
                assert!(
                    (position.0 - initial.0 - 214.5).abs() < 1.,
                    "{initial:?} -> {position:?}"
                );
            }
            assert!(d.ui.back_gesture(if commit {
                Back::Committed
            } else {
                Back::Cancelled
            }));
            d.wait(75);
            if commit {
                assert!(d.ui.find(key).is_none());
            } else {
                assert_eq!(d.center(key), initial);
            }
        }
    }
}

#[test]
fn active_touch_is_visible_to_the_optical_pass() {
    let mut d = Device::new(Studio::default());
    let p = d.center("tune");
    d.touch(Started, p);
    d.wait(4);
    assert!(d.ui.pressing() || d.ui.pointer_captured());
    assert_eq!(d.ui.pointer(), Some(p));
    d.touch(Cancelled, p);
    assert!(!d.ui.pressing() && !d.ui.pointer_captured());
    assert!(!d.ui.state.sheet.mounted());
}

#[test]
fn catalog_opens_examples_and_preserves_state_on_back() {
    let mut d = Device::new(Studio::default());
    d.tap("catalog");
    d.wait(60);
    assert!(d.ui.state.catalog.navigation.mounted());
    d.tap("entry-2");
    d.wait(60);
    d.tap("add");
    d.tap("plus");
    d.tap("example-back");
    d.wait(60);
    d.tap("entry-2");
    d.wait(60);
    assert_eq!(d.ui.state.catalog.hits(), 2);
    d.tap("example-back");
    d.wait(60);
    d.tap("entry-1");
    d.wait(60);
    assert_eq!(d.ui.state.tabs.selected(), 1);
    assert!(!d.ui.state.catalog.navigation.mounted());
}

#[test]
fn floating_search_focuses_and_filters_with_the_keyboard_open() {
    let mut d = Device::new(Studio::default());
    d.tap("catalog");
    d.wait(50);
    let closed = d.center("catalog-filter");
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    d.tap("catalog-filter");
    d.wait(55);
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    assert!(d.ui.state.catalog.query.editor.focused);
    for inset in [42., 137., 224., 283., 310.] {
        d.ui.set_keyboard_inset(inset);
        d.wait(1);
        let point = d.center("catalog-filter-input");
        assert!(
            (closed.1 - inset - point.1).abs() < 1.,
            "inset={inset}, position={point:?}"
        );
    }
    let editing = d.center("catalog-filter-input");
    assert!(editing.1 <= closed.1 - 300., "{closed:?} to {editing:?}");
    d.ui.ime(rune::Ime::Commit("slider".into()));
    d.wait(4);
    assert_eq!(d.ui.state.catalog.query.editor.text, "slider");
    assert!(d.ui.find("entry-1").is_some());
    assert!(d.ui.find("entry-2").is_none());
    assert!(d.ui.take_haptics().is_empty());
    d.tap("catalog-filter-close");
    d.wait(55);
    assert_eq!(d.ui.take_haptics(), [crate::feedback::ACTIVATE]);
    assert!(d.ui.state.catalog.query.editor.text.is_empty());
    assert!(d.ui.find("entry-2").is_some());
}

#[test]
fn search_and_tabs_share_the_footer_without_intercepting_touches() {
    let mut d = Device::new(Studio {
        custom: Some(bridge::places()),
        ..Default::default()
    });
    d.tap("navigation-1");
    d.wait(55);
    d.tap("rd-2");
    d.wait(55);
    assert!(d.ui.find("navigation-1").is_none());
    assert!(d.ui.ime_area().is_some());
    d.tap("rd-2-close");
    d.wait(55);
    d.tap("navigation-0");
    assert!(d.ui.find("rd-2").is_some());
}

#[test]
fn menu_clears_the_trigger_and_dismisses_from_outside() {
    let mut d = Device::new(Studio::default());
    d.tap("tabs-4");
    d.wait(60);
    let p = d.center("Menu");
    d.tap("Menu");
    d.wait(45);
    let first = d.center("menu-0");
    assert!(
        first.1 > p.1 + 54. && first.1 < p.1 + 95.,
        "trigger={p:?} menu={first:?}"
    );
    d.touch(Started, (16., 570.));
    d.touch(Ended, (16., 570.));
    d.wait(35);
    assert!(d.ui.state.popup.is_none());
}

#[test]
fn narrow_window_and_large_type_leave_navigation_accessible() {
    let mut ui = Runtime::new(Studio::default(), view, (320., 620.), Env::new(false, 1.));
    ui.poll = Some(Studio::poll);
    ui.set_system_text_scale(1.8);
    ui.frame(0.);
    let mut d = Device { ui, time: 0. };
    d.tap("catalog");
    d.wait(60);
    let first = d.center("entry-0");
    let second = d.center("entry-1");
    assert!((first.0 - second.0).abs() < 1. && second.1 - first.1 >= 90.);
    d.tap("library-back");
    d.wait(60);
    d.tap("tabs-2");
    assert_eq!(d.ui.state.tabs.selected(), 2);
    let search = d.center("search");
    assert!((0.0..320.).contains(&search.0) && (0.0..620.).contains(&search.1));
}
