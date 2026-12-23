import {components} from './catalog.mjs'
import {icon} from './icons.mjs'
import {devices,frame} from './device.mjs'
import {dashboard} from './home.mjs'
import {mountControl,isControl} from './controls.mjs'
import {mountPicker} from './pickers.mjs'
import {mountLayer} from './layers.mjs'
import {mountScene} from './scenes.mjs'
import {componentIndex,groups,findComponents,agentPrompt,snippet} from './explorer.mjs'

const repo = 'https://github.com/NiladriHazra/LiquidDroid'
const release = repo+'/releases/tag/v0.3.0'
const get = (q, root=document) => root.querySelector(q)
const all = (q, root=document) => Array.from(root.querySelectorAll(q))
const escape = s => String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;')
const groupGlyph = {Foundations:'layers',Controls:'sliders',Pickers:'calendar',Navigation:'dock',Overlays:'grid',Native:'wave'}
const ids = ['dock','switch','slider','date','color','sheet']
const content = get('#content')
const finder=get('#finder'), input=get('input',finder), matches=get('.matches',finder)
const film=get('#film'), video=get('video',film)
const count=components.length
let timer, currentDevice='duo', controller, live, demo, lastScroll, sidebarY=0
try {
  const saved=localStorage.getItem('liquid-device')
  if(Object.hasOwn(devices,saved)) currentDevice=saved
} catch {}
const iconButton=(label,id,art)=>`<button type="button" class="round-button" aria-label="${label}" title="${label}" data-action="${id}">${icon(art,18)}</button>`
const itemLink=(item,cls='',label=item.name)=>`<a class="${cls}" data-id="${item.id}" draggable="true" href="#/components/${item.id}">${escape(label)}</a>`
const sideLink=(id,heading=false)=>itemLink(componentIndex.get(id),heading?'rail-link':'inline-link')
const docsLink=`<a class="cta main-cta" href="#/components">Explore components ${icon('arrow',18)}</a>`

