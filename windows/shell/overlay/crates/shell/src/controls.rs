//! Compositor-owned interactive parts. Input moves a clip, a knob or a
//! prepared visual. The UI thread does not integrate a spring or rasterize
//! the page for every pointer sample. See also Glasmio's VolumeSlider.
use crate::state::Slide;
use crate::surface::{px, Cx};
use crate::ui::{g, Kind as ButtonKind, Ui};
use smooth_compose::glass::{go, scale};
use smooth_compose::parts::{glide, Frame};
use smooth_compose::{
    lens::{Control, Light},
    Bitmap, Layer,
};
use smooth_core::color::{rgb, Color, Palette};
use smooth_core::{rect, Rect};
use std::rc::{Rc, Weak};
use std::time::Duration;
use windows::core::*;
use windows::UI::Composition::*;
use windows_numerics::{Vector2, Vector3};

#[derive(Clone, PartialEq)]
pub struct Tile {
    pub glyph: char,
    pub label: String,
    pub detail: Option<String>,
    pub on: bool,
    pub more: bool,
}

impl Tile {
    pub fn paint(&self, ui: &Ui, r: Rect) {
        let c = ui.c;
        if let Some(sub) = &self.detail {
            let tint = c
                .accent
                .mix(c.card, 0.28)
                .alpha(if c.dark { 0.23 } else { 0.135 });
            if ui.control(r, 21., Control::Tile) {
                if self.on {
                    ui.p.fill(r, 21., c.accent.alpha(if c.dark { 0.085 } else { 0.055 }));
                }
            } else {
                ui.lens(r, 21., if self.on { tint } else { c.card });
            }
            let mut a = r.inset(11., 0.);
            let icon = a.cut_left(36.).center(36., 36.);
            if self.on {
                if !ui.control(icon, 18., Control::tinted(c.accent)) {
                    ui.p.fill(icon, 18., c.accent);
                }
            } else {
                ui.p.fill(icon, 18., c.track);
            }
            ui.p.icon(
                self.glyph,
                icon,
                19.,
                if self.on { c.on_accent } else { c.text },
            );
            a.cut_left(9.);
            if self.more {
                ui.p.icon(g::RIGHT, a.cut_right(16.), 11., c.dim);
            }
            ui.text(
                &self.label,
                rect(a.x, a.cy() - 18., a.w, 18.),
                14.,
                600,
                c.text,
            );
            ui.text(sub, rect(a.x, a.cy() + 1., a.w, 17.), 12.5, 400, c.text);
        } else {
            // A positive state has an unmistakable filled silhouette
            // in both themes. Do not rely on a small hue change alone.
            let accent = if self.on && ui.glass() {
                ui.p.fill(r, 21., Color::WHITE.alpha(0.95));
                let mut a = c.accent;
                for _ in 0..12 {
                    if a.contrast(Color::WHITE) >= 3.5 {
                        break;
                    }
                    a = a.mix(Color::BLACK, 0.12);
                }
                a
            } else {
                if self.on {
                    ui.p.fill(r, 21., c.accent);
                } else if !ui.control(r, 21., Control::Tile) {
                    ui.lens(r, 21., c.card);
                }
                c.on_accent
            };
            ui.p.icon(
                self.glyph,
                rect(r.x, r.y + 9., r.w, 25.),
                19.,
                if self.on { accent } else { c.text },
            );
            ui.center(
                &self.label,
                rect(r.x + 3., r.bottom() - 24., r.w - 6., 16.),
                12.,
                if self.on { 600 } else { 400 },
                if self.on {
                    if ui.glass() {
                        rgb(0x17171a)
                    } else {
                        c.on_accent
                    }
                } else {
                    c.text
                },
            );
        }
    }
}

#[derive(Clone, PartialEq)]
pub enum Piece {
    Tile(Tile),
    Button {
        glyph: Option<char>,
        caption: String,
        kind: ButtonKind,
    },
    Rail(Slide),
    Meter {
        slide: Slide,
        glyph: char,
    },
    Segment,
    Tabs(Vec<(String, bool)>),
    Switch,
}

