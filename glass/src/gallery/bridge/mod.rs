//! The Android host submits a versioned, bounded scene only when its description changes.
//! Pointer, scroll, text-edit and animation state stays in Rune between callbacks.
use super::*;
use std::{cell::RefCell, collections::BTreeMap};

#[cfg(target_os = "android")]
mod jni;

thread_local! {
    // Rune's Android host and LiquidView live on the same main looper.
    static NEXT: RefCell<Option<Option<Scene>>> = const {RefCell::new(None)};
    static EVENTS: RefCell<Vec<u8>> = const {RefCell::new(Vec::new())};
}

const SYMBOLS: [&rune::Icon; 17] = [
    &ic::GLASS,
    &ic::STUDIO,
    &ic::LIST,
    &ic::PICK,
    &ic::LAYERS,
    &ic::MOON,
    &ic::SUN,
    &ic::MORE,
    &ic::HEART,
    &ic::CLOSE,
    &ic::CHECK,
    &ic::SEARCH,
    &ic::BACK,
    &ic::SHUFFLE,
    &ic::SOUND,
    &ic::GRID,
    &ic::BUBBLE,
];

fn symbol(code: &str) -> Option<&'static rune::Icon> {
    SYMBOLS.get(code.parse::<usize>().ok()?).copied()
}

#[cfg(any(test, not(target_os = "android")))]
pub(super) fn example() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/mixer.hex"
    ))
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn tuning() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/tuning.hex"
    ))
}
#[cfg(any(test, not(target_os = "android")))]
fn fixture(data: &str) -> Scene {
    let fixture = data.trim();
    let bytes = (0..fixture.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&fixture[i..i + 2], 16).unwrap())
        .collect::<Vec<_>>();
    Scene::parse(&bytes).expect("bundled Kotlin fixture")
}

struct Reader<'a>(&'a [u8]);
impl<'a> Reader<'a> {
    fn read(&mut self, n: usize) -> Option<&'a [u8]> {
        let (bytes, rest) = self.0.split_at_checked(n)?;
        self.0 = rest;
        Some(bytes)
    }
    fn byte(&mut self) -> Option<u8> {
        Some(self.read(1)?[0])
    }
    fn len(&mut self) -> Option<usize> {
        Some(u16::from_be_bytes(self.read(2)?.try_into().ok()?) as usize)
    }
    fn string(&mut self) -> Option<String> {
        let len = self.len()?;
        String::from_utf8(self.read(len)?.to_vec()).ok()
    }
}

#[derive(Debug, PartialEq, Eq, Clone)]
struct Spec {
    id: i32,
    kind: u8,
    name: String,
    initial: String,
    options: Vec<String>,
}

