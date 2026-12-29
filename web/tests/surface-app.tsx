import * as React from 'react'
import { createRoot } from 'react-dom/client'
import { GlassSurface } from 'liquiddroid-web/surface'
import { mountGlassSurface } from 'liquiddroid-web/surface-core'

const root = createRoot(document.querySelector('#app')!)
const errors: string[] = []
const report = (error: unknown) => errors.push(String(error))
const stage = React.createRef<HTMLDivElement>()
const pill = React.createRef<HTMLDivElement>()

function Controls() {
  const [selection, select] = React.useState('Explore')
  const photo = {
    backdrop: './pearl.png', backdropRoot: stage, radius: 48, tint: '#172739',
    tintOpacity: .55, saturation: 1.26, followPointer: true, refraction: 1,
    shadow: .66, frost: 2.5, onError: report,
  }
  return <div ref={stage} id="stage">
    <div className="controls">
      <GlassSurface {...photo} ref={pill} role="group" aria-label="Library" className="tabs">
        {['Explore', 'Listen', 'Saved'].map(name =>
          <button key={name} aria-pressed={name === selection}
            onClick={() => select(name)}>{name}</button>)}
      </GlassSurface>
      <GlassSurface {...photo} className="search">
        <button aria-label="Search" onClick={() => select('Search')}>
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor"
            strokeWidth="2.2" strokeLinecap="round">
            <circle cx="10" cy="10" r="6.5"/><path d="m15 15 6 6"/>
          </svg>
        </button>
      </GlassSurface>
    </div>
    <GlassSurface className="readout" radius={14} frost={9}>{selection}</GlassSurface>
  </div>
}

function probe() {
  const host = document.querySelector<HTMLDivElement>('#probe')!
  const image = document.createElement('canvas')
  image.width = 480
  image.height = 320
  const ctx = image.getContext('2d')!
  const pixels = ctx.createImageData(480, 320)
  for (let y = 0, i = 0; y < 320; y++) for (let x = 0; x < 480; x++, i += 4) {
    pixels.data.set([x % 255, y % 255, (x + y) % 255, 255], i)
  }
  ctx.putImageData(pixels, 0, 0)
  const url = image.toDataURL()
  const lens = mountGlassSurface(host, {
    backdrop: url, backdropRoot: '#grid', backdropFit: 'fill',
    radius: 40, refraction: 0, dispersion: 0, depth: 20, frost: 0, onError: report,
  })
  function read(x: number, y: number) {
    return Array.from(host.querySelector('canvas')!.getContext('2d')!.getImageData(x, y, 1, 1).data)
  }
  return { host, lens, read, url }
}
Object.assign(window, { stage, pill, probe, errors, mountGlassSurface, closeApp: () => root.unmount() })
root.render(<React.StrictMode><Controls/></React.StrictMode>)
