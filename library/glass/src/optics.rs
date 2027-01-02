//! One custom Rune pass for directional refraction. Pre-blur comes from the
//! pooled backdrop renderer so there is no per-control pyramid or CPU readback.
use crate::material::LENS;
use rune::{
    compose::{Compositor, DeviceKey, Frame},
    render::{CLIP_WGSL, EffectPhase, EffectSite, KIND_EFFECT},
    wgpu as gpu,
};

#[cfg(not(target_arch = "wasm32"))]
const RECORD: usize = 112;
#[cfg(target_arch = "wasm32")]
const RECORD: usize = 112 + 4 * 16;
const LABEL: Option<&str> = Some("LiquidDroid glass");

// The storage buffer is read-only in WGSL. Keep its exact bytes until the
// buffer is replaced, swapping scratch space instead of copying each update.
fn upload_panes(previous: &mut Vec<u8>, staged: &mut Vec<u8>, write: impl FnOnce(&[u8])) {
    if previous.as_slice() != staged.as_slice() {
        write(staged);
        std::mem::swap(previous, staged);
    }
}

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
    uploaded: Vec<u8>,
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
        // Web reads a small grid of incident light samples once per rail
        // vertex. The native shader samples only in its fragment pass.
        #[cfg(target_arch = "wasm32")]
        let fr = gpu::ShaderStages::VERTEX_FRAGMENT;
        #[cfg(not(target_arch = "wasm32"))]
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
        let source = include_str!("lens.wgsl");
        // The insertion follows the common clipping, geometry, moving-lens
        // and magnifier paths. Native builds don't ship the web specialization.
        #[cfg(target_arch = "wasm32")]
        let source = {
            let (start, end) = source.split_once("// @web-optics").expect("web lens slot");
            [start, include_str!("web.wgsl"), end]
                .concat()
                .replace(
                    "// @web-settings",
                    "tint:vec4f, lens:vec4f, lighting:vec4f, coat:vec4f,",
                )
                .replace("// @web-light", include_str!("web-light.wgsl"))
                .replace(
                    "// @web-incident",
                    "@location(2) @interpolate(flat) incident: vec4f,",
                )
                .replace("/* @web-probe */", ",web_incident(pane)")
                .replace(
                    "// @web-pair",
                    "if pane.material.w==WEB_PAIR {
        let junction=web_pair(local,half_size,pane);
        merged=junction.xy;
        inside=junction.z;
        edge_distance=inside/max(0.35,length(merged));
    }",
                )
                .replace("/* @web-normal */", "|| pane.material.w==WEB_PAIR")
                .replace(
                    "// @web-cast",
                    "if pane.material.w==WEB_PAIR { occluder=-web_pair(offset,half_size,pane).z; }",
                )
                .replace(
                    "/* @shadow */",
                    "*select(1.,2.*pane.lighting.y,pane.material.y <= -1.)",
                )
        };
        let program = device.create_shader_module(gpu::ShaderModuleDescriptor {
            label: LABEL,
            source: gpu::ShaderSource::Wgsl([CLIP_WGSL, "\n", &source].concat().into()),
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
            uploaded: Vec::with_capacity(capacity),
        }
    }
    fn upload(&mut self, device: &gpu::Device, queue: &gpu::Queue, bytes: &mut Vec<u8>) {
        if self.capacity < bytes.len() {
            self.capacity = bytes.len().next_power_of_two();
            self.buffer = Self::storage(device, self.capacity);
            self.uploaded = Vec::with_capacity(self.capacity);
            self.bindings.clear();
        }
        upload_panes(&mut self.uploaded, bytes, |payload| {
            queue.write_buffer(&self.buffer, 0, payload);
        });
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
    start: Option<f64>,
    release: Option<(f64, f32)>,
}

