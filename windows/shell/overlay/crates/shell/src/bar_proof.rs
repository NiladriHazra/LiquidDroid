// SPDX-License-Identifier: GPL-3.0-only
//! The hosted proof starts with the bar, independent of any open panel.
//! It draws only the test fixture. No desktop or window is attached.
use super::sheet::{changed, pump};
use super::*;
use crate::surface::px;
use windows::UI::Composition::ContainerVisual;

fn separated(a: Rect, b: Rect) -> bool {
    a.right() <= b.x || b.right() <= a.x || a.bottom() <= b.y || b.bottom() <= a.y
}

fn verify_row(row: &[(Island, Rect)], scale: f32, size: (f32, f32), state: &str, out: &mut String) {
    for (i, &(island, area)) in row.iter().enumerate() {
        let r = px(area, scale);
        assert!(
            r.x >= 0. && r.y >= 0. && r.right() <= size.0 && r.bottom() <= size.1,
            "{state} {island:?} {r:?} outside {size:?}"
        );
        assert!(
            row[i + 1..]
                .iter()
                .all(|(_, other)| separated(r, px(*other, scale))),
            "{state} {island:?} overlaps another group {row:?}"
        );
        writeln!(out, "{state},{island:?},{},{},{},{}", r.x, r.y, r.w, r.h).unwrap();
    }
}

