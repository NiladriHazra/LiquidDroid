//! The switch has a narrow track, a travelling white core, and an optical
//! layer that replaces the core while held. The app owns the value. A drag
//! is a local preview until input.rs confirms release on the original row.
use crate::surface::Cx;
use smooth_compose::{
    glass::{fade, go},
    parts::Frame,
    switch::*,
    Layer,
};
use smooth_core::{color::Color, rect, Rect};
use smooth_motion::Motion;
use std::time::Duration;
use windows::core::*;
use windows::UI::Composition::*;
use windows_numerics::{Vector2, Vector3};

pub struct Toggle {
    active: Frame,
    carriage: ContainerVisual,
    core: Frame,
    optics: Option<(ContainerVisual, Layer, Layer)>,
    track: (f32, f32),
    value: f32,
    following: bool,
}

fn scale(x: f32, y: f32) -> Vector3 {
    Vector3 { X: x, Y: y, Z: 1. }
}
fn position(x: f32, y: f32) -> Vector3 {
    Vector3 { X: x, Y: y, Z: 0. }
}

impl Toggle {
    pub fn new(cx: &Cx, host: &ContainerVisual) -> Result<Self> {
        let active = Frame::new(cx.gfx, (1., 1.), 0., tint(cx.st.pal.dark, true))?;
        let carriage = cx.gfx.compositor.CreateContainerVisual()?;
        let core = Frame::new(cx.gfx, (1., 1.), 0., Color::WHITE)?;
        let children = host.Children()?;
        children.InsertAtTop(&active.visual)?;
        children.InsertAtTop(&carriage)?;
        carriage.Children()?.InsertAtTop(&core.visual)?;
        Ok(Self {
            active,
            carriage,
            core,
            optics: None,
            track: (1., 1.),
            value: 0.,
            following: false,
        })
    }
    pub fn layout(&mut self, cx: &Cx, at: Rect, on: f32) -> Result<()> {
        let (w, h) = (at.w, at.h);
        self.track = (w, h);
        let k = w / 63.;
        self.active.visual.SetSize(Vector2 { X: w, Y: h })?;
        self.active.color(cx.gfx, tint(cx.st.pal.dark, true))?;
        self.active
            .go(rect(0., 0., w, h), h * 0.5, None, Duration::ZERO)?;
        let (tw, th) = ((AT_REST.0 * k).round(), (AT_REST.1 * k).round());
        let size = Vector2 { X: tw, Y: th };
        self.carriage.SetSize(size)?;
        self.core.visual.SetSize(size)?;
        self.carriage.SetCenterPoint(position(tw * 0.5, th * 0.5))?;
        self.core
            .go(rect(0., 0., tw, th), th * 0.5, None, Duration::ZERO)?;
        if let Some((old, _, _)) = self.optics.take() {
            self.carriage.Children()?.Remove(&old)?;
        }
        self.carriage.StopAnimation(h!("Scale.X"))?;
        self.carriage.StopAnimation(h!("Scale.Y"))?;
        self.carriage.SetScale(scale(1., 1.))?;
        self.core.visual.StopAnimation(h!("Opacity"))?;
        self.core.visual.SetOpacity(1.)?;
        self.show(on, None)
    }

    fn show(&mut self, v: f32, motion: Option<Motion>) -> Result<()> {
        let v = v.clamp(0., 1.);
        let (w, h) = self.track;
        let k = w / 63.;
        let tw = (AT_REST.0 * k).round();
        let th = (AT_REST.1 * k).round();
        let x = ((20.5 + v * 22.) * k - tw * 0.5).round();
        let y = ((h - th) * 0.5).round();
        if let Some(m) = motion.filter(|m| !m.reduced) {
            go(
                &self.carriage,
                h!("Offset.X"),
                None,
                x,
                m.travel(),
                Duration::ZERO,
            )?;
            fade(&self.active.visual, None, v, m.content_in(), Duration::ZERO)?;
            self.following = false;
        } else {
            if !self.following {
                self.carriage.StopAnimation(h!("Offset.X"))?;
                self.active.visual.StopAnimation(h!("Opacity"))?;
                self.following = true;
            }
            self.carriage.SetOffset(position(x, y))?;
            self.active.visual.SetOpacity(v)?;
        }
        if let Some((_, off, on)) = &self.optics {
            off.visual.SetOpacity(1. - v)?;
            on.visual.SetOpacity(v)?;
        }
        self.value = v;
        Ok(())
    }

