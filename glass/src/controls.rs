//! Controlled components. Keep application state in the Rune model.
//! Keys are scoped by the caller, so a label can change without losing focus.
use crate::{Glass, Material};
use rune::{Color, El, Haptic, Icon, Phase, TextStyle, Tx, col, el, icon, row, text, tok::motion};
use rune_kit::{Progress, ProgressCircle, Spinner, headless::Slider};
use std::rc::Rc;
mod adaptive;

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
        .font(TextStyle::new(size, weight))
        .color(color)
}

impl Glass {
    pub fn pressable(self, base: El) -> El {
        let base = base
            .focusable(true)
            .press_brightness(if self.dark { 1.20 } else { 1.055 });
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
            Emphasis::Regular => (self.surface(base, r), self.ink()),
            emphasis => {
                let color = if emphasis == Emphasis::Destructive {
                    Color::srgb(0xc52329)
                } else {
                    Color::srgb(0x006bdd)
                };
                let body = if self.reduced_transparency || self.quality == crate::Quality::Frosted {
                    base.fill(color)
                } else {
                    self.material(base, r, Material::Clear).child(
                        el().absolute(0., 0.)
                            .size(w, h)
                            .radius(r)
                            .fill(color.alpha(0.91))
                            .border(0.6, Color::WHITE.alpha(0.18))
                            .a11y_hidden(),
                    )
                };
                (body, Color::WHITE)
            }
        };
        let body = body.child(
            self.chrome_label(name, pt, 550., ink)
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
        self.pressable(hit).on_press(press).child(body)
    }

