// Generate examples from public exports only. Never include local photo URLs,
// search queries, editor contents or other user-entered data in shared text.
export const artworkFiles={pearl:'pearl.png',ink:'ink.png',lagoon:'lagoon.svg'}
export const surfaceItem={id:'glass-surface',name:'Glass Surface',react:'GlassSurface',group:'Web',keywords:['react','custom','children','refraction','frost','dom','wrapper'],symbols:[]}
function optionsFor(item,settings,scene){
  const {merge,quality,...other}=settings
  if(item===surfaceItem){
    if(scene==='tabs')other.merge=merge
    if(scene==='wallpaper')other.radius=37
    return other
  }
  if(item.id==='dock')other.merge=merge
  if(quality!=='auto')other.quality=quality
  return other
}
function asset(file) {
  return artworkFiles[file]?'import wallpaper from \'liquiddroid-web/'+artworkFiles[file]+'\'':"const wallpaper = '/my-photo.jpg'"
}
export function reactExample(item,settings,art,pan=.5,scene='tabs'){
  const isSurface=item===surfaceItem
  const options=optionsFor(item,settings,scene)
  const controlled=item.initial!==undefined
  const props=Object.entries(options).map(([name,value])=>{
    if(value==null||typeof value==='function'||(!value&&typeof value==='boolean'&&!['interactive','adaptive','intro'].includes(name)))return ''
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
  if(scene!=='wallpaper')return surfaceReact(props,art,pan,scene)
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
export function domExample(settings,art,pan=.5,scene='tabs') {
  const file=artworkFiles[art]?'./liquiddroid/'+artworkFiles[art]:'/my-photo.jpg'
  const props=JSON.stringify({...optionsFor(surfaceItem,settings,scene),backdrop:file,backdropPosition:[pan,pan]},null,2)
  if(scene!=='wallpaper')return surfaceDOM(props,file,pan,scene)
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
export function aiExample(item,settings,art,pan,url,page,scene='tabs'){
  const source=reactExample(item,settings,art,pan,scene)
  const note=item===surfaceItem
    ? 'Keep the native controls and labels accessible. Match the parent wallpaper and background position for optical refraction.'
    : 'Keep the Rune canvas mounted across renders, serve its .wasm as application/wasm, and preserve the accessible controls.'
  return `Use LiquidDroid’s ${item.react} in this React 18+ project. Match these preview settings.
Preview: ${url}
Download the local package from ${page}
Inspect the package before installing with npm install ./liquiddroid-web.tgz.
${note} Respect reduced motion and reduced transparency.
${art==='file'?'Replace /my-photo.jpg with your own local image.\n':''}
`+source
}

// Keep the generated examples self-contained and usable in JSX and TSX.
// The same four paths are used for the matching framework-free buttons.
export const dockItems=[
  ['Home','M2 10.8 10.2 3a2.7 2.7 0 0 1 3.6 0L22 10.8V20a2 2 0 0 1-2 2h-5v-7H9v7H4a2 2 0 0 1-2-2Z'],
  ['Listen','M9 16V4l13-2v14.2C22 20 15 21 15 17c0-1.7 2-2.9 5-3.4V7.2l-9 1.5v10c0 3.8-7.6 5.1-7.6.8C3.4 17.7 5.4 16.5 9 16Z'],
  ['Saved','M12 22C10 19 .8 14.3.8 7.9.8 2.3 8-.4 12 5.6 16-.4 23.2 2.3 23.2 7.9 23.2 14.3 14 19 12 22Z'],
  ['Profile','M12 11a5.2 5.2 0 1 0 0-10.4A5.2 5.2 0 0 0 12 11ZM2.4 21C2 15.3 6.4 12.6 12 12.6s10 2.7 9.6 8.4c0 2-19.2 2-19.2 0Z'],
]
const searchPath='M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6'
function icon(path,jsx=false,solid=false){
  const attrs=jsx?'strokeWidth="2" strokeLinejoin="round" strokeLinecap="round"':
    'stroke-width="2" stroke-linejoin="round" stroke-linecap="round"'
  const paint=solid?'fill="currentColor"':'fill="none" stroke="currentColor" '+attrs
  return `<svg aria-hidden="true" width="22" height="22" viewBox="0 0 24 24" ${paint}><path d=${path}/></svg>`
}
function surfaceReact(props,art,pan,scene){
  const dock=scene==='tabs', slider=scene==='slider', shape=scene==='shape'
  const position=Math.round(pan*100)+'%'
  const optics=`backdrop={wallpaper} backdropPosition={[${pan}, ${pan}]}
        ${props.join('\n        ')}`
  const state=dock?`  const [tab, setTab] = useState(0)
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const searchId = useId()
  const results = items.filter(([name]) => name.toLowerCase().includes(query.toLowerCase().trim()))
  function close() {
    setOpen(false)
    setQuery('')
    document.getElementById(searchId)?.focus()
  }
`:shape?'':`  const [value, setValue] = useState(${slider?'0.62':'1'})
`
  let demo
  if(dock)demo=`      {open && (
        <div role="search" style={{ background: 'white', color: '#17181d', padding: 12, borderRadius: 16 }}
          onKeyDown={event => { if (event.key === 'Escape') close() }}>
          <input type="search" aria-label="Find destination" autoFocus placeholder="Search"
            value={query} onChange={event => setQuery(event.currentTarget.value)} />
          <div aria-live="polite">
            {!results.length && 'No matches'}
            {results.map(item => (
              <button type="button" key={item[0]} onClick={() => { setTab(items.indexOf(item)); close() }}>
                {item[0]}
              </button>
            ))}
          </div>
        </div>
      )}
      <GlassGroup
        ${optics}
        style={{ display: 'flex', gap: 12, width: 'min(374px, calc(100% - 20px))' }}
      >
        <GlassSurface width="calc(100% - 74px)" height={62} borderRadius={31}>
          <nav aria-label="Destinations" style={{ display: 'flex', width: '100%', height: 54, padding: '0 4px' }}>
            {items.map(([name, path], i) => (
              <button type="button" key={name} aria-pressed={tab === i}
                style={{ ...button, flex: 1, minWidth: 0, color: tab === i ? '#0054c2' : 'inherit' }}>
                ${icon('{path}',true,true)}
                {name}
              </button>
            ))}
          </nav>
          <GlassLens value={tab} onChange={setTab} />
        </GlassSurface>
        <GlassSurface width={62} height={62} borderRadius={31}>
          <button type="button" id={searchId} aria-label="Search" aria-expanded={open}
            style={{ ...button, width: '100%', height: '100%' }} onClick={() => open ? close() : setOpen(true)}>
            ${icon('"'+searchPath+'"',true)}
          </button>
        </GlassSurface>
      </GlassGroup>`
  else if(shape)demo=`      <GlassSurface role="img" aria-label="LiquidDroid glass mark"
        width={222} height={222} shape={mark}
        ${optics}
      />`
  else demo=`      <output style={{ background: '#111b', color: 'white', padding: '5px 12px', borderRadius: 15 }}>
        ${slider?"Volume {Math.round(value * 100)}%":"Sound {value ? 'on' : 'off'}"}
      </output>
      <GlassSurface aria-label="${slider?'Volume':'Sound'}" width={${slider?256:92}} height={${slider?44:54}} borderRadius={${slider?22:27}}
        ${optics}
      >
        <span aria-hidden="true" style={{ position: 'absolute', zIndex: -1, borderRadius: 99,
          ${slider?`left: 14, right: 14, height: 5,
          background: 'linear-gradient(90deg, #087df6 calc(var(--glass-fill) - 14px), #ffffff70 0)'`:
            `inset: 1, background: value ? '#26c963dc' : 'transparent'`} }} />
        <GlassLens control="${slider?'slider':'switch'}" width={${slider?46:48}} height={${slider?32:42}}
          inset={6} value={value} onChange={setValue} />
      </GlassSurface>`
  return `'use client'

${shape?"import mark from 'liquiddroid-web/mark.svg'":"import { "+(dock?'useId, ':'')+"useState } from 'react'"}
import { GlassSurface${dock?', GlassGroup':''}${shape?'':', GlassLens'} } from 'liquiddroid-web/surface'
${asset(art)}
${dock?`
const items = [
${dockItems.map(row=>'  '+JSON.stringify(row)+',').join('\n')}
]
const button = {
  display: 'grid', placeItems: 'center', alignContent: 'center', gap: 2, padding: 0,
  font: '600 11px system-ui', border: 0, borderRadius: 30, cursor: 'pointer',
  background: 'transparent', color: 'inherit'
}
`:''}
export default function Example() {
${state}  return (
    <section style={{ display: 'flex', flexDirection: 'column', alignItems: 'center',
      justifyContent: '${dock?'flex-end':'center'}', gap: 12, height: 480, paddingBottom: ${dock?30:0},
      boxSizing: 'border-box', background: 'url(' + wallpaper + ') ${position} ${position} / cover' }}>
${demo}
    </section>
  )
}`
}

function surfaceDOM(props,file,pan,scene){
  const dock=scene==='tabs', slider=scene==='slider', shape=scene==='shape'
  const position=Math.round(pan*100)+'%'
  let markup,script
  if(dock){
    markup=`  <div role="search" id="finder" hidden style="background:white;color:#141518;padding:12px;border-radius:16px">
    <input type="search" aria-label="Find destination" placeholder="Search">
    <div aria-live="polite"></div>
  </div>
  <div id="dock" style="display:flex;gap:12px;width:min(374px, calc(100% - 20px))">
    <nav id="glass" aria-label="Destinations" style="box-sizing:border-box;display:flex;padding:4px">
${dockItems.map(([name,path])=>`      <button type="button">${icon('"'+path+'"',false,true)}${name}</button>`).join('\n')}
    </nav>
    <div id="action">
      <button type="button" aria-label="Search" aria-expanded="false">${icon('"'+searchPath+'"')}</button>
    </div>
  </div>
  <style>
    #dock button { display:grid;place-items:center;align-content:center;gap:2px;
      flex:1;min-width:0;background:transparent;color:inherit;border:0;border-radius:30px;
      padding:0;font:600 11px system-ui;cursor:pointer }
    #dock button[aria-pressed=true] { color:#0054c2 }
    #action button { width:100%;height:100% }
  </style>`
    script=`  const group = mountGlassGroup(document.querySelector('#dock'), options)
  const tabs = mountGlassSurface(el, { width: 'calc(100% - 74px)', height: 62, borderRadius: 31 })
  const action = mountGlassSurface(document.querySelector('#action'), { width: 62, height: 62, borderRadius: 31 })
  const lens = mountGlassLens(el, { value: 0 })
  const search = document.querySelector('#action button')
  const panel = document.querySelector('#finder')
  const input = panel.querySelector('input')
  const results = panel.querySelector('[aria-live]')
  function toggle() {
    panel.hidden = !panel.hidden
    search.setAttribute('aria-expanded', String(!panel.hidden))
    input.value = ''
    filter()
    if (panel.hidden) search.focus()
    else input.focus()
  }
  function filter() {
    results.replaceChildren()
    el.querySelectorAll('button').forEach((button, value) => {
      const label = button.textContent.trim()
      if (!label.toLowerCase().includes(input.value.toLowerCase().trim())) return
      const match = document.createElement('button')
      match.type = 'button'
      match.textContent = label
      match.onclick = () => { lens.update({ value }); toggle() }
      results.append(match)
    })
    if (!results.childElementCount) results.textContent = 'No matches'
  }
  input.oninput = filter
  search.onclick = toggle
  panel.onkeydown = event => { if (event.key === 'Escape') toggle() }

  // When removing this scene, call destroy() on lens, tabs, action and group.`
  }else if(shape){
    markup='  <div id="glass" role="img" aria-label="LiquidDroid glass mark"></div>'
    script=`  const surface = mountGlassSurface(el, {
    ...options, shape: './liquiddroid/mark.svg', width: 222, height: 222
  })

  // Call surface.destroy() when removing the scene.`
  }else{
    markup=`  <output style="background:#111b;color:white;padding:5px 12px;border-radius:15px"></output>
  <div id="glass" aria-label="${slider?'Volume':'Sound'}">
    <span id="track" aria-hidden="true" style="position:absolute;z-index:-1;border-radius:99px;${slider?'left:14px;right:14px;top:calc(50% - 2.5px);height:5px;background:linear-gradient(90deg,#087df6 calc(var(--glass-fill) - 14px),#ffffff70 0)':'inset:1px'}"></span>
  </div>`
    script=`  const surface = mountGlassSurface(el, {
    ...options, width: ${slider?256:92}, height: ${slider?44:54}, borderRadius: ${slider?22:27}
  })
  function display(value) {
    el.previousElementSibling.value = ${slider?"'Volume ' + Math.round(value * 100) + '%'":"'Sound ' + (value ? 'on' : 'off')"}
${slider?'':"    el.querySelector('#track').style.background = value ? '#26c963dc' : 'transparent'\n"}  }
  const value = ${slider?'0.62':'1'}
  const lens = mountGlassLens(el, {
    control: '${slider?'slider':'switch'}', value, onChange: display, width: ${slider?46:48}, height: ${slider?32:42}, inset: 6
  })
  display(value)

  // Call lens.destroy() and surface.destroy() when removing this scene.`
  }
  return `<section style="display:flex;flex-direction:column;align-items:center;justify-content:${dock?'flex-end':'center'};
  gap:12px;height:480px;padding-bottom:${dock?'30px':'0'};box-sizing:border-box;background:url(${file}) ${position} ${position}/cover">
${markup}
</section>

<script type="module">
  import { mountGlassSurface${dock?', mountGlassGroup':''}${shape?'':', mountGlassLens'} } from './liquiddroid/surface-core.js'
  const el = document.querySelector('#glass')
  const options = ${props.replaceAll('\n','\n  ')}
${script}
</script>`
}
