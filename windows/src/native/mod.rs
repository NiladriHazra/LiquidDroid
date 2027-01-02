//! One ordinary dialog. No replacement desktop, global hotkeys or shell hooks.
pub(super) mod backdrop;
mod button;
mod layout;
mod pointer;
#[cfg(all(test, not(feature = "blood")))]
mod proof;
mod theme;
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
    UI::ViewManagement::{UIColorType, UISettings},
    Win32::{
        Foundation::*,
        Graphics::{
            Dwm::{DWMSBT_MAINWINDOW, DWMSBT_TABBEDWINDOW, DWMSBT_TRANSIENTWINDOW},
            Gdi::InvalidateRect,
        },
        System::{LibraryLoader::GetModuleHandleW, Power::*, WinRT::*},
        UI::{
            Accessibility::*,
            Controls::{BST_CHECKED, CheckRadioButton, DRAWITEMSTRUCT, IsDlgButtonChecked},
            Input::KeyboardAndMouse::{EnableWindow, GetFocus},
            Shell::ShellExecuteW,
            WindowsAndMessaging::*,
        },
    },
    core::{HSTRING, PCWSTR, w},
};

const WINDOWS: i32 = 110;
const REFRESH: i32 = 111;
const HINT: i32 = 112;
const FIRST: i32 = 122;
const LAST: i32 = FIRST + 2;
const READY: &str =
    "Try a backdrop for 15 seconds or apply it until close. Apps can cover the effect.";
