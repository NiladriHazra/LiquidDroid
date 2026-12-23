import {icon} from './icons.mjs'

const chips = (items, active=0) => `<div class="ld-segments" role="group" aria-label="Choose an option" style="--n:${items.length};--pos:${active}">${items.map((item,i)=>`<button aria-pressed="${i===active}">${item}</button>`).join('')}</div>`
export const toggle = (label, on=true) => `<button class="ld-switch" aria-label="${label}" role="switch" aria-checked="${on}"><span></span></button>`
const row = (label, content) => `<div class="ld-row"><strong>${label}</strong>${content}</div>`
export const range = (label, value, glyph='', max=100) => `<div class="ld-range ${glyph?'ld-volume':''}" style="--level:${value*100/max}%">${glyph?icon(glyph,20):''}<input aria-label="${label}" type="range" min="0" max="${max}" value="${value}"></div>`
export function mountRange(root, signal, onChange) {
  for (const input of root.querySelectorAll('input[type=range]')) {
    input.addEventListener('input',()=>{
      input.parentElement.style.setProperty('--level', input.valueAsNumber*100/input.max+'%')
      onChange?.(input)
    },{signal})
  }
}
export function dockMarkup(items, active = 0) {
  return `<div class="ld-dock ld-glass" role="group" aria-label="Dock" style="--n:${items.length};--pos:${active}">${items.map(([name, symbol],i)=>`<button type="button" aria-pressed="${i===active}">${icon(symbol,22)}<span>${name}</span></button>`).join('')}</div>`
}
export function bindDock(node, signal, change) {
  const buttons = [...node.querySelectorAll('button')]
  let dragging = false
  let committed = buttons.findIndex(b=>b.getAttribute('aria-pressed')==='true')
  const select = (i,commit) => {
    node.style.setProperty('--pos',i)
    if (!commit) return
    buttons.forEach((btn,j)=>btn.setAttribute('aria-pressed',j===i))
    if (i !== committed) { committed = i; change(i) }
  }
  const position = event => {
    const rect = node.getBoundingClientRect()
    return Math.min(buttons.length-1,Math.max(0,(event.clientX-rect.left)*buttons.length/rect.width-.5))
  }
  for (const [i,btn] of buttons.entries()) {
    btn.addEventListener('click',()=>select(i,true),{signal})
    btn.addEventListener('keydown',e=>{
      if (!['ArrowLeft','ArrowRight'].includes(e.key)) return
      e.preventDefault()
      const n = (i+(e.key==='ArrowLeft'?-1:1)+buttons.length)%buttons.length
      buttons[n].focus()
      select(n,true)
    },{signal})
  }
  node.addEventListener('pointerdown',e=>{
    if (!e.isPrimary || e.button!==0) return
    dragging = e.clientX
    node.setPointerCapture(e.pointerId)
    select(Math.round(position(e)), false)
  },{signal})
  node.addEventListener('pointermove',e=>{
    if (dragging===false || !node.hasPointerCapture(e.pointerId) || Math.abs(e.clientX-dragging)<4 && !node.classList.contains('drag')) return
    node.classList.add('drag')
    select(position(e),false)
  },{signal})
  node.addEventListener('pointerup',e=>{
    if (dragging===false || !e.isPrimary) return
    dragging = false
    node.classList.remove('drag')
    select(Math.round(position(e)),true)
  },{signal})
  node.addEventListener('lostpointercapture',()=>{
    dragging = false
    node.classList.remove('drag')
    select(committed,false)
  },{signal})
  return index => select(index,true)
}
export function bindSwitch(button, signal, change) {
  let start = null
  const commit = value => { button.setAttribute('aria-checked',value); change(value) }
  button.addEventListener('click',event=>{
    if (event.detail === 0) commit(button.getAttribute('aria-checked')!=='true')
  },{signal})
  button.addEventListener('pointerdown',e=>{
    if (!e.isPrimary || e.button !== 0) return
    start = e.clientX
    button.setPointerCapture(e.pointerId)
  },{signal})
  const side = e => e.clientX - button.getBoundingClientRect().left > button.getBoundingClientRect().width / 2
  button.addEventListener('pointermove',e=>{
    if(start !== null && Math.abs(e.clientX-start)>3) button.dataset.slide = String(side(e))
  },{signal})
  button.addEventListener('pointerup',e=>{
    if (!e.isPrimary || start===null) return
    commit(Math.abs(e.clientX-start)>4 ? side(e) : button.getAttribute('aria-checked')!=='true')
  },{signal})
  button.addEventListener('lostpointercapture',()=>{ start = null; delete button.dataset.slide },{signal})
}
const ids = ['app','theme','host','pane','wallpaper','wallpaper-layer','portable','button','icon','icon-button','badge','switch','slider','adaptive-slider','volume-slider','stepper','segments','material','dock']
export const isControl = id => ids.includes(id)
export function mountControl(root,id,signal) {
  if (!ids.includes(id)) throw Error('Missing control '+id)
  const stage = document.createElement('div')
  stage.className = 'ld-demo'
  root.replaceChildren(stage)
  const label = {
    app:'Dark appearance', theme:'Reduce transparency', 'switch':'Notifications', material:'Downloads',
  }[id]
  const panel = (html, cls = '') => {stage.innerHTML = `<div class="ld-panel ld-glass ${cls}">${html}</div>`}
  const get = q => stage.querySelector(q)
  const handle = (q,fn) => get(q).addEventListener('click',fn,{signal})
  const screen = root.closest('.screen')
  const layer = screen.closest('.device-stage')
  const reset = () => {
    screen.classList.remove('dimmed','ld-pan')
    screen.style.removeProperty('--shift')
    layer.style.removeProperty('--scene')
  }
  signal.addEventListener('abort',reset,{once:true})
  if (label) {
    const set = on => {
      if (id === 'theme') get('.ld-panel').classList.toggle('opaque',on)
      if (id === 'app') {
        screen.classList.toggle('dimmed',on)
        get('.ld-panel').classList.toggle('night',on)
      }
      if (id==='material') get('button.ld-blue').disabled = !on
    }
    const initial = id === 'switch' || id === 'material'
    panel(row(label,toggle(label,initial))+(id==='material'?'<button class="ld-blue">Save</button>':''))
    if (id==='material') handle('.ld-blue', e=>{e.currentTarget.textContent='Saved'})
    bindSwitch(get('.ld-switch'),signal,on=>{
      if(id==='material') get('.ld-blue').textContent='Save'
      set(on)
    })
    set(initial)
  } else if (id === 'dock') {
    const tabs = [['Home','home'],['Saved','star'],['Audio','wave'],['Settings','gear']]
    stage.innerHTML = `<div class="ld-destination" aria-live="polite">Home</div>${dockMarkup(tabs)}`
    bindDock(get('.ld-dock'),signal,i=>{ get('.ld-destination').textContent=tabs[i][0] })
  } else if (id === 'segments') {
    const choices = ['Day','Week','Month']
    panel(chips(choices),'ld-small')
    bindDock(get('.ld-segments'),signal,()=>{})
  } else if (id === 'stepper') {
    let count = 2, delay, interval
    panel(`<div class="ld-row"><strong>Guests</strong><output aria-live="polite">2</output><div class="ld-step"><button aria-label="Remove guest">${icon('minus')}</button><button aria-label="Add guest">${icon('plus')}</button></div></div>`)
    const buttons = get('.ld-step').querySelectorAll('button')
    function stop(){ clearTimeout(delay); clearInterval(interval) }
    signal.addEventListener('abort',stop,{once:true})
    for (const [i,button] of buttons.entries()) {
      const increment = () => {
        count = Math.max(1,Math.min(8,count+(i?1:-1)))
        get('output').value = count
        buttons[0].disabled = count<=1; buttons[1].disabled = count>=8
      }
      button.addEventListener('click',e=>{ if(!e.detail) increment() },{signal})
      button.addEventListener('pointerdown',e=>{
        if(!e.isPrimary || e.button!==0) return
        stop(); button.setPointerCapture(e.pointerId); increment()
        delay=setTimeout(()=>{interval=setInterval(increment,120)},380)
      },{signal})
      for (const name of ['pointerup','pointercancel','lostpointercapture']) button.addEventListener(name,stop,{signal})
    }
  } else if (id.endsWith('slider')) {
    const volume = id==='volume-slider', stepped = id==='adaptive-slider'
    const name = volume?'Volume':stepped?'Intensity':'Brightness'
    panel(row(name,'<output>50%</output>')+range(name,stepped?1:50,volume?'volume':'',stepped?2:100)+(stepped?row('Snap to steps',toggle('Snap to steps')):''),'ld-slider-panel')
    mountRange(stage,signal,input=>{get('output').value = Math.round(100*input.valueAsNumber/input.max)+'%'})
    if(stepped) bindSwitch(get('.ld-switch'),signal,on=>{
      const input = get('input')
      const percentage = input.valueAsNumber / input.max
      input.max = on?2:100
      input.value = Math.round(percentage*input.max)
      input.dispatchEvent(new Event('input'))
    })
  } else if (['icon-button','icon','button','badge','pane'].includes(id)) {
    const read = on => ({
      button:on?'Saved':'Save draft',pane:on?'Pinned':'Pin this note',
      badge:icon('star',32)+(!on?'<small>3</small>':''),
      icon:icon('heart',30)+(on?'Liked':'Like'), 'icon-button':icon('heart',32),
    })[id]
    const title = {badge:'Read updates', 'icon-button':'Favorite'}[id]
    stage.innerHTML = `<button type="button" class="ld-action ld-glass ld-${id}" ${title?'aria-label="'+title+'"':''} aria-pressed="false">${read(false)}</button>`
    handle('button', e=>{
      const b=e.currentTarget, on=b.getAttribute('aria-pressed')!=='true'
      b.innerHTML=read(on)
      b.setAttribute('aria-pressed',on)
    })
  } else {
    const wallpaper = id === 'wallpaper'
    stage.innerHTML = `<button class="ld-glass ld-action ld-pane" aria-pressed="false">${wallpaper?'Change wallpaper':'Move the glass'}${icon(wallpaper?'layers':'arrow')}</button>`
    let next=false, start=null
    const btn=get('button')
    if (!wallpaper) {
      btn.style.touchAction = 'none'
      btn.addEventListener('pointerdown',e=>{
        start=[e.clientX,e.clientY];btn.setPointerCapture(e.pointerId)
      },{signal})
      btn.addEventListener('pointermove',e=>{
        if(!start) return
        const rect=stage.getBoundingClientRect(),box=btn.getBoundingClientRect()
        const dx=Math.min(1,Math.max(-1,(e.clientX-start[0])*2/rect.width))
        const dy=Math.min(1,Math.max(-1,(e.clientY-start[1])*2/rect.height))
        const cap=(v,max)=>Math.max(-max,Math.min(max,v))
        btn.style.transform=`translate(${cap(dx*stage.clientWidth,(stage.clientWidth-btn.offsetWidth)/2)}px,${cap(dy*stage.clientHeight,(stage.clientHeight-btn.offsetHeight)/2)}px)`
        if(box.height>0) screen.style.setProperty('--shift',`${50+dx*40}%`)
      },{signal})
      btn.addEventListener('lostpointercapture',()=> {start=null; btn.style.transform=''}, {signal})
    }
    handle('button',()=>{
      next=!next
      btn.setAttribute('aria-pressed',next)
      if(wallpaper) layer.style.setProperty('--scene',next?'url(./assets/lagoon.webp)':'url(./assets/alpine.webp)')
      else {screen.classList.toggle('ld-pan',next); screen.style.removeProperty('--shift')}
    })
  }
}
