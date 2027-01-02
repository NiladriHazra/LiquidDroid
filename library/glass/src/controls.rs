//! Controlled components. Keep application state in the Rune model.
//! Keys are scoped by the caller, so a label can change without losing focus.
use crate::{Glass, Material, dynamics::LensProfile, interaction::Driver};
use rune::{Color, El, Haptic, Icon, Phase, Tx, col, el, icon, row, text, tok::motion};
use rune_kit::{
    Progress, ProgressCircle,
    headless::{Slider, SliderChangePhase},
};
use std::{cell::Cell, rc::Rc};
mod adaptive;

pub(crate) const SWITCH_TRAVEL: f32 = 22.;

#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
pub enum Emphasis {
    #[default]
    Regular,
    Prominent,
    Destructive,
}

#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
pub enum Track {
    #[default]
    Standard,
    Volume,
    Adaptive,
}

/// The Rust callback receives every terminal state, including a cancelled
/// drag's restored value. Continuous sliders tick once on commit. Stepped
/// sliders tick when crossing detents, without a second pulse on release.
fn bind_slider<S: 'static>(
    motion: Driver<S>,
    mut slider: Slider,
    value: f32,
    travel: f32,
    step: f32,
    rtl: bool,
    change: impl Fn(&mut S, f32, bool) + 'static,
) -> El {
    if step > 0. {
        slider = slider.step(step);
    }
    let follow = motion.clone();
    let start = value * travel;
    // Several samples and the release can arrive in a single frame.
    let previous = Cell::new(value);
    let control = slider
        .keyboard_step(if step > 0. { step } else { 0.05 })
        .on_change_phase_tx(move |s: &mut S, next, phase, tx| {
            let done = phase != SliderChangePhase::Live;
            if done {
                follow.release(s, start, next * travel);
            } else {
                follow.follow(s, start, next * travel);
            }
            let old = previous.replace(next);
            let tick = if step > 0. {
                phase != SliderChangePhase::Cancel && (next - old).abs() > step * 0.4
            } else {
                phase == SliderChangePhase::Commit
            };
            if tick {
                tx.haptic(Haptic::Selection);
            }
            change(s, next, done);
        })
        .build()
        .touch_drag_axis(true)
        .claims_drag_axis(true)
        .drag_threshold(3.)
        .press_group()
        .dir(if rtl {
            rune::Direction::Rtl
        } else {
            rune::Direction::Ltr
        });
    motion.observe(control, start)
}

/// Visual heights vary independently of the 48 point minimum hit area.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
pub enum ButtonSize {
    Small,
    Medium,
    #[default]
    Large,
}

pub fn label(s: impl Into<String>, size: f32, weight: f32, color: Color) -> El {
    text(s.into())
        .font(crate::typography::platform_style(size, weight))
        .color(color)
}

impl Glass {
    pub fn pressable(self, base: El) -> El {
        self.press_effect(base.focusable(true))
    }

    /// Keep pointer and accessibility bounds fixed while the visible pane springs.
    pub(crate) fn pressable_pane(self, hit: El, face: El) -> El {
        hit.focusable(true)
            .press_group()
            .child(self.press_effect(face.group_press().a11y_hidden()))
    }

    fn press_effect(self, base: El) -> El {
        let base = base.press_brightness(if self.dark { 1.20 } else { 1.055 });
        if self.reduced_motion {
            base
        } else {
            base.press_scale(1.026)
                .press_motion(motion::SNAPPY, motion::PLAYFUL)
        }
    }

