# LiquidDroid for Web

Try **64 interactive examples**. The first 51 use the Rust controls and Rune motion from the native gallery. The other 13 put the glass directly on HTML and React content. The gallery uses stills and silent previews while you browse. Open a control to load Rune once and interact with it locally. The Code tab shows live React and JavaScript examples, their Rust implementation and the corresponding Android Compose call site. [Glass Surface](surface-guide.md) can also wrap regular HTML controls, links and React children.

## Open the ready-to-use folder

Extract the archive, open a terminal in its top-level folder, and run

```sh
python3 serve.py
```

Open [the Web gallery](http://127.0.0.1:4521/) in a browser. Use `--port 4522` if needed. A local HTTP server is required for modules and WebAssembly. The supplied server binds only to the loopback interface.

- Press **/** to search, **Escape** to leave expanded view, and the left or right arrow in the tab list to switch between **Live** and **Code**.
- **App tour** groups 32 interactive screens in eight chapters. **Components** lists 51 controls in Android gallery order, followed by the 13 Web controls. Filter by category or search by name. **Pause motion** stops the previews. Reduced motion and data saving start with stills.
- Open a component and try the live control. Drag the volume slider, pick a day, or swipe a list item. Use the gear for **Glass settings**, local artwork and motion preferences. The arrow buttons change components and Back restores the gallery filter and position.
- Open **Glass Surface** to edit text. Open **Glass tab bar** to hold a tab and slide it across the bar. Each glass button, slider, switch and shape has its own page, recording and code.
- In Swipe Actions, drag right to save a recording or left to remove it. Use the arrow keys to reveal an action, then Tab and Enter to apply it. Escape closes the row. **Restore all** brings deleted recordings back.
- The color picker supports the Android gallery’s 120 swatches, Spectrum, RGB sliders and opacity. Use **+** to save the current color in the open example. The newest save is beside **+**. Switching controls or restarting clears the saves. Color Well opens the same spectrum in a smaller panel. Press Escape or select the swatch again to fold it away.
- **Timer** sets hours, minutes and seconds. **Countdown** moves in five-minute steps. Set `durationStyle: 'wheels'` to use these pickers or `'clock'` to start, pause and reset the clock.
- In **Calendar**, tap the month and year to switch to wheels. Browse with the pointer or arrow keys and press Escape to return to the days. Changing the month keeps the bound date until you select a day.
- On **Date & Time**, drag the day, hour, minute or AM/PM independently. Use `dateStyle: 'inline'` to show the calendar and time together. The calendar also supports multiple dates and inclusive ranges with `calendarSelection`.
- Append `/code` to a Studio component link to open its example directly, such as `#/dock/code` or `#/glass-tabs/code`. You can read and save the code before loading WebAssembly. Choose **Live** to start the preview.
- In **Code**, choose **JS** for runnable JavaScript. The Rust tab shows the source in its module context. The Compose tab uses Android APIs.
- Local photos are decoded in your browser. The example generator leaves them out of the snippet.

## Use React

Choose **Code → React**. Download `liquiddroid-web.tgz` and install it from your project root with `npm install ./liquiddroid-web.tgz`. The archive from the web studio is self-contained. It supports React 18 and 19. The [React guide](react-guide.md) lists the writable values and lifecycle events. **Copy for AI** includes only the code, public URLs and optics settings. Custom photo URLs, text input and app selections stay local.

```jsx
import { LiquidColorPicker } from 'liquiddroid-web/react'

export default function Accent() {
  return <LiquidColorPicker onChange={color => console.log(color)} />
}
```

## Embed one control

Copy `site/liquiddroid/` into your own static folder beside your HTML file. Keep the JS, Wasm binary, artwork, licenses and notices together. Serve `.wasm` as `application/wasm`. Static servers can negotiate the precompressed `.br` or `.gz` representation. Keep the uncompressed file for other clients.

```html
<canvas id="glass" aria-label="Volume"
        style="display:block;width:100%;height:360px"></canvas>
<script type="module">
  import { mount } from './liquiddroid/index.js'

  const control = await mount(document.querySelector('#glass'), {
    component: 'volume-slider',
    value: 0.4,
    appearance: 'dark',
    onChange(value, component) {
      console.log(component, value)
    }
  })

  // For a single page app, call control.close() before removing the canvas.
</script>
```

The generated `liquiddroid/index.d.ts` lists valid IDs, options and methods. Give a mounted canvas a stable, unique ID and a definite CSS height. A height of at least 460 pixels suits the taller pickers and lists.

| Method | What it does |
| --- | --- |
| `show('calendar')` | Resets example state while preserving the renderer and backdrop |
| `show('dock', {galleryStyle:'mobile'})` | Uses the phone example with Home, Saved, Audio and Settings |
| `show('dock', {galleryStyle:'compact', merge:3})` | Places Search next to the four tabs when there is room for each touch target |
| `configure({appearance:'light', reducedMotion:true})` | Updates settings on the next Rune frame |
| `setValue(0.5)` | Updates the current example's supported value, such as a slider, text field or switch |
| `setBackdrop(file)` | Accepts a Blob, local URL or CORS-enabled image |
| `pan(0.5)` | Moves to a fractional position in the available image overscan |
| `metrics()` | Returns cumulative frame and CPU counters |
| `measure({frames:120, signal})` | Measures a finite backdrop pan in a visible tab |
| `measure({workload:'control'})` | Replays value changes without firing host change callbacks |
| `close()` | Cancels measurement, detaches listeners and asks Rune to dispose of the instance |

Use `galleryStyle: 'mobile'` for the interactive examples in the Mobile gallery, or `'compact'` for the default embed. Switching styles resets the example state. A portrait host of 420 × 910 CSS pixels matches the recording layout. To preview this layout in the standalone gallery, open [the Mobile example](http://127.0.0.1:4521/?example=mobile#/dock).

The compact dock keeps a 12 px gap between the rail and Search. Try `configure({merge:16})` to join their glass, then `configure({merge:3})` to separate them. The same five hit targets stay in place. Search opens the text field. Type “pine” to filter the recordings and press Escape to close it.

On WebGPU the raised lens samples the rail and its lettering in paint order. In CPU mode the backdrop comes from the supplied image, and an SVG filter projects the live labels. A filter you place on the canvas takes precedence over that projection. Reduced transparency keeps the selection solid. Reduced motion changes the active tab without the spring.

The named module export `controlReplay(id, galleryStyle)` returns the available control test description or `null`. The optional style selects the correct replay for that example. In the Mobile layout the tab host has two players, the Library toolbar stays fixed as you scroll through 18 tracks and the adaptive slider has three stops.

The examples have opinionated data and layouts. Actions such as saving a favorite change in-memory state. Bind the change callback to your own app to persist data. The canvas samples its supplied image. It cannot read arbitrary browser windows or the page behind it. Auto uses WebGPU when the browser supplies an adapter that does not report fallback rendering. With a fallback adapter or no WebGPU, Rune draws to a 2D canvas and the browser composites sampled panes over the image. Pass `renderer:'cpu'` on mount to select that path directly. Use `renderer:'webgpu'` to request the shader path even with a software adapter. Check `metrics().fallback` for the path that ran. Reduced motion, reduced transparency and higher contrast settings take precedence over presentation preferences.

## Measure a specific device

Choose **Benchmarks**, select a component and press **Run benchmark**. The color picker, dock, tab host, scaffold, segmented control, switch and three sliders offer two workloads. **Control** drives their actual Rune state through a sequence of value changes. These samples exclude physical input dispatch and suppress synthetic change callbacks. **Backdrop** moves the image independently and works on all 51 examples. Either test restores its starting state when it ends. Real input or a new setting takes precedence. The test runs a warm-up followed by 120 browser frame intervals. It stops on cancellation, tab hiding, scene changes or resizing. The report lists the median and nearest-rank p95, callback rate, intervals over 33.34 ms, recorded Rune draws and measured CPU update plus encode time. **Save measurements** exports raw intervals, surface size and configuration as JSON. A browser-composited pan can leave Rune idle. The report counts CSS wallpaper moves (`backdropUpdates`), completed software glass paints (`backdropDraws`) and Rune draws (`draws`) separately. Draw counts and callback rates measure different work. Neither verifies GPU completion, panel refresh or energy use. Compare like-for-like devices, viewports, renderers and backdrops.

Glass Surface has its own optical sweep. It changes light direction and refraction, counts actual canvas writes and exports the frame intervals. The local image URL is excluded from the report.

## Build from the source checkout

Use Rust with the `wasm32-unknown-unknown` target, Node.js 20 or newer, and the exact wasm-bindgen CLI below. Commands assume the LiquidDroid repository root.

```sh
rustup target add wasm32-unknown-unknown
cargo install wasm-bindgen-cli --locked --version 0.2.130
cd web
npm run build
npm test
python3 serve.py
```

The default package uses WebAssembly SIMD for the Rune renderer. For a browser or embedded WebView without SIMD support, use `npm run build -- --scalar` to produce a compatible module. A site-only rebuild reuses the module already on disk. The HTML and React Glass Surface works independently of WebAssembly.

The renderer uses the pinned dependency in `library/glass`. The build checks the example IDs against `tools/components/catalog.mjs` and bundles the source view. For static-only changes use `node build.mjs --site-only` after the first full build. `WASM_BINDGEN` can point at an existing compatible executable.

With the local server running and Python Playwright installed, use a second terminal in `web/` for browser checks.

```sh
python3 tests/gallery.py --browser chrome --url http://127.0.0.1:4521/
python3 tests/tour.py --browser chrome --renderer auto
python3 tests/tour.py --browser webkit --renderer cpu
python3 tests/capture-previews.py --tour --audit
python3 tests/smoke.py --browser chrome
python3 tests/smoke.py --browser webkit --width 390
python3 tests/interactions.py --browser chrome
python3 tests/touch.py --browser chrome
python3 tests/touch.py --browser webkit
python3 tests/embed.py --browser webkit
python3 tests/mobile.py --url http://127.0.0.1:4521/ --browser chrome
python3 tests/mobile.py --url http://127.0.0.1:4521/ --browser webkit
python3 tests/mobile.py --url http://127.0.0.1:4521/ --browser firefox
python3 tests/studio-visuals.py --browser chrome --dpr 2 --check-labels --pictures build/studio
python3 tests/dock.py --url http://127.0.0.1:4521/ --browser chromium --width 320 --dpr 2
python3 tests/dock.py --url http://127.0.0.1:4521/ --browser chrome --renderer auto
python3 tests/stress.py --url http://127.0.0.1:4521/
python3 tests/stress.py --url http://127.0.0.1:4521/ --renderer cpu
```

Studio covers six viewport widths in light, dark and reduced motion modes. With Pillow, `--check-labels` checks local luminance in the rendered Home and Profile captions during a hold. This catches washed-out lettering on the included backgrounds. Test your own content and contrast separately.

The dock check needs Pillow. It measures the Home glyph at rest and through the first 200 ms of a press. This catches a disappearing glyph or a lens that moves without magnifying the icon. It checks the search gap, touch targets, keyboard focus, cancellation, idle draws and cleanup. CPU mode also tracks 99 poses through a slow pull, a flick, overtravel, release and a second grab. Its `--renderer auto` mode fails on CPU fallback. On an isolated GPU-less test runner you can opt into Chrome’s software Vulkan with `LIQUIDDROID_WEBGPU=swiftshader` and pass `--renderer webgpu`. This exercises the WebGPU shaders. Keep these measurements separate from hardware runs.

Pass `--pictures build/review` to `tests/smoke.py` for local captures. The interaction test uses real pointer, drag and keyboard input. The embed test checks clean startup, cancellation, disposal and reuse on the same canvas.

Regenerate the gallery from the running site with `python3 tests/capture-previews.py --url http://127.0.0.1:4521/` using Playwright Chromium, FFmpeg and cwebp. Append component IDs such as `color alert glass-tabs` to record just those examples. Review the WebP posters and silent clips in `build/previews` before copying them to `site/posters` and `site/clips`. Pass `--tour` to record the app screens in `build/app-previews` for `site/tour-posters` and `site/tour-clips`. Use `--tour --audit` to check those gestures without encoding.

Run `python3 tests/verify-previews.py --captures` to decode the fresh recordings and check that each film has a matching poster, motion and one silent video track. Omit `--captures` to check the files in `site/`. This check uses FFprobe, FFmpeg and Pillow.

Each silent portrait clip contains 156 frames at 60 fps (672 × 1456). The recorder uses a virtual clock, so clip playback does not measure rendering speed. To time the same gestures on a real clock, run `python3 tests/capture-previews.py --measure auto --browser chrome` or `--measure cpu`. This skips all screenshots and encoding and emits one JSON record per control. Add `--tour` to time the 32 app gestures separately. App screens count UI changes, including scrolling, and do not report individual Rune draws. The browser still receives real pointer and keyboard events. A modal can draw without changing the bound value. `tests/stress.py` measures the separate benchmark workloads.

To prepare a smaller download, run `node build.mjs --distribution` in `web/`. Add `--site-only` when the current WebAssembly module has already been built. Run `npm test`, then `python3 package_site.py` to create `build/LiquidDroid-Web.zip`. The archive includes the static website, local server and notices. See `NOTICES.md` for licensing.
