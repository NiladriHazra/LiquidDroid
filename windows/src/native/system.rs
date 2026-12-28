//! Win32 and WinRT services. External calls happen only on explicit user actions.
use crate::model::*;
use std::{
    env, fs,
    os::windows::ffi::OsStrExt,
    path::{Path, PathBuf},
    ptr,
    sync::mpsc,
    thread,
};
use windows::{
    Media::Control::{
        GlobalSystemMediaTransportControlsSessionManager as Sessions,
        GlobalSystemMediaTransportControlsSessionPlaybackStatus as Playback,
    },
    Networking::Connectivity::NetworkInformation,
    Win32::{
        Foundation::*,
        Graphics::Dwm::*,
        Media::Audio::{Endpoints::IAudioEndpointVolume, *},
        System::{Com::*, Power::*, SystemInformation::*, WinRT::*},
        UI::{Shell::ShellExecuteW, WindowsAndMessaging::*},
    },
    core::{BOOL, PCWSTR, Result, w},
};

pub fn data_dir() -> std::result::Result<PathBuf, String> {
    let dir = PathBuf::from(env::var_os("LOCALAPPDATA").ok_or("Missing LocalAppData")?)
        .join("LiquidDroidDesktop");
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    Ok(dir)
}
pub fn wide(path: &Path) -> Vec<u16> {
    path.as_os_str().encode_wide().chain([0]).collect()
}

pub fn execute(path: &Path) -> bool {
    let path = wide(path);
    // ShellExecuteW receives one target and no arguments. Search text is never executed.
    unsafe {
        ShellExecuteW(
            None,
            w!("open"),
            PCWSTR(path.as_ptr()),
            PCWSTR::null(),
            PCWSTR::null(),
            SW_SHOWNORMAL,
        )
        .0 as isize
            > 32
    }
}
pub fn launch(a: App) -> bool {
    let mut path = [0u16; 1024];
    let (n, leaf) = match a {
        App::Files => (
            unsafe { GetWindowsDirectoryW(Some(&mut path)) },
            "explorer.exe",
        ),
        App::Web => return execute(Path::new("microsoft-edge:about:blank")),
        App::Mail => return execute(Path::new("mailto:")),
        App::Calendar => return execute(Path::new("outlookcal:")),
        App::Bin => return execute(Path::new("shell:RecycleBinFolder")),
        App::Settings | App::Search => return false,
        _ => (
            unsafe { GetSystemDirectoryW(Some(&mut path)) },
            match a {
                App::Notes => "notepad.exe",
                App::Calculator => "calc.exe",
                App::Paint => "mspaint.exe",
                _ => "cmd.exe",
            },
        ),
    };
    if n == 0 || n as usize >= path.len() {
        return false;
    }
    execute(&PathBuf::from(String::from_utf16_lossy(&path[..n as usize])).join(leaf))
}
pub fn shortcuts() -> mpsc::Receiver<Vec<(String, PathBuf)>> {
    fn walk(root: &Path, depth: u8, out: &mut Vec<(String, PathBuf)>) {
        if depth == 0 || out.len() >= 4096 {
            return;
        }
        if let Ok(entries) = fs::read_dir(root) {
            for e in entries.flatten() {
                let Ok(ft) = e.file_type() else { continue };
                let p = e.path();
                if ft.is_dir() {
                    walk(&p, depth - 1, out);
                } else if ft.is_file()
                    && p.extension().is_some_and(|s| s.eq_ignore_ascii_case("lnk"))
                    && let Some(stem) = p.file_stem()
                {
                    out.push((stem.to_string_lossy().into_owned(), p));
                }
                if out.len() >= 4096 {
                    break;
                }
            }
        }
    }
    let (tx, rx) = mpsc::channel();
    thread::spawn(move || {
        let mut apps = vec![];
        for base in ["APPDATA", "ProgramData"] {
            if let Some(root) = env::var_os(base) {
                walk(
                    &PathBuf::from(root).join("Microsoft/Windows/Start Menu/Programs"),
                    8,
                    &mut apps,
                );
            }
        }
        apps.sort_by_cached_key(|(name, _)| name.to_lowercase());
        apps.dedup_by(|a, b| a.0.eq_ignore_ascii_case(&b.0));
        let _ = tx.send(apps);
    });
    rx
}