const APPLY: i32 = 113;
const RESTORE: i32 = 114;
const STATUS: i32 = 115;
const SAMPLE: i32 = 119;
const TRIAL: i32 = 120;
const CURRENT: i32 = 121;
const PREVIEW: i32 = 128;
const REPLACE: i32 = 129;
const EXIT_SHELL: i32 = 130;
const SHELL_NOTE: i32 = 131;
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
    dark: bool,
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
    let dark = ui
        .as_ref()
        .and_then(|settings| settings.GetColorValue(UIColorType::Background).ok())
        .is_some_and(|bg| (bg.R as u32 * 2 + bg.G as u32 * 5 + bg.B as u32) < 1024);
    let animate = effects
        && flag(SPI_GETCLIENTAREAANIMATION) == Some(true)
        && ui.and_then(|s| s.AnimationsEnabled().ok()).unwrap_or(false);
    Access {
        effects,
        animate,
        dark,
    }
}
struct Dialog {
    layout: Option<layout::Layout>,
    hwnd: HWND,
    start: Instant,
    animating: bool,
    hovered: Option<HWND>,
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
// The GPL shell is an independent program. Never search PATH or launch
// it from a probe. Replacement confirms inside the shell before activation.
fn shell_command(id: i32) -> Option<(&'static str, &'static str)> {
    match id {
        PREVIEW => Some((
            "--try",
            "Preview requested. If recovery fails, choose Restore Windows.",
        )),
        REPLACE => Some((
            "--replace",
            "Confirm in the shell. Restore Windows ends the shell session.",
        )),
        EXIT_SHELL => Some((
            "--restore",
            "Asked the shell to close and return the taskbar to Windows.",
        )),
        _ => None,
    }
}
fn launch_shell(h: HWND, id: i32) {
    let Some((arg, request_note)) = shell_command(id) else {
        return;
    };
    let result = std::env::current_exe().and_then(|exe| {
        std::process::Command::new(exe.with_file_name("Shell").join("liquiddroid-shell.exe"))
            .arg(arg)
            .spawn()
    });
    let text = if result.is_ok() {
        request_note
    } else {
        "Shell unavailable. Extract the full Windows package to use the bar."
    };
    unsafe {
        let _ = SetDlgItemTextW(h, SHELL_NOTE, &HSTRING::from(text));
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
    fn selected(&self) -> Option<&(Target, String)> {
        self.targets
            .get(message(self.hwnd, WINDOWS, CB_GETCURSEL, 0) as usize)
    }
    fn refresh(&mut self) {
        if self.active.is_some() {
            return;
        }
        let h = self.hwnd;
        let previous = self.selected().map(|v| v.0);
        let me = Target::identify(h).unwrap();
        let others = if self.probe {
            vec![]
        } else {
            backdrop::windows()
        };
        let mut candidates = std::iter::once((me, backdrop::title(h)))
            .chain(others)
            .collect::<Vec<_>>();
        let mut duplicates = std::collections::HashMap::new();
        for (_, name) in &candidates {
            *duplicates.entry(name.clone()).or_insert(0) += 1;
        }
        self.targets.clear();
        message(h, WINDOWS, CB_RESETCONTENT, 0);
        for (target, name) in candidates.drain(..) {
            let label = if target == me {
                "This window   ·   LiquidDroid".to_owned()
            } else if duplicates[&name] > 1 {
                format!("{}   ·   {}", target.pid, name)
            } else {
                name.clone()
            };
            if append(h, WINDOWS, &label) >= 0 {
                self.targets.push((target, name));
            }
        }
        let choice = self
            .targets
            .iter()
            .position(|v| v.0 == previous.unwrap_or(me));
        message(h, WINDOWS, CB_SETCURSEL, choice.unwrap_or(usize::MAX));
        self.selection_changed();
    }
    fn selection_changed(&mut self) {
        note(
            self.hwnd,
            if self.selected().is_some() {
                READY
            } else {
                "The previous window has closed. Choose another window."
            },
        );
        self.update();
    }
    fn read_current(&self) -> Option<i32> {
        let value = self.selected().and_then(|(t, _)| t.read().ok());
        let name = |v| match v {
            0 => "Automatic",
            1 => "None",
            id => MATERIALS
                .iter()
                .find(|m| m.1 == id)
                .map_or("Unknown", |m| m.0),
        };
        let label = match (self.active.as_ref(), value) {
            (Some(session), Some(v)) => format!(
                "{}   ·   Restore to {}",
                name(v),
                name(session.change.original)
            ),
            (_, Some(v)) => format!("Current   ·   {}", name(v)),
            _ => "No backdrop available".into(),
        };
        unsafe {
            let _ = SetDlgItemTextW(self.hwnd, CURRENT, &HSTRING::from(label));
        }
        value
    }
    fn can_keep(&self, desired: i32, current: Option<i32>) -> bool {
        self.deadline.is_some()
            && current == Some(desired)
            && self
                .active
                .as_ref()
                .is_some_and(|s| s.change.applied == desired)
    }
    fn update(&mut self) {
        let h = self.hwnd;
        let current = self.active.is_some();
        let desired = MATERIALS[self.option()].1;
        let value = self.read_current();
        let same = value == Some(desired);
        let original = self
            .active
            .as_ref()
            .is_some_and(|s| s.change.original == desired);
        let keep = self.can_keep(desired, value);
        let change = self.access.effects && value.is_some() && !same && !original;
        let hint = if original {
            "Choose Restore to return to this window’s original backdrop."
        } else if same {
            "This window already uses the selected material."
        } else {
            [
                "Acrylic blurs the content behind the window.",
                "Mica uses a subtle tint from your desktop wallpaper.",
                "Mica Alt adds stronger contrast for tabbed windows.",
            ][self.option()]
        };
        unsafe {
            let _ = SetDlgItemTextW(h, HINT, &HSTRING::from(hint));
            let _ = SetDlgItemTextW(
                h,
                TRIAL,
                if keep {
                    w!("&Keep until close")
                } else {
                    w!("Try for &15 s")
                },
            );
        }
        for (id, enabled) in [
            (SAMPLE, self.access.effects && self.sample.is_some()),
            (TRIAL, change || keep),
            (RESTORE, current),
            (APPLY, change),
            (REFRESH, !current),
            (WINDOWS, !current),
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
                "Effects unavailable. Check Transparency effects, contrast themes or battery saver.",
            );
        } else if value.is_none() && !current && self.selected().is_some() {
            note(
                h,
                "No supported backdrop. Refresh the list or choose another window.",
            );
        }
        self.repaint();
    }
    fn repaint(&self) {
        for id in [APPLY, SAMPLE, PREVIEW, TRIAL] {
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
                let _ = PostMessageW(
                    Some(self.hwnd),
                    WM_NEXTDLGCTL,
                    WPARAM(child.0 as usize),
                    LPARAM(1),
                );
            }
        }
    }
    fn option(&self) -> usize {
        (FIRST..=LAST)
            .position(|id| unsafe { IsDlgButtonChecked(self.hwnd, id) == BST_CHECKED.0 })
            .unwrap_or(0)
    }
    fn move_light(&mut self) {
        let t = self.start.elapsed().as_secs_f64();
        self.light.select(t, self.option(), !self.access.animate);
        if !self.access.animate
            && let Some(sample) = &mut self.sample
        {
            sample.select(t, sample.clear, false);
            sample.interact(t, None, false, false);
        }
        self.animate(t);
    }
    fn moving(&self, t: f64) -> bool {
        self.light.moving(t) || self.sample.as_ref().is_some_and(|s| s.moving(t))
    }
    fn animate(&mut self, t: f64) {
        // Reuse the timer across rapid input. Repeated SetTimer calls reset
        // its deadline and can starve the animation while the mouse moves.
        if self.moving(t) && !unsafe { IsIconic(self.hwnd) }.as_bool() {
            if !self.animating {
                self.animating = unsafe { SetTimer(Some(self.hwnd), 1, 16, None) } != 0;
            }
            if self.animating {
                return;
            }
        }
        self.stop_animation();
        self.repaint();
    }
    fn stop_animation(&mut self) {
        if self.animating {
            self.animating = false;
            unsafe {
                let _ = KillTimer(Some(self.hwnd), 1);
            }
        }
    }
    fn name_sample(&self, clear: bool) {
        unsafe {
            let _ = SetDlgItemTextW(
                self.hwnd,
                SAMPLE,
                if clear {
                    w!("Clear glass sample")
                } else {
                    w!("Regular glass sample")
                },
            );
        }
    }
    fn toggle_sample(&mut self) {
        if self.access.effects
            && let Some(sample) = &mut self.sample
        {
            let now = self.start.elapsed().as_secs_f64();
            sample.select(now, !sample.clear, self.access.animate);
            let clear = sample.clear;
            self.name_sample(clear);
            self.animate(now);
        }
    }
    fn apply(&mut self, timed: bool) -> Result<(), String> {
        if self.probe && self.selected().is_none_or(|v| v.0.handle() != self.hwnd) {
            return Ok(());
        }
        if !self.probe {
            self.access = accessibility();
        }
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
            || (self.active.is_none() && backdrop::title(target.handle()) != *name)
        {
            return Err("The window changed. Refresh the list and select it again.".into());
        }
        let (label, value) = *MATERIALS.get(self.option()).ok_or("Choose a material.")?;
        let target = *target;
        if let Some(active) = &self.active {
            if target != active.change.target || active.change.applied == value {
                return Ok(());
            }
            if self.deadline.is_some_and(|d| Instant::now() >= d) {
                self.tick();
                return Ok(());
            }
        }
        self.begin_change(target, value, timed)?;
        if timed {
            self.update();
            self.tick();
            self.focus_control(TRIAL);
            return Ok(());
        }
        note(
            h,
            &format!(
                "{label} applied until close. Choose another material to compare, or Restore to finish."
            ),
        );
        self.update();
        self.focus_control(RESTORE);
        Ok(())
    }
    fn begin_change(&mut self, target: Target, value: i32, timed: bool) -> Result<(), String> {
        let previous = if let Some(active) = self.active.as_mut() {
            let old = active.change.original;
            let restored = active.restore()?;
            self.active = None;
            self.stop_trial();
            if restored != Restore::Write(old) {
                return Err("The window changed. No new material was applied.".into());
            }
            Some(old)
        } else {
            None
        };
        // Never start a timed request if we cannot schedule its restoration.
        if timed && unsafe { SetTimer(Some(self.hwnd), TRIAL_TIMER, 1000, None) } == 0 {
            return Err("Could not schedule automatic restoration. No change made.".into());
        }
        let request = Session::begin_checked(target, value, previous);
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
    fn validate_active(&mut self) -> bool {
        let Some(session) = &self.active else {
            return false;
        };
        match session.still_applied() {
            Ok(true) => true,
            Ok(false) => {
                if let Err(e) = self.undo() {
                    note(self.hwnd, &e);
                }
                false
            }
            Err(e) => {
                note(self.hwnd, &e);
                false
            }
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
                    "Restoring in {left} s. Choose Restore to finish now or select a different material to compare."
                ),
            );
        }
    }
    fn undo(&mut self) -> Result<(), String> {
        let focus = unsafe { GetFocus() };
        let move_focus = [TRIAL, RESTORE]
            .iter()
            .any(|id| unsafe { GetDlgItem(Some(self.hwnd), *id).ok() == Some(focus) });
        if self.deadline.is_some() {
            self.stop_trial();
        }
        if let Some(session) = self.active.as_mut() {
            let result = match session.restore() {
                Ok(r) => r,
                Err(e) => {
                    self.update();
                    return Err(e);
                }
            };
            self.active = None;
            note(
                self.hwnd,
                match result {
                    Restore::Write(_) => "Previous backdrop restored.",
                    Restore::Leave => "The app changed its own material. Left that change intact.",
                    Restore::Gone => "The selected window is no longer available.",
                },
            );
            self.update();
            if move_focus {
                self.focus_control(WINDOWS);
            }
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
                unsafe {
                    let _ = CheckRadioButton(h, FIRST, LAST, FIRST);
                    pointer::attach(h);
                }
                theme::refresh(h, self.access);
                self.refresh();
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
                PREVIEW..=EXIT_SHELL if !self.probe => launch_shell(h, (w.0 & 65535) as i32),
                SAMPLE => self.toggle_sample(),
                TRIAL
                    if self.deadline.is_some()
                        && self
                            .active
                            .as_ref()
                            .is_some_and(|s| s.change.applied == MATERIALS[self.option()].1) =>
                {
                    // A queued click can arrive before an overdue WM_TIMER.
                    self.tick();
                    if self.deadline.is_none() {
                        return 1;
                    }
                    if !self.validate_active() {
                        return 1;
                    }
                    let value = self.read_current();
                    if !self.can_keep(MATERIALS[self.option()].1, value) {
                        self.update();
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
                        self.update();
                        note(h, &e)
                    }
                }
                RESTORE => {
                    if let Err(e) = self.undo() {
                        note(h, &e)
                    }
                }
                REFRESH => self.refresh(),
                WINDOWS if (w.0 >> 16) as u32 == CBN_SELCHANGE => self.selection_changed(),
                FIRST..=LAST if (w.0 >> 16) == 0 => {
                    self.move_light();
                    self.update();
                }
                116 => open_settings(h, w!("ms-settings:personalization-colors")),
                117 => open_settings(h, w!("ms-settings:taskbar")),
                136 => open_settings(h, w!("ms-settings:personalization-background")),
                118 => open_settings(h, w!("ms-settings:personalization-start")),
                _ => return 0,
            },
            WM_TIMER if w.0 == 2 && self.probe => self.close(),
            WM_TIMER if w.0 == TRIAL_TIMER => self.tick(),
            WM_TIMER if w.0 == 1 => {
                if !self.moving(self.start.elapsed().as_secs_f64()) {
                    self.stop_animation();
                }
                self.repaint();
            }
            WM_ACTIVATE if w.0 & 65535 != 0 => {
                if self.active.is_some() {
                    self.validate_active();
                } else {
                    self.update();
                }
                return 0;
            }
            WM_DISPLAYCHANGE | WM_DPICHANGED | WM_SIZE => {
                if msg == WM_SIZE && w.0 == SIZE_MINIMIZED as usize {
                    self.stop_animation();
                } else {
                    self.animate(self.start.elapsed().as_secs_f64());
                }
                // PerMonitorV2 delegates layout and font changes to DefDlgProc.
                return 0;
            }
            WM_SETTINGCHANGE | WM_THEMECHANGED | WM_POWERBROADCAST | WM_DWMCOMPOSITIONCHANGED => {
                let was = self.access;
                self.access = accessibility();
                theme::refresh(h, self.access);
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

// Drive real Win32 button notifications with the dialog borrow released.
// This self-test never lists other windows or changes a global setting.
fn probe_controls(h: HWND) -> Result<(), String> {
    let t = Target::identify(h).ok_or("No test dialog")?;
    let original = t.read()?;
    let old = DIALOG.with(|c| {
        let mut state = c.borrow_mut();
        let d = state.as_mut().ok_or("No test state")?;
        if !d.probe || d.hwnd != h || d.targets.len() != 1 || d.selected().is_none_or(|v| v.0 != t)
        {
            return Err("Invalid probe scope");
        }
        let original = d.access;
        d.access = Access {
            effects: true,
            animate: false,
            dark: original.dark,
        };
        d.update();
        Ok(original)
    })?;
    let trial = || DIALOG.with(|c| c.borrow().as_ref().is_some_and(|d| d.deadline.is_some()));
    let click = |id| {
        message(h, id, BM_CLICK, 0);
    };
    let options = MATERIALS
        .iter()
        .enumerate()
        .filter(|(_, m)| m.1 != original)
        .collect::<Vec<_>>();
    for (i, (index, (_, desired))) in options.iter().cycle().take(12).enumerate() {
        let radio = FIRST + *index as i32;
        let before = t.read()?;
        click(radio);
        if message(h, radio, BM_GETCHECK, 0) != 1 || t.read()? != before {
            return Err("Radio selection changed the material prematurely".into());
        }
        let timed = i % 2 == 0;
        click(if timed { TRIAL } else { APPLY });
        if t.read()? != *desired || trial() != timed {
            return Err(format!("Native switch failed at {i}"));
        }
        if i == 0 {
            // A competing material is never an invitation to keep our trial.
            DIALOG.with(|c| {
                let state = c.borrow();
                let dialog = state.as_ref().unwrap();
                let other = options[1].1.1;
                if dialog.can_keep(other, Some(other))
                    || dialog.can_keep(*desired, Some(other))
                    || !dialog.can_keep(*desired, Some(*desired))
                {
                    return Err("Keep did not match the owned material".to_string());
                }
                Ok(())
            })?;
            click(TRIAL);
            if trial() || t.read()? != *desired {
                return Err("Keep failed".into());
            }
            // Many real windows rename themselves while a document is edited.
            unsafe { SetWindowTextW(h, w!("Changed document title")) }
                .map_err(|e| e.to_string())?;
        }
    }
    DIALOG.with(|c| {
        let state = c.borrow();
        let title = &state.as_ref().unwrap().targets[0].1;
        unsafe { SetWindowTextW(h, &HSTRING::from(title.as_str())) }.map_err(|e| e.to_string())
    })?;
    click(RESTORE);
    if trial() || t.read()? != original || t.owner() != 0 {
        return Err("Restore after comparison failed".into());
    }
    click(TRIAL);
    if !trial() {
        return Err("No trial to cancel".into());
    }
    click(RESTORE);
    if trial() || t.read()? != original || t.owner() != 0 {
        return Err("Trial cancellation failed".into());
    }
    DIALOG.with(|c| {
        let mut state = c.borrow_mut();
        let d = state.as_mut().unwrap();
        d.access = old;
        d.update();
    });
    Ok(())
}

unsafe extern "system" fn proc(h: HWND, msg: u32, w: WPARAM, l: LPARAM) -> isize {
    #[cfg(all(test, not(feature = "blood")))]
    if msg == WM_TIMER && w.0 == 3 && unsafe { IsWindowVisible(h).as_bool() } {
        proof::run_on_timer(h);
        return 1;
    }
    if msg == WM_TIMER
        && w.0 == 3
        && unsafe { IsWindowVisible(h).as_bool() }
        && DIALOG.with(|c| {
            c.try_borrow()
                .is_ok_and(|s| s.as_ref().is_some_and(|d| d.probe && d.hwnd == h))
        })
    {
        unsafe {
            let _ = KillTimer(Some(h), 3);
        }
        if let Err(error) = probe_controls(h) {
            let _ = writeln!(std::io::stdout(), "Trial probe failed: {error}");
            unsafe {
                let _ = EndDialog(h, 1);
            }
            return 1;
        }
    }
    if msg == WM_MEASUREITEM && w.0 == WINDOWS as usize && l.0 != 0 {
        // Windows measures the owner-drawn combo before WM_INITDIALOG.
        let item = unsafe { &mut *(l.0 as *mut windows::Win32::UI::Controls::MEASUREITEMSTRUCT) };
        item.itemHeight = theme::row_height(h);
        return 1;
    }
    if matches!(
        msg,
        WM_CTLCOLORDLG | WM_CTLCOLORSTATIC | WM_CTLCOLORBTN | WM_CTLCOLORLISTBOX
    ) && w.0 != 0
    {
        return DIALOG.with(|c| {
            c.try_borrow()
                .ok()
                .and_then(|d| d.as_ref().map(|d| d.access))
                .filter(|a| a.effects)
                .map_or(0, |access| {
                    theme::brush(windows::Win32::Graphics::Gdi::HDC(w.0 as _), access)
                })
        });
    }
    if msg == WM_NOTIFY && (FIRST..=LAST).contains(&(w.0 as i32)) && l.0 != 0 {
        use windows::Win32::UI::Controls::{CDRF_SKIPDEFAULT, NM_CUSTOMDRAW, NMCUSTOMDRAW, NMHDR};
        // NM_CUSTOMDRAW lends a NMCUSTOMDRAW for this common control call.
        let hdr = unsafe { &*(l.0 as *const NMHDR) };
        if hdr.code == NM_CUSTOMDRAW
            && hdr.idFrom == w.0
            && DIALOG.with(|cell| {
                cell.try_borrow().is_ok_and(|d| {
                    d.as_ref().is_some_and(|dialog| {
                        button::radio(unsafe { &*(l.0 as *const NMCUSTOMDRAW) }, dialog)
                    })
                })
            })
        {
            unsafe {
                SetWindowLongPtrW(
                    h,
                    WINDOW_LONG_PTR_INDEX(DWLP_MSGRESULT as i32),
                    CDRF_SKIPDEFAULT as isize,
                );
            }
            return 1;
        }
    }
    if msg == WM_DRAWITEM
        && matches!(w.0 as i32, 2 | WINDOWS | REFRESH | APPLY | RESTORE | 116..=120 | 125..=130 | 132 | 134 | 136)
        && l.0 != 0
    {
        // WM_DRAWITEM supplies a valid, borrowed DRAWITEMSTRUCT for this callback.
        let item = unsafe { &*(l.0 as *const DRAWITEMSTRUCT) };
        DIALOG.with(|cell| {
            let dialog = cell.try_borrow().ok();
            let dialog = dialog.as_deref().and_then(Option::as_ref);
            let access = dialog.map(|d| d.access).unwrap_or_default();
            if w.0 == WINDOWS as usize {
                theme::window_label(item, access);
            } else if matches!(w.0 as i32, 125..=127 | 132 | 134) {
                theme::heading(item, theme::Palette::resolve(access));
            } else {
                button::paint(item, dialog);
            }
        });
        return 1;
    }
    if msg == WM_GETMINMAXINFO && l.0 != 0 {
        return DIALOG.with(|cell| {
            let Ok(state) = cell.try_borrow() else {
                return 0;
            };
            if let Some(layout) = state.as_ref().and_then(|d| d.layout.as_ref()) {
                // WM_GETMINMAXINFO lends this pointer for the duration of the callback.
                unsafe { (*(l.0 as *mut MINMAXINFO)).ptMinTrackSize = layout.minimum(h) };
                return 1;
            }
            0
        });
    }
    if matches!(
        msg,
        WM_MOUSEWHEEL | WM_MOUSEHWHEEL | layout::REVEAL | WM_ENTERSIZEMOVE | WM_EXITSIZEMOVE
    ) || (matches!(msg, WM_HSCROLL | WM_VSCROLL) && l.0 == 0)
    {
        return DIALOG.with(|cell| {
            let Ok(state) = cell.try_borrow() else {
                return 0;
            };
            let Some(layout) = state.as_ref().and_then(|d| d.layout.as_ref()) else {
                return 0;
            };
            match msg {
                layout::REVEAL => {
                    layout.reveal_focus(h);
                    1
                }
                WM_ENTERSIZEMOVE | WM_EXITSIZEMOVE => {
                    layout.sizing(h, msg == WM_ENTERSIZEMOVE);
                    0
                }
                _ => layout.scroll(h, msg, w) as isize,
            }
        });
    }
    if matches!(msg, WM_INITDIALOG | WM_DPICHANGED | WM_DISPLAYCHANGE)
        || (msg == WM_SETTINGCHANGE && w.0 == SPI_SETWORKAREA.0 as usize)
    {
        if msg != WM_INITDIALOG {
            pointer::cancel_drag(h);
        }
        // Run after DefDlgProc has applied the suggested rect and updated fonts.
        unsafe {
            let _ = PostMessageW(Some(h), layout::REFLOW, WPARAM(0), LPARAM(0));
        }
    }
    if msg == WM_INITDIALOG || msg == layout::REFLOW {
        theme::size_combo(h);
    }
    if (msg == WM_SIZE && w.0 != SIZE_MINIMIZED as usize) || msg == layout::REFLOW {
        DIALOG.with(|cell| {
            if let Ok(state) = cell.try_borrow()
                && let Some(layout) = state.as_ref().and_then(|d| d.layout.as_ref())
            {
                if msg == layout::REFLOW {
                    layout.fit_work_area(h);
                }
                layout.arrange(h);
                if msg == layout::REFLOW {
                    layout.reveal_focus(h);
                }
            }
        });
    }
    DIALOG.with(|cell| {
        // Child controls may synchronously re-enter the dialog procedure.
        let Ok(mut state) = cell.try_borrow_mut() else {
            return 0;
        };
        if msg == WM_INITDIALOG {
            state.replace(Dialog {
                layout: layout::Layout::measure(h),
                hwnd: h,
                start: Instant::now(),
                animating: false,
                hovered: None,
                light: Light::default(),
                sample: button::lagoon(),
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
