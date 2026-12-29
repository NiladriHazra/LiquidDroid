//! One ordinary dialog. No replacement desktop, global hotkeys or shell hooks.
pub(super) mod backdrop;
mod button;
#[cfg(all(test, not(feature = "blood")))]
mod proof;
use crate::{
    lens::Sample,
    material::Light,
    session::{Restore, Target},
};
use backdrop::Session;
use std::{
    cell::RefCell,
    io::Write,
    time::{Duration, Instant},
};
use windows::{
    UI::ViewManagement::UISettings,
    Win32::{
        Foundation::*,
        Graphics::{
            Dwm::{DWMSBT_MAINWINDOW, DWMSBT_TABBEDWINDOW, DWMSBT_TRANSIENTWINDOW},
            Gdi::InvalidateRect,
        },
        System::{LibraryLoader::GetModuleHandleW, Power::*, WinRT::*},
        UI::{
            Accessibility::*,
            Controls::DRAWITEMSTRUCT,
            Input::KeyboardAndMouse::{EnableWindow, SetFocus},
            Shell::ShellExecuteW,
            WindowsAndMessaging::*,
        },
    },
    core::{HSTRING, PCWSTR, w},
};

const WINDOWS: i32 = 110;
const REFRESH: i32 = 111;
const MATERIAL: i32 = 112;
const APPLY: i32 = 113;
const RESTORE: i32 = 114;
const STATUS: i32 = 115;
const SAMPLE: i32 = 119;
const TRIAL: i32 = 120;
const CURRENT: i32 = 121;
const TRIAL_TIMER: usize = 4;
pub(super) const MATERIALS: [(&str, i32); 3] = [
    ("Acrylic", DWMSBT_TRANSIENTWINDOW.0),
    ("Mica", DWMSBT_MAINWINDOW.0),
    ("Mica Alt", DWMSBT_TABBEDWINDOW.0),
];

