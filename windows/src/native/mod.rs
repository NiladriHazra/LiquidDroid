//! Single-threaded Win32 message loop. Worker threads own no HWNDs or render state.
mod background;
pub(super) mod surfaces;
mod system;
use self::{background::Background, surfaces::*};
use crate::{model::*, optics, paint::Resources, ui, wallpaper};
use std::{
    fs,
    mem::size_of,
    path::{Path, PathBuf},
    sync::mpsc,
    thread,
    time::Instant,
};
use windows::{
    Win32::{
        System::WinRT::*,
        UI::{Input::KeyboardAndMouse::*, WindowsAndMessaging::*},
    },
    core::{PCWSTR, w},
};

const IDLE: usize = 1;
const ANIM: usize = 2;
const MOUSE_LEAVE: u32 = 0x02a3;
struct Apartment;
impl Drop for Apartment {
    fn drop(&mut self) {
        unsafe { RoUninitialize() }
    }
}
struct Host {
    win: Windows,
    model: Model,
    fonts: Resources,
    hits: [Vec<Hit>; 3],
    dirty: [bool; 3],
    focus: bool,
    drag: Option<Hit>,
    pointer: Option<usize>,
    fullscreen: bool,
    previous_focus:Option<(isize,u32)>,
    settings: PathBuf,
    saved: Prefs,
    background: Background,
    refraction: Option<mpsc::Receiver<Option<optics::Field>>>,
    painting: Option<mpsc::Receiver<Option<usize>>>,
    services: system::Services,
    shortcuts: mpsc::Receiver<Vec<(String, PathBuf)>>,
}
impl Host {
    fn read_backdrop(&mut self) {
        self.refraction = None;
        self.fonts.source(None, None);
        self.dirty = [true; 3];
        if self.win.screen.left!=0 || self.win.screen.top!=0{return;}
        let Some(path) = Background::source_path() else {
            return;
        };
        let (tx, rx) = mpsc::channel();
        self.refraction = Some(rx);
        let screen_width = unsafe { GetSystemMetrics(SM_CXSCREEN) } as f32;
        let screen_height = unsafe { GetSystemMetrics(SM_CYSCREEN) } as f32;
        let ratio = (2048. / screen_width).min(1600. / screen_height).min(1.);
        let w = (screen_width * ratio).round() as u32;
        let h = (screen_height * ratio).round() as u32;
        let points = screen_width / self.win.scale;
        thread::spawn(move || {
            let field = optics::photo(&path, w, h, 0.5)
                .ok()
                .map(|bg| optics::Field::new(&bg, points));
            let _ = tx.send(field);
        });
    }
    fn flush(&mut self) {
        if self.saved != self.model.prefs {
            if fs::write(&self.settings, self.model.prefs.encode()).is_ok() {
                self.saved = self.model.prefs;
            } else {
                self.model.notify("Could not save preferences");
                self.dirty[0] = true;
            }
        }
    }
    fn paint(&mut self) -> windows::core::Result<()> {
        for s in SURFACES {
            let i = s as usize;
            if !self.dirty[i] {
                continue;
            }
            self.dirty[i] = false;
            if self.fullscreen
                || (s==Surface::Bar&&!self.model.desktop())
                || (s == Surface::Pop && self.model.visible_panel().is_none())
                || (s == Surface::Dock && !self.model.dock_visible())
            {
                if s==Surface::Pop && let Some((ptr,id))=self.previous_focus.take() {
                    unsafe{
                        let old=windows::Win32::Foundation::HWND(ptr as _);
                        if id!=0 && system::identity(old)==id && GetForegroundWindow()==self.win.pop() && IsWindow(Some(old)).as_bool() && IsWindowVisible(old).as_bool(){
                            let _=SetForegroundWindow(old);
                        }
                    }
                }
                self.win.hide(i);
                self.hits[i].clear();
                continue;
            }
            let frame = ui::draw(
                &mut self.fonts,
                &self.model,
                s,
                self.win.scale,
                self.model.backdrop.is_some(),
            );
            self.win.present(
                s,
                self.model.bounds(s),
                &frame,
                s == Surface::Pop && self.focus,
            )?;
            self.hits[i] = frame.hits;
        }
        self.focus = false;
        Ok(())
    }
    fn refresh_panel(&mut self) {
        if matches!(self.model.panel, Some(Panel::Windows | Panel::Search)) {
            self.model.tasks = system::tasks();
            self.model.select(0);
        }
        if self.model.panel == Some(Panel::Center) {
            self.model.status.volume = system::audio(None, 0).ok();
            let _ = self.services.request.try_send(None);
        }
        self.focus = self.model.panel.is_some();
        if self.focus{
            let prev=unsafe{GetForegroundWindow()};
            if !prev.is_invalid()&&!self.win.handles.contains(&prev){self.previous_focus=Some((prev.0 as isize,system::identity(prev)));}
        }
    }
    fn apply(&mut self) {
        if self.painting.is_some() {
            return;
        }
        let idx = self.model.prefs.wallpaper;
        let file = self.background.image(idx);
        let (tx, rx) = mpsc::channel();
        self.painting = Some(rx);
        self.model.notify("Preparing wallpaper…");
        thread::spawn(move || {
            let temp = file.with_extension("new.png");
            let ok = file.is_file()
                || (wallpaper::render(idx, 2560, 1600).save_png(&temp).is_ok()
                    && fs::rename(temp, file).is_ok());
            let _ = tx.send(ok.then_some(idx));
        });
    }
    fn tick(&mut self) {
        self.fullscreen_check();
        if let Some(rx) = &self.refraction
            && let Ok(field) = rx.try_recv()
        {
            self.refraction = None;
            let screen = unsafe {
                (
                    GetSystemMetrics(SM_CXSCREEN) as f32 / self.win.scale,
                    GetSystemMetrics(SM_CYSCREEN) as f32 / self.win.scale,
                )
            };
            self.fonts.source(field, Some(screen));
            self.dirty = [true; 3];
        }
        let m = &mut self.model;
        let old = (
            m.status.clock.clone(),
            m.status.active.clone(),
            m.status.battery,
        );
        system::refresh(&mut m.status);
        if old.0 != m.status.clock || old.1 != m.status.active || old.2 != m.status.battery {
            self.dirty[0] = true;
        }
        if old.0 != m.status.clock {
            self.dirty[1] = true;
        }
        if !m.note.is_empty() && m.notice().is_empty() {
            m.note.clear();
            self.dirty[0] = true;self.dirty[1]=true;
        }
        if let Ok(apps) = self.shortcuts.try_recv() {
            m.apps = apps;
            self.dirty[2] = true;
        }
        if m.panel == Some(Panel::Center) {
            if self.drag.is_none() {
                let audio = system::audio(None, 0).ok();
                if m.status.volume != audio {
                    m.status.volume = audio;
                    self.dirty[2] = true;
                }
            }
            let _ = self.services.request.try_send(None);
        }
        while let Ok((media, network, refused)) = self.services.replies.try_recv() {
            if refused {
                m.notify("Player unavailable");
                self.dirty[0] = true;
            }
            if m.status.media != media || m.status.network != network {
                m.status.media = media;
                m.status.network = network;
                self.dirty[2] = true;
            }
        }
        if let Some(rx) = &self.painting
            && let Ok(index) = rx.try_recv()
        {
            self.painting = None;
            if index.is_some_and(|i| self.background.apply(i)) {
                m.backdrop = index;
                m.can_restore = true;
                m.notify("Wallpaper applied until exit");
                self.read_backdrop();
            } else {
                m.notify("Choose a static Windows picture first");
            }
            self.dirty = [true; 3];
        }
    }
    fn action(&mut self, a: Action, pct: u8) -> bool {
        use Action::*;
        let before = self.model.panel;
        let old_mode=self.model.prefs.mode;
        if let Launch(app) = a {
            self.model.bounce = Some((app, self.model.time));
            self.model.aim(None);
        }
        let mut close = false;
        if let Some(cmd) = self.model.act(a, pct) {
            let ok = match cmd {
                Exit => return false,
                Apply => {
                    self.apply();
                    true
                }
                Restore => {
                    let ok = self.background.restore();
                    self.model.can_restore = self.background.pending();
                    if ok {
                        self.model.backdrop = None;
                        self.model.notify("Restored original picture");
                        self.read_backdrop();
                    }
                    ok
                }
                Mute | Volume => {
                    self.model.status.volume = system::audio(Some(cmd), pct).ok();
                    self.model.status.volume.is_some()
                }
                Player(op) => self.services.request.try_send(Some(op)).is_ok(),
                Window(i, op) => {
                    let ok = self
                        .model
                        .tasks
                        .get(i)
                        .is_some_and(|t| system::control(t, op));
                    close = ok;
                    ok
                }
                System(uri) => {
                    close = true;
                    system::execute(Path::new(uri))
                }
                Launch(app) => {
                    close = true;
                    system::launch(app)
                }
                Shortcut(i) => {
                    close = true;
                    self.model
                        .apps
                        .get(i)
                        .is_some_and(|(_, p)| system::execute(p))
                }
                _ => false,
            };
            if !ok {
                self.model.notify("Action unavailable in Windows");
            }
        }
        if self.model.prefs.mode!=old_mode{
            self.relayout(true);
        }
        if close {
            self.previous_focus=None;
            self.model.open(None);
        }
        if before != self.model.panel {
            self.refresh_panel();
        }
        if self.model.prefs.reduce || !self.model.prefs.zoom {
            self.model.aim(None);
        }
        if self.drag.is_none() {
            self.flush();
        }
        self.dirty = [true; 3];
        true
    }
    fn cancel_pointer(&mut self) {
        self.drag=None;self.model.cancel_input();self.pointer=None;
        unsafe{if self.win.handles.contains(&GetCapture()){let _=ReleaseCapture();}}
        self.flush();
        self.dirty=[true;3];
    }
    fn fullscreen_check(&mut self){
        let full=system::covers_screen(self.win.screen);
        if full!=self.fullscreen{
            self.fullscreen=full;
            if full {self.model.open(None);self.model.settle();self.cancel_pointer();}
            self.dirty=[true;3];
        }
    }
    fn relayout(&mut self,force:bool) {
        let previous=(self.model.w,self.model.h,self.win.scale,self.win.origin,self.win.screen);
        match self.win.layout(self.model.desktop()) {
            Ok((w,h))=>{self.model.w=w;self.model.h=h;}
            Err(_)=>{
                self.model.prefs.mode=Experience::Windows;
                if let Ok((w,h))=self.win.layout(false){self.model.w=w;self.model.h=h;}
                self.model.notify("Desktop unavailable. Quick tools active.");
            }
        }
        if force || previous!=(self.model.w,self.model.h,self.win.scale,self.win.origin,self.win.screen) {
            self.cancel_pointer();
            self.read_backdrop();
            self.fullscreen_check();
        }
        self.dirty=[true;3];
    }
    fn mouse(&mut self,msg:&MSG,i:usize)->bool{
        let x=(msg.lParam.0 as i16)as f32/self.win.scale;
        let y=((msg.lParam.0>>16)as i16)as f32/self.win.scale;
        let surface=SURFACES[i];
        if msg.message==MOUSE_LEAVE{
            if self.pointer==Some(i){
                self.pointer=None;self.model.hover=None;self.dirty[i]=true;self.model.aim(None);
            }
            return true;
        }
        if self.pointer!=Some(i){
            if let Some(prev)=self.pointer{self.dirty[prev]=true;}
            self.pointer=Some(i);
            let mut tracker=TRACKMOUSEEVENT{cbSize:size_of::<TRACKMOUSEEVENT>()as u32,dwFlags:TME_LEAVE,hwndTrack:msg.hwnd,dwHoverTime:0};
            unsafe{let _=TrackMouseEvent(&raw mut tracker);}
        }
        let target=hit(&self.hits[i],x,y);
        let action=target.map(|(_,a)|a);
        if self.model.hover!=action{self.model.hover=action;self.dirty[i]=true;}
        self.model.aim((i==1).then_some((x,y)));
        if msg.message==WM_LBUTTONUP{
            let slide=self.drag.take();
            let release=self.model.release(surface,action);
            unsafe{let _=ReleaseCapture();}
            self.dirty[i]=true;
            if let Some((r,a))=slide{return self.action(a,r.percent(x));}
            if let Some(a)=release{return self.action(a,0);}
            self.flush();return true;
        }
        if let Some((r,cmd))=self.drag {
            if unsafe{GetCapture()}!=msg.hwnd{self.cancel_pointer();}
            else{return self.action(cmd,r.percent(x));}
        }
        if msg.message==WM_LBUTTONDOWN && let Some((r,cmd))=target {
            self.model.press(surface,(r,cmd));self.model.motion.spot=(x,y);self.dirty[i]=true;
            unsafe{let _=SetCapture(msg.hwnd);}
            if matches!(cmd,Action::Tint|Action::Volume){
                self.drag=target;
                return self.action(cmd,r.percent(x));
            }
        }
        true
    }
    fn key(&mut self,key:u16)->bool{
        if self.model.panel.is_none(){return true;}
        self.dirty[2]=true;
        let list=matches!(self.model.panel,Some(Panel::Search|Panel::Windows));
        match VIRTUAL_KEY(key){
            VK_ESCAPE=>return self.action(Action::Dismiss,0),
            VK_TAB=>self.model.focus_step(&self.hits[2],unsafe{GetKeyState(VK_SHIFT.0 as i32)<0}),
            VK_UP|VK_DOWN if !list=>self.model.focus_step(&self.hits[2],key==VK_UP.0),
            VK_LEFT|VK_RIGHT=>{
                if let Some((a,v))=self.model.adjust(if key==VK_LEFT.0{-1}else{1}){return self.action(a,v);}
            }
            VK_UP|VK_DOWN|VK_NEXT|VK_PRIOR=>{
                self.model.motion.focus=None;
                self.model.select(match VIRTUAL_KEY(key){VK_UP=>-1,VK_DOWN=>1,VK_NEXT=>ROWS as i32,_=>-(ROWS as i32)});
            }
            VK_RETURN|VK_SPACE if key!=VK_SPACE.0 || !list=>{
                if let Some(a)=self.model.focused() && !matches!(a,Action::Volume|Action::Tint){return self.action(a,0);}
            }
            _=>()
        }
        true
    }
    fn pump(&mut self) -> windows::core::Result<()> {
        let start = Instant::now();
        let bar = self.win.handles[0];
        self.model.motion.dock=rune_motion::SpringTrack::at_rest(0.);
        self.model.show_dock(true);
        let mut fast = self.model.moving();
        let mut msg = MSG::default();
        self.fullscreen_check();
        self.paint()?;
        // All HWNDs and COM objects used here belong to this STA.
        unsafe {
            if SetTimer(Some(bar), IDLE, 1000, None) == 0 || (fast && SetTimer(Some(bar),ANIM,16,None)==0) {
                return Err(windows::core::Error::from_thread());
            }
            loop {
                let ok = GetMessageW(&mut msg, None, 0, 0).0;
                if ok == 0 {
                    break;
                }
                if ok < 0 {
                    return Err(windows::core::Error::from_thread());
                }
                self.model.time = start.elapsed().as_secs_f64();
                let index = self.win.handles.iter().position(|h| *h == msg.hwnd);
                let mut keep = true;
                match msg.message {
                    QUIT if index.is_some() => break,
                    WM_HOTKEY if msg.hwnd == bar => match msg.wParam.0 {
                        1 if !self.fullscreen => keep = self.action(Action::Open(Panel::Search), 0),
                        2 => break,
                        3 => {
                            self.model.show_dock(self.model.motion.dock.target()==0.);
                            self.dirty[1] = true;
                        }
                        4=>{self.win.select_pointer_screen();self.relayout(true);}
                        5 if !self.fullscreen=>keep=self.action(Action::Open(if self.model.desktop(){Panel::Settings}else{Panel::Quick}),0),
                        _ => (),
                    },
                    WM_TIMER if msg.hwnd == bar && msg.wParam.0 == IDLE => self.tick(),
                    WM_TIMER if msg.hwnd == bar && msg.wParam.0 == ANIM => {
                        self.dirty[1]=true;
                        if self.model.pop_moving()||self.model.motion.exit.is_some(){self.dirty[2]=true;}
                        if self.model.motion.contact.is_some_and(|(s,_)|s==Surface::Bar){self.dirty[0]=true;}
                    }
                    WM_MOUSEMOVE | MOUSE_LEAVE | WM_LBUTTONDOWN | WM_LBUTTONUP
                        if index.is_some() =>
                    {
                        keep = self.mouse(&msg, index.unwrap())
                    }
                    WM_MOUSEWHEEL if msg.hwnd == self.win.pop() => {
                        self.model.select(if (msg.wParam.0 >> 16) as i16 > 0 {
                            -1
                        } else {
                            1
                        });
                        self.dirty[2] = true;
                    }
                    WM_KEYDOWN if msg.hwnd == self.win.pop() => {
                        keep = self.key(msg.wParam.0 as u16);
                        let _ = TranslateMessage(&msg);
                    }
                    WM_CHAR if msg.hwnd == self.win.pop() => {
                        if let Some(c) = char::from_u32(msg.wParam.0 as u32) {
                            self.model.type_char(c);
                            self.dirty[2] = true;
                        }
                    }
                    DISMISS
                        if msg.hwnd == self.win.pop()
                            && GetForegroundWindow() != self.win.pop() =>
                    {
                        self.cancel_pointer();
                        self.model.open(None);
                        self.dirty = [true; 3];
                    }
                    PICTURE_CHANGED if msg.hwnd == bar => self.read_backdrop(),
                    LOST if index.is_some() && self.model.motion.held.is_some() && GetCapture()!=msg.hwnd=>self.cancel_pointer(),
                    EXPLORER if msg.hwnd==bar=>{self.win.reattach();self.relayout(true);}
                    ACCESS if msg.hwnd==bar=>{
                        self.model.sync_access(system::accessibility());
                        self.dirty=[true;3];
                    }
                    POSITION if index.is_some()=>self.relayout(false),
                    FULLSCREEN if msg.hwnd==bar=>self.fullscreen_check(),
                    _ => {
                        let _ = TranslateMessage(&msg);
                        DispatchMessageW(&msg);
                    }
                }
                if !keep {
                    break;
                }
                let animate = self.model.moving() && !self.fullscreen;
                if animate != fast {
                    if animate {
                        SetTimer(Some(bar), ANIM, 16, None);
                    } else {
                        let _ = KillTimer(Some(bar), ANIM);
                        self.model.motion.exit=None;
                        self.dirty=[true;3];
                    }
                    fast = animate;
                }
                self.paint()?;
            }
        }
        self.flush();
        Ok(())
    }
}