function toast(message) {
  const node = get('#toast')
  clearTimeout(timer)
  node.textContent=message
  node.classList.add('visible')
  timer=setTimeout(()=>node.classList.remove('visible'),2400)
}
async function copy(text,target) {
  try {
    await navigator.clipboard.writeText(text)
    const before=target.innerHTML
    target.innerHTML=icon('check',18)+' Copied'
    target.disabled=true
    setTimeout(()=>{ target.innerHTML=before;target.disabled=false },1450)
    toast('Copied to clipboard')
  } catch {
    const field=document.createElement('textarea')
    field.className='manual-copy'
    field.value=text
    field.readOnly=true
    target.after(field)
    field.select()
    field.addEventListener('blur',()=>field.remove(),{once:true})
    toast('Select and copy the highlighted text.')
  }
}
function setTheme(mode) {
  document.documentElement.dataset.theme=mode
  const dark=mode==='dark'
  const btn=get('#theme')
  btn.setAttribute('aria-label',dark?'Use light mode':'Use dark mode')
  btn.innerHTML=icon(dark?'sun':'moon',19)
  get('[name=theme-color]').content=dark?'#111214':'#ffffff'
}
get('#theme').addEventListener('click',()=>{
  const mode=document.documentElement.dataset.theme==='dark'?'light':'dark'
  setTheme(mode)
  try{localStorage.setItem('liquid-theme',mode)}catch{}
})
setTheme(document.documentElement.dataset.theme)
get('#menu').innerHTML=icon('menu',22)
get('#find').innerHTML=icon('search',19)+'<span>Search</span><kbd>'+(/Mac|iPhone|iPad/.test(navigator.platform)?'⌘ K':'Ctrl K')+'</kbd>'
get('.tools .git').innerHTML=icon('github',19)+'<span>Star on GitHub</span>'
get('#finder .search-glyph').innerHTML=icon('search',20)
get('#film .dismiss').innerHTML=icon('close')
function menu(state) {
  get('.masthead').classList.toggle('menu-open',state)
  get('#menu').setAttribute('aria-expanded',state)
  get('#menu').innerHTML=icon(state?'close':'menu',22)
}
get('#menu').onclick=()=>menu(!get('.masthead').classList.contains('menu-open'))
get('#up').onclick=()=>{scrollTo(0,0);get('.masthead .brand').focus({preventScroll:true})}
get('.skip').onclick=e=>{e.preventDefault();content.focus()}
get('#find').onclick=()=>openFinder()
get('#film .dismiss').onclick=()=>film.close()
get('#finder .dismiss').onclick=()=>finder.close()
for(const modal of [film,finder]){
  modal.addEventListener('click',e=>{
    if(e.target!==modal)return
    const r=modal.getBoundingClientRect()
    if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom) modal.close()
  })
}
film.addEventListener('close',()=>{ video.pause();video.removeAttribute('src');video.load() })
function showFilm(item) {
  get('#film-heading').textContent=item.name+' on Android'
  video.src='./clips/'+item.id+'.mp4'
  film.showModal()
  video.play().catch(()=>{})
}
function search(query='') {
  const list=findComponents(query)
  get('.find-bottom span').textContent=resultCount(list)
  matches.innerHTML=list.map(item=>`<a href="#/components/${item.id}" data-id="${item.id}">${icon(groupGlyph[item.group],18)}<strong>${escape(item.name)}</strong><small>${item.group}</small>${icon('next',14)}</a>`).join('')
    || '<p>No components found. Try “switch” or “calendar”.</p>'
  matches.scrollTop=0
}
function resultCount(list){return list.length+' '+(list.length===1?'example':'examples')}
function openFinder() {
  menu(false)
  if(finder.open || film.open || get('.expanded[open]')) return
  input.value=''
  search()
  finder.showModal()
  input.focus()
}
input.oninput=()=>search(input.value)
finder.addEventListener('keydown',event=>{
  if(event.key==='Enter' && document.activeElement===input){
    const a=get('a',matches)
    if(a) {event.preventDefault();a.click()}
  }
  if(event.key!=='ArrowUp'&&event.key!=='ArrowDown') return
  const entries=[input,...all('a',matches)]
  const next=(entries.indexOf(document.activeElement)+(event.key==='ArrowDown'?1:-1)+entries.length)%entries.length
  event.preventDefault();entries[next].focus()
})
matches.addEventListener('click',e=>{if(e.target.closest('a')) finder.close()})
document.addEventListener('keydown', e=>{
  if (e.key==='Escape' && !finder.open && !film.open) menu(false)
  const editing=e.target.matches('input,textarea,[contenteditable=true]')
  if((e.key.toLowerCase()==='k' && (e.metaKey||e.ctrlKey))||(!editing && e.key==='/' && !e.ctrlKey&&!e.metaKey&&!e.altKey)){
    if(!film.open){e.preventDefault();openFinder()}
  }
})
document.addEventListener('click',e=>{
  const link=e.target.closest('a')
  if(link && !e.metaKey && !e.ctrlKey){
    menu(false)
    if(link.hash && link.hash===location.hash && link.origin===location.origin) scrollTo(0,0)
  } else if (!e.target.closest('.masthead')) menu(false)
})

