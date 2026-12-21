//! One custom Rune pass for directional refraction. Pre-blur comes from the
//! pooled backdrop renderer so there is no per-control pyramid or CPU readback.
use crate::material::LENS;
use rune::{
    compose::{Compositor, DeviceKey, Frame},
    render::{CLIP_WGSL, EffectPhase, EffectSite, KIND_EFFECT},
    wgpu as gpu,
};

const RECORD: usize = 112;
const LABEL: Option<&str> = Some("RuneDroid glass");

struct Resources {
    key: DeviceKey,
    layout: gpu::BindGroupLayout,
    program: gpu::ShaderModule,
    pipeline_layout: gpu::PipelineLayout,
    pipelines: Vec<(gpu::TextureFormat, gpu::RenderPipeline)>,
    bindings: Vec<(gpu::TextureView, gpu::BindGroup)>,
    sampler: gpu::Sampler,
    capacity: usize,
    buffer: gpu::Buffer,
}
impl Resources {
    fn storage(device: &gpu::Device, capacity: usize) -> gpu::Buffer {
        device.create_buffer(&gpu::BufferDescriptor {
            label: LABEL,
            size: capacity as u64,
            usage: gpu::BufferUsages::STORAGE | gpu::BufferUsages::COPY_DST,
            mapped_at_creation: false,
        })
    }

    fn new(key: DeviceKey, device: &gpu::Device, needed: usize) -> Self {
        let fr = gpu::ShaderStages::FRAGMENT;
        let entry = |binding, visibility, ty| gpu::BindGroupLayoutEntry {
            binding,
            visibility,
            ty,
            count: None,
        };
        let layout = device.create_bind_group_layout(&gpu::BindGroupLayoutDescriptor {
            label: LABEL,
            entries: &[
                entry(
                    0,
                    gpu::ShaderStages::VERTEX_FRAGMENT,
                    gpu::BindingType::Buffer {
                        ty: gpu::BufferBindingType::Storage { read_only: true },
                        has_dynamic_offset: false,
                        min_binding_size: gpu::BufferSize::new(RECORD as u64),
                    },
                ),
                entry(
                    1,
                    fr,
                    gpu::BindingType::Texture {
                        sample_type: gpu::TextureSampleType::Float { filterable: true },
                        view_dimension: gpu::TextureViewDimension::D2,
                        multisampled: false,
                    },
                ),
                entry(
                    2,
                    fr,
                    gpu::BindingType::Sampler(gpu::SamplerBindingType::Filtering),
                ),
            ],
        });
        let program = device.create_shader_module(gpu::ShaderModuleDescriptor {
            label: LABEL,
            source: gpu::ShaderSource::Wgsl(
                [CLIP_WGSL, "\n", include_str!("lens.wgsl")].concat().into(),
            ),
        });
        let pipeline_layout = device.create_pipeline_layout(&gpu::PipelineLayoutDescriptor {
            label: LABEL,
            bind_group_layouts: &[Some(&layout)],
            immediate_size: 0,
        });
        let sampler = device.create_sampler(&gpu::SamplerDescriptor {
            label: LABEL,
            min_filter: gpu::FilterMode::Linear,
            mag_filter: gpu::FilterMode::Linear,
            ..Default::default()
        });
        let capacity = needed.max(RECORD * 8).next_power_of_two();
        Self {
            key,
            layout,
            program,
            pipeline_layout,
            pipelines: Vec::new(),
            bindings: Vec::new(),
            sampler,
            capacity,
            buffer: Self::storage(device, capacity),
        }
    }
    fn upload(&mut self, device: &gpu::Device, queue: &gpu::Queue, bytes: &[u8]) {
        if self.capacity < bytes.len() {
            self.capacity = bytes.len().next_power_of_two();
            self.buffer = Self::storage(device, self.capacity);
            self.bindings.clear();
        }
        queue.write_buffer(&self.buffer, 0, bytes);
    }
    fn draw(
        &mut self,
        device: &gpu::Device,
        cache: Option<&gpu::PipelineCache>,
        site: &EffectSite<'_>,
        pass: &mut gpu::RenderPass<'_>,
        window: [f32; 2],
        slot: u32,
    ) {
        let Some(source) = site.backdrop else {
            return;
        };
        let bind = if let Some(i) = self.bindings.iter().position(|(tex, _)| tex == source) {
            i
        } else {
            let b = device.create_bind_group(&gpu::BindGroupDescriptor {
                label: LABEL,
                layout: &self.layout,
                entries: &[
                    gpu::BindGroupEntry {
                        binding: 0,
                        resource: self.buffer.as_entire_binding(),
                    },
                    gpu::BindGroupEntry {
                        binding: 1,
                        resource: gpu::BindingResource::TextureView(source),
                    },
                    gpu::BindGroupEntry {
                        binding: 2,
                        resource: gpu::BindingResource::Sampler(&self.sampler),
                    },
                ],
            });
            // A new surface or rotation supplies new views. Bound their lifetime.
            if self.bindings.len() >= 3 {
                self.bindings.remove(0);
            }
            self.bindings.push((source.clone(), b));
            self.bindings.len() - 1
        };
        let format = site.format;
        let pipe = if let Some(i) = self.pipelines.iter().position(|(f, _)| *f == format) {
            i
        } else {
            let shader = &self.program;
            let p = device.create_render_pipeline(&gpu::RenderPipelineDescriptor {
                label: LABEL,
                layout: Some(&self.pipeline_layout),
                vertex: gpu::VertexState {
                    module: shader,
                    entry_point: Some("vs"),
                    compilation_options: Default::default(),
                    buffers: &[],
                },
                primitive: gpu::PrimitiveState {
                    topology: gpu::PrimitiveTopology::TriangleStrip,
                    ..Default::default()
                },
                depth_stencil: None,
                multisample: Default::default(),
                fragment: Some(gpu::FragmentState {
                    module: shader,
                    entry_point: Some("fs"),
                    compilation_options: Default::default(),
                    targets: &[Some(gpu::ColorTargetState {
                        format,
                        blend: Some(gpu::BlendState::PREMULTIPLIED_ALPHA_BLENDING),
                        write_mask: gpu::ColorWrites::ALL,
                    })],
                }),
                multiview_mask: None,
                cache,
            });
            self.pipelines.push((format, p));
            self.pipelines.len() - 1
        };
        if site.in_layer {
            pass.set_viewport(
                -site.origin[0],
                -site.origin[1],
                window[0],
                window[1],
                0.,
                1.,
            );
        }
        pass.set_pipeline(&self.pipelines[pipe].1);
        pass.set_bind_group(0, &self.bindings[bind].1, &[]);
        pass.draw(0..4, slot..slot + 1);
        if site.in_layer {
            pass.set_viewport(0., 0., site.size[0] as f32, site.size[1] as f32, 0., 1.);
        }
    }
}

