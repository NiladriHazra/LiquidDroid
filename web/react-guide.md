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

## Match the Mobile gallery

Use `galleryStyle="mobile"` on any of the 51 Rune components. The default `"compact"` style preserves the shorter examples for existing embeds. Switching styles restores each layout's initial selection. Keep the same style when switching between the Library and Saved tabs to retain each player's state.

```tsx
import { LiquidControl } from 'liquiddroid-web/react'

export function Library() {
  return <LiquidControl component="tab-host" galleryStyle="mobile"
    appearance="light" style={{ width: '100%', height: 360 }} />
}
```

Allow a taller container for the full color sheet and lists. The picker uses the same 120 swatches, spectrum and opacity values across rendering paths. The Mobile time wheels snap to five-minute steps.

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
      <LiquidCalendar calendarSelection="range" value={date} onChange={setDate} />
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
| Wheel picker | City index from 0 to 13 |
| Color picker, color well | Hex string such as `#29a9ff`. The picker also accepts and returns `#RRGGBBAA` for translucent colors. |
| Text editor, search | String |
| Calendar | A local `YYYY-MM-DD`. Select `calendarSelection="multiple"` for comma-separated dates or `"range"` for an inclusive pair joined by `/`. An empty string clears the selection. |
| Date, month and year | Local `YYYY-MM-DD` or `YYYY-MM` respectively |
| Time, date and time | Local `HH:mm` or `YYYY-MM-DDTHH:mm` respectively |

Other scenes manage their own state and report edits through `onChange`. Timer and countdown report seconds. Use `durationStyle="wheels"` with `value` or `defaultValue` to select a duration. Timer accepts 0 through 86,399 seconds. Countdown rounds down to the nearest five minutes. The default `durationStyle="clock"` keeps the running clock with Start, Pause and Reset. The declarations identify the emitted type for each component.

`LiquidDateTimePicker` shows four scrolling columns by default. Set `dateStyle="inline"` and allow at least 510 CSS pixels of height for the calendar and time wheels together. Use local date parts to build values so a conversion to UTC cannot change the selected day.

To add a close button and a swatch that reopens the picker, use `colorStyle="sheet"`. The color picker keeps the selected alpha as you switch between Grid, Spectrum and Sliders. The **+** button saves a color with its opacity in the current picker. Save the bound string in your app for persistence across sessions. Smaller canvases show fewer swatches. To show both saved-color rows, reserve at least 478 CSS pixels of height inline or 514 CSS pixels in sheet mode.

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
- Supply a same-origin or CORS-enabled image URL, a `URL` object, or a local `Blob` as the backdrop. The optical renderer samples that image. Auto uses the CPU renderer with browser-composited panes when WebGPU is unavailable or the adapter reports fallback rendering. Set `renderer="webgpu"` to include software WebGPU adapters.
