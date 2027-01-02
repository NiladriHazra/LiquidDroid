# Glass around your own content

`GlassSurface` draws underneath ordinary HTML. Native buttons, links, inputs and keyboard focus keep working. `GlassGroup` joins nearby pieces into one shape. `GlassLens` adds a draggable selection or thumb. These entries load independently of Rune and require no WebAssembly.

Install the downloaded package with `npm install ./liquiddroid-web.tgz`. Use React 18 or newer for the React entry. The DOM entry has no React dependency.

## Build a dock

This example uses the packaged Lagoon wallpaper in a bundler that imports SVG URLs. An image in your public folder also works. The group measures its parent by default, so the background covers the same rectangle the renderer samples.

```tsx
'use client'

import { useState } from 'react'
import GlassSurface, { GlassGroup, GlassLens } from 'liquiddroid-web/surface'
import lagoon from 'liquiddroid-web/lagoon.svg'

export default function Dock() {
  const [tab, select] = useState(0)
  return (
    <section style={{ display: 'grid', placeItems: 'center', height: 360,
      background: 'url(' + lagoon + ') center / cover' }}>
      <GlassGroup backdrop={lagoon} merge={16} saturation={1.45}
        style={{ display: 'flex', gap: 12, width: 'min(374px, 96%)' }}>
        <GlassSurface width="calc(100% - 74px)" height={62} borderRadius={31}>
          <nav aria-label="Explore" style={{ display: 'flex', width: '100%', height: 54, padding: '0 4px' }}>
            {['Home', 'Listen', 'Saved'].map((name, i) => (
              <button key={name} type="button" aria-pressed={tab === i}
                style={{ flex: 1, padding: 0, background: 'none', border: 0,
                  borderRadius: 30, color: tab === i ? '#0054c2' : 'inherit' }}>
                {name}
              </button>
            ))}
          </nav>
          <GlassLens value={tab} onChange={select} />
        </GlassSurface>
        <GlassSurface width={62} height={62} borderRadius={31}>
          <button type="button" aria-label="Next tab" onClick={() => select((tab + 1) % 3)}
            style={{ color: 'inherit', background: 'none', border: 0, fontSize: 22 }}>→</button>
        </GlassSurface>
      </GlassGroup>
    </section>
  )
}
```

Both wrappers accept normal div attributes and forward their ref to that div. Keep the host background transparent. A surface with no layout overrides defaults to a centered 200 by 80 pixel box. Use `width` and `height` for pixel numbers or CSS sizes, or size the host in your own class or style.

### Choose the interaction

Place one `GlassLens` directly inside the surface, after its content. Use a numeric `value` and `onChange` to connect the lens to app state.

| Control | Selection |
| --- | --- |
| `tabs` (default), `segments` | Zero-based item index. The lens measures native buttons, links, tabs, radio items, options and elements marked `data-glass-item`. It previews a drag and commits on release. |
| `slider` | A number from 0 to 1. The callback fires while dragging. `--glass-fill` gives the distance to the center of the thumb in CSS pixels. |
| `switch` | 0 or 1. Click, drag, or use Space or Enter to toggle. |

Give sliders and switches an accessible name on the surface. Their controller supplies the role, keyboard handling and ARIA values. Horizontal arrows follow the text direction. Home and End reach the limits. Use `width`, `height` and `inset` on the lens to size a slider or switch thumb. An optional six-digit `tint` colors the selection. Optional lens children render as a clipped, inert copy of the selected design. Use `vibrant` to brighten that copy.

```tsx
export function Volume() {
  const [level, setLevel] = useState(0.62)
  return (
    <GlassSurface aria-label="Volume" width={256} height={44} borderRadius={22}>
      <span aria-hidden="true" style={{ position: 'absolute', zIndex: -1, left: 0,
        width: 'var(--glass-fill)', height: 5, background: '#087df6', borderRadius: 5 }} />
      <GlassLens control="slider" width={46} height={32} inset={6}
        value={level} onChange={setLevel} />
    </GlassSurface>
  )
}
```

## Plain JavaScript

Place `#tabs` with its native buttons and a second `#action` element inside a flex container named `#dock`. The same controllers power the React entry.

```js
import { mountGlassGroup, mountGlassSurface, mountGlassLens } from 'liquiddroid-web/surface-core'

const dock = document.querySelector('#dock')
const tabs = document.querySelector('#tabs')
const group = mountGlassGroup(dock, { backdrop: '/lagoon.svg', merge: 16 })
const bar = mountGlassSurface(tabs, { width: 300, height: 62, borderRadius: 31 })
const action = mountGlassSurface(document.querySelector('#action'), {
  width: 62, height: 62, borderRadius: 31
})
const lens = mountGlassLens(tabs, { value: 0, onChange: index => console.log(index) })

group.update({ frost: 5 })
lens.update({ value: 1 })

function unmount() {
  for (const part of [lens, action, bar, group]) part.destroy()
}
```

