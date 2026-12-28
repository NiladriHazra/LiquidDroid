//! Three independent top-level layered windows. Only redraw a surface on damage.
use super::system::wide;
use crate::{
    model::{Area, BAR, Surface},
    paint::Frame,
};
use std::{mem::size_of, path::Path, ptr};
use windows::{
    Win32::{
        Foundation::*,
        Graphics::Gdi::*,
        System::LibraryLoader::GetModuleHandleW,
        UI::{HiDpi::*, Shell::*, WindowsAndMessaging::*},
    },
    core::{PCWSTR, Result, w},
};

pub const APPBAR: u32 = WM_APP + 1;
pub const POSITION: u32 = WM_APP + 2;
pub const FULLSCREEN: u32 = WM_APP + 3;
pub const DISMISS: u32 = WM_APP + 4;
pub const QUIT: u32 = WM_APP + 5;
pub const PICTURE_CHANGED: u32 = WM_APP + 6;
pub const EXPLORER: u32 = WM_APP + 7;
pub const ACCESS: u32 = WM_APP + 8;
pub const LOST: u32 = WM_APP + 9;
thread_local! {static CREATED:u32=unsafe{RegisterWindowMessageW(w!("TaskbarCreated"))};}
const CLASS: PCWSTR = w!("LiquidDroid.Desktop.Surface.v1");
unsafe extern "system" fn proc(h: HWND, msg: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    // Synchronous callbacks never borrow the model. Queue messages for the outer event loop.
    unsafe {
        let event = match msg {
            WM_CLOSE => QUIT,
            m if m != 0 && CREATED.with(|n| *n == m) => EXPLORER,
            WM_CAPTURECHANGED | WM_CANCELMODE => LOST,
            WM_SETTINGCHANGE if w.0 == SPI_SETWORKAREA.0 as usize => POSITION,
            WM_SETTINGCHANGE if w.0 == SPI_SETDESKWALLPAPER.0 as usize => PICTURE_CHANGED,
            WM_THEMECHANGED
            | WM_DWMCOMPOSITIONCHANGED
            | WM_POWERBROADCAST
            | WM_DWMCOLORIZATIONCOLORCHANGED
            | WM_SETTINGCHANGE => ACCESS,
            WM_DPICHANGED | WM_DISPLAYCHANGE => POSITION,
            WM_TIMECHANGE => super::events::SCENE,
            WM_ACTIVATE if w.0 & 65535 == WA_INACTIVE as usize => DISMISS,
            APPBAR if w.0 as u32 == ABN_POSCHANGED => POSITION,
            APPBAR if w.0 as u32 == ABN_FULLSCREENAPP => FULLSCREEN,
            _ => return DefWindowProcW(h, msg, w, l),
        };
        let _ = PostMessageW(Some(h), event, WPARAM(0), LPARAM(0));
        match msg {
            WM_POWERBROADCAST => LRESULT(1),
            WM_CANCELMODE => DefWindowProcW(h, msg, w, l),
            _ => LRESULT(0),
        }
    }
}
struct Buffer {
    dc: HDC,
    bitmap: HBITMAP,
    old: HGDIOBJ,
    data: *mut u8,
    size: SIZE,
}
impl Buffer {
    fn new(size: SIZE) -> Result<Self> {
        unsafe {
            let info = BITMAPINFO {
                bmiHeader: BITMAPINFOHEADER {
                    biSize: size_of::<BITMAPINFOHEADER>() as u32,
                    biWidth: size.cx,
                    biHeight: -size.cy,
                    biPlanes: 1,
                    biBitCount: 32,
                    biCompression: BI_RGB.0,
                    ..Default::default()
                },
                ..Default::default()
            };
            let mut data = ptr::null_mut();
            let bitmap = CreateDIBSection(None, &info, DIB_RGB_COLORS, &mut data, None, 0)?;
            let dc = CreateCompatibleDC(None);
            if dc.is_invalid() || data.is_null() {
                let _ = DeleteObject(bitmap.into());
                if !dc.is_invalid() {
                    let _ = DeleteDC(dc);
                }
                return Err(windows::core::Error::from(E_FAIL));
            }
            let old = SelectObject(dc, bitmap.into());
            Ok(Self {
                dc,
                bitmap,
                old,
                data: data.cast(),
                size,
            })
        }
    }
    fn present(&mut self, h: HWND, frame: &Frame, point: POINT) -> Result<()> {
        let rgba = frame.pixels.data();
        let len = self.size.cx as usize * self.size.cy as usize * 4;
        assert_eq!(len, rgba.len());
        // A top-down 32-bit DIB stores premultiplied BGRA. No scanline padding at this depth.
        unsafe {
            let buf = std::slice::from_raw_parts_mut(self.data, len);
            for (dst, src) in buf
                .as_chunks_mut::<4>()
                .0
                .iter_mut()
                .zip(rgba.as_chunks::<4>().0.iter())
            {
                dst.copy_from_slice(&[src[2], src[1], src[0], src[3]]);
            }
            let blend = BLENDFUNCTION {
                BlendOp: AC_SRC_OVER as u8,
                BlendFlags: 0,
                SourceConstantAlpha: 255,
                AlphaFormat: AC_SRC_ALPHA as u8,
            };
            UpdateLayeredWindow(
                h,
                None,
                Some(&point),
                Some(&self.size),
                Some(self.dc),
                Some(&POINT::default()),
                COLORREF(0),
                Some(&blend),
                ULW_ALPHA,
            )
        }
    }
}
impl Drop for Buffer {
    fn drop(&mut self) {
        unsafe {
            let _ = SelectObject(self.dc, self.old);
            let _ = DeleteObject(self.bitmap.into());
            let _ = DeleteDC(self.dc);
        }
    }
}

