//! Window picker layout shared between native keyboard, paint and tests.
//! The page keeps its geometry when its last row isn't full. Movement
//! stays in the nearest column and follows the omitted windows as well.
pub const PAD: f32 = 16.;
pub const HEAD: f32 = 32.;
pub const FOOT: f32 = 28.;
const MIN_TILE: f32 = 156.;
const MAX_COLUMNS: usize = 9;

#[derive(Clone, Copy, Debug)]
pub struct Pages {
    pub n: usize,
    pub first: usize,
    pub count: usize,
    pub capacity: usize,
    pub cols: usize,
    pub tile: (f32, f32),
    pub panel: (f32, f32),
}

impl Pages {
    pub fn new(n: usize, selected: usize, filtered: bool, w: f32, h: f32) -> Self {
        let filter = if filtered { 40. } else { 0. };
        let width = (w * 0.86 - 2. * PAD).max(96.);
        let height = (h * 0.74 - 2. * PAD)
            .min(h - 2. * PAD - filter - 12.)
            .max(90.);
        let columns = (width / MIN_TILE).floor().clamp(1., MAX_COLUMNS as f32) as usize;
        let rows = |avail: f32| ((avail / (MIN_TILE / 1.6 + HEAD)).floor().max(1.)) as usize;
        let paged = n > (columns * rows(height)).min(36);
        let room = if paged { height - FOOT } else { height };
        let cap = (columns * rows(room)).min(36).max(1);
        let slots = n.min(cap).max(1);
        let tile = |cols: usize| {
            let row = room / slots.div_ceil(cols) as f32;
            (width / cols as f32).min(330.).min((row - HEAD) * 1.6)
        };
        let limit = slots.min(MAX_COLUMNS);
        let wide = (1..=limit).map(tile).fold(0., f32::max);
        let high = wide / 1.6 + HEAD;
        let shape = |cols: usize| {
            let rows = slots.div_ceil(cols);
            let aspect = cols as f32 * wide / (rows as f32 * high);
            (aspect / 2.2).ln().abs() + 0.30 * (cols * rows - slots) as f32
        };
        let cols = (1..=limit)
            .filter(|&c| tile(c) > wide - 0.5)
            .min_by(|&a, &b| shape(a).total_cmp(&shape(b)))
            .unwrap_or(1);
        let first = (selected.min(n.saturating_sub(1)) / cap) * cap;
        let count = (n - first).min(cap);
        let footer = if n > cap { FOOT } else { 0. };
        let panel = if n == 0 {
            (380f32.min(w - 20.), 130. + filter)
        } else {
            (
                (cols as f32 * wide + 2. * PAD).max(260.).min(w - 8.),
                slots.div_ceil(cols) as f32 * high + 2. * PAD + filter + footer,
            )
        };
        Self {
            n,
            first,
            count,
            capacity: cap,
            cols,
            tile: (wide, high),
            panel,
        }
    }
    pub fn cell(&self, local: usize) -> (f32, f32) {
        let row = local / self.cols;
        let free = self.cols - (self.count - row * self.cols).min(self.cols);
        ((local % self.cols) as f32 + free as f32 * 0.5, row as f32)
    }
    pub fn page(&self, selected: usize, next: bool) -> usize {
        if self.n == 0 {
            return 0;
        }
        if next {
            selected.saturating_add(self.capacity).min(self.n - 1)
        } else {
            selected.saturating_sub(self.capacity)
        }
    }
    pub fn row(&self, selected: usize, down: bool) -> usize {
        if selected >= self.n || self.count == 0 {
            return selected;
        }
        if selected < self.first || selected >= self.first + self.count {
            return selected;
        }
        let index = selected - self.first;
        let (col, row) = self.cell(index);
        let r = row as usize;
        let (start, slots) = if !down && r == 0 {
            if self.first == 0 {
                return selected;
            }
            let n = 1 + (self.capacity - 1) % self.cols;
            (self.first - n, n)
        } else if down && (r + 1) * self.cols >= self.count {
            let start = self.first + self.count;
            if start == self.n {
                return selected;
            }
            (start, (self.n - start).min(self.cols))
        } else {
            let start = if down {
                (r + 1) * self.cols
            } else {
                (r - 1) * self.cols
            };
            (self.first + start, (self.count - start).min(self.cols))
        };
        let free = (self.cols - slots) as f32 * 0.5;
        start + ((col - free).round().max(0.) as usize).min(slots - 1)
    }
    pub fn number(&self, key: usize) -> Option<usize> {
        (key < 9 && key < self.count).then_some(self.first + key)
    }
}

