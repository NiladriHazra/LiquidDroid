//! Keep Smooth's drawing, hit rectangles, accessible roles and right-to-left
//! layout. During a local level edit only the changed layer is submitted.
//! Device, session or theme changes still invalidate the entire page.
use crate::state::{Act, Quick, Slide, What};
use crate::surface::{Cx, px};
use crate::ui::{Out, Ui};
use crate::views::quick;
use smooth_compose::{Glass, Layer};
use smooth_core::{Rect, rect};
use windows::UI::Composition::ContainerVisual;
use windows::core::Result;
use windows_numerics::Vector3;

pub fn value_at(r: Rect, thick: bool, rtl: bool, x: f32) -> f32 {
    let x = if rtl { r.x + r.right() - x } else { x };
    let inset = if thick { r.h * 0.5 } else { 0. };
    ((x - r.x - inset) / (r.w - 2. * inset).max(1.)).clamp(0., 1.)
}

struct Meter {
    layer: Layer,
    index: usize,
    muted: bool,
}

#[derive(Default)]
pub struct Meters(Vec<Meter>);

impl Meters {
    pub fn layout(
        &mut self,
        cx: &Cx,
        root: &ContainerVisual,
        chrome: &Layer,
        glass: &Glass,
        at: Rect,
        what: &What,
        out: &mut Out,
    ) -> Result<()> {
        let mut n = 0;
        if matches!(what, What::Quick(Quick::Main)) {
            for (index, spot) in out.spots.iter().enumerate() {
                if !matches!(spot.act, Act::Slide(Slide::Brightness(_) | Slide::Volume)) {
                    continue;
                }
                if n == self.0.len() {
                    let layer = cx.gfx.layer()?;
                    root.Children()?
                        .InsertAbove(&layer.visual, &chrome.visual)?;
                    self.0.push(Meter {
                        layer,
                        index,
                        muted: false,
                    });
                }
                self.0[n].index = index;
                n += 1;
            }
        }
        for m in self.0.drain(n..) {
            root.Children()?.Remove(&m.layer.visual)?;
        }
        self.refresh(cx, glass, at, out, true)?;
        Ok(())
    }

    pub fn refresh(
        &mut self,
        cx: &Cx,
        glass: &Glass,
        at: Rect,
        out: &mut Out,
        full: bool,
    ) -> Result<bool> {
        if self.0.is_empty() {
            return Ok(false);
        }
        for m in &mut self.0 {
            let s = &mut out.spots[m.index];
            let Act::Slide(kind) = &s.act else {
                return Ok(false);
            };
            let sound = &cx.st.sound;
            let (v, muted) = match kind {
                Slide::Volume => (if sound.muted { 0. } else { sound.volume }, sound.muted),
                Slide::Brightness(id) => {
                    let Some(screen) = cx.st.screens.iter().find(|x| x.monitor == *id) else {
                        return Ok(false);
                    };
                    (screen.level, false)
                }
                _ => return Ok(false),
            };
            if !full && s.value == v && m.muted == muted && !m.layer.stale() {
                continue;
            }
            let r = s.r;
            let a = px(r, cx.scale);
            if full {
                m.layer.visual.SetOffset(Vector3 {
                    X: a.x,
                    Y: a.y,
                    Z: 0.,
                })?;
            }
            let light = glass.source(px(at, cx.scale)).map(|b| b.offset(a.x, a.y));
            m.layer.paint(r.w, r.h, cx.scale, |p| {
                p.light = light;
                let mut ui = Ui::new(p, cx.st, cx.ctx);
                quick::meter(&mut ui, rect(0., 0., r.w, r.h), kind, v);
                ui.done();
            })?;
            (s.value, m.muted) = (v, muted);
        }
        Ok(true)
    }
}

#[test]
fn liquid_slider_endpoints_and_fractional_dpi() {
    for scale in [1., 1.25, 1.5, 1.75, 2.] {
        let r = rect(18. * scale, 12. * scale, 278. * scale, 38. * scale);
        for rtl in [true, false] {
            for thick in [true, false] {
                let d = if thick { r.h / 2. } else { 0. };
                for i in -10..=110 {
                    let value = i as f32 / 100.;
                    let x = r.x + d + (r.w - 2. * d) * if rtl { 1. - value } else { value };
                    assert!((value_at(r, thick, rtl, x) - value.clamp(0., 1.)).abs() < 0.0001);
                }
            }
        }
    }
}
