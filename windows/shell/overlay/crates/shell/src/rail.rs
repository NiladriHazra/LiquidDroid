//! Thin tracks use LiquidDroid's 37 × 24 contact geometry, scaled for
//! seek and mixer rows. Both halves of the raised glass are prefiltered.
//! A drag only moves the thumb and three clips in Windows Composition.
use crate::state::{Slide, State};

#[derive(Clone)]
struct Media {
    app: String,
    title: String,
    artist: String,
    duration: f64,
}
/// No stale seek when the session, track or seekability changes mid-drag.
/// Text is shared in memory for the duration of this gesture only.
#[derive(Clone)]
pub struct Contact {
    pub original: f32,
    media: Option<std::rc::Rc<Media>>,
    setting: Option<f32>,
}
fn setting(st: &State, kind: &Slide) -> Option<f32> {
    match kind {
        Slide::Tint => Some(st.cfg.look.tint),
        Slide::IconSize => Some(st.cfg.bar.icon_size),
        _ => None,
    }
}
impl Contact {
    pub fn begin(st: &State, kind: &Slide, original: f32) -> Self {
        let media = st
            .track
            .as_ref()
            .filter(|t| matches!(kind, Slide::Seek) && t.can_seek)
            .map(|t| {
                std::rc::Rc::new(Media {
                    app: t.app.clone(),
                    title: t.title.clone(),
                    artist: t.artist.clone(),
                    duration: t.duration,
                })
            });
        Self {
            original,
            media,
            setting: setting(st, kind),
        }
    }
    pub fn current(&self, st: &State, kind: &Slide) -> bool {
        match kind {
            Slide::Seek => self
                .media
                .as_ref()
                .zip(st.track.as_ref())
                .is_some_and(|(m, t)| {
                    t.can_seek
                        && t.app == m.app
                        && t.title == m.title
                        && t.artist == m.artist
                        && t.duration == m.duration
                }),
            Slide::Brightness(monitor) => st.screens.iter().any(|s| s.monitor == *monitor),
            Slide::App(app) => st.sound.sessions.iter().any(|s| s.exe == *app),
            _ => self.setting == setting(st, kind),
        }
    }
}

pub fn read(s: &Slide, width: f32, r: Rect, x: f32) -> f32 {
    match s {
        Slide::Volume | Slide::Brightness(_) => crate::controls::value_at(r, false, x),
        _ => profile(s).value(width, (x - r.x) * width / r.w.max(0.01)),
    }
}
use crate::surface::Cx;
use crate::ui::Ui;
use smooth_compose::glass::{fade, go};
use smooth_compose::switch::{Rail, AT_REST, PLATE};
use smooth_compose::Layer;
use smooth_core::color::{rgb, Color, Palette};
use smooth_core::{rect, Rect};
use smooth_motion::Motion;
use std::time::Duration;
use windows::core::*;
use windows::UI::Composition::*;
use windows_numerics::{Vector2, Vector3};

pub fn profile(s: &Slide) -> Rail {
    match s {
        Slide::Seek => Rail::SEEK,
        Slide::App(_) => Rail::MIXER,
        _ => Rail::SETTINGS,
    }
}
pub fn colors(s: &Slide, c: &Palette) -> [Color; 2] {
    if matches!(s, Slide::Seek) {
        [c.text.alpha(0.20), c.text.alpha(0.94)]
    } else {
        let base = rgb(if c.dark { 0x787880 } else { 0x787878 });
        [base.alpha(if c.dark { 0.36 } else { 0.2 }), c.accent]
    }
}
pub fn paint(ui: &mut Ui, area: Rect, kind: &Slide, v: f32, thumb: bool) {
    let rail = profile(kind);
    let [off, on] = colors(kind, &ui.c);
    let track = area.center(area.w, rail.thickness);
    let q = track.h * 0.5;
    if v < 1. {
        ui.p.fill(track, q, off);
    }
    if v > 0. {
        if v < 1. {
            ui.p.clip(rect(track.x, track.y, track.w * v, track.h));
        }
        ui.p.fill(track, q, on);
        if v < 1. {
            ui.p.unclip();
        }
    }
    if thumb {
        let h = AT_REST.1 * rail.knob / AT_REST.0;
        ui.thumb(
            area.center(rail.knob, h)
                .offset(rail.center(area.w, v) - area.w * 0.5, 0.),
        );
    }
}
fn xyz(x: f32, y: f32, z: f32) -> Vector3 {
    Vector3 { X: x, Y: y, Z: z }
}

