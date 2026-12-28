//! The native host owns one passive, clipped composition target behind each
//! active layered window. Only DWM can sample the scene under these windows.
//! The target and its controller are created, updated and destroyed on the STA.
mod effect;
use crate::paint::{Frame, Pane};
use std::mem::size_of;
use windows::{
    System::DispatcherQueueController,
    UI::Composition::{
        CompositionEffectBrush, Compositor, ContainerVisual, Desktop::DesktopWindowTarget,
        RectangleClip, SpriteVisual,
    },
    Win32::{
        Foundation::*,
        Graphics::{Dwm::*, Gdi::*},
        System::{
            LibraryLoader::GetModuleHandleW,
            WinRT::{Composition::ICompositorDesktopInterop, *},
        },
        UI::WindowsAndMessaging::*,
    },
    core::{Error, Interface, Result, w},
};
use windows_numerics::{Vector2, Vector3};

struct Queue(DispatcherQueueController);
impl Drop for Queue {
    fn drop(&mut self) {
        // Windows requires the owning thread to continue pumping messages
        // until the asynchronous shutdown has completed.
        let Ok(stop) = self.0.ShutdownQueueAsync() else {
            return;
        };
        let mut quit = None;
        unsafe {
            let mut msg = MSG::default();
            while stop.Status().is_ok_and(|s| s.0 == 0) {
                if PeekMessageW(&mut msg, None, 0, 0, PM_REMOVE).as_bool() {
                    if msg.message == WM_QUIT {
                        quit = Some(msg.wParam.0 as i32);
                        continue;
                    }
                    let _ = TranslateMessage(&msg);
                    DispatchMessageW(&msg);
                } else {
                    MsgWaitForMultipleObjectsEx(None, 10, QS_ALLINPUT, MWMO_INPUTAVAILABLE);
                }
            }
            if let Some(code) = quit {
                PostQuitMessage(code);
            }
        }
    }
}
struct Passive(HWND);
impl Drop for Passive {
    fn drop(&mut self) {
        unsafe {
            let _ = DestroyWindow(self.0);
        }
    }
}
unsafe extern "system" fn passive(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    match m {
        WM_NCHITTEST => LRESULT(HTTRANSPARENT as isize),
        WM_MOUSEACTIVATE => LRESULT(MA_NOACTIVATE as isize),
        WM_CLOSE => LRESULT(0),
        _ => unsafe { DefWindowProcW(h, m, w, l) },
    }
}

struct Region(HRGN);
impl Drop for Region {
    fn drop(&mut self) {
        unsafe {
            let _ = DeleteObject(self.0.into());
        }
    }
}
impl Region {
    fn new() -> Result<Self> {
        let region = unsafe { CreateRectRgn(0, 0, 0, 0) };
        if region.is_invalid() {
            return Err(Error::from(E_FAIL));
        }
        Ok(Self(region))
    }
    fn extend(&self, rect: [f32; 4], radius: f32) -> Result<()> {
        let [x, y, w, h] = rect;
        let d = (radius * 2.).round() as i32;
        unsafe {
            let shape = Self(CreateRoundRectRgn(
                x.round() as i32,
                y.round() as i32,
                (x + w).round() as i32 + 1,
                (y + h).round() as i32 + 1,
                d,
                d,
            ));
            if shape.0.is_invalid()
                || CombineRgn(Some(self.0), Some(self.0), Some(shape.0), RGN_OR) == RGN_ERROR
            {
                return Err(Error::from(E_FAIL));
            }
        }
        Ok(())
    }
    fn install(self, h: HWND) -> Result<()> {
        if unsafe { SetWindowRgn(h, Some(self.0), false) } == 0 {
            return Err(Error::from(E_FAIL));
        }
        // Ownership of a successfully installed region transfers to Windows.
        std::mem::forget(self);
        Ok(())
    }
}

