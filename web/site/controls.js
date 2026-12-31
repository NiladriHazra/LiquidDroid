// Values stay in the same units as the library. The range input gives mouse,
// touch, screen reader and keyboard users one shared interaction.
export const glassDefaults=Object.freeze({
  tint:'auto',tintOpacity:.7,frost:10,refraction:1,depth:20,zoom:1,
  dispersion:0,shine:1,lightAngle:0,shadow:.5,saturation:1.45,brightness:1,
  elasticity:1,merge:3,followPointer:false
})
// Always clear styles that belonged to the previous component.
export function pickerStyle(id){
  return {colorStyle:id==='color'?'sheet':undefined,
    durationStyle:['timer','countdown'].includes(id)?'wheels':undefined}
}
const ranges=[
  ['tintOpacity','Tint opacity',0,1,.01],
  ['frost','Frost',0,24,.2,'px'],
  ['refraction','Refraction',0,2,.01],
  ['depth','Depth',0,48,1,'px'],
  ['zoom','Zoom',.75,1.5,.01,'×'],
  ['dispersion','Dispersion',0,1,.01],
  ['shine','Shine',0,2,.02],
  ['lightAngle','Light angle',-180,180,1,'°'],
  ['shadow','Shadow',0,1,.01],
  ['saturation','Saturation',0,2,.01],
  ['brightness','Brightness',.5,1.5,.01],
  ['elasticity','Elasticity',0,2,.02],
  ['merge','Merge',0,36,.5,'px'],
  ['pan','Backdrop position',0,100,1,'%']
]
function dial([name,label,min,max,step,unit=''],value,change){
  const root=document.createElement('div')
  root.className='dial'
  root.dataset.knob=name
  const input=document.createElement('input')
  const text=document.createElement('label')
  const output=document.createElement('button')
  Object.assign(input,{type:'range',id:name==='refraction'?'strength':name,min,max,step})
  input.setAttribute('aria-label',label)
  text.htmlFor=input.id
  text.textContent=label
  output.type='button'
  output.title='Enter a value'
  output.setAttribute('aria-label','Edit '+label.toLowerCase())
  function paint(){
    const n=input.valueAsNumber
    root.style.setProperty('--position',((n-min)*100/(max-min))+'%')
    output.textContent=n+unit
    input.setAttribute('aria-valuetext',n+unit)
  }
  input.oninput=()=>{paint();change(name,input.valueAsNumber)}
  input.ondblclick=()=>{input.value=value;input.oninput()}
  output.onclick=()=>{
    if(input.disabled)return
    const editor=document.createElement('input')
    Object.assign(editor,{type:'number',min,max,step,value:input.value,inputMode:'decimal'})
    editor.setAttribute('aria-label',label+' value')
    const finish=commit=>{
      if(!editor.isConnected)return
      editor.onblur=null
      if(commit&&Number.isFinite(editor.valueAsNumber)){
        input.value=editor.value
        input.oninput()
      }
      editor.replaceWith(output)
    }
    editor.onkeydown=e=>{
      if(e.key==='Enter'||e.key==='Escape'){e.preventDefault();finish(e.key==='Enter');output.focus()}
    }
    editor.onblur=()=>finish(true)
    output.replaceWith(editor)
    editor.focus()
    editor.select()
  }
  root.append(text,input,output)
  const set=v=>{input.value=v;paint()}
  set(value)
  return {name,root,set,disable(yes){input.disabled=output.disabled=yes}}
}
export function inspector(settings,change,displayRate) {
  const list=document.querySelector('#optical')
  const tint=document.querySelector('#tint')
  const tintLabel=document.querySelector('#tint-hex')
  const follow=document.querySelector('#follow')
  const fps=document.querySelector('#show-fps')
  const controls=ranges.map(row=>dial(row,row[0]==='pan'?50:glassDefaults[row[0]],change))
  const auto=document.querySelector('#auto-tint')
  const showTint=value=>{
    const active=value==='auto'
    tint.value=active?'#1a1a1b':value
    tintLabel.textContent=active?'Auto':value
    auto.hidden=active
    tint.closest('.dial').classList.toggle('automatic',active)
  }
  tint.oninput=()=>{showTint(tint.value);change('tint',tint.value)}
  auto.onclick=()=>{showTint('auto');change('tint','auto');tint.focus()}
  follow.onchange=()=>change('followPointer',follow.checked)
  fps.onchange=()=>displayRate(fps.checked)
  list.querySelector('.toggles').before(...controls.map(c=>c.root))
  function refresh(id) {
    tint.disabled=settings.opaque
    tint.value=settings.tint
    tintLabel.textContent=tint.value
    follow.disabled=settings.reducedMotion||settings.opaque
    follow.checked=!follow.disabled&&settings.followPointer
    for(const c of controls){
      const {name}=c
      c.root.hidden=name==='merge'&&id!=='dock'&&id!=='glass-tabs'
      const motion=name==='elasticity'
      const flat=settings.opaque || (settings.quality==='frosted' &&
        ['refraction','depth','zoom','dispersion','shadow','brightness','saturation'].includes(name))
      c.disable(name==='pan'?false:motion?settings.reducedMotion:flat)
      if(name!=='pan')c.set(settings[name])
    }
  }
  return {
    refresh,
    home(){controls.find(c=>c.name==='pan').set(50);fps.checked=false;displayRate(false)}
  }
}

// Count encoded frames during active draws only. No synthetic frame loop.
export function drawMeter(element,metrics){
  let timer,observer,inside=false,visible=true,previous
  const tick=()=>{
    const current=metrics()
    if(!current)return
    const now=performance.now()
    const frames=previous?current.draws-previous.draws:0
    const label=frames>0?Math.round(frames*1000/(now-previous.time))+' fps':'Idle'
    if(element.textContent!==label)element.textContent=label
    previous={time:now,draws:current.draws}
  }
  function refresh(){
    clearInterval(timer)
    previous=null
    if(visible&&inside&&!document.hidden){tick();timer=setInterval(tick,600)}
  }
  observer=new IntersectionObserver(entries=>{inside=entries.at(-1).isIntersecting;refresh()})
  observer.observe(element)
  document.addEventListener('visibilitychange',refresh)
  return show=>{visible=show;element.hidden=!show;refresh()}
}
