//! Hosted, fixture-only compositor proof. Never attaches to a window or a
//! monitor. The capture item represents a new, isolated Visual containing
//! only a supplied fixture, synthetic controls and app-owned drawing surfaces.
//! There is no window fallback, HostBackdropBrush, picker or global input.
use super::*;
use crate::surface::{Cx, Place, Surface};
use smooth_compose::{Backdrop, GlassStyle, material::Finish, parts::Lens};
use smooth_motion::Motion;
use std::fmt::Write;
use std::path::Path;
use windows::Graphics::Capture::*;
use windows::Graphics::DirectX::{Direct3D11::IDirect3DDevice, DirectXPixelFormat};
use windows::Win32::Foundation::{E_FAIL, E_INVALIDARG};
use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::Common::DXGI_FORMAT_B8G8R8A8_UNORM;
use windows::Win32::System::WinRT::Direct3D11::{
    CreateDirect3D11DeviceFromDXGIDevice, IDirect3DDxgiInterfaceAccess,
};
use windows::Win32::UI::WindowsAndMessaging::{DispatchMessageW, MSG, PM_REMOVE, PeekMessageW};
use windows::core::*;
use windows_numerics::Vector2;

const W: u32 = 464;
const H: u32 = 552;

struct Readback {
    width: u32,
    height: u32,
    ctx: ID3D11DeviceContext,
    staging: ID3D11Texture2D,
}

impl Readback {
    fn new(device: &ID3D11Device, width: u32, height: u32) -> Result<Self> {
        let mut tex = None;
        let desc = D3D11_TEXTURE2D_DESC {
            Width: width,
            Height: height,
            MipLevels: 1,
            ArraySize: 1,
            Format: DXGI_FORMAT_B8G8R8A8_UNORM,
            Usage: D3D11_USAGE_STAGING,
            CPUAccessFlags: D3D11_CPU_ACCESS_READ.0 as u32,
            SampleDesc: windows::Win32::Graphics::Dxgi::Common::DXGI_SAMPLE_DESC {
                Count: 1,
                Quality: 0,
            },
            ..Default::default()
        };
        unsafe {
            device.CreateTexture2D(&desc, None, Some(&mut tex))?;
            Ok(Self {
                width,
                height,
                ctx: device.GetImmediateContext()?,
                staging: tex.ok_or_else(Error::empty)?,
            })
        }
    }
    fn read(&self, frame: &Direct3D11CaptureFrame) -> Result<Pixels> {
        let (w, h) = (self.width, self.height);
        let size = frame.ContentSize()?;
        if size.Width != w as i32 || size.Height != h as i32 {
            return Err(E_INVALIDARG.into());
        }
        let api = frame.Surface()?.cast::<IDirect3DDxgiInterfaceAccess>()?;
        let mut bgra = Vec::with_capacity((w * h * 4) as usize);
        unsafe {
            let tex: ID3D11Texture2D = api.GetInterface()?;
            let mut desc = D3D11_TEXTURE2D_DESC::default();
            tex.GetDesc(&mut desc);
            if desc.Width != w || desc.Height != h || desc.Format != DXGI_FORMAT_B8G8R8A8_UNORM {
                return Err(E_INVALIDARG.into());
            }
            self.ctx.CopyResource(&self.staging, &tex);
            let mut map = D3D11_MAPPED_SUBRESOURCE::default();
            self.ctx
                .Map(&self.staging, 0, D3D11_MAP_READ, 0, Some(&mut map))?;
            // Staging is the exact width, height and pixel format checked
            // above. Row padding belongs to the driver and is never saved.
            if map.pData.is_null() || map.RowPitch < w * 4 {
                self.ctx.Unmap(&self.staging, 0);
                return Err(E_FAIL.into());
            }
            for y in 0..h as usize {
                let row = map.pData.cast::<u8>().add(y * map.RowPitch as usize);
                bgra.extend_from_slice(std::slice::from_raw_parts(row, (w * 4) as usize));
            }
            self.ctx.Unmap(&self.staging, 0);
        }
        Ok(Pixels { w, h, bgra })
    }
}