pub struct Windows {
    pub handles: [HWND; 3],
    pub origin: POINT,
    pub scale: f32,
    buffers: [Option<Buffer>; 3],
    appbar: APPBARDATA,
    registered: bool,
    committed: Option<RECT>,
    monitor: HMONITOR,
    pub screen: RECT,
    pub hz: u32,
}
impl Windows {
    pub fn new() -> Result<Self> {
        unsafe {
            let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
            let instance = HINSTANCE(GetModuleHandleW(None)?.0);
            let cls = WNDCLASSW {
                lpfnWndProc: Some(proc),
                hInstance: instance,
                hCursor: LoadCursorW(None, IDC_ARROW)?,
                lpszClassName: CLASS,
                ..Default::default()
            };
            if RegisterClassW(&cls) == 0 {
                return Err(windows::core::Error::from_thread());
            }
            let mut win = Self {
                handles: [HWND::default(); 3],
                buffers: [None, None, None],
                appbar: APPBARDATA::default(),
                origin: POINT::default(),
                scale: 1.,
                registered: false,
                committed: None,
                screen: RECT::default(),
                hz: 60,
                monitor: MonitorFromPoint(POINT::default(), MONITOR_DEFAULTTOPRIMARY),
            };
            for (i, title) in ["LiquidDroid menu", "LiquidDroid Dock", "LiquidDroid"]
                .iter()
                .enumerate()
            {
                let name = wide(Path::new(title));
                let mut style = WS_EX_LAYERED | WS_EX_TOPMOST | WS_EX_TOOLWINDOW;
                if i != 2 {
                    style |= WS_EX_NOACTIVATE;
                }
                win.handles[i] = CreateWindowExW(
                    style,
                    CLASS,
                    PCWSTR(name.as_ptr()),
                    WS_POPUP,
                    0,
                    0,
                    1,
                    1,
                    None,
                    None,
                    Some(instance),
                    None,
                )?;
            }
            win.appbar = APPBARDATA {
                cbSize: size_of::<APPBARDATA>() as u32,
                hWnd: win.handles[0],
                uCallbackMessage: APPBAR,
                uEdge: ABE_TOP,
                ..Default::default()
            };
            Ok(win)
        }
    }
    pub fn reattach(&mut self) {
        self.registered = false;
        self.committed = None;
    }
    pub fn select_pointer_screen(&mut self) {
        let mut pt = POINT::default();
        unsafe {
            if GetCursorPos(&mut pt).is_ok() {
                self.detach();
                self.monitor = MonitorFromPoint(pt, MONITOR_DEFAULTTOPRIMARY);
            }
        }
    }
    fn detach(&mut self) {
        if self.registered {
            unsafe {
                SHAppBarMessage(ABM_REMOVE, &raw mut self.appbar);
            }
            self.registered = false;
            self.committed = None;
        }
    }
    pub fn layout(&mut self, desktop: bool) -> Result<(f32, f32)> {
        // Recompute from the monitor's signed virtual-screen coordinates, never
        // from the previous appbar position. This also handles an unplugged display.
        unsafe {
            if !desktop {
                self.detach();
            }
            let mut info = MONITORINFO {
                cbSize: size_of::<MONITORINFO>() as u32,
                ..Default::default()
            };
            if !GetMonitorInfoW(self.monitor, &raw mut info).as_bool() {
                self.detach();
                self.monitor = MonitorFromPoint(POINT::default(), MONITOR_DEFAULTTOPRIMARY);
                if !GetMonitorInfoW(self.monitor, &raw mut info).as_bool() {
                    return Err(windows::core::Error::from_thread());
                }
            }
            self.screen = info.rcMonitor;
            let mut display = MONITORINFOEXW::default();
            display.monitorInfo.cbSize = size_of::<MONITORINFOEXW>() as u32;
            let mut mode = DEVMODEW {
                dmSize: size_of::<DEVMODEW>() as u16,
                ..Default::default()
            };
            self.hz = if GetMonitorInfoW(self.monitor, &raw mut display.monitorInfo).as_bool()
                && EnumDisplaySettingsW(
                    PCWSTR(display.szDevice.as_ptr()),
                    ENUM_CURRENT_SETTINGS,
                    &raw mut mode,
                )
                .as_bool()
                && (24..=500).contains(&mode.dmDisplayFrequency)
            {
                mode.dmDisplayFrequency
            } else {
                60
            };
            let mut work = info.rcWork;
            let (mut xdpi, mut ydpi) = (96, 96);
            if GetDpiForMonitor(self.monitor, MDT_EFFECTIVE_DPI, &mut xdpi, &mut ydpi).is_err() {
                xdpi = GetDpiForWindow(self.handles[0]).max(96);
            }
            let width = (work.right - work.left).max(1);
            let height = (work.bottom - work.top).max(1)
                + if self.registered {
                    self.appbar.rc.bottom - self.appbar.rc.top
                } else {
                    0
                };
            self.scale = (xdpi as f32 / 96.)
                .min(width as f32 / 740.)
                .min(height as f32 / 600.);
            if self.scale < 0.45 {
                return Err(windows::core::Error::from(E_FAIL));
            }
            if desktop {
                if !self.registered {
                    self.registered = SHAppBarMessage(ABM_NEW, &raw mut self.appbar) != 0;
                    if !self.registered {
                        return Err(windows::core::Error::from(E_FAIL));
                    }
                }
                let bar_height = (self.scale * BAR).round() as i32;
                self.appbar.rc = RECT {
                    bottom: self.screen.top + bar_height,
                    ..self.screen
                };
                SHAppBarMessage(ABM_QUERYPOS, &raw mut self.appbar);
                self.appbar.rc.bottom = self.appbar.rc.top + bar_height;
                let candidate = self.appbar.rc;
                if self.committed != Some(candidate) {
                    SHAppBarMessage(ABM_SETPOS, &raw mut self.appbar);
                    self.committed = Some(self.appbar.rc);
                }
                work.top = self.appbar.rc.top;
                work.left = self.appbar.rc.left;
                work.right = self.appbar.rc.right;
            } else {
                self.committed = None;
            }
            self.origin = POINT {
                x: work.left,
                y: work.top,
            };
            let w = (work.right - work.left) as f32 / self.scale;
            let h = (work.bottom - work.top) as f32 / self.scale;
            if w < 560. || h < 510. {
                return Err(windows::core::Error::from(E_FAIL));
            }
            Ok((w, h))
        }
    }
    pub fn pop(&self) -> HWND {
        self.handles[2]
    }
    pub fn hide(&self, i: usize) {
        unsafe {
            let _ = ShowWindow(self.handles[i], SW_HIDE);
        }
    }
    pub fn point(&self, b: Area) -> POINT {
        POINT {
            x: self.origin.x + (b.x * self.scale).round() as i32,
            y: self.origin.y + (b.y * self.scale).round() as i32,
        }
    }
    pub fn present(&mut self, s: Surface, b: Area, frame: &Frame, focus: bool) -> Result<()> {
        let i = s as usize;
        let h = self.handles[i];
        let size = SIZE {
            cx: frame.pixels.width() as i32,
            cy: frame.pixels.height() as i32,
        };
        if self.buffers[i].as_ref().is_none_or(|v| v.size != size) {
            self.buffers[i] = Some(Buffer::new(size)?);
        }
        let pos = self.point(b);
        self.buffers[i].as_mut().unwrap().present(h, frame, pos)?;
        unsafe {
            if !IsWindowVisible(h).as_bool() || focus {
                SetWindowPos(
                    h,
                    Some(HWND_TOPMOST),
                    0,
                    0,
                    0,
                    0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW,
                )?;
            }
            if focus {
                let _ = SetForegroundWindow(h);
            }
        }
        Ok(())
    }
}
impl Drop for Windows {
    fn drop(&mut self) {
        unsafe {
            if self.registered {
                SHAppBarMessage(ABM_REMOVE, &raw mut self.appbar);
            }
            for h in self.handles {
                if !h.is_invalid() {
                    let _ = DestroyWindow(h);
                }
            }
        }
    }
}
