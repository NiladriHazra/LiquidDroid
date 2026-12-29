import {download as saveFile} from './download.js'
import {inspector,glassDefaults,drawMeter} from './controls.js'
import {liveGlass} from './live-glass.js'
import {surfaceItem,artworkFiles,reactExample,domExample,aiExample} from './snippets.js'
import {catalog} from './catalog.js'
import {iconFor,glyph} from './glyphs.js'
import {caption,highlight,htmlExample,instructions,rustFile,rustLine} from './examples.js'
import {opticalBench} from './optical-bench.js'
import {bench} from './timing.js'

const $=selector=>document.querySelector(selector)
const all=selector=>[...document.querySelectorAll(selector)]
const make=(tag,content)=>{const el=document.createElement(tag);el.textContent=content;return el}
const canvas=$('#scene'), nav=$('nav'), finder=$('#search'), dialog=$('dialog')
const stage=$('#stage'), boot=$('#boot'), view=$('.viewport')
const params=new URLSearchParams(location.search)
const favorites=['dock','color','calendar','slider']
const tools=[surfaceItem,...favorites.map(id=>catalog.find(c=>c.id===id)),
  ...catalog.filter(c=>!favorites.includes(c.id))]
const embedded=parent!==window && params.get('embed')==='1'
const publish=item=>{
  if(embedded)parent.postMessage({type:'liquiddroid-component',id:item.id,title:item.name},location.origin)
}
function applyTheme(theme) {
  if(theme!=='light'&&theme!=='dark')return
  document.documentElement.dataset.theme=theme
  $('#theme').replaceChildren(glyph(theme==='light'?'moon':'sun'))
  $('#theme').setAttribute('aria-label',theme==='light'?'Use dark theme':'Use light theme')
}
if(embedded){
  window.addEventListener('message',event=>{
    if(event.origin!==location.origin||event.source!==parent||event.data?.type!=='liquiddroid-action')return
    if(dialog.open)dialog.close()
    if(document.body.classList.contains('show-nav'))drawer(false,false)
    if(stage.getAttribute('aria-modal'))expand(false)
    switch(event.data.action){
      case 'tour':tourStop(0);break
      case 'components':if(narrow.matches)drawer(true);else finder.focus();break
      case 'guide':$('#guide').click();break
      case 'timing':
        $('#bench-link').click()
        break
    }
  })
  document.documentElement.classList.add('embedded')
  applyTheme(params.get('theme'))
  window.addEventListener('message',e=>{
    if(e.origin!==location.origin||e.source!==parent)return
    if(e.data?.type==='liquiddroid-theme')applyTheme(e.data.theme)
    if(e.data?.type==='liquiddroid-show'&&tools.some(c=>c.id===e.data.id)&&current?.id!==e.data.id){
      navigate('#/'+e.data.id)
    }
  })
}
const narrow=matchMedia('(max-width:970px)')
const userMotion=matchMedia('(prefers-reduced-motion:reduce)')
const userSolid=matchMedia('(prefers-reduced-transparency:reduce)')
const highContrast=matchMedia('(prefers-contrast:more)')
const settings={appearance:'dark',quality:'auto',...glassDefaults,opaque:false,reducedMotion:false}
let engine, current, artwork='lagoon', artUrl, update=0, pan=.5
let sourceLang='react', sourceRevision=0, mounted=false, notification
const jobs=bench(()=>engine,()=>({component:current.id,name:current.name,backdrop:artwork,...settings}))
const defaultImage='./liquiddroid/lagoon.svg'
let pendingArt=defaultImage, started=false, configFrame=0
const meter=drawMeter($('#fps'),()=>engine?.metrics())
const glass=liveGlass($('#playground'),()=>{paintSurface(); if(!$('#code').hidden)writeCode()},value=>{$('.value').textContent=value},id=>{
  navigate('#/'+id)
  $('main').focus({preventScroll:true})
})
const optics=opticalBench($('#measure'),()=>({scene:glass.scene,settings,artwork,pan,
  stage:$('#playground'),update:patch=>glass.update(patch)}))