    pub fn button<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        style: Emphasis,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        self.button_sized(key, name, w, style, ButtonSize::Large, press)
    }

    pub fn button_sized<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        style: Emphasis,
        size: ButtonSize,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        let w = w.max(48.);
        let (h, pt): (f32, f32) = match size {
            ButtonSize::Small => (32., 14.),
            ButtonSize::Medium => (40., 16.),
            ButtonSize::Large => (50., 17.),
        };
        let r = h * 0.5;
        let base = el().size(w, h).radius(r).center();
        let (body, ink) = match style {
            Emphasis::Regular => (self.control_surface(base, r, None), self.ink()),
            emphasis => {
                let color = if emphasis == Emphasis::Destructive {
                    0xc51e28
                } else {
                    0x086ae8
                };
                (self.control_surface(base, r, Some(color)), Color::WHITE)
            }
        };
        let body = body.child(
            self.chrome_label(name, pt, 500., ink)
                .max_w(w - 16.)
                .truncate()
                .a11y_hidden(),
        );
        let hit = el()
            .size(w, h.max(48.))
            .center()
            .key(key)
            .label(name)
            .role("button");
        let mut hit = self.pressable(hit);
        if !self.reduced_motion {
            // A fixed amount of travel at each edge keeps a wide button
            // from jumping into its neighbors on press.
            let lift = (13.5 / w).clamp(0.032, 0.108);
            hit = hit.press_scale_xy(1. + lift, 1. + lift * 0.85);
        }
        hit.on_press(crate::feedback::action(press)).child(body)
    }

    pub fn icon_button<S: 'static>(
        self,
        key: &str,
        name: &str,
        glyph: &'static Icon,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        self.pressable(self.control_surface(el().key(key).size(48., 48.).center(), 24., None))
            .label(name)
            .role("button")
            .on_press(crate::feedback::action(press))
            .child(icon(glyph, 23.).color(self.ink()).a11y_hidden())
    }

    /// Simple controlled toggle. For a finger-following glass lens, use Glass::controls.
    pub fn switch<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        checked: bool,
        change: impl Fn(&mut S, bool) + 'static,
    ) -> El {
        self.plain().switch(key, name, w, checked, change)
    }

    /// Value and step are normalized. Zero step gives continuous scrubbing.
    pub fn slider<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        value: f32,
        style: Track,
        step: f32,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        self.plain()
            .slider(key, name, w, value, style, step, change)
    }
    pub fn segments<S: 'static>(
        self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        self.plain().segments(key, options, w, selected, select)
    }

    fn thumb(
        self,
        element: El,
        w: f32,
        h: f32,
        lift: f32,
        color: Color,
        profile: LensProfile,
    ) -> El {
        let r = h / 2.;
        let rest = (1. - lift).clamp(0., 1.);
        let base = element.size(w, h).radius(r);
        let base = if profile == LensProfile::Slider && rest > 0. {
            // Rune uses CSS blur (2σ). The lens profile is a 5 pt
            // complementary error function, whose σ is 5 / √2.
            base.shadow(
                1.,
                5. * std::f32::consts::SQRT_2,
                Color::BLACK.alpha(0.14 * rest),
            )
        } else {
            base
        };
        if lift <= 0.005 || self.reduced_transparency {
            return base.fill(color);
        }
        // Fade the opaque core after refraction. A fill *below* the lens loses
        // the underlying rail, since the source is captured in paint order.
        self.moving_lens(base, r, profile, lift, color).child(
            el().absolute(0., 0.)
                .size(w, h)
                .radius(r)
                .fill(color.alpha(rest * color.a))
                .a11y_hidden(),
        )
    }
}
impl<S: 'static> crate::Controls<'_, S> {
    /// Tapping a row toggles once. A horizontal drag previews without changing the
    /// bound value until release. Cancellation always returns to the prior value.
    pub fn switch(
        &self,
        key: &str,
        name: &str,
        w: f32,
        checked: bool,
        change: impl Fn(&mut S, bool) + 'static,
    ) -> El {
        const TRAVEL: f32 = SWITCH_TRAVEL;
        let g = self.glass;
        let checked_x = if checked { TRAVEL } else { 0. };
        let (motion, pose) = self.driver(key, LensProfile::Switch);
        let visual = pose.map(|p| p.center).unwrap_or(checked_x);
        let lift = pose.map(|p| p.lift).unwrap_or(0.);
        let (tw, th) = LensProfile::Switch.extent(37., 24., lift);
        let left = 20.5 + if g.rtl { TRAVEL - visual } else { visual } - tw / 2.;
        let thumb = el()
            .key(format!("{key}-thumb"))
            .absolute(left, 14. - th / 2.);
        let thumb = if self.bind.is_none() && !g.reduced_motion {
            thumb
                .reflow_motion(motion::SNAPPY)
                .group_press_scale_xy(58. / 37., 38.333333 / 24.)
        } else {
            thumb
        };
        let t = (visual / TRAVEL).clamp(0., 1.);
        let track = el()
            .size(63., 28.)
            .radius(14.)
            .fill(Color::srgb(if g.dark { 0x59595e } else { 0xc5c5c7 }))
            .child(
                el().absolute(0., 0.)
                    .size(63., 28.)
                    .radius(14.)
                    .fill(Color::srgb(if g.dark { 0x30d158 } else { 0x34c759 }).alpha(t)),
            )
            .child(g.thumb(thumb, tw, th, lift, Color::WHITE, LensProfile::Switch))
            .a11y_hidden();
        let change = Rc::new(change);
        let tap = change.clone();
        let tap_motion = motion.clone();
        let drag_motion = motion.clone();
        let title = g
            .content_label(name, 17., 400., g.ink())
            .w((w - 75.).max(1.))
            .wrap()
            .a11y_hidden();
        let body = row()
            .key(key)
            .w(w)
            .min_h(52.)
            .center_y()
            .gap(12.)
            .role("switch")
            .label(name)
            .checked(checked)
            .focusable(true)
            .press_group()
            .on_press(move |s: &mut S, tx: &mut Tx| {
                tap_motion.release(s, checked_x, TRAVEL - checked_x);
                tap(s, !checked);
                tx.haptic(crate::feedback::toggle(!checked));
            })
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                if d.phase == Phase::Down {
                    d.data = visual.clamp(0., TRAVEL);
                }
                // Travel and the thumb live in layout points, even in a scaled host.
                let delta = d.x - d.start_x;
                let x = d.data + if g.rtl { -delta } else { delta };
                let edge = x.clamp(0., TRAVEL);
                if d.phase != Phase::Up {
                    drag_motion.follow(s, checked_x, edge);
                    return;
                }
                let next = if d.cancelled() {
                    checked
                } else {
                    x >= TRAVEL * 0.5
                };
                drag_motion.release(s, checked_x, f32::from(next) * TRAVEL);
                if checked != next {
                    change(s, next);
                    tx.haptic(crate::feedback::toggle(next));
                }
            });
        let body = motion.observe(body, checked_x);
        if g.rtl {
            body.child(track).child(title)
        } else {
            body.child(title).child(track)
        }
    }

    /// Color channels use the same drag and spring driver as a standard
    /// slider, but the rail shows every reachable color, even past the thumb.
    #[cfg(target_arch = "wasm32")]
    pub fn color_channel(
        &self,
        key: &str,
        name: &str,
        width: f32,
        value: f32,
        ends: [Color; 2],
        alpha: bool,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        let w = width.max(48.);
        let mut track = el()
            .absolute(0., 12.)
            .size(w, 24.)
            .clip_rounded(12.)
            .a11y_hidden();
        if alpha {
            track = track.fill(Color::srgb(0xe2e3e6));
            for i in 0..(w / 12.).ceil() as usize {
                track = track.child(
                    el().absolute(i as f32 * 12., (i % 2) as f32 * 12.)
                        .size(12., 12.)
                        .fill(Color::srgb(0xb4b5bb)),
                );
            }
        }
        let ramp = el()
            .size(w, 24.)
            .linear_gradient(std::f32::consts::FRAC_PI_2, [(0., ends[0]), (1., ends[1])]);
        self.color_channel_with_track(
            key,
            name,
            w,
            value,
            ends,
            alpha,
            track.child(ramp),
            None,
            change,
        )
    }

    /// Share the native slider, lens and all input semantics with hosts
    /// that already rasterize the track (including the software Web picker).
    #[cfg(target_arch = "wasm32")]
    pub fn color_channel_with_track(
        &self,
        key: &str,
        name: &str,
        width: f32,
        value: f32,
        ends: [Color; 2],
        alpha: bool,
        track: El,
        resting: Option<&rune::Live<[f32; 4]>>,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        let g = self.glass;
        let (motion, pose) = self.driver(key, LensProfile::Slider);
        let lift = pose.map_or(0., |p| p.lift);
        let (tw, th) = LensProfile::Slider.extent(28., 28., lift);
        let w = width.max(48.);
        let travel = w - 28.;
        let x = 14. + travel * value;
        let lens = el()
            .key(format!("{key}-thumb"))
            .absolute(x - tw / 2., 24. - th / 2.);
        // A color well inside the ring stays legible over both the
        // checkerboard and the ramp. During a drag the lift exposes the
        // rail, using the same elastic optics as the other Web sliders.
        let color = if alpha {
            ends[1]
        } else {
            ends[0].mix(ends[1], value)
        };
        let knob = if let Some(rect) = resting.filter(|_| lift <= 0.005) {
            lens.size(tw, th).drawn_rect_into(rect).a11y_hidden()
        } else {
            g.thumb(lens, tw, th, lift, color, LensProfile::Slider)
                .border(2.6 - lift.clamp(0., 1.) * 1.4, Color::WHITE)
        };
        let visual = el().size(w, 48.).child(track).child(knob);
        let text = if alpha {
            format!("{:.0}%", value * 100.)
        } else {
            format!("{:.0}", value * 255.)
        };
        let slider = Slider::new(key, value)
            .knob_size(28.)
            .label(name)
            .value_text(text)
            .content(visual);
        bind_slider(motion, slider, value, travel, 1. / 255., g.rtl, change)
    }

    pub fn slider(
        &self,
        key: &str,
        name: &str,
        w: f32,
        value: f32,
        style: Track,
        step: f32,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        let g = self.glass;
        let w = w.max(48.);
        let value = if value.is_finite() {
            value.clamp(0., 1.)
        } else {
            0.
        };
        let step = if step.is_finite() {
            step.clamp(0., 1.)
        } else {
            0.
        };
        if style == Track::Adaptive {
            return self.adaptive_track(key, name, w, value, step, None, change);
        }
        let (motion, pose) = self.driver(key, LensProfile::Slider);
        let lift = pose.map_or(0., |p| p.lift);
        let (knob, h) = if style == Track::Volume {
            (0., 40. + 4. * lift)
        } else {
            (37., 6.)
        };
        let travel = w - knob;
        // The bar paints the full fraction. The contact center and ticks
        // share the inset of the resting thumb, even at full lift.
        let thumb_center = knob * 0.5 + travel * value;
        let mut track = el()
            .absolute(0., (52. - h) * 0.5)
            .size(w, h)
            .radius(h * 0.5)
            .fill(if style == Track::Volume {
                g.ink().alpha(0.09)
            } else if g.dark {
                Color::srgb(0x787880).alpha(0.36)
            } else {
                Color::srgb(0x787878).alpha(0.20)
            })
            .clip_rounded(h * 0.5)
            .a11y_hidden();
        let mut fill = el()
            .absolute(0., 0.)
            .size(w * value, h)
            .fill(if style == Track::Volume {
                Color::WHITE
            } else {
                Color::srgb(if g.dark { 0x0091ff } else { 0x0088ff })
            });
        if style == Track::Volume {
            // The filled and unfilled portions use the same glyph. Clipping
            // each copy keeps its edges readable while the fill crosses it.
            let speaker = if value <= 0.005 {
                &crate::symbols::MUTE
            } else if value < 0.5 {
                &crate::symbols::QUIET
            } else {
                &crate::symbols::SOUND
            };
            let glyph = |c| {
                icon(speaker, 21.)
                    .absolute(14., (h - 21.) * 0.5)
                    .color(c)
                    .a11y_hidden()
            };
            track = track.child(glyph(g.ink()));
            fill = fill.clip_rounded(0.).child(glyph(Color::srgb(0x151519)));
        }
        let mut visual = el().size(w, 52.).child(track.child(fill));
        if style == Track::Standard && (0.04..=0.5).contains(&step) {
            for n in 0..=(1. / step).ceil() as i32 {
                let t = (n as f32 * step).min(1.);
                let x = knob * 0.5 + travel * t;
                visual = visual.child(
                    el().absolute(x - 1.5, 33.)
                        .size(3., 3.)
                        .radius(1.5)
                        .fill(Color::srgb(if g.dark { 0x48484a } else { 0xc6c6c8 }))
                        .a11y_hidden(),
                );
            }
        }
        if knob > 0. {
            let (tw, th) = LensProfile::Slider.extent(knob, 24., lift);
            let lens = el()
                .key(format!("{key}-thumb"))
                .absolute(thumb_center - tw / 2., 26. - th / 2.);
            let lens = if self.bind.is_none() && !g.reduced_motion {
                lens.group_press_scale_xy(1.55, 1.55)
            } else {
                lens
            };
            visual = visual.child(g.thumb(lens, tw, th, lift, Color::WHITE, LensProfile::Slider));
        }
        let slider = Slider::new(key, value)
            .knob_size(knob)
            .knobless(style == Track::Volume)
            .label(name)
            .value_text(format!("{:.0}%", 100. * value))
            .content(visual);
        bind_slider(motion, slider, value, travel, step, g.rtl, change)
    }

    pub fn segments(
        &self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        self.segment_row(key, options, w, selected, None, select)
    }

    /// Put one optical track over a photo without a second outer capsule.
    pub fn glass_segments(
        &self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        self.segment_row(
            key,
            options,
            w,
            selected,
            Some(Material::RegularSmall),
            select,
        )
    }

    fn segment_row(
        &self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        material: Option<Material>,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        // Keep the 48 dp gesture area independent of the compact visual track.
        const HIT: f32 = 48.;
        const TRACK: f32 = 32.;
        const INSET: f32 = 2.;
        let g = self.glass;
        let n = options.len();
        if n == 0 {
            return el();
        }
        let cell = w.max(1.) / n as f32;
        let face_width = (cell - 2. * INSET).max(1.);
        let selected = selected.min(n - 1);
        let initial = selected as f32 * cell;
        let last = (n - 1) as f32 * cell;
        let display = move |x: f32| if g.rtl { last - x } else { x };
        let (motion, pose) = self.driver(key, LensProfile::Segment);
        let x = pose.map_or(initial, |p| p.center);
        let lift = pose.map_or(0., |p| p.lift);
        let (thumb_w, thumb_h) = LensProfile::Segment.extent(face_width, TRACK - 2. * INSET, lift);
        let indicator = el()
            .key(format!("{key}-selection"))
            .absolute(display(x) + (cell - thumb_w) * 0.5, (TRACK - thumb_h) * 0.5);
        let indicator = if !g.reduced_motion && self.bind.is_none() {
            indicator.reflow_motion(motion::SNAPPY)
        } else {
            indicator
        };
        let indicator = g.thumb(
            indicator,
            thumb_w,
            thumb_h,
            lift,
            if g.dark && material.is_some() && !g.reduced_transparency {
                Color::WHITE.alpha(0.26)
            } else if g.dark {
                Color::srgb(0x5a5a5f)
            } else {
                Color::WHITE
            },
            LensProfile::Segment,
        );
        let rail = el().absolute(0., (HIT - TRACK) * 0.5).size(w, TRACK);
        let wash = Color::srgb(0x767680).alpha(if g.dark { 0.24 } else { 31. / 255. });
        let rail = if let Some(style) = material {
            // Paint the same system fill over the live backdrop before lifting the thumb.
            g.material(rail, TRACK * 0.5, style).child(
                el().absolute(0., 0.)
                    .size(w, TRACK)
                    .radius(TRACK * 0.5)
                    .fill(wash)
                    .a11y_hidden(),
            )
        } else {
            rail.radius(TRACK * 0.5).fill(wash)
        };
        let mut group = el()
            .key(key)
            .size(w, HIT)
            .role("tablist")
            .child(rail.child(indicator));
        let select = Rc::new(select);
        let secondary = if g.dark {
            Color::srgb(0xebebf5).alpha(178. / 255.)
        } else {
            Color::BLACK.alpha(0.58)
        };
        for (i, opt) in options.iter().enumerate() {
            let tint = self
                .bind
                .map_or(0., |(state, _)| state.segment_press(key, i));
            let go = select.clone();
            let name = opt.as_ref();
            let target = i as f32 * cell;
            let tap = motion.clone();
            let b = el()
                .key(format!("{key}-{i}"))
                .absolute(display(target), 0.)
                .size(cell, HIT)
                .center()
                .role("tab")
                .focusable(true)
                .label(name)
                .a11y_selected(i == selected)
                // The web mirror reads the focus flag. Native uses the proxy above.
                .focus_selected(cfg!(target_arch = "wasm32") && i == selected)
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    tap.release(s, initial, target);
                    if i != selected {
                        tx.haptic(Haptic::Selection);
                        go(s, i);
                    }
                })
                .child(
                    g.chrome_label(
                        name,
                        if cell < 64. { 12. } else { 13. },
                        if selected == i { 500. } else { 400. },
                        g.ink().mix(secondary, tint),
                    )
                    .max_w((cell - 8.).max(1.))
                    .truncate()
                    .a11y_hidden(),
                );
            group = group.child(if i == selected {
                motion.observe(b, initial)
            } else {
                motion.observe_segment(b, i, secondary)
            });
        }
        group
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                let logical = |point: f32| if g.rtl { w - point } else { point };
                let index_at = |point: f32| ((logical(point) / cell).floor() as usize).min(n - 1);
                if d.phase == Phase::Down {
                    // Drag only the selected indicator. Preserve the distance
                    // between the touching finger and its current center.
                    let start = d.start_x;
                    let anchor = logical(start) - x - cell * 0.5;
                    d.data_xy = [
                        anchor.clamp(-face_width * 0.5, face_width * 0.5),
                        f32::from(index_at(start) == selected),
                    ];
                    d.data = selected as f32;
                }
                if d.data_xy[1] == 0. {
                    return;
                }
                let index = index_at(d.x);
                if d.phase != Phase::Up {
                    let offset = logical(d.x) - cell * 0.5 - d.data_xy[0];
                    let clamped = offset.clamp(0., last);
                    if d.data as usize != index {
                        tx.haptic(Haptic::Selection);
                        d.data = index as f32;
                    }
                    motion.follow(
                        s,
                        initial,
                        clamped + crate::dynamics::rubber_band(0.55 * (offset - clamped), 12.),
                    );
                } else {
                    let i = if d.cancelled() {
                        selected
                    } else {
                        index.min(n - 1)
                    };
                    motion.release(s, initial, i as f32 * cell);
                    if !d.cancelled() && d.data as usize != i {
                        tx.haptic(Haptic::Selection);
                    }
                    if i != selected {
                        select(s, i);
                    }
                }
            })
    }
}
impl Glass {
    pub fn stepper<S: 'static>(
        self,
        key: &str,
        name: &str,
        value: i32,
        range: std::ops::RangeInclusive<i32>,
        change: impl Fn(&mut S, i32) + 'static,
    ) -> El {
        let mut body = row()
            .key(key)
            .dir(if self.rtl {
                rune::Direction::Rtl
            } else {
                rune::Direction::Ltr
            })
            .h(48.)
            .radius(24.)
            .fill(self.ink().alpha(0.10))
            .center_y();
        let change = Rc::new(change);
        for step in [-1, 1] {
            let symbol = if step < 0 { "−" } else { "+" };
            let f = change.clone();
            let next = value.saturating_add(step);
            let enabled = range.contains(&next) && next != value;
            let mut b = el()
                .size(62., 48.)
                .center()
                .label(format!(
                    "{} {name}, currently {value}",
                    if step < 0 { "Decrease" } else { "Increase" }
                ))
                .role("button")
                .key(format!("{key}-{step}"))
                .disabled(!enabled)
                .child(
                    label(
                        symbol,
                        24.,
                        470.,
                        self.ink().alpha(if enabled { 1. } else { 0.3 }),
                    )
                    .a11y_hidden(),
                );
            if enabled {
                b = self.pressable(b).on_press(move |s: &mut S, tx: &mut Tx| {
                    f(s, next);
                    tx.haptic(Haptic::Selection);
                });
            }
            body = body.child(b);
            if step < 0 {
                body = body.child(el().size(1., 18.).fill(self.ink().alpha(0.2)));
            }
        }
        body
    }

    pub fn page_control<S: 'static>(
        self,
        key: &str,
        count: usize,
        current: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let mut dots = row().key(key).role("tablist").dir(if self.rtl {
            rune::Direction::Rtl
        } else {
            rune::Direction::Ltr
        });
        let select = Rc::new(select);
        for i in 0..count {
            let select = select.clone();
            dots = dots.child(
                el().key(format!("{key}-{i}"))
                    .size(48., 48.)
                    .center()
                    .label(format!("Page {} of {count}", i + 1))
                    .role("tab")
                    .a11y_selected(i == current)
                    // The web mirror reads the focus flag. Native uses the proxy above.
                    .focus_selected(cfg!(target_arch = "wasm32") && i == current)
                    .focusable(true)
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        if i != current {
                            tx.haptic(Haptic::Selection);
                        }
                        select(s, i);
                    })
                    .child(
                        el().size(if i == current { 21. } else { 8. }, 8.)
                            .radius(4.)
                            .motion(motion::SNAPPY)
                            .fill(self.ink().alpha(if i == current { 0.95 } else { 0.25 })),
                    ),
            );
        }
        dots
    }

    pub fn badge(self, value: &str) -> El {
        el().min_w(22.)
            .h(22.)
            .px(6.)
            .radius(11.)
            .fill(Color::srgb(0xce222b))
            .center()
            .child(self.chrome_label(value, 12., 680., Color::WHITE))
    }
    pub fn progress(self, name: &str, amount: f32, circular: bool) -> El {
        let k = self.kit();
        if circular {
            ProgressCircle::new(amount)
                .label(name)
                .size(34.)
                .color(self.accent())
                .build(&k)
        } else {
            Progress::new(Some(amount))
                .label(name)
                .height(6.)
                .color(self.accent())
                .build(&k)
        }
    }
    pub fn activity(self) -> El {
        #[cfg(target_arch = "wasm32")]
        let indicator = rune_kit::Loader::new().paused(self.reduced_motion);
        #[cfg(not(target_arch = "wasm32"))]
        let indicator = rune_kit::Spinner::new();
        indicator
            .size(24.)
            .color(self.muted())
            .essential(false)
            .build(&self.kit())
    }
    pub fn unavailable<S: 'static>(
        self,
        title: &str,
        description: &str,
        action: &str,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        self.unavailable_keyed("retry", title, description, action, press)
    }
    pub fn unavailable_keyed<S: 'static>(
        self,
        key: &str,
        title: &str,
        description: &str,
        action: &str,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        col()
            .w_full()
            .items_center()
            .gap(12.)
            .child(self.content_label(title, 22., 670., self.ink()).wrap())
            .child(
                self.content_label(description, 16., 420., self.muted())
                    .wrap(),
            )
            .child(self.button(key, action, 188., Emphasis::Regular, press))
    }
}