/// The list exists before the delayed panel. After it appears, numbers
/// are local to the visible page, including a short final page.
pub fn shortcut(key: usize, total: usize, visible: Option<Pages>) -> Option<usize> {
    match visible {
        None => (key < 9 && key < total).then_some(key),
        Some(page) => page.number(key),
    }
}

#[test]
fn number_before_show_and_on_a_short_final_page() {
    assert_eq!(shortcut(0, 2, None), Some(0));
    assert_eq!(shortcut(1, 2, None), Some(1));
    assert_eq!(shortcut(2, 2, None), None);
    assert_eq!(shortcut(0, 0, None), None);
    assert_eq!(shortcut(9, 40, None), None);
    let first = Pages::new(100, 0, false, 984., 501.);
    let n = first.capacity + 1;
    let last = Pages::new(n, n - 1, false, 984., 501.);
    assert_eq!(last.count, 1);
    assert_eq!(shortcut(0, n, None), Some(0));
    assert_eq!(shortcut(0, n, Some(last)), Some(n - 1));
    assert_eq!(shortcut(1, n, Some(last)), None);
}

#[test]
fn every_window_fits_and_is_reachable() {
    for (w, h) in [
        (320., 320.),
        (480., 300.),
        (640., 400.),
        (813., 458.),
        (1024., 575.),
        (1280., 720.),
        (1366., 768.),
        (1920., 1080.),
        (1080., 1920.),
        (2560., 1440.),
        (3840., 2160.),
        (5120., 1440.),
    ] {
        for filter in [true, false] {
            for n in (0..110usize).chain([150, 256, 512]) {
                for selected in 0..n.max(1) {
                    let p = Pages::new(n, selected, filter, w, h);
                    assert!(p.panel.0 <= w && p.panel.1 <= h, "{p:?} on {w}x{h}");
                    if n == 0 {
                        assert_eq!(p.count, 0);
                        continue;
                    }
                    assert!(
                        p.tile.0 >= MIN_TILE && p.tile.1 - 45. > 65.,
                        "{p:?} on {w}x{h}"
                    );
                    assert!(selected >= p.first && selected < p.first + p.count);
                    let (x, y) = p.cell(selected - p.first);
                    assert!(x >= 0. && y >= 0.);
                    assert!((x + 1.) * p.tile.0 + 2. * PAD <= p.panel.0 + 0.01);
                    assert!((y + 1.) * p.tile.1 + 2. * PAD <= p.panel.1 + 0.01);
                    if p.first > 0 && selected == p.first {
                        assert!(p.row(selected, false) < p.first);
                    }
                    if p.first + p.count < n && selected == p.first + p.count - 1 {
                        assert!(p.row(selected, true) > selected);
                    }
                    for next in [true, false] {
                        for v in [p.page(selected, next), p.row(selected, next)] {
                            assert!(v < n);
                            assert!(if next { v >= selected } else { v <= selected });
                        }
                    }
                    for key in 0..10 {
                        assert_eq!(
                            p.number(key),
                            if key < 9 && key < p.count {
                                Some(p.first + key)
                            } else {
                                None
                            }
                        );
                    }
                }
            }
        }
    }
}
#[test]
fn familiar_small_layouts() {
    let cols = |n| Pages::new(n, 0, false, 1920., 1080.).cols;
    assert_eq!(
        [
            cols(1),
            cols(2),
            cols(3),
            cols(4),
            cols(5),
            cols(6),
            cols(7),
            cols(8),
            cols(9)
        ],
        [1, 2, 3, 2, 3, 3, 4, 4, 3]
    );
}