struct Probe<'a> {
    stage: &'static str,
    folder: &'a Path,
    log: String,
}

#[path = "bar_proof.rs"]
mod bar;
#[path = "sheet_proof.rs"]
mod sheet;

impl Probe<'_> {
    fn start(
        &mut self,
        gfx: &Rc<Gfx>,
        root: &windows::UI::Composition::ContainerVisual,
        w: u32,
        h: u32,
    ) -> Result<(GraphicsCaptureSession, Direct3D11CaptureFramePool, Readback)> {
        self.stage = "GraphicsCaptureSession.IsSupported";
        if !GraphicsCaptureSession::IsSupported()? {
            return Err(E_FAIL.into());
        }
        self.stage = "CreateFromVisual";
        let item = GraphicsCaptureItem::CreateFromVisual(root)?;
        let size = item.Size()?;
        if size.Width != w as i32 || size.Height != h as i32 {
            return Err(E_INVALIDARG.into());
        }
        self.stage = "D3D11 readback";
        let device = gfx.test_device();
        let copy = Readback::new(&device, w, h)?;
        let dxgi = device.cast::<windows::Win32::Graphics::Dxgi::IDXGIDevice>()?;
        let d: IDirect3DDevice = unsafe { CreateDirect3D11DeviceFromDXGIDevice(&dxgi)? }.cast()?;
        self.stage = "CreateFreeThreaded";
        let pool = Direct3D11CaptureFramePool::CreateFreeThreaded(
            &d,
            DirectXPixelFormat::B8G8R8A8UIntNormalized,
            3,
            size,
        )?;
        let session = pool.CreateCaptureSession(&item)?;
        self.stage = "exclude cursor";
        session.SetIsCursorCaptureEnabled(false)?;
        self.stage = "start isolated visual";
        session.StartCapture()?;
        Ok((session, pool, copy))
    }

    fn record(&mut self, gfx: &Rc<Gfx>, st: &mut State) -> Result<()> {
        self.stage = "build private visual";
        let c = &gfx.compositor;
        let root = c.CreateContainerVisual()?;
        root.SetSize(Vector2 {
            X: W as f32,
            Y: H as f32,
        })?;
        let original = st
            .desktops
            .get(&1)
            .ok_or_else(|| Error::from(E_INVALIDARG))?;
        let wall = gfx.layer()?;
        wall.paint(W as f32, H as f32, 1., |p| {
            p.image(original, p.area(), 0., 1.)
        })?;
        root.Children()?.InsertAtTop(&wall.visual)?;
        let shot = Bitmap::new(
            W,
            H,
            gfx.offscreen(W, H, 1., |p| p.image(original, p.area(), 0., 1.))?,
        );
        let specimen::Films {
            wall: blurry,
            controls,
        } = specimen::frost(&shot, Finish::Regular, st.pal.dark, W as f32, H as f32, 1.);
        let map = gfx.layer()?;
        map.paint(W as f32, H as f32, 1., |p| p.blit(&blurry, p.area(), 1.))?;
        map.stretch()?;
        let mut style = GlassStyle::new(
            gfx,
            Backdrop::Wallpaper(map.brush().cast()?),
            1.,
            overlay::Overlay::shadow(st),
            (0., 1.),
        )?;
        style.finish = Finish::Regular;
        style.wallpaper = Some(blurry);
        style.controls = controls;
        let ctx = Ctx {
            apps: 10,
            monitor: 1,
            w: 1600.,
            h: 1024.,
        };
        let lens = Lens::new(gfx)?;
        let motion = Motion::default();
        macro_rules! cx {
            () => {
                Cx {
                    gfx,
                    st: &*st,
                    motion,
                    ctx,
                    scale: 1.,
                    lens: &lens,
                }
            };
        }
        let bar = What::Island(Island::Status);
        let panel = What::Quick(Quick::Main);
        let place = |what: &What| {
            let (w, h) = views::size(st, &gfx.shared, ctx, what);
            rect((W as f32 - w) * 0.5, H as f32 - 40. - h, w, h)
        };
        let compact = place(&bar);
        let expanded = place(&panel);
        let mut s = Surface::new(
            &cx!(),
            &style,
            (W as f32, H as f32),
            &bar,
            compact,
            (0.5, 1.),
        )?;
        root.Children()?.InsertAtTop(&s.glass.root)?;
        s.glass.show()?;
        let (session, pool, copy) = self.start(gfx, &root, W, H)?;
        let _submit = c.RequestCommitAsync()?;
        let start = Instant::now();
        let mut prev: Vec<u8> = Vec::new();
        let mut phase = 0;
        let mut phase_at = start;
        let mut count = 0;
        let mut distinct = 0;
        let mut selection = None;
        let mut level = None;
        let mut film = Vec::new();
        let mut stamp: Option<i64> = None;
        let mut shots: [Option<Pixels>; 5] = std::array::from_fn(|_| None);
        let mut milestones = [0; 5];
        let mut issued = [0u128; 5];
        let mut submitted = [0u128; 5];
        let mut arrived = [0u128; 5];
        let mut last = [0u128; 5];
        let mut events = String::from(
            "phase,elapsed_ms,system_100ns,changed_pixels,transfer_bright_pixels,peak_luma\n",
        );
        let mut lowest = [u32::MAX; 5];
        self.stage = "first compositor frame";
        while start.elapsed() < Duration::from_secs(9) {
            // The XAML-free compositor commits through the STA message
            // queue. Do not block a dispatcher callback waiting on itself.
            unsafe {
                let mut m = MSG::default();
                while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() {
                    DispatchMessageW(&m);
                }
            }
            let elapsed = phase_at.elapsed().as_millis();
            if let Ok(frame) = pool.TryGetNextFrame() {
                self.stage = "read app visual";
                let ticks = frame.SystemRelativeTime()?.Duration;
                let pixels = copy.read(&frame)?;
                frame.Close()?;
                count += 1;
                let changed = if prev.is_empty() {
                    pixels.w * pixels.h
                } else {
                    pixels
                        .bgra
                        .chunks_exact(4)
                        .zip(prev.chunks_exact(4))
                        .filter(|(a, b)| a != b)
                        .count() as u32
                };
                if changed > 0 {
                    distinct += 1;
                    milestones[phase] += 1;
                    let us = start.elapsed().as_micros();
                    if arrived[phase] == 0 {
                        arrived[phase] = us;
                    }
                    last[phase] = us;
                    // Fixed ROI of the synthetic Night fixture. Both the
                    // island and the controls have bright ink here. Neither
                    // the unmodified background nor its diffused face does.
                    let mut bright = 0;
                    let mut peak = 0u32;
                    for y in 420..511 {
                        let line =
                            &pixels.bgra[4 * (y * W as usize + 92)..4 * (y * W as usize + 372)];
                        for [b, g, r, _] in line.as_chunks::<4>().0 {
                            let luma = *b as u32 * 722 + *g as u32 * 7152 + *r as u32 * 2126;
                            peak = peak.max(luma);
                            bright += u32::from(luma > 1_000_000);
                        }
                    }
                    lowest[phase] = lowest[phase].min(bright);
                    writeln!(
                        events,
                        "{phase},{},{ticks},{changed},{bright},{:.2}",
                        start.elapsed().as_millis(),
                        peak as f32 * 0.0001
                    )
                    .unwrap();
                    if film.len() < 192 && stamp.is_none_or(|last| ticks > last) {
                        film.push((ticks, pixels.bgra.clone()));
                        stamp = Some(ticks);
                    }
                }
                prev = pixels.bgra.clone();
                shots[phase] = Some(pixels);
            }
            if phase == 0 && shots[0].is_some() && elapsed >= 220 {
                self.stage = "open actual page";
                issued[1] = start.elapsed().as_micros();
                s.update(&cx!(), &panel, expanded, views::topic::ALL, motion.panel())?;
                writeln!(
                    self.log,
                    "opening_motion_left_us={}",
                    s.glass.left(Instant::now()).as_micros()
                )
                .unwrap();
                for (i, spot) in s.page.out.spots.iter().enumerate() {
                    if matches!(spot.act, Act::Slide(Slide::Volume)) {
                        level = Some((Place::Chrome(i), spot.r));
                    }
                    if matches!(spot.act, Act::Wifi(_)) {
                        selection = Some((Place::Chrome(i), spot.r.center_point()));
                    }
                }
                phase = 1;
            } else if phase == 1 && elapsed >= 850 {
                self.stage = "press actual tile";
                writeln!(
                    self.log,
                    "settled_motion_left_us={}",
                    s.glass.left(Instant::now()).as_micros()
                )
                .unwrap();
                issued[2] = start.elapsed().as_micros();
                let (p, at) = selection.ok_or_else(|| Error::from(E_INVALIDARG))?;
                s.page.hover(&cx!(), Some(p))?;
                s.page.press(&cx!(), p, Some(at))?;
                phase = 2;
            } else if phase == 2 && elapsed >= 310 {
                self.stage = "set app-only level";
                issued[3] = start.elapsed().as_micros();
                s.page.press(&cx!(), selection.unwrap().0, None)?;
                s.page.hover(&cx!(), None)?;
                st.sound.volume = 0.25;
                s.update(&cx!(), &panel, expanded, views::topic::LEVEL, None)?;
                let (index, _) = level.ok_or_else(|| Error::from(E_INVALIDARG))?;
                assert_eq!(s.page.spot(index).unwrap().value, 0.25);
                phase = 3;
            } else if phase == 3 && elapsed >= 480 {
                self.stage = "return to island";
                issued[4] = start.elapsed().as_micros();
                st.sound.volume = 0.62;
                s.update(&cx!(), &bar, compact, views::topic::ALL, motion.retreat())?;
                phase = 4;
            } else if phase == 4 && elapsed >= 750 {
                break;
            } else {
                let _ = s.tick(Instant::now());
                std::thread::sleep(Duration::from_millis(2));
                continue;
            }
            phase_at = Instant::now();
            let _submit = c.RequestCommitAsync()?;
            submitted[phase] = start.elapsed().as_micros();
        }
        save_film("visual.bgra", &film);
        drop(film);
        let extra = self.switches(gfx, &mut s, &pool, &copy);
        let control_stage = self.stage;
        session.Close()?;
        pool.Close()?;
        self.stage = "validate changes";
        writeln!(
            self.log,
            "frames={count} distinct={distinct} phase_changes={milestones:?}"
        )
        .unwrap();
        if shots.iter().any(Option::is_none) || milestones.contains(&0) || distinct < 8 {
            return Err(E_FAIL.into());
        }
        writeln!(
            self.log,
            "minimum_bright_pixels={lowest:?} roi=[92,420,372,511) threshold=100"
        )
        .unwrap();
        self.stage = "check island transition";
        // A steady light background could hide a missing frame. This
        // Night fixture has a dark, fixed bottom edge and light text in
        // both states. Require visible ink through both directions.
        if lowest[1] < 40 || lowest[4] < 40 {
            return Err(E_FAIL.into());
        }
        self.stage = "validate level pixels";
        // The same pixel lies on the accent at 62% and on the track at 25%.
        // Use the actual hit rectangle so a layout change cannot sample another tile.
        let r = level.unwrap().1.offset(expanded.x, expanded.y);
        let x = (r.x + r.h + 0.43 * (r.w - r.h)).round() as usize;
        let y = r.cy().round() as usize;
        let i = (y * W as usize + x) * 4;
        let color = |j: usize| {
            let b = &shots[j].as_ref().unwrap().bgra;
            [b[i], b[i + 1], b[i + 2]]
        };
        let (wide, narrow) = (color(1), color(3));
        let change: u32 = wide
            .iter()
            .zip(narrow)
            .map(|(a, b)| a.abs_diff(b) as u32)
            .sum();
        writeln!(
            self.log,
            "meter_at={x},{y} bgr={wide:?}->{narrow:?} delta={change}"
        )
        .unwrap();
        // Inspect the moving edge of the actual 62% fill against the
        // uncovered track in the 25% frame. A single-sample geometric
        // clip can pass the level check with no blended contour at all.
        let a = &shots[1].as_ref().unwrap().bgra;
        let b = &shots[3].as_ref().unwrap().bgra;
        let right = (r.x + r.h + (r.w - r.h) * 0.62).round() as usize;
        let mut blended = 0;
        let mut lines = 0;
        for row in (r.y as usize + 2)..(r.bottom() as usize - 2) {
            let side = right - r.h as usize / 2 - 8;
            let delta = |x: usize| {
                let i = (row * W as usize + x) * 4;
                a[i].saturating_sub(b[i]) as u32
            };
            let peak = (side..right + 4).map(delta).max().unwrap();
            if peak > 50 {
                lines += 1;
                if (side..right + 4)
                    .map(delta)
                    .any(|v| v * 100 > peak * 12 && v * 100 < peak * 88)
                {
                    blended += 1;
                }
            }
        }
        writeln!(self.log, "volume_blended_rows={blended}/{lines}").unwrap();
        if change < 50 || lines < 24 || blended * 2 < lines {
            return Err(E_FAIL.into());
        }
        let compact = &shots[0].as_ref().unwrap().bgra;
        let returned = &shots[4].as_ref().unwrap().bgra;
        let residual = compact
            .iter()
            .zip(returned)
            .map(|(a, b)| a.abs_diff(*b) as u64)
            .sum::<u64>() as f64
            / compact.len() as f64;
        writeln!(self.log, "return_mae_bgra={residual:.4}").unwrap();
        if residual > 2.0 {
            return Err(E_FAIL.into());
        }
        self.stage = "write proof";
        let mut latency = String::from(
            "action,submit_us,first_change_readback_us,last_change_readback_us,changed_frames\n",
        );
        for (i, action) in ["open", "press", "release_and_set", "collapse"]
            .into_iter()
            .enumerate()
        {
            let j = i + 1;
            writeln!(
                latency,
                "{action},{},{},{},{}",
                submitted[j] - issued[j],
                arrived[j] - issued[j],
                last[j] - issued[j],
                milestones[j]
            )
            .unwrap();
        }
        std::fs::write(self.folder.join("visual-response.csv"), latency).expect("observed timings");
        for (shot, name) in shots
            .iter()
            .zip(["compact", "expanded", "press", "level", "returned"])
        {
            os::image::save_png(
                &self.folder.join(format!("visual-{name}.png")),
                shot.as_ref().unwrap(),
            )?;
        }
        std::fs::write(self.folder.join("visual-times.csv"), events).expect("frame stamps");
        self.stage = control_stage;
        extra
    }

    /// Keep this independent from the status-to-Quick timing run. Only a
    /// fixture changes. Never call App::act or a radio/power API here.
    fn switches(
        &mut self,
        gfx: &Rc<Gfx>,
        surface: &mut Surface,
        pool: &Direct3D11CaptureFramePool,
        copy: &Readback,
    ) -> Result<()> {
        use os::power::Mode;
        self.stage = "compositor control changes";
        let mut st = demo(true, None, Some(smooth_core::color::rgb(0x146de6)));
        st.wifi_ask = None;
        st.net.failed = None;
        let lens = Lens::new(gfx)?;
        let motion = Motion::default();
        let ctx = Ctx {
            apps: 10,
            monitor: 1,
            w: 1600.,
            h: 1024.,
        };
        macro_rules! cx {
            () => {
                Cx {
                    gfx,
                    st: &st,
                    motion,
                    ctx,
                    scale: 1.,
                    lens: &lens,
                }
            };
        }
        let power = What::Quick(Quick::Power);
        let wifi = What::Quick(Quick::Wifi);
        let place = |what: &What| {
            let (w, h) = views::size(&st, &gfx.shared, ctx, what);
            rect((W as f32 - w) * 0.5, H as f32 - 40. - h, w, h)
        };
        let (p, a) = (place(&power), place(&wifi));
        surface.update(&cx!(), &power, p, views::topic::ALL, motion.panel())?;
        let first = surface
            .page
            .order()
            .into_iter()
            .find(|&i| {
                surface
                    .page
                    .spot(i)
                    .is_some_and(|s| matches!(s.act, Act::Mode(Mode::Efficiency)))
            })
            .ok_or_else(|| Error::from(E_INVALIDARG))?;
        let cell = surface.page.place(first).unwrap();
        let mut checked = None;
        let mut toggle = None;
        let mut film: Vec<(i64, Vec<u8>)> = Vec::new();
        let mut shots: [Option<Pixels>; 8] = std::array::from_fn(|_| None);
        let mut changed = [0; 8];
        let mut events = String::from("phase,elapsed_ms,system_100ns,changed_pixels\n");
        let start = Instant::now();
        for (stage, ms) in [900, 230, 640, 780, 360, 330, 680, 720]
            .into_iter()
            .enumerate()
        {
            match stage {
                1 => {
                    surface.page.hover(&cx!(), Some(first))?;
                    surface
                        .page
                        .press(&cx!(), first, Some(cell.center_point()))?;
                }
                2 => {
                    surface.page.press(&cx!(), first, None)?;
                    surface.page.hover(&cx!(), None)?;
                    st.mode = Some(Mode::Efficiency);
                    surface.update(&cx!(), &power, p, views::topic::ALL, motion.panel())?;
                }
                3 => {
                    surface.update(&cx!(), &wifi, a, views::topic::ALL, motion.panel())?;
                    let i = surface
                        .page
                        .order()
                        .into_iter()
                        .find(|&i| {
                            surface.page.spot(i).is_some_and(|s| {
                                matches!(s.role, Role::Toggle(true))
                                    && matches!(s.act, Act::Wifi(false))
                            })
                        })
                        .ok_or_else(|| Error::from(E_INVALIDARG))?;
                    checked = Some(i);
                    toggle = surface.page.place(i);
                }
                4 => surface.page.hover(&cx!(), checked)?,
                5 => surface.page.press(
                    &cx!(),
                    checked.unwrap(),
                    Some(toggle.unwrap().center_point()),
                )?,
                6 => {
                    // Leave and cancel without dispatching an OS action.
                    surface.page.press(&cx!(), checked.unwrap(), None)?;
                    surface.page.hover(&cx!(), None)?;
                    assert_eq!(st.net.wifi, Some(true));
                }
                7 => {
                    st.net.wifi = Some(false);
                    surface.update(&cx!(), &wifi, a, views::topic::ALL, motion.panel())?;
                }
                _ => {}
            }
            let _submit = gfx.compositor.RequestCommitAsync()?;
            let issued = Instant::now();
            while issued.elapsed() < Duration::from_millis(ms) {
                unsafe {
                    let mut m = MSG::default();
                    while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() {
                        DispatchMessageW(&m);
                    }
                }
                let _ = surface.tick(Instant::now());
                if let Ok(frame) = pool.TryGetNextFrame() {
                    let stamp = frame.SystemRelativeTime()?.Duration;
                    let px = copy.read(&frame)?;
                    frame.Close()?;
                    let delta = film.last().map_or(W * H, |(_, before)| {
                        before
                            .chunks_exact(4)
                            .zip(px.bgra.chunks_exact(4))
                            .filter(|(a, b)| a != b)
                            .count() as u32
                    });
                    if delta > 0 && film.last().is_none_or(|(last, _)| *last < stamp) {
                        changed[stage] += 1;
                        if film.len() < 192 {
                            writeln!(
                                events,
                                "{stage},{},{stamp},{delta}",
                                start.elapsed().as_millis()
                            )
                            .unwrap();
                            film.push((stamp, px.bgra.clone()));
                        }
                    }
                    shots[stage] = Some(px);
                } else {
                    std::thread::sleep(Duration::from_millis(2));
                }
            }
        }
        writeln!(self.log, "control_phase_changes={changed:?}").unwrap();
        if shots.iter().any(Option::is_none) || film.len() < 8 {
            return Err(E_FAIL.into());
        }
        for (shot, name) in shots.iter().zip([
            "power",
            "power-press",
            "efficiency",
            "wifi",
            "wifi-hover",
            "wifi-press",
            "wifi-cancel",
            "wifi-off",
        ]) {
            os::image::save_png(
                &self.folder.join(format!("visual-{name}.png")),
                shot.as_ref().unwrap(),
            )?;
        }
        std::fs::write(self.folder.join("controls-times.csv"), events)
            .expect("control timing evidence");
        save_film("controls.bgra", &film);
        self.stage = "validate selector and switch pixels";
        let samples = |r: Rect| {
            (r.y.round() as usize..r.bottom().round() as usize).flat_map(move |y| {
                (r.x.round() as usize..r.right().round() as usize)
                    .map(move |x| (x, y, (y * W as usize + x) * 4))
            })
        };
        let rgb = |frame: usize, i: usize| {
            let b = &shots[frame].as_ref().unwrap().bgra;
            [b[i], b[i + 1], b[i + 2]]
        };
        let change = |r: Rect, from: usize, to: usize| {
            let diff = samples(r)
                .map(|(_, _, i)| {
                    rgb(from, i)
                        .into_iter()
                        .zip(rgb(to, i))
                        .map(|(x, y)| x.abs_diff(y) as u64)
                        .sum::<u64>()
                })
                .sum::<u64>();
            diff as f32 / (3 * samples(r).count()).max(1) as f32
        };
        let target = toggle.unwrap().offset(a.x, a.y);
        let area = rect(target.right() - 42., target.cy() - 12., 42., 24.);
        let thumb = |frame: usize| {
            let mut count = 0;
            let mut x = 0;
            for (col, _, i) in samples(area) {
                if rgb(frame, i).iter().all(|v| *v >= 185) {
                    x += col;
                    count += 1;
                }
            }
            (x as f32 / count.max(1) as f32, count)
        };
        let (checked_at, n1) = thumb(3);
        let (off_at, n0) = thumb(7);
        let travel = checked_at - off_at;
        let marker = change(cell.offset(p.x, p.y).inset(5., 5.), 0, 2);
        let held = change(area, 3, 4);
        // Compare just the 42 x 24 switch, not the network list or panel.
        // On ten hosted runs the settled press changed 1.19–1.83 levels
        // per RGB channel, while the return to rest differed by <= 0.001.
        let press = change(area, 4, 5);
        writeln!(self.log, "switch_roi={area:?} min_press_mae_rgb=0.50").unwrap();
        let cancel = change(area, 3, 6);
        writeln!(self.log,"selector_delta={marker:.2} hover_delta={held:.2} press_delta={press:.2} cancel_mae_rgb={cancel:.3} travel_px={travel:.2} thumb_pixels={n1},{n0}").unwrap();
        if marker < 5.
            || held < 0.25
            || press < 0.50
            || cancel > 4.
            || n1 < 160
            || n0 < 160
            || (travel - 18.).abs() > 1.5
        {
            return Err(E_FAIL.into());
        }
        Ok(())
    }
}

