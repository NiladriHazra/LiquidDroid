use super::scenes::{caption, stack};
use super::*;

fn choose(s: &mut Studio, choice: Option<usize>) {
    if let Some(i) = choice {
        s.demo.selected = i;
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
            "menu-separator" => ["New note", "Duplicate", "Delete"],
            "select" => ["Studio", "Hall", "Live"],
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
            "menu-separator" if !d.picked => "Note actions",
            "actions" if !d.picked => "Move recording",
            _ => options[d.selected],
        };
        let b = Bounds::from_window(cx);
        let trigger = g.button("show", title, w.min(210.), Emphasis::Regular, present);
        let page = base.child(center.child(trigger));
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
            return page.child(g.bottom_sheet(
                "info",
                "Recording details",
                b,
                &d.sheet,
                |s: &mut Studio| &mut s.demo.sheet,
                body,
            ));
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
                    entries[2] = MenuItem::new(options[2]).separated().destructive();
                } else {
                    entries[d.selected] = MenuItem::new(options[d.selected]).checked(true);
                }
                g.menu_items("options", b, a, t, &entries, choose)
            }
        };
        page.child(overlay)
    }
}
