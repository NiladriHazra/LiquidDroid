# LiquidDroid for Web

The LiquidDroid web bindings, website and examples are released under the Apache License 2.0. The component names and Compose examples come from this project's Android catalog.

The Web color picker adapts the swatch palette and spectrum curves from [Glasmio](https://github.com/NEORUAA/Glasmio/tree/53cd0dd45f6cd39244bfd060a06a675632c2bcb1), licensed under Apache 2.0. LiquidDroid uses pure white for the first entry, renders the spectrum into a shared sRGB texture and maps input with Rune. The original files are `IosColorPicker.kt` and `IosColorSpectrum.kt`.

The preview runs the project's glass library on [Rune](https://github.com/anomalyco/rune/tree/0d3b016b85bc78ebecd6634d0bed019a9b364b83) through [wasm-bindgen](https://github.com/wasm-bindgen/wasm-bindgen). The distribution contains the Apache license, a target-specific inventory in `licenses/dependencies.tsv` and license texts for the dependencies. The optional features described in Rune's notices do not all ship on the web. Inter and IBM Plex Mono notices accompany the Rune text renderer. The gallery's DM Sans font is distributed with its SIL Open Font License in `type/OFL.txt`.

LiquidDroid adds a canvas-local scene change listener to the generated Rune `bridge.js`. It uses Rune's accessibility refresh for the newly selected scene. LiquidDroid scopes DOM IDs and their aria-controls and aria-owns references to each canvas. Focusable tabs, buttons, dates and wheels without IDs use Rune's semantic path. The emitted `platform.js` preserves an authored canvas width at mount and uses literal URLs for Rune’s three on-demand Inter files so bundlers can include them. Their license accompanies the package in `licenses/Inter-LICENSE.txt`. The pinned checkout remains unchanged. The Rune notice is in `licenses/Rune-MIT.txt` inside the React package and `site/liquiddroid/licenses/Rune-MIT.txt` in the standalone archive.

The Web controls and App Tour use [Roboto v3.015](https://github.com/google/fonts/tree/main/ofl/roboto) from the Roboto Project Authors. The unmodified variable font is distributed with the SIL Open Font License in `licenses/Roboto-OFL.txt`. The source file is `Roboto[wdth,wght].ttf`, Git blob `5522a368d9072fd88c299916e61fcff369949061`.

The Pearl wallpapers come from LiquidDroid’s Android gallery (gallery/art/rune_pearl_light.png and rune_pearl_dark.png). Lagoon uses the Liquid Home wallpaper design. Glacier is a render of LiquidDroid’s Ribbon shader (library/glass/src/gallery/ribbon.wgsl). Grouped is a solid background for list examples. The demo and the examples run locally. They include no React Bits source, Apple artwork or external screenshot assets.

[React Bits Glass Surface](https://reactbits.dev/components/glass-surface) informed the choice to put an interactive example beside a code view. Rendering and hit testing use LiquidDroid and Rune.
