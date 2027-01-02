// Generate examples from public exports only. Never include local photo URLs,
// search queries, editor contents or other user-entered data in shared text.
import {actionSpec,bindAction,buttons,photoIcons,singleMarkup,photoCSS,plainCSS} from './photo-buttons.js'

export const artworkFiles={pearl:'pearl.png',ink:'ink.png',lagoon:'lagoon.svg',glacier:'glacier.webp',grouped:'grouped.svg'}
// A grouped list uses a flat system background. Leave it available to
// the inspector, but keep the slideshow on images the glass can refract.
export const wallpapers=['pearl','ink','lagoon','glacier']
const rotation=art=>art==='grouped'?[...wallpapers,art]:wallpapers
export const artworkNames={pearl:'Pearl',ink:'Pearl Dark',lagoon:'Lagoon',glacier:'Glacier',grouped:'Grouped',file:'Your photo'}
import {surfaceItem} from './surface-items.js'
export {surfaceItem}
function optionsFor(item,settings,scene){
  const {merge,quality,...other}=settings
  if(!!item.scene){
    delete other.galleryStyle
    if(scene==='tabs')other.merge=merge
    if(scene==='wallpaper')other.radius=37
    return other
  }
  if(item.id==='dock'&&other.galleryStyle!=='mobile')other.merge=merge
  if(quality!=='auto')other.quality=quality
  return other
}
function asset(file) {
  return artworkFiles[file]?'import wallpaper from \'liquiddroid-web/'+artworkFiles[file]+'\'':"const wallpaper = '/my-photo.jpg'"
}
function initialState(value){
  if(typeof value!=='string'||!value.startsWith('YYYY-'))return JSON.stringify(value)
  const day=value.includes('DD')?" + '-' + String(now.getDate()).padStart(2, '0')":''
  const time=value.includes('T')?" + 'T08:30'":''
  return `() => {
    const now = new Date()
    const month = String(now.getMonth() + 1).padStart(2, '0')
    return now.getFullYear() + '-' + month${day}${time}
  }`
}
const mobileInitial={
  calendar:'2027-06-16', date:'2027-06-16', 'date-time':'2027-06-16T09:30','month-year':'2027-06',time:'09:30',
  color:'#fe6250','color-well':'#5e30eb',wheel:4,
  app:false,'wallpaper-layer':0,scaffold:-1,slider:.3,'adaptive-slider':.5,'volume-slider':.3,stepper:2,select:1,editor:'Morning on the coast'}
