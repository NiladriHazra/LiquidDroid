//! A continuous control with three reference positions. The large thumb and
//! hit testing share a center line, including the inset at either endpoint.
use super::*;
use crate::{Controls, symbols};

impl Glass {
    pub fn adaptive_slider<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        value: f32,
        captions: [&str; 3],
        discrete: bool,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        self.plain()
            .adaptive_slider(key, name, w, value, captions, discrete, change)
    }
}

impl<S: 'static> Controls<'_, S> {
    /// Captions refer to the low, midpoint and high values, in logical order.
    pub fn adaptive_slider(
        &self,
        key: &str,
        name: &str,
        w: f32,
        value: f32,
        captions: [&str; 3],
        discrete: bool,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        self.adaptive_track(
            key,
            name,
            w,
            value,
            if discrete { 0.5 } else { 0. },
            Some(captions),
            change,
        )
    }

    pub(super) fn adaptive_track(
        &self,
        key: &str,
        name: &str,
        w: f32,
        value: f32,
        step: f32,
        captions: Option<[&str; 3]>,
        change: impl Fn(&mut S, f32, bool) + 'static,
    ) -> El {
        let g = self.glass;
        let w = w.max(48.);
        let value = if value.is_finite() {
            value.clamp(0., 1.)
        } else {
            0.5
        };
        let value = if step == 0.5 {
            (value * 2.).round() * 0.5
        } else {
            value
        };
        let (motion, pose) = self.driver(key);
        let cell = (w - 6.) / 3.;
        let travel = 2. * cell;
        let selected = (value * 2.).round() as usize;
        let lift = pose.map_or(0., |p| p.lift);
        let x = if step > 0. {
            pose.map_or(value * travel, |p| p.center)
        } else {
            value * travel
        };
        let tw = cell * pose.map_or(1., |p| p.scale_x);
        let th = 46. * pose.map_or(1., |p| p.scale_y);
        let mut rail =
            el().size(w, 52.)
                .radius(26.)
                .fill(g.ink().alpha(if g.dark { 0.17 } else { 0.11 }));
        let thumb = el()
            .key(format!("{key}-thumb"))
            .absolute(3. + x + (cell - tw) * 0.5, (52. - th) * 0.5);
        let ink = if g.dark {
            Color::srgb(0x525257)
        } else {
            Color::WHITE
        };
        rail = rail.child(g.thumb(thumb, tw, th, lift, ink));
        let mut labels = row().w(w).px(3.);
        for (i, symbol) in [&symbols::SOFT, &symbols::AUTO, &symbols::STRONG]
            .into_iter()
            .enumerate()
        {
            let mark = if i == selected { g.ink() } else { g.muted() };
            rail = rail.child(
                el().absolute(3. + cell * i as f32, 0.)
                    .size(cell, 52.)
                    .center()
                    .child(icon(symbol, 22.0_f32.min(cell)).color(mark).a11y_hidden()),
            );
            if let Some(names) = captions {
                labels = labels.child(
                    col().w(cell).items_center().child(
                        g.chrome_label(
                            names[i],
                            12.,
                            if i == selected { 580. } else { 450. },
                            g.ink(),
                        )
                        .max_w((cell - 4.).max(1.))
                        .truncate()
                        .a11y_hidden(),
                    ),
                );
            }
        }
        let mut content = col().w(w).gap(5.).child(rail);
        if captions.is_some() {
            content = content.child(labels);
        }
        let value_text = match captions {
            Some(names) if step == 0.5 => names[selected].to_owned(),
            _ => format!("{:.0}%", value * 100.),
        };
        let mut slider = Slider::new(key, value)
            .knob_size(cell + 6.)
            .label(name)
            .keyboard_step(if step > 0. { step } else { 0.05 })
            .value_text(value_text);
        if step > 0. {
            slider = slider.step(step);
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
            .content(content)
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
}
