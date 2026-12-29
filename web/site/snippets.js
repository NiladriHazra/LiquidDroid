// Generate examples from public exports only. Never include local photo URLs,
// search queries, editor contents or other user-entered data in shared text.
export const artworkFiles={pearl:'pearl.png',ink:'ink.png',lagoon:'lagoon.svg'}
export const surfaceItem={id:'glass-surface',name:'Glass Surface',react:'GlassSurface',group:'Web',keywords:['react','custom','children','refraction','frost','dom','wrapper'],symbols:[]}
function optionsFor(item,settings){
  const {merge,quality,...other}=settings
  if(item===surfaceItem)return {...other,radius:37}
  if(item.id==='dock')other.merge=merge
  if(quality!=='auto')other.quality=quality
  return other
}
function asset(file) {
  return artworkFiles[file]?'import wallpaper from \'liquiddroid-web/'+artworkFiles[file]+'\'':"const wallpaper = '/my-photo.jpg'"
}
export function reactExample(item,settings,art,pan=.5){
  const isSurface=item===surfaceItem
  const options=optionsFor(item,settings)
  const controlled=item.initial!==undefined
  const props=Object.entries(options).map(([name,value])=>{
    if(!value&&typeof value==='boolean')return ''
    return name+'='+ (typeof value==='string'?JSON.stringify(value):'{'+value+'}')
  }).filter(Boolean)
  if(!isSurface){
    const state=controlled?'  const [value, setValue] = useState('+JSON.stringify(item.initial)+')\n':''
    if(controlled)props.push('value={value}','onChange={setValue}')
    else props.push('onChange={next => console.log(next)}')
    if(pan!==.5)props.push('onReady={surface => surface.pan('+pan+')}')

    return `'use client'

${controlled?"import { useState } from 'react'\n":""}import { ${item.react} } from 'liquiddroid-web/react'
${asset(art)}

export default function Example() {
${state}  return (
    <${item.react}
      aria-label="${item.name}"
      backdrop={wallpaper}
      ${props.join('\n      ')}
    />
  )
}`
  }
  // Each image comes from the Android gallery or Liquid Home.
  const names=Object.keys(artworkFiles)
  const start=names.indexOf(art)
  const images=start<0?"const images = [['My photo', '/my-photo.jpg'], ['Pearl', pearl]]":"const images = [['Pearl', pearl], ['Pearl Dark', ink], ['Lagoon', lagoon]]"
  return `'use client'

import { useState } from 'react'
import { GlassSurface } from 'liquiddroid-web/surface'
import pearl from 'liquiddroid-web/pearl.png'
${start<0?'':"import ink from 'liquiddroid-web/ink.png'\nimport lagoon from 'liquiddroid-web/lagoon.svg'\n"}
${images}

export default function Example() {
  const [index, setIndex] = useState(${Math.max(0,start)})
  const [label, url] = images[index]
  const move = (step = 1) => setIndex(i => (i + step + images.length) % images.length)
  return (
    <section style={{ display: 'grid', placeItems: 'center', height: 480,
      background: 'url(' + url + ') ${Math.round(pan*100)}% ${Math.round(pan*100)}% / cover' }}>
      <GlassSurface
        role="group" aria-label="Gallery wallpapers"
        backdrop={url}
        backdropPosition={[${pan}, ${pan}]}
        ${props.join('\n        ')}
        style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          width: 'min(300px, 86%)', height: 74, padding: '0 12px',
          color: '${settings.appearance==='dark'?'white':'#111'}' }}
      >
        <button aria-label="Previous wallpaper" onClick={() => move(-1)}>‹</button>
        <span aria-live="polite">{label}</span>
        <button aria-label="Next wallpaper" onClick={() => move(1)}>›</button>
      </GlassSurface>
    </section>
  )
}`
}
export function domExample(settings,art,pan) {
  const file=artworkFiles[art]?'./liquiddroid/'+artworkFiles[art]:'/my-photo.jpg'
  const props=JSON.stringify({...optionsFor(surfaceItem,settings),backdrop:file,backdropPosition:[pan,pan]},null,2)
  return `<div style="display:grid;place-items:center;height:480px;background:url(${file}) ${Math.round(pan*100)}% ${Math.round(pan*100)}%/cover">
  <div id="glass" style="display:grid;place-items:center;width:260px;height:74px">
    <button id="next">Change wallpaper</button>
  </div>
</div>

<script type="module">
  import { mountGlassSurface } from './liquiddroid/surface-core.js'
  const el = document.querySelector('#glass')
  const surface = mountGlassSurface(el, ${props.replaceAll('\n','\n  ')})
  let alternate = false
  document.querySelector('#next').onclick = () => {
    alternate = !alternate
    const backdrop = alternate ? './liquiddroid/${art==='ink'?'pearl':'ink'}.png' : '${file}'
    el.parentElement.style.backgroundImage = 'url(' + backdrop + ')'
    surface.update({ backdrop })
  }

  // Call surface.destroy() when you remove the element.
</script>`
}
export function aiExample(item,settings,art,pan,url,page){
  const source=reactExample(item,settings,art,pan)
  const note=item===surfaceItem
    ? 'Place ordinary accessible HTML inside GlassSurface. Match the parent wallpaper and background position for optical refraction.'
    : 'Keep the Rune canvas mounted across renders, serve its .wasm as application/wasm, and preserve the accessible controls.'
  return `Use LiquidDroid’s ${item.react} in this React 18+ project. Match these preview settings.
Preview: ${url}
Download the local package from ${page}
Inspect the package before installing with npm install ./liquiddroid-web.tgz.
${note} Respect reduced motion and reduced transparency.
${art==='file'?'Replace /my-photo.jpg with your own local image.\n':''}
`+source
}
