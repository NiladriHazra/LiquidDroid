//! Paint-order preserving, bounded GPU refraction for RuneDroid surfaces.
use crate::material::LENS;
use rune::{
    compose::{Compositor, DeviceKey, Frame},
    render::{EffectPhase, KIND_EFFECT},
    wgpu::TextureFormat,
};
use rune_fx::{Fx, FxFrame, FxLayer, FxOptions, FxRenderer, FxSlot, LensParams, Shape, rgb};

struct Resources {
    key: DeviceKey,
    format: TextureFormat,
    renderer: FxRenderer,
    pipelines: usize,
}

/// Install once via `App::compositor` on a scene that owns its backdrop.
/// Buffers are reused across frames. An opaque or frosted scene bypasses this pass.
#[derive(Default)]
pub struct GlassCompositor {
    resources: Option<Resources>,
    paint_indices: Vec<u32>,
    layers: Vec<FxLayer>,
    slots: Vec<FxSlot>,
}

fn optics([sigma, veil, dark, clear]: [f32; 4], radius: f32) -> LensParams {
    let clear = clear > 0.5;
    let dark = dark > 0.5;
    LensParams {
        bevel: (radius * 0.41).clamp(2., 16.),
        depth: if clear { 12. } else { 7.5 },
        dispersion: if clear { 0.072 } else { 0.036 },
        magnification: if clear { 1.09 } else { 1.006 },
        rim: if dark { 0.58 } else { 0.68 },
        shadow: if clear { 0.078 } else { 0.068 },
        light_angle: -2.28,
        tint: rgb(if dark { 0x191c26 } else { 0xffffff }),
        tint_amount: 0.04,
        veil,
        frost: if clear { 0.13 } else { 0.26 },
        frost_sigma: if clear { sigma / 0.13 } else { sigma / 0.26 },
        ..Default::default()
    }
}

impl<S: 'static> Compositor<S> for GlassCompositor {
    fn release_gpu(&mut self) {
        self.resources = None;
    }
    fn draws_own(&self) -> bool {
        false
    }

    fn render(&mut self, frame: &mut Frame<'_, S>) {
        self.paint_indices.clear();
        self.slots.clear();
        self.layers.clear();
        let stream = frame.rt.paint_buffers_mut();
        for (index, quad) in stream.instances.iter().enumerate() {
            if quad.params[1] != KIND_EFFECT
                || stream.marks.get(index).copied().unwrap_or_default() & 0xffff0000 != LENS
            {
                continue;
            }
            let scale = quad.params[3];
            if scale <= 0.0 || !scale.is_finite() {
                continue;
            }
            let [x, y, w, h] = quad.rect.map(|coord| coord / scale);
            if w <= 0. || h <= 0. {
                continue;
            }
            let radius = (quad.radii[0].abs() / scale).min(w.min(h) * 0.5);
            let lens = Fx::lens(optics(quad.uv, radius))
                .on(Shape::rounded(x, y, w, h, radius))
                .at(0.);
            self.paint_indices.push(index as u32);
            self.slots
                .push(FxSlot::default().clip(quad.clip, quad.fade).scale(scale));
            self.layers.push(lens);
        }
        if self.layers.is_empty() {
            frame.draw_ui();
            return;
        }
        let device = frame.device;
        let key = frame.device_key();
        if self
            .resources
            .as_ref()
            .is_none_or(|r| r.key != key || r.format != frame.format)
        {
            let renderer = FxRenderer::with_pipeline_cache(
                device,
                frame.format,
                FxOptions { dither: true },
                frame.pipeline_cache().as_ref(),
            );
            self.resources = Some(Resources {
                renderer,
                format: frame.format,
                key,
                pipelines: 0,
            });
        }
        let gpu = self.resources.as_mut().unwrap();
        let fx = &mut gpu.renderer;
        fx.set_srgb_blend(frame.srgb_blend());
        fx.add_format(device, frame.ui.layer_format());
        let batch = FxFrame {
            scale: 1.,
            viewport: [frame.size.0, frame.size.1],
            layers: &self.layers,
            backdrop: None,
            sources: &[],
        };
        let queue = frame.queue;
        fx.prepare_with_encoder(device, queue, frame.encoder, &batch, &self.slots);
        let clear = frame.rt.clear_color();
        frame.prepare_ui();
        frame
            .ui
            .draw_with_backdrop(frame.encoder, frame.target, clear, &mut |phase, site| {
                let Ok(slot) = self.paint_indices.binary_search(&site.index) else {
                    return;
                };
                match phase {
                    EffectPhase::Backdrop(encoder) => {
                        if let Some(source) = site.backdrop {
                            fx.blur_backdrop(device, queue, encoder, source, slot);
                        }
                    }
                    EffectPhase::Draw(pass) => {
                        fx.draw_layer_in(pass, site.format, site.origin, slot)
                    }
                }
            });
        if fx.compiled_pipeline_count() != gpu.pipelines {
            gpu.pipelines = fx.compiled_pipeline_count();
            frame.note_pipeline_compiled();
        }
    }
}
