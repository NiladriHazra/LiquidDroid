//! LiquidDroid page handoff. Adapted from Glasmio LiquidMenuMorphMotion and
//! LiquidMenuMorphSurface for Windows Composition. Keep an attached panel
//! inside its moving bounds, then return to one device pixel per raster pixel.
use crate::effect::Effect;
use crate::glass::span;
use crate::{Gfx, Glass};
use smooth_shapes::{rect, Rect};
use std::time::Duration;
use windows::core::*;
use windows::UI::Composition::*;
use windows_numerics::{Vector2, Vector3};

/// A menu can unfold into a panel ten times as tall, but barely wider.
/// Limit the change of aspect ratio so words stay legible during the reveal.
/// Geometry and content use physical pixels. The hit path uses the inverse.
#[derive(Clone, Copy, Debug)]
pub struct Projection {
    origin: (f32, f32),
    scale: (f32, f32),
}

impl Projection {
    pub fn new(frame: Rect, page: Rect, anchor: (f32, f32)) -> Self {
        let x = (frame.w / page.w.max(1.)).clamp(0.001, 1.);
        let y = (frame.h / page.h.max(1.)).clamp(0.001, 1.);
        let scale = (x.min(y * 1.25), y.min(x * 1.25));
        let origin = (
            frame.x + (frame.w - page.w * scale.0) * anchor.0,
            frame.y + (frame.h - page.h * scale.1) * anchor.1,
        );
        Self { origin, scale }
    }
    pub fn local(self, x: f32, y: f32) -> (f32, f32) {
        (
            (x - self.origin.0) / self.scale.0,
            (y - self.origin.1) / self.scale.1,
        )
    }
    pub fn screen(self, r: Rect) -> Rect {
        rect(
            self.origin.0 + r.x * self.scale.0,
            self.origin.1 + r.y * self.scale.1,
            r.w * self.scale.0,
            r.h * self.scale.1,
        )
    }
    pub fn readable(self) -> bool {
        self.scale.0.min(self.scale.1) >= 0.70
    }
}

impl Glass {
    /// The two expressions mirror Projection::new, including the same aspect
    /// limit. A spring retarget needs no timer or new content bitmap.
    pub fn project(&self, v: &ContainerVisual) -> Result<()> {
        let size = v.Size()?;
        let (ax, ay) = self.anchor();
        v.SetCenterPoint(Vector3 {
            X: size.X * ax,
            Y: size.Y * ay,
            Z: 0.,
        })?;
        for (property, formula) in [
            (
                h!("Scale.X"),
                h!("Min(Clamp(g.w / width, 0.001, 1), Clamp(g.h / height, 0.001, 1) * 1.25)"),
            ),
            (
                h!("Scale.Y"),
                h!("Min(Clamp(g.h / height, 0.001, 1), Clamp(g.w / width, 0.001, 1) * 1.25)"),
            ),
        ] {
            let expr = self.expr(formula)?;
            expr.SetScalarParameter(h!("width"), size.X.max(1.))?;
            expr.SetScalarParameter(h!("height"), size.Y.max(1.))?;
            v.StartAnimation(property, &expr)?;
        }
        Ok(())
    }
}

fn factory(c: &Compositor) -> Result<CompositionEffectFactory> {
    // LayerVisual supplies its own children's pixels through "Backdrop".
    // A screen or host backdrop brush would sample an unrelated surface.
    let input = CompositionEffectSourceParameter::Create(h!("Backdrop"))?;
    let blur = Effect::blur(input.cast()?, 0.);
    let properties: windows_collections::IIterable<HSTRING> =
        vec![HSTRING::from("Softness.BlurAmount")].into();
    c.CreateEffectFactoryWithProperties(&blur, &properties)
}

impl Gfx {
    pub fn panel_root(&self, soften: bool) -> Result<ContainerVisual> {
        if soften
            && self
                .detail
                .get_or_init(|| factory(&self.compositor).ok())
                .is_some()
        {
            if let Ok(layer) = self.compositor.CreateLayerVisual().and_then(|v| v.cast()) {
                return Ok(layer);
            }
        }
        self.compositor.CreateContainerVisual()
    }
    /// Blur only the incoming controls, only until the handoff completes.
    /// This is optional even on machines which support Composition.
    pub fn resolve_detail(
        &self,
        root: &ContainerVisual,
        k: f32,
        hold: Duration,
        blend: Duration,
    ) -> Result<()> {
        let layer: LayerVisual = root.cast()?;
        let brush = self
            .detail
            .get()
            .and_then(|f| f.as_ref())
            .ok_or_else(Error::empty)?
            .CreateBrush()?;
        let animation = blend_curve(&self.compositor, Some(4. * k), 0., hold, blend)?;
        brush.StartAnimation(h!("Softness.BlurAmount"), &animation)?;
        layer.SetEffect(&brush)
    }
}

pub fn remove_detail(root: &ContainerVisual) {
    if let Ok(layer) = root.cast::<LayerVisual>() {
        let _ = layer.SetEffect(None::<&CompositionEffectBrush>);
    }
}

fn blend_curve(
    c: &Compositor,
    from: Option<f32>,
    to: f32,
    hold: Duration,
    blend: Duration,
) -> Result<ScalarKeyFrameAnimation> {
    let curve =
        c.CreateCubicBezierEasingFunction(Vector2 { X: 0.36, Y: 0. }, Vector2 { X: 0.28, Y: 1. })?;
    let anim = c.CreateScalarKeyFrameAnimation()?;
    if let Some(start) = from {
        anim.InsertKeyFrame(0., start)?;
    }
    anim.InsertKeyFrameWithEasingFunction(1., to, &curve)?;
    anim.SetDuration(span(blend))?;
    if !hold.is_zero() {
        anim.SetDelayTime(span(hold))?;
        anim.SetDelayBehavior(AnimationDelayBehavior::SetInitialValueBeforeDelay)?;
    }
    Ok(anim)
}

/// The old and new labels share the same curve and commit. A user who
/// reverses the motion picks up the outgoing layer's current opacity.
pub fn crossfade(
    old: &ContainerVisual,
    new: &ContainerVisual,
    hold: Duration,
    blend: Duration,
) -> Result<()> {
    let c = old.Compositor()?;
    let incoming = blend_curve(&c, Some(0.), 1., hold, blend)?;
    let outgoing = blend_curve(&c, None, 0., hold, blend)?;
    old.StartAnimation(h!("Opacity"), &outgoing)?;
    new.StartAnimation(h!("Opacity"), &incoming)
}

#[test]
fn liquid_projection_stays_inside_each_shape_and_hit_round_trips() {
    let page = rect(0., 0., 384., 472.);
    let spot = rect(16., 282., 82., 66.);
    for anchor in [(0., 0.), (0.5, 1.), (1., 1.), (0.5, 0.5)] {
        for n in 0..=126 {
            let f = n as f32 / 100.;
            let frame = rect(-113., 12., 275. + 109. * f, 39. + 433. * f);
            let projection = Projection::new(frame, page, anchor);
            let shown = projection.screen(page);
            let target = projection.screen(spot);
            assert!(shown.x >= frame.x - 0.001 && shown.right() <= frame.right() + 0.001);
            assert!(shown.y >= frame.y - 0.001 && shown.bottom() <= frame.bottom() + 0.001);
            let (x, y) = projection.local(target.cx(), target.cy());
            assert!((x - spot.cx()).abs() < 0.001 && (y - spot.cy()).abs() < 0.001);
            if n == 100 {
                assert_eq!(shown, frame);
            }
        }
    }
}