impl Probe<'_> {
    pub(super) fn bar(
        &mut self,
        gfx: &Rc<Gfx>,
        st: &State,
        style: &GlassStyle,
        root: &ContainerVisual,
        size: (f32, f32),
        scale: f32,
        mut ctx: Ctx,
    ) -> Result<()> {
        let (row, _) = super::super::desktop_layout(gfx, st, &mut ctx, None, true);
        let mut expanded = ctx;
        let quick = What::Quick(Quick::Main);
        let (mut opened, panel) =
            super::super::desktop_layout(gfx, st, &mut expanded, Some(&quick), true);
        let at = panel.expect("Quick anchor").0;
        assert!(!opened.iter().any(|i| i.0 == Island::Status));
        opened.push((Island::Status, at));
        let mut groups = String::from("state,island,left,top,width,height\n");
        verify_row(&row, scale, size, "closed", &mut groups);
        verify_row(&opened, scale, size, "expanded", &mut groups);
        std::fs::write(self.folder.join("groups.csv"), groups).expect("group geometry");
        let lens = Lens::new(gfx)?;
        let motion = Motion {
            reduced: !st.look.animations,
            ..Default::default()
        };
        let cx = Cx {
            gfx,
            st,
            scale,
            lens: &lens,
            motion,
            ctx,
        };
        let mut bars = Vec::new();
        let mut target = None;
        let mut hits = String::from("island,index,left,top,width,height,hit_points,label\n");
        let mut cells = Vec::new();
        let mut apps = 0;
        for &(island, at) in &row {
            let what = What::Island(island);
            let b = Surface::new(&cx, style, size, &what, at, st.cfg.bar.edge.anchor())?;
            root.Children()?.InsertAtTop(&b.glass.root)?;
            b.glass.hide()?;
            if matches!(island, Island::Apps | Island::Status) {
                for (index, p) in b.page.order().into_iter().enumerate() {
                    let s = b.page.spot(p).unwrap();
                    let t = b.page.place(p).unwrap();
                    let r = px(t.offset(at.x, at.y), scale);
                    // Integral physical pointer samples go through the same
                    // local coordinate conversion and Page hit path as input.
                    let side = scale.ceil();
                    let points = [
                        (r.cx(), r.cy()),
                        (r.x + side, r.cy()),
                        (r.right() - side, r.cy()),
                        (r.cx(), r.y + side),
                        (r.cx(), r.bottom() - side),
                    ];
                    for (x, y) in points {
                        let (lx, ly) = b
                            .local(x.floor() / scale, y.floor() / scale)
                            .expect("target inside bar");
                        assert_eq!(
                            b.page.hit(lx, ly),
                            Some(p),
                            "{island:?} {p:?} at {x},{y} scale={scale}"
                        );
                    }
                    assert!(!s.label.is_empty() && t.w >= 23.99 && t.h >= 23.99);
                    let label = s.label.replace('"', "\"\"");
                    writeln!(
                        hits,
                        "{island:?},{index},{},{},{},{},5,\"{label}\"",
                        r.x, r.y, r.w, r.h
                    )
                    .unwrap();
                    cells.push(r);
                    if island == Island::Apps {
                        apps += 1;
                    }
                    if island == Island::Status
                        && matches!(s.act, Act::Toggle(What::Quick(Quick::Main)))
                    {
                        target = Some((bars.len(), p, t.center_point(), r));
                    }
                }
            }
            bars.push((island, b));
        }
        assert!(apps > 0);
        std::fs::write(self.folder.join("hits.csv"), hits).expect("button geometry");
        let (status, place, point, roi) = target.expect("Quick settings button");
        writeln!(self.log,"size={size:?} scale={scale} targets={} apps={apps} groups={} expanded={} compact={} reduced={}",cells.len(),row.len(),opened.len(),st.cfg.bar.meters==smooth_core::config::Meters::Compact,motion.reduced).unwrap();
        let (session, pool, copy) = self.start(gfx, root, size.0 as u32, size.1 as u32)?;
        self.stage = "Status interaction";
        let mut times = String::from("phase,elapsed_us,system_100ns,coverage\n");
        // Measure the middle of the moving panel, away from displaced
        // neighbors. A buffered frame from the previous commit must not
        // be mistaken for motion just because its timestamp is recent.
        let panel = px(at, scale);
        let probe = rect(panel.x + panel.w * 0.20, panel.y, panel.w * 0.60, panel.h);
        let mut shots = vec![];
        for (phase, ms) in [
            ("wall", 370),
            ("rest", 570),
            ("hover", 370),
            ("held", 260),
            ("expanded", 1020),
            ("restored", 1010),
            // Close a second time while the first spring is still moving.
            ("interrupt", 96),
            ("reversed", 950),
        ] {
            match phase {
                "rest" => {
                    for (_, b) in &bars {
                        b.glass.show()?;
                    }
                }
                "hover" => {
                    bars[status]
                        .1
                        .glass
                        .light(Some((point.0 * scale, point.1 * scale)), motion.follow())?;
                    bars[status].1.page.hover(&cx, Some(place))?;
                }
                "held" => bars[status].1.page.press(&cx, place, Some(point))?,
                "expanded" | "restored" | "interrupt" | "reversed" => {
                    let opening = matches!(phase, "expanded" | "interrupt");
                    let active = if opening { &opened } else { &row };
                    let cx = Cx {
                        gfx,
                        st,
                        scale,
                        lens: &lens,
                        motion,
                        ctx: if opening { expanded } else { ctx },
                    };
                    if opening {
                        bars[status].1.page.press(&cx, place, None)?;
                        bars[status].1.page.hover(&cx, None)?;
                        bars[status].1.glass.light(None, motion.follow())?;
                    }
                    for (i, b) in &mut bars {
                        let Some((_, r)) = active.iter().find(|p| p.0 == *i) else {
                            continue;
                        };
                        let what = if opening && *i == Island::Status {
                            quick.clone()
                        } else {
                            What::Island(*i)
                        };
                        let spring = if !opening && r.w <= b.rect.w && r.h <= b.rect.h {
                            motion.retreat()
                        } else {
                            motion.panel()
                        };
                        b.update(&cx, &what, *r, views::topic::ALL, spring)?;
                        assert_eq!(b.glass.target().rect, px(*r, scale));
                    }
                    for (i, b) in &bars {
                        if !active.iter().any(|p| p.0 == *i) {
                            let duration = crate::bar_spacing::timing(
                                &bars,
                                *i,
                                b.glass.shape(Instant::now()).rect,
                                scale,
                                false,
                                motion,
                            );
                            writeln!(self.log, "{i:?} leaves in {} us", duration.as_micros())
                                .unwrap();
                            assert!(motion.reduced || duration < motion.popover());
                            b.glass.pop_out(duration)?;
                        } else if !opening && !opened.iter().any(|p| p.0 == *i) {
                            let r = b.rect;
                            let delay = crate::bar_spacing::timing(
                                &bars,
                                *i,
                                px(r, scale),
                                scale,
                                true,
                                motion,
                            );
                            let now = Instant::now();
                            let eligible = now + delay;
                            let target = px(r, scale);
                            // Even if arrival falls between two captured frames, check
                            // the same CPU-side shape used for pointer hit testing.
                            let mut min_gap = f32::INFINITY;
                            for (_, peer) in bars.iter().filter(|(other, _)| *other != *i) {
                                for sample in 0..=400 {
                                    let t = eligible + Duration::from_millis(2 * sample);
                                    let at = peer.glass.shape(t).rect;
                                    min_gap = min_gap
                                        .min((at.x - target.right()).max(target.x - at.right()));
                                }
                            }
                            writeln!(self.log, "{phase} {i:?} min_gap_px={min_gap:.3}").unwrap();
                            assert!(min_gap >= 3.9 * scale, "{i:?} eligible too early");
                            writeln!(self.log, "{i:?} returns after {} us", delay.as_micros())
                                .unwrap();
                            b.glass.pop_in_after(
                                px(r, scale).center_point(),
                                motion.popover(),
                                delay,
                            )?;
                            if phase == "restored" || motion.reduced {
                                assert_eq!(delay.is_zero(), motion.reduced);
                            }
                            assert_eq!(b.glass.waiting(), !delay.is_zero());
                            assert_eq!(b.local(r.cx(), r.cy()).is_none(), !delay.is_zero());
                        }
                    }
                    if opening {
                        let v = &bars[status].1.glass.root;
                        root.Children()?.Remove(v)?;
                        root.Children()?.InsertAtTop(v)?;
                    }
                }
                _ => {}
            }
            let _commit = gfx.compositor.RequestCommitAsync()?;
            let start = Instant::now();
            let mut final_frame = None;
            let mut first = None;
            let mut mid = None;
            while start.elapsed() < Duration::from_millis(ms)
                || final_frame.is_none() && start.elapsed() < Duration::from_secs(2)
            {
                pump();
                for (_, b) in &mut bars {
                    let _ = b.tick(Instant::now());
                }
                if let Ok(frame) = pool.TryGetNextFrame() {
                    let stamp = frame.SystemRelativeTime()?.Duration;
                    let offset = stamp - *first.get_or_insert(stamp);
                    let image = copy.read(&frame)?;
                    frame.Close()?;
                    let coverage =
                        if matches!(phase, "expanded" | "restored" | "interrupt" | "reversed") {
                            changed(&shots[0], &image, probe).0 as f32 / (probe.w * probe.h)
                        } else {
                            0.
                        };
                    writeln!(
                        times,
                        "{phase},{},{stamp},{coverage:.4}",
                        start.elapsed().as_micros()
                    )
                    .unwrap();
                    if !motion.reduced && (0.25..0.85).contains(&coverage) {
                        let score = (coverage - 0.55).abs();
                        if mid.as_ref().is_none_or(|(best, _, _)| score < *best) {
                            mid = Some((score, offset, image.clone()));
                        }
                    }
                    final_frame = Some(image);
                }
                std::thread::sleep(Duration::from_millis(2));
            }
            if let Some((_, offset, image)) = mid {
                os::image::save_png(&self.folder.join(format!("bar-{phase}-mid.png")), &image)?;
                writeln!(self.log, "{phase} mid offset_100ns={offset}").unwrap();
            }
            writeln!(self.log, "{phase} observed={}", final_frame.is_some()).unwrap();
            let image = final_frame.ok_or_else(|| Error::from(E_FAIL))?;
            shots.push(image);
        }
        session.Close()?;
        pool.Close()?;
        self.stage = "validate Status target";
        std::fs::write(self.folder.join("bar-times.csv"), times).expect("timestamps");
        for (image, phase) in shots.iter().zip([
            "wall",
            "rest",
            "hover",
            "held",
            "expanded",
            "restored",
            "interrupt",
            "reversed",
        ]) {
            if phase != "wall" {
                os::image::save_png(&self.folder.join(format!("bar-{phase}.png")), image)?;
            }
        }
        for (_, b) in &bars {
            assert!(b.glass.visible() && !b.glass.waiting());
        }
        let hover = changed(&shots[1], &shots[2], roi);
        let press = changed(&shots[2], &shots[3], roi);
        let restore = changed(&shots[1], &shots[5], rect(0., 0., size.0, size.1));
        let reversal = changed(&shots[1], &shots[7], rect(0., 0., size.0, size.1));
        writeln!(
            self.log,
            "hover={hover:?} press={press:?} restore={restore:?} reversed={reversal:?}"
        )
        .unwrap();
        for r in cells {
            assert!(
                changed(&shots[0], &shots[1], r).0 > 12,
                "hidden target {r:?}"
            );
        }
        assert!(hover.0 > 10 && press.0 > 10 && restore.1 < 1.5 && reversal.1 < 1.5);
        Ok(())
    }
}
