//! Touch navigation and scroll-driven page chrome.
mod accessory;
use crate::{
    Glass, Material,
    dynamics::{Lens, LensProfile, Spring},
    label,
};
pub use accessory::TabAccessory;
use rune::{
    Color, El, Haptic, Icon, Phase, ScrollSource, ScrollSpec, SwipeEdge, Tx, col, el, icon, row,
};
use std::rc::Rc;

#[derive(Clone, Copy)]
pub struct Tab<'a> {
    pub label: &'a str,
    pub icon: &'static Icon,
}

#[derive(Clone, Copy, Debug)]
pub struct TabState {
    selected: usize,
    preview: usize,
    lens: Lens,
    dragging: bool,
}
const CELL: f32 = 88.;
impl Default for TabState {
    fn default() -> Self {
        Self::new(0)
    }
}
impl TabState {
    pub fn new(selected: usize) -> Self {
        Self {
            selected,
            preview: selected,
            lens: Lens::for_control(selected as f32 * CELL, LensProfile::Tab),
            dragging: false,
        }
    }
    pub fn selected(self) -> usize {
        self.selected
    }
    pub fn select(&mut self, index: usize) {
        // Keyboard activation and controlled updates can arrive without a
        // pointer-down frame. Give those changes the same minimum lift, but
        // leave a returning or captured lens on its existing trajectory.
        #[cfg(target_arch = "wasm32")]
        if index != self.selected && !self.dragging && !self.lens.active() {
            self.lens.target(index as f32 * CELL, true);
        }
        self.selected = index;
        self.preview = index;
        self.dragging = false;
        self.lens.target(index as f32 * CELL, false);
    }
    fn pressing(&mut self, index: usize, held: bool) {
        if self.dragging {
            return;
        }
        self.preview = if held { index } else { self.selected };
        self.lens.target(self.preview as f32 * CELL, held);
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        let changed = self.lens.active();
        if changed {
            self.lens.advance(dt, reduced);
        }
        changed
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct PageState {
    /// Embedded Web handsets may have a larger status inset than the browser.
    #[cfg(target_arch = "wasm32")]
    pub top_inset: f32,
    pub collapse: f32,
    pub pull: f32,
    armed: bool,
    accessory: Option<accessory::Minimization>,
}
impl PageState {
    pub(crate) fn reset_refresh(&mut self) {
        self.pull = 0.;
        self.armed = false;
    }
}

/// Stack transition with an interruptible left-edge gesture. The host keeps both
/// pages alive until the outgoing page is offscreen.
#[derive(Clone, Copy, Debug, Default)]
pub struct Navigation {
    progress: Spring,
    open: bool,
    dragging: bool,
}
impl Navigation {
    pub fn push(&mut self) {
        self.open = true;
        self.dragging = false;
        self.progress.retarget(1.);
    }
    pub fn pop(&mut self) {
        self.open = false;
        self.dragging = false;
        self.progress.retarget(0.);
    }
    pub fn mounted(self) -> bool {
        self.open || self.progress.active() || self.dragging
    }
    pub fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        if self.dragging || !self.progress.active() {
            return false;
        }
        if reduced {
            self.progress.finish();
        } else {
            self.progress.step(dt, 0.38);
        }
        true
    }
}

impl Glass {
    pub fn tab_bar<S: 'static>(
        self,
        key: &str,
        w: f32,
        items: &[Tab<'_>],
        state: &TabState,
        access: impl Fn(&mut S) -> &mut TabState + Copy + 'static,
        change: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        self.tab_bar_badged(key, w, items, &[], state, access, change)
    }

