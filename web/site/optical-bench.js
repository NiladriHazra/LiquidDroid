import {download} from './download.js'
import {glyph} from './glyphs.js'

const samples=120, warmup=8, longGap=33.34
const names={tabs:'tab bar',slider:'volume slider',switch:'switch',shape:'logo',wallpaper:'wallpaper picker'}
const ms=value=>value.toFixed(1)+' ms'

function summary(intervals){
  const sorted=[...intervals].sort((a,b)=>a-b)
  const rank=q=>sorted[Math.ceil(q*sorted.length)-1]
  return {
    intervals, median:rank(.5), p95:rank(.95), peak:sorted.at(-1),
    longFrames:sorted.filter(dt=>dt>longGap).length,
    duration:intervals.reduce((sum,dt)=>sum+dt,0)
  }
}

function snapshot({scene,settings,artwork,pan}){
  // A local file, image element or URL must never make its way into an export.
  const options={}
  for(const key of ['refraction','brightness','saturation','shine','depth','zoom','frost',
      'lightAngle','shadow','dispersion','merge','elasticity','tintOpacity']){
    if(Number.isFinite(settings[key]))options[key]=settings[key]
  }
  if(/^#[a-f\d]{6}$/i.test(settings.tint))options.tint=settings.tint
  else options.tint='auto'
  options.followPointer=Boolean(settings.followPointer)
  return {scene,settings:options,artwork:['lagoon','pearl','ink'].includes(artwork)?artwork:'custom',
    pan:Number.isFinite(pan)?pan:.5}
}

function surfaceRun(view,progress,done){
  const {stage,update,settings}=view
  const base=snapshot(view)
  const original={lightAngle:settings.lightAngle,refraction:settings.refraction,onDraw:settings.onDraw}
  const light=original.lightAngle??0
  const start=original.refraction??1
  const range=start>1.5?-.45:.45
  const intervals=[],draws=[]
  const events=new AbortController()
  let frame=0,canvas,width,height,started,last,closed=false,remaining=warmup
  const timer=setTimeout(()=>finish('The glass did not finish loading. Please try again.'),8000)

  function finish(message,result){
    if(closed)return
    closed=true
    clearTimeout(timer)
    cancelAnimationFrame(frame)
    events.abort()
    if(canvas?.isConnected)update(original)
    done(message,result)
  }
  function painted(time){
    if(!closed&&started!=null)draws.push(time-started)
  }
  function step(now){
    if(closed)return
    if(document.hidden||!stage.isConnected)return finish('Run cancelled. Keep this page visible while measuring.')
    if(!canvas){
      canvas=stage.querySelector('[data-liquid-surface="refracted"] > canvas')
      if(!canvas){frame=requestAnimationFrame(step);return}
      clearTimeout(timer)
      width=canvas.width
      height=canvas.height
    }
    if(!canvas.isConnected||canvas.width!==width||canvas.height!==height||
        canvas.parentElement.dataset.liquidSurface!=='refracted'){
      finish('The glass changed size or source. Run again with the new settings.')
      return
    }
    if(remaining>0)remaining--
    else if(started==null)started=last=now
    else {
      intervals.push(now-last)
      last=now
      if(intervals.length===samples){
        if(!draws.length)return finish('No glass draws were recorded. Try again after the scene loads.')
        const result={
          ...base,component:'glass-surface',timestamp:new Date().toISOString(),width,height,
          workload:'optical-sweep',warmup,thresholdMs:longGap,
          clock:'requestAnimationFrame timestamp',timeUnit:'ms',
          refractionRange:[start,start+range],rotationDegrees:180,
          ...summary(intervals),draws:draws.length,drawTimes:draws,
        }
        finish('',result)
        return
      }
    }
    if(started!=null&&intervals.length%10===0)progress(intervals.length)
    // Enqueue the actual glass draw before our next sample in the same
    // animation queue. Count completed canvas writes independently below.
    const t=started==null?1-remaining/warmup:(intervals.length+1)/samples
    const amount=.5-.5*Math.cos(t*2*Math.PI)
    update({lightAngle:(light+180*t+540)%360-180,refraction:start+range*amount,onDraw:painted})
    frame=requestAnimationFrame(step)
  }
  const listen=(node,type,fn)=>node.addEventListener(type,fn,{signal:events.signal})
  const lost=()=>finish('Run cancelled. Keep this page in the foreground while measuring.')
  listen(document,'visibilitychange',()=>{if(document.hidden)lost()})
  listen(window,'blur',lost)
  listen(window,'pagehide',lost)
  listen(document,'keydown',event=>{if(event.key==='Escape')finish('Run cancelled.')})
  frame=requestAnimationFrame(step)
  return finish
}

/** Attach to the studio without mounting a second copy of the renderer. */
export function opticalBench(anchor,describe){
  const element=document.createElement('section')
  element.id='optical-measure'
  element.tabIndex=-1
  element.hidden=true
  element.setAttribute('aria-labelledby','optical-heading')
  element.innerHTML=`<div class="measure-head">
    <h2 id="optical-heading">Frame timing</h2>
    <button type="button" class="primary" id="optical-run">Run benchmark</button>
  </div>
  <p id="optical-intro"></p>
  <div id="optical-results" hidden>
    <dl></dl>
    <figure></figure>
    <p></p>
    <button type="button" id="optical-save">Save measurements</button>
  </div>
  <p id="optical-status" role="status"></p>`
  anchor.after(element)
  const get=s=>element.querySelector(s)
  const run=get('#optical-run'),save=get('#optical-save'),status=get('#optical-status')
  const results=get('#optical-results'),intro=get('#optical-intro')
  const stop=document.createElement('button')
  stop.type='button'
  stop.id='optical-stop'
  stop.setAttribute('aria-label','Cancel benchmark')
  save.prepend(glyph('download'))
  const prefersStill=matchMedia('(prefers-reduced-motion: reduce)')
  const prefersSolid=matchMedia('(prefers-reduced-transparency: reduce)')
  const contrast=matchMedia('(prefers-contrast: more)')
  const queries=[prefersStill,prefersSolid,contrast]
  let pending=null,result=null
  function availability(){
    const {settings,scene}=describe()
    const still=settings.reducedMotion||prefersStill.matches
    const opaque=settings.opaque||prefersSolid.matches||contrast.matches
    run.disabled=still||opaque
    run.removeAttribute('aria-label')
    run.replaceChildren(glyph('play'),'Run benchmark')
    intro.textContent=still?'Reduced motion is on. The animated benchmark is paused.':
      opaque?'The benchmark needs a transparent surface to measure refraction.':
      `Measure ${samples} browser frame intervals while light and refraction change on the live ${names[scene]}. Your settings return after the test.`
  }
  function cancel(){pending?.('Run cancelled.')}
  function reset(){
    cancel()
    status.classList.remove('optical-announcement')
    status.textContent=''
    result=null
    results.hidden=true
    if(!element.hidden)availability()
  }
  function select(active){element.hidden=!active;reset()}
  function progress(count){
    if(!count&&pending)status.textContent='Measuring '+samples+' browser intervals…'
    const label=count+' / '+samples
    stop.replaceChildren(label,glyph('close'))
    run.setAttribute('aria-label','Cancel measurement')
    run.textContent='Cancel · '+label
  }
  function complete(message,record){
    pending=null
    if(document.activeElement===stop)run.focus({preventScroll:true})
    stop.remove()
    availability()
    status.textContent=message
    if(!record)return
    result=record
    show(results,record)
    results.hidden=false
    status.classList.add('optical-announcement')
    status.textContent='Measured '+record.intervals.length+' intervals on the '+names[record.scene]+'. The 95th percentile was '+ms(record.p95)+'.'
  }
  run.onclick=()=>{
    if(pending){cancel();return}
    if(element.hidden)return
    reset()
    if(run.disabled)return
    if(document.querySelector('#preview')?.hidden)document.querySelector('#preview-tab')?.click()
    const view=describe()
    if(!view.stage?.isConnected||document.hidden){status.textContent='Open the live preview to begin.';return}
    status.textContent='Preparing the live '+names[view.scene]+'…'
    view.stage.append(stop)
    progress(0)
    pending=surfaceRun(view,progress,complete)
  }
  stop.onclick=cancel
  save.onclick=()=>{
    if(!result)return
    const file=new Blob([JSON.stringify(result,null,2)+'\n'],{type:'application/json'})
    download(file,'liquiddroid-'+result.scene+'-optics.json')
  }
  for(const q of queries)q.addEventListener('change',reset)
  return {element,select,reset,cancel,destroy(){
    cancel()
    for(const q of queries)q.removeEventListener('change',reset)
    element.remove()
  }}
}

function chart(figure,{intervals,peak,median,p95}){
  figure.innerHTML=`<figcaption>
    <strong>${intervals.length} intervals</strong>
    <span class="optical-readout"></span>
  </figcaption>
  <div class="optical-chart">
    <div class="optical-axis" aria-hidden="true"></div>
    <div class="optical-track">
      <svg role="img" viewBox="0 0 1200 160" preserveAspectRatio="none"></svg>
      <input type="range" min="1" step="1" aria-label="Inspect frame interval">
    </div>
    <div class="optical-key" aria-hidden="true"><span>Start</span><span>Over ${longGap} ms</span><span>End</span></div>
  </div>`
  const readout=figure.querySelector('.optical-readout'),axis=figure.querySelector('.optical-axis')
  const input=figure.querySelector('input'),svg=figure.querySelector('svg')
  const limit=Math.ceil(Math.max(35,peak*1.08)/20)*20
  const height=value=>value/limit*160
  svg.setAttribute('aria-label',`${intervals.length} consecutive browser frame intervals. Median ${ms(median)}, 95th percentile ${ms(p95)}, peak ${ms(peak)}.`)
  function draw(tag,attrs){
    const node=document.createElementNS('http://www.w3.org/2000/svg',tag)
    for(const [key,value] of Object.entries(attrs))node.setAttribute(key,value)
    svg.append(node)
    return node
  }
  for(const value of [limit,limit/2,0]){
    const label=document.createElement('span')
    label.textContent=value+(value===limit?' ms':'')
    axis.append(label)
    const y=160-height(value)
    draw('line',{x1:0,x2:1200,y1:y,y2:y})
  }
  const line=160-height(longGap)
  draw('line',{x1:0,x2:1200,y1:line,y2:line,class:'optical-limit'})
  const spacing=1200/intervals.length
  const bars=intervals.map((dt,i)=>draw('rect',{
    x:i*spacing+spacing*.13,y:160-height(dt),width:spacing*.74,height:height(dt),rx:1.3,
    fill:dt>longGap?'var(--late)':'var(--blue)',
  }))
  let selected
  function inspect(index){
    if(index===selected)return
    bars[selected]?.classList.remove('marked')
    selected=index
    bars[selected].classList.add('marked')
    const value=intervals[index].toFixed(2)+' ms'
    readout.textContent='Interval '+(index+1)+' · '+value
    input.value=String(index+1)
    input.setAttribute('aria-valuetext','Interval '+(index+1)+' of '+intervals.length+', '+value)
  }
  input.max=String(intervals.length)
  input.oninput=()=>inspect(input.valueAsNumber-1)
  input.onpointermove=event=>{
    if(event.pointerType==='touch'||event.buttons)return
    const box=input.getBoundingClientRect()
    const x=Math.floor(intervals.length*(event.clientX-box.left)/box.width)
    inspect(Math.max(0,Math.min(bars.length-1,x)))
  }
  inspect(intervals.indexOf(peak))
}

function show(results,record){
  const {median,p95,draws,longFrames,width,height,duration}=record
  const numbers=[['Median',median.toFixed(1),'ms'],['95th percentile',p95.toFixed(1),'ms'],
    ['Glass draws',draws],['Over '+longGap+' ms',longFrames]]
  results.querySelector('dl').replaceChildren(...numbers.map(([label,value,unit])=>{
    const pair=document.createElement('div')
    const dt=document.createElement('dt'),dd=document.createElement('dd')
    dt.textContent=label
    dd.textContent=value
    if(unit){
      const suffix=document.createElement('span')
      suffix.textContent=' '+unit
      dd.append(suffix)
    }
    pair.append(dt,dd)
    return pair
  }))
  chart(results.querySelector('figure'),record)
  results.querySelector('p').textContent=`${(duration/1000).toFixed(2)} s · ${width} × ${height} px canvas · ${warmup} warm-up frames excluded. Glass draws count writes to this canvas. The chart measures browser callbacks. GPU and display timing are unavailable.`
}
