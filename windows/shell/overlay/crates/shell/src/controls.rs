//! Keep Smooth's drawing, hit rectangles, accessible roles and right-to-left
//! layout. During a local level edit only the fill clip, changed glyph or
//! optional percentage is submitted.
//! Device, session or theme changes still invalidate the entire page.
use crate::state::{Act, Quick, Slide, What};
use crate::surface::{Cx, px};
use crate::ui::{Out, Ui, g};
use crate::views::bar::{percent, volume_glyph};
use crate::views::quick;
use smooth_compose::{Glass, Layer};
use smooth_core::i18n::tr;
use smooth_core::{Rect, rect};
use windows::UI::Composition::ContainerVisual;
use windows::core::Result;
use windows_numerics::{Vector2, Vector3};

pub fn value_at(r: Rect, thick: bool, rtl: bool, x: f32) -> f32 {
    let x = if rtl { r.x + r.right() - x } else { x };
    let inset = if thick { r.h * 0.5 } else { 0. };
    ((x - r.x - inset) / (r.w - 2. * inset).max(1.)).clamp(0., 1.)
}

/// Only the scalar changed. A changed endpoint, mute indicator, microphone,
/// session or device list must still refresh the whole page and its actions.
pub fn accept_sound(current: &mut smooth_platform::audio::Sound, next: smooth_platform::audio::Sound) -> u32 {
    use crate::views::topic;
    current.volume = next.volume;
    if *current == next {
        topic::LEVEL
    } else {
        *current = next;
        topic::SOUND
    }
}

/// Match the Core Audio worker's SetMute rule for Volume and Step.
pub fn volume(current: &mut smooth_platform::audio::Sound, v: f32) -> u32 {
    use crate::views::topic;
    current.volume = v.clamp(0., 1.);
    let muted = current.volume <= 0.001;
    if std::mem::replace(&mut current.muted, muted) == muted {
        topic::LEVEL
    } else {
        topic::SOUND
    }
}

/// Smooth's filled pill starts with a complete circle at zero. Windows
/// clips the retained material in physical pixels. The page owns the track.
fn fill(r: Rect, value: f32, rtl: bool) -> Rect {
    let width = r.h + (r.w - r.h) * value.clamp(0., 1.);
    rect(if rtl { r.w - width } else { 0. }, 0., width, r.h)
}

struct Meter {
    face: Layer,
    mask_height: f32,
    icon: Layer,
    glyph: Option<char>,
    text: Option<Layer>,
    index: usize,
    value: Option<(f32, bool)>,
}

impl Meter {
    fn new(cx: &Cx, root: &ContainerVisual, chrome: &Layer, index: usize) -> Result<Self> {
        let face = cx.gfx.layer()?;
        let icon = cx.gfx.layer()?;
        let layers = root.Children()?;
        layers.InsertAbove(&face.visual, &chrome.visual)?;
        layers.InsertAbove(&icon.visual, &face.visual)?;
        Ok(Self {
            face,
            mask_height: 0.,
            icon,
            glyph: None,
            text: None,
            index,
            value: None,
        })
    }
    // A CompositionGeometricClip has a hard cutoff on some renderers.
    // Preserve the exact antialiased ends when resizing. Only the two
    // fully covered center columns may stretch, even at a zero reading.
    fn edge(&mut self, cx: &Cx, height: f32) -> Result<()> {
        let c = &cx.gfx.compositor;
        let mask = cx.gfx.layer()?;
        let radius = height * 0.5;
        mask.paint(height + 2., height, 1., |p| {
            p.fill(p.area(), radius, smooth_core::color::Color::WHITE);
        })?;
        mask.stretch()?;
        let shape = c.CreateNineGridBrush()?;
        shape.SetInsetsWithValues(radius, 0., radius, 0.)?;
        shape.SetSource(mask.brush())?;
        let blend = c.CreateMaskBrush()?;
        blend.SetMask(&shape)?;
        blend.SetSource(self.face.brush())?;
        self.face.visual.SetBrush(&blend)?;
        self.mask_height = height;
        Ok(())
    }

