//! Original, monochrome silhouettes for the live Liquid Home samples.
use ld::rune::Icon;
use liquiddroid_glass as ld;
macro_rules! filled {
    ($name:ident, $path:literal) => {
        pub(super) static $name: Icon = Icon {
            name: concat!("home-", stringify!($name)),
            view: 24.,
            body: concat!(
                r#"<path fill="currentColor" fill-rule="evenodd" d=""#,
                $path,
                r#""/>"#
            ),
        };
    };
}
macro_rules! line {
    ($name:ident, $path:literal) => {
        pub(super) static $name: Icon = Icon {
            name: concat!("home-", stringify!($name)), view: 24.,
            body: concat!(r#"<path fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" d=""#,$path,r#""/>"#),
        };
    };
}
filled!(
    CALENDAR,
    "M5 2h14a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3Zm0 5v12h14V7H5Zm2 2h5v8H7v-1.8h3v-1.4H8v-1.7h2v-1.4H7Zm6 .8L15 9h1.6v8h-2v-6l-1.6.6Z"
);
line!(CLOCK, "M12 3A9 9 0 1 1 11.99 3M12 6.5V12l4.6 2.7");
filled!(
    CONTACTS,
    "M12 1.8a4.9 4.9 0 1 1-.01 0ZM3 18c0-3.8 3.4-5.8 9-5.8s9 2 9 5.8v.7c0 2.2-2 3.3-4.3 3.3H7.3C5 22 3 20.9 3 18.7Z"
);
filled!(
    FILES,
    "M1 6a3 3 0 0 1 3-3h5l3 3h8a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H4a3 3 0 0 1-3-3Z"
);
filled!(
    NOTES,
    "M5 2h14a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3ZM5 7h14V5H5Zm0 5h14v-1.7H5Zm0 4.5h9v-1.7H5Z"
);
filled!(
    PAINT,
    "M12 2a10 10 0 1 0 0 20c2.6 0 3.7-1.4 2.6-3.3-1.2-2-.3-3.4 2.2-3.4h1.8c2.5 0 3.6-1.6 3.6-3.8C22.2 6.6 17.7 2 12 2ZM5.5 10a1.65 1.65 0 1 1 0 3.3 1.65 1.65 0 0 1 0-3.3Zm3-4.4a1.65 1.65 0 1 1 0 3.3 1.65 1.65 0 0 1 0-3.3Zm5.3-.4a1.65 1.65 0 1 1 0 3.3 1.65 1.65 0 0 1 0-3.3Zm4.2 3.4a1.65 1.65 0 1 1 0 3.3 1.65 1.65 0 0 1 0-3.3Z"
);
filled!(
    CHECK,
    "M5 2h14a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3Zm-.4 10.5 5.4 5.3 9.9-10-1.8-1.9L10 14l-3.5-3.5Z"
);
filled!(
    PHOTO,
    "M5 2h14a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3Zm3 3a2.3 2.3 0 1 1 0 4.6A2.3 2.3 0 0 1 8 5ZM4 18l5-6 3.1 3.1 4.4-6.1 3.5 5v4z"
);
filled!(
    WEATHER,
    "M7 19C3.8 19 1.5 17 1.5 14a5.2 5.2 0 0 1 4.3-5.1 7 7 0 0 1 13.4 1.7A4.3 4.3 0 0 1 18 19H7Z"
);
line!(
    TIMER,
    "M9 2h6M12 2v3m6 3 2-2M12 5.5A8 8 0 1 1 11.99 5.5M12 10v4l3 1"
);
filled!(
    HEART,
    "M12 21C9 18.6 2 13.1 2 8.3a5.45 5.45 0 0 1 10-3.2A5.45 5.45 0 0 1 22 8.3c0 4.8-7 10.3-10 12.7Z"
);
filled!(
    MUSIC,
    "M9.5 4.5 21 2v14.1a4.4 3.6-12 1 1-2.3-3.1V7.5l-7.1 1.6v9.3a4.5 3.6-14 1 1-2.1-3.1Z"
);
filled!(
    MESSAGE,
    "M12 2C6 2 1 6 1 11c0 3.4 2.1 6 5.3 7.6L6 22l5.2-2.1H12c6 0 11-3.9 11-8.9S18 2 12 2Z"
);
filled!(
    GEAR,
    "M10 1h4l1 3.1 2.2.9 2.9-1.2 2.2 3.6-2.4 2 .3 2.5 2.8 2.2-1.6 4-3.4-.1-1.7 1.5-.8 3.3H9.4l-.8-3.2-2-1.5-3.1.1-2.2-3.7L4 12l-.1-2.4-2.3-2.1 2.2-3.7L7 5l2-.9ZM12 7.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 1 0 0-9Z"
);
filled!(
    BOOK,
    "M1 4q6-2 10 1v16q-4-3-10-1Zm22 0q-6-2-10 1v16q4-3 10-1Z"
);
filled!(
    MAP,
    "M12 1a8.3 8.3 0 0 0-8.3 8.3c0 5.7 6.5 12 8.3 14 1.8-2 8.3-8.3 8.3-14A8.3 8.3 0 0 0 12 1Zm0 5a3.3 3.3 0 1 1 0 6.6A3.3 3.3 0 0 1 12 6Z"
);
filled!(
    WAVE,
    "M1 10h2v4H1Zm4-4h2v12H5Zm4-4h2v20H9Zm4 5h2v10h-2Zm4-3h2v16h-2Zm4 6h2v4h-2Z"
);
filled!(
    SIGNAL,
    "M2 20h3v-5H2Zm5.5 0h3V11h-3Zm5.5 0h3V7h-3Zm5.5 0h3V3h-3Z"
);
filled!(
    BATTERY,
    "M2 5h17a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H2a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2ZM2 7v10h17V7Zm1 1h14v8H3Zm19 1h2v6h-2Z"
);
line!(
    WIFI,
    "M2 8q10-9 20 0M5.5 12q6.5-6 13 0m-10 4q3.5-3 7 0M12 19h.1"
);
line!(BLUETOOTH, "M5 6l13 11-6 5V2l6 5L5 18");
line!(
    PLANE,
    "M3 14l7-5V4a2 2 0 0 1 4 0v5l7 5v2l-7-2v4l2 2v1l-4-1-4 1v-1l2-2v-4l-7 2z"
);
line!(
    BELL,
    "M12 3c-4 0-6 3-6 7v3l-2 3v1h16v-1l-2-3v-3c0-4-2-7-6-7ZM10 21h4"
);
