// A small, working app shared by the live tour and its portrait captures.
import {mountGlassGroup,mountGlassSurface,mountGlassLens} from './liquiddroid/surface-core.js'
import {screens,screenFor} from './tour-list.js'
import {glassDefaults} from './controls.js'
import {glyph} from './glyphs.js'
import {artworkFiles} from './snippets.js'
import {materials,motionStudy} from './demo-glass.js'
import {pickers,controls,examples,library,timer} from './demo-controls.js'

const root=document.querySelector('#demo')
const args=new URLSearchParams(location.search)
const embedded=parent!==window&&args.get('embed')==='1'
const url=key=>'./liquiddroid/'+artworkFiles[key]
// The same pre-rendered artwork feeds CSS and both refracting panels.
// Keep the vector original in the package for applications using it.
const art=key=>key==='lagoon'?'./lagoon.webp':key==='split'?'./split.svg':url(key)
const route=id=>embedded?'#/web/tour/'+id+'/live':'#/'+id
const home=embedded?'#/web/tour':'./#/tour'
// A fragment otherwise resolves against demo.html even on a _parent link.
// Set the URL when creating links, including those added by the live search.
const address=hash=>embedded
  ?new URL(hash,parent.location.href).href.replaceAll('&','&amp;').replaceAll('"','&quot;')
  :hash
const prefs={mode:embedded&&['light','dark'].includes(args.get('theme'))?args.get('theme')==='dark':null,
  opacity:false,reduce:false}
const systemDark=matchMedia('(prefers-color-scheme: dark)')
const icon=key=>glyph(key).outerHTML
const nav=[['index','Browse','grid'],['materials','Materials','layers'],['mix-console','Controls','wave'],['appearance','Settings','gear']]
let lifetime