const form=inspector(settings,adjust,visible=>{
  meter(visible&&current!==surfaceItem&&mounted)
  if(current===surfaceItem)paintSurface()
})

function artworkName(){
  return {pearl:'Pearl',ink:'Pearl Dark',lagoon:'Lagoon',file:'Your photo'}[artwork]
}
function paintSurface(){
  optics.reset()
  const container=$('#playground'),bar=$('#glass-bar')
  container.style.backgroundImage='url("'+pendingArt+'")'
  // Portrait art generally fits the stage horizontally. Move along the
  // overflowing axis so every wallpaper has an adjustable crop.
  const position=[pan,pan]
  container.style.backgroundPosition=position.map(v=>v*100+'%').join(' ')
  bar.style.color=settings.appearance==='dark'?'white':'#111'
  bar.style.textShadow=settings.appearance==='dark'?'0 1px 4px #0007':'none'
  bar.querySelector('[aria-live]').textContent=artworkName()
  const rate=$('#fps')
  rate.hidden=!$('#show-fps').checked
  const onFrame=rate.hidden?undefined:fps=>{if(current===surfaceItem)rate.textContent=fps?fps+' fps':'Idle'}
  if(!rate.textContent||!rate.hidden&&rate.dataset.view!=='surface')rate.textContent='Idle'
  rate.dataset.view='surface'
  glass.update({...settings,onFrame,backdrop:pendingArt,backdropRoot:container,backdropPosition:position})
}
function activeSurface(){
  const custom=current===surfaceItem
  $('#playground').hidden=!custom
  // Keep the meter clear of full-height pickers and scrollable lists.
  const fps=$('#fps')
  if(custom)view.insertBefore(fps,$('#playground'))
  else $('.readout').insertBefore(fps,$('#engine'))
  canvas.hidden=custom
  optics.select(custom)
  $('#measure').hidden=custom
  $('#boot').hidden=custom||mounted
  $('#show-fps').closest('label').hidden=false
  $('[data-quality]').closest('.pref').hidden=custom
  for(const key of ['rust','compose'])$('[data-lang='+key+']').hidden=custom
  if(custom&&['rust','compose'].includes(sourceLang)){
    sourceLang='react'
    pressed($('[data-lang=react]'))
  }
  updateLensControls()
  meter($('#show-fps').checked&&!custom&&mounted)
  if(custom){
    $('#engine').textContent='Glass Surface · React & JS'
    paintSurface()
  } else {
    glass.destroy()
    $('#engine').textContent=mounted?(engine.metrics().fallback?'Rune · CPU':'Rune · WebGPU'):'Loading WebAssembly'
    if(engine){
      engine.show(current.id,settings)
      engine.pan(pan)
    }
    else if(!started)start()
  }
}
for(const [i,button] of all('#glass-bar button').entries()){
  button.onclick=()=>{
    const list=Object.keys(artworkFiles),index=list.indexOf(artwork)
    const next=i===0?(index<=0?list.length-1:index-1):(index+1)%list.length
    $('[data-art='+list[next]+']').click()
  }
}

for(const el of all('[data-icon]')) el.prepend(glyph(el.dataset.icon))

function notify(text) {
  clearTimeout(notification)
  $('#notice').textContent=text
  notification=setTimeout(()=>$('#notice').textContent='',2350)
}
async function copy(text,done) {
  try {
    await navigator.clipboard.writeText(text)
    notify(done)
  } catch {
    const textarea=document.createElement('textarea')
    textarea.value=text
    textarea.style='position:fixed;left:-9999px;top:0'
    const previous=document.activeElement
    document.body.append(textarea)
    textarea.select()
    try {notify(document.execCommand('copy')?done:'Select the text to copy it manually.')}
    finally {textarea.remove();previous?.focus({preventScroll:true})}
  }
}
function pressed(el) {
  for(const sibling of el.parentNode.querySelectorAll('[aria-pressed]')) sibling.setAttribute('aria-pressed',sibling===el)
}

