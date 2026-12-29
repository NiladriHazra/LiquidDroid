//! Push software glass bounds from the drawn frame, without polling or a
//! second renderer clock. Each binding and its Live slots belong to one app.
use super::*;
use std::cell::RefCell;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(typescript_type = "(panes: Float32Array) => void")]
    pub type PaneChange;
    #[wasm_bindgen(method, js_name = call)]
    fn report_panes(this: &PaneChange, ctx: &JsValue, panes: &[f32]);
}

#[derive(Default)]
pub(super) struct Binding {
    callback: RefCell<Option<PaneChange>>,
    nodes: RefCell<Vec<ld::WebPane>>,
    last: RefCell<Vec<f32>>,
    scratch: RefCell<Vec<f32>>,
}

impl Binding {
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
        self.nodes.borrow_mut().clear();
        self.reset();
    }

    pub(super) fn notify(&self) {
        let callback = self.callback.borrow();
        let Some(callback) = callback.as_ref() else {
            return;
        };
        let mut next = self.scratch.borrow_mut();
        next.clear();
        for node in self.nodes.borrow().iter() {
            node.append(&mut next);
        }
        let mut previous = self.last.borrow_mut();
        if *previous != *next {
            callback.report_panes(&JsValue::NULL, &next);
            std::mem::swap(&mut *previous, &mut *next);
        }
    }
}

#[wasm_bindgen]
impl Surface {
    pub fn observe_panes(&self, callback: PaneChange) {
        if self.stats.css_backdrop.get() {
            self.stats.panes.callback.replace(Some(callback));
            self.stats.panes.reset();
            self.app.update(|_, _| {});
        }
    }
}
