//! Input surfaces preserve Rune's native IME, focus, selection, undo and accessibility.
use crate::{Glass, label};
use rune::{El, TextEdit, col, el, row};
use rune_kit::{
    ColorPicker, DatePicker, DatePickerState, DateWheel, DateWheelState, Hsv, TextInput, TimeWheel,
    TimeWheelState, WheelIndicatorStyle, WheelOption, WheelPicker, WheelPickerState, glyphs,
};
mod search;
pub use search::FloatingSearch;
mod selection;
pub use selection::SelectionLabels;

#[derive(Clone, Copy, Default)]
pub enum Field {
    #[default]
    Text,
    Search,
    Invalid,
}

impl Glass {
    pub fn field<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        kind: Field,
        edit: &TextEdit,
        access: impl Fn(&mut S) -> &mut TextEdit + 'static,
    ) -> El {
        let mut base = self.panel(row().key(key).size(w, 52.).center_y(), 26.);
        if matches!(kind, Field::Invalid) {
            base = base.border(1.5, rune::Color::srgb(0xca3031));
        }
        base.child(self.editor(name, w, kind, edit, access))
    }

    fn editor<S: 'static>(
        self,
        name: &str,
        w: f32,
        kind: Field,
        edit: &TextEdit,
        access: impl Fn(&mut S) -> &mut TextEdit + 'static,
    ) -> El {
        let k = self.kit();
        let mut field = TextInput::new(edit)
            .label(name)
            .placeholder(name)
            .height(48.)
            .text_style(crate::typography::platform_style(
                self.type_size(17.).min(29.),
                430.,
            ))
            .plain();
        if edit.text.is_empty() {
            field = field.on_edit(access);
        } else {
            // Rune draws the clear accessory but leaves its action to the host.
            let model = edit.model_id();
            let access = std::rc::Rc::new(access);
            let clear = access.clone();
            field = field
                .on_edit(move |s: &mut S| access(s))
                .clear_button()
                .on_action(move |s: &mut S, tx| {
                    let edit = clear(s);
                    if edit.model_id() == model && !edit.text.is_empty() {
                        edit.replace_text_recorded("");
                        tx.haptic(crate::feedback::ACTIVATE);
                    }
                });
        }
        if matches!(kind, Field::Search) {
            field = field.leading_icon(&glyphs::SEARCH).leading_icon_size(19.);
        }
        if matches!(kind, Field::Invalid) {
            field = field.invalid(true);
        }
        el().w((w - 24.).max(1.)).ml(12.).child(field.build(&k))
    }

    pub fn search_token<S: 'static>(
        self,
        key: &str,
        name: &str,
        remove: impl Fn(&mut S) + 'static,
    ) -> El {
        self.pressable(
            row()
                .key(key)
                .center_y()
                .h(44.)
                .gap(6.)
                .px(14.)
                .radius(22.)
                .fill(self.accent().alpha(0.14)),
        )
        .label(format!("Remove {name}"))
        .on_press(crate::feedback::action(remove))
        .child(label(name, 15., 540., self.accent()).a11y_hidden())
        .child(
            rune::icon(&glyphs::CLOSE, 14.)
                .color(self.accent())
                .a11y_hidden(),
        )
    }

    pub fn calendar<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        model: &DatePickerState,
        access: impl Fn(&mut S) -> &mut DatePickerState + 'static,
    ) -> El {
        self.panel(
            col()
                .key(format!("{key}-panel"))
                .w(w)
                .items_center()
                .py(10.),
            26.,
        )
        .child(
            DatePicker::new(model)
                .key(key)
                .label(name)
                .on_edit(access)
                .on_select_tx(|_: &mut S, _, tx| tx.haptic(rune::Haptic::Selection))
                .on_range_anchor_tx(|_: &mut S, _, tx| tx.haptic(rune::Haptic::Selection))
                .on_select_range_tx(|_: &mut S, _, tx| tx.haptic(rune::Haptic::Selection))
                .build(&self.kit()),
        )
    }
    pub fn date_wheel<S: 'static>(
        self,
        key: &str,
        name: &str,
        model: &DateWheelState,
        access: impl Fn(&mut S) -> &mut DateWheelState + 'static,
    ) -> El {
        DateWheel::new(model)
            .key(key)
            .label(name)
            .item_height(40.)
            .visible_count(5)
            .reduced_motion(self.reduced_motion)
            .haptics(true)
            .on_edit(access)
            .build(&self.kit())
    }
    pub fn time_wheel<S: 'static>(
        self,
        key: &str,
        name: &str,
        model: &TimeWheelState,
        hour12: bool,
        access: impl Fn(&mut S) -> &mut TimeWheelState + 'static,
    ) -> El {
        TimeWheel::new(model)
            .key(key)
            .label(name)
            .hour_12(hour12)
            .item_height(40.)
            .visible_count(5)
            .minute_rollover(true)
            .reduced_motion(self.reduced_motion)
            .haptics(true)
            .on_edit(access)
            .build(&self.wheel_kit())
    }
    pub fn picker<S: 'static, T: Clone + PartialEq + 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        items: &[WheelOption<T>],
        current: T,
        state: &WheelPickerState,
        access: impl Fn(&mut S) -> &mut WheelPickerState + 'static,
        change: impl Fn(&mut S, T) + 'static,
    ) -> El {
        let style = WheelIndicatorStyle::new()
            .fill(self.ink().alpha(0.09))
            .radius(15.);
        WheelPicker::new(state, items)
            .key(key)
            .label(name)
            .value(Some(current))
            .width(w)
            .visible_count(5)
            .item_height(40.)
            .haptics(true)
            .reduced_motion(self.reduced_motion)
            .indicator(style)
            .on_edit(access)
            .on_change(change)
            .build(&self.wheel_kit())
    }

    pub fn color_well<S: 'static>(
        self,
        key: &str,
        name: &str,
        hsv: Hsv,
        open: impl Fn(&mut S) + 'static,
    ) -> El {
        self.pressable(
            el().key(key)
                .size(48., 48.)
                .center()
                .radius(24.)
                .border(2., self.ink().alpha(0.16)),
        )
        .label(format!("{name} {}", hsv.hex()))
        .on_press(crate::feedback::action(open))
        .child(el().size(38., 38.).radius(19.).fill(hsv.to_color()))
    }

    pub fn color_picker<S: 'static>(
        self,
        key: &str,
        name: &str,
        w: f32,
        hsv: Hsv,
        change: impl Fn(&mut S, Hsv) + 'static,
    ) -> El {
        let colors = [
            [0, 102, 255],
            [142, 72, 249],
            [255, 44, 112],
            [255, 98, 35],
            [255, 186, 0],
            [37, 190, 100],
        ];
        ColorPicker::new(hsv)
            .label(name)
            .size(w, 160.)
            .swatches(colors.map(Hsv::from_srgb8))
            .on_change(move |s: &mut S, value, _| change(s, value))
            .on_commit(|_: &mut S, _, tx| tx.haptic(rune::Haptic::Selection))
            .build(&self.kit())
            .key(key)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use rune::{Cx, Env, Runtime, TouchPhase};

    #[test]
    fn clear_button_only_clears_on_activation_and_preserves_undo() {
        fn field(edit: &TextEdit, _: &mut Cx<TextEdit>) -> El {
            Glass::default().field(
                "query",
                "Query",
                320.,
                Field::Search,
                edit,
                |s: &mut TextEdit| s,
            )
        }
        let mut ui = Runtime::new(
            TextEdit::new("Ocean 🌊"),
            field,
            (340., 90.),
            Env::new(false, 1.),
        );
        ui.frame(0.);
        let (x, y) = ui.find("action").expect("clear button");
        ui.touch(1, TouchPhase::Started, x, y, 0.1);
        ui.frame(0.1);
        ui.touch(1, TouchPhase::Cancelled, x, y, 0.2);
        ui.frame(0.1);
        assert_eq!(ui.state.text, "Ocean 🌊");
        assert!(ui.take_haptics().is_empty());

        ui.touch(1, TouchPhase::Started, x, y, 0.3);
        ui.frame(0.1);
        ui.touch(1, TouchPhase::Ended, x, y, 0.4);
        ui.frame(0.1);
        assert!(ui.state.text.is_empty());
        assert!(ui.find("action").is_none());
        assert_eq!(ui.take_haptics(), [crate::feedback::ACTIVATE]);

        ui.state.undo();
        assert_eq!(ui.state.text, "Ocean 🌊");
        ui.state.replace_text("");
        ui.frame(0.1);
        assert!(ui.take_haptics().is_empty());
    }
}