    /// Badge strings follow the logical tab order. An empty value omits the badge.
    pub fn tab_bar_badged<S: 'static>(
        self,
        key: &str,
        w: f32,
        items: &[Tab<'_>],
        badges: &[&str],
        state: &TabState,
        access: impl Fn(&mut S) -> &mut TabState + Copy + 'static,
        change: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let n = items.len();
        if n == 0 {
            return el();
        }
        let change = Rc::new(change);
        #[cfg(target_arch = "wasm32")]
        let web = self.web.is_some();
        #[cfg(not(target_arch = "wasm32"))]
        let web = false;
        let cell = (w - 12.).max(1.) / n as f32;
        let rtl = self.rtl;
        let pose = state.lens.pose(self.reduced_motion);
        #[cfg(target_arch = "wasm32")]
        let pose = if let Some(web) = self.web {
            let mut p = pose;
            p.scale_x = 1. + (p.scale_x - 1.) * web.elasticity;
            p.scale_y = 1. + (p.scale_y - 1.) * web.elasticity;
            p
        } else {
            pose
        };
        // Track the faster sample while a finger is down. Preserve the
        // position spring and its velocity on release and immediate re-grab.
        let lead = if web { 0.55 } else { 0.1 };
        let logical = (pose.center + lead * (pose.sample - pose.center)) / CELL;
        #[cfg(target_arch = "wasm32")]
        let (elasticity, project_labels) = self.web.map_or((0., false), |m| {
            let moving = !self.reduced_motion && !self.reduced_transparency;
            (
                if moving { m.elasticity.min(1.35) } else { 0. },
                moving
                    && m.depth.is_none()
                    && !m.software
                    && self.quality != crate::Quality::Frosted
                    && pose.lift > 0.01,
            )
        });
        #[cfg(not(target_arch = "wasm32"))]
        let (elasticity, project_labels) = (0_f32, false);
        let coordinate = if rtl {
            n as f32 - 1. - logical
        } else {
            logical
        };
        let reach = if web {
            (10. / cell).min(0.13) * elasticity
        } else {
            0.08
        };
        let left = 6. + cell * coordinate.clamp(-reach, (n - 1) as f32 + reach);
        let (width, height) = LensProfile::Tab.extent(cell, 50., pose.lift);
        // A scale transform isolates a moving WebGPU effect on a transient
        // transparent texture. Fit the actual ellipse to the spring instead.
        let (width, height) = if web {
            let pressure = pose.lift.clamp(0., 1.) * elasticity;
            (
                cell * (1. + pressure * 0.25) * pose.scale_x.min(1.17),
                (50. + 19. * pressure) * pose.scale_y,
            )
        } else {
            (width, height)
        };
        let face = el()
            .absolute(left + (cell - width) * 0.5, (58. - height) * 0.5)
            .size(width, height)
            .radius(height * 0.5);
        let face = if web {
            face
        } else {
            face.scale_xy(pose.scale_x, pose.scale_y)
        };
        let face = if pose.lift > 0.01 {
            // Keep the moving rail out of its own source capture.
            self.moving_lens(face, height * 0.5, LensProfile::Tab, pose.lift, self.body())
        } else if web {
            if self.reduced_transparency {
                face.fill(Color::srgb(if self.dark { 0x09254c } else { 0xffffff }))
            } else {
                let tone = if self.dark { 0x050823 } else { 0x592e12 };
                let tint = Color::srgb(tone);
                let amount = if self.dark { 0.32 } else { 0.14 };
                face.linear_gradient(
                    std::f32::consts::PI,
                    [
                        (0., tint.alpha(amount * 0.78)),
                        (0.55, tint.alpha(amount)),
                        (1., tint.alpha(amount * 0.94)),
                    ],
                )
            }
        } else {
            face.fill(self.ink().alpha(if self.dark { 0.15 } else { 0.10 }))
        };
        // The rail is a sibling, so a raised lens can protrude. On WebGPU
        // draw it last to sample the actual glyphs. On CPU the plate is on
        // its own layer and the foreground projection uses the same pose.
        let bar = el().key(key).size(w, 58.);
        let bar = if web {
            bar.child(self.material(
                el().absolute(0., 0.).size(w, 58.).a11y_hidden(),
                29.,
                Material::RegularSmall,
            ))
        } else {
            self.material(bar, 29., Material::RegularSmall)
        };
        let mut bar = bar.role("tablist");
        let mut foreground = None;
        if project_labels {
            foreground = Some(face.a11y_hidden());
        } else {
            bar = bar.child(face);
        }
        for (i, item) in items.iter().enumerate() {
            let selected = i == state.selected;
            let coverage = if web && !self.reduced_motion {
                let t = (1. - (logical - i as f32).abs()).clamp(0., 1.);
                t * t * (3. - 2. * t)
            } else {
                f32::from(i == state.preview)
            };
            let magnification = 1. + 0.035 * pose.lift.clamp(0., 1.) * coverage;
            let c = if web {
                self.ink().mix(
                    Color::srgb(if self.dark { 0x46d4ff } else { 0x004ba6 }),
                    coverage,
                )
            } else if i == state.preview {
                self.accent()
            } else {
                self.ink()
            };
            let x = 6. + cell * (if rtl { n - 1 - i } else { i }) as f32;
            let cb = change.clone();
            let badge = badges.get(i).filter(|s| !s.trim().is_empty());
            let mut tab = col()
                .key(format!("{key}-{i}"))
                .absolute(x, 3.)
                .size(cell, 52.)
                .center()
                .gap(1.)
                .role("tab")
                .a11y_selected(selected)
                // The web mirror reads the focus flag. Native uses the proxy above.
                .focus_selected(cfg!(target_arch = "wasm32") && selected)
                .focusable(true)
                .on_pressing_change(move |s: &mut S, held, tx: &mut Tx| {
                    access(s).pressing(i, held);
                    tx.wake_after(std::time::Duration::ZERO);
                })
                .on_press(move |s: &mut S, tx: &mut Tx| {
                    if access(s).selected != i {
                        tx.haptic(Haptic::Selection);
                    }
                    access(s).select(i);
                    cb(s, i);
                })
                .child(
                    icon(item.icon, if web { 25. * magnification } else { 23. })
                        .color(c)
                        .a11y_hidden(),
                )
                .child(
                    self.chrome_label(
                        item.label,
                        if web && cell >= 64. {
                            12. * magnification
                        } else if cell < 74. {
                            10.
                        } else {
                            11.
                        },
                        if web { 550. } else { 500. },
                        c,
                    )
                    .max_w((cell - 3.).max(1.))
                    .truncate()
                    .a11y_hidden(),
                );
            tab = if let Some(value) = badge {
                let width = (11. + value.chars().count() as f32 * 6.).clamp(18., 34.);
                let bx = if rtl {
                    cell * 0.5 - 5. - width
                } else {
                    cell * 0.5 + 5.
                };
                tab.label(format!("{}, {value}", item.label)).child(
                    el().absolute(bx.clamp(0., (cell - width).max(0.)), 1.)
                        .size(width, 18.)
                        .radius(9.)
                        .center()
                        .fill(Color::srgb(0xe43238))
                        .a11y_hidden()
                        .child(
                            label(*value, 11., 640., Color::WHITE)
                                .max_w(width - 4.)
                                .truncate()
                                .a11y_hidden(),
                        ),
                )
            } else {
                tab.label(item.label)
            };
            bar = bar.child(tab);
        }
        if let Some(projection) = foreground {
            bar = bar.child(projection);
        }
        #[cfg(target_arch = "wasm32")]
        if web {
            // Keep the focus proxy on the selected tab across redraws. Let
            // the host handle modifier chords and unrelated navigation.
            let key = key.to_owned();
            let activate = change.clone();
            bar = bar.on_key(move |s: &mut S, event, tx| {
                if event.mods != rune::Mods::NONE {
                    return false;
                }
                let tab = access(s);
                let index = match event.key {
                    rune::Key::Home => 0,
                    rune::Key::End => n - 1,
                    rune::Key::Left | rune::Key::Right => {
                        let forward = (event.key == rune::Key::Right) != rtl;
                        (tab.selected + if forward { 1 } else { n - 1 }) % n
                    }
                    _ => return false,
                };
                if tab.selected != index {
                    tab.select(index);
                    activate(s, index);
                }
                tx.focus(format!("{key}-{index}"), true);
                true
            });
        }
        bar.touch_drag_axis(true)
            .claims_drag_axis(true)
            .drag_threshold(3.)
            .on_drag(move |s: &mut S, d, tx| {
                let end = (n - 1) as f32;
                let position = (d.x - 6.) / cell - 0.5;
                let local = position.clamp(0., end);
                let cursor = if rtl { end - local } else { local };
                let tab = access(s);
                let index = cursor.round() as usize;
                if d.phase == Phase::Up {
                    let index = if d.cancelled() { tab.selected } else { index };
                    if !d.cancelled() && index != tab.preview {
                        tx.haptic(Haptic::Selection);
                    }
                    tab.select(index);
                    if !d.cancelled() {
                        change(s, index);
                    }
                } else {
                    tab.dragging = true;
                    if index != tab.preview {
                        tx.haptic(Haptic::Selection);
                    }
                    tab.preview = index;
                    // Commit the clamped tab, while the optical center can
                    // stretch a few points past the end and spring back.
                    let pull = if web {
                        reach * ((position - local) / 0.58).tanh()
                    } else {
                        0.
                    };
                    tab.lens
                        .target((cursor + if rtl { -pull } else { pull }) * CELL, true);
                }
            })
    }

