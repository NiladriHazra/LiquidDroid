use super::scenes::{caption, card, stack};
use super::*;
mod calendar;
mod duration;
pub(crate) use duration::DurationWheels;
mod palette;
mod wheel;
use wheel::WheelStyle;
pub(super) const MONTHS: [&str; 12] = [
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
];
pub(super) const CITIES: [&str; 14] = [
    "Amsterdam",
    "Berlin",
    "Copenhagen",
    "Florence",
    "Kyoto",
    "Lisbon",
    "Milan",
    "Oslo",
    "Paris",
    "Prague",
    "Rome",
    "Seoul",
    "Tokyo",
    "Vienna",
];

// The Android gallery's spectrum moves from white to black across each row.
// Hue runs down the center, with red at both ends.
// Use the same lightness model for the shader-free gradient and hit testing.
// Keep the binding in HSV so that the same value survives a tab switch and
// changing brightness to zero never discards the user's hue.
#[derive(Clone, Copy)]
struct Spectrum {
    hue: f32,
    light: f32,
    saturation: f32,
}
impl Spectrum {
    fn from_color(color: Hsv) -> Self {
        let light = color.v * (1. - color.s * 0.5);
        let range = light.min(1. - light);
        Self {
            hue: color.h,
            light,
            saturation: if range > 1e-6 {
                ((color.v - light) / range).clamp(0., 1.)
            } else {
                1.
            },
        }
    }

    fn color(self) -> Hsv {
        let v = self.light + self.saturation * self.light.min(1. - self.light);
        let s = if v > 1e-6 {
            2. * (1. - self.light / v)
        } else {
            1.
        };
        Hsv::new(self.hue, s, v)
    }

    fn plane(
        self,
        g: Glass,
        w: f32,
        h: f32,
        active: bool,
        layer: Option<&mut panes::Palette>,
    ) -> El {
        use ld::rune_kit::headless::ColorPicker;
        let (x, y) = self.cursor();
        let h = (h - 34.).max(64.);
        let ink = self.color().to_color();
        let drag = active && !g.reduced_motion;
        let ring = |x: f32, y: f32, radius: f32| {
            el().absolute(x - radius, y - radius)
                .size(2. * radius, 2. * radius)
                .radius(radius)
                .fill(ink)
                .border(if drag { 3. } else { 2.5 }, Color::WHITE)
                .box_shadow(rune::Shadow {
                    blur: 4.,
                    color: Color::BLACK.alpha(0.42),
                    ..Default::default()
                })
                .a11y_hidden()
        };
        let r = if drag { 16. } else { 10.5 };
        let square = el().key("hue-lightness").size(w, h).radius(14.);
        let square = if let Some(plate) = layer.as_ref() {
            square.drawn_rect_into(&plate.field)
        } else {
            let background = palette::PLANE
                .with(|pixels| el().size(w, h).radius(14.).pixels(pixels).a11y_hidden());
            square.child(background).child(ring(
                (x * w).clamp(r, w - r),
                (y * h).clamp(r, h - r),
                r,
            ))
        };
        let kit = g.kit();
        // The Rune headless plane handles pointer capture, keyboard steps,
        // accessibility and cancellation. Its two normalized coordinates
        // measure distance from the left and bottom edges, respectively.
        let picker = ColorPicker::new(Hsv::new(0., x, 1. - y))
            .on_change(|s: &mut Studio, point, tx| {
                tx.wake_after(Duration::ZERO);
                let d = &mut s.demo;
                d.picking.get_or_insert(d.color);
                d.color = Self::at(point.s, 1. - point.v).color();
            })
            .on_cancel(|s: &mut Studio, _, _| {
                if let Some(initial) = s.demo.picking.take() {
                    s.demo.color = initial
                }
            })
            .on_commit(|s: &mut Studio, _, _| s.demo.picking = None);
        let square = picker
            .wire_plane(kit.focus_ring(square, 2., 2.))
            .label("Hue and lightness")
            .a11y_value(format!(
                "{:.0} degrees, {:.0}% lightness",
                self.hue,
                self.light * 100.
            ));
        let first = Self {
            saturation: 0.,
            ..self
        }
        .color();
        let last = Self {
            saturation: 1.,
            ..self
        }
        .color();
        let strip = el().key("saturation").size(w, 34.);
        let strip = if let Some(plate) = layer {
            plate.spectrum = Some([
                x,
                y,
                r,
                self.saturation,
                rgb_bits(first) as f32,
                rgb_bits(last) as f32,
            ]);
            strip
        } else {
            strip
                .child(
                    el().absolute(0., 12.)
                        .size(w, 10.)
                        .radius(5.)
                        .linear_gradient(
                            std::f32::consts::FRAC_PI_2,
                            [(0., first.to_color()), (1., last.to_color())],
                        )
                        .a11y_hidden(),
                )
                .child(ring((self.saturation * w).clamp(10., w - 10.), 17., 10.))
        };
        let saturation = ColorPicker::new(self.color())
            .alpha(self.saturation)
            .on_alpha_change(move |s: &mut Studio, value, tx| {
                tx.wake_after(Duration::ZERO);
                s.demo.color = Self {
                    saturation: value,
                    ..self
                }
                .color();
            })
            .wire_alpha(kit.focus_ring(strip.radius(10.), 2., 0.))
            .label("Saturation")
            .a11y_value(format!("{:.0}%", self.saturation * 100.));
        col().key("spectrum").w(w).child(square).child(saturation)
    }
}