struct Layer {
    target: DesktopWindowTarget,
    root: ContainerVisual,
    children: Vec<(SpriteVisual, RectangleClip)>,
    host: Passive,
    last: Vec<Pane>,
    scale: f32,
    position: Option<(POINT, i32, i32)>,
}
impl Layer {
    fn new(c: &Compositor) -> Result<Self> {
        unsafe {
            let instance = HINSTANCE(GetModuleHandleW(None)?.0);
            let name = w!("LiquidDroid.NativeBackdrop.v1");
            let cls = WNDCLASSW {
                lpfnWndProc: Some(passive),
                hInstance: instance,
                lpszClassName: name,
                ..Default::default()
            };
            if RegisterClassW(&cls) == 0 && GetLastError() != ERROR_CLASS_ALREADY_EXISTS {
                return Err(Error::from_thread());
            }
            let host = Passive(CreateWindowExW(
                WS_EX_NOACTIVATE
                    | WS_EX_TOOLWINDOW
                    | WS_EX_TOPMOST
                    | WS_EX_NOREDIRECTIONBITMAP
                    | WS_EX_TRANSPARENT,
                name,
                w!(""),
                WS_POPUP,
                0,
                0,
                1,
                1,
                None,
                None,
                Some(instance),
                None,
            )?);
            let on = 1i32;
            DwmSetWindowAttribute(
                host.0,
                DWMWA_USE_HOSTBACKDROPBRUSH,
                (&raw const on).cast(),
                size_of::<i32>() as u32,
            )?;
            let target = c
                .cast::<ICompositorDesktopInterop>()?
                .CreateDesktopWindowTarget(host.0, false)?;
            let root = c.CreateContainerVisual()?;
            target.SetRoot(&root)?;
            Ok(Self {
                target,
                root,
                host,
                children: Vec::new(),
                last: Vec::new(),
                scale: 0.,
                position: None,
            })
        }
    }
    fn hide(&mut self) {
        if self.position.take().is_some() {
            unsafe {
                let _ = ShowWindow(self.host.0, SW_HIDE);
            }
        }
    }
    fn place(&mut self, above: HWND, at: POINT, frame: &Frame) -> Result<()> {
        let w = frame.pixels.width() as i32;
        let h = frame.pixels.height() as i32;
        let pos = (at, w, h);
        if self.position != Some(pos) {
            self.root.SetSize(Vector2 {
                X: w as f32,
                Y: h as f32,
            })?;
        }
        unsafe {
            if self.position != Some(pos) || GetWindow(above, GW_HWNDNEXT).ok() != Some(self.host.0)
            {
                SetWindowPos(
                    self.host.0,
                    Some(above),
                    at.x,
                    at.y,
                    w,
                    h,
                    SWP_NOACTIVATE | SWP_SHOWWINDOW,
                )?;
                self.position = Some(pos);
            }
        }
        Ok(())
    }
    fn shape(
        &mut self,
        c: &Compositor,
        brush: &CompositionEffectBrush,
        panes: &[Pane],
        scale: f32,
    ) -> Result<()> {
        if self.last == panes && self.scale == scale {
            return Ok(());
        }
        let clip = Region::new()?;
        let mut used = 0;
        for pane in panes {
            if pane.opacity <= 0.01 {
                continue;
            }
            if used == self.children.len() {
                let face = c.CreateSpriteVisual()?;
                let edge = c.CreateRectangleClip()?;
                face.SetClip(&edge)?;
                face.SetBrush(brush)?;
                self.root.Children()?.InsertAtTop(&face)?;
                self.children.push((face, edge));
            }
            let (sprite, edge) = &self.children[used];
            let r = pane.rect;
            let x = r.x * scale + 0.65;
            let y = r.y * scale + 0.65;
            let w = (r.w * scale - 1.3).max(1.);
            let h = (r.h * scale - 1.3).max(1.);
            let radius = (pane.radius * scale - 0.65).max(0.).min(w.min(h) * 0.5);
            let rad = Vector2 {
                X: radius,
                Y: radius,
            };
            clip.extend([x, y, w, h], radius)?;
            edge.SetRight(w)?;
            edge.SetBottom(h)?;
            edge.SetTopLeftRadius(rad)?;
            edge.SetBottomLeftRadius(rad)?;
            edge.SetTopRightRadius(rad)?;
            edge.SetBottomRightRadius(rad)?;
            sprite.SetOffset(Vector3 { X: x, Y: y, Z: 0. })?;
            sprite.SetSize(Vector2 { X: w, Y: h })?;
            sprite.SetOpacity(pane.opacity)?;
            sprite.SetIsVisible(true)?;
            used += 1;
        }
        for (sprite, _) in &self.children[used..] {
            sprite.SetIsVisible(false)?;
        }
        clip.install(self.host.0)?;
        self.last.clear();
        self.last.extend_from_slice(panes);
        self.scale = scale;
        Ok(())
    }
}
impl Drop for Layer {
    fn drop(&mut self) {
        self.hide();
        let _ = self.root.Children().and_then(|v| v.RemoveAll());
        let _ = self.target.Close();
    }
}

