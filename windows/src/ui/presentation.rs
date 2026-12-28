//! Apply the same presentation transform to paint and hit geometry.
use super::*;
use tiny_skia::{FilterQuality, IntRect};

#[derive(Clone, Copy)]
struct Pose {
    sx: f32,
    sy: f32,
    x: f32,
    y: f32,
    opacity: f32,
}
impl Pose {
    fn at(anchor: (f32, f32), scale: (f32, f32), dy: f32, opacity: f32) -> Self {
        let (sx, sy) = scale;
        Self {
            sx,
            sy,
            x: anchor.0 * (1. - sx),
            y: anchor.1 * (1. - sy) + dy,
            opacity: opacity.clamp(0., 1.),
        }
    }
    fn place(self, r: Area) -> Area {
        area(
            r.x * self.sx + self.x,
            r.y * self.sy + self.y,
            r.w * self.sx,
            r.h * self.sy,
        )
    }
    fn pane(self, pane: &mut Pane) {
        pane.rect = self.place(pane.rect);
        pane.radius *= self.sx.min(self.sy);
        pane.opacity *= self.opacity;
    }
    fn paint(self, to: &mut Pixmap, from: &Pixmap, scale: f32, offset: (i32, i32)) {
        let tr = Transform::from_row(self.sx, 0., 0., self.sy, self.x * scale, self.y * scale);
        let paint = PixmapPaint {
            opacity: self.opacity,
            quality: FilterQuality::Bilinear,
            ..Default::default()
        };
        to.draw_pixmap(offset.0, offset.1, from.as_ref(), &paint, tr, None);
    }
}

fn press_state(m: &Model, s: Surface) -> Option<(Area, Action, f32)> {
    let (source, (r, a)) = m.motion.contact?;
    let amount = m.motion.pressure.sample(m.time).0.clamp(0., 1.);
    (source == s && amount > 0.002).then_some((r, a, amount))
}

pub(super) fn feedback(p: &mut Canvas, m: &Model, s: Surface) {
    if let Some((r, a, k)) = press_state(m, s)
        && !matches!(a, Launch(_) | Volume | Tint)
    {
        let inner = r.inset(1.5);
        p.gradient(
            inner,
            inner.h.min(56.) * 0.46,
            &[alpha(WHITE, (74. * k) as u8), alpha(p.fg, (28. * k) as u8)],
            0.25,
        );
        p.rim(
            inner,
            inner.h.min(56.) * 0.46,
            1.,
            alpha(WHITE, (130. * k) as u8),
        );
    }
    if s == Surface::Pop
        && m.motion.keyboard
        && let Some(action) = m.motion.focus
        && let Some(&(r, _)) = p.hits.iter().find(|(_, a)| *a == action)
    {
        let rad = (r.h / 2.).min(16.);
        p.rim(r.inset(0.75), rad, 3., WHITE);
        p.rim(r.inset(0.75), rad, 1.8, (0x006ad6, 255));
    }
    if m.reduced() {
        return;
    }
    let progress = match s {
        Surface::Bar => return,
        Surface::Dock => m.motion.dock.sample(m.time).0,
        Surface::Pop => m.motion.reveal.sample(m.time).0,
    }
    .clamp(0., 1.025);
    let closing = if s == Surface::Pop {
        m.panel.is_none()
    } else {
        m.motion.dock.target() == 0.
    };
    if closing {
        p.hits.clear();
    }
    let press = press_state(m, s);
    let center = s == Surface::Pop && m.visible_panel() == Some(Panel::Center);
    if (progress - 1.).abs() < 0.001 && !(center && press.is_some()) {
        return;
    }
    let w = p.origin.w;
    let h = p.origin.h;
    let mut next = Pixmap::new(p.pix.width(), p.pix.height()).unwrap();
    if center {
        // Divide the clear gutters halfway between adjacent lenses. Each row
        // follows the preceding one, with a shorter delay on the way back.
        let start = 192. + if m.prefs.shortcuts { 80. } else { 0. };
        let mut groups = vec![
            area(0., 0., 180., 67.),
            area(0., 67., 180., 60.),
            area(0., 127., 180., 60.),
            area(180., 0., w - 180., 127.),
            area(180., 127., 85., 60.),
            area(265., 127., w - 265., 60.),
        ];
        if m.prefs.shortcuts {
            for (x, end) in [(0., 96.), (96., 180.), (180., 264.), (264., w)] {
                groups.push(area(x, 187., end - x, 80.));
            }
        }
        let mut top = start - 5.;
        for _ in 0..if m.prefs.sound { 2 } else { 1 } {
            groups.push(area(0., top, w, 76.));
            top += 76.;
        }
        groups.push(area(0., top, w, h - top));
        let original = p.hits.clone();
        let before = p.panes.clone();
        for g in groups {
            let center = (g.x + g.w * 0.5, g.y + g.h * 0.5);
            let distance = if m.desktop() {
                center.1 / h
            } else {
                1. - center.1 / h
            };
            let delay = distance * if closing { 0.11 } else { 0.24 };
            let q = ((progress - delay) / (1. - delay)).clamp(0., 1.035);
            let down = press
                .filter(|(r, _, _)| g.contains(r.x + r.w * 0.5, r.y + r.h * 0.5))
                .map_or(0., |(_, _, k)| k);
            let scale = 1. - (1. - q) * 0.23 - down * 0.038;
            let pose = Pose::at(
                center,
                (scale, scale),
                (if m.desktop() { -1. } else { 1. }) * (1. - q) * (12. + distance * 51.)
                    + down * 1.4,
                q * 1.5,
            );
            let left = (g.x * p.scale).round() as i32;
            let top = (g.y * p.scale).round() as i32;
            let right = ((g.x + g.w) * p.scale).round() as i32;
            let bottom = ((g.y + g.h) * p.scale).round() as i32;
            if let Some(crop) =
                IntRect::from_ltrb(left, top, right, bottom).and_then(|rect| p.pix.clone_rect(rect))
            {
                pose.paint(&mut next, &crop, p.scale, (left, top));
            }
            for (pane, old) in p.panes.iter_mut().zip(&before) {
                let r = old.rect;
                if g.contains(r.x + r.w * 0.5, r.y + r.h * 0.5) {
                    pose.pane(pane);
                }
            }
            for ((r, _), (old, _)) in p.hits.iter_mut().zip(&original) {
                if g.contains(old.x + old.w * 0.5, old.y + old.h * 0.5) {
                    *r = pose.place(*old);
                }
            }
        }
    } else {
        let search = m.visible_panel() == Some(Panel::Search);
        let (anchor, extent, dy) = if s == Surface::Dock {
            ((w * 0.5, h), 0.19, 52.)
        } else if search {
            ((w * 0.5, h * 0.35), 0.09, -16.)
        } else if !m.desktop() {
            ((w - 86., h), 0.17, 14.)
        } else {
            (
                (if p.origin.x < 200. { 54. } else { w - 64. }, 0.),
                0.17,
                -10.,
            )
        };
        let inv = 1. - progress;
        let pose = Pose::at(
            anchor,
            (1. - inv * extent, 1. - inv * (extent + 0.045)),
            dy * inv,
            progress * 1.55,
        );
        pose.paint(&mut next, &p.pix, p.scale, (0, 0));
        for pane in &mut p.panes {
            pose.pane(pane);
        }
        for (r, _) in &mut p.hits {
            *r = pose.place(*r);
        }
    }
    p.pix = next;
}
