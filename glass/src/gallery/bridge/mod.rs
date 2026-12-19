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
        let model = match spec.kind {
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
            5 | 24 if options.is_empty() => return None,
            16 | 18 if options.len() != 2 => return None,
            17 | 19 | 22 if options.is_empty() => return None,
            1..=24 => Model::Plain,
            _ => return None,
        };
        Some(Self { value, spec, model })
    }
}

#[derive(Default)]
pub(super) struct Scene {
    flags: u8,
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
        if r.byte()? != 1 {
            return None;
        }
        let flags = r.byte()?;
        let title = r.string()?;
        let len = r.len()?;
        if len > 256 {
            return None;
        }
        let mut scene = Self {
            flags,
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
            scene.order.push(id);
        }
        r.0.is_empty().then_some(scene)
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
        if let Some(node) = self.nodes.get_mut(&id) {
            node.value.clone_from(&value);
        }
        emit(id, &value);
    }
    fn present(&mut self, id: i32) {
        self.open = Some(id);
        if self.nodes[&id].spec.kind == 19 {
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
        let mut changed = self.sheet.tick(dt, reduced) | self.visible.tick(dt, reduced);
        if !self.sheet.mounted() && !self.visible.mounted() {
            self.open = None;
        }
        for (&id, node) in &mut self.nodes {
            let value = match &node.model {
                Model::Edit(v) if v.text != node.value => v.text.clone(),
                Model::Date(d) => d.selected().map(|v| v.to_string()).unwrap_or_default(),
                Model::Time(t) => format!("{:02}:{:02}", t.value().hour(), t.value().minute()),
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
            reduced_transparency: f & 32 != 0 || cx.system_reduced_transparency(),
            rtl: f & 64 != 0,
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
        let mut root = art::background(width, height, g, 1).child(g.scaffold(
            cx,
            "custom",
            &self.title,
            &self.page,
            |s: &mut Studio| &mut s.scene().page,
            |_| {},
            content,
            None,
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
                    b.center(),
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
                    b.center(),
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
        let title = || label(name, 16., 550., g.ink());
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
                move |s: &mut Studio| match s.model(id) {
                    Model::Edit(v) => v,
                    _ => unreachable!(),
                },
            ),
            Model::Date(d) => g.calendar(k, name, w, d, move |s: &mut Studio| match s.model(id) {
                Model::Date(v) => v,
                _ => unreachable!(),
            }),
            Model::Time(t) => {
                stacked(
                    g.time_wheel(k, name, t, false, move |s: &mut Studio| match s.model(id) {
                        Model::Time(v) => v,
                        _ => unreachable!(),
                    }),
                )
            }
            Model::Color(c) => g.color_picker(k, name, w, *c, move |s: &mut Studio, c| {
                if let Model::Color(v) = s.model(id) {
                    *v = c;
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
                move |s: &mut Studio| match s.model(id) {
                    Model::Wheel(v, _) => v,
                    _ => unreachable!(),
                },
                select,
            )),
            Model::Plain => match kind {
                1 => g.section_title(name),
                2 => g.button(
                    k,
                    name,
                    w,
                    match self.spec.initial.as_str() {
                        "1" => Emphasis::Prominent,
                        "2" => Emphasis::Destructive,
                        _ => Emphasis::Regular,
                    },
                    trigger,
                ),
                3 => controls.switch(k, name, w, val == "true", move |s: &mut Studio, v| {
                    s.scene().event(id, v)
                }),
                4 => stacked(controls.slider(
                    k,
                    name,
                    w,
                    unit,
                    match options.first().map(String::as_str) {
                        Some("1") => Track::Volume,
                        Some("2") => Track::Adaptive,
                        _ => Track::Standard,
                    },
                    0.,
                    move |s: &mut Studio, v, _| s.scene().event(id, v),
                )),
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
                _ => el(),
            },
        }
    }
}
impl Studio {
    fn scene(&mut self) -> &mut Scene {
        self.custom.as_mut().expect("custom scene")
    }
    fn model(&mut self, id: i32) -> &mut Model {
        &mut self.scene().nodes.get_mut(&id).expect("stable key").model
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