// Pressure is an optical cue. Sample the host pointer once per frame. No
// extra input handlers, allocations or JNI calls are needed for each button.
#[derive(Default)]
struct Contact {
    center: [f32; 2],
    release: Option<f64>,
    active: bool,
}

impl Contact {
    // Keep press lighting off distant panes. The shader's maximum light
    // radius is 108 points, measured in the local display scale.
    fn reaches(point: [f32; 4], rect: [f32; 4], scale: f32) -> bool {
        if point[2] <= 0. {
            return false;
        }
        let dx = (point[0] - rect[0]).clamp(0., rect[2]) + rect[0] - point[0];
        let dy = (point[1] - rect[1]).clamp(0., rect[3]) + rect[1] - point[1];
        dx * dx + dy * dy < (108. * scale).powi(2)
    }
    fn sample(&mut self, point: Option<(f32, f32)>, scale: f32, now: f64) -> [f32; 4] {
        let pressure = if let Some((x, y)) = point {
            self.center = [x * scale, y * scale];
            self.release = None;
            self.active = true;
            1.
        } else if self.active {
            let start = *self.release.get_or_insert(now);
            let t = (1. - (now - start) / 0.17).clamp(0., 1.) as f32;
            self.active = t > 0.;
            t * t
        } else {
            0.
        };
        [self.center[0], self.center[1], pressure, 0.]
    }
}

