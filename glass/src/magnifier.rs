//! A live optical magnifier. The GPU reads an explicit region spanning the
//! sample and the lens, without making a CPU screenshot of the surface.
use crate::{Glass, dynamics::Spring, material::LENS, overlays::Bounds};
use rune::{Color, El, Haptic, Phase, Tx, el};
use std::time::Duration;

#[derive(Clone, Copy, Debug, Default)]
pub struct Magnifier {
    sample: [f32; 2],
    body: [Spring; 2],
    reveal: Spring,
    visible: bool,
    content_height: f32,
    below: bool,
    flip: Spring,
}

/// Geometry in the same coordinate space as the viewport and the pointer.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct LoupeGeometry {
    /// Left, top, width and height of the displayed lens.
    pub rect: [f32; 4],
    /// Displacement in logical points from lens center to sample center.
    pub offset: [f32; 2],
    pub zoom: f32,
}

impl Magnifier {
    // Keep the lens above the finger until it gets too close to the top.
    // A small hysteresis band avoids repeated reversals at the boundary.
    fn track_touch(&mut self, point: [f32; 2], height: f32) {
        self.content_height = height;
        let boundary = (height * 0.5).min(90.);
        let threshold = boundary + if self.below { 9. } else { -9. };
        self.below = point[1] < threshold;
        self.flip.retarget(f32::from(self.below));
        if !self.mounted() {
            self.flip.finish();
        }
        self.show(point);
    }
    pub fn at(point: [f32; 2]) -> Self {
        let mut lens = Self::default();
        lens.show(point);
        lens.reveal.finish();
        lens
    }
    pub fn show(&mut self, point: [f32; 2]) {
        if !point.iter().all(|v| v.is_finite()) {
            return;
        }
        if !self.mounted() {
            self.body = point.map(Spring::at);
        }
        self.sample = point;
        self.visible = true;
        self.reveal.retarget(1.);
        for (axis, value) in self.body.iter_mut().zip(point) {
            axis.retarget(value);
        }
    }
    pub fn dismiss(&mut self) {
        self.visible = false;
        self.reveal.retarget(0.);
    }
    pub fn visible(&self) -> bool {
        self.visible
    }
    pub fn mounted(&self) -> bool {
        self.visible || self.reveal.active()
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if !self.mounted()
            || !(self.reveal.active() || self.flip.active() || self.body.iter().any(|s| s.active()))
        {
            return false;
        }
        if reduced {
            self.reveal.finish();
            self.flip.finish();
            for s in &mut self.body {
                s.finish();
            }
        } else {
            self.flip.step(dt, 0.19);
            self.reveal
                .step(dt, if self.visible { 0.265 } else { 0.205 });
            for s in &mut self.body {
                s.step(dt, 0.15);
            }
        }
        true
    }
    pub fn geometry(&self, viewport: Bounds, zoom: f32, reduced: bool) -> Option<LoupeGeometry> {
        let Bounds {
            x,
            y,
            width,
            height,
        } = viewport;
        if !self.mounted()
            || width < 32.
            || height < 24.
            || ![x, y, width, height, zoom].iter().all(|v| v.is_finite())
        {
            return None;
        }
        let phase = if reduced {
            f32::from(self.visible)
        } else {
            self.reveal.position().clamp(0., 1.)
        };
        if phase < 0.02 {
            return None;
        }
        let zoom = zoom.clamp(1.1, 4.);
        let [bx, by] = if reduced {
            self.sample
        } else {
            self.body.map(|s| s.position())
        };
        let size = 0.58 + phase * 0.42;
        let rest = (150. * size).min(width - 8.);
        let pad = rest * 0.5 + 3.;
        let room = (bx - x - pad).min(x + width - pad - bx);
        let stretch = if reduced {
            0.
        } else {
            let limit = ((width - 8.) / rest - 1.).clamp(0., 0.105);
            limit * (room / 12.).clamp(0., 1.) * (self.body[0].speed().abs() / 780.).tanh()
        };
        let w = rest * (1. + stretch);
        let h = (66. * size / (1. + stretch)).min(height - 8.).min(w);
        let [sx, sy] = self.sample;
        // Constrain the source as well as the visible pane. This avoids
        // smearing the edge of the last texel across the enlarged text.
        let u = w * 0.5 / zoom;
        let v = h * 0.5 / zoom;
        let sample_x = sx.clamp(x + u, x + width - u);
        let sample_y = sy.clamp(y + v, y + height - v);
        let cx = bx.clamp(x + w * 0.5 + 3., x + width - w * 0.5 - 3.);
        let flip = if reduced {
            f32::from(self.below)
        } else {
            self.flip.position()
        };
        let cy = (by + (h * 0.5 + 26.) * (2. * flip - 1.))
            .clamp(y + h * 0.5 + 3., y + height - h * 0.5 - 3.);
        Some(LoupeGeometry {
            rect: [cx - w * 0.5, cy - h * 0.5, w, h],
            offset: [sample_x - cx, sample_y - cy],
            zoom,
        })
    }
}