#[derive(Clone)]
pub struct Part {
    pub piece: Piece,
    pub index: usize,
    pub area: Rect,
    pub value: f32,
}

impl Part {
    fn paint(&self, ui: &mut Ui, fill: bool) {
        let r = ui.p.area();
        match &self.piece {
            Piece::Tile(tile) => tile.paint(ui, r),
            Piece::Button {
                glyph,
                caption,
                kind,
            } => ui.paint_button(r, *glyph, caption, *kind),
            Piece::Rail(kind) => crate::rail::paint(ui, r, kind, if fill { 1. } else { 0. }, false),
            Piece::Meter { glyph, .. } => ui.meter(r, if fill { 1. } else { 0. }, *glyph),
            Piece::Segment => ui.selection(r),
            Piece::Tabs(keys) => {
                if fill {
                    for (cell, (label, on)) in r.columns(keys.len(), 0.).into_iter().zip(keys) {
                        ui.tab_caption(cell.inset(2., 2.), label, *on);
                    }
                } else {
                    ui.tab_track(r);
                }
            }
            Piece::Switch => {
                ui.p.fill(r, r.h * 0.5, smooth_compose::switch::tint(ui.c.dark, false))
            }
        }
    }
}

// GlasmioVolumeSlider stretches on overdrag and compresses vertically.
// The Windows taskbar can abut other controls, so cap displacement by
// actual free space instead of using 50 points of travel on a phone.
pub fn stretch(extra: f32, width: f32, height: f32) -> (f32, f32, f32) {
    let distance = extra.abs();
    let limit = (width * 0.04).min(10.);
    let amount = limit * distance / (distance + 34.);
    let x = 1. + amount / width.max(1.);
    let y = 1. - (amount / 50.) * 0.08_f32.max(4. / height.max(1.));
    (x, y, amount * extra.signum() * 0.27)
}

pub fn value_at(r: Rect, inset: bool, x: f32) -> f32 {
    let v = if inset && r.w > r.h {
        (x - r.x - r.h * 0.5) / (r.w - r.h)
    } else {
        (x - r.x) / r.w.max(1.)
    };
    v.clamp(0., 1.)
}

pub fn selection_color(palette: &Palette, opaque: bool) -> Color {
    match (palette.dark, opaque) {
        (false, _) => Color::WHITE,
        (true, false) => Color::WHITE.alpha(0.26),
        (true, true) => rgb(0x5a5a5f),
    }
}

// Layering matters: the plate transmits a refracted image, the selector
// glides over it and labels stay sharp on a separate layer above both.
struct Tabs {
    indicator: Frame,
    labels: Layer,
}

struct VisualPart {
    part: Part,
    frame: ContainerVisual,
    back: Layer,
    fill: Option<(Layer, InsetClip)>,
    tabs: Option<Tabs>,
    toggle: Option<crate::switch::Toggle>,
    knob: Option<crate::rail::Knob>,
    palette: Palette,
    target: Rect,
    origin: Option<(f32, f32, bool)>,
    map: Weak<Bitmap>,
    scale: f32,
    last_extra: i32,
    dragging: bool,
    opacity: bool,
    down: bool,
}