/// Install once with `App::compositor`. Buffers grow only when the number of
/// simultaneous controls passes the previous allocation.
#[derive(Default)]
pub struct GlassCompositor {
    resources: Option<Resources>,
    paint_indices: Vec<u32>,
    records: Vec<u8>,
    contact: Contact,
}
impl<S: 'static> Compositor<S> for GlassCompositor {
    fn release_gpu(&mut self) {
        self.resources = None;
        self.contact = Contact::default();
    }
    fn draws_own(&self) -> bool {
        false
    }
    fn render(&mut self, frame: &mut Frame<'_, S>) {
        let window = [frame.size.0 as f32, frame.size.1 as f32];
        let encoded = f32::from(frame.srgb_blend());
        let stops = frame.rt.fade_stops();
        let pointer = if frame.rt.pressing() || frame.rt.pointer_captured() {
            frame.rt.pointer()
        } else {
            None
        };
        let contact = self
            .contact
            .sample(pointer, frame.rt.input_scale(), frame.rt.clock());
        self.records.clear();
        self.paint_indices.clear();
        let mut illuminated = false;
        let paint = frame.rt.paint_buffers_mut();
        for (idx, quad) in paint.instances.iter().enumerate() {
            if quad.params[1] != KIND_EFFECT
                || paint.marks.get(idx).copied().unwrap_or(0) & 0xffff0000 != LENS
            {
                continue;
            }
            let scale = quad.params[3];
            if scale <= 0. || !scale.is_finite() || quad.rect[2] <= 0. || quad.rect[3] <= 0. {
                continue;
            }
            self.paint_indices.push(idx as u32);
            let light = if Contact::reaches(contact, quad.rect, scale) {
                illuminated = true;
                contact
            } else {
                [0.; 4]
            };
            for fields in [
                quad.rect,
                quad.clip,
                quad.fade.map(f32::from_bits),
                [quad.radii[0].abs() / scale, scale, quad.fill[3], encoded],
                quad.uv,
                [window[0], window[1], stops[0], stops[1]],
                light,
            ] {
                for f in fields {
                    self.records.extend_from_slice(&f.to_le_bytes());
                }
            }
        }
        if self.paint_indices.is_empty() {
            frame.draw_ui();
            return;
        }
        debug_assert_eq!(self.records.len(), self.paint_indices.len() * RECORD);
        // A release can outlive a short tap with no running UI animations.
        // Request just the next draw, stopping on the fully unlit frame.
        if illuminated && pointer.is_none() {
            frame.request_redraw();
        }
        let key = frame.device_key();
        let device = frame.device;
        if self.resources.as_ref().is_none_or(|r| r.key != key) {
            self.resources = Some(Resources::new(key, device, self.records.len()));
        }
        let resources = self.resources.as_mut().unwrap();
        resources.upload(device, frame.queue, &self.records);
        let before = resources.pipelines.len();
        let clear = frame.rt.clear_color();
        let cache = frame.pipeline_cache();
        frame.prepare_ui();
        frame
            .ui
            .draw_with_backdrop(frame.encoder, frame.target, clear, &mut |phase, site| {
                if let EffectPhase::Draw(pass) = phase
                    && let Ok(slot) = self.paint_indices.binary_search(&site.index)
                {
                    resources.draw(device, cache.as_ref(), site, pass, window, slot as u32);
                }
            });
        if resources.pipelines.len() != before {
            frame.note_pipeline_compiled();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::Contact;
    #[test]
    fn press_light_stays_local_to_visible_controls() {
        let rect = [50., 120., 300., 90.];
        assert!(Contact::reaches([100., 164., 0.9, 0.], rect, 1.));
        assert!(Contact::reaches([350., 380., 0.1, 0.], rect, 2.));
        assert!(!Contact::reaches([350., 380., 0.1, 0.], rect, 1.));
        assert!(!Contact::reaches([100., 164., 0., 0.], rect, 1.));
    }

    #[test]
    fn optical_contact_uses_physical_pixels_and_expires_on_release() {
        let mut point = Contact::default();
        assert_eq!(point.sample(None, 2., 0.), [0.; 4]);
        assert_eq!(
            point.sample(Some((41., 100.)), 2., 0.1),
            [82., 200., 1., 0.]
        );
        assert_eq!(point.sample(None, 2., 0.2)[2], 1.);
        assert!((point.sample(None, 2., 0.285)[2] - 0.25).abs() < 0.0001);
        assert_eq!(point.sample(None, 2., 0.4)[2], 0.);
        assert_eq!(point.sample(Some((11., 2.)), 3., 0.5), [33., 6., 1., 0.]);
    }
}