    pub fn toolbar(self, w: f32, actions: impl IntoIterator<Item = El>) -> El {
        let mut group = self.surface(row().size(w, 56.).center().gap(4.), 28.);
        for a in actions {
            group = group.child(a);
        }
        group
    }

    pub fn scrollable_tabs<S: 'static>(
        self,
        w: f32,
        options: &[impl AsRef<str>],
        selected: usize,
        select: impl Fn(&mut S, usize) + 'static,
    ) -> El {
        let select = Rc::new(select);
        let mut tabs = row().w(w).h(52.).gap(6.).role("tablist").scroll_x();
        for (i, v) in options.iter().enumerate() {
            let go = select.clone();
            let c = if selected == i {
                self.accent()
            } else {
                self.ink()
            };
            tabs = tabs.child(
                el().key(format!("choice-{i}"))
                    .h(48.)
                    .px(17.)
                    .center()
                    .focusable(true)
                    .role("tab")
                    .a11y_selected(selected == i)
                    // The web mirror reads the focus flag. Native uses the proxy above.
                    .focus_selected(cfg!(target_arch = "wasm32") && selected == i)
                    .on_press(move |s: &mut S, tx: &mut Tx| {
                        if i != selected {
                            tx.haptic(Haptic::Selection);
                        }
                        go(s, i);
                    })
                    .radius(24.)
                    .fill(c.alpha(if selected == i { 0.15 } else { 0.055 }))
                    .child(label(v.as_ref(), 15., 560., c)),
            );
        }
        tabs
    }

