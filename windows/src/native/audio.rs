//! A single outstanding endpoint operation. Only the UI thread owns the queue.
//! Consecutive gain changes replace each other, but never cross a mute toggle.
use std::{
    collections::VecDeque,
    sync::mpsc,
    time::{Duration, Instant},
};

pub type Levels = (u8, bool);

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Intent {
    Read,
    Set(u8),
    Toggle,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Reply {
    Current(Levels),
    // A replacement must be shown before the user can change its levels.
    Replaced(Levels),
    Unavailable,
}

/// Activation is expensive, and a write must target the device that was
/// shown to the user. A newly observed device gets a read-only first pass.
#[derive(PartialEq, Eq, Debug)]
enum Route {
    Reuse,
    FirstRead,
    Changed,
}
fn route(previous: Option<&[u16]>, device: &[u16], intent: Intent) -> Route {
    if previous == Some(device) {
        Route::Reuse
    } else if previous.is_none() && intent == Intent::Read {
        Route::FirstRead
    } else {
        Route::Changed
    }
}

#[derive(Default)]
struct Queue {
    active: Option<Intent>,
    waiting: VecDeque<Intent>,
}

impl Queue {
    fn push(&mut self, intent: Intent) -> Option<Intent> {
        if self.active.is_none() {
            self.active = Some(intent);
            return Some(intent);
        }
        match intent {
            // Every write includes a fresh endpoint read. Polls cannot replace it.
            Intent::Read => (),
            Intent::Set(_) if matches!(self.waiting.back(), Some(Intent::Set(_))) => {
                if self.waiting.len() == 1 && self.active == Some(intent) {
                    self.waiting.clear();
                } else {
                    *self.waiting.back_mut().unwrap() = intent;
                }
            }
            Intent::Set(_) if self.waiting.is_empty() && self.active == Some(intent) => (),
            _ => self.waiting.push_back(intent),
        }
        None
    }
    fn finish(&mut self, result: Reply) -> Option<Intent> {
        if !matches!(result, Reply::Current(_)) {
            // Do not retry a toggle or forward old slider values to new hardware.
            self.waiting.clear();
        }
        self.active = self.waiting.pop_front();
        self.active
    }
    fn writing(&self) -> bool {
        !self.waiting.is_empty() || matches!(self.active, Some(Intent::Set(_) | Intent::Toggle))
    }
}

pub struct Audio {
    requests: mpsc::Sender<Intent>,
    replies: mpsc::Receiver<Reply>,
    queue: Queue,
}

impl Audio {
    pub fn submit(&mut self, intent: Intent) -> bool {
        if let Some(work) = self.queue.push(intent)
            && self.requests.send(work).is_err()
        {
            self.queue.finish(Reply::Unavailable);
            return false;
        }
        true
    }
    pub fn writing(&self) -> bool {
        self.queue.writing()
    }

    // A wake message carries no data. There is at most one genuine reply
    // in the channel and no other request is sent until it has been taken.
    pub fn poll(&mut self) -> Option<Reply> {
        let result = match self.replies.try_recv() {
            Ok(reply) => reply,
            Err(mpsc::TryRecvError::Empty) => return None,
            Err(mpsc::TryRecvError::Disconnected) => Reply::Unavailable,
        };
        self.advance(result)
    }
    fn advance(&mut self, result: Reply) -> Option<Reply> {
        if let Some(work) = self.queue.finish(result) {
            if self.requests.send(work).is_err() {
                self.queue.finish(Reply::Unavailable);
                return Some(Reply::Unavailable);
            }
            // The user has already issued a newer command. Keep the optimistic
            // levels on screen until the last write returns its actual values.
            None
        } else {
            Some(result)
        }
    }
}
impl Drop for Audio {
    fn drop(&mut self) {
        // On quit only, allow a final user write behind an in-flight call
        // to reach the endpoint. A stalled driver must never trap the shell.
        let until = Instant::now() + Duration::from_millis(150);
        while self.writing() {
            let Some(remaining) = until.checked_duration_since(Instant::now()) else {
                break;
            };
            let Ok(reply) = self.replies.recv_timeout(remaining) else {
                break;
            };
            self.advance(reply);
        }
    }
}

/// The worker owns both COM interfaces for their entire lifetime. Endpoint IDs
/// are opaque UTF-16 sequences compared only for equality.
#[cfg(windows)]
mod endpoint {
    use super::*;
    use std::{ptr, thread};
    use windows::{
        Win32::{
            Foundation::{LPARAM, WPARAM},
            Media::Audio::{Endpoints::IAudioEndpointVolume, *},
            System::{Com::*, Threading::GetCurrentThreadId},
            UI::WindowsAndMessaging::{PostThreadMessageW, WM_APP},
        },
        core::Result,
    };

    pub const READY: u32 = WM_APP + 12;

    struct Devices {
        enumerator: IMMDeviceEnumerator,
        active: Option<(Vec<u16>, IAudioEndpointVolume)>,
    }
    impl Devices {
        fn connect() -> Result<Self> {
            let enumerator = unsafe { CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL) }?;
            Ok(Self {
                enumerator,
                active: None,
            })
        }
        fn execute(&mut self, intent: Intent) -> Result<Reply> {
            unsafe {
                let device = self
                    .enumerator
                    .GetDefaultAudioEndpoint(eRender, eMultimedia)?;
                let raw = device.GetId()?;
                if raw.is_null() {
                    return Err(windows::Win32::Foundation::E_POINTER.into());
                }
                let id = raw.as_wide().to_vec();
                CoTaskMemFree(Some(raw.0.cast()));
                let route = route(
                    self.active
                        .as_ref()
                        .map(|(previous, _)| previous.as_slice()),
                    &id,
                    intent,
                );
                let replaced = route == Route::Changed;
                if route != Route::Reuse {
                    self.active = Some((id, device.Activate(CLSCTX_ALL, None)?));
                }
                let endpoint = &self.active.as_ref().unwrap().1;
                if !replaced {
                    match intent {
                        Intent::Read => (),
                        Intent::Set(level) => endpoint.SetMasterVolumeLevelScalar(
                            f32::from(level.min(100)) / 100.,
                            ptr::null(),
                        )?,
                        Intent::Toggle => {
                            endpoint.SetMute(!endpoint.GetMute()?.as_bool(), ptr::null())?
                        }
                    }
                }
                let levels = (
                    (endpoint.GetMasterVolumeLevelScalar()? * 100.).round() as u8,
                    endpoint.GetMute()?.as_bool(),
                );
                Ok(if replaced {
                    Reply::Replaced(levels)
                } else {
                    Reply::Current(levels)
                })
            }
        }
    }

    impl Audio {
        pub fn open() -> Option<Self> {
            let owner = unsafe { GetCurrentThreadId() };
            let (send, requests) = mpsc::channel();
            let (replies, receive) = mpsc::channel();
            thread::Builder::new()
                .name("LiquidDroid audio".into())
                .spawn(move || {
                    // No endpoint operations occur on startup. recv sleeps while idle.
                    let initialized = unsafe { CoInitializeEx(None, COINIT_MULTITHREADED) }.is_ok();
                    let mut devices = None;
                    while let Ok(intent) = requests.recv() {
                        if initialized && devices.is_none() {
                            devices = Devices::connect().ok();
                        }
                        let reply = match devices.as_mut().and_then(|d| d.execute(intent).ok()) {
                            Some(answer) => answer,
                            None => {
                                // Drop invalidated interfaces. Retry discovery only on
                                // a subsequent read, never replay a failed command.
                                devices = None;
                                Reply::Unavailable
                            }
                        };
                        if replies.send(reply).is_err() {
                            break;
                        }
                        unsafe {
                            let _ = PostThreadMessageW(owner, READY, WPARAM(0), LPARAM(0));
                        }
                    }
                    drop(devices);
                    if initialized {
                        unsafe {
                            CoUninitialize();
                        }
                    }
                })
                .ok()?;
            Some(Self {
                requests: send,
                replies: receive,
                queue: Queue::default(),
            })
        }
    }
}
#[cfg(windows)]
pub use endpoint::READY;

