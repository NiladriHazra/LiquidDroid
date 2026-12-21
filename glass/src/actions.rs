//! A toolbar of neighboring glass circles. Hit targets remain separate
//! while the optical edge joins and splits as the spacing changes.
use crate::{Glass, Quality, material::LENS};
use rune::{El, Haptic, Icon, Tx, el, icon, row};
use std::rc::Rc;

#[derive(Clone, Copy)]
pub struct ToolbarAction<'a> {
    pub label: &'a str,
    pub icon: &'static Icon,
}

#[derive(Debug, Clone, Copy)]
struct GroupLayout {
    d: f32,
    step: f32,
    width: f32,
}
impl GroupLayout {
    fn new(count: usize, available: f32, spacing: f32) -> Self {
        let count = count as f32;
        let available = if available.is_finite() {
            available.max(48. * count)
        } else {
            56. * count
        };
        let d = (available / count).clamp(48., 56.);
        let preferred = if spacing.is_finite() {
            d + spacing.clamp(-8., 72.)
        } else {
            d + 8.
        };
        let step = preferred.clamp(48., ((available - d) / (count - 1.).max(1.)).max(48.));
        Self {
            d,
            step,
            width: d + step * (count - 1.),
        }
    }
}

impl Glass {
    /// Present from two through five neighboring buttons. Spacing is the
    /// distance between circle edges in logical points. A negative value
    /// makes them overlap. Narrow viewports allow horizontal scrolling.
    pub fn action_group<S: 'static>(
        self,
        key: &str,
        label: &str,
        available: f32,
        spacing: f32,
        actions: &[ToolbarAction<'_>],
        on_select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let n = actions.len();
        if !(2..=5).contains(&n) {
            return el();
        }
        let available = if available.is_finite() {
            available.max(1.)
        } else {
            56. * n as f32
        };
        let GroupLayout { d, step, width } = GroupLayout::new(n, available, spacing);
        let mut group = el().key(key).size(width, d).label(label).role("toolbar");
        let borders = self.ink().alpha(0.14);
        let single = self.quality == Quality::Frosted || self.reduced_transparency;
        if !single {
            let lens = el()
                .absolute(0., 0.)
                .size(width, d)
                .radius(d * 0.5)
                .effect(LENS | 0x200)
                .effect_data([
                    n as f32,
                    if self.dark { 0.47 } else { 0.37 },
                    f32::from(self.dark),
                    3.,
                ])
                .effect_backdrop(true)
                .effect_applies_opacity(true)
                .effect_backdrop_bounded(true)
                .effect_backdrop_coalesce(true)
                .effect_bleed(3.)
                .effect_fallback(self.body().alpha(0.91))
                .effect_fallback_border(0.75, borders)
                .a11y_hidden();
            group = group.child(lens);
        }
        let callback = Rc::new(on_select);
        for (i, action) in actions.iter().enumerate() {
            let x = if self.rtl { n - 1 - i } else { i } as f32 * step;
            let width = step.min(d);
            if single {
                group = group.child(
                    self.surface(el().absolute(x, 0.).size(d, d), d * 0.5)
                        .a11y_hidden(),
                );
            }
            let handler = callback.clone();
            let hit = el()
                .key(format!("{key}-{i}"))
                .absolute(x + (d - width) * 0.5, 0.)
                .size(width, d)
                .radius(width * 0.5)
                .center()
                .label(action.label)
                .role("button")
                .press_fill(self.ink().alpha(0.10));
            let symbol = icon(action.icon, 23.).color(self.ink()).a11y_hidden();
            let symbol = if self.reduced_motion {
                symbol
            } else {
                symbol.group_press_scale_xy(1.12, 1.12)
            };
            group = group.child(
                self.pressable(hit)
                    .press_group()
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        tx.haptic(Haptic::Selection);
                        handler(s, i);
                    })
                    .child(symbol),
            );
        }
        let viewport = row().w(available).h(d);
        if width > available {
            viewport.scroll_x().child(group)
        } else {
            viewport.center().child(group)
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn hit_areas_do_not_shrink_or_overlap() {
        for n in 2..=5 {
            for w in [24., 177., 240., 320., 468.] {
                for gap in [-80., -8., 0., 6., 33., 80., f32::NAN] {
                    let m = GroupLayout::new(n, w, gap);
                    assert!(m.d >= 48. && m.step >= 48.);
                    assert!(m.width <= w.max(48. * n as f32) + 0.01);
                    assert!((m.width - m.d - m.step * (n - 1) as f32).abs() < 0.01);
                }
            }
        }
    }
}
