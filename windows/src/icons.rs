//! Small original line symbols and launcher illustrations, in a 24-unit grid.
use crate::{model::*, paint::*};
use tiny_skia::PathBuilder;

#[derive(Clone, Copy)]
pub enum Mark {
    Drop,
    Glass,
    Tune,
    Wifi,
    Bluetooth,
    Moon,
    Sun,
    Audio,
    Mute,
    Screen,
    Gear,
    Folder,
    Plus,
    Minus,
    Close,
    Right,
    Left,
    Check,
    Up,
    Down,
    Play,
    Pause,
    Prev,
    Next,
    Note,
    Power,
    Grid,
    Battery,
    Windows,
    Trash,
    Star,
    Keyboard,
    Terminal,
    Picture,
}
impl Canvas<'_> {
    pub fn mark(&mut self, k: Mark, cx: f32, cy: f32, d: f32, c: Ink) {
        use Mark::*;
        let s = d / 24.;
        let x = cx - d * 0.5;
        let y = cy - d * 0.5;
        let l = |p: &mut Self, pts: &[(f32, f32)]| {
            let mut b = PathBuilder::new();
            b.move_to(x + s * pts[0].0, y + s * pts[0].1);
            for &(a, t) in &pts[1..] {
                b.line_to(x + s * a, y + s * t);
            }
            p.stroke(&b.finish().unwrap(), 2.05 * s, c);
        };
        let box_at = |a: f32, b: f32, w: f32, h: f32| area(x + a * s, y + b * s, w * s, h * s);
        let ring = |p: &mut Self, a: f32, b: f32, r: f32| {
            p.rim(box_at(a - r, b - r, 2. * r, 2. * r), r * s, 2. * s, c)
        };
        let poly = |p: &mut Self, pts: &[(f32, f32)]| {
            let mut path = PathBuilder::new();
            for (i, &(a, b)) in pts.iter().enumerate() {
                if i == 0 {
                    path.move_to(x + a * s, y + b * s);
                } else {
                    path.line_to(x + a * s, y + b * s);
                }
            }
            path.close();
            p.path(&path.finish().unwrap(), c);
        };
        let arc = |p: &mut Self, a: f32, b: f32, r: f32, start: f32, end: f32| {
            let mut pts = [(0., 0.); 21];
            for (i, pt) in pts.iter_mut().enumerate() {
                let t = start + (end - start) * i as f32 / 20.;
                *pt = (a + t.cos() * r, b + t.sin() * r);
            }
            l(p, &pts);
        };
        match k {
            Drop => {
                let mut b = PathBuilder::new();
                b.move_to(cx, y + s);
                b.cubic_to(
                    x + 14. * s,
                    y + 6. * s,
                    x + 21. * s,
                    y + 10. * s,
                    x + 21. * s,
                    y + 15. * s,
                );
                b.cubic_to(
                    x + 21. * s,
                    y + 26. * s,
                    x + 3. * s,
                    y + 26. * s,
                    x + 3. * s,
                    y + 15. * s,
                );
                b.cubic_to(x + 3. * s, y + 10. * s, x + 10. * s, y + 6. * s, cx, y + s);
                b.close();
                self.path(&b.finish().unwrap(), c);
                self.dot(cx + 2.8 * s, cy + 4. * s, 2.3 * s, (0x569eff, 255));
            }
            Glass => {
                ring(self, 10., 10., 7.6);
                l(self, &[(16., 16.), (22., 22.)]);
            }
            Tune => {
                for (t, a) in [(6.6, 8.), (17.4, 16.)] {
                    self.rim(box_at(1.6, t - 3.6, 20.8, 7.2), 4. * s, 1.8 * s, c);
                    self.dot(x + a * s, y + t * s, 2.2 * s, c);
                }
            }
            Wifi => {
                for r in [6., 11., 16.] {
                    arc(self, 12., 21., r, 3.97, 5.46);
                }
                self.dot(cx, y + 20. * s, 1.9 * s, c);
            }
            Bluetooth => l(
                self,
                &[
                    (5., 6.),
                    (18., 17.),
                    (11., 22.),
                    (11., 2.),
                    (18., 7.),
                    (5., 18.),
                ],
            ),
            Moon => {
                let mut b = PathBuilder::new();
                b.move_to(x + 12. * s, y + 2. * s);
                b.cubic_to(
                    x - 2. * s,
                    y + 3. * s,
                    x,
                    y + 22. * s,
                    x + 13. * s,
                    y + 22. * s,
                );
                b.quad_to(x + 20. * s, y + 22. * s, x + 22. * s, y + 14. * s);
                b.cubic_to(
                    x + 14. * s,
                    y + 18. * s,
                    x + 7. * s,
                    y + 10. * s,
                    x + 12. * s,
                    y + 2. * s,
                );
                self.path(&b.finish().unwrap(), c);
            }
            Sun | Gear => {
                ring(self, 12., 12., if matches!(k, Gear) { 7.5 } else { 4.4 });
                if matches!(k, Gear) {
                    ring(self, 12., 12., 3.);
                }
                for n in 0..8 {
                    let (a, b) = (n as f32 * std::f32::consts::FRAC_PI_4).sin_cos();
                    l(
                        self,
                        &[
                            (12. + a * 8., 12. + b * 8.),
                            (12. + a * 10.5, 12. + b * 10.5),
                        ],
                    );
                }
            }
            Audio | Mute => {
                poly(
                    self,
                    &[
                        (1., 9.),
                        (5., 9.),
                        (11., 4.),
                        (11., 20.),
                        (5., 15.),
                        (1., 15.),
                    ],
                );
                if matches!(k, Audio) {
                    for r in [6., 10.] {
                        arc(self, 11., 12., r, -0.7, 0.7);
                    }
                } else {
                    l(self, &[(15., 9.), (21., 15.)]);
                    l(self, &[(15., 15.), (21., 9.)]);
                }
            }
            Screen => {
                self.rim(box_at(2., 4., 20., 13.), 2. * s, 1.9 * s, c);
                l(self, &[(8., 21.), (16., 21.)]);
                l(self, &[(12., 17.), (12., 21.)]);
            }
            Folder => {
                l(
                    self,
                    &[
                        (2., 18.),
                        (2., 5.),
                        (9., 5.),
                        (12., 8.),
                        (22., 8.),
                        (22., 19.),
                        (2., 19.),
                    ],
                );
            }
            Plus | Minus => {
                l(self, &[(5., 12.), (19., 12.)]);
                if matches!(k, Plus) {
                    l(self, &[(12., 5.), (12., 19.)]);
                }
            }
            Close => {
                l(self, &[(5., 5.), (19., 19.)]);
                l(self, &[(5., 19.), (19., 5.)]);
            }
            Right => l(self, &[(9., 5.), (16., 12.), (9., 19.)]),
            Left => l(self, &[(15., 5.), (8., 12.), (15., 19.)]),
            Check => l(self, &[(4., 12.), (10., 18.), (20., 6.)]),
            Up => l(self, &[(5., 15.), (12., 8.), (19., 15.)]),
            Down => l(self, &[(5., 9.), (12., 16.), (19., 9.)]),
            Play => poly(self, &[(6., 2.), (22., 12.), (6., 22.)]),
            Pause => {
                for a in [5., 14.] {
                    self.rect(box_at(a, 3., 5., 18.), s, c);
                }
            }
            Prev | Next => {
                for a in [2., 12.] {
                    let b = if matches!(k, Next) { a + 10. } else { a };
                    let u = 2. * a + 10. - b;
                    poly(self, &[(u, 4.), (b, 12.), (u, 20.)]);
                }
            }
            Note => {
                l(self, &[(7., 17.), (7., 6.), (19., 3.), (19., 15.)]);
                self.dot(x + 4.8 * s, y + 17.7 * s, 3.3 * s, c);
                self.dot(x + 16.8 * s, y + 15.4 * s, 3.3 * s, c);
            }
            Power => {
                arc(self, 12., 13., 9., -1., 4.14);
                l(self, &[(12., 2.), (12., 12.)]);
            }
            Grid => {
                for a in [3., 13.] {
                    for b in [3., 13.] {
                        self.rect(box_at(a, b, 8., 8.), 2. * s, c);
                    }
                }
            }
            Battery => {
                self.rim(box_at(1., 6., 19., 12.), 3. * s, 1.5 * s, c);
                l(self, &[(23., 10.), (23., 14.)]);
            }
            Windows => {
                self.rim(box_at(2., 7., 15., 14.), 2. * s, 2. * s, c);
                l(self, &[(7., 3.), (22., 3.), (22., 16.)]);
            }
            Trash => {
                l(self, &[(4., 6.), (20., 6.)]);
                l(self, &[(6., 7.), (7., 21.), (17., 21.), (18., 7.)]);
                l(self, &[(10., 3.), (14., 3.)]);
            }
            Star => {
                poly(
                    self,
                    &[
                        (12., 0.),
                        (15., 9.),
                        (24., 12.),
                        (15., 15.),
                        (12., 24.),
                        (9., 15.),
                        (0., 12.),
                        (9., 9.),
                    ],
                );
            }
            Keyboard => {
                self.rim(box_at(1., 5., 22., 14.), 2. * s, 1.8 * s, c);
                for n in 0..4 {
                    for m in 0..2 {
                        self.dot(
                            x + s * (5.5 + n as f32 * 4.3),
                            y + s * (9. + m as f32 * 3.),
                            s,
                            c,
                        )
                    }
                }
                l(self, &[(8., 15.5), (16., 15.5)]);
            }
            Terminal => {
                l(self, &[(3., 6.), (10., 12.), (3., 18.)]);
                l(self, &[(12., 18.), (21., 18.)]);
            }
            Picture => {
                self.rim(box_at(2., 3., 20., 18.), 3. * s, 1.8 * s, c);
                l(
                    self,
                    &[(3., 18.), (10., 11.), (14., 15.), (17., 12.), (21., 16.)],
                );
                self.dot(x + 16. * s, y + 8. * s, 2. * s, c);
            }
        }
    }

    pub fn draw_icon(&mut self, app: App, r: Area, status: &Status) {
        use App::*;
        let d = r.w;
        let s = d / 52.;
        let cx = r.x + d / 2.;
        let cy = r.y + d / 2.;
        let b = |x: f32, y: f32, w: f32, h: f32| area(r.x + x * s, r.y + y * s, w * s, h * s);
        let (top, bot) = match app {
            Files => (0x53ccff, 0x0650e2),
            Search => (0x8460fe, 0x301190),
            Web => (0x60f0eb, 0x0658eb),
            Mail => (0x42b9ff, 0x1845ed),
            Calendar => (0xffffff, 0xeaf1ff),
            Notes => (0xffffff, 0xfff8e4),
            Paint => (0xffffff, 0xe9ecff),
            Calculator => (0x596073, 0x171f30),
            Terminal => (0x3a465e, 0x080c18),
            Settings => (0xc1cede, 0x5f6e83),
            Bin => (0xeffaff, 0x9bb9d5),
        };
        self.rect(b(0., 2.0, 52., 52.), 13. * s, alpha(BLACK, 32));
        self.rect(b(0., 1.0, 52., 52.), 13. * s, alpha(BLACK, 38));
        self.gradient(r, 13. * s, &[(top, 255), (bot, 255)], 0.14);
        match app {
            Files => {
                // Separate the tab, two loose sheets, and the bowed front lip.
                let mut tab = PathBuilder::new();
                let x = |u: f32| r.x + u * s;
                let y = |v: f32| r.y + v * s;
                tab.move_to(x(5.), y(33.));
                tab.line_to(x(5.), y(14.));
                tab.quad_to(x(5.), y(10.), x(10.), y(10.));
                tab.line_to(x(19.), y(10.));
                tab.cubic_to(x(25.), y(10.), x(22.), y(15.), x(30.), y(15.));
                tab.line_to(x(42.), y(15.));
                tab.quad_to(x(47.), y(15.), x(47.), y(20.));
                tab.line_to(x(47.), y(33.));
                tab.close();
                self.gradient_path(
                    &tab.finish().unwrap(),
                    b(5., 10., 42., 23.),
                    &[(0xffdf62, 255), (0xff9d07, 255), (0xc06913, 255)],
                    0.12,
                );
                self.rect(b(9., 16., 18., 12.), 2.5 * s, (0xd3ecff, 255));
                self.rect(b(8., 18., 36., 17.), 2.5 * s, WHITE);
                self.rect(b(5., 23., 42., 21.), 5. * s, (0x071888, 90));
                self.gradient(
                    b(4.5, 21., 43., 21.),
                    4.8 * s,
                    &[(0xfffca4, 255), (0xffd23c, 255), (0xffa70e, 255)],
                    0.08,
                );
                self.rim(b(5., 21.3, 42., 20.), 4.4 * s, 0.85 * s, (0xfff2a8, 155));
                self.rect(b(20., 25., 12., 3.), 1.5 * s, (0xffa209, 255));
                self.rect(b(20., 27., 12., 1.), 0.5 * s, (0xfff7af, 180));
            }
            Search => {
                self.gradient(
                    b(6., 8., 32., 32.),
                    16. * s,
                    &[(0x180870, 140), (0x2e0870, 240)],
                    0.,
                );
                self.line(
                    &[(cx + 5. * s, cy + 5. * s), (cx + 16. * s, cy + 16. * s)],
                    6. * s,
                    (0x270778, 160),
                );
                self.line(
                    &[(cx + 6. * s, cy + 4. * s), (cx + 16. * s, cy + 14. * s)],
                    5. * s,
                    WHITE,
                );
                self.gradient(
                    b(6., 6., 32., 32.),
                    16. * s,
                    &[(0x9dffff, 255), (0x567cff, 255), (0xbd74ff, 255)],
                    0.34,
                );
                self.rim(b(7., 7., 30., 30.), 15. * s, 2.6 * s, WHITE);
                self.mark(Mark::Star, cx - 4. * s, cy - 4. * s, 17. * s, WHITE);
                self.dot(cx + 2. * s, cy - 11. * s, 1.5 * s, WHITE);
            }
            Web => {
                // Thin illuminated meridians over an ocean gradient.
                self.gradient(
                    b(6., 7., 40., 40.),
                    20. * s,
                    &[(0x057cc4, 255), (0x1c36bc, 255)],
                    0.,
                );
                self.gradient(
                    b(6., 5., 40., 40.),
                    20. * s,
                    &[(0x7effff, 255), (0x01b7f7, 255), (0x174ded, 255)],
                    0.35,
                );
                self.rim(b(6., 5., 40., 40.), 20. * s, 2.1 * s, WHITE);
                for n in [-1., 1.] {
                    let mut meridian = PathBuilder::new();
                    meridian.move_to(cx, cy - 21. * s);
                    meridian.cubic_to(
                        cx + 15. * n * s,
                        cy - 17. * s,
                        cx + 15. * n * s,
                        cy + 15. * s,
                        cx,
                        cy + 19. * s,
                    );
                    self.stroke(&meridian.finish().unwrap(), 1.9 * s, alpha(WHITE, 232));
                }
                for j in [-1., 0., 1.] {
                    let half = if j == 0. { 19.5 } else { 17. };
                    self.line(
                        &[
                            (cx - half * s, cy + (j * 9. - 1.) * s),
                            (cx + half * s, cy + (j * 9. - 1.) * s),
                        ],
                        1.8 * s,
                        alpha(WHITE, 225),
                    );
                }
                self.dot(cx + 11. * s, cy + 9. * s, 8. * s, (0x1243c7, 175));
                self.gradient(
                    b(29., 26., 16., 16.),
                    8. * s,
                    &[(0xff7954, 255), (0xff184e, 255)],
                    0.3,
                );
                self.line(
                    &[(cx + 8. * s, cy + 11. * s), (cx + 14. * s, cy + 5. * s)],
                    1.8 * s,
                    WHITE,
                );
                self.line(
                    &[
                        (cx + 8. * s, cy + 5. * s),
                        (cx + 14. * s, cy + 5. * s),
                        (cx + 14. * s, cy + 11. * s),
                    ],
                    1.8 * s,
                    WHITE,
                );
            }
            Mail => {
                self.rect(b(5., 15., 42., 28.), 5. * s, (0x1043ba, 160));
                self.gradient(
                    b(5., 12., 42., 28.),
                    5. * s,
                    &[(0xa5dfff, 255), WHITE, (0xd4ecff, 255)],
                    0.2,
                );
                let mut fold = PathBuilder::new();
                fold.move_to(cx - 19. * s, cy + 12. * s);
                fold.line_to(cx, cy - 2. * s);
                fold.line_to(cx + 19. * s, cy + 12. * s);
                fold.line_to(cx + 16. * s, cy + 14. * s);
                fold.line_to(cx - 16. * s, cy + 14. * s);
                fold.close();
                self.gradient_path(
                    &fold.finish().unwrap(),
                    b(7., 24., 38., 16.),
                    &[(0x97c3ed, 255), WHITE],
                    0.,
                );
                let flap = [
                    (cx - 19. * s, cy - 11. * s),
                    (cx, cy + 3. * s),
                    (cx + 19. * s, cy - 11. * s),
                ];
                self.line(&flap, 3.5 * s, (0x2582eb, 225));
                let mut face = PathBuilder::new();
                face.move_to(cx - 19. * s, cy - 12. * s);
                face.line_to(cx, cy + 1. * s);
                face.line_to(cx + 19. * s, cy - 12. * s);
                face.close();
                self.path(&face.finish().unwrap(), WHITE);
            }
            Calendar => {
                self.center(
                    cx,
                    r.y + 11. * s,
                    &status.weekday,
                    9.4 * s,
                    true,
                    (0xf0364b, 255),
                );
                self.center(
                    cx,
                    r.y + 32. * s,
                    &status.day,
                    29. * s,
                    false,
                    (0x14203a, 255),
                );
            }
            Notes => {
                self.gradient(
                    b(0., 0., 52., 19.),
                    11. * s,
                    &[(0xffdb43, 255), (0xffac0c, 255)],
                    0.,
                );
                self.rect(b(0., 10., 52., 6.), 0., (0xffb827, 255));
                self.rect(b(0., 16., 52., 5.), 0., WHITE);
                for i in [23., 31., 39.] {
                    self.rect(b(6., i, 40., 1.1), 0.5 * s, (0xb5c1ce, 255));
                }
                self.rect(b(14., 17., 1., 32.), 0.5 * s, (0xff7d7d, 150));
            }
            Paint => {
                // Painter's color wheel and a diagonal brush with a metal ferrule.
                for (i, c) in [
                    0xff4a48, 0xff9700, 0xffc400, 0x35c669, 0x11cdbf, 0x189bff, 0x5558ef, 0x9b41f6,
                    0xee3b9f,
                ]
                .iter()
                .enumerate()
                {
                    let angle = i as f32 * 0.57 - 0.33;
                    let (a, t) = angle.sin_cos();
                    let x = cx - 2. * s - 15. * s * a;
                    let y = cy - 2. * s - 15. * s * t;
                    self.dot(x, y + 0.8 * s, 4. * s, (0x391d63, 64));
                    self.dot(x, y, 4. * s, (*c, 255));
                    self.dot(x - 1.1 * s, y - 1.4 * s, s, alpha(WHITE, 113));
                }
                let brush = |u: f32, v: f32| (r.x + u * s, r.y + v * s);
                self.line(
                    &[brush(21., 33.), brush(41., 10.)],
                    5.3 * s,
                    alpha(BLACK, 53),
                );
                self.line(&[brush(20., 32.), brush(40., 9.)], 4.3 * s, (0xc84f12, 255));
                self.line(&[brush(25., 25.), brush(39., 9.)], 1.6 * s, (0xffae56, 255));
                self.line(
                    &[brush(20., 32.), brush(26., 25.)],
                    5.5 * s,
                    (0x496184, 255),
                );
                self.line(
                    &[brush(19., 31.), brush(25., 24.)],
                    2.1 * s,
                    (0xcbd3ea, 255),
                );
                self.gradient(
                    b(12., 30., 11., 11.),
                    5.5 * s,
                    &[(0x465774, 255), (0x111431, 255)],
                    0.3,
                );
                self.line(
                    &[brush(12., 41.), brush(18., 37.)],
                    3.7 * s,
                    (0x171837, 255),
                );
            }
            Calculator => {
                self.gradient(
                    b(6., 6., 40., 11.),
                    3. * s,
                    &[(0x101729, 255), (0x252c3f, 255)],
                    0.,
                );
                self.rim(b(36., 8.5, 4., 6.), 1.6 * s, 1.2 * s, WHITE);
                for i in 0..4 {
                    for j in 0..3 {
                        let x = r.x + (11. + i as f32 * 10.) * s;
                        let y = r.y + (23. + j as f32 * 9.5) * s;
                        self.dot(x, y + s, 3.8 * s, alpha(BLACK, 111));
                        self.dot(
                            x,
                            y,
                            3.8 * s,
                            if i == 3 {
                                (0xff962c, 255)
                            } else if j == 0 {
                                (0xcbd9ee, 255)
                            } else {
                                (0x707e94, 255)
                            },
                        );
                        if i == 3 {
                            for q in if j == 2 { &[-1., 1.][..] } else { &[0.][..] } {
                                self.line(
                                    &[(x - 2. * s, y + q * s), (x + 2. * s, y + q * s)],
                                    s,
                                    WHITE,
                                );
                            }
                            if j == 1 {
                                self.line(&[(x, y - 2. * s), (x, y + 2. * s)], s, WHITE);
                            }
                        }
                    }
                }
            }
            Terminal => {
                self.gradient(
                    b(4., 4., 44., 44.),
                    10. * s,
                    &[(0x1a2031, 255), (0x050711, 255)],
                    0.18,
                );
                self.rim(b(4., 4., 44., 44.), 10. * s, 0.8 * s, alpha(WHITE, 80));
                self.mark(Mark::Terminal, cx, cy + s, 33. * s, WHITE);
            }
            Settings => {
                self.dot(cx, cy, 21. * s, (0x3a455a, 255));
                for i in 0..32 {
                    let (a, b) = (i as f32 * std::f32::consts::TAU / 32.).sin_cos();
                    self.line(
                        &[
                            (cx + 16. * s * a, cy + 16. * s * b),
                            (cx + 19.5 * s * a, cy + 19.5 * s * b),
                        ],
                        1.4 * s,
                        (0xb9c6da, 255),
                    );
                }
                self.rim(b(5., 5., 42., 42.), 21. * s, 1.25 * s, WHITE);
                self.mark(Mark::Gear, cx, cy + 1.5 * s, 34. * s, alpha(BLACK, 160));
                self.mark(Mark::Gear, cx, cy, 34. * s, (0xe7eff8, 255));
            }
            Bin => {
                self.gradient(
                    b(12., 12., 28., 33.),
                    6. * s,
                    &[(0x7793b6, 255), (0xdcefff, 255), (0x7396c1, 255)],
                    0.45,
                );
                for i in [18., 23., 28., 33.] {
                    self.rect(b(i, 19., 2., 19.), s, alpha(WHITE, 184));
                }
                self.rim(b(12., 12., 28., 33.), 6. * s, 1.1 * s, alpha(WHITE, 245));
                self.rim(b(21., 7., 10., 8.), 3. * s, 2.3 * s, (0x537398, 255));
                self.gradient(b(9., 11., 34., 5.), 2. * s, &[WHITE, (0x6684a8, 255)], 0.);
                self.rim(b(9., 11., 34., 5.), 2. * s, s, (0x557fa7, 255));
            }
        }
        // Shade the curved edge once at each cached pixel size. Opposing
        // highlights follow the corner normals, leaving the pictogram clear.
        let stride = self.pix.width() as usize;
        for (i, pixel) in self
            .pix
            .data_mut()
            .as_chunks_mut::<4>()
            .0
            .iter_mut()
            .enumerate()
        {
            let x = (i % stride) as f32 + 0.5 - cx;
            let y = (i / stride) as f32 + 0.5 - cy;
            let (depth, nx, ny) = crate::optics::sdf(x / s, y / s, 26., 26., 13.);
            if depth < 0. {
                continue;
            }
            let edge = (1. - (depth - 0.9).abs() / 1.33).max(0.);
            let rim = (1. - depth / 4.5).max(0.);
            let light = (-0.65 * nx - 0.76 * ny).clamp(-1., 1.);
            let sky = (1. - ((x / s + 14.) / 39.).powi(2) - ((y / s + 29.) / 30.).powi(2)).max(0.);
            let shine =
                0.23 * sky + edge * (0.15 + 0.61 * light.powi(6)) + 0.19 * rim * light.max(0.);
            let shadow = 0.22 * (1. - (depth - 2.5).abs() / 1.9).max(0.) * (-light).max(0.);
            let a = pixel[3] as f32;
            for channel in &mut pixel[..3] {
                let v = *channel as f32;
                *channel = (v * (1. - shadow) + (a - v) * shine.min(1.)).round() as u8;
            }
        }
    }
}