struct Lift {
    root: ContainerVisual,
    size: f32,
    sides: [(Layer, InsetClip); 2],
}
pub struct Knob {
    host: ContainerVisual,
    face: Layer,
    geometry: Rail,
    // Physical dimensions of the travel area and the optical sprites.
    area: (f32, f32),
    dpi: f32,
    material: Option<Lift>,
    value: f32,
    down: bool,
    following: bool,
}
impl Knob {
    pub fn new(cx: &Cx, parent: &ContainerVisual) -> Result<Self> {
        let host = cx.gfx.compositor.CreateContainerVisual()?;
        let face = cx.gfx.layer()?;
        host.Children()?.InsertAtTop(&face.visual)?;
        parent.Children()?.InsertAtTop(&host)?;
        Ok(Self {
            host,
            face,
            geometry: Rail::SETTINGS,
            area: (0., 0.),
            dpi: 1.,
            material: None,
            value: 0.,
            down: false,
            following: false,
        })
    }
    pub fn layout(&mut self, cx: &Cx, r: Rect, kind: &Slide, v: f32) -> Result<()> {
        if let Some(lift) = self.material.take() {
            self.host.Children()?.Remove(&lift.root)?;
        }
        self.dpi = cx.scale;
        self.geometry = profile(kind);
        self.area = (r.w, r.h);
        let k = self.geometry.knob / AT_REST.0 * cx.scale;
        let w = (k * AT_REST.0).round();
        let h = (k * AT_REST.1).round();
        self.host.SetSize(Vector2 { X: w, Y: h })?;
        self.host.SetCenterPoint(xyz(w * 0.5, h * 0.5, 0.))?;
        self.host.StopAnimation(h!("Scale.X"))?;
        self.host.StopAnimation(h!("Scale.Y"))?;
        self.host.StopAnimation(h!("Scale"))?;
        self.host.SetScale(xyz(1., 1., 1.))?;
        self.face.visual.StopAnimation(h!("Opacity"))?;
        self.face.visual.SetOpacity(1.)?;
        let margin = (cx.scale * 4.).ceil();
        self.face.paint(w + 2. * margin, h + 2. * margin, 1., |p| {
            let track = rect(margin, margin, w, h);
            let q = h * 0.5;
            if cx.st.look.transparency {
                p.fill(
                    track.inset(-cx.scale, -cx.scale).offset(0., cx.scale),
                    q + cx.scale,
                    Color::BLACK.alpha(0.08),
                );
                p.fill(track.offset(0., cx.scale), q, Color::BLACK.alpha(0.18));
            }
            p.fill(track, q, Color::WHITE);
            if !cx.st.look.transparency {
                p.stroke(track, q, 1., Color::BLACK.alpha(0.5));
            }
        })?;
        self.face.visual.SetOffset(xyz(-margin, -margin, 0.))?;
        self.down = false;
        self.following = false;
        self.position(v, None)
    }
    fn optics(&mut self, cx: &Cx, kind: &Slide) -> Result<()> {
        if self.material.is_some() {
            return Ok(());
        }
        let k = self.geometry.knob / AT_REST.0 * cx.scale;
        let (w, h) = ((k * PLATE.0).round(), (k * PLATE.1).round());
        let root = cx.gfx.compositor.CreateContainerVisual()?;
        let [off, on] = colors(kind, &cx.st.pal);
        let side = |color| -> Result<(Layer, InsetClip)> {
            let art = self
                .geometry
                .cap(w as u32, h as u32, cx.st.pal.dark, color)
                .ok_or_else(Error::empty)?;
            let layer = cx.gfx.layer()?;
            layer.paint(w, h, 1., |p| p.blit(&art, p.area(), 1.))?;
            let clip = cx.gfx.compositor.CreateInsetClip()?;
            layer.visual.SetClip(&clip)?;
            root.Children()?.InsertAtTop(&layer.visual)?;
            Ok((layer, clip))
        };
        let sides = [side(off)?, side(on)?];
        let outer = self.host.Size()?;
        root.SetSize(Vector2 { X: w, Y: h })?;
        root.SetCenterPoint(xyz(w * 0.5, h * 0.5, 0.))?;
        root.SetOffset(xyz((outer.X - w) * 0.5, (outer.Y - h) * 0.5, 0.))?;
        root.SetScale(xyz(1. / 1.55, 1. / 1.55, 1.))?;
        root.SetOpacity(0.)?;
        self.host.Children()?.InsertAtBottom(&root)?;
        self.material = Some(Lift {
            root,
            size: w,
            sides,
        });
        Ok(())
    }
    fn position(&mut self, value: f32, motion: Option<Motion>) -> Result<()> {
        let v = value.clamp(0., 1.);
        let (w, h) = self.area;
        let knob = (self.geometry.knob * self.dpi).round();
        let x = ((w - knob) * v).round();
        let y =
            ((h - (self.geometry.knob / AT_REST.0 * self.dpi * AT_REST.1).round()) * 0.5).round();
        if let Some(m) = motion.filter(|m| !m.reduced) {
            if self.value != v {
                go(
                    &self.host,
                    h!("Offset.X"),
                    None,
                    x,
                    m.level(),
                    Duration::ZERO,
                )?;
                self.following = false;
            }
        } else {
            if !self.following {
                self.host.StopAnimation(h!("Offset.X"))?;
                self.following = true;
            }
            self.host.SetOffset(xyz(x, y, 0.))?;
        }
        // The track fills its entire width. The thumb's centre moves over
        // a shorter path. Move the split in optical space to compensate.
        if let Some(l) = &self.material {
            let visible = (l.size * 0.5 + (w * v).round() - x - knob * 0.5)
                .round()
                .clamp(0., l.size);
            l.sides[0].1.SetLeftInset(visible)?;
            l.sides[1].1.SetRightInset(l.size - visible)?;
        }
        self.value = v;
        Ok(())
    }
    pub fn update(&mut self, motion: Motion, value: f32) -> Result<()> {
        self.position(value, Some(motion))
    }
    pub fn drag(
        &mut self,
        cx: &Cx,
        kind: &Slide,
        opaque: bool,
        value: f32,
        down: bool,
    ) -> Result<()> {
        let down = down && !cx.motion.reduced;
        if down != self.down {
            let clear = down && !opaque;
            if clear {
                self.optics(cx, kind)?;
            }
            let time = if cx.motion.reduced {
                Duration::ZERO
            } else {
                Duration::from_millis(if down { 110 } else { 145 })
            };
            fade(
                &self.face.visual,
                None,
                if clear { 0. } else { 1. },
                time,
                Duration::ZERO,
            )?;
            if let Some(l) = &self.material {
                fade(
                    &l.root,
                    None,
                    if clear { 1. } else { 0. },
                    time,
                    Duration::ZERO,
                )?;
            }
            let target = if clear {
                1.55
            } else if down {
                1.12
            } else {
                1.
            };
            let spring = if down {
                cx.motion.lift()
            } else {
                cx.motion.release()
            };
            smooth_compose::glass::scale(&self.host, None, target, spring, Duration::ZERO)?;
            self.down = down;
        }
        self.position(value, None)
    }
}
