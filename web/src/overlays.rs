use super::scenes::{caption, stack};
use super::*;

fn choose(s: &mut Studio, choice: Option<usize>) {
    // Closing retains the painted panel until its last frame. A late tap
    // during that interval must not overwrite the completed selection.
    if !s.demo.modal.is_visible() {
        return;
    }
    if let Some(i) = choice {
        s.demo.selected = if s.demo.id == "menu-separator" && i == 2 {
            0
        } else {
            i
        };
        s.demo.picked = true;
    }
    s.demo.modal.set(false);
}
fn dismiss(s: &mut Studio) {
    s.demo.modal.set(false);
}
fn present(s: &mut Studio) {
    if s.demo.id == "alert" && s.demo.picked {
        s.demo.picked = false;
    } else if s.demo.id == "sheet" {
        s.demo.sheet.show(Detent::Medium);
    } else {
        s.demo.modal.set(true);
    }
}

impl Studio {
    pub(super) fn overlay(&self, g: Glass, cx: &Cx<Self>, base: El, center: El, w: f32) -> El {
        let d = &self.demo;
        let id = d.id.as_str();
        let options = match id {
            "menu-item" if d.mobile => ["Pin to top", "Add to favorites", ""],
            "menu" if d.mobile => ["Newest", "Oldest", "Title"],
            "menu-item" => ["Favorite", "Edit name", "Move to folder"],
            "menu-separator" => ["All tracks", "Favorites", "Clear filter"],
            "select" => ["Small", "Medium", "Large"],
            "actions" => ["Favorites", "Archive", "Remove"],
            _ => ["Newest", "Oldest", "By name"],
        };
        let title = match id {
            "alert" => {
                if d.picked {
                    "Undo delete"
                } else {
                    "Delete photo"
                }
            }
            "sheet" if d.mobile => "Details",
            "popover" if d.mobile => "Golden hour",
            "actions" if d.mobile => "Move track",
            "menu-item" if d.mobile && !d.picked => "Options",
            "menu-separator" if d.mobile => options[d.selected],
            "sheet" => "Recording details",
            "popover" => "Show details",
            "menu-item" if !d.picked => "Edit recording",
            "menu-separator" if !d.picked => "Filter tracks",
            "actions" if !d.picked => "Move recording",
            _ => options[d.selected],
        };
        let b = Bounds::from_window(cx);
        let mobile_page = d.mobile && matches!(id, "actions" | "popover");
        let anchored_page = mobile_page && b.height >= 610.;
        let button_width = if mobile_page {
            w
        } else if d.mobile && matches!(id, "menu" | "menu-item" | "menu-separator") {
            176.
        } else if d.mobile && id == "select" {
            116.
        } else {
            210.
        };
        let trigger = g.button(
            "show",
            title,
            w.min(button_width),
            Emphasis::Regular,
            present,
        );
        let trigger = if id == "alert" && d.picked {
            // Report the outcome and keep a real action under the same key,
            // so keyboard focus can return to the invoking control.
            let t = 1. - d.modal.progress();
            col()
                .w(w)
                .gap(12.)
                .items_center()
                .scale(if g.reduced_motion {
                    1.
                } else {
                    0.94 + 0.06 * t
                })
                .child(label("Photo deleted", 17., 560., g.ink()).role("status"))
                .child(trigger)
        } else if d.mobile {
            match id {
                "select" => super::scenes::card(
                    g,
                    w,
                    row()
                        .w(w - 32.)
                        .center_y()
                        .child(caption(g, "Size").grow(1.))
                        .child(trigger),
                ),
                "actions" => stack(w)
                    .child(super::scenes::heading(g, w, "Library"))
                    .child(trigger)
                    .child(g.group(
                        "folder",
                        w,
                        vec![row().w(w).h(54.).center().child(
                            label(&format!("Folder · {}", options[d.selected]), 17., 440., g.ink())
                                .w(w - 32.),
                        )],
                    )),
                "popover" => stack(w)
                    .child(super::scenes::heading(g, w, "Photography"))
                    .child(trigger),
                _ => trigger,
            }
        } else {
            trigger
        };
        // The software backdrop is composited behind Rune. Fade the launch
        // button as sheets and alerts cross it, so the two labels never stack.
        let cover = match id {
            "alert" | "actions" if !anchored_page => d.modal.progress() * 2.5,
            "sheet" => d.sheet.fraction() * 2.5,
            _ => 0.,
        };
        let frame = if anchored_page {
            col()
                .absolute(b.x, b.y + (b.height * 0.156).min(148.))
                .w(b.width)
                .items_center()
        } else {
            center
        };
        let page = base.child(frame.child(trigger.opacity(1. - cover.clamp(0., 1.))));
        if d.sheet.mounted() {
            let iw = (b.sheet_width() - 56.).max(150.).min(384.);
            let body = stack(iw)
                .child(caption(
                    g,
                    if d.mobile { "Coastline" } else { "Alpine lake" },
                ))
                .child(g.footnote(
                    if d.mobile {
                        "Field recordings  ·  3 min"
                    } else {
                        "Stereo · 48 kHz · 02:17"
                    },
                    iw,
                ))
                .child(g.button(
                    "done",
                    "Done",
                    if d.mobile { iw } else { iw.min(156.) },
                    Emphasis::Prominent,
                    |s: &mut Studio| s.demo.sheet.dismiss(),
                ));
            let overlay = g.bottom_sheet(
                "info",
                if d.mobile {
                    "Track details"
                } else {
                    "Recording details"
                },
                b,
                &d.sheet,
                |s: &mut Studio| &mut s.demo.sheet,
                body,
            );
            return page.child(self.stats.panes.dimmer(overlay, g.reduced_transparency));
        }
        if !d.modal.mounted() {
            return page;
        }
        let t = d.modal.progress();
        let a = b.anchor(cx, "show");
        let overlay = match id {
            "alert" => g.alert_with_role(
                b,
                t,
                "Delete photo?",
                "This removes the photo from your sample album.",
                "Delete",
                "Cancel",
                Emphasis::Destructive,
                |s: &mut Studio, yes| {
                    if s.demo.modal.is_visible() {
                        if yes {
                            s.demo.picked = true;
                        }
                        dismiss(s);
                    }
                },
            ),
            "actions" if d.mobile => g.action_sheet(
                b,
                t,
                "Move track",
                "",
                &options[..2],
                None,
                "Cancel",
                choose,
            ),
            "actions" => g.action_sheet(
                b,
                t,
                "Move recording",
                "Alpine lake",
                &options,
                Some(2),
                "Cancel",
                choose,
            ),
            "popover" if d.mobile => {
                let width = w.min(296.);
                g.popover(
                    b,
                    a,
                    [width, 140.],
                    "Golden hour",
                    label("Warm, soft light just before sunset.", 16., 410., g.ink())
                        .w(width - 32.)
                        .wrap(),
                    dismiss,
                )
                .opacity(t)
            }
            "popover" => g
                .popover(
                    b,
                    a,
                    [w.min(220.), 116.],
                    "Recording format",
                    stack(w.min(220.) - 30.)
                        .child(caption(g, "Stereo · 48 kHz"))
                        .child(g.button("done", "Done", w.min(130.), Emphasis::Regular, dismiss)),
                    dismiss,
                )
                .opacity(t),
            _ => {
                let mut entries = options.map(MenuItem::new);
                if id == "menu-item" && d.mobile {
                    if d.picked {
                        entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                    }
                } else if id == "menu-item" {
                    entries[0] = MenuItem::new(options[0]).icon(&ic::HEART);
                    entries[1] = MenuItem::new(options[1]).icon(&ic::EDIT);
                    entries[2] = MenuItem::new(options[2]).icon(&ic::LAYERS);
                } else if id == "menu-separator" {
                    entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                    entries[2] = MenuItem::new(options[2]).separated();
                } else {
                    entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                }
                let n = if id == "menu-item" && d.mobile { 2 } else { 3 };
                g.menu_items("options", b, a, t, &entries[..n], choose)
            }
        };
        page.child(self.stats.panes.dimmer(overlay, g.reduced_transparency))
    }
}
