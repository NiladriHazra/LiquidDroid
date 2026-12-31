//! Anchored menus. An item keeps its index even when disabled or separated.
use super::{AnchorRect, Bounds, dim};
use crate::{Glass, symbols};
use rune::{Color, Direction, El, Haptic, Icon, ScrollSpec, Tx, col, el, icon, row};
use std::rc::Rc;

#[derive(Clone, Copy)]
pub struct MenuItem<'a> {
    pub title: &'a str,
    pub glyph: Option<&'static Icon>,
    pub checked: Option<bool>,
    pub enabled: bool,
    pub destructive: bool,
    pub submenu: bool,
    pub separator: bool,
}
impl<'a> MenuItem<'a> {
    pub fn new(title: &'a str) -> Self {
        Self {
            title,
            glyph: None,
            checked: None,
            enabled: true,
            destructive: false,
            submenu: false,
            separator: false,
        }
    }
    pub fn icon(mut self, glyph: &'static Icon) -> Self {
        self.glyph = Some(glyph);
        self
    }
    pub fn checked(mut self, on: bool) -> Self {
        self.checked = Some(on);
        self
    }
    pub fn enabled(mut self, on: bool) -> Self {
        self.enabled = on;
        self
    }
    pub fn destructive(mut self) -> Self {
        self.destructive = true;
        self
    }
    pub fn submenu(mut self) -> Self {
        self.submenu = true;
        self
    }
    pub fn separated(mut self) -> Self {
        self.separator = true;
        self
    }
}

impl Glass {
    pub fn menu<S: 'static>(
        self,
        key: &str,
        bounds: Bounds,
        anchor: impl Into<AnchorRect>,
        progress: f32,
        items: &[impl AsRef<str>],
        select: impl Fn(&mut S, Option<usize>) + 'static,
    ) -> El {
        let rows: Vec<_> = items.iter().map(|s| MenuItem::new(s.as_ref())).collect();
        self.menu_items(key, bounds, anchor, progress, &rows, select)
    }

    /// The callback receives the logical item index or None on outside dismissal.
    /// To present a submenu, change the items while retaining the same anchor.
    pub fn menu_items<S: 'static>(
        self,
        key: &str,
        bounds: Bounds,
        anchor: impl Into<AnchorRect>,
        progress: f32,
        items: &[MenuItem<'_>],
        select: impl Fn(&mut S, Option<usize>) + 'static,
    ) -> El {
        self.menu_page(key, bounds, anchor.into(), progress, items, None, select)
    }

    /// Optional return item for a child menu. Back follows the item while
    /// an outside tap dismisses the entire menu.
    pub fn menu_page<S: 'static>(
        self,
        key: &str,
        bounds: Bounds,
        anchor: AnchorRect,
        progress: f32,
        items: &[MenuItem<'_>],
        back_index: Option<usize>,
        select: impl Fn(&mut S, Option<usize>) + 'static,
    ) -> El {
        let cb = Rc::new(select);
        let back = cb.clone();
        let back_index = back_index.filter(|&i| items.get(i).is_some_and(|item| item.enabled));
        let preferred = 260. + (self.type_size(16.) - 16.).clamp(0., 20.) * 5.;
        let w = (bounds.width - 24.).clamp(1., preferred);
        let inner = (w - 16.).max(1.);
        let row_h = (self.type_size(16.) * 1.45 + 24.).ceil().max(48.);
        let dividers = items.iter().skip(1).filter(|e| e.separator).count();
        let h = (items.len() as f32 * row_h + dividers as f32 * 9. + 16.)
            .min((bounds.height - 16.).max(1.));
        let [x, y] = bounds.anchored(anchor, [w, h]);
        let mut list = col()
            .key(format!("{key}-list"))
            .size(w, h)
            .scroll(ScrollSpec::default())
            .py(8.)
            .items_center();
        let icons = items
            .iter()
            .any(|e| e.glyph.is_some() || e.checked.is_some());
        for (i, action) in items.iter().enumerate() {
            let color = if !action.enabled {
                self.muted().alpha(0.62)
            } else if action.destructive {
                Color::srgb(if self.dark { 0xff6961 } else { 0xca232b })
            } else {
                self.ink()
            };
            if action.separator && i > 0 {
                list = list.child(
                    el().size(w, 9.)
                        .center()
                        .a11y_hidden()
                        .child(el().size(w, 0.65).fill(self.ink().alpha(0.15))),
                );
            }
            let mut item = row()
                .key(format!("{key}-{i}"))
                .size(inner, row_h)
                .radius(16.)
                .px(12.)
                .gap(10.)
                .center_y()
                .label(action.title)
                .dir(if self.rtl {
                    Direction::Rtl
                } else {
                    Direction::Ltr
                })
                .disabled(!action.enabled)
                .focusable(action.enabled);
            item = if let Some(on) = action.checked {
                item.role("menuitemcheckbox").checked(on)
            } else {
                item.role("menuitem")
            };
            if action.enabled {
                // The Web preview has no native menu highlight animation.
                // Use the same Rune press spring as buttons, inside the row.
                #[cfg(target_arch = "wasm32")]
                if !self.reduced_motion {
                    item = item
                        .press_scale_xy(0.97, 0.94)
                        .press_motion(rune::tok::motion::SNAPPY, rune::tok::motion::PLAYFUL);
                }
                let f = cb.clone();
                item = item
                    .press_fill(self.ink().alpha(0.12))
                    .hover_fill(self.ink().alpha(0.07))
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        tx.haptic(Haptic::Selection);
                        f(s, Some(i));
                    });
            }
            if icons {
                let mut slot = el().size(22., 22.).center().a11y_hidden();
                if let Some(glyph) = if action.checked == Some(true) {
                    Some(&symbols::CHECK)
                } else {
                    action.glyph
                } {
                    slot = slot.child(icon(glyph, 20.).color(color));
                }
                item = item.child(slot);
            }
            item = item.child(
                self.content_label(action.title, 16., 490., color)
                    .grow(1.)
                    .shrink()
                    .min_w(0.)
                    .truncate()
                    .a11y_hidden(),
            );
            if action.submenu {
                let glyph = if self.rtl {
                    &symbols::BACK
                } else {
                    &symbols::NEXT
                };
                item = item.child(icon(glyph, 16.).color(self.muted()).a11y_hidden());
            }
            list = list.child(item);
        }
        let p = progress.clamp(0., 1.);
        let panel = self.overlay_shadow(
            col().key(key).absolute(x, y).size(w, h),
            7.,
            19.,
            if self.dark { 0.29 } else { 0.14 },
        );
        let frame = self
            .panel(panel, 26.)
            .role("menu")
            .origin(
                ((anchor.0[0] + anchor.0[2] * 0.5 - x) / w).clamp(0., 1.),
                if y < anchor.0[1] { 1. } else { 0. },
            )
            .opacity((p * 2.25).min(1.))
            .scale(if self.reduced_motion {
                1.
            } else {
                0.71 + p * 0.29
            })
            .modal(true, move |s: &mut S| cb(s, None))
            .on_back_gesture(move |s: &mut S, event, _| {
                if matches!(event, rune::BackGestureEvent::Committed) {
                    back(s, back_index);
                }
                true
            })
            .child(list.clip_rounded(26.));
        dim(0.055 * p).child(frame)
    }
}