    pub fn icon_button<S: 'static>(
        self,
        key: &str,
        name: &str,
        glyph: &'static Icon,
        press: impl Fn(&mut S) + 'static,
    ) -> El {
        self.pressable(self.surface(el().key(key).size(48., 48.).center(), 24.))
            .label(name)
            .role("button")
            .on_press(press)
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

    fn thumb(self, element: El, w: f32, h: f32, lift: f32, color: Color) -> El {
        let r = h / 2.;
        let base = element.size(w, h).radius(r).shadow(
            1.7 + lift * 2.,
            4. + lift * 4.,
            Color::BLACK.alpha(0.17 + lift * 0.06),
        );
        if lift <= 0.005 || self.reduced_transparency {
            return base.fill(color);
        }
        let glass = Glass {
            dark: false,
            ..self
        };
        // Fade the opaque core after refraction. A fill *below* the lens loses
        // the underlying rail, since the source is captured in paint order.
        glass.material(base, r, Material::Clear).child(
            el().absolute(0., 0.)
                .size(w, h)
                .radius(r)
                .fill(color.alpha(1. - lift))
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
        const TRAVEL: f32 = 22.;
        let g = self.glass;
        let checked_x = if checked { TRAVEL } else { 0. };
        let (motion, pose) = self.driver(key);
        let visual = pose.map(|p| p.center).unwrap_or(checked_x);
        let lift = pose.map(|p| p.lift).unwrap_or(0.);
        let (tw, th) = pose
            .map(|p| {
                (
                    (37. + 15. * lift) * p.scale_x,
                    (24. + 10.7 * lift) * p.scale_y,
                )
            })
            .unwrap_or((37., 24.));
        let left = 20.5 + if g.rtl { TRAVEL - visual } else { visual } - tw / 2.;
        let thumb = el()
            .key(format!("{key}-thumb"))
            .absolute(left, 14. - th / 2.);
        let thumb = if self.bind.is_none() && !g.reduced_motion {
            thumb
                .reflow_motion(motion::SNAPPY)
                .group_press_scale_xy(1.14, 1.08)
        } else {
            thumb
        };
        let t = (visual / TRAVEL).clamp(0., 1.);
        let track = el()
            .size(63., 28.)
            .radius(14.)
            .fill(g.ink().alpha(if g.dark { 0.22 } else { 0.105 }))
            .child(
                el().absolute(0., 0.)
                    .size(63., 28.)
                    .radius(14.)
                    .fill(Color::srgb(0x34c759).alpha(t)),
            )
            .child(g.thumb(thumb, tw, th, lift, Color::WHITE))
            .a11y_hidden();
        let change = Rc::new(change);
        let tap = change.clone();
        let tap_motion = motion.clone();
        let drag_motion = motion.clone();
        let title = g
            .content_label(name, 17., 440., g.ink())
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
                tx.haptic(Haptic::Selection);
            })
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                if d.phase == Phase::Down {
                    d.data = visual.clamp(0., TRAVEL);
                }
                let x = d.data + if g.rtl { -d.dx } else { d.dx };
                let edge = x.clamp(0., TRAVEL);
                if d.phase != Phase::Up {
                    drag_motion.follow(
                        s,
                        checked_x,
                        edge + crate::dynamics::rubber_band(x - edge, 3.),
                    );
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
                    tx.haptic(Haptic::Selection);
                }
            });
        let body = motion.observe(body, checked_x);
        if g.rtl {
            body.child(track).child(title)
        } else {
            body.child(title).child(track)
        }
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
        let (motion, pose) = self.driver(key);
        let lift = pose.map_or(0., |p| p.lift);
        let (knob, h) = if style == Track::Volume {
            (0., 40. + 4. * lift)
        } else {
            (37., 6. + lift * 1.5)
        };
        let travel = w - knob;
        let filled = knob * 0.5 + travel * value;
        let mut track = el()
            .absolute(0., (52. - h) * 0.5)
            .size(w, h)
            .radius(h * 0.5)
            .fill(
                g.ink()
                    .alpha(if style == Track::Volume { 0.09 } else { 0.16 }),
            )
            .clip_rounded(h * 0.5)
            .a11y_hidden();
        let mut fill = el()
            .absolute(0., 0.)
            .size(filled, h)
            .fill(if style == Track::Volume {
                Color::WHITE
            } else {
                g.accent()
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
                    el().absolute(x - 1.5, 24.5)
                        .size(3., 3.)
                        .radius(1.5)
                        .fill(if t <= value { Color::WHITE } else { g.muted() })
                        .a11y_hidden(),
                );
            }
        }
        if knob > 0. {
            let tw = (knob + 10. * lift) * pose.map_or(1., |p| p.scale_x);
            let th = (24. + 8. * lift) * pose.map_or(1., |p| p.scale_y);
            let lens = el()
                .key(format!("{key}-thumb"))
                .absolute(filled - tw / 2., 26. - th / 2.);
            let lens = if self.bind.is_none() && !g.reduced_motion {
                lens.group_press_scale_xy(1.2, 1.19)
            } else {
                lens
            };
            visual = visual.child(g.thumb(lens, tw, th, lift, Color::WHITE));
        }
        let mut slider = Slider::new(key, value)
            .knob_size(knob)
            .label(name)
            .value_text(format!("{:.0}%", 100. * value))
            .keyboard_step(if step > 0. { step } else { 0.05 });
        if step > 0. {
            slider = slider.step(step);
        }
        if style == Track::Volume {
            slider = slider.knobless(true);
        }
        let follow = motion.clone();
        let control = slider
            .on_change_tx(move |s: &mut S, v, done, tx| {
                if done {
                    follow.release(s, value * travel, v * travel);
                } else {
                    follow.follow(s, value * travel, v * travel);
                }
                if step > 0. && (v - value).abs() > step * 0.4 {
                    tx.haptic(Haptic::Selection);
                }
                change(s, v, done);
            })
            .content(visual)
            .build()
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .press_group()
            .dir(if g.rtl {
                rune::Direction::Rtl
            } else {
                rune::Direction::Ltr
            });
        motion.observe(control, value * travel)
    }

    pub fn segments(
        &self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let g = self.glass;
        let n = options.len();
        if n == 0 {
            return el();
        }
        let cell = (w - 4.).max(1.) / n as f32;
        let selected = selected.min(n - 1);
        let initial = selected as f32 * cell;
        let last = (n - 1) as f32 * cell;
        let display = move |x: f32| if g.rtl { last - x } else { x };
        let (motion, pose) = self.driver(key);
        let x = pose.map_or(initial, |p| p.center);
        let lift = pose.map_or(0., |p| p.lift);
        let thumb_w = cell * pose.map_or(1., |p| p.scale_x);
        let thumb_h = 32. * pose.map_or(1., |p| p.scale_y) + lift * 5.;
        let indicator = el()
            .key(format!("{key}-selection"))
            .absolute(2. + display(x) + (cell - thumb_w) * 0.5, 18. - thumb_h / 2.);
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
            if g.dark {
                Color::srgb(0x52545b)
            } else {
                Color::WHITE
            },
        );
        let mut group = el().key(key).size(w, 48.).role("tablist").child(
            el().absolute(0., 6.)
                .size(w, 36.)
                .radius(18.)
                .fill(g.ink().alpha(0.115))
                .child(indicator),
        );
        let select = Rc::new(select);
        for (i, opt) in options.iter().enumerate() {
            let go = select.clone();
            let name = opt.as_ref();
            let target = i as f32 * cell;
            let tap = motion.clone();
            let b = el()
                .key(format!("{key}-{i}"))
                .absolute(2. + display(target), 0.)
                .size(cell, 48.)
                .center()
                .role("tab")
                .focusable(true)
                .label(name)
                .a11y_selected(i == selected)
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
                        if cell < 88. { 12. } else { 14. },
                        if selected == i { 600. } else { 500. },
                        g.ink(),
                    )
                    .max_w((cell - 8.).max(1.))
                    .truncate()
                    .a11y_hidden(),
                );
            group = group.child(motion.observe(b, initial));
        }
        group
            .touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                let offset = display(d.x - 2. - cell * 0.5);
                let clamped = offset.clamp(0., last);
                let index = (clamped / cell).round() as usize;
                if d.phase == Phase::Down {
                    d.data = selected as f32;
                }
                if d.phase != Phase::Up {
                    if d.data as usize != index {
                        tx.haptic(Haptic::Selection);
                        d.data = index as f32;
                    }
                    motion.follow(
                        s,
                        initial,
                        clamped + crate::dynamics::rubber_band(offset - clamped, 7.),
                    );
                } else {
                    let i = if d.cancelled() {
                        selected
                    } else {
                        index.min(n - 1)
                    };
                    motion.release(s, initial, i as f32 * cell);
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
                    .focusable(true)
                    .on_press(move |s: &mut S| select(s, i))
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
        Spinner::new()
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