struct Node {
    spec: Spec,
    value: String,
    model: Model,
    date: Option<DateValue>,
    time: Option<TimeValue>,
}
enum Model {
    Plain,
    Edit(Box<TextEdit>),
    Wheel(Box<WheelPickerState>, Vec<WheelOption<usize>>),
    Date(Box<DatePickerState>),
    Time(Box<TimeWheelState>),
    Color(Hsv),
}
impl Node {
    fn new(spec: Spec) -> Option<Self> {
        let value = spec.initial.clone();
        let options = &spec.options;
        if spec.name.trim().is_empty() {
            return None;
        }
        let date = if spec.kind == 9 {
            Some(DateValue::parse(&value)?)
        } else {
            None
        };
        let time = if spec.kind == 10 {
            Some(TimeValue::parse(&value)?)
        } else {
            None
        };
        let model = match spec.kind {
            2 | 25 if !matches!(value.as_str(), "0" | "1" | "2") => return None,
            2 if !options.is_empty()
                && (options.len() != 1 || !matches!(options[0].as_str(), "0" | "1" | "2")) =>
            {
                return None;
            }
            3 | 20 if !matches!(value.as_str(), "true" | "false") => return None,
            4 | 12 | 13 if !(0.0..=1.0).contains(&value.parse::<f32>().ok()?) => return None,
            4 => {
                match options.as_slice() {
                    [] => (),
                    [style] if matches!(style.as_str(), "0" | "1" | "2") => (),
                    [style, intervals]
                        if style == "0"
                            && (1..=1000).contains(&intervals.parse::<usize>().ok()?) =>
                    {
                        ()
                    }
                    [style, intervals, a, b, c]
                        if style == "2"
                            && matches!(intervals.as_str(), "0" | "2")
                            && [a, b, c].iter().all(|label| !label.trim().is_empty()) =>
                    {
                        ()
                    }
                    _ => return None,
                }
                Model::Plain
            }
            5 | 24 if value.parse::<usize>().ok()? >= options.len() => return None,
            16 if options.len() == 2 => {
                let range = options[0].parse::<i32>().ok()?..=options[1].parse::<i32>().ok()?;
                if !range.contains(&value.parse().ok()?) {
                    return None;
                }
                Model::Plain
            }
            26 if symbol(&value).is_none() => return None,
            28 => {
                if options.len() % 2 != 0
                    || !(4..=10).contains(&options.len())
                    || value.parse::<usize>().ok()? >= options.len() / 2
                {
                    return None;
                }
                for entry in options.chunks_exact(2) {
                    symbol(&entry[1])?;
                }
                Model::Plain
            }
            29 if options.len() != 1 => return None,
            22 => {
                let count = options.first()?.parse::<usize>().ok()?;
                if !(1..=255).contains(&count) || value.parse::<usize>().ok()? >= count {
                    return None;
                }
                Model::Plain
            }
            6 | 7 => Model::Edit(Box::new(TextEdit::new(value.clone()))),
            8 => {
                let i = value.parse().ok()?;
                options.get(i)?;
                Model::Wheel(
                    Box::new(WheelPickerState::at(i)),
                    options
                        .iter()
                        .enumerate()
                        .map(|(i, t)| WheelOption::new(i, t))
                        .collect(),
                )
            }
            9 => Model::Date(Box::new(DatePickerState::new(Some(DateValue::parse(
                &value,
            )?)))),
            10 => Model::Time(Box::new(TimeWheelState::new(TimeValue::parse(&value)?))),
            11 => Model::Color(Hsv::from_hex(&value)?),

            16 | 18 if options.len() != 2 => return None,
            17 | 19 if options.is_empty() => return None,
            1..=29 => Model::Plain,
            _ => return None,
        };
        Some(Self {
            value,
            spec,
            model,
            date,
            time,
        })
    }
}