pub fn identity(hwnd: HWND) -> u32 {
    let mut pid = 0;
    unsafe { GetWindowThreadProcessId(hwnd, Some(&mut pid)) };
    pid
}
fn caption(hwnd: HWND) -> String {
    let mut buf = [0u16; 512];
    let n = unsafe { GetWindowTextW(hwnd, &mut buf) };
    String::from_utf16_lossy(&buf[..n as usize])
}
unsafe extern "system" fn collect(hwnd: HWND, l: LPARAM) -> BOOL {
    // EnumWindows calls back synchronously, while the local Vec in tasks is alive.
    unsafe {
        let out = &mut *(l.0 as *mut Vec<Task>);
        let pid = identity(hwnd);
        if pid == 0
            || pid == std::process::id()
            || !IsWindowVisible(hwnd).as_bool()
            || hwnd == GetShellWindow()
            || GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32 & WS_EX_TOOLWINDOW.0 != 0
            || GetWindow(hwnd, GW_OWNER).is_ok()
        {
            return true.into();
        }
        let mut cloaked = 0u32;
        let _ = DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, (&raw mut cloaked).cast(), 4);
        let title = caption(hwnd);
        if cloaked == 0 && !title.trim().is_empty() {
            out.push(Task {
                title,
                handle: hwnd.0 as isize,
                pid,
                maximized: IsZoomed(hwnd).as_bool(),
            });
        }
    }
    true.into()
}
pub fn tasks() -> Vec<Task> {
    let mut tasks = vec![];
    unsafe {
        let _ = EnumWindows(Some(collect), LPARAM((&raw mut tasks) as isize));
    }
    tasks
}
pub fn control(task: &Task, op: WindowOp) -> bool {
    let h = HWND(task.handle as _);
    unsafe {
        if !IsWindow(Some(h)).as_bool()
            || !IsWindowVisible(h).as_bool()
            || identity(h) != task.pid
            || task.pid == std::process::id()
            || caption(h) != task.title
            || GetWindowLongPtrW(h, GWL_EXSTYLE) as u32 & WS_EX_TOOLWINDOW.0 != 0
        {
            return false;
        }
        match op {
            WindowOp::Focus => {
                if IsIconic(h).as_bool() {
                    let _ = ShowWindowAsync(h, SW_RESTORE);
                }
                SetForegroundWindow(h).as_bool()
            }
            WindowOp::Minimize => ShowWindowAsync(h, SW_MINIMIZE).as_bool(),
            WindowOp::Maximize => ShowWindowAsync(
                h,
                if IsZoomed(h).as_bool() {
                    SW_RESTORE
                } else {
                    SW_MAXIMIZE
                },
            )
            .as_bool(),
            WindowOp::Close => {
                caption(h) == task.title
                    && PostMessageW(Some(h), WM_CLOSE, WPARAM(0), LPARAM(0)).is_ok()
            }
        }
    }
}
pub fn refresh(status: &mut Status) {
    unsafe {
        let t = GetLocalTime();
        let weekday = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"][t.wDayOfWeek as usize];
        status.weekday = weekday.to_uppercase();
        status.month = [
            "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
        ][t.wMonth as usize - 1]
            .into();
        status.day = t.wDay.to_string();
        status.clock = format!(
            "{} {} {}   {:02}:{:02}",
            weekday, t.wDay, status.month, t.wHour, t.wMinute
        );
        let mut power = SYSTEM_POWER_STATUS::default();
        status.battery =
            if GetSystemPowerStatus(&mut power).is_ok() && power.BatteryLifePercent <= 100 {
                Some(power.BatteryLifePercent)
            } else {
                None
            };
        let active = GetForegroundWindow();
        if !active.is_invalid() && identity(active) != std::process::id() {
            let title = caption(active);
            status.active = title
                .rsplit(" - ")
                .next()
                .unwrap_or("")
                .chars()
                .take(18)
                .collect();
        }
    }
}
pub fn audio(action: Option<Action>, percent: u8) -> Result<(u8, bool)> {
    unsafe {
        let devices: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
        let volume: IAudioEndpointVolume = devices
            .GetDefaultAudioEndpoint(eRender, eMultimedia)?
            .Activate(CLSCTX_ALL, None)?;
        match action {
            Some(Action::Volume) => {
                volume.SetMasterVolumeLevelScalar(percent as f32 / 100., ptr::null())?
            }
            Some(Action::Mute) => volume.SetMute(!volume.GetMute()?.as_bool(), ptr::null())?,
            _ => (),
        }
        Ok((
            (volume.GetMasterVolumeLevelScalar()? * 100.).round() as u8,
            volume.GetMute()?.as_bool(),
        ))
    }
}
fn music(manager: &Sessions, op: Option<MediaOp>) -> Result<Media> {
    let session = manager.GetCurrentSession()?;
    if let Some(key) = op {
        let request = match key {
            MediaOp::Next => session.TrySkipNextAsync()?,
            MediaOp::Previous => session.TrySkipPreviousAsync()?,
            MediaOp::Play => session.TryTogglePlayPauseAsync()?,
        };
        if !request.join()? {
            return Err(windows::core::Error::from(E_FAIL));
        }
    }
    let meta = session.TryGetMediaPropertiesAsync()?.join()?;
    Ok(Media {
        title: meta.Title()?.to_string(),
        artist: meta.Artist()?.to_string(),
        playing: session.GetPlaybackInfo()?.PlaybackStatus()? == Playback::Playing,
    })
}
pub struct Services {
    pub request: mpsc::SyncSender<Option<MediaOp>>,
    pub replies: mpsc::Receiver<(Option<Media>, Option<String>, bool)>,
}
pub fn services() -> Services {
    let (tx, rx) = mpsc::sync_channel(2);
    let (send, replies) = mpsc::channel();
    thread::spawn(move || unsafe {
        if RoInitialize(RO_INIT_MULTITHREADED).is_err() {
            return;
        }
        let mut sessions = None;
        while let Ok(op) = rx.recv() {
            if sessions.is_none() {
                sessions = Sessions::RequestAsync().and_then(|v| v.join()).ok();
            }
            let media = sessions.as_ref().and_then(|mgr| music(mgr, op).ok());
            let network = NetworkInformation::GetInternetConnectionProfile()
                .ok()
                .filter(|p| p.IsWlanConnectionProfile().unwrap_or(false))
                .map(|p| {
                    p.ProfileName()
                        .map(|s| s.to_string())
                        .unwrap_or_else(|_| "Connected".into())
                });
            let refused = op.is_some() && media.is_none();
            if send.send((media, network, refused)).is_err() {
                break;
            }
        }
        drop(sessions);
        RoUninitialize();
    });
    Services {
        request: tx,
        replies,
    }
}

