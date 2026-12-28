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
    core::{Error, Interface, w},
};
use windows_numerics::{Vector2, Vector3};

// Keep context outside IErrorInfo. Calling another Win32/WinRT API during
// cleanup can otherwise discard the original failure before CI prints it.
#[derive(Debug)]
pub(super) struct Failure {
    stage: &'static str,
    cause: Error,
}
impl std::fmt::Display for Failure {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(
            f,
            "stage={} HRESULT=0x{:08X} {}",
            self.stage,
            self.cause.code().0,
            self.cause.message()
        )
    }
}
type Result<T> = std::result::Result<T, Failure>;
trait Stage<T> {
    fn at(self, stage: &'static str) -> Result<T>;
}
impl<T> Stage<T> for windows::core::Result<T> {
    fn at(self, stage: &'static str) -> Result<T> {
        self.map_err(|cause| Failure { stage, cause })
    }
}
fn failure(stage: &'static str) -> Failure {
    Failure {
        stage,
        cause: Error::from(E_FAIL),
    }
}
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
            return Err(failure("CreateRectRgn"));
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
            if shape.0.is_invalid() {
                return Err(failure("CreateRoundRectRgn"));
            }
            if CombineRgn(Some(self.0), Some(self.0), Some(shape.0), RGN_OR) == RGN_ERROR {
                return Err(failure("CombineRgn"));
            }
        }
        Ok(())
    }
    fn install(self, h: HWND) -> Result<()> {
        if unsafe { SetWindowRgn(h, Some(self.0), false) } == 0 {
            return Err(failure("SetWindowRgn"));
        }
        // Ownership of a successfully installed region transfers to Windows.
        std::mem::forget(self);
        Ok(())
    }
}

// Sprite clipping and the non-activating native window region must describe
// the same shape. Transform and validate once before sending either to the OS.
#[derive(Clone, Copy, Debug)]
struct Geometry {
    rect: [f32; 4],
    radius: f32,
    opacity: f32,
}
fn geometry(pane: Pane, scale: f32) -> Option<Geometry> {
    let r = pane.rect;
    if pane.opacity <= 0.01
        || scale <= 0.
        || r.w <= 0.
        || r.h <= 0.
        || ![r.x, r.y, r.w, r.h, pane.opacity, pane.radius, scale]
            .iter()
            .all(|u| u.is_finite())
    {
        return None;
    }
    let x = r.x * scale + 0.65;
    let y = r.y * scale + 0.65;
    let w = (r.w * scale - 1.3).max(1.);
    let h = (r.h * scale - 1.3).max(1.);
    if ![x, y, w, h].iter().all(|v| v.abs() < 8_388_608.) {
        return None;
    }
    Some(Geometry {
        rect: [x, y, w, h],
        radius: (pane.radius * scale - 0.65).max(0.).min(w.min(h) * 0.5),
        opacity: pane.opacity.min(1.),
    })
}