#[cfg(test)]
mod tests {
    use super::*;
    use Intent::{Read, Set, Toggle};
    use Reply::{Current, Replaced, Unavailable};

    // CI also checks the actual COM worker and its wake-up path. A Windows
    // runner without an output endpoint must still deliver a reply.
    #[cfg(windows)]
    #[test]
    #[ignore = "read-only Windows desktop probe"]
    fn audio_worker_read_and_wake() {
        use windows::Win32::UI::WindowsAndMessaging::{MSG, PM_NOREMOVE, PM_REMOVE, PeekMessageW};

        let mut msg = MSG::default();
        // SAFETY: the message pointer belongs to this test thread. Peek creates
        // its queue before another thread can post a completion to it.
        unsafe {
            let _ = PeekMessageW(&mut msg, None, READY, READY, PM_NOREMOVE);
        }
        let mut audio = Audio::open().expect("create audio worker");
        for _ in 0..2 {
            assert!(audio.submit(Read));
            assert!(!audio.writing());
            let until = Instant::now() + Duration::from_secs(10);
            loop {
                // SAFETY: only consume worker replies in this thread's own queue.
                if unsafe { PeekMessageW(&mut msg, None, READY, READY, PM_REMOVE).as_bool() } {
                    break;
                }
                assert!(
                    Instant::now() < until,
                    "worker failed to wake the UI thread"
                );
                std::thread::sleep(Duration::from_millis(2));
            }
            assert!(msg.hwnd.is_invalid() && msg.message == READY);
            let status = match audio.poll() {
                Some(Current((0..=100, _)) | Replaced((0..=100, _))) => "endpoint read",
                Some(Unavailable) => "no endpoint available",
                _ => panic!("missing or invalid reply"),
            };
            assert!(audio.poll().is_none());
            println!("Audio worker read-only wake verified ({status})");
        }
    }