impl LoupeGeometry {
    // Rune uses the same rectangle for the backdrop copy and draw scissor.
    // Union the painted lens with its smaller source, including filtering.
    fn capture_rect(self) -> [f32; 4] {
        let [_, _, w, h] = self.rect;
        let [dx, dy] = self.offset;
        let u = 0.5 * w / self.zoom + 1.;
        let v = 0.5 * h / self.zoom + 1.;
        let x = 0.5 * w + dx;
        let y = 0.5 * h + dy;
        let left = (x - u).min(0.);
        let top = (y - v).min(0.);
        [left, top, (x + u).max(w) - left, (y + v).max(h) - top]
    }
}

impl Glass {
    /// Place in a root that shares the viewport's coordinate space. Paint after
    /// the content to be magnified. Keep secure fields out of the sample area.
    pub fn magnifier(self, key: &str, viewport: Bounds, state: &Magnifier, zoom: f32) -> El {
        let Some(geom) = state.geometry(viewport, zoom, self.reduced_motion) else {
            return el().absolute(0., 0.);
        };
        let [x, y, w, h] = geom.rect;
        let [dx, dy] = geom.offset;
        let radius = h * 0.5;
        let lens = el()
            .absolute(0., 0.)
            .size(w, h)
            .radius(radius)
            .effect(LENS | 0x100)
            .effect_data([dx, dy, geom.zoom, 2.])
            .effect_backdrop(true)
            .effect_applies_opacity(true)
            .effect_backdrop_rect(geom.capture_rect())
            .effect_fallback_border(1., self.ink().alpha(0.35))
            .a11y_hidden();
        el().key(key)
            .absolute(x, y)
            .size(w, h)
            .radius(radius)
            .shadow(4., 13., Color::BLACK.alpha(0.20))
            .instant_changes()
            .inert()
            .a11y_hidden()
            .child(lens)
    }