export function reactExample(item,settings,art,pan=.5,scene=item.scene){
  const isSurface=!!item.scene
  const options=optionsFor(item,settings,scene)
  const initial=options.durationStyle==='wheels'?(item.id==='timer'?4530:5400):
    options.galleryStyle==='mobile'?(mobileInitial[item.id]??item.initial):item.initial
  const controlled=initial!==undefined
  const props=Object.entries(options).map(([name,value])=>{
    if(value==null||typeof value==='function'||(!value&&typeof value==='boolean'&&!['interactive','adaptive','intro'].includes(name)))return ''
    return name+'='+ (typeof value==='string'?JSON.stringify(value):'{'+value+'}')
  }).filter(Boolean)
  if(!isSurface){
    const state=controlled?'  const [value, setValue] = useState('+initialState(initial)+')\n':''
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
  if(scene==='plain'||buttons[scene])return singleReact(props,art,pan,scene)
  if(scene!=='wallpaper')return surfaceReact(props,art,pan,scene)
  // Keep the initial image and carousel order consistent with the gallery.
  const names=rotation(art)
  const start=names.indexOf(art)
  const images=start<0?"const images = [['My photo', '/my-photo.jpg'], ['Pearl', pearl]]":
    'const images = ['+names.map(name=>"['"+artworkNames[name]+"', "+name+"]").join(', ')+']'
  return `'use client'

import { useState } from 'react'
import { GlassSurface } from 'liquiddroid-web/surface'
import pearl from 'liquiddroid-web/pearl.png'
${start<0?'':names.slice(1).map(name=>`import ${name} from 'liquiddroid-web/${artworkFiles[name]}'`).join('\n')+'\n'}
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
export function domExample(settings,art,pan=.5,scene='plain') {
  const file=artworkFiles[art]?'./liquiddroid/'+artworkFiles[art]:'/my-photo.jpg'
  const props=JSON.stringify({...optionsFor(surfaceItem,settings,scene),backdrop:file,backdropPosition:[pan,pan]},null,2)
  if(scene==='plain'||buttons[scene])return singleDOM(props,file,pan,scene)
  if(scene!=='wallpaper')return surfaceDOM(props,file,pan,scene)
  const images=rotation(art).map(name=>[artworkNames[name],'./liquiddroid/'+artworkFiles[name]])
  if(!artworkFiles[art])images.unshift(['My photo',file])
  const start=images.findIndex(([,src])=>src===file)
  return `<div style="display:grid;place-items:center;height:480px;background:url(${file}) ${Math.round(pan*100)}% ${Math.round(pan*100)}%/cover">
  <div id="glass" role="group" aria-label="Gallery wallpapers"
       style="display:flex;align-items:center;justify-content:space-between;width:min(300px,86%);height:74px">
    <button id="previous" aria-label="Previous wallpaper">‹</button>
    <span aria-live="polite">${images[start][0]}</span>
    <button id="next" aria-label="Next wallpaper">›</button>
  </div>
</div>

<script type="module">
  import { mountGlassSurface } from './liquiddroid/surface-core.js'
  const el = document.querySelector('#glass')
  const surface = mountGlassSurface(el, ${props.replaceAll('\n','\n  ')})
  const images = ${JSON.stringify(images)}
  let index = ${start}
  function move(step) {
    index = (index + step + images.length) % images.length
    const [label, backdrop] = images[index]
    el.querySelector('span[aria-live]').textContent = label
    el.parentElement.style.backgroundImage = 'url(' + backdrop + ')'
    surface.update({ backdrop })
  }
  el.querySelector('#previous').onclick = () => move(-1)
  el.querySelector('#next').onclick = () => move(1)

  // Call surface.destroy() when you remove the element.
</script>`
}
export function aiExample(item,settings,art,pan,url,page,scene=item.scene){
  const source=reactExample(item,settings,art,pan,scene)
  const note=!!item.scene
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
// The live dock, the React example and the DOM example share their
// sizing rules. The container follows the host even inside a narrow embed.
export const dockCSS=`.lens-set {
  --height:62px; --size:25px; --label:12px; --pad:4px; --gap:12px;
  width:min(440px,100% - 32px); display:flex; gap:var(--gap); align-items:center;
  isolation:isolate; font-family:'DM Sans',system-ui,-apple-system,sans-serif
}
.lens-set .lens-tabs { flex:1; min-width:0; display:grid; align-items:center; height:var(--height) }
.lens-set .lens-search { height:calc(var(--height) + 2px); aspect-ratio:1; flex:none }
.lens-set nav {
  box-sizing:border-box; display:flex; margin:0; width:100%; min-width:0;
  height:calc(var(--height) - 2 * var(--pad)); padding:0 var(--pad)
}
.lens-set button {
  display:flex; flex:1; align-items:center; justify-content:center; flex-direction:column;
  color:inherit; min-width:0; gap:3px; font:580 var(--label)/1.15 'DM Sans',system-ui,sans-serif;
  letter-spacing:-.012em; border-radius:100px; border:none; background:transparent;
  padding:0; cursor:pointer; touch-action:pan-y pinch-zoom; -webkit-tap-highlight-color:transparent
}
.lens-set button:enabled:active { transform:none }
.lens-set button:focus-visible { outline:2px solid currentColor; outline-offset:-3px }
.lens-set nav button > * {
  color:color-mix(in srgb,var(--glass-accent,currentColor)
    calc(var(--glass-coverage,0%) * (1 - var(--glass-press,0))),currentColor)
}
.lens-set nav svg { width:var(--size); height:var(--size); fill:currentColor }
.lens-set .lens-search button { width:100%; height:100%; padding:0 }
.lens-set .lens-search svg { width:min(26px,45%); height:auto; aspect-ratio:1; fill:none; stroke:currentColor; stroke-width:1.95; stroke-linecap:round }
@media (prefers-reduced-motion:no-preference) {
  .lens-set .lens-search {
    --ease:cubic-bezier(.2,.85,.2,1); transform-origin:right center;
    transition:translate .26s var(--ease),scale .26s var(--ease)
  }
  .lens-set:dir(rtl) .lens-search { transform-origin:left center }
  .lens-set .lens-search svg { transition:scale .26s var(--ease) }
  .lens-set:has([data-glass-edge="end"]) .lens-search {
    translate:calc(-1 * var(--gap)); scale:1.28 1
  }
  .lens-set:dir(rtl):has([data-glass-edge="end"]) .lens-search { translate:var(--gap) }
  .lens-set:has([data-glass-edge="end"]) .lens-search svg { scale:.78125 1 }
}
@container (max-width:385px) {
  .lens-set { --height:56px; --size:23px; --label:11px; --pad:3px; --gap:8px; width:calc(100% - 22px) }
}
@container (max-width:294px) {
  .lens-set { --height:50px; --size:21px; --label:10px; --pad:2px; --gap:6px; width:calc(100% - 12px) }
}`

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
      <style>{\`${dockCSS}\`}</style>
      <GlassGroup
        ${optics}
        className="lens-set"
      >
        <GlassSurface className="lens-tabs" borderRadius={50}>
          <nav aria-label="Destinations">
            {items.map(([name, path], i) => (
              <button type="button" key={name} aria-pressed={tab === i}>
                ${icon('{path}',true,true)}
                <span>{name}</span>
              </button>
            ))}
          </nav>
          <GlassLens value={tab} onChange={setTab} />
        </GlassSurface>
        <GlassSurface className="lens-search" borderRadius={50}>
          <button type="button" id={searchId} aria-label="Search" aria-expanded={open}
            onClick={() => open ? close() : setOpen(true)}>
            ${icon('"'+searchPath+'"',true)}
          </button>
        </GlassSurface>
      </GlassGroup>`
  else if(shape)demo=`      <GlassSurface role="img" aria-label="LiquidDroid glass mark"
        width={280} height={280} shape={mark}
        ${optics}
      />`
  else demo=`      <output style={{ background: '#111b', color: 'white', padding: '5px 12px', borderRadius: 15 }}>
        ${slider?"Volume {Math.round(value * 100)}%":"Sound {value ? 'on' : 'off'}"}
      </output>
      <GlassSurface aria-label="${slider?'Volume':'Sound'}" width={${slider?256:92}} height={${slider?44:54}} borderRadius={${slider?22:27}}
        ${optics}
      >
        <span aria-hidden="true" style={{ position: 'absolute', zIndex: -1, borderRadius: 99,
          ${slider?`inset: 0, background: 'linear-gradient(to right, #ffffffa3 var(--glass-fill), transparent var(--glass-fill))'`:
            `inset: 1, background: value ? '#2ad275dd' : '#12162350'`} }} />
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

`:''}
export default function Example() {
${state}  return (
    <section style={{ display: 'flex', flexDirection: 'column', alignItems: 'center',
      ${dock?"justifyContent: 'flex-end', paddingBottom: 58":"justifyContent: 'center'"}, gap: 12, height: 480, containerType: 'inline-size',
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
  <style>${dockCSS}</style>
  <div id="dock" class="lens-set">
    <div id="glass" class="lens-tabs">
      <nav aria-label="Destinations">
${dockItems.map(([name,path])=>`      <button type="button">${icon('"'+path+'"',false,true)}<span>${name}</span></button>`).join('\n')}
      </nav>
    </div>
    <div id="action" class="lens-search">
      <button type="button" aria-label="Search" aria-expanded="false">${icon('"'+searchPath+'"')}</button>
    </div>
  </div>`
    script=`  const group = mountGlassGroup(document.querySelector('#dock'), options)
  const tabs = mountGlassSurface(el, { borderRadius: 50 })
  const action = mountGlassSurface(document.querySelector('#action'), { borderRadius: 50 })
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
    ...options, shape: './liquiddroid/mark.svg', width: 280, height: 280
  })

  // Call surface.destroy() when removing the scene.`
  }else{
    markup=`  <output style="background:#111b;color:white;padding:5px 12px;border-radius:15px"></output>
  <div id="glass" aria-label="${slider?'Volume':'Sound'}">
    <span id="track" aria-hidden="true" style="position:absolute;z-index:-1;border-radius:99px;${slider?'inset:0;background:linear-gradient(to right,#ffffffa3 var(--glass-fill),transparent var(--glass-fill))':'inset:1px'}"></span>
  </div>`
    script=`  const surface = mountGlassSurface(el, {
    ...options, width: ${slider?256:92}, height: ${slider?44:54}, borderRadius: ${slider?22:27}
  })
  function display(value) {
    el.previousElementSibling.value = ${slider?"'Volume ' + Math.round(value * 100) + '%'":"'Sound ' + (value ? 'on' : 'off')"}
${slider?'':"    el.querySelector('#track').style.background = value ? '#2ad275dd' : '#12162350'\n"}  }
  const value = ${slider?'0.62':'1'}
  const lens = mountGlassLens(el, {
    control: '${slider?'slider':'switch'}', value, onChange: display, width: ${slider?46:48}, height: ${slider?32:42}, inset: 6
  })
  display(value)

  // Call lens.destroy() and surface.destroy() when removing this scene.`
  }
  return `<section style="display:flex;flex-direction:column;align-items:center;${dock?'justify-content:flex-end;padding-bottom:58px':'justify-content:center'};
  gap:12px;height:480px;container-type:inline-size;box-sizing:border-box;background:url(${file}) ${position} ${position}/cover">
${markup}
</section>

<script type="module">
  import { mountGlassSurface${dock?', mountGlassGroup':''}${shape?'':', mountGlassLens'} } from './liquiddroid/surface-core.js'
  const el = document.querySelector('#glass')
  const options = ${props.replaceAll('\n','\n  ')}
${script}
</script>`
}
function singleReact(props,art,pan,scene){
  const plain=scene==='plain', spec=buttons[scene]
  const path=photoIcons[scene==='transport'?'play':scene]
  const state=!plain&&!spec.step
  const cycle=!!spec?.step||scene==='transport'
  const pct=Math.round(pan*100)+'%'
  const names=rotation(art)
  const imports=names.map(name=>`import ${name} from 'liquiddroid-web/${artworkFiles[name]}'`).join('\n')
  const images=names.includes(art)?names:["'/my-photo.jpg'",...names]
  const caption=plain||spec.round?'':spec.active?`<span>{active ? '${spec.active}' : '${spec.label}'}</span>`:`<span>${spec.label}</span>`
  const glyph=path?`<svg viewBox="0 0 24 24" aria-hidden="true">
            <path d=${scene==='transport'?`{active ? '${photoIcons.pause}' : '${path}'}`:JSON.stringify(path)}/>
          </svg>`:''
  const click=spec?.step?`move(${spec.step})`:scene==='transport'?'toggle()':'setActive(v => !v)'
  const content=plain?`<input aria-label="Glass text" autoComplete="off" defaultValue="Your content"
          placeholder="Your content" onFocus={e => e.currentTarget.select()}/>`:
    `<button type="button" className="${scene}"${spec.round?' aria-label="'+spec.label+'"':''}
          ${state?'aria-pressed={active} ':''}onClick={() => ${click}}>
          ${glyph}${caption}
        </button>`
  const className=plain?'glass-field':spec.round?'glass-action round':'glass-action'
  return `'use client'

${plain?'':`import { ${scene==='transport'?'useEffect, ':''}useState } from 'react'\n`}import { GlassSurface } from 'liquiddroid-web/surface'
${cycle?imports:asset(art)}
${cycle?'\nconst images = ['+images.join(', ')+']\n':''}
const css = \`${plain?plainCSS:photoCSS}\`

export default function Example() {
${state?'  const [active, setActive] = useState(false)\n':''}${cycle?`  const [index, setIndex] = useState(${Math.max(0,names.indexOf(art))})
  const wallpaper = images[index]
  function move(step = 1) {
    setIndex(i => (i + step + images.length) % images.length)
  }
`:''}${scene==='transport'?`  function toggle() {
    if (!active) move()
    setActive(value => !value)
  }
  useEffect(() => {
    if (!active) return
    const timer = setInterval(() => {
      if (!document.hidden) setIndex(i => (i + 1) % images.length)
    }, 3500)
    return () => clearInterval(timer)
  }, [active])
`:''}  return (
    <section style={{ display:'grid', placeItems:'center', height:420,
      background:'url(' + wallpaper + ') ${pct} ${pct} / cover' }}>
      <style>{css}</style>
      <GlassSurface className="${className}" borderRadius={40}
        backdrop={wallpaper} backdropPosition={[${pan}, ${pan}]}
        ${props.join('\n        ')}>
        ${content}
      </GlassSurface>
    </section>
  )
}`
}
function singleDOM(props,file,pan,scene){
  const plain=scene==='plain'
  const cycle=!!buttons[scene]?.step||scene==='transport'
  const images=wallpapers.map(name=>'./liquiddroid/'+artworkFiles[name])
  if(!images.includes(file))images.unshift(file)
  const pct=Math.round(pan*100)+'%'
  const navigation=cycle?`  const images = ${JSON.stringify(images)}
  let index = ${images.indexOf(file)}
  function move(step) {
    index = (index + step + images.length) % images.length
    host.style.backgroundImage = 'url(' + images[index] + ')'
    surface.update({ backdrop: images[index] })
  }
`:''
  return `<style>${plain?plainCSS:photoCSS}</style>
<section id="demo" style="display:grid;place-items:center;height:420px;
  background:url(${file}) ${pct} ${pct}/cover">
  ${singleMarkup(scene)}
</section>

<script type="module">
  import { mountGlassSurface } from './liquiddroid/surface-core.js'
  const host = document.querySelector('#demo')
  const options = ${props.replaceAll('\n','\n  ')}
  const surface = mountGlassSurface(host.firstElementChild, { ...options, borderRadius: 40 })
${plain?`  const input = host.querySelector('input')
  input.onfocus = () => input.select()
  // Call surface.destroy() before removing the element.`:
`${navigation}
  ${bindAction.toString().replaceAll('\n','\n  ')}
  const action = bindAction(host.querySelector('button'), ${JSON.stringify(actionSpec(scene))},
    ${cycle?'move':'() => {}'}, value => console.log(value))
  // Before removing this element, call action.destroy() and surface.destroy().`}
</script>`
}