fn rgb_bits(color: Hsv) -> u32 {
    let [r, g, b] = color.to_srgb8();
    u32::from_be_bytes([0, r, g, b])
}

impl Studio {
    fn swatches(&self, g: Glass, w: f32, rows: usize, selected: Hsv) -> El {
        const DEFAULTS: [u32; 9] = [
            0, 0x007aff, 0x34c759, 0xffcc00, 0xff3b30, 0xff9500, 0xaf52de, 0x5856d6, 0xff2d55,
        ];
        let d = &self.demo;
        let side = if rows == 1 { 34. } else { 62. };
        let columns = (((w - side - 8.) / 36.) as usize).clamp(3, 5);
        let cell_w = (w - side - 8.) / columns as f32;
        let count = columns * rows;
        let sample = el().size(side, side).a11y_hidden();
        let sample = if let Some(plate) = self.stats.panes.palette.borrow().as_ref() {
            sample.drawn_rect_into(&plate.sample)
        } else {
            sample
                .clip_rounded(side * 0.25)
                .fill(Color::WHITE)
                .child(
                    el().absolute(0., 0.)
                        .size(side * 0.5, side)
                        .fill(Color::BLACK),
                )
                .child(
                    el().absolute(0., 0.)
                        .size(side, side)
                        .fill(selected.to_color().alpha(d.alpha)),
                )
        };
        let mut colors = col().key("favorite-colors");
        for i in 0..rows {
            let mut line = row().center_y();
            for j in 0..columns {
                let index = i * columns + j;
                let cell = el()
                    .key(format!("favorite-{index}"))
                    .size(cell_w, 40.)
                    .center()
                    .radius(18.)
                    .role("button");
                let button = if index + 1 == count {
                    g.pressable(cell)
                        .label("Save current color")
                        .on_press(|s: &mut Studio, tx: &mut Tx| {
                            let d = &mut s.demo;
                            let rgb = rgb_bits(d.color);
                            d.saved_colors.retain(|(c, a)| {
                                rgb_bits(*c) != rgb || (*a - d.alpha).abs() > 0.002
                            });
                            d.saved_colors.insert(0, (d.color, d.alpha));
                            d.saved_colors.truncate(9);
                            tx.haptic(rune::Haptic::Selection);
                        })
                        .child(
                            el().size(27., 27.)
                                .center()
                                .radius(13.5)
                                .fill(g.ink().alpha(0.08))
                                .child(label("+", 22., 440., g.ink()).a11y_hidden()),
                        )
                } else {
                    // Keep the default targets still when a user saves a color.
                    // Most recent always sits next to +, even in a single row.
                    let saved = d.saved_colors.get(count - 2 - index).copied();
                    let (color, alpha) = saved.unwrap_or_else(|| {
                        let [_, r, g, b] = DEFAULTS[index].to_be_bytes();
                        (Hsv::from_srgb8([r, g, b]), d.alpha)
                    });
                    let rgb = rgb_bits(color);
                    let selected = rgb_bits(selected) == rgb && (d.alpha - alpha).abs() < 0.002;
                    let mut rim = el().size(34., 34.).radius(17.).center();
                    if selected {
                        rim = rim.border(2., g.ink())
                    }
                    let dot = el()
                        .size(26., 26.)
                        .radius(13.)
                        .fill(
                            color
                                .to_color()
                                .alpha(if saved.is_some() { alpha } else { 1. }),
                        )
                        .border(0.7, g.ink().alpha(0.22))
                        .a11y_hidden();
                    let name = if saved.is_some() {
                        format!("Saved #{rgb:06X}, {:.0}% opacity", alpha * 100.)
                    } else {
                        format!("Preset #{rgb:06X}")
                    };
                    g.pressable(cell)
                        .label(name)
                        .child(rim.child(dot))
                        .on_press(move |s: &mut Studio, tx: &mut Tx| {
                            s.demo.color = color;
                            if saved.is_some() {
                                s.demo.alpha = alpha;
                            }
                            tx.haptic(rune::Haptic::Selection);
                        })
                };
                line = line.child(button);
            }
            colors = colors.child(line);
        }
        row().w(w).gap(8.).center_y().child(sample).child(colors)
    }
    fn palette(&self, g: Glass, w: f32, height: f32) -> El {
        let d = &self.demo;
        if !d.on {
            return self.palette_contents(g, w, height, false);
        }
        // The panel keeps its dimensions during the presentation spring. A
        // closed sheet keeps its palette, active tab, opacity and favorites.
        let t = d.modal.progress();
        let mut view = el().size(w, height).center();
        if !d.modal.is_visible() {
            let open = g
                .button(
                    "open-palette",
                    "Show colors",
                    w.min(210.),
                    Emphasis::Regular,
                    |s: &mut Studio| s.demo.modal.set(true),
                )
                .opacity((1. - t * 2.).max(0.));
            view = view.child(open);
        }
        if !d.modal.mounted() {
            return view;
        }
        let pane =
            self.palette_contents(g, w, height - 36., true)
                .on_key(|s: &mut Studio, event, tx| {
                    if event.key != rune::Key::Escape {
                        return false;
                    }
                    s.demo.modal.set(false);
                    tx.focus("open-palette", true);
                    true
                });
        let y = (1. - t) * (height.min(664.) + 16.);
        view.child(
            col()
                .absolute(0., y)
                .size(w, height)
                .justify_end()
                .items_center()
                .pb(12.)
                .child(pane),
        )
    }