    fn labels(&mut self, cx: &Cx, root: &ContainerVisual) -> Result<()> {
        if cx.st.cfg.quick.percent && self.text.is_none() {
            let layer = cx.gfx.layer()?;
            root.Children()?.InsertAbove(&layer.visual, &self.icon.visual)?;
            self.text = Some(layer);
        } else if !cx.st.cfg.quick.percent {
            if let Some(layer) = self.text.take() {
                root.Children()?.Remove(&layer.visual)?;
            }
        }
        Ok(())
    }
    fn remove(self, root: &ContainerVisual) -> Result<()> {
        let layers = root.Children()?;
        layers.Remove(&self.icon.visual)?;
        layers.Remove(&self.face.visual)?;
        if let Some(layer) = self.text {
            layers.Remove(&layer.visual)?;
        }
        Ok(())
    }
}

#[derive(Default)]
pub struct Meters(Vec<Meter>);

impl Meters {
    pub fn layout(
        &mut self,
        cx: &Cx,
        root: &ContainerVisual,
        chrome: &Layer,
        glass: &Glass,
        at: Rect,
        what: &What,
        out: &mut Out,
    ) -> Result<()> {
        let mut n = 0;
        if matches!(what, What::Quick(Quick::Main)) {
            for (index, spot) in out.spots.iter().enumerate() {
                if !matches!(spot.act, Act::Slide(Slide::Brightness(_) | Slide::Volume)) {
                    continue;
                }
                if n == self.0.len() {
                    self.0.push(Meter::new(cx, root, chrome, index)?);
                }
                self.0[n].index = index;
                self.0[n].labels(cx, root)?;
                n += 1;
            }
        }
        for m in self.0.drain(n..) {
            m.remove(root)?;
        }
        self.refresh(cx, glass, at, out, true)?;
        Ok(())
    }

    pub fn refresh(&mut self, cx: &Cx, glass: &Glass, at: Rect, out: &mut Out, full: bool) -> Result<bool> {
        if self.0.is_empty() {
            return Ok(false);
        }
        for m in &mut self.0 {
            let s = &mut out.spots[m.index];
            let Act::Slide(kind) = &s.act else {
                return Ok(false);
            };
            let sound = &cx.st.sound;
            let (v, muted) = match kind {
                Slide::Volume => (if sound.muted { 0. } else { sound.volume }, sound.muted),
                Slide::Brightness(id) => {
                    let Some(screen) = cx.st.screens.iter().find(|x| x.monitor == *id) else {
                        return Ok(false);
                    };
                    (screen.level, false)
                }
                _ => return Ok(false),
            };
            let repaint = full || m.face.stale() || m.icon.stale() || m.text.as_ref().is_some_and(|l| l.stale());
            if !repaint && m.value == Some((v, muted)) {
                continue;
            }
            let rtl = cx.st.rtl;
            let r = s.r;
            let k = cx.scale;
            let a = px(r, k);
            let offset = |dx: f32| Vector3 {
                X: a.x + dx,
                Y: a.y,
                Z: 0.,
            };
            if repaint {
                let light = glass.source(px(at, k)).map(|b| b.offset(a.x, a.y));
                let edge = m.face.stale() || m.mask_height != (r.h * k).round();
                m.face.paint(r.w, r.h, k, |p| {
                    p.light = light;
                    let ui = Ui::new(p, cx.st, cx.ctx);
                    ui.cap(rect(0., 0., r.w, r.h), r.h * 0.5, ui.c.accent);
                    ui.done();
                })?;
                if edge {
                    m.edge(cx, (r.h * k).round())?;
                }
                // The underlying material stays at full width. A right-to-left
                // meter reveals the source from the opposite end.
                m.face.brush().SetHorizontalAlignmentRatio(if rtl { 1. } else { 0. })?;
                m.icon
                    .visual
                    .SetOffset(offset(if rtl { (r.w - r.h) * k } else { 0. }))?;
            }
            let part = fill(r, v, rtl);
            m.face.visual.SetSize(Vector2 {
                X: part.w * k,
                Y: (part.h * k).round(),
            })?;
            if rtl || repaint {
                m.face.visual.SetOffset(offset(part.x * k))?;
            }
            // During an ordinary drag this changes at most at glyph boundaries.
            let glyph = match kind {
                Slide::Volume => volume_glyph(cx.st),
                _ => g::SUN,
            };
            if repaint || m.glyph != Some(glyph) {
                m.icon.paint(r.h, r.h, k, |p| {
                    p.icon(
                        glyph,
                        rect(0., 0., r.h, r.h),
                        (r.h * 0.44).min(17.),
                        cx.st.pal.on_accent,
                    );
                })?;
                m.glyph = Some(glyph);
            }
            if let Some(label) = &m.text {
                // Percentages are optional. Paint only the label strip with the
                // same two clipped inks as the non-retained view.
                let text = if muted { tr("Muted").to_owned() } else { percent(v) };
                let width = (cx.gfx.shared.measure(&text, 12.5, 600, None).0 + 20.)
                    .ceil()
                    .max(72.)
                    .min(r.w);
                label
                    .visual
                    .SetOffset(offset(if rtl { 0. } else { (r.w - width) * k }))?;
                label.paint(width, r.h, k, |p| {
                    let mut ui = Ui::new(p, cx.st, cx.ctx);
                    quick::level(&mut ui, rect(width - r.w, 0., r.w, r.h), v, &text);
                    ui.done();
                })?;
            }
            s.value = v;
            m.value = Some((v, muted));
        }
        Ok(true)
    }
}