impl Contact {
    // Center, bounds and GPU samples are all in physical pixels. Expanding
    // light stays inside the plate, never crossing a gap between controls.
    fn reaches(point: [f32; 4], rect: [f32; 4]) -> bool {
        point[2] > 0.
            && point[0] >= rect[0]
            && point[1] >= rect[1]
            && point[0] < rect[0] + rect[2]
            && point[1] < rect[1] + rect[3]
    }

    // Residual of a critically damped spring initially at rest. Evaluate
    // against the input clock so a skipped frame cannot slow the animation.
    fn residual(age: f64, hz: f64) -> f32 {
        let t = (age * hz * std::f64::consts::TAU).clamp(0., 16.);
        ((1. + t) * (-t).exp()) as f32
    }
    fn sample(&mut self, point: Option<(f32, f32)>, scale: f32, now: f64) -> [f32; 4] {
        let (pressure, expansion) = if let Some((x, y)) = point {
            self.center = [x * scale, y * scale];
            if self.release.take().is_some() {
                self.start = Some(now);
            }
            let start = *self.start.get_or_insert(now);
            let remaining = Self::residual(now - start, 10.);
            (
                if remaining < 0.001 {
                    1.
                } else {
                    1. - remaining
                },
                0.,
            )
        } else if let Some(start) = self.start {
            let (up, intensity) = *self
                .release
                .get_or_insert_with(|| (now, 1. - Self::residual(now - start, 10.)));
            let remaining = Self::residual(now - up, 2.);
            if intensity * remaining <= 0.001 {
                *self = Self::default();
                return [0.; 4];
            }
            (intensity * remaining, 1. - remaining)
        } else {
            return [0.; 4];
        };
        [self.center[0], self.center[1], pressure, expansion]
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
    #[cfg(target_arch = "wasm32")]
    web: std::rc::Rc<std::cell::Cell<crate::WebOptics>>,
}

#[cfg(target_arch = "wasm32")]
impl GlassCompositor {
    /// One material per mounted canvas. No global uniforms shared across hosts.
    pub fn web(mut self, optics: std::rc::Rc<std::cell::Cell<crate::WebOptics>>) -> Self {
        self.web = optics;
        self
    }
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
        #[cfg(target_arch = "wasm32")]
        let web = self.web.get();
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
            let light = if Contact::reaches(contact, quad.rect) {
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
            #[cfg(target_arch = "wasm32")]
            {
                let mut fields = web.settings();
                // Illuminate the side facing the pointer, including before contact.
                if web.follow && web.pointer != [0., 0.] {
                    let dx = web.pointer[0] * window[0] - quad.rect[0] - quad.rect[2] * 0.5;
                    let dy = web.pointer[1] * window[1] - quad.rect[1] - quad.rect[3] * 0.5;
                    let rail =
                        matches!(quad.uv[3], crate::WebOptics::RAIL | crate::WebOptics::PAIR);
                    fields[2][0] += dy.atan2(dx) + if rail { 1.691 } else { 2.09 };
                }
                for f in fields.into_iter().flatten() {
                    self.records.extend_from_slice(&f.to_le_bytes());
                }
            }
        }
        if self.paint_indices.is_empty() {
            frame.draw_ui();
            return;
        }
        debug_assert_eq!(self.records.len(), self.paint_indices.len() * RECORD);
        // The first frame starts at zero. Schedule the onset and any visible
        // release, then stop drawing as soon as the optical cue settles.
        if (pointer.is_some() && contact[2] < 1.) || (illuminated && pointer.is_none()) {
            frame.request_redraw();
        }
        let key = frame.device_key();
        let device = frame.device;
        if self.resources.as_ref().is_none_or(|r| r.key != key) {
            self.resources = Some(Resources::new(key, device, self.records.len()));
        }
        let resources = self.resources.as_mut().unwrap();
        // Identical pane geometry can still cover a moving backdrop.
        // Only skip the storage write, never the capture or draw.
        resources.upload(device, frame.queue, &mut self.records);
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
    use super::{Contact, RECORD, upload_panes};