impl VisualPart {
    fn new(cx: &Cx, part: &Part, light: Option<&Light>) -> Result<Self> {
        let frame = cx.gfx.compositor.CreateContainerVisual()?;
        let back = cx.gfx.layer()?;
        frame.Children()?.InsertAtTop(&back.visual)?;
        let fill = if matches!(part.piece, Piece::Meter { .. } | Piece::Rail(_)) {
            let top = cx.gfx.layer()?;
            let clip = cx.gfx.compositor.CreateInsetClip()?;
            top.visual.SetClip(&clip)?;
            frame.Children()?.InsertAtTop(&top.visual)?;
            Some((top, clip))
        } else {
            None
        };
        let tabs = if matches!(part.piece, Piece::Tabs(_)) {
            let indicator = Frame::new(cx.gfx, (1., 1.), 0., Color::WHITE)?;
            let labels = cx.gfx.layer()?;
            frame.Children()?.InsertAtTop(&indicator.visual)?;
            frame.Children()?.InsertAtTop(&labels.visual)?;
            Some(Tabs { indicator, labels })
        } else {
            None
        };
        let toggle = if matches!(part.piece, Piece::Switch) {
            Some(crate::switch::Toggle::new(cx, &frame)?)
        } else {
            None
        };
        let knob = if matches!(part.piece, Piece::Rail(_)) {
            Some(crate::rail::Knob::new(cx, &frame)?)
        } else {
            None
        };
        let mut v = Self {
            knob,
            toggle,
            tabs,
            part: part.clone(),
            frame,
            back,
            fill,
            palette: cx.st.pal,
            target: Default::default(),
            origin: None,
            map: Weak::new(),
            scale: 0.,
            last_extra: 0,
            dragging: false,
            opacity: false,
            down: false,
        };
        v.update(cx, part, light, true)?;
        Ok(v)
    }
    fn update(&mut self, cx: &Cx, next: &Part, light: Option<&Light>, first: bool) -> Result<()> {
        let r = px(next.area, cx.scale);
        let opaque =
            !cx.st.look.transparency || cx.st.cfg.look.glass == smooth_core::config::Glass::Solid;
        let resized = first || self.target.w != r.w || self.target.h != r.h;
        let origin = light.map(|m| (m.origin.0 + r.x, m.origin.1 + r.y, m.transmit));
        let map = light.map_or_else(Weak::new, |m| Rc::downgrade(&m.map));
        if resized
            || !map.ptr_eq(&self.map)
            || cx.scale != self.scale
            || self.origin != origin
            || self.back.stale()
            || self.palette != cx.st.pal
            || self.opacity != opaque
            || next.piece != self.part.piece
        {
            self.frame.SetSize(Vector2 { X: r.w, Y: r.h })?;
            self.frame.SetCenterPoint(Vector3 {
                X: r.w * 0.5,
                Y: r.h * 0.5,
                Z: 0.,
            })?;
            let draw = |l: &Layer, full| {
                l.paint(r.w / cx.scale, r.h / cx.scale, cx.scale, |p| {
                    p.light = light.map(|m| m.offset(r.x, r.y));
                    let mut ui = Ui::new(p, cx.st, cx.ctx);
                    next.paint(&mut ui, full);
                })
            };
            draw(&self.back, false)?;
            if let Some((top, _)) = &self.fill {
                draw(top, true)?;
            }
            if let (Some(tabs), Piece::Tabs(keys)) = (&self.tabs, &next.piece) {
                let marker = &tabs.indicator;
                let area = rect(0., 0., r.w / cx.scale, r.h / cx.scale);
                marker.visual.SetSize(Vector2 { X: r.w, Y: r.h })?;
                marker.color(cx.gfx, selection_color(&cx.st.pal, opaque))?;
                if let Some(on) = keys.iter().position(|(_, on)| *on) {
                    let cell = px(area.columns(keys.len(), 0.)[on].inset(2., 2.), cx.scale);
                    let spring = if resized { None } else { cx.motion.follow() };
                    marker.go(cell, cell.h * 0.5, spring, Duration::ZERO)?;
                } else {
                    marker.hide(Duration::ZERO)?;
                }
                draw(&tabs.labels, true)?;
            }
            if let Some(t) = &mut self.toggle {
                t.layout(cx, r, next.value)?;
                self.down = false;
            }
            if let (Some(k), Piece::Rail(s)) = (&mut self.knob, &next.piece) {
                k.layout(cx, r, s, next.value)?;
                self.dragging = false;
            }
            self.origin = origin;
            self.map = map;
            self.scale = cx.scale;
            self.palette = cx.st.pal;
            self.opacity = opaque;
        } else if next.value != self.part.value {
            if let Some(k) = &mut self.knob {
                if !self.dragging {
                    k.update(cx.motion, next.value)?;
                }
            }
            if let Some(t) = &mut self.toggle {
                t.commit(cx.motion, next.value)?;
            }
        }
        if first || r.x != self.target.x || r.y != self.target.y {
            let spring = if !first && matches!(next.piece, Piece::Segment) {
                cx.motion.follow()
            } else {
                None
            };
            glide(&self.frame, r.x, r.y, spring)?;
        }
        self.target = r;
        if self.knob.is_some() && self.dragging {
            // A clock or media refresh may redraw the underlying page.
            // The in-flight gesture still owns this knob until release.
            return Ok(());
        }
        if let Some((_, clip)) = &self.fill {
            let right = (r.w * (1. - next.value)).round().max(0.);
            if resized || self.dragging || cx.motion.reduced {
                clip.StopAnimation(h!("RightInset"))?;
                clip.SetRightInset(right)?;
            } else if self.part.value != next.value {
                go(
                    clip,
                    h!("RightInset"),
                    None,
                    right,
                    cx.motion.level(),
                    Duration::ZERO,
                )?;
            }
        }
        self.part = next.clone();
        Ok(())
    }

