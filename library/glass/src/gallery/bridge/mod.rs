//! The Android host submits a versioned, bounded scene only when its description changes.
//! Pointer, scroll, text-edit and animation state stays in Rune between callbacks.
use super::*;
use crate::inputs::FloatingSearch;
use rune_kit::DateWheelState;
use std::{cell::RefCell, collections::BTreeMap};

#[cfg(target_os = "android")]
mod jni;
// A SurfaceView has its own render stream. Activity window metrics miss these frames.
#[cfg(target_os = "android")]
pub(super) static DRAWN_FRAMES: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
mod menu;
mod rows;
use rows::Order;

// Only the RG envelope has this bit. In an ordinary component packet it
// continues to mean reduced motion.
const GALLERY_PICKER_HOST: u8 = 0x10;

thread_local! {
    // Rune's Android host and LiquidView live on the same main looper.
    static NEXT: RefCell<Option<Option<Scene>>> = const {RefCell::new(None)};
    static PHOTO: RefCell<Option<Option<Vec<u8>>>> = const {RefCell::new(None)};
    static SYSTEM_DARK: std::cell::Cell<Option<bool>> = const {std::cell::Cell::new(None)};
    static APPEARANCE_CHANGED: std::cell::Cell<bool> = const {std::cell::Cell::new(false)};
    static EVENTS: RefCell<Vec<u8>> = const {RefCell::new(Vec::new())};
}

pub(super) fn system_dark(cx: &Cx<Studio>) -> bool {
    SYSTEM_DARK.get().unwrap_or_else(|| cx.system_dark())
}