    #[test]
    fn identical_panes_reuse_both_buffers_without_another_write() {
        let mut uploaded = Vec::with_capacity(RECORD);
        let mut staged = vec![0; RECORD];
        let allocations = (staged.as_ptr(), uploaded.as_ptr());
        let mut writes = 0;
        upload_panes(&mut uploaded, &mut staged, |_| writes += 1);
        for _ in 0..60 {
            staged.clear();
            staged.extend_from_slice(&[0; RECORD]);
            upload_panes(&mut uploaded, &mut staged, |_| writes += 1);
            assert_eq!((uploaded.as_ptr(), staged.as_ptr()), allocations);
        }
        assert_eq!(writes, 1);
    }

    #[test]
    fn pane_uploads_track_every_byte_length_and_buffer_lifetime() {
        let mut uploaded = Vec::with_capacity(2 * RECORD);
        let mut staged = Vec::with_capacity(2 * RECORD);
        let mut bytes = [0; 2 * RECORD];
        let mut writes = 0;
        let mut submit = |previous: &mut Vec<u8>, data: &[u8]| {
            staged.clear();
            staged.extend_from_slice(data);
            upload_panes(previous, &mut staged, |payload| {
                assert_eq!(payload, data);
                writes += 1;
            });
        };
        submit(&mut uploaded, &bytes);
        bytes[2 * RECORD - 1] = 1;
        submit(&mut uploaded, &bytes);
        submit(&mut uploaded, &bytes[..RECORD]);
        submit(&mut uploaded, &bytes);
        // A new buffer on the same or a new device has no submitted bytes.
        uploaded = Vec::with_capacity(2 * RECORD);
        submit(&mut uploaded, &bytes);
        assert_eq!(writes, 5);
    }

    #[test]
    fn press_light_stays_local_to_visible_controls() {
        let rect = [50., 120., 300., 90.];
        assert!(Contact::reaches([100., 164., 0.9, 0.], rect));
        assert!(Contact::reaches([349., 209., 0.1, 0.], rect));
        assert!(!Contact::reaches([350., 165., 0.9, 0.], rect));
        assert!(!Contact::reaches([100., 211., 0.9, 0.], rect));
        assert!(!Contact::reaches([100., 164., 0., 0.], rect));
    }

    #[test]
    fn optical_contact_uses_physical_pixels_and_expires_on_release() {
        let mut point = Contact::default();
        assert_eq!(point.sample(None, 2., 0.), [0.; 4]);
        assert_eq!(
            point.sample(Some((41., 100.)), 2., 0.1),
            [82., 200., 0., 0.]
        );
        let finger = Some((41., 100.));
        assert!((point.sample(finger, 2., 0.15)[2] - 0.82103).abs() < 0.0001);
        assert_eq!(point.sample(finger, 2., 0.3)[2], 1.);
        assert!(point.sample(None, 2., 0.31)[2] > 0.999);
        let fade = point.sample(None, 2., 0.56);
        assert!((fade[2] - 0.17897).abs() < 0.0001);
        assert!((fade[3] - 0.82103).abs() < 0.0001);
        assert_eq!(point.sample(None, 2., 1.2), [0.; 4]);
        assert_eq!(point.sample(Some((11., 2.)), 3., 1.5), [33., 6., 0., 0.]);
    }

    #[test]
    fn quick_retouch_does_not_inherit_the_previous_release() {
        let mut glow = Contact::default();
        glow.sample(Some((30., 47.)), 1., 0.);
        let release = glow.sample(None, 1., 0.025);
        assert!((0.4..0.5).contains(&release[2]));
        assert!(glow.sample(None, 1., 0.12)[3] > 0.);
        assert_eq!(
            glow.sample(Some((120., 230.)), 1., 0.14),
            [120., 230., 0., 0.]
        );
    }
}