// Keep the navigation mounted when filtering so active links retain focus.
const entries=[]
const groups=new Map()
for(const item of tools) {
  const group=item===surfaceItem||favorites.includes(item.id)?'Featured':item.group
  if(!groups.has(group)) {
    const section=make('section',''), list=make('ul','')
    section.append(make('h2',group),list)
    nav.append(section)
    groups.set(group,list)
  }
  const link=make('a',item.name), row=make('li','')
  link.href='#/'+item.id
  link.prepend(glyph(item===surfaceItem?'glass':iconFor(item.id)))
  row.append(link)
  groups.get(group).append(row)
  const terms=[item.id,item.name,item.group,...item.keywords,...item.symbols].join(' ').toLowerCase()
  entries.push({item,link,row,terms})
}
function filter() {
  const parts=finder.value.toLowerCase().trim().split(/\s+/)
  for(const {row,terms} of entries) row.hidden=!parts.every(part=>terms.includes(part))
  for(const list of groups.values()) list.parentNode.hidden=!list.querySelector('li:not([hidden])')
  $('.none').hidden=!!nav.querySelector('li:not([hidden])')
  $('#sidebar').scrollTop=0
}
function revealLink() {
  const active=nav.querySelector('[aria-current]')
  if(!active || active.parentElement.hidden)return
  const side=$('#sidebar'), y=active.getBoundingClientRect().top-side.getBoundingClientRect().top
  if(y<72||y+50>side.clientHeight) side.scrollTop+=y-side.clientHeight*.42
}
function drawer(open,returnFocus=true) {
  $('#catalog-trigger').setAttribute('aria-expanded',open)
  const wasOpen=document.body.classList.contains('show-nav')
  document.body.classList.toggle('show-nav',open)
  $('.scrim').hidden=!open
  $('#open').setAttribute('aria-expanded',open)
  $('main').inert=$('header').inert=open
  $('#sidebar').inert=narrow.matches&&!open
  if(open) {finder.focus({preventScroll:true});revealLink()}
  else if(wasOpen && returnFocus) $(embedded?'#catalog-trigger':'#open').focus({preventScroll:true})
}
narrow.addEventListener('change',()=>drawer(false,false))
$('#catalog-trigger').onclick=$('#open').onclick=()=>drawer(true)
$('#close').onclick=$('.scrim').onclick=()=>drawer(false)
finder.oninput=filter
finder.onkeydown=e=>{
  const first=nav.querySelector('li:not([hidden]) a')
  if(e.key==='ArrowDown'&&first){e.preventDefault();first.focus()}
  if(e.key==='Enter'&&first){e.preventDefault();first.click()}
}
nav.onkeydown=e=>{
  if(!['ArrowDown','ArrowUp'].includes(e.key))return
  const choices=all('nav li:not([hidden]) a'), i=choices.indexOf(document.activeElement)
  e.preventDefault()
  if(i===0&&e.key==='ArrowUp')finder.focus()
  else choices[i+(e.key==='ArrowDown'?1:-1)]?.focus()
}
function navigate(hash) {
  if(!embedded) {location.hash=hash; return}
  // The parent owns browser history for the embedded catalog.
  history.replaceState(history.state,'',hash)
  route()
}
nav.onclick=e=>{
  if(!e.target.closest('a')||e.metaKey||e.ctrlKey||e.shiftKey||e.altKey)return
  drawer(false,false)
  if(narrow.matches||document.activeElement===finder)$('main').focus({preventScroll:true})
  const hash=e.target.closest('a').hash
  if(hash===location.hash)chooseTab('preview')
  else if(embedded){e.preventDefault();navigate(hash)}
}

