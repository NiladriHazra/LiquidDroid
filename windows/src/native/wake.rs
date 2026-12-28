//! Wait for either the next frame or actual input. A one-shot timer is armed
//! only during motion. No process-wide clock resolution or busy waiting.
use crate::model::pacing::{Deadline, Pace};
use std::time::{Duration, Instant};
use windows::{
    Win32::{Foundation::*, System::Threading::*, UI::WindowsAndMessaging::*},
    core::{Error, PCWSTR, Result},
};
pub struct Wake {
    timer: Option<HANDLE>,
    pace: Pace,
    serve_input: bool,
}
impl Wake {
    pub fn new() -> Self {
        let timer = unsafe {
            CreateWaitableTimerExW(
                None,
                PCWSTR::null(),
                CREATE_WAITABLE_TIMER_HIGH_RESOLUTION,
                TIMER_MODIFY_STATE.0 | SYNCHRONIZATION_SYNCHRONIZE.0,
            )
            .ok()
        };
        Self {
            timer,
            pace: Pace::default(),
            serve_input: false,
        }
    }
    pub fn next(
        &mut self,
        start: Instant,
        bar: HWND,
        hz: u32,
        animate: bool,
        idle: Option<Duration>,
    ) -> Result<MSG> {
        self.pace.update(start.elapsed(), hz, animate, idle);
        unsafe {
            loop {
                let mut msg = MSG::default();
                if self.serve_input && PeekMessageW(&mut msg, None, 0, 0, PM_REMOVE).as_bool() {
                    self.serve_input = false;
                    return Ok(msg);
                }
                let elapsed = start.elapsed();
                if let Some(due) = self.pace.due(elapsed) {
                    self.serve_input = true;
                    return Ok(MSG {
                        hwnd: bar,
                        message: WM_TIMER,
                        wParam: WPARAM(match due {
                            Deadline::Status => super::IDLE,
                            Deadline::Animation => super::ANIM,
                        }),
                        ..Default::default()
                    });
                }
                if PeekMessageW(&mut msg, None, 0, 0, PM_REMOVE).as_bool() {
                    return Ok(msg);
                }
                let Some(wait) = self.pace.remaining(start.elapsed()) else {
                    if GetMessageW(&mut msg, None, 0, 0).0 < 0 {
                        return Err(Error::from_thread());
                    }
                    return Ok(msg);
                };
                if wait.is_zero() {
                    continue;
                }
                let timeout = wait.as_micros().div_ceil(1000).min(u32::MAX as u128 - 1) as u32;
                let result = if let Some(timer) = self.timer
                    && animate
                    && SetWaitableTimer(
                        timer,
                        &-((wait.as_nanos() / 100).max(1) as i64),
                        0,
                        None,
                        None,
                        false,
                    )
                    .is_ok()
                {
                    MsgWaitForMultipleObjectsEx(
                        Some(&[timer]),
                        INFINITE,
                        QS_ALLINPUT,
                        MWMO_INPUTAVAILABLE,
                    )
                } else {
                    MsgWaitForMultipleObjectsEx(None, timeout, QS_ALLINPUT, MWMO_INPUTAVAILABLE)
                };
                if result == WAIT_FAILED {
                    return Err(Error::from_thread());
                }
            }
        }
    }
}
impl Drop for Wake {
    fn drop(&mut self) {
        if let Some(h) = self.timer.take() {
            unsafe {
                let _ = CancelWaitableTimer(h);
                let _ = CloseHandle(h);
            }
        }
    }
}