struct Layer {
    brush: CompositionEffectBrush,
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
            let instance = HINSTANCE(GetModuleHandleW(None).at("GetModuleHandleW")?.0);
            let name = w!("LiquidDroid.NativeBackdrop.v1");
            let cls = WNDCLASSW {
                lpfnWndProc: Some(passive),
                hInstance: instance,
                lpszClassName: name,
                ..Default::default()
            };
            if RegisterClassW(&cls) == 0 && GetLastError() != ERROR_CLASS_ALREADY_EXISTS {
                return Err(Failure {
                    stage: "RegisterClassW",
                    cause: Error::from_thread(),
                });
            }
            let host = Passive(
                CreateWindowExW(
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
                )
                .at("CreateWindowExW")?,
            );
            let on = 1i32;
            DwmSetWindowAttribute(
                host.0,
                DWMWA_USE_HOSTBACKDROPBRUSH,
                (&raw const on).cast(),
                size_of::<i32>() as u32,
            )
            .at("DwmSetWindowAttribute(DWMWA_USE_HOSTBACKDROPBRUSH)")?;
            let target = c
                .cast::<ICompositorDesktopInterop>()
                .at("QueryInterface(ICompositorDesktopInterop)")?
                .CreateDesktopWindowTarget(host.0, false)
                .at("CreateDesktopWindowTarget")?;
            let root = c.CreateContainerVisual().at("CreateContainerVisual")?;
            target.SetRoot(&root).at("DesktopWindowTarget.SetRoot")?;
            // Set the DWM attribute and attach the target before asking for
            // the host brush. Each target owns its own effect instance.
            let brush = effect::brush(c)?;
            Ok(Self {
                brush,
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
            self.root
                .SetSize(Vector2 {
                    X: w as f32,
                    Y: h as f32,
                })
                .at("ContainerVisual.SetSize")?;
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
                )
                .at("SetWindowPos")?;
                self.position = Some(pos);
            }
        }
        Ok(())
    }
    fn shape(&mut self, c: &Compositor, panes: &[Pane], scale: f32) -> Result<()> {
        if self.last == panes && self.scale == scale {
            return Ok(());
        }
        let clip = Region::new()?;
        let mut used = 0;
        for pane in panes {
            let Some(Geometry {
                rect: [x, y, w, h],
                radius,
                opacity,
            }) = geometry(*pane, scale)
            else {
                continue;
            };
            if used == self.children.len() {
                let face = c.CreateSpriteVisual().at("CreateSpriteVisual")?;
                let edge = c.CreateRectangleClip().at("CreateRectangleClip")?;
                face.SetClip(&edge).at("SpriteVisual.SetClip")?;
                face.SetBrush(&self.brush).at("SpriteVisual.SetBrush")?;
                self.root
                    .Children()
                    .at("ContainerVisual.Children")?
                    .InsertAtTop(&face)
                    .at("Children.InsertAtTop")?;
                self.children.push((face, edge));
            }
            let (sprite, edge) = &self.children[used];
            let rad = Vector2 {
                X: radius,
                Y: radius,
            };
            clip.extend([x, y, w, h], radius)?;
            edge.SetRight(w).at("RectangleClip.SetRight")?;
            edge.SetBottom(h).at("RectangleClip.SetBottom")?;
            edge.SetTopLeftRadius(rad)
                .at("RectangleClip.SetTopLeftRadius")?;
            edge.SetBottomLeftRadius(rad)
                .at("RectangleClip.SetBottomLeftRadius")?;
            edge.SetTopRightRadius(rad)
                .at("RectangleClip.SetTopRightRadius")?;
            edge.SetBottomRightRadius(rad)
                .at("RectangleClip.SetBottomRightRadius")?;
            sprite
                .SetOffset(Vector3 { X: x, Y: y, Z: 0. })
                .at("SpriteVisual.SetOffset")?;
            sprite
                .SetSize(Vector2 { X: w, Y: h })
                .at("SpriteVisual.SetSize")?;
            sprite.SetOpacity(opacity).at("SpriteVisual.SetOpacity")?;
            sprite.SetIsVisible(true).at("SpriteVisual.Show")?;
            used += 1;
        }
        for (sprite, _) in &self.children[used..] {
            sprite.SetIsVisible(false).at("SpriteVisual.Hide")?;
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
    compositor: Compositor,
    _queue: Option<Queue>,
}
impl Backdrops {
    pub fn new() -> Result<Self> {
        // DwmIsCompositionEnabled is manifest-dependent on Windows 8+.
        // Probe the APIs we actually use, even if the legacy query says false.
        let queue = if windows::System::DispatcherQueue::GetForCurrentThread().is_ok() {
            None
        } else {
            Some(Queue(unsafe {
                CreateDispatcherQueueController(DispatcherQueueOptions {
                    dwSize: size_of::<DispatcherQueueOptions>() as u32,
                    threadType: DQTYPE_THREAD_CURRENT,
                    apartmentType: DQTAT_COM_NONE,
                })
                .at("CreateDispatcherQueueController")?
            }))
        };
        let compositor = Compositor::new().at("Compositor.ActivateInstance")?;
        Ok(Self {
            layers: Default::default(),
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
        if !frame.panes.iter().any(|p| geometry(*p, scale).is_some()) {
            self.hide(i);
            return Ok(());
        }
        if self.layers[i].is_none() {
            self.layers[i] = Some(Layer::new(&self.compositor)?);
        }
        let layer = self.layers[i].as_mut().unwrap();
        layer.shape(&self.compositor, &frame.panes, scale)?;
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
        println!(
            "DwmIsCompositionEnabled (compatibility hint only) = {:?}",
            unsafe { DwmIsCompositionEnabled() }.map(|value| value.as_bool())
        );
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
        target.shape(&live.compositor, &panes, 1.25)?;
        assert_eq!(target.children.len(), 2);
        assert_eq!(
            target.children[0].0.Opacity().at("SpriteVisual.Opacity")?,
            0.86
        );
        target.shape(&live.compositor, &panes[1..], 1.5)?;
        assert!(
            !target.children[1]
                .0
                .IsVisible()
                .at("SpriteVisual.IsVisible")?
        );
        assert!(!unsafe { IsWindowVisible(hwnd) }.as_bool());
        drop(target);
        assert!(!unsafe { IsWindow(Some(hwnd)) }.as_bool());
        drop(live);
        Ok(())
    }
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED) }
        .at("RoInitialize(STA)")
        .unwrap();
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

#[cfg(test)]
#[test]
fn native_backdrop_creation_and_teardown_graph_and_masks() {
    // Deliberately shares the CI probe's filter. The graph and GDI inputs
    // must work even in a non-interactive runner without a DWM desktop.
    use crate::model::area;
    unsafe { RoInitialize(RO_INIT_SINGLETHREADED) }
        .at("RoInitialize(graph)")
        .unwrap();
    const CYCLES: usize = 512;
    effect::exercise_graph(CYCLES);
    unsafe {
        RoUninitialize();
    }
    for i in 0..CYCLES {
        let scale = [1., 1.25, 1.5, 1.75, 2., 2.5, 3.][i % 7];
        let motion = (i as f32 * 0.067).sin();
        let dx = 5. + motion * 4.;
        let dy = 11. + motion * 7.;
        let w = 118. + motion * 12.;
        let h = 40. + motion * 6.;
        let pane = Pane {
            rect: area(dx, dy, w, h),
            radius: h / 2.,
            opacity: 0.5 + motion * 0.45,
        };
        let spare = Pane {
            rect: area(dx + w + 18., dy, h, h),
            ..pane
        };
        let region = Region::new().unwrap();
        for part in [pane, spare] {
            let g = geometry(part, scale).unwrap();
            assert!(g.radius > 0. && g.radius <= g.rect[2].min(g.rect[3]) / 2.);
            assert_eq!(g.opacity, part.opacity);
            region.extend(g.rect, g.radius).unwrap();
        }
        let inside = |x: f32, y: f32| unsafe {
            PtInRegion(
                region.0,
                (x * scale).round() as i32,
                (y * scale).round() as i32,
            )
            .as_bool()
        };
        assert!(inside(dx + w / 2., dy + h / 2.));
        assert!(inside(dx + w + 18. + h / 2., dy + h / 2.));
        assert!(!inside(dx + w + 9., dy + h / 2.));
        assert!(!inside(dx, dy));
        assert!(!inside(dx + w / 2., dy + h + 4.));
        assert!(
            geometry(
                Pane {
                    opacity: 0.,
                    ..pane
                },
                scale
            )
            .is_none()
        );
        assert!(geometry(pane, f32::NAN).is_none());
        assert!(
            geometry(
                Pane {
                    rect: area(0., 0., -1., h),
                    ..pane
                },
                scale
            )
            .is_none()
        );
    }
    println!(
        "Passed {CYCLES} COM Gaussian graph lifetimes and {CYCLES} two-lens GDI masks at 7 scales (no desktop required)."
    );
}
