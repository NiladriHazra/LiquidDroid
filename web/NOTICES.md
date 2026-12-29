# LiquidDroid for Web

The LiquidDroid web bindings, website and examples are released under the Apache License 2.0. The component names and Compose examples come from this project's Android catalog.

The preview runs the project's glass library on [Rune](https://github.com/anomalyco/rune/tree/0d3b016b85bc78ebecd6634d0bed019a9b364b83) through [wasm-bindgen](https://github.com/wasm-bindgen/wasm-bindgen). The distribution contains the Apache license, a target-specific inventory in `licenses/dependencies.tsv` and license texts for the dependencies. The optional features described in Rune's notices do not all ship on the web. Inter and IBM Plex Mono notices accompany the Rune text renderer. The gallery's DM Sans font is distributed with its SIL Open Font License in `type/OFL.txt`.

LiquidDroid adds a canvas-local scene change listener to the generated Rune `bridge.js`. It uses Rune's accessibility refresh for the newly selected scene. The pinned checkout remains unchanged. The Rune notice is in `licenses/Rune-MIT.txt` inside the React package and `site/liquiddroid/licenses/Rune-MIT.txt` in the standalone archive.

The Pearl wallpapers come from LiquidDroid’s Android gallery (gallery/art/rune_pearl_light.png and rune_pearl_dark.png). Lagoon uses the Liquid Home wallpaper design. The demo and the examples run locally. They include no React Bits source, Apple artwork or external screenshot assets.

[React Bits Glass Surface](https://reactbits.dev/components/glass-surface) informed the choice to put an interactive example beside a code view. Rendering and hit testing use LiquidDroid and Rune.