    fn press(&mut self, cx: &Cx, down: bool) -> Result<()> {
        let motion = cx.motion;
        if let Some(toggle) = &mut self.toggle {
            self.down = down;
            return toggle.press(cx, down, self.opacity, self.part.value);
        }
        if self.down == down || motion.reduced {
            return Ok(());
        }
        self.down = down;
        let spring = if down {
            motion.feedback()
        } else {
            motion.release()
        };
        if let Some(tabs) = &self.tabs {
            return tabs
                .indicator
                .squeeze(if down { -1.5 * self.scale } else { 0. }, spring);
        }
        let lift = 1. + (4. / self.part.area.w.max(1.)).min(0.055);
        scale(
            &self.frame,
            None,
            if down { lift } else { 1. },
            spring,
            Duration::ZERO,
        )
    }
    fn slide(&mut self, cx: &Cx, value: f32, extra: Option<f32>) -> Result<bool> {
        let motion = cx.motion;
        let Some((_, clip)) = &self.fill else {
            return Ok(false);
        };
        let starting = !self.dragging;
        self.dragging = extra.is_some();
        if starting {
            clip.StopAnimation(h!("RightInset"))?;
        }
        self.part.value = value.clamp(0., 1.);
        clip.SetRightInset((self.target.w * (1. - self.part.value)).round())?;
        if let (Some(knob), Piece::Rail(kind)) = (&mut self.knob, &self.part.piece) {
            knob.drag(cx, kind, self.opacity, self.part.value, self.dragging)?;
            return Ok(true);
        }
        let travel = extra.unwrap_or_default().round() as i32;
        if !motion.reduced && (starting || travel != self.last_extra || !self.dragging) {
            let (sx, sy, shift) = stretch(travel as f32, self.part.area.w, self.part.area.h);
            let spring = if self.dragging {
                motion.level()
            } else {
                motion.release()
            };
            let px = self.target.w / self.part.area.w.max(1.);
            go(&self.frame, h!("Scale.X"), None, sx, spring, Duration::ZERO)?;
            go(
                &self.frame,
                h!("Scale.Y"),
                None,
                if self.dragging { sy * 1.035 } else { sy },
                spring,
                Duration::ZERO,
            )?;
            go(
                &self.frame,
                h!("Offset.X"),
                None,
                self.target.x + shift * px,
                spring,
                Duration::ZERO,
            )?;
        }
        self.last_extra = travel;
        Ok(true)
    }
}

#[derive(Default)]
pub struct Parts(Vec<VisualPart>);

