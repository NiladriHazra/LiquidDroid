//! Controlled components. Keep application state in the Rune model.
//! Keys are scoped by the caller, so a label can change without losing focus.
use crate::{Glass, Material};
use rune::{Color, El, Haptic, Icon, Phase, TextStyle, Tx, col, el, icon, row, text, tok::motion};
use rune_kit::{Progress, ProgressCircle, Spinner, headless::Slider};
use std::rc::Rc;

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

pub fn label(s: impl Into<String>, size: f32, weight: f32, color: Color) -> El {
    text(s.into())
        .font(TextStyle::new(size, weight))
        .color(color)
}

impl Glass {
    pub fn pressable(self, base: El) -> El {
        let base = base
            .focusable(true)
            .press_brightness(if self.dark { 1.22 } else { 0.88 });
        if self.reduced_motion {
            base
        } else {
            base.press_scale(0.958)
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
        let base = el()
            .size(w.max(48.), 50.)
            .radius(25.)
            .center()
            .key(key)
            .label(name)
            .role("button");
        let (body, ink) = match style {
            Emphasis::Regular => (self.surface(base, 25.), self.ink()),
            Emphasis::Prominent => (base.fill(Color::srgb(0x0063d9)), Color::WHITE),
            Emphasis::Destructive => (base.fill(Color::srgb(0xc52329)), Color::WHITE),
        };
        self.pressable(body)
            .on_press(press)
            .child(label(name, 16., 610., ink).a11y_hidden())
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

    /// Tapping the entire row toggles the switch. A horizontal drag commits on release.
    pub fn switch<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        checked: bool,
        change: impl Fn(&mut S, bool) + 'static,
    ) -> El {
        let change = Rc::new(change);
        let tap = change.clone();
        let thumb = el()
            .key("thumb")
            .absolute(if checked != self.rtl { 23. } else { 3. }, 3.)
            .size(32., 26.)
            .radius(13.)
            .fill(Color::WHITE)
            .shadow(1., 4., Color::BLACK.alpha(0.21))
            .group_press_scale_xy(1.14, 1.08);
        let thumb = if self.reduced_motion {
            thumb
        } else {
            thumb.reflow_motion(motion::SNAPPY)
        };
        let track = el()
            .size(58., 32.)
            .radius(16.)
            .motion(motion::SNAPPY)
            .fill(if checked {
                Color::srgb(0x22b957)
            } else {
                self.ink().alpha(0.23)
            })
            .child(thumb);
        let title = label(name, 16., 500., self.ink())
            .w((w - 70.).max(1.))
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
                tap(s, !checked);
                tx.haptic(Haptic::Selection);
            })
            .claims_drag_axis(true)
            .drag_threshold(5.)
            .on_drag(move |s: &mut S, d, tx| {
                if d.phase == Phase::Up && !d.cancelled() && d.dx.abs() > 5. {
                    let next = (d.dx > 0.) != self.rtl;
                    if checked != next {
                        change(s, next);
                        tx.haptic(Haptic::Selection);
                    }
                }
            });
        if self.rtl {
            body.child(track).child(title)
        } else {
            body.child(title).child(track)
        }
    }

    /// Value and step are normalized to 0..=1. `commit` marks release or a discrete
    /// keyboard/accessibility adjustment. A zero step gives continuous scrubbing.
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
        let value = if value.is_finite() {
            value.clamp(0., 1.)
        } else {
            0.
        };
        let w = w.max(48.);
        let knob = if style == Track::Volume { 0. } else { 36. };
        let h = match style {
            Track::Standard => 6.,
            Track::Adaptive => 14.,
            Track::Volume => 40.,
        };
        let filled = knob * 0.5 + (w - knob) * value;
        let x = if self.rtl { w - filled } else { 0. };
        let track = el()
            .absolute(0., (52. - h) * 0.5)
            .size(w, h)
            .radius(h * 0.5)
            .fill(self.ink().alpha(0.17))
            .clip_rounded(h * 0.5)
            .child(
                el().absolute(x, 0.)
                    .size(filled, h)
                    .fill(if style == Track::Volume {
                        self.ink()
                    } else {
                        self.accent()
                    }),
            );
        let mut visual = el().size(w, 52.).child(track);
        if style == Track::Adaptive && (0.04..=0.5).contains(&step) {
            for n in 1..(1. / step).ceil() as i32 {
                let t = n as f32 * step;
                let x = knob * 0.5 + (w - knob) * if self.rtl { 1. - t } else { t };
                visual = visual.child(el().absolute(x - 1.5, 24.5).size(3., 3.).radius(1.5).fill(
                    if t <= value {
                        Color::WHITE
                    } else {
                        self.muted()
                    },
                ));
            }
        }
        if knob > 0. {
            let left = if self.rtl {
                w - filled - knob * 0.5
            } else {
                filled - knob * 0.5
            };
            let lens = el()
                .absolute(left, 13.)
                .size(knob, 26.)
                .radius(13.)
                .fill(Color::WHITE.alpha(0.85))
                .shadow(2., 7., Color::BLACK.alpha(0.2));
            visual = visual.child(
                self.material(lens, 13., Material::Clear)
                    .group_press_scale_xy(1.26, 1.23),
            );
        }
        let mut slider = Slider::new(key, value)
            .knob_size(knob)
            .label(name)
            .value_text(format!("{:.0}%", 100. * value))
            .keyboard_step(if step > 0. { step } else { 0.05 });
        if step.is_finite() && step > 0. {
            slider = slider.step(step.min(1.));
        }
        if style == Track::Volume {
            slider = slider.knobless(true);
        }
        slider
            .on_change(change)
            .content(visual)
            .build()
            .press_group()
    }

    pub fn segments<S: 'static>(
        self,
        key: &str,
        options: &[impl AsRef<str>],
        w: f32,
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let n = options.len();
        if n == 0 {
            return el();
        }
        let cell = (w - 8.).max(1.) / n as f32;
        let selected = selected.min(n - 1);
        let display = |i: usize| if self.rtl { n - 1 - i } else { i };
        let indicator = el()
            .key("selection")
            .absolute(4. + cell * display(selected) as f32, 4.)
            .size(cell, 40.)
            .radius(20.)
            .fill(if self.dark {
                Color::srgb(0x535560)
            } else {
                Color::WHITE
            })
            .shadow(1.5, 4., Color::BLACK.alpha(0.12));
        let indicator = if self.reduced_motion {
            indicator
        } else {
            indicator.reflow_motion(motion::SNAPPY)
        };
        let mut group = el()
            .key(key)
            .size(w, 48.)
            .role("tablist")
            .radius(24.)
            .fill(self.ink().alpha(0.10))
            .child(indicator);
        let select = Rc::new(select);
        for (i, opt) in options.iter().enumerate() {
            let go = select.clone();
            let name = opt.as_ref();
            group = group.child(
                el().key(format!("{key}-{i}"))
                    .absolute(4. + display(i) as f32 * cell, 0.)
                    .size(cell, 48.)
                    .center()
                    .role("tab")
                    .focusable(true)
                    .label(name)
                    .a11y_selected(i == selected)
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        go(s, i);
                        if i != selected {
                            tx.haptic(Haptic::Selection);
                        }
                    })
                    .child(
                        label(
                            name,
                            if cell < 88. { 13. } else { 15. },
                            if selected == i { 620. } else { 490. },
                            self.ink(),
                        )
                        .a11y_hidden(),
                    ),
            );
        }
        group
            .claims_drag_axis(true)
            .drag_threshold(5.)
            .on_drag(move |s: &mut S, d, tx| {
                if d.phase != Phase::Up || d.cancelled() {
                    return;
                }
                let pos = (((d.x - 4.) / cell).floor() as usize).min(n - 1);
                let i = if self.rtl { n - 1 - pos } else { pos };
                if i != selected {
                    select(s, i);
                    tx.haptic(Haptic::Selection);
                }
            })
    }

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
                    "{} {name}",
                    if step < 0 { "Decrease" } else { "Increase" }
                ))
                .role("button")
                .key(format!("{key}-{step}"))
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
        let mut dots = row().key(key).role("tablist");
        let select = Rc::new(select);
        for idx in 0..count {
            let i = if self.rtl { count - 1 - idx } else { idx };
            let select = select.clone();
            dots = dots.child(
                el().key(format!("{key}-{i}"))
                    .size(44., 48.)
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
            .child(label(value, 12., 680., Color::WHITE))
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
        col()
            .w_full()
            .items_center()
            .gap(12.)
            .child(label(title, 22., 670., self.ink()))
            .child(label(description, 16., 420., self.muted()).wrap())
            .child(self.button("retry", action, 160., Emphasis::Regular, press))
    }
}
