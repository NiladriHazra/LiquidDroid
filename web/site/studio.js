import {download as saveFile} from './download.js'
import {inspector,glassDefaults,drawMeter,pickerStyle} from './controls.js'
import {liveGlass} from './live-glass.js'
import {artworkFiles,artworkNames,reactExample,domExample,aiExample} from './snippets.js'
import {collection as tools,category,preset,searchTerms} from './collection.js'
import {createGallery,isPage} from './gallery.js'
import {iconFor,glyph} from './glyphs.js'
import {caption,highlight,htmlExample,instructions,mobileInstructions,rustFile,rustLine} from './examples.js'
import {opticalBench} from './optical-bench.js'
import {bench} from './timing.js'

const $=selector=>document.querySelector(selector)
const all=selector=>[...document.querySelectorAll(selector)]
const make=(tag,content)=>{const el=document.createElement(tag);el.textContent=content;return el}
const canvas=$('#scene'), nav=$('nav'), finder=$('#search')
const stage=$('#stage'), boot=$('#boot'), view=$('.viewport')
const params=new URLSearchParams(location.search)
const isGlass=item=>!!item?.scene
const valid=id=>isPage(id)||tools.some(item=>item.id===id)
let pageId='home',manualArt=false,manualAppearance=false
const embedded=parent!==window && params.get('embed')==='1'
const handset=embedded && params.get('phone')==='1'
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
  document.documentElement.classList.add('embedded')
  document.documentElement.classList.toggle('handset',handset)
  applyTheme(params.get('theme'))
  window.addEventListener('message',e=>{
    if(e.origin!==location.origin||e.source!==parent)return
    if(e.data?.type==='liquiddroid-theme')applyTheme(e.data.theme)
    if(handset && e.data?.type==='liquiddroid-reset' && e.data.id===pageId)$('#reset').click()
    if(e.data?.type==='liquiddroid-show' && valid(e.data.id)){
      const code=e.data.view==='code' && !handset && !isPage(e.data.id)
      const hash='#/'+e.data.id+(code?'/code':'')
      if(location.hash!==hash){
        history.replaceState(history.state,'',hash)
        route()
      }
    }
  })
}
const narrow=matchMedia('(max-width:970px)')
const userMotion=matchMedia('(prefers-reduced-motion:reduce)')
const userSolid=matchMedia('(prefers-reduced-transparency:reduce)')
const highContrast=matchMedia('(prefers-contrast:more)')
const settings={appearance:'dark',quality:'auto',...glassDefaults,opaque:false,reducedMotion:false}
let engine, current, artwork='ink', artUrl, update=0, pan=.5
let sourceLang='react', sourceRevision=0, mounted=false, notification
const jobs=bench(()=>engine,()=>({component:current.id,name:current.name,backdrop:artwork,...settings}))
const defaultImage='./liquiddroid/ink.png'
let pendingArt=defaultImage, started=false, configFrame=0, pendingPreview=false
const meter=drawMeter($('#fps'),()=>engine?.metrics())
function defaultArt(art){
  if(manualArt || artwork===art)return
  const seq=++update
  artwork=art
  pendingArt='./liquiddroid/'+artworkFiles[art]
  pressed($('[data-art='+art+']'))
  view.style.backgroundImage='url("'+pendingArt+'")'
  // A mounted Rune preview may be hidden behind the HTML scene. Keep
  // its sampled texture in sync even if the next control uses this art.
  engine?.setBackdrop(pendingArt).catch(error=>{if(seq===update)notify(error.message)})
}
const glass=liveGlass($('#playground'),value=>{$('.value').textContent=value},cycleArt)
const optics=opticalBench($('#measure'),()=>({scene:glass.scene,settings,artwork,pan,
  stage:$('#playground'),update:patch=>glass.update(patch)}))
const form=inspector(settings,adjust,visible=>{
  meter(visible&&!isGlass(current)&&mounted)
  if(isGlass(current) && $('#browse').hidden)paintSurface()
})