pub struct Backdrops {
    // Teardown order matters. Targets and compositor must precede their queue.
    layers: [Option<Layer>; 3],
    brush: CompositionEffectBrush,
    compositor: Compositor,
    _queue: Option<Queue>,
}
impl Backdrops {
    pub fn new() -> Result<Self> {
        if !unsafe { DwmIsCompositionEnabled()? }.as_bool() {
            return Err(Error::from(E_FAIL));
        }
        let queue = if windows::System::DispatcherQueue::GetForCurrentThread().is_ok() {
            None
        } else {
            Some(Queue(unsafe {
                CreateDispatcherQueueController(DispatcherQueueOptions {
                    dwSize: size_of::<DispatcherQueueOptions>() as u32,
                    threadType: DQTYPE_THREAD_CURRENT,
                    apartmentType: DQTAT_COM_NONE,
                })?
            }))
        };
        let compositor = Compositor::new()?;
        let brush = effect::brush(&compositor)?;
        Ok(Self {
            layers: Default::default(),
            brush,
            compositor,
            _queue: queue,
        })
    }
    pub fn hide(&mut self, i: usize) {
        if let Some(layer) = &mut self.layers[i] {
            layer.hide();
        }
    }
    pub fn present(
        &mut self,
        i: usize,
        above: HWND,
        pos: POINT,
        frame: &Frame,
        scale: f32,
    ) -> Result<()> {
        if !frame.panes.iter().any(|p| p.opacity > 0.01) {
            self.hide(i);
            return Ok(());
        }
        if self.layers[i].is_none() {
            self.layers[i] = Some(Layer::new(&self.compositor)?);
        }
        let layer = self.layers[i].as_mut().unwrap();
        layer.shape(&self.compositor, &self.brush, &frame.panes, scale)?;
        layer.place(above, pos, frame)
    }
}

#[cfg(test)]
#[test]
fn native_backdrop_creation_and_teardown() {
    // No appbar, focus, screen capture or visible window. An ordinary headless
    // CI session may not offer DWM. Opt in to fail hard on a capable desktop.
    use crate::model::area;
    fn probe() -> Result<()> {
        let live = Backdrops::new()?;
        let mut target = Layer::new(&live.compositor)?;
        let hwnd = target.host.0;
        let panes = [
            Pane {
                rect: area(4., 4., 115., 38.),
                radius: 19.,
                opacity: 0.86,
            },
            Pane {
                rect: area(4., 54., 115., 38.),
                radius: 19.,
                opacity: 1.,
            },
        ];
        target.shape(&live.compositor, &live.brush, &panes, 1.25)?;
        assert_eq!(target.children.len(), 2);
        assert_eq!(target.children[0].0.Opacity()?, 0.86);
        target.shape(&live.compositor, &live.brush, &panes[1..], 1.5)?;
        assert!(!target.children[1].0.IsVisible()?);
        assert!(!unsafe { IsWindowVisible(hwnd) }.as_bool());
        drop(target);
        assert!(!unsafe { IsWindow(Some(hwnd)) }.as_bool());
        drop(live);
        Ok(())
    }
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED) }.unwrap();
    let result = probe();
    unsafe {
        RoUninitialize();
    }
    match result {
        Ok(()) => {
            println!("Native host brush, Gaussian blur, target, clips and teardown succeeded.")
        }
        Err(err) if std::env::var_os("LIQUIDDROID_REQUIRE_COMPOSITION").is_none() => {
            eprintln!("Compositor unavailable on this session, layered fallback only: {err}")
        }
        Err(err) => panic!("Native composition required: {err}"),
    }
}