function screen(item){
  const {id,name,theme}=item
  const events=new AbortController(),{signal}=events
  const mounted=[], pending=[]
  const dark=prefs.mode==='system'?systemDark.matches:prefs.mode??['dark','ink','lagoon','split'].includes(theme)
  const scene=artworkFiles[theme]||theme==='split'
  const themeKey=dark?'dark':'light'
  root.classList.toggle('opacity',prefs.opacity)
  root.classList.toggle('reduce',prefs.reduce)
  const head=scene?'':name
  root.dataset.theme=themeKey
  root.dataset.screen=id
  delete root.dataset.ready
  if(scene)root.dataset.scene=theme
  else delete root.dataset.scene
  root.style.backgroundImage=scene?'url("'+art(theme)+'")':''
  document.title=name+' · LiquidDroid for Web'
  document.querySelector('[name=theme-color]').content=dark?'#020203':'#eceff3'
  const link=(to,text,css='')=>`<a class="${css}" href="${address(route(to))}"${embedded?' target="_parent"':''}>${text}</a>`
  const round=(key,label,action)=>`<button type="button" class="round" data-click="${action}" aria-label="${label}">${icon(key)}</button>`
  const row=(label,value)=>`<div class="row"><span>${label}</span><small>${value}</small></div>`
  const jump=(to,title,value='')=>link(to,`<span>${title}</span><small>${value}</small>${icon('right')}`,'row')
  const button=(title,key,style='')=>`<button type="button" class="action ${style}" data-click="${key}">${title}</button>`
  const strip=(key,labels,value=0)=>`<div class="segmented" data-choice="${key}" data-value="${value}" role="group" aria-label="${key}">${labels.map(label=>`<button type="button">${label}</button>`).join('')}</div>`
  const toggle=(label,key,on=false)=>`<div class="row"><span>${label}</span><button type="button" class="toggle" role="switch" data-choice="${key}" data-value="${+on}" aria-label="${label}"></button></div>`
  const canvas=(component,height)=>`<div class="stage" style="height:${height}px">
    <canvas data-demo="${component}" aria-label="${name}"></canvas><span class="loading" role="status" aria-label="Loading"></span></div>`
  const q=selector=>root.querySelector(selector)
  const all=selector=>[...root.querySelectorAll(selector)]
  const on=(target,type,fn)=>target.addEventListener(type,fn,{signal})
  const keep=controller=>{mounted.push(controller);return controller}
  const register=cleanup=>keep({destroy:cleanup})
  const handlers=new Map()
  const action=(key,fn)=>handlers.set(key,fn)
  const fire=(key,value,el)=>handlers.get(key)?.(value,el)
  const back=`<a class="round" href="${address(home)}" aria-label="Back to app tour"${embedded?' target="_parent"':''}>${icon('left')}</a>`
  const group=id==='lens'?'Refraction':id==='light-shift'?'Adaptive glass':scene?'Materials':name
  const rail=()=>`<div class="rail">
    <nav aria-label="App sections" data-choice="Sections" data-value="${Math.max(0,nav.findIndex(([key])=>key===id))}">
      ${nav.map(([,title,key])=>`<button type="button">${icon(key)}${title}</button>`).join('')}
    </nav>
    ${link('find',icon('search')+'<span class="visually-hidden">Search</span>','bar-link')}
  </div>`
  const go=to=>{if(embedded)parent.location.hash=route(to);else location.hash=route(to)}
  const settings={...glassDefaults,appearance:themeKey,opaque:prefs.opacity,reducedMotion:prefs.reduce,intro:false}
  const plates=[],lenses=[]
  function plate(create,host,options){
    const controller=keep(create(host,{...settings,...options}))
    plates.push(controller)
    return controller
  }
  const glass=(host,options)=>plate(mountGlassSurface,host,options)
  const groupGlass=(host,options)=>plate(mountGlassGroup,host,options)
  let modeLens
  function lens(host,options){
    const controller=keep(mountGlassLens(host,{...options,reducedMotion:prefs.reduce}))
    lenses.push(controller)
    return controller
  }
  function changePreference(key,value){
    prefs[key]=value
    root.classList.toggle(key,value)
    if(key==='reduce')for(const controller of lenses)controller.update({reducedMotion:value})
  }
  let engine
  const sample={
    root,item,id,name,scene,theme,dark,settings,art,signal,prefs,
    screens,link,button,round,row,jump,icon,toggle,strip,canvas,changePreference,
    q,all,on,action,fire,register,go,glass,groupGlass,lens,
    engine:()=>engine,changeTheme,
  }
  const spec=materials(sample)??motionStudy(sample)??timer(sample)??library(sample)??
    pickers(sample)??controls(sample)??examples(sample)
  if(!spec)throw Error('No demo for '+id)
  const {title=head,html}=spec
  root.innerHTML=`<header class="head">
    ${back}${spec.toolbar||''}${scene?'<strong>'+group+'</strong>':''}
    ${round(dark?'sun':'moon',dark?'Light appearance':'Dark appearance','theme')}
  </header>
  <section class="page" aria-label="${name}">
    ${title?`<h1>${title}</h1>`:`<h1 class="visually-hidden">${name}</h1>`}
    ${html}
  </section>
  ${spec.rail===false?'':rail()}`
  function background(){
    return new Blob([
      `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32"><path fill="${settings.appearance==='dark'?'#020203':'#eceff3'}" d="M0 0h32v32H0z"/></svg>`,
    ],{type:'image/svg+xml'})
  }
  function applyAppearance(){
    engine.configure({appearance:settings.appearance})
    if(spec.backdrop==null)return engine.setBackdrop(background())
  }
  function changeTheme(mode){
    prefs.mode=mode
    const next=mode==='system'?systemDark.matches:mode
    const appearance=next?'dark':'light'
    if(modeLens){
      const value=mode==='system'?0:next?2:1
      q('[data-choice=Mode]').dataset.value=String(value)
      modeLens.update({value})
    }
    if(appearance===root.dataset.theme)return
    // Keep the timer, edits, scroll position and focused DOM nodes alive.
    // A material study continues to sample its chosen photo.
    settings.appearance=root.dataset.theme=appearance
    document.querySelector('[name=theme-color]').content=next?'#020203':'#eceff3'
    if(engine)applyAppearance()?.catch(error=>{if(!signal.aborted)console.error(error)})
    if(!spec.keepAppearance)for(const layer of plates)layer.update({appearance})
    spec.themeChanged?.()
    const button=q('[data-click=theme]')
    button.setAttribute('aria-label',next?'Light appearance':'Dark appearance')
    button.replaceChildren(glyph(next?'sun':'moon'))
  }
  action('theme',()=>changeTheme(root.dataset.theme!=='dark'))
  action('Sections',index=>go(nav[index][0]))
  on(root,'click',event=>{
    const el=event.target.closest('[data-click]')
    if(el)fire(el.dataset.click,null,el)
  })
  for(const el of all('[data-choice]')){
    const control=el.matches('.toggle')?'switch':el.matches('.segmented')?'segments':'tabs'
    const key=el.dataset.choice
    const controller=lens(el,{control,value:Number(el.dataset.value),
      ...control==='switch'?{width:30,height:29,inset:3}:{},
      onChange:value=>{
        el.dataset.value=String(value)
        fire(key,value,el)
      }})
    if(key==='Mode')modeLens=controller
    if(key==='Sections'){
      // A destination can be selected already when entering a nested demo.
      // Tapping it should still take the visitor to the section root.
      on(el,'click',event=>{
        const button=event.target.closest('button')
        if(!button)return
        const i=[...el.querySelectorAll('button')].indexOf(button)
        if(Number(el.dataset.value)===i&&nav[i][0]!==id)go(nav[i][0])
      })
    }
  }
  const node=q('canvas[data-demo]')
  if(node){
    const {demo:component}=node.dataset
    pending.push((async()=>{
      const {mount}=await import('./liquiddroid/index.js')
      if(signal.aborted)return
      const {appearance}=settings
      const controller=await mount(node,{...settings,...spec.settings,component,
        onDimChange:spec.onDimChange,
        backdrop:spec.backdrop??background(),renderer:args.get('renderer')==='cpu'?'cpu':'auto',
        onChange:value=>{
          if(signal.aborted)return
          node.dataset.value=String(value)
          spec.change?.(value)
        }})
      if(signal.aborted){controller.close();return}
      engine=controller
      register(()=>controller.close())
      spec.mounted?.(engine,node)
      if(appearance!==settings.appearance)await applyAppearance()
      if(!signal.aborted)node.parentElement.classList.add('loaded')
    })())
  }
  spec.init?.()
  root.focus({preventScroll:true})
  Promise.all(pending).then(()=>{
    if(!signal.aborted)root.dataset.ready=id
  }).catch(error=>{
    if(signal.aborted)return
    const status=q('.loading')
    if(status){status.textContent='Unable to load the control.';status.classList.add('failed')}
    console.error(error)
  })
  return {changeTheme,destroy(){
    events.abort()
    for(const instance of mounted.reverse())instance.destroy()
  }}
}

function show(){
  lifetime?.destroy()
  lifetime=screen(screenFor(location.hash.slice(2))??screens[0])
}
window.addEventListener('hashchange',show)
window.addEventListener('pagehide',event=>{if(!event.persisted)lifetime?.destroy()})
systemDark.addEventListener('change',()=>{if(prefs.mode==='system')lifetime.changeTheme('system')})
window.addEventListener('message',event=>{
  if(!embedded||event.origin!==location.origin||event.source!==parent)return
  if(event.data?.type==='liquiddroid-reset'&&event.data.id===root.dataset.ready)show()
  if(event.data?.type==='liquiddroid-demo'&&screenFor(event.data.id)){
    const hash='#/'+event.data.id
    if(location.hash!==hash){
      history.replaceState(history.state,'',hash)
      show()
    }
  }
  if(event.data?.type==='liquiddroid-theme'&&['light','dark'].includes(event.data.theme)){
    lifetime.changeTheme(event.data.theme==='dark')
  }
})
show()
