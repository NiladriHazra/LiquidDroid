# LiquidDroid for Web

Try **51 interactive examples** with the same Rust controls and Rune motion used in the native gallery. The gallery keeps one canvas and its renderer alive as you browse. It renders the controls locally. The Code tab shows live React and JavaScript examples, their Rust implementation and the corresponding Android Compose call site. [Glass Surface](surface-guide.md) can also wrap regular HTML controls, links and React children.

## Open the ready-to-use folder

Extract the archive, open a terminal in its top-level folder, and run

```sh
python3 serve.py
```

Open [the studio](http://127.0.0.1:4521/) in a browser. Use `--port 4522` if needed. A local HTTP server is required for modules and WebAssembly. The supplied server binds only to the loopback interface.

- Press **/** to search, **Escape** to leave expanded view, and the left or right arrow in the tab list to switch between **Preview** and **Code**.
- Choose a component, change the backdrop, try a different screen width and adjust the control. For example, pick a day in Calendar, swipe a list item or drag the volume slider. Refresh resets the example.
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
| `configure({appearance:'light', reducedMotion:true})` | Updates settings on the next Rune frame |
| `setValue(0.5)` | Updates the current example's supported value, such as a slider, text field or switch |
| `setBackdrop(file)` | Accepts a Blob, local URL or CORS-enabled image |
| `pan(0.5)` | Moves to a fractional position in the available image overscan |
| `metrics()` | Returns cumulative frame and CPU counters |
| `measure({frames:120, signal})` | Measures a finite backdrop pan in a visible tab |
| `measure({workload:'control'})` | Replays value changes without firing host change callbacks |
| `close()` | Cancels measurement, detaches listeners and asks Rune to dispose of the instance |

The named module export `controlReplay(id)` returns the available control test description or `null`. Import it alongside `mount`.

The examples have opinionated data and layouts. Actions such as saving a favorite change in-memory state. Bind the change callback to your own app to persist data. The canvas samples its supplied image. It cannot read arbitrary browser windows or the page behind it. WebGPU runs the optical compositor in supported browsers. A software path uses solid controls and a browser-composited image when no adapter is available. To force it, pass `renderer:'cpu'` on mount. Reduced motion, reduced transparency and higher contrast settings take precedence over presentation preferences.

## Measure a specific device

Use **Run benchmark** in the studio. The dock, tab host, scaffold, segmented control, switch and three sliders offer two workloads. **Control** drives their actual Rune state through a sequence of value changes. These samples exclude physical input dispatch and suppress synthetic change callbacks. **Backdrop** moves the image independently and works on all 51 examples. Either test restores its starting state when it ends. Real input or a new setting takes precedence. The test runs a warm-up followed by 120 browser frame intervals. It stops on cancellation, tab hiding, scene changes or resizing. The report lists the median and nearest-rank p95, callback rate, intervals over 33.34 ms, recorded Rune draws and measured CPU update plus encode time. **Save measurements** exports raw intervals, surface size and configuration as JSON. A browser-composited pan can leave Rune idle. Draw counts and callback rates measure different work. Neither verifies GPU completion, panel refresh or energy use. Compare like-for-like devices, viewports, renderers and backdrops.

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

The renderer uses the pinned dependency in `library/glass`. The build checks the example IDs against `tools/components/catalog.mjs` and bundles the source view. For static-only changes use `node build.mjs --site-only` after the first full build. `WASM_BINDGEN` can point at an existing compatible executable.

With the local server running and Python Playwright installed, use a second terminal in `web/` for browser checks.

```sh
python3 tests/smoke.py --browser chrome
python3 tests/smoke.py --browser webkit --width 390
python3 tests/interactions.py --browser chrome
python3 tests/embed.py --browser webkit
```

Pass `--pictures build/review` to `tests/smoke.py` for local captures. The interaction test uses real pointer, drag and keyboard input. The embed test checks clean startup, cancellation, disposal and reuse on the same canvas.

To prepare a smaller download, run `node build.mjs --distribution` in `web/`. Add `--site-only` when the current WebAssembly module has already been built. Run `npm test`, then `python3 package_site.py` to create `build/LiquidDroid-Web.zip`. The archive includes the static website, local server and notices. See `NOTICES.md` for licensing.