    fn palette_contents(&self, g: Glass, w: f32, height: f32, sheet: bool) -> El {
        let d = &self.demo;
        let active = d.preview_color.unwrap_or(d.color);
        let rgb = rgb_bits(active);
        let inner = w - 28.;
        let controls = self.controls(g);
        let rows = if height >= 478. {
            2
        } else if height >= 354. {
            1
        } else {
            0
        };
        let tray = if rows == 0 {
            0.
        } else {
            9. + rows as f32 * 40.
        };
        // The spectrum approaches a square on a tall sheet. Preserve the
        // full opacity and saved-color rows at compact heights.
        let body_h = (height - 204. - tray).clamp(110., (inner * 0.9 + 34.).clamp(260., 350.));
        let segments = controls.glass_segments(
            "palette-mode",
            &["Grid", "Spectrum", "Sliders"],
            inner,
            d.selected,
            |s: &mut Studio, i| s.demo.selected = i,
        );
        let mut layer = g
            .web
            .filter(|optics| {
                !g.reduced_transparency
                    && optics.software
                    && optics.composite_panels
                    && optics.depth.is_none()
            })
            .map(|_| panes::Palette {
                field: rune::Live::new([0.; 4]),
                opacity: rune::Live::new([0.; 4]),
                thumb: rune::Live::new([0.; 4]),
                sample: rune::Live::new([0.; 4]),
                alpha: d.alpha,
                rgb,
                spectrum: None,
            });
        let body = match d.selected {
            0 => {
                let mut grid = col().size(inner, body_h).clip_rounded(12.);
                // Keep every Android swatch reachable after resizing. The
                // selected RGB value must not disappear at a breakpoint.
                for (y, swatches) in palette::GRID.iter().enumerate() {
                    let mut line = row().w(inner);
                    for (x, &swatch) in swatches.iter().enumerate() {
                        let [_, a, b, c] = swatch.to_be_bytes();
                        let value = Hsv::from_srgb8([a, b, c]);
                        let mut tile = el()
                            .key(format!("swatch-{x}-{y}"))
                            .size(
                                inner / swatches.len() as f32,
                                body_h / palette::GRID.len() as f32,
                            )
                            .role("button")
                            .label(format!("#{swatch:06X}"))
                            .fill(Color::srgb(swatch));
                        if swatch == rgb {
                            tile = tile.radius(5.).border(
                                2.,
                                if value.v > 0.75 && value.s < 0.5 {
                                    Color::BLACK
                                } else {
                                    Color::WHITE
                                },
                            );
                        }
                        line = line.child(
                            g.pressable(tile)
                                .on_press(move |s: &mut Studio, _: &mut Tx| s.demo.color = value),
                        );
                    }
                    grid = grid.child(line);
                }
                grid
            }
            2 => {
                let mut sliders = col().size(inner, body_h).center();
                for (i, name) in ["Red", "Green", "Blue"].into_iter().enumerate() {
                    let n = active.to_srgb8()[i];
                    let mask = 255 << (16 - 8 * i);
                    let control = controls.color_channel(
                        name,
                        name,
                        (inner - 99.).max(48.),
                        n as f32 / 255.,
                        [Color::srgb(rgb & !mask), Color::srgb(rgb | mask)],
                        false,
                        move |s: &mut Studio, level, _| {
                            let mut channels = s.demo.color.to_srgb8();
                            channels[i] = (level * 255.).round() as u8;
                            s.demo.color = Hsv::from_srgb8(channels);
                        },
                    );
                    sliders = sliders.child(
                        row()
                            .center_y()
                            .w(inner)
                            .child(label(name, 13., 530., g.ink()).w(48.))
                            .child(control)
                            .child(el().w(11.))
                            .child(
                                label(n.to_string(), 14., 530., g.ink())
                                    .w(40.)
                                    .a11y_hidden(),
                            ),
                    );
                }
                sliders
            }
            _ => Spectrum::from_color(active).plane(
                g,
                inner,
                body_h,
                d.picking.is_some(),
                layer.as_mut(),
            ),
        };
        // Tab selection moves the liquid thumb. On the CPU path, replace the
        // palette as one unit instead of fading 120 independent swatches
        // across an outgoing full-resolution spectrum.
        let body = if self.stats.fallback.get() {
            el().key("palette-body")
                .size(inner, body_h)
                .instant_changes()
                .child(body)
        } else {
            body
        };
        let width = (inner - 70.).max(48.);
        let ends = [Color::srgb(rgb).alpha(0.), Color::srgb(rgb)];
        let change = |s: &mut Studio, level, _| s.demo.alpha = level;
        let opacity = if let Some(plate) = layer {
            let track = el()
                .absolute(0., 12.)
                .size(width, 24.)
                .drawn_rect_into(&plate.opacity)
                .a11y_hidden();
            let opacity = controls.color_channel_with_track(
                "alpha",
                "Opacity",
                width,
                d.alpha,
                ends,
                true,
                track,
                Some(&plate.thumb),
                change,
            );
            self.stats.panes.palette.replace(Some(plate));
            opacity
        } else {
            controls.color_channel("alpha", "Opacity", width, d.alpha, ends, true, change)
        };
        let sample = if sheet {
            let fill = if g.dark {
                Color::BLACK.alpha(0.26)
            } else {
                Color::WHITE.alpha(0.64)
            };
            g.pressable(
                el().key("close-palette")
                    .size(44., 44.)
                    .center()
                    .role("button")
                    .label("Close color picker"),
            )
            .on_press(|s: &mut Studio, tx: &mut Tx| {
                s.demo.modal.set(false);
                tx.focus("open-palette", true);
            })
            .child(
                el().size(36., 36.)
                    .radius(18.)
                    .fill(fill)
                    .center()
                    .child(icon(&ic::CLOSE, 17.).color(g.ink()).a11y_hidden()),
            )
        } else {
            el().size(24., 24.)
                .radius(12.)
                .fill(Color::srgb(rgb).alpha(d.alpha))
                .border(1., g.ink().alpha(0.28))
                .a11y_hidden()
        };
        let edge = (inner * 0.29).min(76.);
        let title = row()
            .w(inner)
            .center_y()
            .child(el().w(edge).center_y().child(sample))
            .child(caption(g, "Colors").grow(1.).align(rune::Align::Center))
            .child(
                label(
                    format!("#{rgb:06X}"),
                    (edge * 0.213).min(14.),
                    520.,
                    g.ink(),
                )
                .w(edge)
                .align(rune::Align::End),
            );
        let percent = el()
            .size(58., 30.)
            .radius(15.)
            .center()
            .fill(if g.dark {
                Color::WHITE.alpha(0.14)
            } else {
                Color::WHITE.alpha(0.82)
            })
            .child(label(format!("{:.0}%", d.alpha * 100.), 14., 520., g.ink()).a11y_hidden());
        let footer = col()
            .w(inner)
            .child(label("OPACITY", 11., 560., g.muted()).a11y_hidden())
            .child(
                row()
                    .w(inner)
                    .center_y()
                    .gap(12.)
                    .child(opacity)
                    .child(percent),
            );
        let panel = g
            .material(
                col().w(w).py(12.).gap(8.).items_center(),
                28.,
                Material::RegularLarge,
            )
            .child(title)
            .child(segments)
            .child(body)
            .child(footer);
        if rows == 0 {
            return panel;
        }
        panel.child(self.swatches(g, inner, rows, active))
    }