    /// Long press and scrub over any noninteractive content. A tap or
    /// accessibility activation pins the lens to the center until dismissed.
    pub fn magnifying_area<S: 'static>(
        self,
        key: &str,
        title: &str,
        size: [f32; 2],
        zoom: f32,
        content: El,
        state: &Magnifier,
        access: impl Fn(&mut S) -> &mut Magnifier + Copy + 'static,
    ) -> El {
        let [w, h] = size.map(|v| v.max(1.));
        let bounds = Bounds {
            x: 0.,
            y: 0.,
            width: w,
            height: h.max(state.content_height),
        };
        el().key(key)
            .w(w)
            .min_h(h)
            .role("button")
            .focusable(true)
            .label(title)
            .on_press(move |s: &mut S, tx: &mut Tx| {
                let lens = access(s);
                tx.haptic(crate::feedback::ACTIVATE);
                if lens.visible() {
                    lens.dismiss()
                } else if let Some(p) = tx.press_point() {
                    lens.track_touch([p.x, p.y], p.h);
                } else {
                    lens.track_touch([w * 0.5, h * 0.66], h)
                }
            })
            .long_press_delay(Duration::from_millis(260))
            .on_long_press_drag(move |s: &mut S, d, tx: &mut Tx| {
                let lens = access(s);
                match d.phase {
                    Phase::Down | Phase::Move => {
                        if d.phase == Phase::Down {
                            tx.haptic(Haptic::Selection);
                        }
                        lens.track_touch([d.x.clamp(0., d.w), d.y.clamp(0., d.h)], d.h);
                    }
                    Phase::Up => lens.dismiss(),
                }
                tx.wake_after(Duration::ZERO);
            })
            .child(content)
            .child(self.magnifier(&format!("{key}-lens"), bounds, state, zoom))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn top_edge_swaps_sides_with_hysteresis() {
        let mut lens = Magnifier::default();
        let bounds = Bounds {
            x: 0.,
            y: 0.,
            width: 320.,
            height: 245.,
        };
        lens.track_touch([160., 28.], bounds.height);
        assert!(lens.below);
        assert!(lens.geometry(bounds, 2., true).unwrap().rect[1] > 48.);
        lens.track_touch([160., 91.], bounds.height);
        assert!(lens.below);
        lens.track_touch([160., 104.], bounds.height);
        assert!(!lens.below);
        let [_, top, _, h] = lens.geometry(bounds, 2., true).unwrap().rect;
        assert!(top + h < 81.);
        lens.track_touch([160., 87.], bounds.height);
        assert!(!lens.below);
    }

    #[test]
    fn capture_covers_output_and_filtered_input_with_no_extra_band() {
        for [dx, dy] in [[0., 59.], [0., -59.], [-210., 40.], [137., 1.]] {
            let g = LoupeGeometry {
                rect: [0., 0., 150., 66.],
                offset: [dx, dy],
                zoom: 2.,
            };
            let [x, y, w, h] = g.capture_rect();
            assert!(x <= 0. && y <= 0. && x + w >= 150. && y + h >= 66.);
            assert!(x <= 75. + dx - 38.5 && x + w >= 75. + dx + 38.5);
            assert!(y <= 33. + dy - 17.5 && y + h >= 33. + dy + 17.5);
            assert!(w * h < (154. + dx.abs()) * (70. + dy.abs()));
        }
    }

    #[test]
    fn edges_keep_source_and_destination_in_view() {
        for (w, h) in [(320., 600.), (84., 41.), (160., 120.)] {
            let b = Bounds {
                x: 7.,
                y: 15.,
                width: w,
                height: h,
            };
            for x in [-100., 0., 55., 151., 342.] {
                for y in [0., 18., 25., 155., 900.] {
                    let s = Magnifier::at([x, y]);
                    let g = s.geometry(b, 2., false).unwrap();
                    let [a, top, width, height] = g.rect;
                    assert!(
                        a >= b.x && top >= b.y && a + width <= b.x + w && top + height <= b.y + h
                    );
                    let cx = a + width * 0.5 + g.offset[0];
                    let cy = top + height * 0.5 + g.offset[1];
                    assert!(
                        cx >= b.x + width * 0.25 - 0.001 && cx <= b.x + w - width * 0.25 + 0.001
                    );
                    assert!(
                        cy >= b.y + height * 0.25 - 0.001 && cy <= b.y + h - height * 0.25 + 0.001
                    );
                }
            }
        }
    }
    #[test]
    fn sample_moves_before_the_body_and_stops_at_rest() {
        let mut s = Magnifier::at([115., 200.]);
        let b = Bounds {
            x: 0.,
            y: 0.,
            width: 400.,
            height: 500.,
        };
        s.show([215., 180.]);
        let g = s.geometry(b, 2., false).unwrap();
        assert_eq!(g.offset[0], 100.);
        for _ in 0..100 {
            s.tick(1. / 60., false);
        }
        assert!(!s.tick(1. / 60., false));
        assert!(s.geometry(b, 2., false).unwrap().offset[0].abs() < 0.1);
        s.dismiss();
        assert!(s.tick(0., true));
        assert!(!s.mounted());
        assert!(s.geometry(b, 2., false).is_none());
    }
}