pub fn run() -> Result<(), String> {
    unsafe {
        RoInitialize(RO_INIT_SINGLETHREADED).map_err(|e| e.to_string())?;
    }
    let _apartment = Apartment;
    if unsafe { FindWindowW(w!("LiquidDroid.Desktop.Surface.v1"), PCWSTR::null()) }.is_ok() {
        return Err("LiquidDroid is already running".into());
    }
    let dir = system::data_dir()?;
    let settings = dir.join("preferences.txt");
    let mut saved = fs::read_to_string(&settings)
        .map(|s| Prefs::parse(&s))
        .unwrap_or_default();
    let fonts = Resources::load()?;
    let mut win = Windows::new().map_err(|e| e.to_string())?;
    let (width,height)=win.layout(saved.mode==Experience::Desktop).or_else(|_|{
        saved.mode=Experience::Windows;win.layout(false)
    }).map_err(|e|e.to_string())?;
    let mut model = Model::new(width, height, saved);
    model.sync_access(system::accessibility());
    let background = Background::new(&dir);
    model.can_restore = background.pending();
    model.tasks = system::tasks();
    system::refresh(&mut model.status);
    if model.can_restore {
        model.open(Some(Panel::Wallpaper));
        model.notify("Previous session • restore your picture");
    }
    let bar = win.handles[0];
    for (id, vk) in [(1, VK_SPACE), (2, VK_Q), (3, VK_D),(4,VK_M),(5,VK_G)] {
        if unsafe {
            RegisterHotKey(
                Some(bar),
                id,
                MOD_CONTROL | MOD_ALT | MOD_NOREPEAT,
                vk.0 as u32,
            )
        }
        .is_err()
        {
            model.notify("Shortcut in use • open the menu instead");
        }
    }
    let mut host = Host {
        win,
        model,
        fonts,
        hits: Default::default(),
        dirty: [true; 3],
        focus: false,
        drag: None,
        pointer: None,
        fullscreen: false,
        previous_focus:None,
        settings,
        saved,
        background,
        refraction: None,
        painting: None,
        services: system::services(),
        shortcuts: system::shortcuts(),
    };
    host.read_backdrop();
    let result = host.pump().map_err(|e| e.to_string());
    unsafe {
        for id in 1..=5 {
            let _ = UnregisterHotKey(Some(bar), id);
        }
    }
    result
}