function neighbor(step) {
  if(current===surfaceItem)return step>0?catalog[0]:catalog.at(-1)
  return catalog[(catalog.indexOf(current)+catalog.length+step)%catalog.length]
}
const stops=[
  ['glass-surface','Slide across the tabs. Hold the lens at the edge, then release it.'],
  ['dock','Drag between destinations to compare the Rune dock with the HTML lens.'],
  ['color','Drag across the spectrum, then change the hue without losing brightness.'],
  ['menu-separator','Open Note actions. Hold Delete to see the press response.'],
  ['alert','Try Cancel and Delete. The example only changes local state.'],
  ['slider','Drag the thumb, then run the benchmark below to measure this control.']
]
let stop=-1
function tourStop(index){
  const tour=$('#tour')
  if(index<0 || index>=stops.length){
    stop=-1
    tour.hidden=true
    $('main').focus({preventScroll:true})
    return
  }
  stop=index
  const [id,hint]=stops[index]
  tour.hidden=false
  $('#tour strong').textContent='App tour · '+(index+1)+' of '+stops.length
  $('#tour p').textContent=hint
  $('#tour-back').disabled=index===0
  $('#tour-next').textContent=index===stops.length-1?'Finish':'Next'
  chooseTab('preview')
  navigate('#/'+id)
  $('#tour-next').focus({preventScroll:true})
}
$('#tour-next').onclick=()=>tourStop(stop+1)
$('#tour-back').onclick=()=>tourStop(stop-1)
$('#tour-close').onclick=()=>tourStop(-1)
function route() {
  const id=location.hash.slice(2)
  const item=tools.find(c=>c.id===id) || surfaceItem
  if(current && !location.hash.startsWith('#/')) return
  if(stop>=0 && stops[stop][0]!==item.id)tourStop(-1)
  publish(item)
  jobs.select(item.id)
  current=item
  for(const {item,link} of entries){
    if(item===current) link.setAttribute('aria-current','page')
    else link.removeAttribute('aria-current')
  }
  if(finder.value && nav.querySelector('[aria-current]').parentNode.hidden) {finder.value='';filter()}
  $('#group').textContent=item.group
  $('#number').textContent=item===surfaceItem?'React & JavaScript':(catalog.indexOf(item)+1)+' of '+catalog.length
  $('h1').textContent=item.name
  $('#description').textContent=item===surfaceItem?'Slide across the tabs to move the lens. Tune the glass, then copy the code.':instructions[item.id]
  $('.value').textContent=''
  canvas.setAttribute('aria-label','Live '+item.name)
  document.title=item.name+' · LiquidDroid for Web'
  for(const [direction,step] of [['prev',-1],['next',1]]){
    const btn=$('#'+direction), title=neighbor(step).name
    btn.title=title
    btn.setAttribute('aria-label',(step>0?'Next':'Previous')+' component, '+title)
    btn.onclick=()=>navigate('#/'+neighbor(step).id)
  }
  activeSurface()
  if(!$('#code').hidden)writeCode()
  revealLink()
  if(window.scrollY>0)window.scrollTo({top:0,behavior:'instant'})
}
window.addEventListener('hashchange',route)
$('#reset').onclick=()=>{jobs.reset();if(current===surfaceItem){glass.reset();paintSurface();}else engine?.show(current.id);notify(current.name+' reset')}
const componentURL=()=>new URL(embedded?'#/web/'+current.id:'#/'+current.id,embedded?parent.location.href:location.href).href
$('#share').onclick=()=>copy(componentURL(),'Link copied')

const installCommand=$('#install-copy code').textContent
$('#install-copy').onclick=()=>copy(installCommand,'Install command copied')
$('#prompt').onclick=()=>copy(aiExample(current,settings,artwork,pan,componentURL(),
  new URL('./liquiddroid-web.tgz',location.href).href,glass.scene),'Instructions and React code copied')