Without a bundler, import `./liquiddroid/surface-core.js` from the static package and supply the image URL shown on your scene. Updates merge changed settings. Set an option to `undefined` to restore its default. Call `update()` after a custom layout change or a new still canvas frame. Call `destroy()` before removing the associated element.

## Choose a backdrop

- For full refraction, supply a URL, `Blob`, image, video, canvas, or a scene element with an image. A React ref or getter can supply the element. Keep the image same-origin or enable CORS on its server. An unreadable image falls back to browser filtering and reports `onError`.
- Omit `backdrop` to look for a parent background image or overlapping media. Set `backdrop={null}` to use the browser compositor directly. Live HTML and CSS gradients bend in browsers with SVG backdrop displacement, including Chrome. Engines without this support, including WebKit, retain live backdrop blur and highlights. Arbitrary page content is never copied into a canvas.
- Use `backdropRoot` for a different image frame. It accepts an element, nearest ancestor selector, ref or getter. A supplied media element normally defines its own frame. Resize, scrolling and transform transitions refresh alignment.
- `backdropFit` accepts `cover`, `contain`, `fill`, `none` or `scale-down`. Match CSS position with fractions such as `[0.5, 0]` for center top. URL backgrounds default to centered cover. Image elements use computed object fit and percentage positioning.
- For a draggable pane, move the element with a transform and call `update()` after changing its position. The renderer can reuse a bounded part of a still image and share its rendering budget with other moving panes over the same image frame. It restores the resting resolution when the gesture and spring finish. Scrolling a pane and its backdrop together leaves the sampled pixels in place.
- A stationary surface reuses its sampled image patch and stops requesting animation frames. Actively playing videos refresh while visible. Enable `showFps` for a paint-rate badge or pass `onFrame` to receive the measured rate. The display returns to Idle after 400 milliseconds without a draw and the callback receives `null`.

## Style the selected item

The tabs lens updates three CSS properties as it moves. Use the accent from the host, the coverage percentage on each item and the lift on its label or icon. Leave the button itself at its original size so that its pointer target stays still.

```css
.dock button > :is(svg, span) {
  color: color-mix(in srgb, var(--glass-accent, currentColor) var(--glass-coverage, 0%), currentColor);
  scale: calc(1 + var(--glass-lift, 0));
}
```

The raised lens samples the original image and the illuminated rail. It reuses a stationary rail while you drag. A new image, geometry, explicit pointer lighting or a change in optical settings can redraw the rail. Reduced motion removes the lift and selects immediately.

The tab lens lifts the real row about its center. An existing CSS `scale` on the row takes priority. The raised lens preserves native buttons, click targets and focus. A canceled drag returns to the selected value and a new contact can interrupt that return. Use `reducedMotion` to stop the lift and spring.

## Tune the glass

Set shared optics and the backdrop on the group. Set size, radius, tint and elasticity on each piece. The group draws a single silhouette through the space between pieces. A gap larger than `merge` separates them.

| Setting | Behavior and default |
| --- | --- |
| `borderRadius`, `radius` | Rounded corners in pixels, default 28. `borderRadius` takes precedence. |
| `shape` | A transparent PNG or SVG URL defines a standalone outline. The image fits inside the surface and keeps its holes. |
| `merge` | Join nearby group members within 16 CSS pixels. Zero separates non-overlapping pieces. |
| `refraction`, `depth`, `zoom`, `dispersion` | Bend the rim, adjust bevel depth, magnify the face and separate colors. Defaults are 1, 20 pixels, 1 and 0. |
| `frost` | Diffusion strength, default 10. Zero leaves a clear image. Groups use the average short side of their controls to set diffusion. A row gap does not add blur. |
| `adaptive`, `tint`, `tintOpacity` | Adapt text to the sampled brightness by default. Use `auto` or a six-digit hex tint. The default tint strength is 0.7. |
| `shine`, `lightAngle`, `shadow` | Rim intensity, light direction in degrees and shadow strength. Defaults are 1, 0 and 0.5. |
| `saturation`, `brightness` | Color and luminance multipliers, both 1 by default. |
| `interactive`, `elasticity`, `followPointer` | Press feedback is enabled with a spring strength of 1. Pointer tracking is opt-in. `--glass-press` varies from 0 to 1. |
| `intro`, `introDelay` | Fade in on mount with a delay in seconds. Disable `intro` for immediate display. |
| `bare`, `cutout` | Use only the selection lens, or sample through an outer surface to the original scene. Both are off by default. |
| `opaque`, `reducedMotion` | Request a solid surface or stop spring motion. Browser preferences for increased contrast, reduced transparency and reduced motion take precedence. |
