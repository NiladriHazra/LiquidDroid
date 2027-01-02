//! An explicit request can change only one eligible frame. Never restore into a
//! replacement HWND, or undo a later change made by the owning application.
use std::sync::atomic::{AtomicU32, Ordering};
use std::time::Instant;

// A suspended or busy window may miss timer messages. Use a monotonic
// deadline so the first message after a delay still restores the backdrop.
pub fn seconds_left(deadline: Instant, now: Instant) -> u64 {
    let left = deadline.saturating_duration_since(now);
    left.as_secs() + u64::from(left.subsec_nanos() != 0)
}

// A previous helper can receive EOF after the next session has started.
// Give each Apply its own marker, including in the same UI process.
pub fn next_owner() -> usize {
    static NEXT: AtomicU32 = AtomicU32::new(1);
    let serial = NEXT.fetch_add(1, Ordering::Relaxed);
    ((u64::from(std::process::id()) << 32) | u64::from(serial)) as usize
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Target {
    pub hwnd: usize,
    pub pid: u32,
    pub thread: u32,
}
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Change {
    pub target: Target,
    pub original: i32,
    pub applied: i32,
    pub owner: usize,
}
#[derive(Debug, PartialEq)]
pub enum Restore {
    Write(i32),
    Leave,
    Gone,
}
impl Change {
    pub fn valid(self) -> bool {
        self.target.hwnd != 0
            && self.target.pid != 0
            && self.target.thread != 0
            && self.owner != 0
            && (0..=4).contains(&self.original)
            && (2..=4).contains(&self.applied)
            && self.original != self.applied
    }
    pub fn restore(self, target: Option<Target>, owner: usize, current: i32) -> Restore {
        if !self.valid() || target != Some(self.target) || owner != self.owner {
            Restore::Gone
        } else if current == self.applied {
            Restore::Write(self.original)
        } else {
            Restore::Leave
        }
    }
    pub fn encode(self) -> String {
        let t = self.target;
        format!(
            "{} {} {} {} {} {}",
            t.hwnd, t.pid, t.thread, self.original, self.applied, self.owner
        )
    }
    pub fn parse(s: &str) -> Option<Self> {
        let mut words = s.split_whitespace();
        let change = Self {
            target: Target {
                hwnd: words.next()?.parse().ok()?,
                pid: words.next()?.parse().ok()?,
                thread: words.next()?.parse().ok()?,
            },
            original: words.next()?.parse().ok()?,
            applied: words.next()?.parse().ok()?,
            owner: words.next()?.parse().ok()?,
        };
        (change.valid() && words.next().is_none()).then_some(change)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn trial_does_not_expire_early_or_extend_when_timer_messages_are_delayed() {
        use std::time::Duration;
        let now = Instant::now();
        let deadline = now + Duration::from_secs(15);
        assert_eq!(seconds_left(deadline, now), 15);
        assert_eq!(
            seconds_left(deadline, deadline - Duration::from_millis(1)),
            1
        );
        assert_eq!(seconds_left(deadline, deadline), 0);
        assert_eq!(
            seconds_left(deadline, deadline + Duration::from_secs(12)),
            0
        );
    }
    const T: Target = Target {
        hwnd: 123,
        pid: 42,
        thread: 110,
    };
    const C: Change = Change {
        target: T,
        original: 0,
        applied: 3,
        owner: 11,
    };

    #[test]
    fn a_delayed_helper_cannot_revert_a_second_application() {
        let previous = Change {
            owner: next_owner(),
            ..C
        };
        let active = Change {
            owner: next_owner(),
            ..C
        };
        let late = Change::parse(&previous.encode()).unwrap();
        assert_eq!(
            late.restore(Some(T), active.owner, active.applied),
            Restore::Gone
        );
        assert_eq!(
            active.restore(Some(T), active.owner, active.applied),
            Restore::Write(0)
        );
    }
    #[test]
    fn restore_requires_the_same_window_token_process_and_value() {
        assert_eq!(C.restore(Some(T), 11, 3), Restore::Write(0));
        assert_eq!(C.restore(Some(T), 11, 2), Restore::Leave);
        assert_eq!(C.restore(Some(T), 12, 3), Restore::Gone);
        assert_eq!(C.restore(None, 11, 3), Restore::Gone);
        for other in [
            Target { pid: 99, ..T },
            Target { thread: 120, ..T },
            Target { hwnd: 126, ..T },
        ] {
            assert_eq!(C.restore(Some(other), 11, 3), Restore::Gone);
        }
    }
    #[test]
    fn a_late_restore_cannot_overwrite_an_apps_choice_or_a_new_marker() {
        // The guard may see the same HWND and material again after the picker
        // already restored a non-default backdrop, or a second trial started.
        for original in 0..=4 {
            for applied in (2..=4).filter(|v| *v != original) {
                let request = Change {
                    original,
                    applied,
                    ..C
                };
                let pending = Change::parse(&request.encode()).unwrap();
                for observed in 0..=4 {
                    let expected = if observed == applied {
                        Restore::Write(original)
                    } else {
                        Restore::Leave
                    };
                    assert_eq!(pending.restore(Some(T), C.owner, observed), expected);
                    for marker in [0, C.owner + 1] {
                        assert_eq!(pending.restore(Some(T), marker, observed), Restore::Gone);
                    }
                }
            }
        }
    }

    #[test]
    fn only_supported_materials_cross_the_recovery_pipe() {
        for original in 0..=4 {
            for applied in 2..=4 {
                let change = Change {
                    original,
                    applied,
                    ..C
                };
                assert_eq!(
                    Change::parse(&change.encode()),
                    (original != applied).then_some(change)
                );
            }
        }
        for bad in [
            "",
            "3 7 22 3 7 23",
            "0 7 22 0 2 123",
            "34 7 22 0 2 0",
            "23 7 22 0 2 3 x",
        ] {
            assert!(Change::parse(bad).is_none());
        }
    }
}