#[derive(Clone, Copy, Default)]
struct Access {
    effects: bool,
    animate: bool,
}
fn accessibility() -> Access {
    fn flag(id: SYSTEM_PARAMETERS_INFO_ACTION) -> Option<bool> {
        let mut on = 0i32;
        unsafe {
            SystemParametersInfoW(
                id,
                0,
                Some((&raw mut on).cast()),
                SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
            )
            .ok()?;
        }
        Some(on != 0)
    }
    let mut hc = HIGHCONTRASTW {
        cbSize: size_of::<HIGHCONTRASTW>() as u32,
        ..Default::default()
    };
    let mut power = SYSTEM_POWER_STATUS::default();
    let ok = unsafe {
        SystemParametersInfoW(
            SPI_GETHIGHCONTRAST,
            hc.cbSize,
            Some((&raw mut hc).cast()),
            SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
        )
        .is_ok()
            && !hc.dwFlags.contains(HCF_HIGHCONTRASTON)
            && GetSystemPowerStatus(&mut power).is_ok()
            && power.SystemStatusFlag == 0
    };
    let ui = UISettings::new().ok();
    let effects = ok
        && flag(SPI_GETDISABLEOVERLAPPEDCONTENT) != Some(true)
        && ui
            .as_ref()
            .and_then(|s| s.AdvancedEffectsEnabled().ok())
            .unwrap_or(false);
    let animate = effects
        && flag(SPI_GETCLIENTAREAANIMATION) == Some(true)
        && ui.and_then(|s| s.AnimationsEnabled().ok()).unwrap_or(false);
    Access { effects, animate }
}
struct Dialog {
    hwnd: HWND,
    start: Instant,
    light: Light,
    sample: Option<Sample>,
    deadline: Option<Instant>,
    access: Access,
    targets: Vec<(Target, String)>,
    active: Option<Session>,
    probe: bool,
}
thread_local! { static DIALOG:RefCell<Option<Dialog>>=const{RefCell::new(None)}; }
fn message(h: HWND, id: i32, msg: u32, index: usize) -> isize {
    unsafe { SendDlgItemMessageW(h, id, msg, WPARAM(index), LPARAM(0)).0 }
}
fn append(h: HWND, id: i32, label: &str) -> isize {
    let s = HSTRING::from(label);
    unsafe { SendDlgItemMessageW(h, id, CB_ADDSTRING, WPARAM(0), LPARAM(s.as_ptr() as isize)).0 }
}
fn note(h: HWND, text: &str) {
    unsafe {
        let _ = SetDlgItemTextW(h, STATUS, &HSTRING::from(text));
    }
}
fn open_settings(h: HWND, uri: PCWSTR) {
    if unsafe {
        ShellExecuteW(
            Some(h),
            w!("open"),
            uri,
            PCWSTR::null(),
            PCWSTR::null(),
            SW_SHOWNORMAL,
        )
        .0 as isize
    } <= 32
    {
        note(h, "Windows could not open that settings page.");
    }
}
impl Dialog {
    fn refresh(&mut self) {
        let h = self.hwnd;
        self.targets.clear();
        message(h, WINDOWS, CB_RESETCONTENT, 0);
        let me = Target::identify(h).unwrap();
        let others = if self.probe {
            vec![]
        } else {
            backdrop::windows()
        };
        for (target, name) in std::iter::once((me, backdrop::title(h))).chain(others) {
            let label = if target == me {
                "This window".to_string()
            } else {
                format!("{}  ({})", name, target.pid)
            };
            if append(h, WINDOWS, &label) >= 0 {
                self.targets.push((target, name));
            }
        }
        message(h, WINDOWS, CB_SETCURSEL, 0);
        self.read_current();
    }
    fn read_current(&self) {
        let index = message(self.hwnd, WINDOWS, CB_GETCURSEL, 0) as usize;
        let value = self.targets.get(index).and_then(|(t, _)| t.read().ok());
        let name = match value {
            Some(0) => "Automatic",
            Some(1) => "None",
            Some(id) => MATERIALS
                .iter()
                .find(|m| m.1 == id)
                .map_or("Unknown", |m| m.0),
            None => "Unavailable",
        };
        unsafe {
            let _ = SetDlgItemTextW(
                self.hwnd,
                CURRENT,
                &HSTRING::from(format!("Windows reports: {name}")),
            );
        }
    }
    fn update(&mut self) {
        let h = self.hwnd;
        let current = self.active.is_some();
        let trial = self.deadline.is_some();
        unsafe {
            let _ = SetDlgItemTextW(
                h,
                TRIAL,
                if trial {
                    w!("&Keep until close")
                } else {
                    w!("Try for &15 s")
                },
            );
        }
        for (id, enabled) in [
            (SAMPLE, self.access.effects && self.sample.is_some()),
            (TRIAL, self.access.effects && (trial || !current)),
            (RESTORE, current),
            (APPLY, !current && self.access.effects),
            (REFRESH, !current),
            (WINDOWS, !current),
            (MATERIAL, !current),
        ] {
            if let Ok(child) = unsafe { GetDlgItem(Some(h), id) } {
                unsafe {
                    let _ = EnableWindow(child, enabled);
                }
            }
        }
        if !self.access.effects && !current {
            note(
                h,
                "Effects are unavailable. Check Windows transparency, contrast themes or battery saver.",
            );
        }
        self.repaint();
    }
    fn repaint(&self) {
        for id in [APPLY, SAMPLE] {
            if let Ok(b) = unsafe { GetDlgItem(Some(self.hwnd), id) } {
                unsafe {
                    let _ = InvalidateRect(Some(b), None, false);
                }
            }
        }
    }
    fn focus_control(&self, id: i32) {
        // Apply and Restore disable themselves after success. Keep Tab and
        // Space on an enabled button without activating a background window.
        unsafe {
            if GetForegroundWindow() == self.hwnd
                && let Ok(child) = GetDlgItem(Some(self.hwnd), id)
            {
                let _ = SetFocus(Some(child));
            }
        }
    }
    fn option(&self) -> usize {
        message(self.hwnd, MATERIAL, CB_GETCURSEL, 0) as usize
    }
    fn move_light(&mut self) {
        let t = self.start.elapsed().as_secs_f64();
        self.light.select(t, self.option(), !self.access.animate);
        if !self.access.animate
            && let Some(sample) = &mut self.sample
        {
            sample.select(t, sample.clear, false);
        }
        self.animate(t);
    }
    fn moving(&self, t: f64) -> bool {
        self.light.moving(t) || self.sample.as_ref().is_some_and(|s| s.moving(t))
    }
    fn animate(&self, t: f64) {
        if self.moving(t) {
            unsafe {
                SetTimer(Some(self.hwnd), 1, 16, None);
            }
        }
        self.repaint();
    }
    fn toggle_sample(&mut self) {
        if self.access.effects
            && let Some(sample) = &mut self.sample
        {
            let now = self.start.elapsed().as_secs_f64();
            sample.select(now, !sample.clear, self.access.animate);
            unsafe {
                let _ = SetDlgItemTextW(
                    self.hwnd,
                    SAMPLE,
                    if sample.clear {
                        w!("Clear glass sample")
                    } else {
                        w!("Regular glass sample")
                    },
                );
            }
            self.animate(now);
        }
    }
    fn apply(&mut self, timed: bool) -> Result<(), String> {
        if self.active.is_some() || self.probe {
            return Ok(());
        }
        self.access = accessibility();
        if !self.access.effects {
            self.update();
            return Ok(());
        }
        let h = self.hwnd;
        let (target, name) = self
            .targets
            .get(message(h, WINDOWS, CB_GETCURSEL, 0) as usize)
            .ok_or("Select a window.")?;
        if Target::identify(target.handle()) != Some(*target)
            || backdrop::title(target.handle()) != *name
        {
            return Err("The window changed. Refresh the list and select it again.".into());
        }
        let (label, value) = *MATERIALS.get(self.option()).ok_or("Choose a material.")?;
        self.begin_change(*target, value, timed)?;
        self.read_current();
        if timed {
            self.update();
            self.tick();
            self.focus_control(TRIAL);
            return Ok(());
        }
        note(
            h,
            &format!(
                "Windows reports {label}. If nothing looks different, the app may paint over the backdrop. Restore before trying another window."
            ),
        );
        self.update();
        self.focus_control(RESTORE);
        Ok(())
    }
    fn begin_change(&mut self, target: Target, value: i32, timed: bool) -> Result<(), String> {
        // Never start a timed request if we cannot schedule its restoration.
        if timed && unsafe { SetTimer(Some(self.hwnd), TRIAL_TIMER, 1000, None) } == 0 {
            return Err("Could not schedule automatic restoration. No change made.".into());
        }
        let request = Session::begin(target, value);
        self.active = Some(request.inspect_err(|_| {
            if timed {
                self.stop_trial();
            }
        })?);
        self.deadline = timed.then(|| Instant::now() + Duration::from_secs(15));
        Ok(())
    }
    // Before publishing the isolated smoke HWND, check the same timer
    // callback that restores a user's trial. Never enumerate other windows.
    fn probe_expiry(&mut self) -> Result<(), String> {
        let target = Target::identify(self.hwnd).ok_or("Missing probe window")?;
        let original = target.read()?;
        let value = MATERIALS
            .iter()
            .find(|m| m.1 != original)
            .ok_or("No alternate material")?
            .1;
        self.begin_change(target, value, true)?;
        if self.deadline.is_none() || target.read()? != value {
            return Err("No active trial".into());
        }
        // Advance the deadline rather than blocking the UI for 15 seconds.
        self.deadline = Some(Instant::now());
        self.event(WM_TIMER, WPARAM(TRIAL_TIMER));
        if self.active.is_some() || self.deadline.is_some() || target.read()? != original {
            return Err("Timed restoration failed".into());
        }
        Ok(())
    }
    fn stop_trial(&mut self) {
        self.deadline = None;
        unsafe {
            let _ = KillTimer(Some(self.hwnd), TRIAL_TIMER);
        }
    }
    fn tick(&mut self) {
        let Some(deadline) = self.deadline else {
            return;
        };
        let left = crate::session::seconds_left(deadline, Instant::now());
        if left == 0 {
            if let Err(e) = self.undo() {
                note(
                    self.hwnd,
                    &format!("Automatic restore failed. Use Restore to retry. {e}"),
                );
            }
        } else {
            note(
                self.hwnd,
                &format!(
                    "Restoring in {left} s. Keep until close cancels the countdown. Restore ends the trial now."
                ),
            );
        }
    }
    fn undo(&mut self) -> Result<(), String> {
        if self.deadline.is_some() {
            self.stop_trial();
            self.update();
        }
        if let Some(session) = self.active.as_mut() {
            let result = session.restore()?;
            self.active = None;
            self.read_current();
            note(
                self.hwnd,
                match result {
                    Restore::Write(_) => "Previous backdrop restored.",
                    Restore::Leave => "The app changed its own material. Left that change intact.",
                    Restore::Gone => "The selected window is no longer available.",
                },
            );
            self.update();
        }
        Ok(())
    }
    fn close(&mut self) {
        if let Err(e) = self.undo() {
            let detail = HSTRING::from(format!(
                "Could not restore this window. {e}\n\nClose anyway? The recovery helper will retry."
            ));
            if unsafe {
                MessageBoxW(
                    Some(self.hwnd),
                    &detail,
                    w!("LiquidDroid"),
                    MB_ICONWARNING | MB_YESNO | MB_DEFBUTTON2,
                )
            } != IDYES
            {
                return;
            }
        }
        unsafe {
            let _ = EndDialog(self.hwnd, 1);
        }
    }
    fn event(&mut self, msg: u32, w: WPARAM) -> isize {
        let h = self.hwnd;
        match msg {
            WM_INITDIALOG => {
                for (label, _) in MATERIALS {
                    append(h, MATERIAL, label);
                }
                message(h, MATERIAL, CB_SETCURSEL, 0);
                self.refresh();
                self.update();
                if self.probe {
                    unsafe {
                        SetTimer(Some(h), 2, 30000, None);
                        // The dialog manager may handle posted messages before
                        // showing the dialog. Wait for an actual visible HWND.
                        SetTimer(Some(h), 3, 120, None);
                    }
                }
            }
            WM_TIMER if self.probe && w.0 == 3 => {
                unsafe {
                    if !IsWindowVisible(h).as_bool() {
                        return 1;
                    }
                    let _ = KillTimer(Some(h), 3);
                }
                if let Err(error) = self.probe_expiry() {
                    let _ = writeln!(std::io::stdout(), "Trial probe failed: {error}");
                    unsafe {
                        let _ = EndDialog(h, 1);
                    }
                    return 1;
                }
                let id = h.0 as usize;
                let _ = writeln!(std::io::stdout(), "{id}");
                let _ = std::io::stdout().flush();
            }
            WM_CLOSE => self.close(),
            WM_ENDSESSION if w.0 != 0 => {
                let _ = self.undo();
            }
            WM_COMMAND => match (w.0 & 65535) as i32 {
                2 => self.close(),
                SAMPLE => self.toggle_sample(),
                TRIAL if self.deadline.is_some() => {
                    // A queued click can arrive before an overdue WM_TIMER.
                    self.tick();
                    if self.deadline.is_none() {
                        return 1;
                    }
                    self.stop_trial();
                    self.update();
                    note(
                        h,
                        "Kept until close. Choose Restore to end the session sooner.",
                    );
                    self.focus_control(RESTORE);
                }
                APPLY | TRIAL => {
                    if let Err(e) = self.apply((w.0 & 65535) as i32 == TRIAL) {
                        self.read_current();
                        note(h, &e)
                    }
                }
                RESTORE => {
                    if let Err(e) = self.undo() {
                        note(h, &e)
                    } else {
                        self.focus_control(WINDOWS);
                    }
                }
                REFRESH => self.refresh(),
                WINDOWS if (w.0 >> 16) as u32 == CBN_SELCHANGE => self.read_current(),
                MATERIAL if (w.0 >> 16) as u32 == CBN_SELCHANGE => self.move_light(),
                116 => open_settings(h, w!("ms-settings:personalization-colors")),
                117 => open_settings(h, w!("ms-settings:taskbar")),
                118 => open_settings(h, w!("ms-settings:personalization-start")),
                _ => return 0,
            },
            WM_TIMER if w.0 == 2 && self.probe => self.close(),
            WM_TIMER if w.0 == TRIAL_TIMER => self.tick(),
            WM_TIMER if w.0 == 1 => {
                if !self.moving(self.start.elapsed().as_secs_f64()) {
                    unsafe {
                        let _ = KillTimer(Some(h), 1);
                    }
                }
                self.repaint();
            }
            WM_SETTINGCHANGE | WM_THEMECHANGED | WM_POWERBROADCAST | WM_DWMCOMPOSITIONCHANGED => {
                let was = self.access;
                self.access = accessibility();
                if !self.access.effects {
                    if let Err(e) = self.undo() {
                        note(h, &e);
                    }
                } else if !was.effects {
                    note(h, "Effects available. Select a window and choose Apply.");
                }
                if !self.access.animate {
                    self.move_light();
                }
                self.update();
                return 0;
            }
            _ => return 0,
        }
        1
    }
}

