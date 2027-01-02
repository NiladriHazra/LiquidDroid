import * as React from 'react'
import { createRoot } from 'react-dom/client'
import GlassSurface, { GlassGroup, GlassLens } from 'liquiddroid-web/surface'
import { mountGlassSurface, mountGlassGroup, mountGlassLens } from 'liquiddroid-web/surface-core'

const root = createRoot(document.querySelector('#app')!)
const errors: string[] = []
const report = (error: unknown) => errors.push(String(error))
const stage = React.createRef<HTMLDivElement>()
const pill = React.createRef<HTMLDivElement>()

function Controls({follow = true, offset = 0}) {
  const names = ['Explore', 'Listen', 'Saved']
  const [index, setIndex] = React.useState(0)
  const [selection, select] = React.useState('Explore')
  const photo = {
    backdrop: './pearl.png', backdropRoot: stage, radius: 48, tint: '#172739',
    tintOpacity: .55, saturation: 1.26, followPointer: follow, refraction: 1,
    shadow: .66, frost: 2.5, onError: report,
  }
  return <div ref={stage} id="stage" data-follow={String(follow)}>
    <GlassSurface className="plate" backdrop={stage} width={320} height={72} borderRadius={40}
      intro={false} style={{position:'absolute',bottom:8}}>Plate</GlassSurface>
    <GlassGroup className="controls" {...photo} merge={18} intro={false}
      style={{ transform: offset ? 'translateX('+offset+'px)' : undefined }}>
      <GlassSurface ref={pill} role="group" aria-label="Library" className="tabs"
        width={360} height={64} borderRadius={32} intro={false}>
        <nav style={{display:'flex', gap:2}}>
          {names.map(name => <button key={name}>{name}</button>)}
        </nav>
        <GlassLens value={index} onChange={i => { setIndex(i); select(names[i]) }}/>
      </GlassSurface>
      <GlassSurface className="search" width={64} height={64} borderRadius={32} intro={false}>
        <button aria-label="Search" onClick={() => select('Search')}>
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor"
            strokeWidth="2.2" strokeLinecap="round">
            <circle cx="10" cy="10" r="6.5"/><path d="m15 15 6 6"/>
          </svg>
        </button>
      </GlassSurface>
    </GlassGroup>
    <GlassSurface className="readout" backdrop={null} radius={14} frost={9}>{selection}</GlassSurface>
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
    // The coordinate probe reads transmitted pixels without the adaptive tint.
    radius: 40, refraction: 0, dispersion: 0, depth: 20, frost: 0, tintOpacity: 0, shine: 0, onError: report,
  })
  function read(x: number, y: number) {
    return Array.from(host.querySelector('canvas')!.getContext('2d')!.getImageData(x, y, 1, 1).data)
  }
  return { host, lens, read, url }
}
const renderControls = (follow = true, offset = 0) =>
  root.render(<React.StrictMode><Controls follow={follow} offset={offset}/></React.StrictMode>)
Object.assign(window, { stage, pill, probe, errors, renderControls, mountGlassSurface, mountGlassGroup, mountGlassLens, closeApp: () => root.unmount() })
renderControls()