function inspector(home=false) {
  return `<div class="inspector">
    <div class="phone-switch"><span class="frame-icon"></span>
    <select aria-label="Preview device">${Object.entries(devices).map(([id,[name]])=>`<option value="${id}">${name}</option>`).join('')}</select>
    ${icon('down',14)}</div><i></i>
    ${home?`<button class="choose" aria-label="Choose component">${icon('grid',17)}<span>Choose component</span></button>`:`<button class="choose" aria-label="Choose component">${icon('search',16)}<span>Switch component</span></button>`}
    <i></i>${iconButton('Replay opening','replay','replay')}
  </div>`
}
function activeFrame(home=false) {
  const el=get('.device-stage')
  const {signal}=controller
  const select=get('.phone-switch select')
  const repeat=get('[data-action="replay"]')
  live=frame(el,currentDevice,{signal,animate:home,onChange:key=>{
    select.value=key
    get('.frame-icon').innerHTML=icon(key,20)
    el.setAttribute('aria-label',devices[key][0]+' interactive preview')
    const folds=['duo','fold'].includes(key)
    const wording=folds && !matchMedia('(prefers-reduced-motion:reduce)').matches?'Replay opening':'Reset preview'
    repeat.title=wording
    repeat.setAttribute('aria-label',wording)
  }})
  get('.choose').onclick=openFinder
  select.onchange=()=>{
    currentDevice=select.value
    try{localStorage.setItem('liquid-device',currentDevice)}catch{}
    live.change(currentDevice,true)
  }
  repeat.onclick=()=>{
    if(repeat.title==='Replay opening') live.unfold(true)
    else mount(demo)
  }
  el.addEventListener('dragover',e=>{
    if(!e.dataTransfer.types.includes('application/x-liquiddroid')) return
    e.preventDefault()
    e.dataTransfer.dropEffect='copy'
    el.classList.add('drop')
  },{signal})
  el.addEventListener('dragleave',e=>{ if(!el.contains(e.relatedTarget))el.classList.remove('drop') },{signal})
  el.addEventListener('drop',e=>{
    e.preventDefault();el.classList.remove('drop')
    const id=e.dataTransfer.getData('application/x-liquiddroid')
    if (componentIndex.has(id)) location.hash='/components/'+id
  },{signal})
}
let piece
function mount(item){
  demo=item
  piece?.abort()
  piece=new AbortController()
  live.display.replaceChildren()
  const args=[live.display,item?.id,piece.signal]
  if(!item) dashboard(live.display,piece.signal,openFinder)
  else if(isControl(item.id)) mountControl(...args)
  else if(item.group==='Native') mountScene(...args)
  else if(item.group==='Pickers' && item.id!=='select') mountPicker(...args)
  else mountLayer(...args)
}
document.addEventListener('dragstart',e=>{
  const link=e.target.closest('[data-id]')
  if(link && componentIndex.has(link.dataset.id)) {
    e.dataTransfer.setData('application/x-liquiddroid',link.dataset.id)
    e.dataTransfer.effectAllowed='copy'
  }
})
get('#end').addEventListener('click',()=>menu(false))