#[test]
fn liquid_slider_endpoints_and_fractional_dpi() {
    for scale in [1., 1.25, 1.5, 1.75, 2.] {
        let r = rect(18. * scale, 12. * scale, 278. * scale, 38. * scale);
        for rtl in [true, false] {
            for thick in [true, false] {
                let d = if thick { r.h / 2. } else { 0. };
                for i in -10..=110 {
                    let value = i as f32 / 100.;
                    let x = r.x + d + (r.w - 2. * d) * if rtl { 1. - value } else { value };
                    assert!((value_at(r, thick, rtl, x) - value.clamp(0., 1.)).abs() < 0.0001);
                }
            }
        }
    }
}

#[test]
fn liquid_meter_masks_preserve_anchor_and_diameter() {
    for k in [1., 1.25, 1.5, 1.75, 2.] {
        for width in [308., 352.] {
            let r = rect(0., 0., width * k, 38. * k);
            for rtl in [false, true] {
                let mut previous = 0.;
                for step in -2..=102 {
                    let v = step as f32 / 100.;
                    let a = fill(r, v, rtl);
                    assert!((r.h..=r.w).contains(&a.w));
                    assert!(a.w >= previous);
                    previous = a.w;
                    assert_eq!(a.h, r.h);
                    if rtl {
                        assert!((a.right() - r.right()).abs() < 0.0001);
                    } else {
                        assert_eq!(a.x, 0.);
                    }
                    let x = if rtl { a.x + r.h * 0.5 } else { a.right() - r.h * 0.5 };
                    assert!((value_at(r, true, rtl, x) - v.clamp(0., 1.)).abs() < 0.0001);
                }
            }
        }
    }
}

#[test]
fn liquid_audio_invalidates_tiles_on_mute_or_endpoint_change() {
    use crate::views::topic;
    use smooth_platform::audio::Sound;
    let mut s = Sound {
        volume: 0.7,
        ..Default::default()
    };
    assert_eq!(volume(&mut s, 0.), topic::SOUND);
    assert!(s.muted);
    assert_eq!(volume(&mut s, 0.001), topic::LEVEL);
    assert_eq!(volume(&mut s, 0.1), topic::SOUND);
    assert!(!s.muted);
    assert_eq!(volume(&mut s, 0.2), topic::LEVEL);
    let mut next = s.clone();
    next.volume = 0.7;
    assert_eq!(accept_sound(&mut s, next.clone()), topic::LEVEL);
    assert_eq!(s, next);
    next.device = "new".into();
    assert_eq!(accept_sound(&mut s, next.clone()), topic::SOUND);
    assert_eq!(s, next);
    next.muted = true;
    assert_eq!(accept_sound(&mut s, next.clone()), topic::SOUND);
    next.quiet = Some(false);
    assert_eq!(accept_sound(&mut s, next.clone()), topic::SOUND);
    assert_eq!(s, next);
}
