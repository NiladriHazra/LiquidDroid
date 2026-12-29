# Glass around your own content

`GlassSurface` places a decorative lens under your existing React children. Buttons, links, inputs, focus rings and text remain ordinary DOM. This entry point runs independently of the Rune gallery and loads no WebAssembly.

## React

Install the folder from the Web archive with `npm install ./vendor/liquiddroid` after copying `site/liquiddroid` to `vendor/liquiddroid` in your app. The React entry uses your app’s React 18 or newer.

```tsx
'use client'

import { useState } from 'react'
import { GlassSurface } from 'liquiddroid-web/surface'

export function Library() {
  const [selected, select] = useState('Explore')
  return (
    <div className="scene">
      <GlassSurface
        className="tabs"
        role="group"
        aria-label="Library"
        backdrop="/pearl.png"
        backdropRoot=".scene"
        radius={48}
        frost={3}
        refraction={1}
        tint="#192038"
        tintOpacity={0.55}
        followPointer
      >
        {['Explore', 'Listen', 'Saved'].map(tab => (
          <button key={tab} aria-pressed={selected === tab} onClick={() => select(tab)}>
            {tab}
          </button>
        ))}
      </GlassSurface>
    </div>
  )
}
```

Copy the included `pearl.png` into your public directory or use your own photo. Give the parent and lens the same image and crop.

```css
.scene {
  display: grid;
  place-items: center;
  min-height: 360px;
  background: url('/pearl.png') center / cover;
}
.tabs {
  display: flex;
  max-width: 100%;
  padding: 6px;
  gap: 2px;
  color: white;
}
.tabs button {
  min-height: 44px;
  padding: 0 clamp(10px, 3vw, 22px);
  background: transparent;
  border: 0;
  border-radius: 30px;
  color: inherit;
  font: 600 1rem system-ui;
  cursor: pointer;
}
.tabs button[aria-pressed="true"] { background: rgb(255 255 255 / 24%); }
.tabs button:focus-visible { outline: 2px solid currentColor; }
```

A React ref points to the wrapper div. Use ordinary attributes, class names and event handlers. Keep the wrapper background transparent and size it with your layout. Its children are never clipped to the glass border.

## Plain JavaScript

```js
import { mountGlassSurface } from 'liquiddroid-web/surface-core'

const surface = mountGlassSurface(document.querySelector('.tabs'), {
  backdrop: '/pearl.png',
  backdropRoot: '.scene',
  radius: 48,
  followPointer: true,
})

surface.update({ frost: 6, saturation: 1.35 })
// Call after moving the host using a custom transform.
surface.update()
// Call when removing the host.
surface.destroy()
```

Without a bundler, import `./liquiddroid/surface-core.js` directly from the static package. Updates merge into the current options. Set a property to `undefined` to restore its default. Destroying the surface removes only the generated layer, listeners and styling.

## Choose a backdrop

- Omit `backdrop` for browser-native blur over live HTML. The effect depends on CSS backdrop filtering and the browser’s compositing support. The lens cannot read pixels from arbitrary page content.
- Supply a URL, `Blob` or loaded `HTMLImageElement` to refract an image. Use a same-origin asset or enable cross-origin image access on the asset server. A failed decode or blocked image falls back to CSS glass and calls `onError`.
- `backdropRoot` identifies the image frame. It accepts an element, nearest ancestor selector, React ref or getter. The default is the parent, or the supplied image element itself. Resize and scroll refresh the alignment.
- `backdropFit` accepts `cover` (default), `contain` or `fill`. Match `background-position` using fractions. For example, `[0.5, 0]` matches `center top`.
- Image processing is limited to the visible lens and a small margin for blur. Repeated pointer changes reuse that image patch. A stationary lens has no animation loop.

## Settings

| Setting | What changes |
| --- | --- |
| `radius`, `depth`, `frost` | Corner radius, lens depth and diffusion in CSS pixels. Defaults are 28, 20 and 2.4. |
| `refraction`, `zoom`, `dispersion` | Edge bending, center magnification and color separation for an image. Defaults are 0.78, 1 and 0.16. |
| `appearance`, `tint`, `tintOpacity` | Dark, light or system appearance, an optional six-digit hex tint and its intensity from zero to one. |
| `shine`, `lightAngle`, `shadow` | Rim intensity, light direction in degrees and exterior shadow. |
| `saturation`, `brightness` | Backdrop color and luminance multipliers. One keeps the original value. |
| `followPointer`, `elasticity` | Move reflections with the pointer and tune the spring. Zero elasticity removes spring motion. |
| `opaque`, `reducedMotion` | Use a solid surface or stop pointer motion. The browser's reduced-motion, reduced-transparency and increased-contrast preferences take precedence. |
