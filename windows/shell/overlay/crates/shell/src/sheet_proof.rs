// SPDX-License-Identifier: GPL-3.0-only
//! Read back only a private visual composed from the render fixture. These
//! are Surface operations, independent of the hosted App input regression.
use super::*;

pub(super) fn changed(a: &Pixels, b: &Pixels, area: Rect) -> (usize, f32) {
    let mut changed = 0;
    let mut sum = 0_u64;
    let mut n = 0;
    for y in area.y as u32..area.bottom() as u32 {
        for x in area.x as u32..area.right() as u32 {
            let i = (y * a.w + x) as usize * 4;
            let error = (i..i + 3)
                .map(|i| a.bgra[i].abs_diff(b.bgra[i]) as u64)
                .sum::<u64>();
            changed += usize::from(error > 3);
            sum += error;
            n += 3;
        }
    }
    (changed, sum as f32 / n as f32)
}

impl Probe<'_> {
    fn quick(
        &mut self,
        cx: &Cx,
        style: &GlassStyle,
        root: &windows::UI::Composition::ContainerVisual,
        size: (f32, f32),
        at: Rect,
    ) -> Result<()> {
        let k = cx.scale;
        let bounds = crate::surface::px(at, k);
        assert!(
            bounds.x >= 0.
                && bounds.y >= 0.
                && bounds.right() <= size.0
                && bounds.bottom() <= size.1
        );
        let panel = What::Quick(Quick::Main);
        let mut s = Surface::new(cx, style, size, &panel, at, (0.5, 1.))?;
        root.Children()?.InsertAtTop(&s.glass.root)?;
        s.glass.show()?;
        writeln!(
            self.log,
            "width={} height={} scale={k} left={} top={} panel_width={} panel_height={} targets={}",
            size.0,
            size.1,
            bounds.x,
            bounds.y,
            bounds.w,
            bounds.h,
            s.page.order().len()
        )
        .unwrap();
        let (session, pool, copy) = self.start(cx.gfx, root, size.0 as u32, size.1 as u32)?;
        self.stage = "Quick settings visual";
        let mut entries = String::from("state,system_100ns\n");
        let bottom = s
            .page
            .order()
            .into_iter()
            .find(|&p| {
                s.page.spot(p).is_some_and(|spot| {
                    matches!(spot.act, Act::Open(What::Settings(Page::General)))
                })
            })
            .expect("Settings button");
        let underlay = cx.st.pal.text.a == 0.;
        let phases: &[&str] = if underlay {
            &["underlay"]
        } else {
            &["rest", "footer"]
        };
        for &phase in phases {
            if phase == "footer" {
                s.page.focus(cx, &panel, Some(bottom))?;
                let b = s.page.place(bottom).unwrap();
                assert!(
                    b.y >= -0.5 && b.bottom() <= at.h + 0.501,
                    "Footer {b:?} in {at:?}"
                );
                assert_eq!(s.page.hit(b.cx(), b.cy()), Some(bottom));
            }
            let _submit = cx.gfx.compositor.RequestCommitAsync()?;
            let begin = Instant::now();
            let mut shot = None;
            while begin.elapsed() < Duration::from_millis(620)
                || shot.is_none() && begin.elapsed() < Duration::from_secs(2)
            {
                pump();
                let _ = s.tick(Instant::now());
                if let Ok(frame) = pool.TryGetNextFrame() {
                    let stamp = frame.SystemRelativeTime()?.Duration;
                    let image = copy.read(&frame)?;
                    frame.Close()?;
                    writeln!(entries, "{phase},{stamp}").unwrap();
                    shot = Some(image);
                }
                std::thread::sleep(Duration::from_millis(2));
            }
            let image = shot.ok_or_else(|| Error::from(E_FAIL))?;
            os::image::save_png(&self.folder.join(format!("quick-{phase}.png")), &image)?;
        }
        session.Close()?;
        pool.Close()?;
        let times = if underlay {
            "quick-underlay.csv"
        } else {
            "quick-frames.csv"
        };
        std::fs::write(self.folder.join(times), entries).expect("frame times");
        Ok(())
    }

    pub(super) fn desktop(
        &mut self,
        gfx: &Rc<Gfx>,
        st: &State,
        target: Target,
        (width, height): (f32, f32),
        scale: f32,
    ) -> Result<()> {
        let (w, h) = (
            (width * scale).round() as u32,
            (height * scale).round() as u32,
        );
        if !matches!((w, h), (984, 501) | (1440, 900)) || ![1., 1.25, 1.5].contains(&scale) {
            return Err(E_INVALIDARG.into());
        }
        self.stage = "private Settings fixture";
        let size = (w as f32, h as f32);
        let c = &gfx.compositor;
        let root = c.CreateContainerVisual()?;
        root.SetSize(Vector2 {
            X: size.0,
            Y: size.1,
        })?;
        let source = st
            .desktops
            .get(&1)
            .ok_or_else(|| Error::from(E_INVALIDARG))?;
        let wall = gfx.layer()?;
        wall.paint(size.0, size.1, 1., |p| p.image(source, p.area(), 0., 1.))?;
        root.Children()?.InsertAtTop(&wall.visual)?;
        let finish = specimen::finish(st);
        let specimen::Films {
            wall: base,
            controls,
        } = specimen::frost(source, finish, st.pal.dark, width, height, scale);
        let map = gfx.layer()?;
        map.paint(base.w as f32, base.h as f32, 1., |p| {
            p.blit(&base, p.area(), 1.)
        })?;
        map.stretch()?;
        let mut style = GlassStyle::new(
            gfx,
            Backdrop::Wallpaper(map.brush().cast()?),
            scale,
            overlay::Overlay::shadow(st),
            st.cfg.bar.edge.inward(-1.),
        )?;
        style.wallpaper = Some(base);
        style.wall_size = Some(size);
        style.controls = controls;
        style.finish = finish;
        style.strong_border = st.cfg.look.border == smooth_core::config::Border::Clear;

        let mut ctx = Ctx {
            apps: 10,
            monitor: 1,
            w: width,
            h: height,
        };
        // Share the actual bar placement and the same role on the
        // overlay. An expanded status island must replace its button.
        let what = match target {
            Target::Settings => What::Settings(Page::Look),
            Target::Quick => What::Quick(Quick::Main),
            Target::Bar => return self.bar(gfx, st, &style, &root, size, scale, ctx),
        };
        let (row, at) = super::super::desktop_layout(gfx, st, &mut ctx, Some(&what), true);
        let at = at.expect("fixture panel geometry").0;
        let lens = Lens::new(gfx)?;
        let motion = Motion {
            reduced: !st.look.animations,
            ..Motion::default()
        };
        let cx = Cx {
            gfx,
            st,
            motion,
            ctx,
            scale,
            lens: &lens,
        };
        let mut islands = Vec::new();
        for (island, rect) in row {
            let bar = Surface::new(&cx, &style, size, &What::Island(island), rect, (0.5, 1.))?;
            root.Children()?.InsertAtTop(&bar.glass.root)?;
            bar.glass.show()?;
            islands.push(bar);
        }
        if matches!(target, Target::Quick) {
            assert!(
                islands
                    .iter()
                    .all(|s| !matches!(s.what, What::Island(Island::Status)))
            );
            for s in &islands {
                let b = s.rect;
                assert!(
                    b.right() <= at.x
                        || b.x >= at.right()
                        || b.bottom() <= at.y
                        || b.y >= at.bottom(),
                    "Quick overlaps {:?}, {at:?} and {b:?}",
                    s.what
                );
            }
            return self.quick(&cx, &style, &root, size, at);
        }
        let home = at;
        let edge = layout::settings(st, ctx, (9000., -9000.)).0;
        let middle =
            layout::settings(st, ctx, ((edge.x - home.x) * 0.5, (edge.y - home.y) * 0.5)).0;
        let mut sheet = Surface::new(&cx, &style, size, &what, home, (0.5, 0.5))?;
        root.Children()?.InsertAtTop(&sheet.glass.root)?;
        sheet.glass.hide()?;
        let close = Place::Chrome(
            sheet
                .page
                .out
                .spots
                .iter()
                .position(|s| matches!(s.act, Act::Close))
                .unwrap(),
        );
        let cell = sheet.page.place(close).unwrap();
        let point = cell.center_point();
        let roi = crate::surface::px(cell.offset(home.x, home.y), scale);
        let all = rect(0., 0., size.0, size.1);
        writeln!(
            self.log,
            "{w}x{h} scale={scale} reduced={} close={roi:?} settings={home:?} end={edge:?}",
            motion.reduced
        )
        .unwrap();

        let (session, pool, copy) = self.start(gfx, &root, w, h)?;
        self.stage = "Settings interaction";
        let mut events = String::from("phase,elapsed_us,system_100ns,x_px,y_px\n");
        let start = Instant::now();
        let mut shots = Vec::new();
        for (phase, ms) in [
            ("desktop", 480),
            ("rest", 680),
            ("focus", 260),
            ("hover", 430),
            ("held", 280),
            ("cancel", 620),
            ("moving", 180),
            ("edge", 180),
            ("release", 340),
            ("scroll", 680),
            ("closed", 520),
        ] {
            match phase {
                "rest" => sheet
                    .glass
                    .pop_in((home.cx() * scale, home.cy() * scale), motion.popover())?,
                "focus" => sheet.page.focus(&cx, &what, Some(close))?,
                "hover" => {
                    sheet.page.focus(&cx, &what, None)?;
                    sheet
                        .glass
                        .light(Some((point.0 * scale, point.1 * scale)), motion.follow())?;
                    sheet.page.hover(&cx, Some(close))?;
                }
                "held" => sheet.page.press(&cx, close, Some(point))?,
                "cancel" => {
                    sheet.page.press(&cx, close, None)?;
                    sheet.page.hover(&cx, None)?;
                    sheet.glass.light(None, motion.follow())?;
                }
                "moving" => sheet.drag_to(&cx, middle)?,
                "edge" => sheet.drag_to(&cx, edge)?,
                "release" => sheet.update(&cx, &what, edge, views::topic::VIEW, None)?,
                "scroll" => {
                    let wheel = crate::win::Wheel {
                        delta: -240,
                        fine: false,
                    };
                    assert!(sheet.page.scroll(&cx, &what, None, wheel)?);
                }
                "closed" => sheet.glass.pop_out(motion.popover().mul_f32(0.8))?,
                _ => {}
            }
            let expected = crate::surface::px(sheet.rect, scale);
            assert_eq!(sheet.glass.target().rect, expected);
            let p = sheet
                .local(sheet.rect.x + point.0, sheet.rect.y + point.1)
                .unwrap();
            assert_eq!(sheet.page.hit(p.0, p.1), Some(close));
            let _submit = c.RequestCommitAsync()?;
            let issued = Instant::now();
            let mut shot = None;
            while issued.elapsed() < Duration::from_millis(ms)
                || shot.is_none() && issued.elapsed() < Duration::from_millis(1400)
            {
                pump();
                let _ = sheet.tick(Instant::now());
                if let Ok(frame) = pool.TryGetNextFrame() {
                    let stamp = frame.SystemRelativeTime()?.Duration;
                    let px = copy.read(&frame)?;
                    frame.Close()?;
                    writeln!(
                        events,
                        "{phase},{},{stamp},{},{}",
                        start.elapsed().as_micros(),
                        expected.x,
                        expected.y
                    )
                    .unwrap();
                    shot = Some(px);
                }
                std::thread::sleep(Duration::from_millis(2));
            }
            // A driver may coalesce a commit without a visible change.
            // Never use an older frame as evidence of a new interaction.
            writeln!(self.log, "{phase} observed={}", shot.is_some()).unwrap();
            shots.push((phase, shot.ok_or_else(|| Error::from(E_FAIL))?));
        }
        session.Close()?;
        pool.Close()?;
        self.stage = "validate Settings frames";
        std::fs::write(self.folder.join("sheet-times.csv"), events).expect("sheet timestamps");
        for (phase, image) in &shots {
            os::image::save_png(&self.folder.join(format!("sheet-{phase}.png")), image)?;
        }
        let difference = |a: usize, b: usize, area| changed(&shots[a].1, &shots[b].1, area);
        let focus = difference(1, 2, roi);
        let hover = difference(1, 3, roi);
        let held = difference(3, 4, roi);
        let cancel = difference(1, 5, roi);
        let drag = difference(5, 6, all);
        let scroll = difference(8, 9, all);
        let dismiss = difference(0, 10, all);
        writeln!(self.log,"changed_pixels_and_mean_delta focus={focus:?} hover={hover:?} held={held:?} cancel={cancel:?} drag={drag:?} scroll={scroll:?} dismiss={dismiss:?}").unwrap();
        if focus.0 < 40
            || hover.0 < 80
            || held.0 < 8
            || cancel.1 > 2.
            || drag.0 < 4000
            || scroll.0 < 1200
            || dismiss.1 > 0.5
            || sheet.glass.visible()
        {
            return Err(E_FAIL.into());
        }
        Ok(())
    }
}

pub(super) fn pump() {
    unsafe {
        let mut msg = MSG::default();
        while PeekMessageW(&mut msg, None, 0, 0, PM_REMOVE).as_bool() {
            DispatchMessageW(&msg);
        }
    }
}
