//! A single geometry contract for measuring, painting and hit testing Home.
//! Dimensions are in DIPs. User text never shrinks to fit a shorter screen.
pub const PAD: f32 = 18.;
pub const HEAD: f32 = 62.;
pub const MEDIA: f32 = 126.;
pub const TIMER: f32 = 62.;
pub const TABS: f32 = 46.;
const LIST: f32 = 186.;
const LIST_MIN: f32 = 110.;
const WIDTH: f32 = 456.;
const SPLIT_WIDTH: f32 = 840.;
pub const GUTTER: f32 = 24.;
pub const LEFT: f32 = WIDTH - 2. * PAD;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Flow {
    Stack,
    Columns,
    Scroll,
}

#[derive(Clone, Copy, Debug)]
pub struct Home {
    pub size: (f32, f32),
    pub flow: Flow,
    pub list: f32,
    pub calendar: f32,
    pub week: f32,
    pub event: f32,
    pub total: f32,
}

#[derive(Clone, Copy)]
pub struct Storage {
    pub media: bool,
    pub timer: bool,
    pub list: Option<f32>,
    pub weeks: usize,
    pub events: usize,
}

impl Storage {
    pub fn layout(self, width: f32, height: f32) -> Home {
        let w = width.clamp(1., WIDTH);
        let h = (height.floor() - PAD * 2.).max(1.);
        let media = if self.media { MEDIA } else { 0. };
        let timer = if self.timer { TIMER } else { 0. };
        let tabs = if self.list.is_some() { TABS } else { 0. };
        let n = self.events.clamp(1, 4) as f32;
        let weeks = self.weeks as f32;
        let calendar = if self.weeks > 0 {
            112. + 40. * (n + weeks)
        } else {
            0.
        };
        let fixed = HEAD
            + media
            + timer
            + tabs
            + calendar
            + if self.weeks > 0 && tabs > 0. { 10. } else { 0. };
        let short = if tabs > 0. { LIST_MIN } else { 0. };
        if fixed + short <= h {
            let list = if tabs > 0. { LIST.min(h - fixed) } else { 0. };
            return Home {
                size: (w, fixed + list + 2. * PAD),
                flow: Flow::Stack,
                list,
                calendar,
                week: 40.,
                event: 40.,
                total: 0.,
            };
        }
        // A second column is more useful than scaling down glyphs or
        // letting the event editor fall below a laptop's work area.
        let left = HEAD + media + tabs;
        if self.weeks > 0 && width >= 790. && left + short <= h {
            let event = if timer + calendar > h { 34. } else { 40. };
            let week = ((h - timer - 112. - event * n) / weeks)
                .floor()
                .clamp(30., 40.);
            let calendar = 112. + week * weeks + event * n;
            let right = timer + calendar;
            if right <= h {
                let desired = left + if self.list.is_some() { LIST } else { 0. };
                let inner = desired.max(right).min(h);
                return Home {
                    size: (width.min(SPLIT_WIDTH).floor(), inner + 2. * PAD),
                    flow: Flow::Columns,
                    list: if tabs > 0. { inner - left } else { 0. },
                    week,
                    event,
                    calendar,
                    total: 0.,
                };
            }
        }
        // Very small work areas get one keyboard-scrollable body. Put
        // the calendar above the unbounded list to keep it discoverable.
        let list = self.list.unwrap_or(0.);
        Home {
            size: (w, h + 2. * PAD),
            flow: Flow::Scroll,
            list,
            calendar,
            week: 40.,
            event: 40.,
            total: fixed - HEAD + list,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn liquid_home_never_puts_the_editor_beyond_the_viewport() {
        let mut seen = [false; 3];
        for display in [
            (1366., 768.),
            (1280., 720.),
            (1920., 1080.),
            (960., 1080.),
            (2560., 1440.),
            (3840., 2160.),
        ] {
            for dpi in [1., 1.25, 1.5, 1.75, 2., 2.25] {
                for inset in [24., 80., 118.] {
                    let (w, h) = (display.0 / dpi - 24., display.1 / dpi - inset);
                    for mask in 0..8 {
                        for weeks in [0, 1, 4, 5, 6] {
                            for events in [0, 2, 4, 7] {
                                let req = Storage {
                                    media: mask & 1 != 0,
                                    timer: mask & 2 != 0,
                                    list: (mask & 4 != 0).then_some(620.),
                                    weeks,
                                    events,
                                };
                                let plan = req.layout(w, h);
                                let left = HEAD
                                    + if req.media { MEDIA } else { 0. }
                                    + if req.list.is_some() {
                                        TABS + plan.list
                                    } else {
                                        0.
                                    };
                                let right = plan.calendar + if req.timer { TIMER } else { 0. };
                                let room = plan.size.1 - 2. * PAD;
                                assert!(plan.size.0 <= w && plan.size.1 <= h && room >= HEAD);
                                assert!(plan.week >= 30. && plan.event >= 34.);
                                seen[plan.flow as usize] = true;
                                if weeks > 0 {
                                    assert_eq!(
                                        plan.calendar,
                                        112. + weeks as f32 * plan.week
                                            + events.clamp(1, 4) as f32 * plan.event
                                    );
                                }
                                match plan.flow {
                                    Flow::Stack => assert!(left + right <= room),
                                    Flow::Columns => {
                                        assert!(left.max(right) <= room);
                                        assert!(plan.size.0 - 2. * PAD - LEFT - GUTTER >= 310.);
                                    }
                                    Flow::Scroll => assert!(left + right <= plan.total + HEAD),
                                }
                            }
                        }
                    }
                }
            }
        }
        assert_eq!(seen, [true; 3]);
    }
}
