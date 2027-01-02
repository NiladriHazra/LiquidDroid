//! Push software glass bounds from the drawn frame, without polling or a
//! second renderer clock. Each binding and its Live slots belong to one app.
use super::*;
use std::cell::RefCell;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(
        typescript_type = "(panes: Float32Array, dim: number, shift: number, palette: Float32Array) => void"
    )]
    pub type PaneChange;
    #[wasm_bindgen(typescript_type = "(dim: number) => void")]
    pub type DimChange;
    #[wasm_bindgen(method, js_name = call)]
    fn report_dim(this: &DimChange, ctx: &JsValue, dim: f32);
    #[wasm_bindgen(method, js_name = call)]
    fn report_panes(
        this: &PaneChange,
        ctx: &JsValue,
        panes: &[f32],
        dim: f32,
        shift: f32,
        palette: &[f32],
    );
}

// The picker is a sibling of the optical layer. Changing its color must
// neither invalidate glass tiles nor initiate a new backdrop readback.
pub(super) struct Palette {
    pub field: rune::Live<[f32; 4]>,
    pub opacity: rune::Live<[f32; 4]>,
    pub thumb: rune::Live<[f32; 4]>,
    pub sample: rune::Live<[f32; 4]>,
    pub alpha: f32,
    pub rgb: u32,
    pub spectrum: Option<[f32; 6]>,
}

impl Palette {
    fn append(&self, data: &mut Vec<f32>) {
        let track = self.opacity.get();
        if track[2] <= 0. || track[3] <= 0. {
            return;
        }
        data.extend(track);
        data.push(self.rgb as f32);
        data.extend(self.thumb.get());
        data.extend(self.sample.get());
        data.push(self.alpha);
        if let Some(values) = self.spectrum {
            data.extend(self.field.get());
            data.extend(values);
        }
    }
}

#[derive(Default)]
pub(super) struct Binding {
    callback: RefCell<Option<PaneChange>>,
    dim_callback: RefCell<Option<DimChange>>,
    shade: Cell<f32>,
    reported: Cell<f32>,
    nodes: RefCell<Vec<ld::WebPane>>,
    pub(super) palette: RefCell<Option<Palette>>,
    dim: Cell<f32>,
    last_dim: Cell<f32>,
    shift: Cell<f32>,
    last_shift: Cell<f32>,
    last: RefCell<Vec<f32>>,
    scratch: RefCell<Vec<f32>>,
}

impl Binding {
    pub(super) fn begin(&self, shift: f32) {
        self.shift.set(shift);
        self.palette.take();
        self.dim.set(0.);
        self.shade.set(0.);
    }

    // Only a full-canvas black dimmer is interchangeable with the canvas
    // background. Keep opaque scenes, colored fills and other renderers in Rune.
    pub(super) fn dimmer(&self, overlay: El, opaque: bool) -> El {
        let fill = overlay.vis.fill;
        if fill != Color::BLACK.alpha(fill.a) {
            return overlay;
        }
        self.shade.set(fill.a);
        if opaque || self.callback.borrow().is_none() {
            return overlay;
        }
        self.dim.set(fill.a);
        overlay.fill(Color::BLACK.alpha(0.))
    }

    pub(super) fn collect(&self, root: &El) {
        if self.callback.borrow().is_some() {
            ld::WebPane::collect(root, &mut self.nodes.borrow_mut());
        }
    }

    pub(super) fn reset(&self) {
        self.last.borrow_mut().clear();
    }

    pub(super) fn close(&self) {
        self.callback.take();
        self.dim_callback.take();
        self.nodes.borrow_mut().clear();
        self.palette.take();
        self.reset();
    }

    pub(super) fn notify(&self) {
        let shade = self.shade.get();
        if self.reported.replace(shade) != shade
            && let Some(observer) = self.dim_callback.borrow().as_ref()
        {
            observer.report_dim(&JsValue::NULL, shade);
        }
        let callback = self.callback.borrow();
        let Some(callback) = callback.as_ref() else {
            return;
        };
        let mut next = self.scratch.borrow_mut();
        next.clear();
        for node in self.nodes.borrow().iter() {
            node.append(&mut next);
        }
        let end = next.len();
        if let Some(palette) = self.palette.borrow().as_ref() {
            palette.append(&mut next);
        }
        let mut previous = self.last.borrow_mut();
        let dim = self.dim.get();
        let shift = self.shift.get();
        if *previous != *next || dim != self.last_dim.get() || shift != self.last_shift.get() {
            self.last_dim.set(dim);
            self.last_shift.set(shift);
            callback.report_panes(&JsValue::NULL, &next[..end], dim, shift, &next[end..]);
            std::mem::swap(&mut *previous, &mut *next);
        }
    }
}

#[wasm_bindgen]
impl Surface {
    // A surrounding HTML screen can extend the same dimmer beyond the
    // canvas without reading pixels or polling an animation in JavaScript.
    pub fn observe_dim(&self, callback: DimChange) {
        self.stats.panes.dim_callback.replace(Some(callback));
        self.stats.panes.reported.set(0.);
        self.app.update(|_, _| {});
    }
    // The host signals after its first successful optical paint and again
    // if readback becomes unavailable, for example on a cross-origin image.
    pub fn composite_panels(&self, available: bool) {
        self.app.update_if(move |s, _| {
            if s.optics.composite_panels == available {
                return false;
            }
            s.optics.composite_panels = available;
            true
        });
    }

    pub fn observe_panes(&self, callback: PaneChange) {
        if self.stats.css_backdrop.get() {
            self.stats.panes.callback.replace(Some(callback));
            self.stats.panes.reset();
            self.app.update(|_, _| {});
        }
    }
}
