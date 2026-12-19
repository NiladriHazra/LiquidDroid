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
    MAGNIFIER,
    "M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6M7 10h6M10 7v6"
);
glyph!(
    MORPH,
    "M2 12a6 6 0 0 1 9-5q1 .5 2 0a6 6 0 1 1 0 10q-1-.5-2 0A6 6 0 0 1 2 12Z"
);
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
glyph!(
    GLASS,
    "M12 2.5C8 7.4 4.7 10.7 4.7 14.5A7.3 7.3 0 0 0 19.3 14.5C19.3 10.7 16 7.4 12 2.5ZM8.2 14.2A4 4 0 0 0 12 18.3"
);
glyph!(
    HEART,
    "M12 21C9 18.6 2 13 2 8.4A5.2 5.2 0 0 1 12 6.2A5.2 5.2 0 0 1 22 8.4C22 13 15 18.6 12 21Z"
);
glyph!(
    SHUFFLE,
    "M4 5h2.8c4.6 0 5.2 14 10 14H21m-3-3 3 3-3 3M4 19h2.8c1.8 0 2.9-2.2 4.1-4.6m2.3-5.1C14.2 7 15.3 5 17 5h4m-3-3 3 3-3 3"
);
glyph!(CHECK, "M4 12l5 5L20 6");
glyph!(
    SOFT,
    "M12 4.1v.1 M16 5.2l.05.09 M18.85 8l.08.06 M19.9 12v.1 M18.85 16l.08-.06 M16 18.8l.05-.09 M12 19.9v-.1 M8 18.8l-.05-.09 M5.15 16l-.08-.06 M4.1 12v-.1 M5.15 8l-.08.06 M8 5.2l-.05.09"
);
glyph!(
    AUTO,
    "M10 4c-.7 6-2 7.3-8 8 6 .7 7.3 2 8 8 .7-6 2-7.3 8-8-6-.7-7.3-2-8-8zM19 2v6M16 5h6M19 16v4M17 18h4"
);
glyph!(STRONG, "M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0z");
glyph!(CLOSE, "M5 5l14 14M19 5L5 19");
glyph!(
    SOUND,
    "M3 9h4l5-4v14l-5-4H3zM16 8a6 6 0 0 1 0 8M19 5a10 10 0 0 1 0 14"
);
glyph!(
    SEARCH,
    "M17 10.5a6.7 6.7 0 1 1-13.4 0 6.7 6.7 0 1 1 13.4 0M15.5 15.5l5.3 5.3"
);
glyph!(
    GRID,
    "M4 3.5h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1ZM15 3.5h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1ZM4 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1ZM15 14h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1Z"
);

glyph!(QUIET, "M3 9h4l5-4v14l-5-4H3zM16 8a6 6 0 0 1 0 8");
glyph!(MUTE, "M3 9h4l5-4v14l-5-4H3zM16 9l6 6m0-6-6 6");

glyph!(PLUS, "M12 4v16M4 12h16");
glyph!(MINUS, "M4 12h16");
glyph!(NEXT, "M9 4l8 8-8 8");
glyph!(
    EDIT,
    "M16.5 4.5l3 3 M4 20l4.5-1L21 6.5a1.5 1.5 0 0 0 0-2l-1.5-1.5a1.5 1.5 0 0 0-2 0L5 15.5z"
);
glyph!(RESET, "M3 4v6h6 M3.7 9a8.6 8.6 0 1 1 .9 8");
glyph!(BUTTON, "M7 6h10a6 6 0 0 1 0 12H7A6 6 0 0 1 7 6ZM8 12h8");
glyph!(
    SHEET,
    "M3 6h18M3 11a3 3 0 0 1 3-3h12a3 3 0 0 1 3 3v10H3ZM10 12h4"
);
glyph!(DIAL, "M21 12a9 9 0 1 1-9-9M12 12l7-7");
glyph!(
    TYPE,
    "M2 19 8 4l6 15M4 14h8M15.5 11c1.8-2.1 6-1.6 6 1.5V19m0-5c-7.4-.9-8.8 5-3.9 5 1.8 0 3.4-1.3 3.9-2.3"
);