    /// Adaptive edge dissolution. The first and last rows stay visible at rest.
    /// Only the full tier allocates a separate progressive blur strip.
    pub fn scroll_edges(self, viewport: El, top: f32, bottom: f32) -> El {
        use rune::ScrollFade;
        let edge = |length: f32| {
            let fade = ScrollFade::strength(length).full_at(28.).stops(&[
                (0.28, 0.025),
                (0.57, 0.21),
                (0.89, 0.91),
            ]);
            if self.quality == crate::Quality::Full && !self.reduced_transparency {
                fade.blur(6.)
            } else {
                fade
            }
        };
        viewport.scroll_fade(edge(top).with_end(edge(bottom)))
    }

    /// Keep `content` unpadded at the top. Supplying `footer` pins it above the
    /// keyboard or navigation inset. Pull-to-refresh fires once on finger release.
    pub fn scaffold<S: 'static>(
        self,
        cx: &rune::Cx<S>,
        key: &str,
        title: &str,
        state: &PageState,
        access: impl Fn(&mut S) -> &mut PageState + 'static,
        refresh: impl Fn(&mut S) + 'static,
        content: El,
        footer: Option<El>,
    ) -> El {
        self.scaffold_with_refresh(
            cx,
            key,
            title,
            state,
            access,
            Some(("Pull to refresh", false)),
            refresh,
            content,
            footer,
        )
    }

    /// Pass None for an ordinary scrolling page, or a localized accessible
    /// label and current busy state. A busy host cannot trigger a second pull.
    pub fn scaffold_with_refresh<S: 'static>(
        self,
        cx: &rune::Cx<S>,
        key: &str,
        title: &str,
        state: &PageState,
        access: impl Fn(&mut S) -> &mut PageState + 'static,
        action: Option<(&str, bool)>,
        refresh: impl Fn(&mut S) + 'static,
        content: El,
        footer: Option<El>,
    ) -> El {
        let enabled = matches!(action, Some((_, false)));
        let (w, h) = cx.window_size();
        let [top, right, bottom, left] = cx.safe_area();
        #[cfg(target_arch = "wasm32")]
        let top = top.max(state.top_inset);
        let usable = (w - left - right - 36.).clamp(1., 550.);
        let x = left + (w - left - right - usable) * 0.5;
        let bottom = bottom.max(cx.keyboard_inset());
        let mut page = el().size(w, h);
        let body = col()
            .w(usable)
            .gap(16.)
            .pt(top + 67.)
            .pb(bottom + if footer.is_some() { 100. } else { 20. })
            .child(
                self.text(title, crate::TextRole::LargeTitle)
                    .max_w(usable)
                    .wrap(),
            )
            .child(content);
        let scroll = col()
            .key(key)
            .size(w, h)
            .pl(x)
            .scroll(ScrollSpec::default())
            .always_bounce_y(true)
            .on_scroll_offset_state(move |s: &mut S, pos, tx| {
                let p = access(s);
                let y = pos.offset[1];
                let changed = p
                    .accessory
                    .as_mut()
                    .is_some_and(|bar| bar.scroll(y, pos.max[1], pos.source));
                if changed {
                    tx.wake_after(std::time::Duration::ZERO);
                }
                let before = (p.pull, p.collapse);
                p.pull = (-y / 64.).clamp(0., 1.);
                p.collapse = ((y - 51.) / 44.).clamp(0., 1.);
                if !enabled {
                    p.reset_refresh();
                } else if pos.source == ScrollSource::Direct {
                    if !p.armed && p.pull >= 1. {
                        tx.haptic(Haptic::Selection);
                    }
                    p.armed = p.pull >= 1.;
                } else if p.armed && (pos.source == ScrollSource::EdgeReturn || p.pull == 0.) {
                    p.armed = false;
                    refresh(s);
                    return;
                }
                if !changed && before == (p.pull, p.collapse) {
                    tx.live_only();
                }
            })
            .child(body);
        page = page.child(self.scroll_edges(
            scroll,
            top + 65.,
            if footer.is_some() {
                bottom + 106.
            } else {
                bottom + 18.
            },
        ));
        if let Some((name, busy)) = action
            && (busy || state.pull > 0.)
        {
            let indicator = if busy {
                self.activity().role("progressbar").label(name)
            } else {
                self.progress(name, state.pull, true)
            };
            page = page.child(
                el().key("refresh-indicator")
                    .absolute(w / 2. - 17., top + 8.)
                    .size(34., 34.)
                    .center()
                    .child(indicator),
            );
        }
        if state.collapse > 0. {
            page = page.child(
                self.panel(el().absolute(0., 0.).size(w, top + 52.), 0.)
                    .child(el().absolute(0., top).size(w, 52.).center().child(label(
                        title,
                        17.,
                        500.,
                        self.ink().alpha(state.collapse),
                    ))),
            );
        }
        if let Some(footer) = footer {
            page = page.child(
                footer
                    .absolute(x, (h - bottom - 78.).max(0.))
                    .instant_changes(),
            );
        }
        page
    }

    pub fn navigation<S: 'static>(
        self,
        size: (f32, f32),
        state: &Navigation,
        access: impl Fn(&mut S) -> &mut Navigation + Copy + 'static,
        underlay: El,
        detail: El,
    ) -> El {
        let (w, h) = size;
        if !state.mounted() {
            return underlay;
        }
        let p = state.progress.position().clamp(0., 1.);
        let sign = if self.rtl { -1. } else { 1. };
        // Bound the outgoing subtree before drawing any glass. A backdrop
        // capture outside this rectangle can retain old labels while the
        // incoming page is moving. Keep the subtree for scroll restoration.
        let left = if self.rtl { w * p } else { 0. };
        let back = el()
            .size(w, h)
            .absolute(-0.3 * w * p * sign - left, 0.)
            .child(underlay)
            .child(
                el().absolute(0., 0.)
                    .size(w, h)
                    .fill(Color::BLACK.alpha(0.10 * p)),
            )
            .a11y_hidden();
        let back = el()
            .key("navigation-underlay")
            .absolute(left, 0.)
            .size(w * (1. - p), h)
            .clip_rounded(0.)
            .a11y_hidden()
            .child(back);
        let detail = el()
            .key("navigation-detail")
            .absolute((1. - p) * w * sign, 0.)
            .size(w, h)
            .fill(self.grouped_background())
            .clip_rounded(0.)
            .modal(false, move |s: &mut S| access(s).pop())
            .on_back_gesture(move |s: &mut S, event, tx| {
                // Predictive back already supplies an eased progress value.
                tx.instant();
                use rune::BackGestureEvent::*;
                let nav = access(s);
                match event {
                    Started { .. } => nav.dragging = true,
                    Progressed { progress, .. } => {
                        if !self.reduced_motion {
                            nav.progress = Spring::at(1. - progress);
                        }
                    }
                    Cancelled => nav.push(),
                    Committed => nav.pop(),
                }
                true
            })
            .child(detail);
        el().size(w, h).child(back).child(detail).on_edge_drag(
            if self.rtl {
                SwipeEdge::Right
            } else {
                SwipeEdge::Left
            },
            26.,
            move |s: &mut S, d, _| {
                let nav = access(s);
                let width = w.max(1.);
                match d.phase {
                    Phase::Down => {
                        d.data = nav.progress.position();
                        nav.dragging = true;
                    }
                    Phase::Move => {
                        nav.progress = Spring::at((d.data - sign * d.dx / width).clamp(0., 1.))
                    }
                    Phase::Up => {
                        let speed = sign * d.velocity()[0] / width;
                        nav.dragging = false;
                        nav.open = d.cancelled() || nav.progress.position() - 0.19 * speed > 0.5;
                        nav.progress.release(
                            f32::from(nav.open),
                            if d.cancelled() {
                                0.
                            } else {
                                -speed.clamp(-4., 4.)
                            },
                        );
                    }
                }
            },
        )
    }
}