impl Parts {
    /// Detached only after the page has faded away. Preserve the drawing
    /// surfaces but discard hover, squeeze, drag and in-flight fill clips.
    pub fn detach(&mut self, host: &ContainerVisual) -> Result<()> {
        let children = host.Children()?;
        let mut pixels = 0.;
        for item in &mut self.0 {
            pixels += item.target.w
                * item.target.h
                * if item.fill.is_some() || item.tabs.is_some() {
                    2.
                } else {
                    1.
                };
            // Cap temporary reuse at 4 MiB of BGRA payload per display.
            if pixels > 1_048_576. {
                self.0.clear();
                break;
            }
            children.Remove(&item.frame)?;
        }
        Ok(())
    }
    pub fn attach(&mut self, host: &ContainerVisual) -> Result<()> {
        let children = host.Children()?;
        for item in &mut self.0 {
            if item.back.stale() || item.tabs.as_ref().is_some_and(|t| t.labels.stale()) {
                return Err(windows::Win32::Foundation::E_FAIL.into());
            }
            if let Some((l, clip)) = &item.fill {
                if l.stale() {
                    return Err(windows::Win32::Foundation::E_FAIL.into());
                }
                clip.StopAnimation(h!("RightInset"))?;
                clip.SetRightInset((item.target.w * (1. - item.part.value)).round())?;
            }
            for property in [
                h!("Scale.X"),
                h!("Scale.Y"),
                h!("Scale"),
                h!("Offset.X"),
                h!("Offset.Y"),
                h!("Offset"),
            ] {
                item.frame.StopAnimation(property)?;
            }
            item.frame.SetScale(Vector3 {
                X: 1.,
                Y: 1.,
                Z: 1.,
            })?;
            item.frame.SetOffset(Vector3 {
                X: item.target.x,
                Y: item.target.y,
                Z: 0.,
            })?;
            // A recycled carriage must not keep the previous press.
            if item.knob.is_some() || item.toggle.is_some() {
                item.scale = 0.;
            }
            item.down = false;
            item.dragging = false;
            item.last_extra = 0;
            children.InsertAtTop(&item.frame)?;
        }
        Ok(())
    }
    pub fn update(
        &mut self,
        cx: &Cx,
        host: &ContainerVisual,
        parts: &[Part],
        light: Option<&Light>,
    ) -> Result<()> {
        let kids = host.Children()?;
        let mut stale = std::mem::take(&mut self.0);
        for p in parts {
            let list = &mut self.0;
            if let Some(i) = stale.iter().position(|v| {
                v.part.index == p.index
                    && std::mem::discriminant(&v.part.piece) == std::mem::discriminant(&p.piece)
            }) {
                let mut item = stale.swap_remove(i);
                item.update(cx, p, light, false)?;
                list.push(item);
            } else {
                let item = VisualPart::new(cx, p, light)?;
                if matches!(p.piece, Piece::Segment) {
                    kids.InsertAtBottom(&item.frame)?;
                } else {
                    kids.InsertAtTop(&item.frame)?;
                }
                list.push(item);
            }
        }
        for old in stale {
            kids.Remove(&old.frame)?;
        }
        Ok(())
    }
    pub fn toggle(&mut self, index: usize, value: f32) -> Result<bool> {
        if let Some(toggle) = self
            .0
            .iter_mut()
            .find(|v| v.part.index == index && v.down && v.toggle.is_some())
            .and_then(|v| v.toggle.as_mut())
        {
            toggle.preview(value)?;
            return Ok(true);
        }
        Ok(false)
    }
    pub fn press(&mut self, cx: &Cx, index: usize, down: bool) -> Result<()> {
        if let Some(v) = self.0.iter_mut().find(|v| match &v.part.piece {
            Piece::Tabs(labels) => (v.part.index..v.part.index + labels.len()).contains(&index),
            Piece::Tile(_) | Piece::Switch | Piece::Button { .. } => v.part.index == index,
            _ => false,
        }) {
            v.press(cx, down)?;
        }
        Ok(())
    }
    pub fn slide(
        &mut self,
        cx: &Cx,
        index: usize,
        kind: &Slide,
        value: f32,
        extra: Option<f32>,
    ) -> Result<bool> {
        if let Some(v) = self.0.iter_mut().find(|v| {
            v.part.index == index && matches!(&v.part.piece,Piece::Meter{slide,..} | Piece::Rail(slide) if slide==kind)
        }) {
            return v.slide(cx, value, extra);
        }
        Ok(false)
    }
}