/// Save each captured frame at its observed cadence. The final
/// frame gets a 500 ms hold before the APNG restarts.
fn save_film(name: &str, film: &[(i64, Vec<u8>)]) {
    if film.len() >= 8 {
        use std::io::Write;
        let mut w = std::io::BufWriter::new(std::fs::File::create(name).unwrap());
        writeln!(w, "{W} {H} 0 {}", film.len()).unwrap();
        for (i, (stamp, pixels)) in film.iter().enumerate() {
            let ms = film.get(i + 1).map_or(500, |(next, _)| {
                ((next - stamp + 5_000) / 10_000).clamp(1, 65_535) as u16
            });
            w.write_all(&ms.to_le_bytes()).unwrap();
            w.write_all(pixels).unwrap();
        }
        w.flush().expect("frame output");
    }
}

pub(super) enum Target {
    Settings,
    Quick,
    Bar,
}

pub(super) fn run(
    gfx: &Rc<Gfx>,
    st: &mut State,
    output: &str,
    desktop: Option<(Target, (f32, f32), f32)>,
) {
    // This diagnostic is never part of preview, replacement or the picker.
    if std::env::var("RUNNER_ENVIRONMENT").as_deref() != Ok("github-hosted")
        || std::env::var("GITHUB_ACTIONS").as_deref() != Ok("true")
    {
        return;
    }
    let mut probe = Probe {
        stage: "begin",
        folder: Path::new(output),
        log: String::new(),
    };
    let (report, outcome) = if let Some((target, size, scale)) = desktop {
        let name = match target {
            Target::Settings => "sheet-proof.txt",
            Target::Quick => "quick-proof.txt",
            Target::Bar => "bar-proof.txt",
        };
        let paired = matches!(target, Target::Quick) && size == (984., 501.) && scale == 1.;
        let mut result = probe.desktop(gfx, st, target, size, scale);
        if result.is_ok() && paired {
            // Measure the background beneath every glyph. Recreate the
            // same detached scene, changing only the synthetic ink alpha.
            // Preserve RGB for accent selection and contrast adjustment.
            let ink = st.pal;
            let mut colors = String::from("name,r,g,b,a\n");
            for (role, c) in [
                ("text", ink.text),
                ("dim", ink.dim),
                ("accent", ink.on_accent),
            ] {
                writeln!(colors, "{role},{},{},{},{}", c.r, c.g, c.b, c.a).unwrap();
            }
            std::fs::write(probe.folder.join("quick-ink.csv"), colors).expect("ink colors");
            st.pal.text.a = 0.;
            st.pal.dim.a = 0.;
            st.pal.on_accent.a = 0.;
            result = probe.desktop(gfx, st, Target::Quick, size, scale);
            st.pal = ink;
            // A successful primary readback established host support.
            if result.is_err() {
                probe.stage = "paired Quick underlay";
            }
        }
        (name, result)
    } else {
        ("visual-proof.txt", probe.record(gfx, st))
    };
    // A validation failure after capture started must never be recorded
    // as a host without capture support.
    let failed = outcome.is_err()
        && !matches!(
            probe.stage,
            "GraphicsCaptureSession.IsSupported"
                | "CreateFromVisual"
                | "CreateFreeThreaded"
                | "start isolated visual"
        );
    match outcome {
        Ok(()) => probe
            .log
            .push_str("Verified app-only Windows Composition visuals. No desktop target.\n"),
        Err(e) => writeln!(
            probe.log,
            "{} at {}. HRESULT {:#010x}. No desktop fallback.",
            if failed { "Failed" } else { "Unavailable" },
            probe.stage,
            e.code().0
        )
        .unwrap(),
    }
    std::fs::write(probe.folder.join(report), &probe.log).expect("probe status");
    assert!(!failed, "{}", probe.log);
}