function indexTable(list) {
  return groups.map(group=>{
    const links=list.filter(item=>item.group===group)
    if(!links.length)return ''
    return `<section class="index-group"><h3>${icon(groupGlyph[group],21)}${group}</h3>
       ${links.map(item=>`<a href="#/components/${item.id}" data-id="${item.id}" draggable="true">${escape(item.name)} ${icon('next',14)}</a>`).join('')}</section>`
  }).join('') || '<p>No results. Try “dock”, “color” or a Kotlin symbol.</p>'
}
function filterBox(label,placeholder) {
  return `<label class="filter">${icon('search',17)}<input type="search" placeholder="${placeholder}" aria-label="${label}" autocomplete="off" spellcheck="false"></label>`
}
function directory() {
  return `<section class="directory wrap">
    <div class="directory-head"><h2>All components<span>.</span></h2>${filterBox('Filter all components','Search '+count+' examples')}</div>
    <div class="index-grid">${indexTable(components)}</div></section>`
}
function initFilter(){
  const input=get('.directory input')
  if(input)input.addEventListener('input',()=>{get('.index-grid').innerHTML=indexTable(findComponents(input.value))})
}
function renderLanding() {
  content.innerHTML=`<section class="hero">
      <div class="hero-heading">
        <h1>Liquid Glass for Android<span>.</span></h1>
        <p>Try ${count} interactive examples. Bring them to your app with Jetpack Compose.</p>
      </div>
      <div class="hero-device">
        <div class="device-stage" role="group"></div>
        ${inspector(true)}
      </div>
      <div class="hero-actions">${docsLink}<a class="action-link" href="#/install">Get started ${icon('next',16)}</a></div>
    </section>
    <div class="catalog-back">
      <section class="featured wrap">
        <div class="section-heading"><h2>Try the essentials<span>.</span></h2><a href="#/components">View all ${icon('next',16)}</a></div>
        <div class="featured-list">
          ${['dock','color','time'].map((id,i)=>`<a class="feature" data-id="${id}" draggable="true" href="#/components/${id}">
            <div class="feature-image shot-${id}"><img src="./assets/${id}.webp" width="432" height="432" alt="" loading="lazy"></div>
            <strong>${componentIndex.get(id).name} ${icon('arrow',21)}</strong>
            <small>${['Slide from Home to Settings.','Pick a shade from the spectrum.','Spin the wheels to set a time.'][i]}</small></a>`).join('')}
        </div>
      </section>
    </div>
    ${directory()}`
  activeFrame(true);mount(null);initFilter()
}
function renderList(){
  content.innerHTML=`<section class="index-intro wrap"><h1>Components<span>.</span></h1><p>Choose an example to try it, watch it on Android and copy the Kotlin.</p>
  <div class="quick-links">${ids.map(id=>sideLink(id)).join('')}</div></section>${directory()}`
  initFilter()
}
function displayCode(code) {
  return code.split(/("(?:\\.|[^"\\])*"|\/\/[^\n]*|\b(?:fun|println|remember|var|val|mutableStateOf|if|else|import|true|false|null|by|when|return|private)\b|\b[A-Z]\w*|\b\d+(?:\.\d+)?[fL]?\b)/g).map((chunk,i)=>{
    if(i%2===0) return escape(chunk)
    const className=chunk.startsWith('"')?'string':chunk.startsWith('//')?'comment':/^[A-Z]/.test(chunk)?'type':'keyword'
    return `<span class="tok-${className}">${escape(chunk)}</span>`
  }).join('')
}
function sourceBlock(code,label='Kotlin',type='copy'){
  return `<div class="code"><div><b>${label}</b><button data-action="${type}">${icon('copy',16)} Copy</button></div><pre tabindex="0"><code>${displayCode(code)}</code></pre></div>`
}
function detail(item) {
  const native=item.group==='Native'
  const sourceHref=repo+'/blob/v0.3.0/'+item.source
  const railLinks=list=>groups.map(group=>{
    const links=list.filter(c=>c.group===group)
    if(!links.length)return ''
    return `<h3>${group}</h3>${links.map(c=>itemLink(c,'rail-link')).join('')}`
  }).join('')||'<p>No matches.</p>'
  const pos=components.findIndex(c=>c.id===item.id)
  const adjacent=[components[pos-1],components[pos+1]]
  content.innerHTML=`<div class="docs wrap">
    <aside class="rail" aria-label="Component sidebar">
      <a href="#/install" class="rail-start">${icon('download',17)} Installation</a>
      ${filterBox('Filter sidebar','Find a component')}
      <nav aria-label="Components">${railLinks(components)}</nav>
    </aside>
    <article class="component-page">
      <div class="crumb"><a href="#/components">Components</a> ${icon('next',14)} <span>${item.group}</span><div class="spacer"></div>
        ${iconButton('Copy link','link','link')}
      </div>
      <h1>${escape(item.name)}</h1><p class="lead">${escape(item.summary)}</p>
      <div class="simulator">
        <div class="sim-top">${inspector(false)}<div class="sim-tools">${iconButton('Larger preview','expand','expand')+iconButton('Reset example','reset','reset')}<button data-action="recording">${icon('play',13)} Android video</button></div></div>
        <div class="device-stage" role="group"></div>
        <p class="caption">Interactive web preview<span> · Drag a component from the sidebar to try it here</span></p>
      </div>
      <p class="interaction">${escape(item.interaction)}</p>
      <section id="usage"><div class="section-heading"><h2>Usage</h2><button class="subtle" data-action="prompt">${icon('spark',17)} Copy agent prompt</button></div>
        <p>${item.id==='portable'?'Add the <a href="'+repo+'/tree/v0.3.0/library/portable">portable module</a> to a Compose app on Android 8 or later.':'<a href="#/install">Set up LiquidDroid</a> and put this code inside a composable.'}
        ${native?'Keep one native view active at a time.':''}</p>
        ${sourceBlock(item.code)}
        <details><summary>Kotlin imports</summary>${sourceBlock(snippet(item),'Kotlin','imports')}</details>
      </section>
      <section class="params"><h2>Parameters</h2>
        <div class="param-list">${item.params.map(p=>`<div><code>${escape(p.name)}</code><code>${escape(p.type)}</code><p>${escape(p.description)}</p></div>`).join('')}</div>
      </section>
      <section class="api"><h2>API reference</h2><p>${item.symbols.map(s=>`<code>${escape(s)}</code>`).join(' ')}</p>
        <a class="action-link" href="${sourceHref}" target="_blank" rel="noreferrer">Source on GitHub ${icon('external',15)}</a>
        <small>Repository access required during the preview.</small></section>
      <section class="related"><h2>Related components</h2><div class="quick-links">${item.related.map(id=>sideLink(id)).join('')}</div></section>
      <nav class="page-nav" aria-label="More examples">${adjacent.map((a,i)=>a?`<a href="#/components/${a.id}"><small>${i?'Next':'Previous'}</small>${escape(a.name)}</a>`:'<span></span>').join('')}</nav>
    </article></div>`
  const rail=get('.rail')
  const mark=()=>{
    const active=get('[data-id="'+item.id+'"]',rail)
    active?.setAttribute('aria-current','page')
    return active
  }
  const active=mark()
  rail.scrollTop=sidebarY
  if (active.offsetTop<rail.scrollTop+82 || active.offsetTop + 58 > rail.scrollTop + rail.clientHeight) rail.scrollTop = Math.max(0,active.offsetTop-rail.clientHeight*.36)
  get('.rail input').oninput=e=>{
    get('.rail nav').innerHTML=railLinks(findComponents(e.target.value)); mark()
  }
  activeFrame()
  mount(item)
  content.onclick=e=>{
    const button=e.target.closest('[data-action]')
    if(!button)return
    switch(button.dataset.action) {
      case 'prompt':return copy(agentPrompt(item),button)
      case 'copy':return copy(item.code,button)
      case 'imports':return copy(snippet(item),button)
      case 'link':return copy(location.href,button)
      case 'expand':return largerPreview()
      case 'reset':live.finish();return mount(item)
      case 'recording':return showFilm(item)
    }
  }
}

