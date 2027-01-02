//! Physical pixel geometry for the native picker after a monitor change.
//! Preserve Windows' suggested position inside the destination work area.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Bounds {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

impl Bounds {
    pub fn fit(self, work: Self) -> Option<Self> {
        fn axis(start: i32, end: i32, low: i32, high: i32) -> Option<(i32, i32)> {
            let size = end.checked_sub(start)?.min(high.checked_sub(low)?);
            if size <= 0 {
                return None;
            }
            let pos = start.clamp(low, high - size);
            Some((pos, pos + size))
        }
        let (left, right) = axis(self.left, self.right, work.left, work.right)?;
        let (top, bottom) = axis(self.top, self.bottom, work.top, work.bottom)?;
        Some(Self {
            left,
            top,
            right,
            bottom,
        })
    }
}

#[derive(Default, Clone, Copy, Debug, Eq, PartialEq)]
pub struct Axis {
    pub page: i32,
    pub extent: i32,
    pub offset: i32,
}

impl Axis {
    fn new(page: i32, minimum: i32, offset: i32) -> Self {
        let page = page.max(1);
        let extent = page.max(minimum);
        Self {
            page,
            extent,
            offset: offset.clamp(0, extent - page),
        }
    }

    pub fn scroll(&mut self, delta: i32) -> bool {
        let next = self
            .offset
            .saturating_add(delta)
            .clamp(0, self.extent - self.page);
        let changed = self.offset != next;
        self.offset = next;
        changed
    }

    /// Child coordinates are relative to the currently visible client.
    pub fn reveal(&mut self, from: i32, to: i32, padding: i32) -> bool {
        let pad = padding.min(((self.page - (to - from)) / 2).max(0));
        let delta = if from < pad || to - from > self.page {
            from - pad
        } else {
            (to + pad - self.page).max(0)
        };
        self.scroll(delta)
    }
}

/// Precision touchpads can deliver less than one pixel per message.
/// Retain the fractional part separately for each scroll axis.
#[derive(Default, Clone, Copy, Debug)]
pub struct Wheel {
    remainder: i64,
}

impl Wheel {
    pub fn pixels(&mut self, ticks: i32, unit: i32) -> i32 {
        const DETENT: i64 = 120;
        let total = self.remainder + i64::from(ticks) * i64::from(unit);
        self.remainder = total % DETENT;
        (total / DETENT).clamp(i64::from(i32::MIN), i64::from(i32::MAX)) as i32
    }
}

#[derive(Default, Clone, Copy, Debug, Eq, PartialEq)]
pub struct Viewport {
    pub x: Axis,
    pub y: Axis,
}

impl Viewport {
    /// Resolve both scrollbars from the unobstructed client. One scrollbar
    /// can induce the other, including during a DPI change. Never carry
    /// either bar into a larger work area that no longer needs it.
    pub fn resize(self, size: (i32, i32), min: (i32, i32), bars: (i32, i32)) -> Self {
        let vertical = size.1 < min.1 || (size.0 < min.0 && size.1 - bars.1 < min.1);
        let width = size.0 - if vertical { bars.0 } else { 0 };
        let height = size.1 - if width < min.0 { bars.1 } else { 0 };
        Self {
            x: Axis::new(width, min.0, self.x.offset),
            y: Axis::new(height, min.1, self.y.offset),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn area(left: i32, top: i32, w: i32, h: i32) -> Bounds {
        Bounds {
            left,
            top,
            right: left + w,
            bottom: top + h,
        }
    }

    #[test]
    fn keeps_suggested_position_and_clamps_each_crossed_edge() {
        let work = area(-1728, -892, 1728, 852);
        for (x, y, fx, fy) in [
            (-1520, -800, -1520, -800),
            (-2000, -1000, -1728, -892),
            (-400, -300, -780, -664),
            (44, -670, -780, -670),
        ] {
            assert_eq!(area(x, y, 780, 624).fit(work), Some(area(fx, fy, 780, 624)));
        }
        assert_eq!(area(42, 0, 2200, 1800).fit(work), Some(work));
        assert_eq!(work.fit(area(0, 0, 500, 0)), None);
        assert_eq!(area(0, 0, 0, 1).fit(work), None);
        assert_eq!(
            work.fit(Bounds {
                left: i32::MIN,
                right: i32::MAX,
                ..work
            }),
            None
        );
    }

    #[test]
    fn compact_and_normal_displays_keep_all_edges_across_scale_changes() {
        for (x, y, w, h) in [
            (-984, 40, 984, 501),
            (0, 0, 1440, 900),
            (1440, -1080, 1920, 1032),
        ] {
            let work = area(x, y, w, h);
            for percent in [100, 125, 150, 175, 200, 150, 100] {
                let scaled = |p| (p * percent + 50) / 100;
                for (dx, dy) in [(-150, 212), (32, -12), (w - 20, h - 32), (0, 0)] {
                    let fitted = area(x + dx, y + dy, scaled(615), scaled(684))
                        .fit(work)
                        .unwrap();
                    assert!(
                        fitted.left >= x
                            && fitted.top >= y
                            && fitted.right <= x + w
                            && fitted.bottom <= y + h
                    );
                    assert_eq!(fitted.right - fitted.left, scaled(615).min(w));
                    assert_eq!(fitted.bottom - fitted.top, scaled(684).min(h));
                    assert_eq!(fitted.fit(work), Some(fitted));
                }
            }
        }
    }

    #[test]
    fn both_scrollbars_are_reversible_and_keep_keyboard_focus_visible() {
        let mut view = Viewport::default();
        for size in [(580, 481), (551, 500), (395, 269), (432, 289)] {
            view = view.resize(size, (571, 495), (17, 17));
            for (axis, start, end) in [(&mut view.x, 443, 571), (&mut view.y, 453, 489)] {
                assert!(axis.reveal(start, end, 6));
                assert!(start - axis.offset >= 0 && end - axis.offset <= axis.page);
                assert!(!axis.reveal(start - axis.offset, end - axis.offset, 6));
                assert!(axis.reveal(-axis.offset, 36 - axis.offset, 6));
                assert_eq!(axis.offset, 0);
            }
        }
        assert!(view.y.scroll(i32::MAX));
        assert!(!view.y.scroll(100));
        let restored = view.resize((600, 645), (571, 495), (17, 17));
        assert_eq!(restored.x, Axis::new(600, 600, 0));
        assert_eq!(restored.y, Axis::new(645, 645, 0));
    }

    #[test]
    fn reversed_precision_input_returns_to_the_start() {
        let mut wheel = Wheel::default();
        let forward = (0..120).map(|_| wheel.pixels(1, 57)).sum::<i32>();
        let reverse = (0..8).map(|_| wheel.pixels(-15, 57)).sum::<i32>();
        assert_eq!((forward, reverse), (57, -57));
        assert_eq!(wheel.pixels(120, 0), 0);
    }

    #[test]
    fn vertical_scroll_alone_fits_the_regular_width() {
        let view = Viewport::default().resize((599, 462), (571, 495), (17, 17));
        assert_eq!(view.x.page, 582);
        assert_eq!(view.y.page, 462);
        assert_eq!(view.x.page, view.x.extent);
        assert_eq!(view.y.extent, 495);
    }
}