// Unmounting a focused field can deliver one last edit after its scene has
// been replaced. Never route it to a different control reusing the same key.
#[derive(Default)]
struct DetachedEditors {
    edit: Option<Box<TextEdit>>,
    date: Option<Box<DatePickerState>>,
    time: Option<Box<TimeWheelState>>,
    wheel: Option<Box<WheelPickerState>>,
}
#[derive(Default)]
pub(super) struct Scene {
    flags: u8,
    background: u8,
    nav: Option<i32>,
    tabs: TabState,
    orphans: DetachedEditors,
    title: String,
    order: Vec<i32>,
    nodes: BTreeMap<i32, Node>,
    open: Option<i32>,
    visible: Presentation,
    sheet: SheetState,
    page: PageState,
}
impl Scene {
    fn parse(packet: &[u8]) -> Option<Self> {
        if packet.len() > 1_048_576 {
            return None;
        }
        let mut r = Reader(packet);
        let version = r.byte()?;
        if !(1..=2).contains(&version) {
            return None;
        }
        let flags = r.byte()?;
        if flags & 0x80 != 0 || (flags >> 2) & 3 == 3 || flags & 3 == 3 {
            return None;
        }
        let background = if version > 1 { r.byte()? } else { 0 };
        if background > 3 {
            return None;
        }
        let title = r.string()?;
        let len = r.len()?;
        if len > 256 {
            return None;
        }
        let mut scene = Self {
            flags,
            background,
            title,
            ..Default::default()
        };
        for _ in 0..len {
            let id = i32::from_be_bytes(r.read(4)?.try_into().ok()?);
            if id <= 0 || scene.nodes.contains_key(&id) {
                return None;
            }
            let kind = r.byte()?;
            let name = r.string()?;
            let initial = r.string()?;
            let options = (0..r.byte()?)
                .map(|_| r.string())
                .collect::<Option<Vec<_>>>()?;
            scene.nodes.insert(
                id,
                Node::new(Spec {
                    id,
                    kind,
                    name,
                    initial,
                    options,
                })?,
            );
            if kind == 28 {
                if scene.nav.replace(id).is_some() {
                    return None;
                }
                scene.tabs = TabState::new(scene.nodes.get(&id)?.value.parse().ok()?);
            } else {
                scene.order.push(id);
            }
        }
        r.0.is_empty().then_some(scene)
    }
    fn edit(&mut self, id: i32) -> &mut TextEdit {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|v| &mut v.model) {
            Some(Model::Edit(v)) => v,
            _ => orphans
                .edit
                .get_or_insert_with(|| Box::new(TextEdit::new(""))),
        }
    }
    fn date(&mut self, id: i32) -> &mut DatePickerState {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|v| &mut v.model) {
            Some(Model::Date(v)) => v,
            _ => orphans
                .date
                .get_or_insert_with(|| Box::new(DatePickerState::new(None))),
        }
    }
    fn time(&mut self, id: i32) -> &mut TimeWheelState {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|v| &mut v.model) {
            Some(Model::Time(v)) => v,
            _ => orphans
                .time
                .get_or_insert_with(|| Box::new(TimeWheelState::new(TimeValue::MIDNIGHT))),
        }
    }
    fn wheel(&mut self, id: i32) -> &mut WheelPickerState {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|v| &mut v.model) {
            Some(Model::Wheel(v, _)) => v,
            _ => orphans
                .wheel
                .get_or_insert_with(|| Box::new(WheelPickerState::at(0))),
        }
    }
    fn reconcile(&mut self, old: &mut Self) {
        self.page = old.page;
        for (key, node) in self.nodes.iter_mut() {
            if let Some(prev) = old.nodes.remove(key) {
                if prev.spec.kind == node.spec.kind
                    && prev.spec.options == node.spec.options
                    && (prev.spec.initial == node.spec.initial || prev.value == node.spec.initial)
                {
                    node.model = prev.model;
                    node.date = prev.date;
                    node.time = prev.time;
                    if self.nav == Some(*key) {
                        self.tabs = old.tabs;
                    }
                    node.value = prev.value;
                    if old.open == Some(*key) {
                        self.open = old.open;
                        self.visible = old.visible;
                        self.sheet = old.sheet;
                    }
                }
            }
        }
    }
    fn event(&mut self, id: i32, value: impl ToString) {
        let value = value.to_string();
        let Some(node) = self.nodes.get_mut(&id) else {
            return;
        };
        if matches!(node.spec.kind, 3..=5 | 8 | 11 | 16 | 22 | 24 | 28) {
            node.value.clone_from(&value);
        }
        emit(id, &value);
    }
    fn present(&mut self, id: i32) {
        let Some(node) = self.nodes.get(&id) else {
            return;
        };
        self.open = Some(id);
        if node.spec.kind == 19 {
            self.sheet.show(Detent::Medium);
        } else {
            self.visible.set(true);
        }
    }
    fn dismiss(&mut self) {
        self.visible.set(false);
        self.sheet.dismiss();
    }
    fn tick(&mut self, dt: f64, reduced: bool) -> bool {
        let mut changed = self.sheet.tick(dt, reduced)
            | self.visible.tick(dt, reduced)
            | self.tabs.tick(dt, reduced);
        if !self.sheet.mounted() && !self.visible.mounted() {
            self.open = None;
        }
        for (&id, node) in &mut self.nodes {
            let value = match &node.model {
                Model::Edit(v) if v.text != node.value => v.text.clone(),
                Model::Date(d) if d.selected() != node.date => {
                    node.date = d.selected();
                    let Some(date) = node.date else {
                        continue;
                    };
                    date.to_string()
                }
                Model::Time(t) if node.time != Some(t.value()) => {
                    node.time = Some(t.value());
                    format!("{:02}:{:02}", t.value().hour(), t.value().minute())
                }
                _ => continue,
            };
            if value != node.value {
                emit(id, &value);
                node.value = value;
                changed = true;
            }
        }
        changed
    }
    fn glass(&self, cx: &Cx<Studio>) -> Glass {
        let f = self.flags;
        Glass {
            dark: match (f >> 2) & 3 {
                1 => false,
                2 => true,
                _ => cx.system_dark(),
            },
            quality: match f & 3 {
                0 => Quality::Frosted,
                2 => Quality::Full,
                _ => Quality::Balanced,
            },
            reduced_motion: f & 16 != 0 || cx.system_reduced_motion(),
            reduced_transparency: f & 32 != 0
                || cx.system_reduced_transparency()
                || cx.system_increased_contrast(),
            rtl: f & 64 != 0,
            text_scale: cx.system_text_scale(),
        }
    }
    pub(super) fn reduces_motion(&self) -> bool {
        self.flags & 16 != 0
    }
    pub(super) fn view(&self, cx: &mut Cx<Studio>, motion: &crate::ControlMotion) -> El {
        let g = self.glass(cx);
        cx.reduced_motion(g.reduced_motion);
        cx.press_on_return();
        let b = Bounds::from_window(cx);
        let w = (b.width - 36.).clamp(1., 550.);
        let mut content = col().w(w).gap(14.);
        for &key in &self.order {
            content = content.child(self.nodes[&key].view(w, g, motion));
        }
        let (width, height) = cx.window_size();
        let backdrop = if self.background == 0 {
            el().size(width, height).fill(g.grouped_background())
        } else {
            art::backdrop(
                width,
                height,
                g,
                self.background as usize - 1,
                1,
                0.56,
                16,
                0.,
            )
        };
        let footer = self.nav.and_then(|id| {
            let items = self
                .nodes
                .get(&id)?
                .spec
                .options
                .chunks_exact(2)
                .filter_map(|pair| {
                    Some(Tab {
                        label: &pair[0],
                        icon: symbol(&pair[1])?,
                    })
                })
                .collect::<Vec<_>>();
            Some(g.tab_bar(
                "navigation",
                w,
                &items,
                &self.tabs,
                |s: &mut Studio| &mut s.scene().tabs,
                move |s: &mut Studio, i| s.scene().event(id, i),
            ))
        });
        let mut root = backdrop.child(g.scaffold(
            cx,
            "custom",
            &self.title,
            &self.page,
            |s: &mut Studio| &mut s.scene().page,
            |_| {},
            content,
            footer,
        ));
        if let Some(id) = self.open {
            let n = &self.nodes[&id].spec;
            let p = self.visible.progress();
            let close = |s: &mut Studio| s.scene().dismiss();
            let choose = move |s: &mut Studio, i: usize| {
                s.scene().event(id, i);
                s.scene().dismiss();
            };
            let dialog = match n.kind {
                17 => g.menu(
                    "popup",
                    b,
                    b.anchor(cx, &format!("rd-{id}")),
                    p,
                    &n.options,
                    move |s: &mut Studio, i| match i {
                        Some(i) => choose(s, i),
                        None => close(s),
                    },
                ),
                18 => g.alert(
                    b,
                    p,
                    &n.name,
                    &n.initial,
                    &n.options[0],
                    &n.options[1],
                    move |s: &mut Studio, v| {
                        s.scene().event(id, v);
                        close(s);
                    },
                ),
                19 => {
                    let mut body = col().gap(8.);
                    for (i, action) in n.options.iter().enumerate() {
                        body = body.child(g.button(
                            &format!("action-{i}"),
                            action,
                            b.sheet_width() - 32.,
                            Emphasis::Regular,
                            move |s: &mut Studio| choose(s, i),
                        ));
                    }
                    g.bottom_sheet(
                        "sheet",
                        &n.name,
                        b,
                        &self.sheet,
                        |s: &mut Studio| &mut s.scene().sheet,
                        body,
                    )
                }
                _ => g.popover(
                    b,
                    b.anchor(cx, &format!("rd-{id}")),
                    [w.min(290.), 138.],
                    &n.name,
                    label(&n.initial, 16., 500., g.ink())
                        .w(w.min(290.) - 32.)
                        .wrap(),
                    close,
                ),
            };
            root = root.child(dialog);
        }
        root
    }
}