    fn accent_color(&self, g: Glass, w: f32, height: f32) -> El {
        let d = &self.demo;
        let w = if d.mobile { w.min(288.) } else { w };
        let inner = w - 28.;
        let well = g
            .color_well(
                "sample",
                "Change accent color",
                d.color,
                |s: &mut Studio| {
                    let modal = &mut s.demo.modal;
                    modal.set(!modal.is_visible());
                },
            )
            .role("button");
        let mut header = row()
            .w(inner)
            .center_y()
            .gap(8.)
            .child(caption(g, "Accent color").grow(1.));
        if inner >= 250. && !d.mobile {
            header = header.child(
                label(format!("#{:06X}", rgb_bits(d.color)), 14., 510., g.muted()).a11y_hidden(),
            );
        }
        let mut body = col().w(inner).child(header.child(well));
        if d.modal.mounted() {
            let tray = height >= 310.;
            let footer = if tray { 48. } else { 0. };
            let h = (height - 124. - footer).clamp(100., 240.);
            let mut controls =
                col().absolute(0., 12.).w(inner).gap(8.).child(
                    Spectrum::from_color(d.color).plane(g, inner, h, d.picking.is_some(), None),
                );
            if tray {
                controls = controls.child(self.swatches(g, inner, 1, d.color));
            }
            // The plane keeps its full drawing and hit-test coordinates
            // throughout a reversible reveal. Only the viewport changes.
            body = body.child(
                el().size(inner, (12. + h + footer) * d.modal.progress())
                    .clip_rounded(0.)
                    .child(controls),
            );
        }
        card(g, w, body).on_key(|s: &mut Studio, event, tx| {
            if event.key != rune::Key::Escape || !s.demo.modal.is_visible() {
                return false;
            }
            s.demo.modal.set(false);
            tx.focus("sample", true);
            true
        })
    }