const SYMBOLS: [&rune::Icon; 32] = [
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
    &ic::PLUS,
    &ic::MINUS,
    &ic::NEXT,
    &ic::EDIT,
    &ic::RESET,
    &ic::BUTTON,
    &ic::SHEET,
    &ic::DIAL,
    &ic::TYPE,
    &ic::QUIET,
    &ic::MUTE,
    &ic::MAGNIFIER,
    &ic::SOFT,
    &ic::AUTO,
    &ic::STRONG,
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
pub(super) fn places() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/places.hex"
    ))
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn reading() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/reading.hex"
    ))
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn actions(id: Option<i32>, submenu: bool) -> Scene {
    let mut s = fixture(include_str!(
        "../../../../liquid/src/test/resources/actions.hex"
    ));
    if let Some(id) = id {
        s.present(id);
        if submenu && let Model::Actions(menu) = &mut s.nodes.get_mut(&id).unwrap().model {
            menu.advance(1);
        }
        s.visible.tick(1., true);
    }
    s
}
#[cfg(test)]
pub(super) fn take_events() -> Vec<u8> {
    EVENTS.take()
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn accessory() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/accessory.hex"
    ))
}
#[cfg(any(test, not(target_os = "android")))]
pub(super) fn library() -> Scene {
    fixture(include_str!(
        "../../../../liquid/src/test/resources/library.hex"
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
impl Spec {
    fn tabs(&self) -> impl Iterator<Item = (&str, &str, &str)> {
        self.options
            .chunks_exact(if self.kind == 30 { 3 } else { 2 })
            .map(|item| {
                (
                    item[0].as_str(),
                    item[1].as_str(),
                    item.get(2).map_or("", String::as_str),
                )
            })
    }

    fn same_control(&self, previous: &Self) -> bool {
        if matches!(self.kind, 28 | 30) && matches!(previous.kind, 28 | 30) {
            // Counts change independently of the active tab and any running lens motion.
            return self
                .tabs()
                .map(|(name, glyph, _)| (name, glyph))
                .eq(previous.tabs().map(|(name, glyph, _)| (name, glyph)));
        }
        previous.kind == self.kind && previous.options == self.options
    }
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
    Actions(Box<menu::Actions>),
    Edit(Box<TextEdit>),
    Search(Box<FloatingSearch>),
    Order(Box<Order>),
    Reader(Box<crate::Magnifier>, f32),
    Text(crate::TextRole),
    Wheel(Box<WheelPickerState>, Vec<WheelOption<usize>>),
    Date(Box<DatePickerState>),
    WheelDate(Box<DateWheelState>),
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
        let date = if matches!(spec.kind, 9 | 40) {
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
            2 if !matches!(value.as_str(), "0" | "1" | "2") => return None,
            25 if !matches!(value.as_str(), "0" | "1" | "2" | "3" | "4" | "5" | "6") => {
                return None;
            }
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
            28 | 30 => {
                let stride = if spec.kind == 30 { 3 } else { 2 };
                if !options.len().is_multiple_of(stride)
                    || !(2..=5).contains(&(options.len() / stride))
                    || value.parse::<usize>().ok()? >= options.len() / stride
                {
                    return None;
                }
                for (name, icon, _) in spec.tabs() {
                    if name.trim().is_empty() {
                        return None;
                    }
                    symbol(icon)?;
                }
                Model::Plain
            }
            31 if options.is_empty() => Model::Search(Box::new(FloatingSearch::new(&value))),
            32 if options.is_empty() => Model::Text(rows::role(&value)?),
            33 if rows::valid_actions(options) => Model::Plain,
            34 if value.is_empty() => Model::Order(Box::new(Order::parse(options)?)),
            35 if options.is_empty() => Model::Plain,
            39 if options.len() == 4
                && symbol(&options[0]).is_some()
                && symbol(&options[2]).is_some()
                && !options[1].trim().is_empty()
                && !options[3].trim().is_empty() =>
            {
                Model::Plain
            }
            36 if options.len() == 1 && !value.trim().is_empty() => {
                let zoom = options[0].parse::<f32>().ok()?;
                if !(1.1..=4.).contains(&zoom) {
                    return None;
                }
                Model::Reader(Box::default(), zoom)
            }
            37 if options.len() == 4 && options.iter().all(|v| !v.trim().is_empty()) => {
                Model::Edit(Box::new(TextEdit::new(value.clone())))
            }
            38 => {
                if !options.len().is_multiple_of(2)
                    || !(4..=10).contains(&options.len())
                    || !(-8.0..=72.0).contains(&value.parse::<f32>().ok()?)
                    || options
                        .chunks_exact(2)
                        .any(|pair| pair[0].trim().is_empty() || symbol(&pair[1]).is_none())
                {
                    return None;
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
            40 if options.is_empty() && (1900..=2100).contains(&date?.year()) => {
                Model::WheelDate(Box::new(DateWheelState::new(date?)))
            }
            41 if options.is_empty() => Model::Color(Hsv::from_hex(&value)?),
            42 if options.len() >= 3
                && !options[0].trim().is_empty()
                && (options[1].is_empty()
                    || options[1].parse::<usize>().ok()? < options.len() - 2)
                && options[2..].iter().all(|s| !s.trim().is_empty()) =>
            {
                Model::Plain
            }
            43 => Model::Actions(Box::new(menu::Actions::parse(&spec)?)),
            44 if options.is_empty() && matches!(value.as_str(), "true" | "false") => Model::Plain,

            16 if options.len() != 2 => return None,
            18 if !(2..=3).contains(&options.len())
                || options[..2].iter().any(|s| s.trim().is_empty())
                || options.get(2).is_some_and(|v| v != "1") =>
            {
                return None;
            }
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
    search: Option<Box<FloatingSearch>>,
    date: Option<Box<DatePickerState>>,
    wheel_date: Option<Box<DateWheelState>>,
    time: Option<Box<TimeWheelState>>,
    wheel: Option<Box<WheelPickerState>>,
    sort: Option<Box<SortableState>>,
    reader: Option<Box<crate::Magnifier>>,
}
#[derive(Default)]
pub(super) struct Scene {
    example: Option<u8>,
    flags: u8,
    background: u8,
    nav: Option<i32>,
    accessory: Option<i32>,
    refresh: Option<i32>,
    search: Option<i32>,
    tabs: TabState,
    orphans: DetachedEditors,
    title: String,
    order: Vec<i32>,
    nodes: BTreeMap<i32, Node>,
    groups: BTreeMap<i32, Vec<i32>>,
    swipe: SwipeState<usize>,
    open: Option<i32>,
    visible: Presentation,
    sheet: SheetState,
    page: PageState,
}
impl Scene {
    fn parse(packet: &[u8]) -> Option<Self> {
        // A separate fixed-size envelope keeps the version 1 and 2 component
        // protocols untouched. A gallery request cannot carry custom nodes.
        if let [b'R', b'G', 1, example @ 0..=4, flags] = *packet {
            if flags & !(0x2c | GALLERY_PICKER_HOST) != 0 || flags & 0x0c == 0x0c {
                return None;
            }
            return Some(Self {
                example: Some(example),
                flags,
                ..Self::default()
            });
        }
        if packet.len() > 1_048_576 {
            return None;
        }
        let mut r = Reader(packet);
        let version = r.byte()?;
        if !(1..=2).contains(&version) {
            return None;
        }
        let flags = r.byte()?;
        if flags & 0x80 != 0 || (flags >> 2) & 3 == 3 || (version == 1 && flags & 3 == 3) {
            return None;
        }
        let background = if version > 1 { r.byte()? } else { 0 };
        if background > 4 {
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
            order: Vec::with_capacity(len),
            ..Default::default()
        };
        for _ in 0..len {
            let id = i32::from_be_bytes(r.read(4)?.try_into().ok()?);
            if id <= 0 {
                return None;
            }
            let std::collections::btree_map::Entry::Vacant(slot) = scene.nodes.entry(id) else {
                return None;
            };
            let kind = r.byte()?;
            let name = r.string()?;
            let initial = r.string()?;
            let options = (0..r.byte()?)
                .map(|_| r.string())
                .collect::<Option<Vec<_>>>()?;
            let node = slot.insert(Node::new(Spec {
                id,
                kind,
                name,
                initial,
                options,
            })?);
            if kind == 35 {
                let count = node.value.parse::<usize>().ok()?;
                let first = scene.order.len().checked_sub(count)?;
                let children = scene.order.split_off(first);
                if children.is_empty()
                    || children
                        .iter()
                        .any(|k| matches!(scene.nodes[k].spec.kind, 28..=31 | 35 | 39 | 44))
                {
                    return None;
                }
                scene.groups.insert(id, children);
                scene.order.push(id);
            } else if matches!(kind, 28 | 30) {
                if scene.nav.replace(id).is_some() {
                    return None;
                }
                scene.tabs = TabState::new(node.value.parse().ok()?);
            } else if kind == 31 {
                if scene.search.replace(id).is_some() {
                    return None;
                }
            } else if kind == 39 {
                if scene.accessory.replace(id).is_some() {
                    return None;
                }
            } else if kind == 44 {
                if scene.refresh.replace(id).is_some() {
                    return None;
                }
            } else {
                scene.order.push(id);
            }
        }
        if scene.accessory.is_some() && scene.nav.is_none() {
            return None;
        }
        scene.page.set_accessory(scene.accessory.is_some());
        r.0.is_empty().then_some(scene)
    }
    pub(super) fn edit(&mut self, id: i32) -> &mut TextEdit {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|v| &mut v.model) {
            Some(Model::Edit(v)) => v,
            _ => orphans
                .edit
                .get_or_insert_with(|| Box::new(TextEdit::new(""))),
        }
    }
    fn reader(&mut self, id: i32) -> &mut crate::Magnifier {
        match self.nodes.get_mut(&id).map(|n| &mut n.model) {
            Some(Model::Reader(r, _)) => r,
            _ => self.orphans.reader.get_or_insert_with(Box::default),
        }
    }
    fn search_mut(&mut self, id: i32) -> &mut FloatingSearch {
        let Self { nodes, orphans, .. } = self;
        match nodes.get_mut(&id).map(|n| &mut n.model) {
            Some(Model::Search(search)) => search,
            _ => orphans.search.get_or_insert_with(Box::default),
        }
    }
    fn wheel_date(&mut self, id: i32) -> &mut DateWheelState {
        match self.nodes.get_mut(&id).map(|n| &mut n.model) {
            Some(Model::WheelDate(v)) => v,
            _ => self.orphans.wheel_date.get_or_insert_with(Box::default),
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
        let same_tab = self.nav == old.nav
            && self
                .nav
                .is_none_or(|id| self.nodes[&id].spec.initial == old.nodes[&id].spec.initial);
        if same_tab {
            self.page = old.page;
            if self.accessory != old.accessory {
                self.page.set_accessory(false);
            }
            self.page.set_accessory(self.accessory.is_some());
            if self.refresh != old.refresh
                || self
                    .refresh
                    .is_some_and(|id| self.nodes[&id].value == "true")
            {
                self.page.reset_refresh();
            }
        }
        if old.nodes.values().filter(|n| n.spec.kind == 33).all(|n| {
            self.nodes
                .get(&n.spec.id)
                .is_some_and(|new| new.spec.same_control(&n.spec))
        }) {
            self.swipe = std::mem::take(&mut old.swipe);
        }
        for (key, node) in self.nodes.iter_mut() {
            if let Some(prev) = old.nodes.remove(key) {
                if let (Model::Order(new), Model::Order(prior)) = (&mut node.model, &prev.model)
                    && new.rows == prior.rows
                {
                    // The host echoed a completed move. Keep focus and the ongoing drop spring.
                    node.model = prev.model;
                    continue;
                }
                if node.spec.same_control(&prev.spec)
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
    // Kotlin receives value changes only. Rune also sends the final value
    // on release and restores the pre-drag value on cancellation.
    fn slider_event(&mut self, id: i32, value: f32) {
        let Some(node) = self.nodes.get_mut(&id) else {
            return;
        };
        if node.spec.kind != 4 || node.value.parse::<f32>() == Ok(value) {
            return;
        }
        use std::fmt::Write;
        node.value.clear();
        write!(node.value, "{value}").expect("writing a float to String");
        emit(id, &node.value);
    }
    fn event(&mut self, id: i32, value: impl ToString) {
        let value = value.to_string();
        let Some(node) = self.nodes.get_mut(&id) else {
            return;
        };
        if matches!(node.spec.kind, 3 | 5 | 8 | 11 | 16 | 22 | 24 | 28 | 30) {
            node.value.clone_from(&value);
        }
        emit(id, &value);
    }
    fn present(&mut self, id: i32) {
        let Some(node) = self.nodes.get_mut(&id) else {
            return;
        };
        if let Model::Actions(menu) = &mut node.model {
            menu.reset();
        }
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
            | self.tabs.tick(dt, reduced)
            | self.page.tick(dt, reduced);
        if !self.sheet.mounted() && !self.visible.mounted() {
            self.open = None;
        }
        for (&id, node) in &mut self.nodes {
            let value = match &mut node.model {
                Model::Reader(lens, _) => {
                    changed |= lens.tick(dt, reduced);
                    continue;
                }
                Model::Edit(v) if v.text != node.value => v.text.clone(),
                Model::Search(search) => {
                    changed |= search.tick(dt, reduced);
                    if search.editor.text == node.value {
                        continue;
                    }
                    search.editor.text.clone()
                }
                Model::Date(d) if d.selected() != node.date => {
                    node.date = d.selected();
                    let Some(date) = node.date else {
                        continue;
                    };
                    date.to_string()
                }
                Model::WheelDate(d) if node.date != Some(d.value()) => {
                    node.date = Some(d.value());
                    d.value().to_string()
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
    fn glass(&self, cx: &Cx<Studio>, recommendation: Quality) -> Glass {
        let f = self.flags;
        Glass {
            #[cfg(target_arch = "wasm32")]
            web: None,
            dark: match (f >> 2) & 3 {
                1 => false,
                2 => true,
                _ => system_dark(cx),
            },
            quality: match f & 3 {
                0 => Quality::Frosted,
                2 => Quality::Full,
                3 => recommendation,
                _ => Quality::Balanced,
            },
            reduced_motion: f & 16 != 0 || cx.system_reduced_motion(),
            reduced_transparency: f & 32 != 0 || crate::material::system_reduced(cx),
            rtl: f & 64 != 0,
            text_scale: cx.system_text_scale(),
        }
    }
    pub(super) fn reduces_motion(&self) -> bool {
        self.flags & 16 != 0
    }
    pub(super) fn chrome(&self) -> rune::ColorScheme {
        match (self.flags >> 2) & 3 {
            1 => rune::ColorScheme::Light,
            2 => rune::ColorScheme::Dark,
            _ => rune::ColorScheme::System,
        }
    }
    fn footer(&self, g: Glass, w: f32) -> (Option<El>, f32) {
        if self.nav.is_none() && self.search.is_none() {
            return (None, 0.);
        }
        let search = self.search.and_then(|id| {
            let node = self.nodes.get(&id)?;
            let Model::Search(state) = &node.model else {
                return None;
            };
            Some((id, node.spec.name.as_str(), state.as_ref()))
        });
        let expanded = search.is_some_and(|(_, _, state)| state.mounted());
        let mut row = el().size(w, 66.);
        let mut extra = 0.;
        if let Some(id) = self.nav
            && !expanded
        {
            let spec = &self.nodes[&id].spec;
            let mut tabs = Vec::with_capacity(5);
            let mut badges = Vec::with_capacity(5);
            for (name, glyph, badge) in spec.tabs() {
                let Some(icon) = symbol(glyph) else {
                    continue;
                };
                tabs.push(Tab { label: name, icon });
                badges.push(badge);
            }
            // Keep each tab hit box at least 48 points wide where possible.
            // On narrow phones give the search button its own row.
            let gap = if search.is_none() {
                0.
            } else if w - 68. - 12. < tabs.len() as f32 * 48. {
                extra = 66.;
                0.
            } else {
                68.
            };
            let bar = g.tab_bar_badged(
                "navigation",
                w - gap,
                &tabs,
                &badges,
                &self.tabs,
                |s: &mut Studio| &mut s.scene().tabs,
                move |s: &mut Studio, i| s.scene().event(id, i),
            );
            let bar = if let Some(item) = self.accessory {
                let spec = &self.nodes[&item].spec;
                let opts = &spec.options;
                extra += 64.;
                g.tab_accessory(
                    &format!("rd-{item}"),
                    w - gap,
                    bar,
                    tabs[self.tabs.selected().min(tabs.len() - 1)],
                    crate::navigation::TabAccessory {
                        title: &spec.name,
                        icon: symbol(&opts[0]).unwrap_or(&ic::GLASS),
                        action: &opts[1],
                        action_icon: symbol(&opts[2]).unwrap_or(&ic::MORE),
                        expand_label: &opts[3],
                    },
                    &self.page,
                    |s: &mut Studio| &mut s.scene().page,
                    move |s: &mut Studio| s.scene().event(item, "click"),
                )
            } else {
                bar
            };
            row = row.child(bar.absolute(if g.rtl { gap } else { 0. }, 0.));
        }
        if let Some((id, name, state)) = search {
            row = row.child(
                g.floating_search(
                    &format!("rd-{id}"),
                    name,
                    w,
                    state,
                    move |s: &mut Studio| s.scene().search_mut(id),
                )
                .absolute(0., 5. - if extra >= 66. { extra } else { 0. }),
            );
        }
        (Some(row), extra)
    }
    pub(super) fn view(
        &self,
        cx: &mut Cx<Studio>,
        motion: &crate::ControlMotion,
        recommendation: Quality,
        lagoon: &art::Lagoon,
    ) -> El {
        let g = self.glass(cx, recommendation);
        cx.reduced_motion(g.reduced_motion);
        cx.press_on_return();
        let b = Bounds::from_window(cx);
        let w = (b.width - 36.).clamp(1., 550.);
        let content = self.content(w, g, motion, self.background != 0 || lagoon.has_host());
        let (width, height) = cx.window_size();
        let backdrop = if let Some(image) = lagoon.host(width, height, g) {
            image
        } else if self.background == 0 {
            el().size(width, height).fill(g.grouped_background())
        } else if self.background == 4 {
            lagoon.view(width, height, g, 0.)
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
        let (footer, extra) = self.footer(g, w);
        let refresh = self.refresh;
        let action = refresh.map(|id| {
            let n = &self.nodes[&id];
            (n.spec.name.as_str(), n.value == "true")
        });
        let mut root = el()
            .size(width, height)
            .child(backdrop.absolute(0., 0.).inert())
            .child(g.scaffold_with_refresh(
                cx,
                &format!("custom-{}", self.tabs.selected()),
                &self.title,
                &self.page,
                |s: &mut Studio| &mut s.scene().page,
                action,
                move |s: &mut Studio| {
                    if let Some(id) = refresh
                        && s.scene().refresh == Some(id)
                    {
                        s.scene().event(id, "");
                    }
                },
                content.pb(extra),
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
                42 => g.action_sheet(
                    b,
                    p,
                    &n.name,
                    &n.initial,
                    &n.options[2..],
                    n.options[1].parse().ok(),
                    &n.options[0],
                    move |s: &mut Studio, choice| {
                        let scene = s.scene();
                        if scene.open == Some(id) && scene.visible.is_visible() {
                            scene.dismiss();
                            scene.event(id, choice.map(|i| i.to_string()).unwrap_or_default());
                        }
                    },
                ),
                43 => {
                    let Model::Actions(menu) = &self.nodes[&id].model else {
                        return root;
                    };
                    menu.overlay(n, g, b, b.anchor(cx, &format!("rd-{id}")), p)
                }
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
                18 => g.alert_with_role(
                    b,
                    p,
                    &n.name,
                    &n.initial,
                    &n.options[0],
                    &n.options[1],
                    if n.options.len() == 3 {
                        Emphasis::Destructive
                    } else {
                        Emphasis::Prominent
                    },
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
    fn view(
        &self,
        w: f32,
        g: Glass,
        motion: &crate::ControlMotion,
        swipe: &SwipeState<usize>,
    ) -> El {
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
        let title = || g.content_label(name, 16., 400., g.ink()).w(w).wrap();
        let stacked = |e: El| col().w(w).gap(4.).child(title()).child(e);
        match &self.model {
            Model::Text(role) => g.text(name, *role).key(k).w(w).wrap(),
            Model::Reader(lens, zoom) => {
                let inner = (w - 32.).max(1.);
                let content = g.grouped(
                    col()
                        .w(w)
                        .min_h(164.)
                        .px(16.)
                        .py(22.)
                        .gap(12.)
                        .child(g.text(name, crate::TextRole::Headline).w(inner).wrap())
                        .child(g.text(val, crate::TextRole::Body).w(inner).wrap()),
                    24.,
                );
                g.magnifying_area(
                    k,
                    name,
                    [w, 164.],
                    *zoom,
                    content,
                    lens,
                    move |s: &mut Studio| s.scene().reader(id),
                )
            }
            Model::Edit(edit) if *kind == 37 => col()
                .w(w)
                .gap(8.)
                .child(
                    g.field(k, name, w, Field::Text, edit, move |s: &mut Studio| {
                        s.scene().edit(id)
                    }),
                )
                .child(g.selection_bar(
                    &format!("{key}-selection"),
                    w,
                    edit,
                    move |s: &mut Studio| s.scene().edit(id),
                    crate::inputs::SelectionLabels {
                        select_all: &options[0],
                        cut: &options[1],
                        copy: &options[2],
                        paste: &options[3],
                    },
                )),
            Model::Order(order) => stacked(order.view(id, k, name, g)),
            Model::Search(_) => el(), // Pinned to the safe area by Scene::footer.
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
            Model::WheelDate(d) => {
                stacked(g.date_wheel(k, name, d, move |s: &mut Studio| s.scene().wheel_date(id)))
            }
            Model::Color(c) if *kind == 41 => pair(g, w, name, g.color_well(k, name, *c, trigger)),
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
            Model::Plain | Model::Actions(_) => match kind {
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
                    move |s: &mut Studio, v, _| s.scene().slider_event(id, v),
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
                        move |s: &mut Studio, v, _| s.scene().slider_event(id, v),
                    ),
                ),
                5 => controls.segments(k, options, w, index, select),
                // The linear bar paints its own label. The circle only exposes
                // its name to accessibility and still needs a visible title.
                12 => g.progress(name, unit, false).w(w),
                13 => stacked(g.progress(name, unit, true)),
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
                17..=19 | 23 | 42 | 43 => {
                    g.button(k, name, w, Emphasis::Regular, move |s: &mut Studio| {
                        s.scene().present(id)
                    })
                }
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
                        3 => Material::RegularSmall,
                        4 => Material::RegularMedium,
                        5 => Material::RegularLarge,
                        6 => Material::ClearLarge,
                        _ => Material::Regular,
                    };
                    let hit = el()
                        .key(k)
                        .size(w, 144.)
                        .center()
                        .role("button")
                        .label(name)
                        .on_press(crate::feedback::action(trigger));
                    let pane = g.material(el().size(w, 144.).center(), 30., style).child(
                        g.content_label(name, 20., 600., g.ink())
                            .mt(2.)
                            .max_w((w - 32.).max(1.))
                            .wrap()
                            .a11y_hidden(),
                    );
                    g.pressable_pane(hit, pane)
                }
                26 => g.icon_button(
                    k,
                    name,
                    symbol(&self.spec.initial).unwrap_or(&ic::MORE),
                    trigger,
                ),
                27 => g.search_token(k, name, trigger),
                29 => g.unavailable_keyed(k, name, val, &options[0], trigger),
                33 => rows::swipe(&self.spec, k, w, g, swipe),
                38 => {
                    let actions = options
                        .chunks_exact(2)
                        .map(|pair| crate::ToolbarAction {
                            label: &pair[0],
                            icon: symbol(&pair[1]).unwrap_or(&ic::MORE),
                        })
                        .collect::<Vec<_>>();
                    g.action_group(k, name, w, val.parse().unwrap_or(8.), &actions, select)
                }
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

pub(super) fn close_example() {
    // Control IDs start at 1. The host receives Back after Rune releases the
    // scene borrow, using the same event queue as every other control.
    emit(0, "");
}

pub(super) fn open_picker(name: &'static str) -> bool {
    // A gallery frame can start one navigation. Ignore overlapping activations
    // until the Android host consumes that frame's events.
    if !EVENTS.with_borrow(Vec::is_empty) {
        return false;
    }
    emit(1, name);
    true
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
    let mut dirty = APPEARANCE_CHANGED.take();
    if let Some(photo) = PHOTO.take() {
        s.lagoon.set_host(photo);
        dirty = true;
    }
    dirty |= s.lagoon.host_changed();
    if let Some(mut next) = NEXT.take() {
        s.hosted_pickers = false;
        if s.catalog.standalone {
            s.catalog = catalog::Catalog::default();
        }
        if let Some((id, flags)) = next
            .as_ref()
            .and_then(|scene| scene.example.map(|id| (id, scene.flags)))
        {
            s.catalog = catalog::Catalog::default();
            s.select(0);
            s.hosted_pickers = flags & GALLERY_PICKER_HOST != 0;
            s.appearance = match (flags >> 2) & 3 {
                1 => Some(false),
                2 => Some(true),
                _ => None,
            };
            s.glass.reduced_transparency = flags & 32 != 0;
            catalog::start_at(s, id);
            next = None;
        }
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

    #[test]
    fn linear_progress_uses_one_visible_label() {
        fn compare(s: &Studio, _: &mut Cx<Studio>) -> El {
            let g = Glass::default();
            let node = Node::new(Spec {
                id: 1,
                kind: 12,
                name: "Download".into(),
                initial: "0.5".into(),
                options: vec![],
            })
            .unwrap();
            // A second caption pushes the following row down. Compare with
            // Rune's labeled bar rather than hard-coding a font or row height.
            let column = |bar: El, key: &'static str| {
                col().w(280.).child(bar).child(el().key(key).size(1., 1.))
            };
            row()
                .w(560.)
                .child(column(g.progress("Download", 0.5, false).w(280.), "direct"))
                .child(column(node.view(280., g, &s.motion, &s.swipe), "bridge"))
        }
        let mut ui = rune::Runtime::new(
            Studio::default(),
            compare,
            (560., 160.),
            rune::Env::new(false, 1.),
        );
        ui.frame(0.);
        let direct = ui.find("direct").unwrap().1;
        let bridge = ui.find("bridge").unwrap().1;
        assert!(direct > 6.);
        assert_eq!(bridge, direct);
    }

    #[test]
    fn gallery_envelope_rejects_unknown_routes_and_invalid_flags() {
        for example in 0..=4 {
            for flags in [0, 4, 8, 16, 20, 24, 32, 36, 40, 48, 52, 56] {
                let scene = Scene::parse(&[b'R', b'G', 1, example, flags]).unwrap();
                assert_eq!(scene.example, Some(example));
                assert_eq!(scene.flags, flags);
            }
        }
        for invalid in [
            &b"RG\x01\x01"[..],
            b"RG\x01\x01\x00x",
            b"RG\x02\x00\x00",
            b"RG\x01\x05\x00",
            b"RG\x01\x01\x0c",
            b"RG\x01\x01\x1c",
            b"RG\x01\x01\x40",
            b"RG\x01\x01\x80",
        ] {
            assert!(Scene::parse(invalid).is_none());
        }
        EVENTS.with_borrow_mut(Vec::clear);
        close_example();
        assert_eq!(EVENTS.take(), [0; 8]);
    }

    #[test]
    fn picker_host_is_scoped_to_gallery_submissions() {
        let mut ui = rune::Runtime::new(
            Studio::default(),
            super::super::view,
            (390., 844.),
            rune::Env::new(false, 1.),
        );
        ui.poll = Some(Studio::poll);
        NEXT.set(Some(Scene::parse(b"RG\x01\x00\x38")));
        ui.frame(0.);
        assert!(ui.state.hosted_pickers);
        assert!(ui.state.glass.reduced_transparency);
        assert_eq!(ui.state.appearance, Some(true));
        assert!(ui.state.custom.is_none());
        let mut custom = example();
        custom.flags |= 16;
        NEXT.set(Some(Some(custom)));
        ui.frame(1. / 60.);
        assert!(!ui.state.hosted_pickers);
        assert!(ui.state.custom.as_ref().unwrap().reduces_motion());
        NEXT.set(Some(Scene::parse(b"RG\x01\x00\x00")));
        ui.frame(1. / 60.);
        assert!(!ui.state.hosted_pickers);
    }

    #[test]
    fn only_one_picker_can_open_per_event_batch() {
        EVENTS.take();
        assert!(open_picker("Timer"));
        assert!(!open_picker("Date"));
        assert_eq!(EVENTS.take(), b"\x00\x00\x00\x01\x00\x00\x00\x05Timer");
        assert!(open_picker("Date"));
        EVENTS.take();
    }

    #[test]
    fn accepts_the_kotlin_materials_and_rejects_unknown_styles() {
        let scene = fixture(include_str!(
            "../../../../liquid/src/test/resources/materials.hex"
        ));
        assert_eq!(scene.order, vec![1, 2, 3, 4, 5, 6, 7]);
        let large = &scene.nodes[&7].spec;
        assert_eq!(large.name, "ClearLarge");
        assert_eq!(large.initial, "6");
        for value in ["7", "-1", "06", ""] {
            assert!(
                Node::new(Spec {
                    id: 1,
                    kind: 25,
                    name: "Glass".into(),
                    initial: value.into(),
                    options: vec![],
                })
                .is_none()
            );
        }
    }

    #[test]
    fn date_wheel_clamps_and_publishes_one_iso_date() {
        let mut scene = fixture(include_str!(
            "../../../../liquid/src/test/resources/wheel.hex"
        ));
        EVENTS.take();
        assert!(!scene.tick(0., true));
        let date = scene.wheel_date(1).set_year(
            2025,
            DateValue::new(1900, 1, 1).unwrap(),
            DateValue::new(2100, 12, 31).unwrap(),
        );
        assert_eq!(date.to_string(), "2025-02-28");
        assert!(scene.tick(0., true));
        let event = EVENTS.take();
        assert_eq!(event.len(), 18);
        assert!(event.ends_with(b"2025-02-28"));
        assert!(!scene.tick(0., true));
        assert!(EVENTS.take().is_empty());
    }
    #[test]
    fn each_tap_is_delivered_once_after_the_frame_commits() {
        let s = Studio {
            custom: Some(example()),
            ..Default::default()
        };
        let mut ui = rune::Runtime::new(
            s,
            super::super::view,
            (390., 844.),
            rune::Env::new(false, 1.),
        );
        ui.poll = Some(Studio::poll);
        ui.frame(0.);
        for (index, key) in ["rd-1", "rd-3-2"].into_iter().enumerate() {
            let time = 0.1 + index as f64 * 0.1;
            let (x, y) = ui.find(key).unwrap();
            EVENTS.take();
            ui.touch(1, rune::TouchPhase::Started, x, y, time);
            ui.frame(1. / 60.);
            ui.touch(1, rune::TouchPhase::Ended, x, y, time + 0.03);
            assert!(EVENTS.take().is_empty());
            ui.frame(1. / 60.);
            let batch = EVENTS.take();
            let expected = if index == 0 { "true" } else { "2" };
            assert_eq!(batch.len(), 8 + expected.len());
            assert_eq!(&batch[8..], expected.as_bytes());
            ui.frame(1. / 60.);
            assert!(EVENTS.take().is_empty());
        }
    }
    #[test]
    fn slider_events_preserve_numeric_changes_without_replaying_the_release() {
        let mut scene = tuning();
        EVENTS.take();
        scene.nodes.get_mut(&1).unwrap().value = "0.500".into();
        scene.slider_event(1, 0.5);
        assert!(EVENTS.take().is_empty());
        let adjacent = f32::from_bits(0.5_f32.to_bits() + 1);
        scene.slider_event(1, adjacent);
        assert!(!EVENTS.take().is_empty());
        scene.slider_event(1, adjacent);
        assert!(EVENTS.take().is_empty());
        // Two taps on the same button must still reach Kotlin.
        scene.event(3, "");
        scene.event(3, "");
        assert_eq!(EVENTS.take().len(), 16);
    }

    #[test]
    fn live_sliders_emit_once_per_change_and_once_per_cancel_restore() {
        use rune::TouchPhase::{Cancelled, Ended, Moved, Started};

        for (id, offset, before, after) in [(1_i32, 116., "0.5", "1"), (2, 100., "0.25", "0.5")] {
            for cancel in [false, true] {
                let state = Studio {
                    custom: Some(tuning()),
                    ..Default::default()
                };
                let mut ui = rune::Runtime::new(
                    state,
                    super::super::view,
                    (390., 844.),
                    rune::Env::new(false, 1.),
                );
                ui.poll = Some(Studio::poll);
                ui.frame(0.);
                let (x, y) = ui.find(&format!("rd-{id}-thumb")).unwrap();
                EVENTS.take();
                ui.touch(1, Started, x, y, 0.1);
                ui.frame(1. / 60.);
                ui.touch(1, Moved, x + offset, y, 0.14);
                ui.frame(1. / 60.);
                let live = EVENTS.take();
                assert_eq!(live.len(), 8 + after.len());
                assert_eq!(&live[..4], &id.to_be_bytes());
                assert_eq!(&live[8..], after.as_bytes());
                ui.touch(
                    1,
                    if cancel { Cancelled } else { Ended },
                    x + offset,
                    y,
                    0.18,
                );
                ui.frame(1. / 60.);
                let terminal = EVENTS.take();
                if cancel {
                    assert_eq!(terminal.len(), 8 + before.len());
                    assert_eq!(&terminal[8..], before.as_bytes());
                } else {
                    assert!(terminal.is_empty(), "Duplicate slider event for {id}");
                }
                let expected = if cancel { before } else { after };
                assert_eq!(ui.state.scene().nodes[&id].value, expected);
                for _ in 0..65 {
                    ui.frame(1. / 60.);
                }
                assert!(
                    ui.state
                        .motion
                        .preview(&format!("rd-{id}"), false)
                        .is_none()
                );
                assert!(EVENTS.take().is_empty());
            }
        }
    }

    fn mixer() -> Vec<u8> {
        let s = include_str!("../../../../liquid/src/test/resources/mixer.hex").trim();
        (0..s.len())
            .step_by(2)
            .map(|i| u8::from_str_radix(&s[i..i + 2], 16).unwrap())
            .collect()
    }
    #[test]
    fn badges_can_appear_and_disappear_during_selection() {
        let mut first = places();
        first.tabs.select(1);
        first.event(3, 1);
        let mut replacement = places();
        let spec = &mut replacement.nodes.get_mut(&3).unwrap().spec;
        spec.kind = 28;
        spec.options = vec![
            "Places".to_owned(),
            "0".to_owned(),
            "Saved".to_owned(),
            "8".to_owned(),
        ];
        replacement.reconcile(&mut first);
        assert_eq!(replacement.tabs.selected(), 1);
        let mut third = places();
        third.reconcile(&mut replacement);
        assert_eq!(third.tabs.selected(), 1);
        assert_eq!(third.nodes[&3].value, "1");
    }

    #[test]
    fn floating_search_reports_edits_and_returns_to_tabs() {
        EVENTS.with_borrow_mut(Vec::clear);
        let mut s = places();
        s.search_mut(2).open();
        s.search_mut(2).editor.replace_text("海");
        assert!(s.tick(1. / 60., true));
        assert_eq!(s.nodes[&2].value, "海");
        let batch = EVENTS.with_borrow_mut(std::mem::take);
        assert_eq!(&batch[0..8], &[0, 0, 0, 2, 0, 0, 0, 3]);
        assert_eq!(&batch[8..], "海".as_bytes());
        let mut refreshed = places();
        refreshed.reconcile(&mut s);
        assert!(refreshed.search_mut(2).is_open());
        assert_eq!(refreshed.search_mut(2).editor.text, "海");
        refreshed.search_mut(2).close();
        assert!(refreshed.tick(1. / 60., true));
        assert_eq!(refreshed.nodes[&2].value, "");
        assert!(!refreshed.search_mut(2).mounted());
    }

    #[test]
    fn validates_before_replacing_scene() {
        let packet = mixer();
        for i in 0..packet.len() {
            assert!(Scene::parse(&packet[..i]).is_none());
        }
        let mut changed = packet.clone();
        for (i, v) in [(0, 255), (1, 0x80), (1, 12), (2, 17), (15, 0), (16, 200)] {
            changed[i] = v;
            assert!(Scene::parse(&changed).is_none(), "{i}");
            changed[i] = packet[i];
        }
        changed[1] = 3;
        assert!(Scene::parse(&changed).is_some());
        changed.push(1);
        assert!(Scene::parse(&changed).is_none());
        let mut old = packet;
        old[0] = 1;
        old.remove(2);
        assert_eq!(Scene::parse(&old).unwrap().order, vec![1, 2, 3]);
    }
    #[test]
    fn a_host_acknowledgment_allows_reset_to_the_original_value() {
        EVENTS.take();
        let mut original = example();
        let initial = original.nodes[&2].value.clone();
        original.slider_event(2, 0.63);
        let mut acknowledged = example();
        let node = acknowledged.nodes.get_mut(&2).unwrap();
        node.spec.initial = "0.63".into();
        node.value.clone_from(&node.spec.initial);
        acknowledged.reconcile(&mut original);
        let mut reset = example();
        reset.reconcile(&mut acknowledged);
        assert_eq!(reset.nodes[&2].value, initial);
        assert_eq!(&EVENTS.take()[8..], b"0.63");
    }
    #[test]
    fn native_values_survive_unrelated_recomposition_and_respect_replacements() {
        EVENTS.with_borrow_mut(Vec::clear);
        let mut starting = example();
        starting.slider_event(2, 0.63);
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