unsafe extern "system" fn proc(h: HWND, msg: u32, w: WPARAM, l: LPARAM) -> isize {
    #[cfg(all(test, not(feature = "blood")))]
    if msg == WM_TIMER && w.0 == 3 && unsafe { IsWindowVisible(h).as_bool() } {
        proof::run_on_timer(h);
        return 1;
    }
    if msg == WM_DRAWITEM && matches!(w.0 as i32, APPLY | SAMPLE) && l.0 != 0 {
        // WM_DRAWITEM supplies a valid, borrowed DRAWITEMSTRUCT for this callback.
        let item = unsafe { &*(l.0 as *const DRAWITEMSTRUCT) };
        DIALOG.with(|cell| {
            if let Ok(dialog) = cell.try_borrow()
                && let Some(d) = dialog.as_ref()
            {
                let sample = w.0 == SAMPLE as usize;
                button::paint(
                    item,
                    &d.light,
                    d.start.elapsed().as_secs_f64(),
                    d.access.effects && (!sample || d.sample.is_some()),
                    if sample { d.sample.as_ref() } else { None },
                );
            } else {
                button::paint(item, &Light::default(), 0., false, None);
            }
        });
        return 1;
    }
    DIALOG.with(|cell| {
        // Child controls may synchronously re-enter the dialog procedure.
        let Ok(mut state) = cell.try_borrow_mut() else {
            return 0;
        };
        if msg == WM_INITDIALOG {
            state.replace(Dialog {
                hwnd: h,
                start: Instant::now(),
                light: Light::default(),
                sample: button::pearl(),
                deadline: None,
                access: accessibility(),
                targets: vec![],
                active: None,
                probe: l.0 == 1,
            });
        }
        state.as_mut().map_or(0, |d| d.event(msg, w))
    })
}

pub fn run(probe: bool) -> Result<(), String> {
    unsafe {
        let module = GetModuleHandleW(None).map_err(|e| e.to_string())?;
        RoInitialize(RO_INIT_SINGLETHREADED).map_err(|e| e.to_string())?;
        let result = DialogBoxParamW(
            Some(HINSTANCE(module.0)),
            PCWSTR(101 as *const u16),
            None,
            Some(proc),
            LPARAM(probe as isize),
        );
        DIALOG.with(|cell| {
            cell.borrow_mut().take();
        });
        RoUninitialize();
        if result == -1 {
            return Err("Could not open the native Windows dialog.".into());
        }
    }
    Ok(())
}
