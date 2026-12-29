// This is the same layer and lens that the React bindings mount. The viewer
// only needs the DOM runtime, even on a device without WebGPU.
import {mountGlassGroup, mountGlassLens, mountGlassSurface} from './liquiddroid/surface-core.js'
import {glyph} from './glyphs.js'

import {dockItems} from './snippets.js'
const names=dockItems.map(([name])=>name)
const symbols=dockItems.map(([,d])=>d)
const icon=i=>'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="'+symbols[i]+'"/></svg>'
const modes={tabs:'Tab bar',slider:'Volume',switch:'Switch',shape:'Logo',wallpaper:'Wallpaper'}
export function liveGlass(host, onScene, onValue, openControl) {
  const q=selector=>host.querySelector(selector)
  const player=q('#live')
  const buttons=q('#examples')
  const menu=q('#scenes')
  const item=q('#glass-bar')
  let scene='tabs', handles=[], tab=0, level=.62, enabled=true
  let previous, hideSearch
  const clean=()=>{
    hideSearch?.()
    hideSearch=undefined
    handles.reverse().forEach(h=>h.destroy())
    handles=[]
    player.replaceChildren()
    item.hidden=true
  }
  function closeMenu(focus=false){
    menu.hidden=true
    buttons.setAttribute('aria-expanded','false')
    if(focus)buttons.focus({preventScroll:true})
  }
  function toggle(){
    const opening=menu.hidden
    if(!opening){closeMenu();return}
    hideSearch?.()
    buttons.setAttribute('aria-expanded','true')
    menu.hidden=false
    menu.querySelector('[aria-pressed=true]').focus({preventScroll:true})
  }
  function currentLabel(){
    buttons.querySelector('span').textContent=modes[scene]
    for(const b of menu.querySelectorAll('[data-mode]'))b.setAttribute('aria-pressed',String(b.dataset.mode===scene))
  }
  for(const [id,name] of Object.entries(modes)){
    const b=document.createElement('button')
    b.type='button'
    b.dataset.mode=id
    b.textContent=name
    b.append(glyph('check'))
    b.onclick=()=>{
      closeMenu(true)
      if(id===scene)return
      scene=id
      currentLabel()
      clean()
      onScene()
    }
    menu.append(b)
  }
  for(const [id,name] of [['button','Button'],['time','Time picker'],['color','Color picker'],['alert','Delete photo'],['menu-separator','Menu']]){
    const b=document.createElement('button')
    b.type='button'
    b.dataset.control=id
    b.textContent=name
    b.onclick=()=>{closeMenu();openControl(id)}
    menu.append(b)
  }
  currentLabel()
  buttons.onclick=toggle
  buttons.onkeydown=e=>{if(e.key==='ArrowDown'&&menu.hidden){e.preventDefault();toggle()}}
  menu.onkeydown=e=>{
    const list=Array.from(menu.children)
    const i=list.indexOf(document.activeElement)
    const target={Home:0,End:list.length-1,ArrowDown:i+1,ArrowUp:i-1}[e.key]
    if(target!=null){e.preventDefault();list[(target+list.length)%list.length].focus()}
  }
  document.addEventListener('keydown',e=>{
    if(!menu.hidden&&e.key==='Escape'){e.preventDefault();e.stopPropagation();closeMenu(true)}
    else if(!q('#quick-search').hidden&&e.key==='Escape'){e.preventDefault();e.stopPropagation();hideSearch?.(true)}
  },true)
  for(const type of ['focusin','pointerdown'])document.addEventListener(type,e=>{
    if(!menu.hidden&&!menu.contains(e.target)&&!buttons.contains(e.target))closeMenu()
    if(!q('#quick-search').hidden&&!e.target.closest('#quick-search,.lens-search'))hideSearch?.()
  },true)
  function drawTabs(options){
    player.innerHTML='<div class="lens-set"><div class="lens-tabs"><nav aria-label="Sample destinations">'+
      names.map((n,i)=>'<button type="button" data-target="'+i+'">'+icon(i)+'<span>'+n+'</span></button>').join('')+
      '</nav></div><div class="lens-search"><button type="button" aria-label="Find a destination" aria-controls="quick-search" aria-expanded="false"></button></div></div>'
    const box=q('.lens-set'),tabs=q('.lens-tabs'),search=q('.lens-search')
    const open=search.querySelector('button')
    open.append(glyph('search'))
    const results=q('#quick-search'), input=results.querySelector('input'), list=results.querySelector('div')
    const group=mountGlassGroup(box,options)
    const left=mountGlassSurface(tabs,{borderRadius:31})
    const right=mountGlassSurface(search,{borderRadius:31})
    let lens
    function setTab(i) {
      tab=i
      lens?.update({value:i})
      onValue(names[i])
    }
    // The colored face travels with the optical boundary. Keep the actual
    // buttons in place so keyboard focus and hit testing never move.
    const copy=document.createElement('div')
    copy.className='lens-ink'
    copy.dataset.glassCopy=''
    copy.inert=true
    copy.setAttribute('aria-hidden','true')
    copy.innerHTML=names.map((n,i)=>'<span>'+icon(i)+'<span>'+n+'</span></span>').join('')
    tabs.append(copy)
    lens=mountGlassLens(tabs,{control:'tabs',value:tab,onChange:setTab,copy})
    handles.push(group,left,right,lens)
    onValue(names[tab])
    hideSearch=(focus=false)=>{
      results.hidden=true
      open.setAttribute('aria-expanded','false')
      input.value=''
      if(focus)open.focus({preventScroll:true})
    }
    function filter() {
      list.replaceChildren()
      let first=-1
      names.forEach((name,i)=>{
        if(!name.toLowerCase().includes(input.value.trim().toLowerCase()))return
        if(first<0)first=i
        const row=document.createElement('button')
        row.type='button'
        row.innerHTML=icon(i)+name
        row.onclick=()=>{
          setTab(i)
          hideSearch()
          tabs.querySelector('[data-target="'+i+'"]').focus({preventScroll:true})
        }
        list.append(row)
      })
      if(first<0)list.textContent='No matching tabs'
    }
    open.onclick=()=>{
      if(!results.hidden){hideSearch(true);return}
      results.hidden=false
      filter()
      open.setAttribute('aria-expanded','true')
      input.focus({preventScroll:true})
    }
    input.oninput=filter
    results.onkeydown=e=>{
      if(e.key==='Enter'&&e.target===input){e.preventDefault();list.querySelector('button')?.click()}
      if(['ArrowDown','ArrowUp'].includes(e.key)){
        e.preventDefault()
        const els=[input,...list.querySelectorAll('button')]
        els[(els.indexOf(e.target)+(e.key==='ArrowDown'?1:-1)+els.length)%els.length].focus()
      }
    }
    // Allow the search bubble to meet the dock. The renderer samples both
    // pieces in one pass so changing the gap produces a continuous neck.
    let frame=0,from=0,at=0,goal=0
    function ease(t){
      frame=0
      const dt=Math.min(40,t-from||16)
      from=t
      at+=(goal-at)*(1-Math.exp(-dt/48))
      if(Math.abs(goal-at)<.03)at=goal
      search.style.transform='translateX('+(-at)+'px)'
      group.update({})
      if(at!==goal)frame=requestAnimationFrame(ease)
    }
    const move=distance=>{
      goal=previous.reducedMotion||previous.opaque?0:distance*Math.min(1,previous.elasticity)
      if(!frame&&goal!==at){from=performance.now();frame=requestAnimationFrame(ease)}
    }
    search.onpointerenter=()=>move(6)
    search.onpointerdown=()=>move(12)
    search.onpointerleave=search.onpointercancel=()=>move(0)
    search.onpointerup=()=>move(0)
    handles.push({destroy(){cancelAnimationFrame(frame)}})
  }
  function create(options){
    host.dataset.scene=scene
    if(scene==='tabs')return drawTabs(options)
    if(scene==='wallpaper'){
      item.hidden=false
      handles.push(mountGlassSurface(item,{...options,radius:37}))
      return
    }
    const ctrl=document.createElement('div')
    ctrl.className='live-'+scene
    player.append(ctrl)
    if(scene==='shape'){
      ctrl.setAttribute('aria-label','LiquidDroid mark in glass')
      ctrl.setAttribute('role','img')
      handles.push(mountGlassSurface(ctrl,{...options,shape:'./mark.svg',borderRadius:0}))
      onValue('LiquidDroid')
      return
    }
    const isSlider=scene==='slider'
    const announce=()=>onValue(isSlider?Math.round(level*100)+'%':enabled?'On':'Off')
    ctrl.setAttribute('aria-label',isSlider?'Volume':'Liquid Glass')
    ctrl.setAttribute('role',scene)
    ctrl.tabIndex=0
    const piece=mountGlassSurface(ctrl,{...options,borderRadius:isSlider?22:27})
    const lens=mountGlassLens(ctrl,{control:scene,width:isSlider?46:48,height:isSlider?32:42,
      inset:6,value:isSlider?level:Number(enabled),onChange:value=>{
        if(isSlider)level=value
        else enabled=!!value
        announce()
      }})
    handles.push(piece,lens)
    announce()
  }
  return {
    get scene(){return scene},
    update(options){
      previous={...previous,...options}
      if(!handles.length)create(previous)
      else handles[0].update(previous)
      if(scene==='wallpaper')onValue(item.querySelector('span').textContent)
    },
    reset(){
      clean()
      tab=0;level=.62;enabled=true
    },
    destroy(){closeMenu();clean()}
  }
}
