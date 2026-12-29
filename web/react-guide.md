# LiquidDroid for React

The package includes 51 interactive Rune scenes, each with a named React component. Each scene draws into a canvas and exposes its controls through Rune’s DOM accessibility tree. The gallery scenes have built-in layouts, examples and labels. Use them to embed those interactions and bind their values to your app.

## Add a control

From the extracted Web archive, copy the entire `site/liquiddroid` directory into your app as `vendor/liquiddroid`. Preserve the artwork, Wasm, snippets, licenses and notices. In an existing React 18 or 19 app, run

```sh
npm install ./vendor/liquiddroid
```

The library uses your app’s React installation. In a client component, import only the control you need.

```tsx
'use client'

import { useState } from 'react'
import { LiquidSwitch } from 'liquiddroid-web/react'

export default function Sound() {
  const [spatial, setSpatial] = useState(false)
  return (
    <LiquidSwitch
      label="Spatial audio"
      value={spatial}
      onChange={setSpatial}
      appearance="system"
      style={{ width: '100%', height: 180 }}
    />
  )
}
```

The renderer loads on mount. Serve your production build over HTTP with the Wasm MIME type `application/wasm`. Your bundler must preserve asset URLs relative to the ES modules. For Vite, exclude `liquiddroid-web` from dependency prebundling if the development server rewrites the Wasm URL. You can also serve the unmodified folder as static files and map `liquiddroid-web/react` to its `react.js` in an import map alongside a shared `react` module. The package includes no CDN dependency.

## Bind values

For controlled inputs, pass `value` and update it from `onChange(next, component)`. React keeps the supplied value if your handler declines an edit. For an uncontrolled input, use `defaultValue` once or keep the built-in initial value. Changing `defaultValue` later leaves an active edit alone. Initial snapshots and React prop updates do not fire the change handler.

```tsx
import { useState } from 'react'
import { LiquidCalendar, LiquidColorPicker, LiquidVolumeSlider } from 'liquiddroid-web/react'

export function Preferences() {
  const [accent, setAccent] = useState('#29a9ff')
  const [date, setDate] = useState('')
  return (
    <>
      <LiquidColorPicker value={accent} onChange={setAccent} />
      <LiquidVolumeSlider defaultValue={0.45} style={{ height: 180 }} />
      <LiquidCalendar onChange={setDate} />
      <output>{date}</output>
    </>
  )
}
```

| Controlled input | Accepted value |
| --- | --- |
| App, glass theme, pane, icon button, badged icon, switch, unavailable | Boolean |
| Slider, volume slider, adaptive slider, wallpaper layer | Number from 0 to 1. The adaptive slider uses tenths. |
| Stepper | Integer from 1 to 9 |
| Wallpaper host, portable backdrop, icon, segments, select, menu | Integer from 0 to 2 |
| Dock, tab host, scaffold, page control | Integer from 0 to 3 |
| Wheel picker | Integer from 0 to 5 |
| Color picker, color well | Hex string such as `#29a9ff`. The picker also accepts and returns `#RRGGBBAA` for translucent colors. |
| Text editor, search | String |

Other scenes manage their own state and report edits through `onChange`. Calendar and date emit `YYYY-MM-DD`, month and year emits `YYYY-MM`, time emits `HH:mm`, and date and time emits `YYYY-MM-DDTHH:mm` in local time. Timer and countdown report seconds. The declarations identify the emitted type for each component.

## Switch scenes and access the renderer

Use `LiquidControl` with a catalog ID to change scenes on one canvas. Updating `component` resets the scene and reuses the renderer. Changing `renderer` or switching between a photo and `backdrop={null}` creates a fresh canvas. React closes the old renderer automatically.

```tsx
import { useRef } from 'react'
import { LiquidControl, type LiquidControlHandle } from 'liquiddroid-web/react'

export function Preview({ showColor }: { showColor: boolean }) {
  const ref = useRef<LiquidControlHandle>(null)
  return (
    <>
      <LiquidControl
        ref={ref}
        component={showColor ? 'color' : 'calendar'}
        backdrop="/images/pearl.png"
        onError={error => console.error(error)}
      />
      <button onClick={() => ref.current?.surface?.pan(0.75)}>Pan photo</button>
    </>
  )
}
```

- `ref.current.canvas` identifies the canvas. `ref.current.surface` is available after `onReady(surface)`. The image loads independently. Renderer and image failures go to `onError(error)`.
- Use React props for the scene, value and settings. Leave the renderer’s lifetime to React. The handle also provides access to measurement and panning.
- The wrapper accepts `className`, `style`, DOM events and accessible labels. Its default size is 100% wide and 480 px tall. Reserve at least 460 px for lists and tall pickers. Set `label` on the switch or standard slider to change its visible name.
- `appearance`, `quality`, `strength`, `frost`, `opaque` and `reducedMotion` pass through to the renderer. System motion, transparency and contrast preferences take precedence. Consult `index.d.ts` for all optical settings.
- Supply a same-origin or CORS-enabled image URL, a `URL` object, or a local `Blob` as the backdrop. The optical renderer samples that image. Without WebGPU the CPU renderer uses solid controls and a browser-composited image.