    // Keep the endpoint under test control. No system audio API or thread
    // scheduler timing participates, even on a Windows test runner.
    fn fake() -> (Audio, mpsc::Receiver<Intent>, mpsc::Sender<Reply>) {
        let (requests, commands) = mpsc::channel();
        let (answers, replies) = mpsc::channel();
        (
            Audio {
                requests,
                replies,
                queue: Queue::default(),
            },
            commands,
            answers,
        )
    }

    #[test]
    fn idle_and_refresh_are_read_only() {
        let (mut audio, commands, replies) = fake();
        assert!(commands.try_recv().is_err());
        for _ in 0..100 {
            assert!(audio.submit(Read));
        }
        assert_eq!(commands.try_iter().collect::<Vec<_>>(), [Read]);
        assert!(!audio.writing());
        replies.send(Current((35, false))).unwrap();
        assert_eq!(audio.poll(), Some(Current((35, false))));
        assert_eq!(audio.poll(), None);
        assert!(commands.try_recv().is_err());
    }

    #[test]
    fn stalled_device_keeps_one_last_slider_value_and_hides_stale_readback() {
        let (mut audio, commands, replies) = fake();
        audio.submit(Set(4));
        audio.submit(Set(9));
        audio.submit(Set(4));
        assert!(audio.queue.waiting.is_empty());
        for n in 0..10_000 {
            audio.submit(Set((n % 101) as u8));
            audio.submit(Read);
        }
        audio.submit(Set(87));
        assert_eq!(commands.try_iter().collect::<Vec<_>>(), [Set(4)]);
        assert_eq!(audio.queue.waiting.len(), 1);
        replies.send(Current((4, false))).unwrap();
        assert_eq!(audio.poll(), None);
        assert_eq!(commands.try_recv(), Ok(Set(87)));
        audio.submit(Set(87));
        replies.send(Current((86, false))).unwrap(); // driver rounds the value
        assert_eq!(audio.poll(), Some(Current((86, false))));
        assert!(!audio.writing());
        assert!(commands.try_recv().is_err());
    }

    #[test]
    fn mute_is_an_ordering_barrier_even_between_delayed_reads() {
        let (mut audio, commands, replies) = fake();
        for command in [
            Read,
            Set(25),
            Set(32),
            Toggle,
            Set(66),
            Set(72),
            Read,
            Toggle,
        ] {
            assert!(audio.submit(command));
        }
        let expected = [Read, Set(32), Toggle, Set(72), Toggle];
        let mut sample = (12, false);
        for (i, command) in expected.into_iter().enumerate() {
            assert_eq!(commands.try_recv(), Ok(command));
            match command {
                Read => (),
                Set(v) => sample.0 = v,
                Toggle => sample.1 = !sample.1,
            }
            replies.send(Current(sample)).unwrap();
            assert_eq!(
                audio.poll(),
                (i == expected.len() - 1).then_some(Current((72, false)))
            );
        }
        assert!(!audio.writing());
    }

    #[test]
    fn disconnect_or_replacement_discards_pending_writes_without_retry() {
        for result in [Unavailable, Replaced((12, true))] {
            let (mut audio, commands, replies) = fake();
            audio.submit(Read);
            audio.submit(Set(98));
            audio.submit(Toggle);
            assert_eq!(commands.try_recv(), Ok(Read));
            replies.send(result).unwrap();
            assert_eq!(audio.poll(), Some(result));
            assert!(!audio.writing());
            assert!(commands.try_recv().is_err());
            assert!(audio.submit(Read));
            assert_eq!(commands.try_recv(), Ok(Read));
        }
        let (mut audio, commands, replies) = fake();
        audio.submit(Set(28));
        audio.submit(Toggle);
        drop(commands);
        drop(replies);
        assert_eq!(audio.poll(), Some(Unavailable));
        assert!(!audio.writing());
    }

    #[test]
    fn only_the_previously_displayed_endpoint_can_receive_a_write() {
        let a = &[1u16, 9, 32][..];
        let b = &[1u16, 9, 33][..];
        assert_eq!(route(None, a, Read), Route::FirstRead);
        for cmd in [Set(100), Toggle] {
            assert_eq!(route(None, a, cmd), Route::Changed);
            assert_eq!(route(Some(a), b, cmd), Route::Changed);
            assert_eq!(route(Some(a), a, cmd), Route::Reuse);
        }
        assert_eq!(route(Some(a), b, Read), Route::Changed);
    }
}
