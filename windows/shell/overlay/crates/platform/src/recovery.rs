//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! Recovery decisions independent of Explorer, wall time and the real receipt.
use std::io::{self, ErrorKind};

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Receipt {
    Absent,
    Owned(u32),
    Unknown,
}

pub fn decode(result: io::Result<Vec<u8>>) -> Receipt {
    match result {
        Ok(bytes) => match <[u8; 4]>::try_from(bytes).map(u32::from_le_bytes) {
            Ok(owner) if owner != 0 => Receipt::Owned(owner),
            _ => Receipt::Unknown,
        },
        Err(e) if e.kind() == ErrorKind::NotFound => Receipt::Absent,
        Err(_) => Receipt::Unknown,
    }
}

// A successful queue fence does not imply success in Explorer. Conversely,
// a timeout cannot establish that a queued hide/show has stopped. An active
// shell must not announce preview after a handoff to another owner either.
pub fn confirmed(
    session: u32,
    mut read: impl FnMut() -> Receipt,
    restore_and_wait: impl FnOnce(u32) -> bool,
) -> bool {
    match read() {
        Receipt::Absent => true,
        Receipt::Owned(id) if id == session => restore_and_wait(id) && read() == Receipt::Absent,
        _ => false,
    }
}

// The parent is responsible only for the child it started. Stop immediately
// on handoff. Retry unreadable records, without attempting a speculative write.
pub fn recover_child(
    child: u32,
    mut read: impl FnMut() -> Receipt,
    mut restore: impl FnMut(u32),
    mut pause: impl FnMut(),
) -> io::Result<()> {
    const ATTEMPTS: usize = 30;
    for attempt in 1..=ATTEMPTS {
        match read() {
            Receipt::Unknown => {}
            Receipt::Owned(id) if id == child => restore(child),
            _ => return Ok(()),
        }
        match read() {
            Receipt::Absent => return Ok(()),
            Receipt::Owned(id) if id != child => return Ok(()),
            _ if attempt < ATTEMPTS => pause(),
            _ => break,
        }
    }
    Err(io::Error::new(
        ErrorKind::TimedOut,
        "Windows taskbar restoration is unconfirmed. Choose Restore Windows to retry.",
    ))
}

#[cfg(test)]
mod tests {
    use super::Receipt::*;
    use super::*;
    use std::cell::Cell;

    #[test]
    fn liquid_recovery_only_a_missing_file_means_absent() {
        assert_eq!(decode(Err(ErrorKind::NotFound.into())), Absent);
        assert_eq!(decode(Err(ErrorKind::PermissionDenied.into())), Unknown);
        for bytes in [vec![], vec![0; 4], vec![2; 5]] {
            assert_eq!(decode(Ok(bytes)), Unknown);
        }
        assert_eq!(decode(Ok(71u32.to_le_bytes().to_vec())), Owned(71));
    }

    #[test]
    fn liquid_preview_requires_fence_and_retired_receipt() {
        for (fence, after, success) in [
            (false, Owned(71), false),
            (false, Absent, false),
            (true, Owned(71), false),
            (true, Owned(72), false),
            (true, Unknown, false),
            (true, Absent, true),
        ] {
            let state = Cell::new(Owned(71));
            let allowed = confirmed(
                71,
                || state.get(),
                |pid| {
                    assert_eq!(pid, 71);
                    state.set(after);
                    fence
                },
            );
            assert_eq!(allowed, success);
        }
    }

    #[test]
    fn liquid_preview_leaves_foreign_and_unreadable_receipts_alone() {
        for state in [Absent, Owned(72), Unknown] {
            assert_eq!(
                confirmed(71, || state, |_| panic!("unexpected restore")),
                state == Absent
            );
        }
    }

    #[test]
    fn liquid_supervisor_times_out_after_thirty_attempts_and_can_retry() {
        let receipt = Cell::new(Owned(71));
        let (mut calls, mut waits) = (0, 0);
        let result = recover_child(
            71,
            || receipt.get(),
            |id| {
                assert_eq!(id, 71);
                calls += 1;
            },
            || waits += 1,
        );
        assert_eq!(result.unwrap_err().kind(), ErrorKind::TimedOut);
        assert_eq!((calls, waits, receipt.get()), (30, 29, Owned(71)));
        recover_child(
            71,
            || receipt.get(),
            |_| receipt.set(Absent),
            || panic!("extra delay"),
        )
        .unwrap();
    }

    #[test]
    fn liquid_supervisor_accepts_last_attempt_and_stops_on_handoff() {
        for (last, after) in [(30, Absent), (1, Owned(72))] {
            let state = Cell::new(Owned(71));
            let mut calls = 0;
            recover_child(
                71,
                || state.get(),
                |pid| {
                    assert_eq!(pid, 71);
                    calls += 1;
                    if calls == last {
                        state.set(after);
                    }
                },
                || {},
            )
            .unwrap();
            assert_eq!((calls, state.get()), (last, after));
        }
        for state in [Absent, Owned(72), Unknown] {
            let result = recover_child(71, || state, |_| panic!("foreign write"), || {});
            assert_eq!(result.is_err(), state == Unknown);
        }
    }

    #[test]
    fn liquid_supervisor_rechecks_ownership_after_sleep() {
        let state = Cell::new(Owned(71));
        let mut attempts = 0;
        recover_child(
            71,
            || state.get(),
            |_| attempts += 1,
            || state.set(Owned(72)),
        )
        .unwrap();
        assert_eq!((attempts, state.get()), (1, Owned(72)));
    }
}