pub fn covers_screen(screen: RECT) -> bool {
    unsafe {
        let h = GetForegroundWindow();
        if h.is_invalid()
            || h == GetShellWindow()
            || identity(h) == std::process::id()
            || !IsWindowVisible(h).as_bool()
            || IsIconic(h).as_bool()
        {
            return false;
        }
        let mut buf = [0u16; 100];
        let n = GetClassNameW(h, &mut buf);
        let class = String::from_utf16_lossy(&buf[..n as usize]);
        if matches!(
            class.as_str(),
            "WorkerW"
                | "Progman"
                | "Shell_TrayWnd"
                | "Shell_SecondaryTrayWnd"
                | "MultitaskingViewFrame"
        ) {
            return false;
        }
        let mut cloaked = 0u32;
        let _ = DwmGetWindowAttribute(h, DWMWA_CLOAKED, (&raw mut cloaked).cast(), 4);
        let mut r = RECT::default();
        if cloaked != 0 || GetClientRect(h, &mut r).is_err() {
            return false;
        }
        let mut origin = POINT::default();
        if !windows::Win32::Graphics::Gdi::ClientToScreen(h, &mut origin).as_bool() {
            return false;
        }
        let style = GetWindowLongPtrW(h, GWL_STYLE) as u32;
        let framed = style & WS_CAPTION.0 == WS_CAPTION.0
            || (style & WS_THICKFRAME.0 != 0 && style & WS_POPUP.0 == 0);
        crate::model::covers_monitor(
            [origin.x, origin.y, origin.x + r.right, origin.y + r.bottom],
            [screen.left, screen.top, screen.right, screen.bottom],
            framed,
        )
    }
}