impl Node {
    fn view(&self, w: f32, g: Glass, motion: &crate::ControlMotion) -> El {
        let controls = g.controls(motion, |s: &mut Studio| &mut s.motion);
        let Spec {
            id,
            kind,
            name,
            options,
            ..
        } = &self.spec;
        let id = *id;
        let key = format!("rd-{id}");
        let k = &key;
        let val = &self.value;
        let index = val.parse::<usize>().unwrap_or(0);
        let unit = val.parse::<f32>().unwrap_or(0.).clamp(0., 1.);
        let trigger = move |s: &mut Studio| s.scene().event(id, "");
        let select = move |s: &mut Studio, i: usize| s.scene().event(id, i);
        let title = || g.content_label(name, 16., 520., g.ink()).w(w).wrap();
        let stacked = |e: El| col().w(w).gap(4.).child(title()).child(e);
        match &self.model {
            Model::Edit(edit) => g.field(
                k,
                name,
                w,
                if *kind == 7 {
                    Field::Search
                } else {
                    Field::Text
                },
                edit,
                move |s: &mut Studio| s.scene().edit(id),
            ),
            Model::Date(d) => g.calendar(k, name, w, d, move |s: &mut Studio| s.scene().date(id)),
            Model::Time(t) => {
                stacked(g.time_wheel(k, name, t, false, move |s: &mut Studio| s.scene().time(id)))
            }
            Model::Color(c) => g.color_picker(k, name, w, *c, move |s: &mut Studio, c| {
                if let Some(Model::Color(v)) = s.scene().nodes.get_mut(&id).map(|n| &mut n.model) {
                    *v = c;
                } else {
                    return;
                }
                s.scene().event(id, c.hex());
            }),
            Model::Wheel(state, items) => stacked(g.picker(
                k,
                name,
                w,
                items,
                index,
                state,
                move |s: &mut Studio| s.scene().wheel(id),
                select,
            )),
            Model::Plain => match kind {
                1 => g.section_title(name),
                2 => g.button_sized(
                    k,
                    name,
                    w,
                    match self.spec.initial.as_str() {
                        "1" => Emphasis::Prominent,
                        "2" => Emphasis::Destructive,
                        _ => Emphasis::Regular,
                    },
                    match options.first().map(String::as_str) {
                        Some("0") => crate::ButtonSize::Small,
                        Some("1") => crate::ButtonSize::Medium,
                        _ => crate::ButtonSize::Large,
                    },
                    trigger,
                ),
                3 => controls.switch(k, name, w, val == "true", move |s: &mut Studio, v| {
                    s.scene().event(id, v)
                }),
                4 if options.len() == 5 => stacked(controls.adaptive_slider(
                    k,
                    name,
                    w,
                    unit,
                    [&options[2], &options[3], &options[4]],
                    options[1] == "2",
                    move |s: &mut Studio, v, _| s.scene().event(id, v),
                )),
                4 => stacked(
                    controls.slider(
                        k,
                        name,
                        w,
                        unit,
                        match options.first().map(String::as_str) {
                            Some("1") => Track::Volume,
                            Some("2") => Track::Adaptive,
                            _ => Track::Standard,
                        },
                        options
                            .get(1)
                            .and_then(|s| s.parse::<u16>().ok())
                            .filter(|n| *n > 0)
                            .map_or(0., |n| 1. / n as f32),
                        move |s: &mut Studio, v, _| s.scene().event(id, v),
                    ),
                ),
                5 => controls.segments(k, options, w, index, select),
                12 | 13 => stacked(g.progress(name, unit, *kind == 13)),
                14 => pair(g, w, name, g.activity()),
                15 => g.list_row(k, w, name, &self.spec.initial, trigger),
                16 => pair(
                    g,
                    w,
                    &format!("{name}  {val}"),
                    g.stepper(
                        k,
                        name,
                        val.parse().unwrap_or(0),
                        options[0].parse().unwrap_or(0)..=options[1].parse().unwrap_or(0),
                        move |s: &mut Studio, v| s.scene().event(id, v),
                    ),
                ),
                17..=19 | 23 => g.button(k, name, w, Emphasis::Regular, move |s: &mut Studio| {
                    s.scene().present(id)
                }),
                20 => g.message(k, w, name, self.spec.initial == "true", true, trigger),
                21 => pair(g, w, name, g.badge(val)),
                22 => row().w(w).scroll_x().child(g.page_control(
                    k,
                    options[0].parse::<usize>().unwrap_or(1).min(255),
                    index,
                    select,
                )),
                24 => g.scrollable_tabs(w, options, index, select),
                25 => {
                    let style = match index {
                        1 => Material::Clear,
                        2 => Material::Panel,
                        _ => Material::Regular,
                    };
                    let base = g.material(
                        el().key(k)
                            .size(w, 144.)
                            .center()
                            .role("button")
                            .label(name),
                        30.,
                        style,
                    );
                    g.pressable(base).on_press(trigger).child(
                        g.content_label(name, 20., 600., g.ink())
                            .max_w((w - 32.).max(1.))
                            .wrap()
                            .a11y_hidden(),
                    )
                }
                26 => g.icon_button(
                    k,
                    name,
                    symbol(&self.spec.initial).unwrap_or(&ic::MORE),
                    trigger,
                ),
                27 => g.search_token(k, name, trigger),
                29 => g.unavailable_keyed(k, name, val, &options[0], trigger),
                _ => el(),
            },
        }
    }
}
impl Studio {
    fn scene(&mut self) -> &mut Scene {
        self.custom.as_mut().unwrap_or(&mut self.detached)
    }
}

