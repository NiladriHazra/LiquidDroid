//! Original, replaceable 24-point vector glyphs. Any static Rune icon works in a tab or button.
use rune::Icon;

macro_rules! glyph {
    ($name:ident,$path:literal) => {
        pub static $name: Icon = Icon {
            name: concat!("rd-", stringify!($name)), view:24.,
            body:concat!(r#"<path d=""#,$path,r#"" fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="1.85"/>"#),
        };
    };
}
glyph!(
    STUDIO,
    "M3 7h3 M11 7h10 M3 17h10 M18 17h3 M11 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0 M18 17a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0"
);
glyph!(LIST, "M8 6h13 M8 12h13 M8 18h13 M3 6h.4 M3 12h.4 M3 18h.4");
glyph!(
    PICK,
    "M14 6l4 4 M15 4l5 5 M17 6l2-2a1.5 1.5 0 0 1 2 2l-2 2 M15 7L5 17l-1 4 4-1 10-10 M7 15h5"
);
glyph!(
    LAYERS,
    "M2 8l10-5 10 5-10 5z M2 12l10 5 10-5 M2 16l10 5 10-5"
);
glyph!(MOON, "M20.5 14.7A9 9 0 0 1 9.3 3.5a9 9 0 1 0 11.2 11.2Z");
glyph!(
    SUN,
    "M16.5 12a4.5 4.5 0 1 1-9 0 4.5 4.5 0 1 1 9 0 M12 2v2 M12 20v2 M2 12h2 M20 12h2 M5 5l1.5 1.5 M17.5 17.5L19 19 M19 5l-1.5 1.5 M6.5 17.5L5 19"
);
glyph!(MORE, "M5 12h.01 M12 12h.01 M19 12h.01");
glyph!(GRIP, "M5 8h14 M5 12h14 M5 16h14");
glyph!(BACK, "M15 4l-8 8 8 8");
glyph!(
    BUBBLE,
    "M12 3C6 3 2 6.5 2 11c0 3 1.5 5 4 6.4L5 21l5-2.3a13 13 0 0 0 2 .1c6 0 10-3.5 10-7.8S18 3 12 3Z"
);