// Read-only user preference hints. Older builds and managed profiles may omit them.
fn preference(key: PCWSTR) -> Option<bool> {
    #[link(name = "advapi32")]
    unsafe extern "system" {
        fn RegGetValueW(
            root: isize,
            subkey: *const u16,
            value: *const u16,
            flags: u32,
            ty: *mut u32,
            data: *mut u32,
            len: *mut u32,
        ) -> i32;
    }
    const CURRENT_USER: isize = 0x80000001u32 as i32 as isize;
    let path = w!("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize");
    let mut v = 0;
    let mut bytes = 4;
    let status = unsafe {
        RegGetValueW(
            CURRENT_USER,
            path.0,
            key.0,
            0x10,
            ptr::null_mut(),
            &raw mut v,
            &raw mut bytes,
        )
    };
    (status == 0 && bytes == 4).then_some(v != 0)
}
pub fn accessibility() -> Accessibility {
    fn query(id: SYSTEM_PARAMETERS_INFO_ACTION) -> Option<bool> {
        let mut flag = 0i32;
        unsafe {
            SystemParametersInfoW(
                id,
                0,
                Some((&raw mut flag).cast()),
                SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
            )
            .ok()?;
        }
        Some(flag != 0)
    }
    #[repr(C)]
    struct Contrast {
        size: u32,
        flags: u32,
        scheme: *mut u16,
    }
    let mut hc = Contrast {
        size: std::mem::size_of::<Contrast>() as u32,
        flags: 0,
        scheme: ptr::null_mut(),
    };
    let contrast = unsafe {
        SystemParametersInfoW(
            SPI_GETHIGHCONTRAST,
            hc.size,
            Some((&raw mut hc).cast()),
            SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
        )
        .is_ok()
    } && hc.flags & 1 != 0;
    let dark = if contrast {
        use windows::Win32::Graphics::Gdi::{COLOR_WINDOW, GetSysColor};
        unsafe { (GetSysColor(COLOR_WINDOW) & 0xff) < 128 }
    } else {
        !preference(w!("AppsUseLightTheme")).unwrap_or(true)
    };
    let ui = windows::UI::ViewManagement::UISettings::new().ok();
    let animations = ui
        .as_ref()
        .and_then(|s| s.AnimationsEnabled().ok())
        .unwrap_or(true);
    let transparency = ui
        .as_ref()
        .and_then(|s| s.AdvancedEffectsEnabled().ok())
        .unwrap_or(true);
    Accessibility {
        dark,
        contrast,
        reduce: !animations || !query(SPI_GETCLIENTAREAANIMATION).unwrap_or(true),
        opaque: !transparency
            || query(SPI_GETDISABLEOVERLAPPEDCONTENT).unwrap_or(false)
            || !preference(w!("EnableTransparency")).unwrap_or(true),
    }
}
