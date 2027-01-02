//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! The overlay uses physical desktop pixels. Windows reports the right and
//! bottom edges of rcWork as exclusive. Scale only after applying the inset.

use crate::config::Edge;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Area {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

impl Area {
    /// Reject stale or empty rectangles during a display change. The caller
    /// keeps the last accepted area until Windows reports the new monitor.
    pub fn work(self, (l, t, r, b): (i32, i32, i32, i32)) -> Option<Self> {
        if l < self.x
            || t < self.y
            || r > self.x.checked_add(self.w)?
            || b > self.y.checked_add(self.h)?
        {
            return None;
        }
        let (w, h) = (r.checked_sub(l)?, b.checked_sub(t)?);
        (w > 0 && h > 0).then_some(Self { x: l, y: t, w, h })
    }

    pub fn local(self, x: i32, y: i32) -> Option<(i32, i32)> {
        let (x, y) = (x.checked_sub(self.x)?, y.checked_sub(self.y)?);
        (x >= 0 && y >= 0 && x < self.w && y < self.h).then_some((x, y))
    }

    pub fn depth(self, x: i32, y: i32, edge: Edge) -> Option<i32> {
        let (x, y) = self.local(x, y)?;
        Some(match edge {
            Edge::Bottom => self.h - 1 - y,
            Edge::Top => y,
            Edge::Right => self.w - 1 - x,
            Edge::Left => x,
        })
    }

    /// Hit region relative to the overlay's HWND, including high DPI and
    /// work areas that start on another side of the desktop origin.
    pub fn strip(self, scale: f32, edge: Edge) -> (i32, i32, i32, i32, i32) {
        let deep = ((2.0 * scale).round() as i32).max(2);
        let (w, h) = (self.w, self.h);
        match edge {
            Edge::Bottom => (0, (h - deep).max(0), w, h, 0),
            Edge::Top => (0, 0, w, h.min(deep), 0),
            Edge::Left => (0, 0, w.min(deep), h, 0),
            Edge::Right => ((w - deep).max(0), 0, w, h, 0),
        }
    }

    pub fn offset_from(self, display: Self) -> (f32, f32) {
        ((self.x - display.x) as f32, (self.y - display.y) as f32)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn preview_excludes_each_reserved_edge_at_five_scales() {
        let mut checked = 0;
        for (w, h) in [(984, 501), (1440, 900), (1920, 1080)] {
            let (x, y) = (-w, -h);
            let display = Area { x, y, w, h };
            for scale in [1.0f32, 1.25, 1.5, 1.75, 2.0] {
                let side = (40.0 * scale).round() as i32;
                let strip = (2.0 * scale).round() as i32;
                for work in [
                    (x + side, y, 0, 0),
                    (x, y + side, 0, 0),
                    (x, y, -side, 0),
                    (x, y, 0, -side),
                ] {
                    let area = display.work(work).unwrap();
                    let (l, t, r, b) = work;
                    let (dx, dy) = area.offset_from(display);
                    assert_eq!((dx as i32 + x, dy as i32 + y), (l, t));
                    assert_eq!((area.w, area.h), (r - l, b - t));
                    for &edge in Edge::ALL {
                        let (a, c, d, e, _) = area.strip(scale, edge);
                        let expected = match edge {
                            Edge::Top => (l, t, r, t + strip),
                            Edge::Bottom => (l, b - strip, r, b),
                            Edge::Left => (l, t, l + strip, b),
                            Edge::Right => (r - strip, t, r, b),
                        };
                        assert_eq!((a + area.x, c + area.y, d + area.x, e + area.y), expected);
                        let (xx, yy) = (
                            if edge == Edge::Right { r - 1 } else { l },
                            if edge == Edge::Bottom { b - 1 } else { t },
                        );
                        assert_eq!(area.depth(xx, yy, edge), Some(0));
                        for (px, py) in [(l - 1, yy), (r, yy), (xx, t - 1), (xx, b)] {
                            assert_eq!(area.depth(px, py, edge), None);
                        }
                        checked += 1;
                    }
                }
            }
        }
        assert_eq!(checked, 240);
    }

    #[test]
    fn equal_sizes_can_move_without_accumulating_an_inset() {
        let display = Area {
            x: 1440,
            y: -500,
            w: 1920,
            h: 1080,
        };
        let left = display.work((1520, -440, 3360, 580)).unwrap();
        let right = display.work((1440, -500, 3280, 520)).unwrap();
        assert_eq!((left.w, left.h), (right.w, right.h));
        assert_eq!(left.offset_from(display), (80., 60.));
        assert_eq!(right.offset_from(display), (0., 0.));
        assert_eq!(left.local(1600, -400), Some((80, 40)));
        assert_eq!(right.local(1600, -400), Some((160, 100)));
        assert_eq!(display.work((1440, -500, 3360, 580)), Some(display));
    }

    #[test]
    fn transient_work_area_cannot_cross_displays_or_wrap() {
        let display = Area {
            x: -984,
            y: 0,
            w: 984,
            h: 501,
        };
        for bounds in [
            (-985, 0, 0, 501),
            (-984, 0, 1, 501),
            (-984, -1, 0, 501),
            (-984, 0, 0, 502),
            (-984, 0, 0, 0),
            (0, 0, 0, 501),
            (-1, 4, -2, 8),
            (i32::MIN, 0, i32::MAX, 40),
        ] {
            assert_eq!(display.work(bounds), None);
        }
        assert_eq!(display.local(i32::MAX, 0), None);
        let sliver = display.work((-10, 500, 0, 501)).unwrap();
        assert_eq!(sliver.strip(2., Edge::Bottom), (0, 0, 10, 1, 0));
    }
}
