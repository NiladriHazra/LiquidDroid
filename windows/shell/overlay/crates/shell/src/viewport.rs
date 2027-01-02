//! An outer viewport only when Smooth's natural controls would be cut off.
//! The same projection serves the compositor, pointer, accessibility tree,
//! keyboard and in-memory fixture. A regular page has no extra visual.
use crate::state::{State, What};
use crate::surface::{Cx, Pull};
use crate::ui::Ctx;
use crate::views;
use smooth_compose::{Glass, parts::glide};
use smooth_core::Rect;
use smooth_motion::{Animated, Spring};
use std::time::Instant;
use windows::UI::Composition::ContainerVisual;
use windows::core::{Result, h};
use windows_numerics::Vector2;

pub fn height(st: &State, ctx: Ctx, w: &What, viewport: f32) -> f32 {
    let natural = match w {
        What::Home => views::home::content_height(st, ctx),
        What::Player => views::home::player_size(st).1,
        What::Calendar => views::home::month_size(st, ctx).1,
        What::Widget(smooth_core::config::Island::Tray) => views::quick::tray_size(st, ctx).1,
        What::Welcome(_) => views::welcome::SIZE.1,
        What::Quick(q) => views::quick::content_height(st, ctx, *q),
        What::Start => views::start::size(st, ctx).1,
        _ => viewport,
    };
    natural.max(viewport)
}

pub struct Scroll {
    pub anchor: ContainerVisual,
    slot: ContainerVisual,
    y: Animated,
    h: f32,
    limit: f32,
    scale: f32,
}

impl Scroll {
    pub fn mount(
        cx: &Cx,
        glass: &Glass,
        root: &ContainerVisual,
        above: &ContainerVisual,
    ) -> Result<Self> {
        let anchor = cx.gfx.compositor.CreateContainerVisual()?;
        let slot = cx.gfx.compositor.CreateContainerVisual()?;
        glass.content.Children()?.InsertAtTop(&anchor)?;
        anchor.Children()?.InsertAtTop(&slot)?;
        glass.content.Children()?.Remove(root)?;
        glass.above.Children()?.Remove(above)?;
        for layer in [root, above] {
            layer.StopAnimation(h!("Offset"))?;
            glide(layer, 0., 0., None)?;
            slot.Children()?.InsertAtTop(layer)?;
        }
        Ok(Self {
            anchor,
            slot,
            y: Animated::new(0.),
            h: 0.,
            limit: 0.,
            scale: cx.scale,
        })
    }
    pub fn size(
        &mut self,
        cx: &Cx,
        glass: &Glass,
        visible: Rect,
        total: Rect,
        layers: [&ContainerVisual; 2],
    ) -> Result<()> {
        self.scale = cx.scale;
        self.h = visible.h / self.scale;
        self.limit = ((total.h - visible.h) / self.scale).max(0.);
        glass.pin(&self.anchor, visible.w, visible.h)?;
        for layer in layers {
            layer.SetSize(Vector2 {
                X: total.w,
                Y: total.h,
            })?;
        }
        self.go(self.y.target(), None)
    }
    pub fn y(&self) -> f32 {
        self.y.value(Instant::now()).clamp(0., self.limit)
    }
    pub fn shown(&self, r: Rect) -> bool {
        r.y < self.h && r.bottom() > 0.
    }
    pub fn active(&self) -> bool {
        self.limit > 0.
    }
    pub fn go(&mut self, to: f32, curve: Option<Spring>) -> Result<()> {
        let target = (to.clamp(0., self.limit) * self.scale).round();
        self.y.go(Instant::now(), target / self.scale, curve);
        glide(&self.slot, 0., -target, curve)
    }
    pub fn show(&mut self, r: Rect) -> Result<()> {
        let top = self.y();
        let margin = ((self.h - r.h) / 2.).clamp(0., 14.);
        if r.y < top + margin {
            self.go(r.y - margin, None)
        } else if r.bottom() > top + self.h - margin {
            self.go(r.bottom() - self.h + margin, None)
        } else {
            // A fling must not carry focus out of view.
            self.go(top, None)
        }
    }
    pub fn wheel(&mut self, turn: crate::win::Wheel, spring: Option<Spring>) -> Result<bool> {
        let delta = turn.distance(crate::win::wheel_lines(), self.h);
        self.go(self.y.target() + delta, spring)?;
        Ok(true)
    }
    pub fn finger(&mut self, cx: &Cx, does: Pull) -> Result<bool> {
        match does {
            Pull::Stop => {
                let moving = !self.y.settled(Instant::now());
                if moving {
                    self.go(self.y(), None)?;
                }
                return Ok(moving);
            }
            Pull::By(d) => self.go(self.y.target() + d, None)?,
            Pull::Push(speed) => {
                if let Some(s) = cx.motion.follow() {
                    self.go(
                        self.y.target() + speed * 0.14,
                        Some(Spring::new(s.omega, 1.)),
                    )?;
                }
            }
        }
        Ok(true)
    }
}