    pub(super) fn pickers(&self, g: Glass, w: f32, height: f32) -> El {
        let d = &self.demo;
        let inner = w - 28.;
        let inline = d.id == "date-time" && d.selected == 2;
        let available = match d.id.as_str() {
            "date-time" if inline => height - 266.,
            "countdown" if d.duration.is_none() => height - 224.,
            _ => height - 24.,
        };
        let mut wheel = WheelStyle::new(g, inner, available);
        let day = (inner * 0.45).min(164.);
        if d.id == "date-time" && !inline {
            wheel.fit_appointment(day);
        }
        let calendar = |name: &str, available: f32| self.calendar(g, w, available, name);
        let date = || {
            let columns = ld::rune_kit::DateWheel::new(&d.wheel_date)
                .key("date")
                .label("Date")
                .order(ld::rune_kit::DateOrder::Mdy)
                .short_months(true)
                .item_height(wheel.pitch)
                .visible_count(wheel.rows)
                .indicator(wheel.clear_band())
                .tilt(true)
                .reduced_motion(g.reduced_motion)
                .haptics(true)
                .on_edit(|s: &mut Studio| &mut s.demo.wheel_date)
                .build(&wheel.kit)
                .w(inner.min(300.));
            wheel.band(columns)
        };
        let time = |width: f32| {
            if d.mobile {
                return wheel.clock(d, width);
            }
            ld::rune_kit::TimeWheel::new(&d.time)
                .key("time")
                .label("Time")
                .hour_12(true)
                .show_separator(false)
                .minute_step(1)
                .item_height(wheel.pitch)
                .visible_count(wheel.rows)
                .indicator(wheel.clear_band())
                .tilt(true)
                .minute_rollover(true)
                .reduced_motion(g.reduced_motion)
                .haptics(true)
                .on_edit(|s: &mut Studio| &mut s.demo.time)
                .build(&wheel.kit)
                .w(width)
        };
        let clock = || wheel.band(time(inner.min(if d.mobile { 206. } else { 236. })));
        let wheel_panel = |body: El| g.panel(col().w(w).py(12.).items_center(), 28.).child(body);
        match d.id.as_str() {
            "calendar" => calendar("Visit date", height - 12.),
            "date" => wheel_panel(date()),
            "time" => wheel_panel(clock()),
            "date-time" if inline => {
                calendar("Date", height - wheel.pitch * wheel.rows as f32 - 6.)
                    .child(el().h(6.))
                    .child(clock())
            }
            "date-time" => wheel_panel(wheel.appointment(d, time(inner - day), day)),
            "timer" | "countdown" => {
                if let Some(duration) = &d.duration {
                    return card(g, w, duration.view(g, inner, &wheel));
                }
                let reverse = d.id == "countdown";
                let elapsed = d.seconds.floor() as u32;
                let remaining = if reverse {
                    d.countdown_length().saturating_sub(elapsed)
                } else {
                    elapsed
                };
                let run = if d.active {
                    "Pause"
                } else if reverse && remaining == 0 {
                    "Again"
                } else if d.seconds > 0. {
                    "Resume"
                } else {
                    "Start"
                };
                let hours = reverse && d.countdown_length() >= 3600;
                let face = label(
                    if hours {
                        format!(
                            "{:02}:{:02}:{:02}",
                            remaining / 3600,
                            remaining / 60 % 60,
                            remaining % 60
                        )
                    } else {
                        format!("{:02}:{:02}", remaining / 60, remaining % 60)
                    },
                    if hours { (inner / 5.).min(46.) } else { 48. },
                    520.,
                    g.ink(),
                );
                let buttons = row()
                    .center_y()
                    .gap(8.)
                    .child(g.button(
                        "reset",
                        "Reset",
                        (inner - 8.) / 2.,
                        Emphasis::Regular,
                        |s: &mut Studio| {
                            s.demo.active = false;
                            s.demo.started = None;
                            s.demo.seconds = 0.;
                        },
                    ))
                    .child(g.button(
                        "play",
                        run,
                        (inner - 8.) / 2.,
                        Emphasis::Prominent,
                        |s: &mut Studio| {
                            let d = &mut s.demo;
                            if d.id == "countdown" && d.seconds >= f64::from(d.countdown_length()) {
                                d.seconds = 0.;
                            }
                            d.started = None;
                            d.active = !d.active;
                        },
                    ));
                let mut content = stack(inner);
                if reverse && height >= 425. {
                    let columns = ld::rune_kit::TimeWheel::new(&d.time)
                        .key("duration")
                        .label("Duration in hours and minutes")
                        .hour_12(false)
                        .min(TimeValue::hm(0, 1).unwrap())
                        .item_height(wheel.pitch)
                        .visible_count(wheel.rows)
                        .tilt(true)
                        .indicator(wheel.clear_band())
                        .minute_rollover(true)
                        .reduced_motion(g.reduced_motion)
                        .haptics(true)
                        .on_edit(|s: &mut Studio| &mut s.demo.time)
                        .on_change(|s: &mut Studio, _| {
                            s.demo.active = false;
                            s.demo.started = None;
                            s.demo.seconds = 0.;
                        })
                        .build(&wheel.kit);
                    content = content
                        .child(
                            row()
                                .gap(16.)
                                .items_center()
                                .child(
                                    label("Hours", 13., 520., g.muted())
                                        .w(64.)
                                        .align(rune::Align::Center),
                                )
                                .child(
                                    label("Minutes", 13., 520., g.muted())
                                        .w(64.)
                                        .align(rune::Align::Center),
                                ),
                        )
                        .child(wheel.band(columns));
                }
                card(g, w, content.child(face).child(buttons))
            }
            "month-year" => {
                let months: Vec<_> = MONTHS
                    .iter()
                    .enumerate()
                    .map(|(i, v)| WheelOption::new(i, *v))
                    .collect();
                let years: Vec<_> = (2000usize..=2100)
                    .map(|y| WheelOption::new(y, y.to_string()))
                    .collect();
                let month = wheel.column(
                    "month",
                    "Month",
                    inner * 0.6,
                    &months,
                    d.selected,
                    &d.wheel,
                    |s: &mut Studio| &mut s.demo.wheel,
                    |s: &mut Studio, i| s.demo.selected = i,
                );
                let year = wheel.column(
                    "year",
                    "Year",
                    inner * 0.4,
                    &years,
                    d.year_value,
                    &d.year,
                    |s: &mut Studio| &mut s.demo.year,
                    |s: &mut Studio, i| s.demo.year_value = i,
                );
                wheel_panel(wheel.band(row().w(inner).center().child(month).child(year)))
            }
            "wheel" => {
                let options: Vec<_> = CITIES
                    .iter()
                    .enumerate()
                    .map(|(i, v)| WheelOption::new(i, *v))
                    .collect();
                wheel_panel(wheel.band(wheel.column(
                    "city",
                    "City",
                    inner,
                    &options,
                    d.selected,
                    &d.wheel,
                    |s: &mut Studio| &mut s.demo.wheel,
                    |s: &mut Studio, i| s.demo.selected = i,
                )))
            }
            "color-well" => self.accent_color(g, w, height),
            "color" => self.palette(g, w, height),
            _ => unreachable!("picker route"),
        }
    }
}
