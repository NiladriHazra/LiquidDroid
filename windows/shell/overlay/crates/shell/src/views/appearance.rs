//! LiquidDroid changes to Smooth, GPL-3.0-only, 2027-01-02.
//! Keep theme choices in the scrollable Settings body. The miniatures use
//! the current wallpaper, shell palette, taskbar mark and status glyphs.
use super::*;
use crate::views::bar;
use smooth_core::color::{Color, Palette};

impl List<'_, '_, '_> {
    pub(super) fn theme(&mut self) {
        let current = self.ui.st.cfg.look.theme;
        let variants = [
            (tr("Dark"), Theme::Dark),
            (tr("Light"), Theme::Light),
            (tr("Like Windows"), Theme::Auto),
        ];
        let choices = variants.map(|(label, theme)| {
            let set: Change = Rc::new(move |cfg: &mut Config| cfg.look.theme = theme);
            (label, current == theme, set)
        });
        let width = (self.a.w - 16.) / 3.;
        // Preserve the existing compact selector for long translations and
        // reduced transparency. Measurement and painting use the same branch.
        if !self.ui.st.look.transparency
            || width < 148.
            || choices
                .iter()
                .any(|(label, _, _)| self.ui.p.measure(label, 13., 600) + 54. > width)
        {
            self.pick(tr("Theme"), "", &choices);
            return;
        }

        // The body painter can be just one virtual strip. Derive the
        // viewport from the same display context in both layout passes.
        let panel = frame(self.ui.st, self.ui.ctx);
        let row = self.a.cut_top(sizes::theme_height(panel.h));
        if self.dry {
            return;
        }
        let ui = &mut self.ui;
        let c = ui.c;
        let accent = if c.accent.contrast(c.solid) >= 3. {
            c.accent
        } else {
            c.accent.mix(c.text, 0.42)
        };
        for (i, (slot, (label, selected, set))) in
            row.columns(3, 8.).into_iter().zip(choices).enumerate()
        {
            let card = slot.inset(1.5, 4.);
            let pic = rect(card.x + 5., card.y + 5., card.w - 10., card.h - 34.);
            ui.p.fill(card, 15., if selected { c.raised } else { c.card });
            thumbnail(ui, pic, variants[i].1);
            let caption = rect(card.x, pic.bottom(), card.w, 28.);
            ui.center(
                label,
                caption,
                13.,
                if selected { 600 } else { 400 },
                c.text,
            );
            if selected {
                ui.p.stroke(card, 15., 2., accent);
                ui.p.icon(
                    g::CHECK,
                    rect(card.x + 5., caption.y, 20., caption.h),
                    14.,
                    c.text,
                );
            }
            let spot = ui.spot(card, label, 15., Act::Set(set));
            spot.role = Role::Radio(selected);
            spot.detail = tr("Theme").into();
        }
    }
}

fn thumbnail(ui: &mut Ui, pic: Rect, theme: Theme) {
    let c = ui.c;
    if let Some(wall) = &ui.st.wallpaper {
        ui.p.image(wall, pic, 11., 1.);
    } else {
        ui.p.fill_gradient(pic, 11., &[(0., c.accent), (1., c.solid)], true);
    }
    let left = rect(pic.cx() - 62., pic.cy() - 15., 48., 30.);
    let right = rect(pic.cx() - 10., pic.cy() - 15., 72., 30.);
    let draw = |ui: &Ui, r: Rect, dark| {
        let style = Palette::new(dark, c.accent, ui.st.cfg.look.tint);
        ui.p.fill(r.offset(0., 1.5), 15., Color::BLACK.alpha(0.19));
        if ui.glass() {
            ui.p.fill_gradient(r, 15., &[(0., style.tint.0), (1., style.tint.1)], false);
        } else {
            ui.p.fill(r, 15., style.solid);
        }
        ui.p.stroke(r, 15., 1. / ui.p.scale, style.rim);
        style
    };
    // With automatic appearance each of the two real islands shows a
    // different palette. No icon or label straddles the color boundary.
    let status = draw(ui, left, theme == Theme::Dark);
    let apps = draw(ui, right, theme != Theme::Light);
    let mut icons = left.inset(6., 0.);
    for glyph in [bar::net_glyph(ui.st), bar::volume_glyph(ui.st)] {
        ui.p.icon(glyph, icons.cut_left(18.), 12., status.text);
    }
    let mut icons = right.inset(6., 0.);
    draw_sprite(
        ui.p,
        &apps,
        &Drawn::Mark,
        icons.cut_left(20.).center(18., 18.),
    );
    for glyph in [g::SEARCH, g::SETTINGS] {
        ui.p.icon(glyph, icons.cut_left(20.), 13., apps.text);
    }
}