function saveExample(text,name){
  saveFile(new Blob([text],{type:'text/plain;charset=utf-8'}),name)
}
async function writeCode() {
  const rev=++sourceRevision
  let text,description,line=0
  const copyButton=$('.copy')
  copyButton.disabled=true
  const download=$('#example-file')
  download.disabled=true
  $('#install').hidden=!['web','react'].includes(sourceLang)
  $('#install-copy').hidden=sourceLang!=='react'
  if(sourceLang==='react') {
    text=reactExample(current,settings,artwork,pan,glass.scene)
    description='Save the package in your project root, install it, then use this JSX in a React 18+ app with asset imports.'
    if(artwork==='file')description+=' Replace /my-photo.jpg with your own local image.'
  } else if(sourceLang==='web') {
    text=current===surfaceItem?domExample(settings,artwork,pan,glass.scene):htmlExample(current,{...settings,art:artwork,pan})
    description='Extract the downloaded archive. Rename the package directory to liquiddroid and place it next to this HTML file.'
    if(artwork==='file') description+=' Your photo stays on this device. Use a local URL for the backdrop in your own app.'
  } else if(sourceLang==='compose') {
    text=current.code
    description='Android example from the LiquidDroid component catalog. Use this inside a composable.'
  } else {
    const mod=rustFile(current.id)
    const {source}=await import('./source.js')
    if(rev!==sourceRevision)return
    text=source[mod]
    line=Math.max(0,rustLine(text,current.id)-3)
    description='web/src/'+mod+'.rs · Rune implementation. This module uses the shared Studio state and the LiquidDroid glass library.'
  }
  highlight($('pre code'),text)
  $('#context').textContent=description
  $('pre').scrollTop=line*parseFloat(getComputedStyle($('pre')).lineHeight)
  $('pre').scrollLeft=0
  download.disabled=false
  download.onclick=()=>saveExample(text,(sourceLang==='rust'?rustFile(current.id):current.react)+'.'+
    ({react:'jsx',web:'html',rust:'rs',compose:'kt'})[sourceLang])
  copyButton.disabled=false
  copyButton.onclick=()=>copy(text,'Code copied')
}
function chooseTab(name,focus=false) {
  const preview=name==='preview'
  if(!preview){jobs.cancel();optics.cancel()}
  for(const btn of all('[role=tab]')){
    const selected=btn.getAttribute('aria-controls')===name
    btn.setAttribute('aria-selected',selected)
    btn.tabIndex=selected?0:-1
    if(focus&&selected)btn.focus({preventScroll:true})
  }
  $('#preview').hidden=!preview
  $('#code').hidden=preview
  optics.element.hidden=!preview||current!==surfaceItem
  $('#sizes').hidden=$('#expand').hidden=$('#reset').hidden=!preview
  if(!preview)writeCode()
  else if(current===surfaceItem)paintSurface()
}
for(const btn of all('[role=tab]')){
  btn.onclick=()=>chooseTab(btn.getAttribute('aria-controls'))
  btn.onkeydown=e=>{
    if(['ArrowRight','ArrowLeft','End','Home'].includes(e.key)){
      e.preventDefault()
      chooseTab(e.key==='Home'||(e.key!=='End'&&btn.id==='code-tab')?'preview':'code',true)
    }
  }
}
for(const btn of all('[data-lang]'))btn.onclick=()=>{pressed(btn);sourceLang=btn.dataset.lang;writeCode()}
$('#guide').onclick=()=>dialog.showModal()
$('#sample').onclick=()=>{dialog.close();chooseTab('code',true);$('#code-tab').scrollIntoView({block:'center'})}
$('#theme').onclick=()=>{
  const light=document.documentElement.dataset.theme!=='light'
  document.documentElement.dataset.theme=light?'light':'dark'
  $('#theme').replaceChildren(glyph(light?'moon':'sun'))
  $('#theme').setAttribute('aria-label',light?'Use dark theme':'Use light theme')
  // Theme and live sample switch together. Appearance can still be overridden.
  $('[data-appearance='+(light?'light':'dark')+']')?.click()
  if(!$('#code').hidden)writeCode()
}
function expand(value) {
  jobs.cancel()
  stage.classList.toggle('big',value)
  $('#shrink').hidden=!value
  stage.setAttribute('role',value?'dialog':'group')
  stage.setAttribute('aria-label','Live preview')
  if(value)stage.setAttribute('aria-modal','true')
  else stage.removeAttribute('aria-modal')
  // Keep Rune's host, canvases and accessibility tree mounted during resize.
  for(const el of all('header,aside,main > :not(#preview),#preview > :not(#stage),.skip')) el.inert=value
  if(!value)$('#sidebar').inert=narrow.matches
  $(value?'#shrink':'#expand').focus({preventScroll:true})
}
$('#expand').onclick=()=>expand(true)
$('#shrink').onclick=()=>expand(false)
$('#bench-link').onclick=e=>{
  e.preventDefault()
  chooseTab('preview')
  const results=current===surfaceItem?optics.element:$('#measure')
  results.focus({preventScroll:true})
  results.scrollIntoView({block:'center',behavior:settings.reducedMotion?'instant':'smooth'})
}
window.addEventListener('keydown',e=>{
  if(dialog.open||e.defaultPrevented||e.isComposing)return
  if(e.key==='Escape'){
    if($('#search')===document.activeElement&&finder.value) {finder.value='';filter();e.preventDefault()}
    else if(document.body.classList.contains('show-nav'))drawer(false)
    else if(stage.classList.contains('big'))expand(false)
    else jobs.cancel()
  }
  if(e.key==='/'&&!e.metaKey&&!e.altKey&&!e.ctrlKey&&!stage.classList.contains('big')&&
    !e.target.closest('input,textarea,[contenteditable],canvas,#stage')){
    e.preventDefault()
    if(narrow.matches)drawer(true)
    finder.select()
  }
})
for(const btn of all('[data-size]'))btn.onclick=()=>{
  jobs.reset()
  pressed(btn)
  view.dataset.size=btn.dataset.size
}
for(const key of ['quality','appearance']){
  for(const btn of all('[data-'+key+']'))btn.onclick=()=>{
    pressed(btn)
    settings[key]=btn.dataset[key]
    updateLensControls()
    configureLive()
    jobs.reset()
  }
}
// Decode concurrently. Once the renderer starts applying an image, commit
// that same image to the controls and code before starting the next one.
let applyingArt=Promise.resolve()
async function setArt(btn,file) {
  const seq=++update
  const art=btn.dataset.art
  const fileUrl=file?URL.createObjectURL(file):null
  const path=fileUrl|| './liquiddroid/'+artworkFiles[art]
  try {
    if(file && (!/^image\/(png|jpeg|webp|avif)$/.test(file.type)||file.size>24*1024*1024))throw Error('Use a PNG, JPG, WebP or AVIF up to 24 MB.')
    const img=new Image()
    img.src=path
    await img.decode()
    const commit=applyingArt.then(async()=>{
      if(seq!==update)return
      await engine?.setBackdrop(path)
      if(artUrl) URL.revokeObjectURL(artUrl)
      artUrl=fileUrl
      pendingArt=path
      view.style.backgroundImage='url("'+path+'")'
      pressed(btn)
      artwork=art
      if(current===surfaceItem)paintSurface()
      if(!$('#code').hidden)writeCode()
      jobs.reset()
    })
    applyingArt=commit.catch(()=>{})
    await commit
  } catch(e) {
    if(seq===update)notify(e.message||'Unable to load this image')
  } finally {if(fileUrl && fileUrl!==artUrl)URL.revokeObjectURL(fileUrl)}
}
for(const btn of all('[data-art]'))btn.onclick=()=>btn.dataset.art==='file'?$('#file').click():setArt(btn)
$('#file').onchange=e=>{
  const file=e.target.files[0]
  if(file)setArt($('[data-art=file]'),file)
  e.target.value=''
}
function updateLensControls(){
  form.refresh(current?.id)
}
function configureLive(){
  if(current===surfaceItem)paintSurface()
  else engine?.configure(settings)
}
function adjust(name,value){
  if(name==='pan')pan=value/100
  else settings[name]=value
  if(!configFrame)configFrame=requestAnimationFrame(()=>{
    configFrame=0
    jobs.reset()
    configureLive()
    engine?.pan(pan)
  })
}
$('#defaults').onclick=()=>{
  Object.assign(settings,glassDefaults,{quality:'auto'})
  pan=.5
  engine?.pan(pan)
  form.home()
  pressed($('[data-quality=auto]'))
  preferences()
}
let preferStill=false,preferSolid=false
function preferences() {
  const motion=$('#motion'),opacity=$('#opacity')
  motion.disabled=userMotion.matches
  opacity.disabled=userSolid.matches||highContrast.matches
  motion.checked=settings.reducedMotion=motion.disabled||preferStill
  opacity.checked=settings.opaque=opacity.disabled||preferSolid
  motion.setAttribute('aria-checked',settings.reducedMotion)
  opacity.setAttribute('aria-checked',settings.opaque)
  for(const btn of all('[data-quality]'))btn.disabled=settings.opaque
  updateLensControls()
  configureLive()
  jobs.reset()
  $('#run').disabled=!mounted || settings.reducedMotion
  if(settings.reducedMotion)$('#bench-status').textContent='Motion is reduced. Turn it on to run this test.'
}
for(const query of [userMotion,userSolid,highContrast])query.addEventListener('change',preferences)
$('#motion').onchange=e=>{preferStill=e.target.checked;preferences()}
$('#opacity').onchange=e=>{preferSolid=e.target.checked;preferences()}

