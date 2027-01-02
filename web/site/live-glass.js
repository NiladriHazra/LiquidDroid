// This is the same layer and lens that the React bindings mount. The viewer
// only needs the DOM runtime, even on a device without WebGPU.
import {mountGlassGroup, mountGlassLens, mountGlassSurface} from './liquiddroid/surface-core.js'
import {glyph} from './glyphs.js'

import {bindAction,buttons,actionSpec,singleMarkup,photoCSS,plainCSS} from './photo-buttons.js'
import {dockItems,dockCSS} from './snippets.js'
const names=dockItems.map(([name])=>name)
const symbols=dockItems.map(([,d])=>d)
const icon=i=>'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="'+symbols[i]+'"/></svg>'
export function liveGlass(host, onValue, movePhoto) {
  const q=selector=>host.querySelector(selector)
  const player=q('#live')
  const item=q('#glass-bar')
  let scene='plain', handles=[], tab=0, level=.62, enabled=true
  let previous, hideSearch
  const clean=()=>{
    hideSearch?.()
    hideSearch=undefined
    handles.reverse().forEach(h=>h.destroy())
    handles=[]
    player.replaceChildren()
    item.hidden=true
  }
  function drawTabs(options){
    player.innerHTML='<style>'+dockCSS+'</style><div class="lens-set"><div class="lens-tabs"><nav aria-label="Sample destinations">'+
      names.map((n,i)=>'<button type="button" data-target="'+i+'">'+icon(i)+'<span>'+n+'</span></button>').join('')+
      '</nav></div><div class="lens-search"><button type="button" aria-label="Find a destination" aria-controls="quick-search" aria-expanded="false"></button></div></div>'
    const box=q('.lens-set'),tabs=q('.lens-tabs'),search=q('.lens-search')
    const open=search.querySelector('button')
    open.append(glyph('search'))
    const results=q('#quick-search'), input=results.querySelector('input'), list=results.querySelector('div')
    const group=mountGlassGroup(box,options)
    const left=mountGlassSurface(tabs,{borderRadius:50})
    const right=mountGlassSurface(search,{borderRadius:50})
    let lens
    function setTab(i) {
      tab=i
      lens?.update({value:i})
      onValue(names[i])
    }
    lens=mountGlassLens(tabs,{control:'tabs',value:tab,onChange:setTab})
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
    const events=new AbortController()
    const listeners={capture:true,signal:events.signal}
    document.addEventListener('keydown',e=>{
      if(!results.hidden&&e.key==='Escape'){
        e.preventDefault()
        e.stopPropagation()
        hideSearch?.(true)
      }
    },listeners)
    for(const type of ['focusin','pointerdown'])document.addEventListener(type,e=>{
      // On WebKit a tap on a result can focus the enclosing main element
      // between pointerup and click. Keep the result mounted for that click.
      if(e.type==='focusin' && e.target.contains(host))return
      if(!results.hidden&&!e.target.closest('#quick-search,.lens-search'))hideSearch?.()
    },listeners)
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
      const dt=Math.max(1,Math.min(40,t-from||16))
      from=t
      at+=(goal-at)*(1-Math.exp(-dt/48))
      if(Math.abs(goal-at)<.03)at=goal
      search.style.transform='translateX('+(search.matches(':dir(rtl)')?at:-at)+'px)'
      group.update({})
      if(at!==goal)frame=requestAnimationFrame(ease)
    }
    const move=distance=>{
      const gap=parseFloat(getComputedStyle(box).columnGap)
      const amount=Math.min(gap,distance)*Math.min(1,previous.elasticity)
      goal=previous.reducedMotion||previous.opaque?0:amount
      if(!frame&&goal!==at){from=performance.now();frame=requestAnimationFrame(ease)}
    }
    search.onpointerenter=()=>move(6)
    search.onpointerdown=()=>move(12)
    search.onpointerleave=search.onpointercancel=()=>move(0)
    search.onpointerup=()=>move(0)
    handles.push({destroy(){
      cancelAnimationFrame(frame)
      events.abort()
      input.oninput=results.onkeydown=null
      list.replaceChildren()
    }})
  }
  function create(options){
    host.dataset.scene=scene
    if(scene==='tabs')return drawTabs(options)
    if(scene==='plain'||buttons[scene]){
      player.innerHTML=`<style>${scene==='plain'?plainCSS:photoCSS}</style>${singleMarkup(scene)}`
      const control=player.querySelector('div')
      handles.push(mountGlassSurface(control,{...options,borderRadius:40}))
      if(scene==='plain'){
        const input=control.querySelector('input')
        input.onfocus=()=>input.select()
        onValue('')
      }else{
        const spec=actionSpec(scene)
        handles.push(bindAction(control.querySelector('button'),spec,movePhoto,onValue))
        onValue(spec.active?spec.label:spec.step?'':'Off')
      }
      return
    }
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
    // Paint above the refracted backdrop and below the separately moving knob.
    const track=document.createElement('span')
    track.className='live-track'
    track.setAttribute('aria-hidden','true')
    ctrl.append(track)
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
    select(next){
      if(scene===next)return
      this.reset()
      previous=undefined
      scene=next
    },
    update(options){
      previous={...previous,...options}
      if(!handles.length)create(previous)
      else handles[0].update(previous)
      if(scene==='wallpaper'||buttons[scene]?.step){
        const label=item.querySelector('[aria-live]').textContent
        onValue(label)
      }
    },
    reset(){
      clean()
      tab=0;level=.62;enabled=true
    },
    destroy(){this.reset();previous=undefined}
  }
}