function article(title,intro,body) {
  content.innerHTML=`<article class="article wrap">
     <a class="crumb" href="#/">${icon('prev',14)} LiquidDroid</a>
     <h1>${title}<span>.</span></h1><p class="lead">${intro}</p>${body}
     <div class="hero-actions">${docsLink}</div></article>`
}
function install(){
  const download=repo+'/releases/download/v0.3.0/'
  const preview='LD="$HOME/Downloads/LiquidDroid-Compose-arm64"\npython3 "$LD/adopt.py" --project .'
  const apply='python3 "$LD/adopt.py" --project . --apply\ngit diff\n./gradlew :app:assembleDebug'
  article('Get started','LiquidDroid is an Android UI library. Start with a single control, adopt a set of Material controls, or host a complete Rune scene.',`
    <section><h2>Try it on a phone</h2>
    <p>The signed gallery runs on Android 12 or newer with an arm64 processor. The prebuilt starter includes eight local libraries, the Gradle wrapper and runnable screens.</p>
    <div class="quick-links"><a class="inline-link" href="${download}LiquidDroid-Gallery-arm64.apk">${icon('download',18)} Gallery APK</a>
    <a class="inline-link" href="${download}LiquidDroid-Compose-arm64.zip">${icon('download',18)} Compose starter</a></div>
    <p class="note">The <a href="${release}">GitHub release</a> requires repository access during the preview. The interactive examples and videos on this site are open to everyone.</p></section>
    <section><h2>Run the Kotlin starter</h2><p>Extract the ZIP and open its folder in Android Studio. Use JDK 21 and Android SDK 37.1. Select an arm64 device or emulator and press Run. Start in <code>MainActivity.kt</code>. All the examples here run inside a composable.</p></section>
    <section><h2>Add controls to an existing app</h2>
    <p>Start with a clean Git working tree. The installer needs Python 3.9+, Kotlin DSL build scripts, Compose, a minimum SDK of 31 and compile SDK 37.1 or later. The prebuilt package supports <code>arm64-v8a</code>. Keep the other device targets your app already supports.</p>
    <p>Run a preview from the project root. Change the first line to the folder where you extracted the starter.</p>
    ${sourceBlock(preview,'Terminal','preview')}
    <p>Review the proposed imports, file paths and skipped custom controls. To limit the change to one screen, add <code>--only Switch --file app/src/main/kotlin/example/Settings.kt</code> with the path to your file in both commands.</p>
    ${sourceBlock(apply,'Terminal','apply')}
    <p>Check TalkBack, back navigation, your app’s state and both themes on a device. For an integration without source edits, follow the <a href="${repo}/blob/v0.3.0/docs/local-bundle.md">manual Gradle guide</a>.</p></section>
    <section><h2>Use one component</h2>
      <p>Keep your existing callback and state. See the <a href="#/components/switch">switch</a> for a small example. For live glass over a list or image, wrap the background once with a <a href="#/components/host">glass host</a>. A <a href="#/components/native">native scene</a> uses Rust, Rune and wgpu. Only mount one active native surface at a time.</p>
      <p>For Android 8–11, use the separate <a href="#/components/portable">portable backdrop</a> with your existing Compose controls. The Android 12+ controls need the full library.</p></section>
    <section><h2>Working with an agent</h2><p>Open any component and select <b>Copy agent prompt</b>. The prompt includes the example, compatibility checks and what the agent should verify. For a SwiftUI port, use the starter’s <a href="${repo}/blob/v0.3.0/docs/swiftui-controls.md">migration guide</a>. Keep iOS read-only and check custom components one at a time.</p></section>`)
  for(const [id,body] of Object.entries({preview,apply})){
    const el=get('[data-action="'+id+'"]'); el.onclick=()=>copy(body,el)
  }
}
function performancePage(){
  article('Performance','How quickly does the dock respond when you jump from the first tab to the last?',`
    <section><h2>On a 120 Hz Samsung</h2>
    <p>The first frame arrived about one refresh cycle sooner in v0.3.0. The rest of the animation varied between runs. We tested both signed builds on a Galaxy S24 FE running Android 17. Each row covers 45 taps, including jumps between Browse and Settings.</p>
    <table><thead><tr><th scope="col">Gallery</th><th scope="col">Median first frame</th><th scope="col">Late intervals</th></tr></thead>
    <tbody><tr><th scope="row">v0.2.0</th><td>41.7 ms</td><td>10.0%</td></tr>
    <tr><th scope="row">v0.3.0 after filming</th><td>33.4 ms</td><td>13.6%</td></tr>
    <tr><th scope="row">v0.3.0 after cooling</th><td>33.4 ms</td><td>9.4%</td></tr></tbody></table>
    <p>After filming, 236 of 1,729 intervals ran late. The phone reported light thermal throttling at the end of that run. With the same build after a break, 175 of 1,853 ran late. The earlier build had 176 late intervals out of 1,752.</p></section>
    <section><h2>How we measured</h2>
    <p>For the first frame associated with each input, we measured the time from its scheduled refresh to its presentation. This excludes time before that refresh, so it cannot tell you the full delay from a finger touching the screen.</p>
    <p>We counted gaps between frames in a 400 ms window. A gap over 12.5 ms counts as late at 120 Hz. Adaptive colors, reflections, HDR highlights and the FPS overlay stayed on. We recorded videos separately. Other devices and workloads may behave differently.</p>
    <p><a href="${repo}/tree/v0.3.0/docs/benchmarks/v0.3.0">Measurements on GitHub ↗</a> · <a href="#/components/dock">Try the dock</a></p></section>`)
}
function about(){
  article('About the previews','The playground works in a browser. The recordings show LiquidDroid running on a physical Android phone.',`
  <section><h2>What runs where</h2>
  <p>Device frames change the space available to the previews. They don’t run iOS or stream a remote emulator. The interactive controls model key gestures locally. Browser blur, spring motion and touch behavior may differ from the Android library.</p>
  <p>Each Android video was captured in a test activity using the real Android component. The clips are silent and cropped. Music, switches, timers, messages and other examples use local preview state. They leave your files, system settings and volume alone.</p></section>
  <section><h2>Preferences and privacy</h2><p>This site remembers your selected phone and theme in this browser when storage is available. Search runs on the device. The site serves its own artwork, examples and videos through Cloudflare. The search box and sample text fields never send your input to a server.</p></section>
  <section><h2>Using LiquidDroid</h2><p>The original library code is licensed under Apache 2.0. Keep the bundled notices for dependencies and assets. Product and device names identify the previews. LiquidDroid is an independent Android project.</p></section>`)
}
function route() {
  if(film.open)film.close()
  if(finder.open)finder.close()
  const rail=get('.rail')
  if(rail)sidebarY=rail.scrollTop
  piece?.abort()
  controller?.abort()
  controller=new AbortController()
  content.onclick=null
  menu(false)
  const [page,id]=location.hash.replace(/^#\/?/,'').split('/')
  const item=page==='components' && componentIndex.get(id)
  const title=item?.name||({components:'Components',install:'Get started',performance:'Performance',about:'About', '':'Liquid Glass for Android'})[page]
  document.title=title?title+' — LiquidDroid':'LiquidDroid'
  get('#end').classList.toggle('condensed',Boolean(item))
  all('#toplinks a').forEach(a=>{if(a.hash==='#/'+page)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current')})
  if(item) detail(item)
  else if(page==='components')renderList()
  else if(page==='install') install()
  else if(page==='performance')performancePage()
  else if(page==='about') about()
  else renderLanding()
  window.scrollTo(0,0)
  if(lastScroll!==undefined)content.focus({preventScroll:true})
  lastScroll=0
}
history.scrollRestoration='manual'
window.addEventListener('hashchange',route)
route()


function largerPreview(){
  const stage=get('.simulator .device-stage')
  if(!stage)return
  live.finish()
  const oldParent=stage.parentElement, anchor=stage.nextElementSibling
  const overlay=document.createElement('dialog')
  overlay.className='expanded'
  overlay.setAttribute('aria-label',demo.name+' preview')
  overlay.innerHTML=`<div class="film-header"><strong>${escape(demo.name)}</strong>
    <button class="dismiss" aria-label="Close larger preview">${icon('close')}</button></div>`
  document.body.append(overlay)
  overlay.append(stage)
  get('button.dismiss',overlay).onclick=()=>overlay.close()
  overlay.addEventListener('click',e=>{ if(e.target===overlay)overlay.close() })
  overlay.addEventListener('close',()=>{
    if(oldParent.isConnected)oldParent.insertBefore(stage,anchor)
    overlay.remove()
  },{once:true})
  controller.signal.addEventListener('abort',()=>overlay.close(),{once:true})
  overlay.showModal()
}