async function start(renderer='auto') {
  started=true
  boot.className=''
  boot.hidden=false
  const initial=current.id,initialImage=pendingArt
  try {
    const {mount}=await import('./liquiddroid/index.js')
    engine=await mount(canvas,{
      renderer,component:initial,backdrop:initialImage,...settings,
      onChange(value,id) {if(id===current.id) $('.value').textContent=caption(value,id)},
    })
    if(current!==surfaceItem&&current.id!==initial)engine.show(current.id)
    if(pendingArt!==initialImage)await engine.setBackdrop(pendingArt)
    engine.pan(pan)
    preferences()
    let elapsed=0
    while(!engine.metrics().draws) {
      await new Promise(resolve=>setTimeout(resolve,45))
      if(document.hidden||$('#preview').hidden||current===surfaceItem)continue
      if((elapsed+=45)>12000)throw Error('No frame was drawn.')
    }
    mounted=true
    canvas.classList.add('ready')
    boot.hidden=true
    const cpu=engine.metrics().fallback
    meter($('#show-fps').checked&&current!==surfaceItem)
    if(current!==surfaceItem)$('#engine').textContent=cpu?'Rune · CPU':'Rune · WebGPU'
    $('#run').disabled=settings.reducedMotion
    if(cpu)preferences()
  } catch(err) {
    engine?.close()
    engine=null
    started=false
    boot.hidden=current===surfaceItem
    boot.className='error'
    boot.replaceChildren('Couldn’t start the preview. ',make('button','Retry'))
    boot.querySelector('button').onclick=()=>start()
    if(current!==surfaceItem)$('#engine').textContent='Preview unavailable'
    console.error(err)
  }
}
drawer(false,false)
route()
preferences()
window.addEventListener('pagehide',e=>{
  if(!e.persisted) {cancelAnimationFrame(configFrame);optics.destroy();glass?.destroy();jobs.cancel();engine?.close();if(artUrl)URL.revokeObjectURL(artUrl)}
})