    /// One lazily created pair per held control. Press and travel use
    /// transforms and opacity only. Nothing redraws under an idle pointer.
    fn prepare(&mut self, cx: &Cx) -> Result<()> {
        if self.optics.is_some() {
            return Ok(());
        }
        let host = cx.gfx.compositor.CreateContainerVisual()?;
        let k = self.track.0 / 63.;
        let (w, h) = ((PLATE.0 * k).round(), (PLATE.1 * k).round());
        let (tw, th) = ((AT_REST.0 * k).round(), (AT_REST.1 * k).round());
        let paint = |on: bool| -> Result<Layer> {
            let art = lifted(w as u32, h as u32, cx.st.pal.dark, on).ok_or_else(Error::empty)?;
            let l = cx.gfx.layer()?;
            l.paint(w, h, 1., |p| p.blit(&art, p.area(), 1.))?;
            l.visual
                .SetOpacity(if on { self.value } else { 1. - self.value })?;
            host.Children()?.InsertAtTop(&l.visual)?;
            Ok(l)
        };
        let (off, on) = (paint(false)?, paint(true)?);
        host.SetSize(Vector2 { X: w, Y: h })?;
        host.SetCenterPoint(position(w * 0.5, h * 0.5))?;
        host.SetOffset(position((tw - w) * 0.5, (th - h) * 0.5))?;
        host.SetScale(scale(AT_REST.0 / HELD.0, AT_REST.1 / HELD.1))?;
        host.SetOpacity(0.)?;
        self.carriage.Children()?.InsertAtBottom(&host)?;
        self.optics = Some((host, off, on));
        Ok(())
    }
    pub fn press(&mut self, cx: &Cx, down: bool, opaque: bool, committed: f32) -> Result<()> {
        let m = cx.motion;
        let down = down && !m.reduced;
        let spring = if down { m.lift() } else { m.release() };
        if down && !opaque {
            self.prepare(cx)?;
        }
        let clear = down && !opaque;
        let time = if m.reduced {
            Duration::ZERO
        } else {
            Duration::from_millis(if down { 110 } else { 145 })
        };
        if let Some((host, _, _)) = &self.optics {
            fade(
                host,
                None,
                if clear { 1. } else { 0. },
                time,
                Duration::ZERO,
            )?;
        }
        fade(
            &self.core.visual,
            None,
            if clear { 0. } else { 1. },
            time,
            Duration::ZERO,
        )?;
        let (sx, sy) = if clear {
            (HELD.0 / AT_REST.0, HELD.1 / AT_REST.1)
        } else if down {
            (1.14, 1.14)
        } else {
            (1., 1.)
        };
        go(
            &self.carriage,
            h!("Scale.X"),
            None,
            sx,
            spring,
            Duration::ZERO,
        )?;
        go(
            &self.carriage,
            h!("Scale.Y"),
            None,
            sy,
            spring,
            Duration::ZERO,
        )?;
        if !down && self.value != committed {
            self.show(committed, Some(m))?;
        }
        Ok(())
    }
    pub fn commit(&mut self, m: Motion, value: f32) -> Result<()> {
        self.show(value, Some(m))
    }
    pub fn preview(&mut self, value: f32) -> Result<()> {
        if self.value != value {
            self.show(value, None)?;
        }
        Ok(())
    }
}
