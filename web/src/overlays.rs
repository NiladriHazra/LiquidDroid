use super::scenes::{caption, stack};
use super::*;

fn choose(s: &mut Studio, choice: Option<usize>) {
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
    if s.demo.id == "sheet" {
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
            "menu-item" => ["Favorite", "Edit name", "Move to folder"],
            "menu-separator" => ["All tracks", "Favorites", "Clear filter"],
            "select" => ["Small", "Medium", "Large"],
            "actions" => ["Favorites", "Archive", "Remove"],
            _ => ["Newest", "Oldest", "By name"],
        };
        let title = match id {
            "alert" => {
                if d.picked {
                    "Photo deleted"
                } else {
                    "Delete photo"
                }
            }
            "sheet" => "Recording details",
            "popover" => "Show details",
            "menu-item" if !d.picked => "Edit recording",
            "menu-separator" if !d.picked => "Filter tracks",
            "actions" if !d.picked => "Move recording",
            _ => options[d.selected],
        };
        let b = Bounds::from_window(cx);
        let trigger = g.button("show", title, w.min(210.), Emphasis::Regular, present);
        // The software backdrop is composited behind Rune. Fade the launch
        // button as sheets and alerts cross it, so the two labels never stack.
        let cover = match id {
            "alert" | "actions" => d.modal.progress() * 2.5,
            "sheet" => d.sheet.fraction() * 2.5,
            _ => 0.,
        };
        let page = base.child(center.child(trigger.opacity(1. - cover.clamp(0., 1.))));
        if d.sheet.mounted() {
            let iw = (b.sheet_width() - 56.).max(150.).min(384.);
            let body = stack(iw)
                .child(caption(g, "Alpine lake"))
                .child(g.footnote("Stereo · 48 kHz · 02:17", iw))
                .child(g.button(
                    "done",
                    "Done",
                    iw.min(156.),
                    Emphasis::Prominent,
                    |s: &mut Studio| s.demo.sheet.dismiss(),
                ));
            let overlay = g.bottom_sheet(
                "info",
                "Recording details",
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
                    s.demo.picked = yes;
                    dismiss(s);
                },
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
            "popover" => g.popover(
                b,
                a,
                [w.min(220.), 116.],
                "Recording format",
                stack(w.min(220.) - 30.)
                    .child(caption(g, "Stereo · 48 kHz"))
                    .child(g.button("done", "Done", w.min(130.), Emphasis::Regular, dismiss)),
                dismiss,
            ),
            _ => {
                let mut entries = options.map(MenuItem::new);
                if id == "menu-item" {
                    entries[0] = MenuItem::new(options[0]).icon(&ic::HEART);
                    entries[1] = MenuItem::new(options[1]).icon(&ic::EDIT);
                    entries[2] = MenuItem::new(options[2]).icon(&ic::LAYERS);
                } else if id == "menu-separator" {
                    entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                    entries[2] = MenuItem::new(options[2]).separated();
                } else {
                    entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                }
                g.menu_items("options", b, a, t, &entries, choose)
            }
        };
        page.child(self.stats.panes.dimmer(overlay, g.reduced_transparency))
    }
}