fn emit(id: i32, text: &str) {
    EVENTS.with_borrow_mut(|events| {
        if text.len() + events.len() + 8 > 1_048_576 {
            return;
        }
        events.extend_from_slice(&id.to_be_bytes());
        events.extend_from_slice(&(text.len() as u32).to_be_bytes());
        events.extend_from_slice(text.as_bytes());
    });
}

pub(super) fn poll(s: &mut Studio, dt: f64, tx: &mut Tx) -> bool {
    let mut dirty = false;
    if let Some(mut next) = NEXT.take() {
        if let (Some(old), Some(new)) = (&mut s.custom, &mut next) {
            new.reconcile(old);
        }
        s.custom = next;
        dirty = true;
    }
    if let Some(scene) = &mut s.custom {
        if scene.tick(dt, scene.reduces_motion() || s.system_reduced.get()) {
            dirty = true;
            tx.wake_after(Duration::ZERO);
        }
    }
    dirty
}

#[cfg(test)]
mod tests {
    use super::*;
    fn mixer() -> Vec<u8> {
        let s = include_str!("../../../../liquid/src/test/resources/mixer.hex").trim();
        (0..s.len())
            .step_by(2)
            .map(|i| u8::from_str_radix(&s[i..i + 2], 16).unwrap())
            .collect()
    }
    #[test]
    fn validates_before_replacing_scene() {
        let packet = mixer();
        for i in 0..packet.len() {
            assert!(Scene::parse(&packet[..i]).is_none());
        }
        let mut changed = packet.clone();
        for (i, v) in [(0, 255), (1, 3), (2, 17), (15, 0), (16, 200)] {
            changed[i] = v;
            assert!(Scene::parse(&changed).is_none(), "{i}");
            changed[i] = packet[i];
        }
        changed.push(1);
        assert!(Scene::parse(&changed).is_none());
        let mut old = packet;
        old[0] = 1;
        old.remove(2);
        assert_eq!(Scene::parse(&old).unwrap().order, vec![1, 2, 3]);
    }
    #[test]
    fn native_values_survive_unrelated_recomposition_and_respect_replacements() {
        EVENTS.with_borrow_mut(Vec::clear);
        let mut starting = example();
        starting.event(2, "0.63");
        let mut next = example();
        next.title = "New title".into();
        next.reconcile(&mut starting);
        assert_eq!(next.nodes[&2].value, "0.63");
        let mut replacement = example();
        let n = replacement.nodes.get_mut(&2).unwrap();
        n.value = "0.20".into();
        n.spec.initial = n.value.clone();
        replacement.reconcile(&mut next);
        assert_eq!(replacement.nodes[&2].value, "0.20");
        let events = EVENTS.take();
        assert_eq!(events, &[0, 0, 0, 2, 0, 0, 0, 4, b'0', b'.', b'6', b'3']);
    }
    #[test]
    fn stale_ime_edits_do_not_change_a_reused_key() {
        let mut scene = example();
        scene.edit(1).replace_text("late message");
        scene.edit(99).replace_text("removed");
        assert_eq!(scene.nodes[&1].value, "false");
        assert!(!scene.nodes.contains_key(&99));
        assert!(!scene.tick(1. / 60., false));
    }
    #[test]
    fn dates_and_times_only_publish_real_changes() {
        EVENTS.with_borrow_mut(Vec::clear);
        let mut scene = Scene::default();
        for (id, kind, initial) in [(1, 9, "2024-02-29"), (2, 10, "23:59")] {
            scene.nodes.insert(
                id,
                Node::new(Spec {
                    id,
                    kind,
                    name: "Wall clock".into(),
                    initial: initial.into(),
                    options: vec![],
                })
                .unwrap(),
            );
        }
        assert!(!scene.tick(0.016, false));
        assert!(EVENTS.take().is_empty());
        *scene.time(2) = TimeWheelState::new(TimeValue::MIDNIGHT);
        assert!(scene.tick(0.016, false));
        assert!(EVENTS.take().ends_with(b"00:00"));
        assert!(!scene.tick(0.016, false));
    }
}