function artworkName(){
  return artworkNames[artwork]
}
function paintSurface(){
  optics.reset()
  $('#description').textContent=current.description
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
  const onFrame=rate.hidden?undefined:fps=>{if(isGlass(current))rate.textContent=fps?fps+' fps':'Idle'}
  if(!rate.textContent||!rate.hidden&&rate.dataset.view!=='surface')rate.textContent='Idle'
  rate.dataset.view='surface'
  glass.update({...settings,onFrame,backdrop:pendingArt,backdropRoot:container,backdropPosition:position})
}
function activeSurface(){
  pendingPreview=false
  const custom=isGlass(current)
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
  updateLensControls()
  meter($('#show-fps').checked&&!custom&&mounted)
  if(custom){
    $('#engine').textContent='React & JS'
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
function cycleArt(step) {
  const list=Object.keys(artworkFiles),index=list.indexOf(artwork)
  const next=index<0?(step<0?list.length-1:0):(index+step+list.length)%list.length
  setArt($('[data-art='+list[next]+']'))
}
for(const [i,button] of all('#glass-bar button').entries()){
  button.onclick=()=>cycleArt(i===0?-1:1)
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
  for(const sibling of el.parentNode.querySelectorAll(':scope > button[aria-pressed]')) sibling.setAttribute('aria-pressed',sibling===el)
}

// Keep the navigation mounted when filtering so active links retain focus.
const entries=[]
const groups=new Map()
for(const item of tools) {
  const group=category(item.id)
  if(!groups.has(group)) {
    const section=make('section',''), list=make('ul','')
    section.append(make('h2',group),list)
    nav.append(section)
    groups.set(group,list)
  }
  const link=make('a',item.name), row=make('li','')
  link.href='#/'+item.id
  link.prepend(glyph(isGlass(item)?'glass':iconFor(item.id)))
  row.append(link)
  groups.get(group).append(row)
  const terms=searchTerms(item)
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
  $('main').inert=$('header').inert=open
  $('#sidebar').inert=!open
  if(open) {finder.focus({preventScroll:true});revealLink()}
  else if(wasOpen && returnFocus) $('#catalog-trigger').focus({preventScroll:true})
}
narrow.addEventListener('change',()=>drawer(false,false))
$('#catalog-trigger').onclick=()=>drawer(true)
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
  // Route within the parent so one Back press always undoes one navigation.
  parent.location.hash=hash==='#/home'?'#/web':'#/web/'+hash.slice(2)
}
nav.onclick=e=>{
  if(!e.target.closest('a')||e.metaKey||e.ctrlKey||e.shiftKey||e.altKey)return
  drawer(false,false)
  if(narrow.matches||document.activeElement===finder)$('main').focus({preventScroll:true})
  const hash=e.target.closest('a').hash
  if(hash===location.hash)chooseTab('preview')
  else if(embedded){e.preventDefault();navigate(hash)}
}

const gallery=createGallery($('#browse'),navigate,embedded)
const selector=$('#benchmark-selector')
for(const item of tools){
  const option=new Option(item.name,item.id)
  selector.add(option)
}
selector.onchange=()=>select(tools.find(item=>item.id===selector.value))
$('#back').onclick=gallery.back
for(const el of all('.detail-links a'))el.onclick=e=>{
  if(!embedded||e.ctrlKey||e.metaKey||e.shiftKey)return
  e.preventDefault()
  navigate(el.hash)
}
function neighbor(step) {
  return tools[(tools.indexOf(current)+tools.length+step)%tools.length]
}
function tune(open) {
  $('#settings').hidden=!open
  $('#tune').setAttribute('aria-expanded',String(open))
}
$('#tune').onclick=()=>{
  tune($('#settings').hidden)
  if(!$('#settings').hidden)$('#settings').scrollIntoView({block:'nearest',behavior:settings.reducedMotion?'instant':'smooth'})
}
function route(){
  if(location.hash && !location.hash.startsWith('#/'))return
  const path=location.hash.slice(2)
  const code=!handset && path.endsWith('/code') && tools.some(item=>item.id===path.slice(0,-5))
  const id=code?path.slice(0,-5):path
  pageId=valid(id)?id:'home'
  if(stage.classList.contains('big'))expand(false)
  drawer(false,false)
  tune(false)
  jobs.cancel()
  optics.cancel()
  document.body.dataset.page=pageId
  // Reuse the actual tab bar and its input handling on the opening page.
  // Return the host before replacing the gallery so no live canvas is orphaned.
  const host=$('#playground')
  if(host.parentElement!==view){
    glass.destroy()
    view.append(host)
    host.hidden=true
  }
  const browsing=gallery.show(pageId)
  $('.layout').hidden=browsing
  $('.skip').href=browsing?'#browse':'#content'
  for(const a of all('.page-links a'))a.setAttribute('aria-current',String(a.hash==='#/'+pageId))
  if(browsing){
    meter(false)
    glass.destroy()
    if(pageId==='home'){
      $('.home-stage').append(host)
      host.hidden=false
      host.style.backgroundImage='url("'+defaultImage+'")'
      host.style.backgroundPosition='center'
      glass.select('tabs')
      glass.update({...glassDefaults,backdrop:defaultImage,backdropRoot:host,backdropPosition:[.5,.5],
        appearance:'dark',reducedMotion:settings.reducedMotion,opaque:settings.opaque,intro:false})
    }
    publish({id:pageId,name:document.title.split(' · ')[0]})
    return
  }
  const measuring=pageId==='benchmarks'
  const item=measuring?current||tools.find(item=>item.id==='color'):tools.find(item=>item.id===pageId)
  selector.hidden=!measuring
  publish(measuring?{id:pageId,name:'Benchmarks'}:item)
  select(item,code)
  $('main').focus({preventScroll:true})
}
function select(item,code=false){
  const measuring=pageId==='benchmarks'
  selector.value=item.id
  const recording=$('#recording-link')
  recording.hidden=!embedded||measuring
  if(embedded)recording.href='#/'+item.id+'/recording'
  const mobile=!measuring&&!isGlass(item)&&(embedded||params.get('example')==='mobile')
  const defaults=preset(item.id,mobile)
  Object.assign(settings,pickerStyle(item.id))
  settings.galleryStyle=mobile?'mobile':undefined
  if(!manualAppearance){
    settings.appearance=defaults.appearance
    pressed($('[data-appearance='+settings.appearance+']'))
  }
  defaultArt(defaults.art)
  current=item
  jobs.select(item.id)
  for(const {item,link} of entries){
    if(item===current) link.setAttribute('aria-current','page')
    else link.removeAttribute('aria-current')
  }
  if(finder.value && nav.querySelector('[aria-current]').parentNode.hidden) {finder.value='';filter()}
  $('#group').textContent=category(item.id)
  if(isGlass(item))glass.select(item.scene)
  $('.component-heading').hidden=measuring
  $('#number').textContent=(tools.indexOf(item)+1)+' of '+tools.length
  $('h1').textContent=measuring?'Benchmarks':item.name
  $('#description').textContent=isGlass(item)?current.description:
    (settings.galleryStyle==='mobile'&&mobileInstructions[item.id])||instructions[item.id]
  $('.value').textContent=''
  canvas.setAttribute('aria-label','Live '+item.name)
  document.title=(measuring?'Benchmarks':item.name)+' · LiquidDroid for Web'
  for(const [direction,step] of [['prev',-1],['next',1]]){
    const btn=$('#'+direction), title=neighbor(step).name
    btn.title=title
    btn.setAttribute('aria-label',(step>0?'Next':'Previous')+' component, '+title)
    btn.onclick=()=>navigate('#/'+neighbor(step).id)
  }
  for(const key of ['rust','compose'])$('[data-lang='+key+']').hidden=isGlass(item)
  if(isGlass(item)&&['rust','compose'].includes(sourceLang)){
    sourceLang='react'
    pressed($('[data-lang=react]'))
  }
  // A direct code link should work even when Wasm is unavailable.
  // Prepare the example now and mount the selected preview on demand.
  pendingPreview=true
  if(code){
    meter(false)
    if(!isGlass(item))glass.destroy()
  }
  chooseTab(code?'code':'preview')
  revealLink()
  if(window.scrollY>0)window.scrollTo({top:0,behavior:'instant'})
}
window.addEventListener('hashchange',route)
$('#reset').onclick=()=>{jobs.reset();if(isGlass(current)){glass.reset();paintSurface();}else engine?.show(current.id);notify(current.name+' reset')}
const componentURL=()=>new URL((embedded?'#/web/':'#/')+current.id+($('#code').hidden?'':'/code'),
  embedded?parent.location.href:location.href).href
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
    text=isGlass(current)?domExample(settings,artwork,pan,glass.scene):htmlExample(current,{...settings,art:artwork,pan})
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
  if(!preview){jobs.cancel();optics.cancel();tune(false)}
  $('#tune').hidden=!preview
  $('.readout').hidden=!preview
  document.body.classList.toggle('source-mode',!preview)
  for(const btn of all('.toolbar [role=tab]')){
    const selected=btn.getAttribute('aria-controls')===name
    btn.setAttribute('aria-selected',selected)
    btn.tabIndex=selected?0:-1
    if(focus&&selected)btn.focus({preventScroll:true})
  }
  $('#preview').hidden=!preview
  $('#code').hidden=preview
  optics.element.hidden=!preview||!isGlass(current)
  $('#sizes').hidden=$('#expand').hidden=$('#reset').hidden=!preview
  if(!preview)writeCode()
  else if(pendingPreview)activeSurface()
  else if(isGlass(current))paintSurface()
}
function switchTab(name,focus=false){
  chooseTab(name,focus)
  if(handset||isPage(pageId))return
  const hash='#/'+pageId+(name==='code'?'/code':'')
  if(location.hash===hash)return
  // Tab changes should survive a reload without adding a second Back stop.
  history.replaceState(history.state,'',hash)
  if(embedded)parent.postMessage({type:'liquiddroid-tab',id:pageId,view:name},location.origin)
}
for(const btn of all('.toolbar [role=tab]')){
  btn.onclick=()=>switchTab(btn.getAttribute('aria-controls'))
  btn.onkeydown=e=>{
    if(['ArrowRight','ArrowLeft','End','Home'].includes(e.key)){
      e.preventDefault()
      switchTab(e.key==='Home'||(e.key!=='End'&&btn.id==='code-tab')?'preview':'code',true)
    }
  }
}
for(const btn of all('[data-lang]'))btn.onclick=()=>{pressed(btn);sourceLang=btn.dataset.lang;writeCode()}
$('#theme').onclick=()=>{
  const light=document.documentElement.dataset.theme!=='light'
  document.documentElement.dataset.theme=light?'light':'dark'
  $('#theme').replaceChildren(glyph(light?'moon':'sun'))
  $('#theme').setAttribute('aria-label',light?'Use dark theme':'Use light theme')
  // Theme and live sample switch together. Appearance can still be overridden.
  if($('#browse').hidden)$('[data-appearance='+(light?'light':'dark')+']')?.click()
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
  if(!value)$('#sidebar').inert=true
  $(value?'#shrink':'#expand').focus({preventScroll:true})
}
$('#expand').onclick=()=>expand(true)
$('#shrink').onclick=()=>expand(false)
window.addEventListener('keydown',e=>{
  if(e.defaultPrevented||e.isComposing)return
  if(e.key==='Escape'){
    if($('#search')===document.activeElement&&finder.value) {finder.value='';filter();e.preventDefault()}
    else if(document.body.classList.contains('show-nav'))drawer(false)
    else if(stage.classList.contains('big'))expand(false)
    else jobs.cancel()
  }
  if(!handset&&e.key==='/'&&!e.metaKey&&!e.altKey&&!e.ctrlKey&&!stage.classList.contains('big')&&
    !e.target.closest('input,textarea,[contenteditable],canvas,#stage')){
    e.preventDefault()
    if(!$('#browse').hidden){
      $('.web-filter input')?.focus()
      return
    }
    drawer(true)
    finder.select()
  }
})
for(const btn of all('button[data-size]'))btn.onclick=()=>{
  jobs.reset()
  pressed(btn)
  view.dataset.size=btn.dataset.size
}
for(const key of ['quality','appearance']){
  for(const btn of all('[data-'+key+']'))btn.onclick=()=>{
    pressed(btn)
    if(key==='appearance')manualAppearance=true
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
  manualArt=true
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
      if(isGlass(current))paintSurface()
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
  if(pendingPreview||!$('#browse').hidden)return
  if(isGlass(current))paintSurface()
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
      onChange(value,id) {if(id===current.id) $('.value').textContent=caption(value,id,settings.galleryStyle)},
    })
    if(!isGlass(current)&&current.id!==initial)engine.show(current.id,settings)
    if(pendingArt!==initialImage)await engine.setBackdrop(pendingArt)
    engine.pan(pan)
    preferences()
    let elapsed=0
    while(!engine.metrics().draws) {
      await new Promise(resolve=>setTimeout(resolve,45))
      if(document.hidden||$('#preview').hidden||!$('#browse').hidden||isGlass(current))continue
      if((elapsed+=45)>12000)throw Error('No frame was drawn.')
    }
    mounted=true
    canvas.classList.add('ready')
    boot.hidden=true
    const cpu=engine.metrics().fallback
    meter($('#show-fps').checked&&!isGlass(current))
    if(!isGlass(current))$('#engine').textContent=cpu?'Rune · CPU':'Rune · WebGPU'
    $('#run').disabled=settings.reducedMotion
    if(cpu)preferences()
  } catch(err) {
    engine?.close()
    engine=null
    started=false
    boot.hidden=isGlass(current)
    boot.className='error'
    boot.replaceChildren('Couldn’t start the preview. ',make('button','Retry'))
    boot.querySelector('button').onclick=()=>start()
    if(!isGlass(current))$('#engine').textContent='Preview unavailable'
    console.error(err)
  }
}
drawer(false,false)
route()
preferences()
window.addEventListener('pagehide',e=>{
  if(!e.persisted) {cancelAnimationFrame(configFrame);optics.destroy();glass?.destroy();jobs.cancel();engine?.close();if(artUrl)URL.revokeObjectURL(artUrl)}
})
