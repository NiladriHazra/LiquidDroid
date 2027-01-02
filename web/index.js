import init, {mount as run, spectrum_pixels} from './rune.js'
import {createLayer} from './soft.js'
import {projectContent} from './projection.js'

let startup, serial=0
const active=new WeakSet()
const modes=['auto','frosted','balanced','full']

// Mirrors the compact WebOptics schema. Changes are applied in one Rune update.
export function optics(s={}) {
  const hex=s.tint??'auto'
  if(hex!=='auto'&&!/^#[0-9a-f]{6}$/i.test(hex))throw new TypeError('Use a six-digit hex tint or auto')
  const color=hex==='auto'?0:parseInt(hex.slice(1),16)
  const opacity=s.tintOpacity??.7
  const values=[s.refraction??s.strength??.78,s.frost??2.4,
    (color>>16)/255,((color>>8)&255)/255,(color&255)/255,hex==='auto'?0:opacity,
    s.depth??20,s.zoom??1,s.dispersion??.16,s.shine??1,s.lightAngle??0,s.shadow??.5,
    s.saturation??1.15,s.brightness??1,s.elasticity??1,s.merge??3]
  const valid=n=>Number.isFinite(n)&&Number.isFinite(Math.fround(n))
  if(!valid(opacity)||!values.every(valid))throw new TypeError('Glass settings must be finite numbers')
  return new Float32Array(values)
}

// Rune sends focus to a small proxy right away and refreshes the full
// accessibility tree independently. Point at the matching control in
// this canvas's own mirror to avoid exposing the focused control twice.
// Preserve the proxy for ambiguous names and editable fields.
function connectControlFocus(canvas, scene) {
  const root=canvas.getRootNode()
  let current
  function reset() {
    if (!current) return
    const {container,mirror}=current
    container.hidden=false
    const owns=(canvas.getAttribute('aria-owns')||'').split(/\s+/).filter(id=>id && id!==mirror.id)
    if(owns.length)canvas.setAttribute('aria-owns',owns.join(' '))
    else canvas.removeAttribute('aria-owns')
    current=undefined
  }
  function update() {
    const id=canvas.getAttribute('aria-activedescendant')
    const proxy=id ? root.getElementById(id) : null
    if(current && current.control===proxy)return
    reset()
    const role=proxy?.getAttribute('role')
    const component=scene()
    const navigationButton=role==='button' && (component==='dock' || component==='tab-host')
    const calendarCell=component==='calendar' && ['button','spinbutton','gridcell'].includes(role)
    if(role!=='tab' && !navigationButton && !calendarCell)return
    const container=proxy.closest('[data-rune-focus-container]')
    const label=proxy.getAttribute('aria-label')
    if(!container?.id || !label)return
    canvas.dispatchEvent(new Event('liquiddroid-scene'))
    if(canvas.getAttribute('aria-activedescendant')!==id || !proxy.isConnected)return
    const mirror=root.querySelector('[data-rune-a11y][data-rune-canvas-id="'+CSS.escape(canvas.id)+'"]')
    if(!mirror)return
    const selector=role==='button'?'button:not([role]),[role="button"]':'[role="'+role+'"]'
    const controls=Array.from(mirror.querySelectorAll(selector))
    const matches=controls.filter(node=>(node.getAttribute('aria-label')||node.textContent)===label)
    if(matches.length!==1)return
    const [control]=matches
    mirror.id ||= container.id+'-mirror'
    if(!control.id || root.getElementById(control.id)!==control || root.getElementById(mirror.id)!==mirror)return
    current={container,mirror,control}
    const owns=(canvas.getAttribute('aria-owns')||'').split(/\s+/).filter(id=>id && id!==container.id)
    canvas.setAttribute('aria-owns',[...owns,mirror.id].join(' '))
    canvas.setAttribute('aria-activedescendant',control.id)
    container.hidden=true
  }
  const observer=new MutationObserver(update)
  observer.observe(canvas,{attributes:true,attributeFilter:['aria-activedescendant']})
  return ()=>{observer.disconnect();reset()}
}

// Rune's accessible mirror has the actual post-layout control bounds. Resolve
// cursor and illumination together, at most once per frame with a moving mouse.
// Never add an input layer over controls or interfere with native touch capture.
function installPointer(canvas, surface, enabled, scene) {
  let frame=0, point=null, mirror, last='', down=false, lit=false
  const saved=canvas.style.getPropertyValue('cursor')
  const priority=canvas.style.getPropertyPriority('cursor')
  function cursor(next){
    if(next===last)return
    last=next
    if(next)canvas.style.setProperty('cursor',next,'important')
    else if(saved)canvas.style.setProperty('cursor',saved,priority)
    else canvas.style.removeProperty('cursor')
  }
  function draw() {
    frame=0
    const b=canvas.getBoundingClientRect()
    const inside=point&&point.x>=b.left&&point.y>=b.top&&point.x<=b.right&&point.y<=b.bottom
    let next=''
    if(inside) {
      if(!mirror?.isConnected)mirror=canvas.getRootNode().querySelector('[data-rune-canvas-id="'+CSS.escape(canvas.id)+'"][data-rune-a11y]')
      for(const node of mirror?.querySelectorAll('[role],button,input,textarea')??[]) {
        if(node.getAttribute('aria-disabled')==='true'||node.disabled)continue
        const role=node.getAttribute('role')||node.tagName.toLowerCase()
        const kind=role==='slider'?(scene()==='color'?'crosshair':'ew-resize')
          :/^(textbox|searchbox|textarea|input)$/.test(role)?'text'
          :/^(button|tab|option|switch|radio|checkbox|link|menuitem|combobox|gridcell)$/.test(role)?'pointer':''
        if(!kind)continue
        const box=node.getBoundingClientRect()
        if(point.x>=box.left&&point.x<=box.right&&point.y>=box.top&&point.y<=box.bottom)next=kind
      }
      if(next==='pointer'&&down&&/^(dock|tab-host|reorder|swipe|wheel)$/.test(scene()))next='grabbing'
    }
    cursor(next)
    const follow=Boolean(inside && enabled())
    if(follow||lit)surface.light(follow?(point.x-b.left)/b.width:0,follow?(point.y-b.top)/b.height:0)
    lit=follow
  }
  function move(e){
    if(e.pointerType==='touch')return
    point=/cancel|leave/.test(e.type)?null:{x:e.clientX,y:e.clientY}
    down=!!e.buttons
    if(!frame)frame=requestAnimationFrame(draw)
  }
  const events=['pointermove','pointerdown','pointerup','pointerleave','pointercancel']
  events.forEach(type=>canvas.addEventListener(type,move,{passive:true}))
  return ()=>{cancelAnimationFrame(frame);cursor('');events.forEach(type=>canvas.removeEventListener(type,move))}
}


// A fallback WebGPU adapter may run the entire shader pipeline on the CPU.
// Decide before claiming the canvas so the 2D path can composite its glass.
async function softwareRenderer(renderer) {
  if (renderer==='cpu' || globalThis.RUNE_CPU_FIRST==='only' || !navigator.gpu) return true
  try {
    const adapter=await navigator.gpu.requestAdapter()
    if(!adapter)return true
    // Older implementations exposed the flag directly on GPUAdapter.
    const fallback=adapter.info?.isFallbackAdapter ?? adapter.isFallbackAdapter
    return renderer!=='webgpu' && fallback===true
  } catch { return true }
}

async function photoUrl(source) {
  const img=new Image()
  const blob=source instanceof Blob
  const release=()=>{if(blob) URL.revokeObjectURL(img.src)}
  img.src=blob?URL.createObjectURL(source):String(source)
  try {
    await img.decode()
    if(!img.naturalWidth || !img.naturalHeight)throw new Error('Empty backdrop')
    return {url:img.src,image:img,ratio:img.naturalWidth/img.naturalHeight,release}
  } catch (error) {release();throw error}
}

/** WebGPU needs access to the actual image to refract its surroundings. */
async function bitmap(source) {
  const img=new Image()
  img.crossOrigin='anonymous'
  const file=source instanceof Blob
  img.src=file? URL.createObjectURL(source):String(source)
  try {
    await img.decode()
    const factor=Math.min(1,2048/Math.max(img.naturalWidth,img.naturalHeight))
    const w=Math.max(1,Math.round(factor*img.naturalWidth))
    const h=Math.max(1,Math.round(factor*img.naturalHeight))
    const canvas=document.createElement('canvas')
    canvas.width=w
    canvas.height=h
    const ctx=canvas.getContext('2d',{alpha:false,willReadFrequently:true})
    ctx.drawImage(img,0,0,w,h)
    const pixels=new Uint8Array(ctx.getImageData(0,0,w,h).data.buffer)
    canvas.width=canvas.height=1
    return {w,h,pixels}
  } finally {
    if (file) URL.revokeObjectURL(img.src)
  }
}

/** Replay actual value changes through the same public binding as the host.
 * One pass covers four destinations, four toggles or one continuous sweep.
 * No pointer events, clicks, audio or changes to the caller's data.
 */
const replays=new Map()
function register(keys,description,at) {
  for (const key of keys) replays.set(key,{description,at})
}
register(['dock','scaffold','tab-host'],'switch between four tabs',
  (phase,original)=>(original+1+Math.floor(phase*4))%4)
register(['segments'],'change segments',
  (phase,original)=>(original+1+Math.floor(phase*3))%3)
register(['switch'],'toggle the switch',
  (phase,original)=>Number(Math.floor(phase*4)%2 ? original : !original))
register(['slider','volume-slider'],'sweep the slider',
  phase=>.5-.47*Math.cos(phase*2*Math.PI))
register(['color'],'sweep hue, saturation and brightness',phase=>phase)
register(['adaptive-slider'],'step through light levels',
  phase=>Math.round(5-5*Math.cos(phase*2*Math.PI))/10)
// The mobile examples have a two-page library, a queue of tracks and
// three discrete brightness stops. Measure real state changes in each.
const mobileReplays=new Map([
  ['tab-host',{description:'switch between Library and Saved',
    at:(phase,original)=>(original+1+Math.floor(phase*4))%2}],
  ['scaffold',{description:'select tracks in the library',
    at:(phase,original)=>(original+1+Math.floor(phase*6))%18}],
  ['adaptive-slider',{description:'step through three light levels',
    at:phase=>Math.round(1-Math.cos(phase*2*Math.PI))/2}],
])
function replayFor(id,style) {
  return (style==='mobile' && mobileReplays.get(id)) || replays.get(id)
}
export function controlReplay(id,style) {
  return replayFor(id,style)?.description ?? null
}

/** Idle time and the warm-up are not observations. */
export function summarize(intervals,counts={}) {
  if (!intervals.length || intervals.some(dt=>!Number.isFinite(dt)||dt<=0)) {
    throw new TypeError('Expected positive frame intervals')
  }
  const sorted=[...intervals].sort((a,b)=>a-b)
  const at=q=>sorted[Math.ceil(q*sorted.length)-1]
  const duration=sorted.reduce((n,x)=>n+x,0)
  return {intervals:[...intervals],duration,median:at(.5),p95:at(.95),
    callbacksPerSecond:1000*sorted.length/duration,
    longFrames:sorted.filter(dt=>dt>33.34).length,...counts}
}

export function preload() {
  return startup ??= init().catch(error=>{startup=null;throw error})
}

export async function mount(canvas, options={}) {
  if (!(canvas instanceof HTMLCanvasElement) || !canvas.isConnected) {
    throw new TypeError('Mount into a canvas attached to the document')
  }
  if (active.has(canvas)) throw new Error('This canvas is already in use')
  const {component='dock',renderer='auto',backdrop=new URL('./pearl.png',import.meta.url),onChange}=options
  const originalId=canvas.id
  const root=canvas.getRootNode()
  if (originalId) {
    if (root.querySelectorAll('#'+CSS.escape(originalId)).length!==1) throw new Error('Canvas id must be unique')
  } else {
    let id
    do { id='liquid-'+(++serial) } while (root.getElementById(id))
    canvas.id=id
  }
  active.add(canvas)
  let surface, layer, sceneShift=.62, closed=false, imageRequest=0, isMeasuring=false, replaying=false, cancelRun
  let detach, disconnectFocus, lastConfig, lastLens, lastFollow, lastAuto, layout, resizeFrame, galleryStyle, dateStyle, calendarSelection, colorStyle, durationStyle
  let settings={appearance:'dark',opaque:false,reducedMotion:false,quality:'auto',...options}
  let last=Symbol(), current=component, panning=.5, pendingScene=false
  const media=['(prefers-reduced-motion: reduce)','(prefers-reduced-transparency: reduce)',
    '(prefers-contrast: more)','(prefers-color-scheme: dark)'].map(query=>matchMedia(query))
  function ensureLive(){ if (closed) throw new Error('Surface has been disposed') }
  function sync() { syncMaterial(optics(settings)) }
  function syncMaterial(lens) {
    cancelRun?.()
    const dark=current==='app'&&typeof last==='boolean'?last:
      settings.appearance==='system'?media[3].matches:settings.appearance==='dark'
    const config=[dark,Boolean(settings.opaque||media[1].matches||media[2].matches),
      Boolean(settings.reducedMotion||media[0].matches),Math.max(0,modes.indexOf(settings.quality))]
    const follow=!!settings.followPointer && !config[1] && !config[2]
    // Keep the public 16-value lens array and explicit RGBA tint intact.
    // An automatic tint has no RGB triple, but its opacity still matters.
    const auto=current!=='launcher' && (settings.tint??'auto')==='auto' ? settings.tintOpacity??.7 : undefined
    layer?.configure(lens,config,follow,current,galleryStyle==='mobile'&&current==='host',auto)
    if(lastAuto!==auto||lastFollow!==follow||!lastLens||lens.some((n,i)=>n!==lastLens[i])) {
      surface.optics(lens,follow,auto)
      lastAuto=auto
      lastLens=lens
      lastFollow=follow
    }
    if(!lastConfig||config.some((n,i)=>n!==lastConfig[i])) {
      surface.configure(...config)
      lastConfig=config
    }
  }
  function checkValue(value) {
    if(typeof value!=='string' && typeof value!=='boolean' && !Number.isFinite(value))
      throw new TypeError('Expected a number, boolean or string')
  }
  function setValue(value) {
    ensureLive()
    checkValue(value)
    cancelRun?.()
    if (typeof value==='string') surface.set_text(value)
    else surface.set_number(Number(value))
  }
  function prepare(next) {
    ensureLive()
    // Bad optical input must not replace the current scene or cancel a drag.
    const candidate={...settings,...next}
    if(next.value!==undefined) checkValue(next.value)
    return {candidate,lens:optics(candidate)}
  }
  function configure(next) {
    apply(next,prepare(next))
  }
  function apply(next,{candidate,lens}) {
    cancelRun?.()
    settings=candidate
    if(galleryStyle!==settings.galleryStyle){
      galleryStyle=settings.galleryStyle
      surface.mobile_gallery(galleryStyle==='mobile')
      moveLayer()
      calendarSelection=dateStyle=colorStyle=durationStyle=undefined
    }
    if (next.label!==undefined) surface.set_label(next.label)
    if(current==='color' && colorStyle!==settings.colorStyle){
      colorStyle=settings.colorStyle
      surface.set_number(colorStyle==='sheet'?1:0)
    }
    if(current==='calendar' && calendarSelection!==settings.calendarSelection){
      calendarSelection=settings.calendarSelection
      surface.set_number(calendarSelection==='range'?2:calendarSelection==='multiple'?1:0)
    }
    if((current==='timer'||current==='countdown') && durationStyle!==settings.durationStyle){
      durationStyle=settings.durationStyle
      surface.duration_wheels(durationStyle==='wheels')
    }
    if(current==='date-time' && dateStyle!==settings.dateStyle){
      dateStyle=settings.dateStyle
      surface.set_number(dateStyle==='inline'?2:0)
    }
    if (next.value!==undefined) setValue(next.value)
    syncMaterial(lens)
  }
  function moveLayer() {
    if(!layer)return
    const linked=current==='page-control'||(galleryStyle!=='mobile'&&['host','wallpaper-layer'].includes(current))
    layer.pan(linked?(panning+sceneShift)*.5:panning)
  }
  function pan(v) {
    ensureLive()
    if (!Number.isFinite(v)) throw new TypeError('Expected a finite pan position')
    cancelRun?.()
    moveTo(v)
  }
  function moveTo(v) {
    panning=Math.max(0,Math.min(1,v))
    if(layer)moveLayer()
    else surface.pan(panning)
  }
  function metrics() {
    ensureLive()
    return {draws:surface.frames(),samples:surface.measured(),cpu:surface.cpu_ms(),fallback:surface.cpu_fallback()}
  }
  function close() {
    if (closed) return
    closed=true
    cancelRun?.()
    for (const m of media)m.removeEventListener('change',sync)
    detach?.()
    disconnectFocus?.()
    layout?.disconnect()
    cancelAnimationFrame(resizeFrame)
    if(surface) {surface.close();surface.free()}
    layer?.close()
    active.delete(canvas)
    if(!originalId) canvas.removeAttribute('id')
  }
  async function setBackdrop(source) {
    ensureLive()
    cancelRun?.()
    const version=++imageRequest
    if(layer) {
      const next=await photoUrl(source)
      if(!closed && version===imageRequest)layer.set(next)
      else next.release()
    } else {
      const {w,h,pixels}=await bitmap(source)
      if (!closed && version===imageRequest) surface.backdrop(w,h,pixels)
    }
  }
  async function measure({signal,frames=120,workload='backdrop'}={}) {
    ensureLive()
    if (isMeasuring) throw new Error('Already measuring this surface')
    if(!Number.isInteger(frames)||frames<2||frames>1000) throw new RangeError('Choose 2–1000 frames')
    if(document.hidden || media[0].matches || settings.reducedMotion) throw new Error('Run with the tab visible and motion enabled')
    const position=panning, scene=current, intervals=[], original=last
    const {width,height}=canvas
    const replay=workload==='control'?replayFor(scene,galleryStyle):null
    if(!replay && workload!=='backdrop')throw new RangeError('Unsupported workload for '+scene)
    if(replay && typeof original==='symbol') throw new Error('Wait for the first value before measuring.')
    signal?.throwIfAborted()
    isMeasuring=true
    replaying=!!replay
    let pending=0, abort, finished=false, previousValue=original, changes=0
    // Restore synchronously so the next gesture, configuration or route
    // always wins, even if it lands before the pending promise settles.
    function restore(){
      if(finished)return
      finished=true
      replaying=false
      cancelRun=undefined
      if(!closed) {
        if(replay && scene==='color') surface.preview_color(undefined)
        else if(replay) surface.set_number(Number(original))
        else moveTo(position)
      }
    }
    function interrupted(){
      cancelAnimationFrame(pending)
      restore()
      abort?.(new DOMException('Run interrupted','AbortError'))
    }
    cancelRun=interrupted
    document.addEventListener('visibilitychange',interrupted)
    canvas.addEventListener('pointerdown',interrupted,true)
    canvas.addEventListener('keydown',interrupted,true)
    signal?.addEventListener('abort',interrupted,{once:true})
    try {
      let previous,start,startDraws,startUpdates
      for(let i=-12;i<=frames;i++){
        const t=await new Promise((resolve,reject)=>{abort=reject;pending=requestAnimationFrame(resolve)})
        ensureLive()
        signal?.throwIfAborted()
        if(finished || scene!==current || !canvas.isConnected || canvas.width!==width ||
           canvas.height!==height || document.hidden || settings.reducedMotion || media[0].matches)
          throw new DOMException('Run interrupted','AbortError')
        if(i===0) {
          start=metrics()
          startDraws=layer?.draws
          startUpdates=layer?.updates
        }
        if(i>0)intervals.push(t-previous)
        previous=t
        if(replay) {
          // Start each change before its interval. Do not schedule an
          // unmeasured change on the final callback.
          if(i>=0 && i<frames) {
            const value=replay.at(i/frames,original)
            if(value!==previousValue) {
              if(scene==='color') surface.preview_color(value)
              else surface.set_number(value)
              previousValue=value
              changes++
            }
          }
        } else if(i<frames)moveTo(.5+.48*Math.sin(i*2*Math.PI/frames))
      }
      const end=metrics(), samples=end.samples-start.samples
      if((replay || !layer) && end.draws===start.draws) throw new Error('No Rune draws observed. Keep the preview visible and try again.')
      // A backdrop pan can leave Rune completely idle. Distinguish actual
      // optical canvas draws from CSS-only wallpaper position changes.
      const backdropDraws=layer?layer.draws-startDraws:0
      const backdropUpdates=layer?layer.updates-startUpdates:0
      if(!replay && layer && !backdropUpdates)throw new Error('No wallpaper movement observed. Check the backdrop and try again.')
      return summarize(intervals,{workload,changes,browserBackdrop:!!layer,backdropDraws,backdropUpdates,
        draws:end.draws-start.draws,meanCpu:samples?(end.cpu-start.cpu)/samples:null,fallback:end.fallback})
    } finally {
      restore()
      document.removeEventListener('visibilitychange',interrupted)
      canvas.removeEventListener('pointerdown',interrupted,true)
      canvas.removeEventListener('keydown',interrupted,true)
      signal?.removeEventListener('abort',interrupted)
      isMeasuring=false
    }
  }
  try {
    const [,software]=await Promise.all([preload(),softwareRenderer(renderer)])
    if(!canvas.isConnected) throw new Error('Canvas removed before mount')
    const t=new Date()
    const typeface=new URL('./Roboto.ttf',import.meta.url).href
    surface=run(canvas.id,component,t.getFullYear(),t.getMonth()+1,t.getDate(),software,typeface)
    detach=installPointer(canvas,surface,()=>lastFollow,()=>current)
    if(component!=='launcher')disconnectFocus=connectControlFocus(canvas,()=>current)
    // A scene change and its CSS resize can land in different frames.
    // Refresh Rune's accessibility bounds once the new size has painted.
    // Coalesce continuous resizes and never dispatch inside a Wasm callback.
    layout=new ResizeObserver(([{contentRect}])=>{
      cancelAnimationFrame(resizeFrame)
      if(!contentRect.width||!contentRect.height||closed)return
      resizeFrame=requestAnimationFrame(()=>{
        resizeFrame=requestAnimationFrame(()=>{
          if(!closed)canvas.dispatchEvent(new Event('liquiddroid-scene'))
        })
      })
    })
    layout.observe(canvas)
    if(software){
      // A successful optical paint allows Rune to delegate just the large
      // panel backgrounds. Leave the current Wasm callback before updating.
      layer=createLayer(canvas, available=>queueMicrotask(()=>{
        if(!closed) surface.composite_panels(available)
      }),projectContent)
      surface.observe_panes((panes,dim,shift,colors)=>{
        if (closed) return
        layer.layout(panes,dim,shift)
        layer.palette(colors,spectrum_pixels)
      })
    }
    if(options.onDimChange){
      const observer=options.onDimChange
      surface.observe_dim(amount=>queueMicrotask(()=>{if(!closed)observer(amount)}))
    }
    // Commit geometry and accessibility before waiting for a slow image.
    // The first visible frame must already use the chosen gallery style.
    configure(options)
    if(backdrop)await setBackdrop(backdrop)
    surface.observe((value,snapshot,structure)=>{
      const id=current
      // Paging a calendar or opening a swipe tray can leave the value
      // unchanged while replacing the accessible targets.
      // Refresh Rune's semantics after it commits the new layout. Keep user
      // callbacks below deduplicated, including controlled React updates.
      if(structure && !pendingScene)queueMicrotask(()=>{
        if(!closed && id===current)canvas.dispatchEvent(new Event('liquiddroid-scene'))
      })
      // React tracks the initial value of a replacement layout even when
      // it equals the previous value. Ordinary observers stay deduplicated.
      const initial=snapshot && options.onSnapshot
      if (replaying || (value===last && !initial))return
      last=value
      queueMicrotask(()=>{
        if(closed || id!==current)return
        // Run after Rune commits the new tree, outside the Wasm borrow. No
        // synthetic keyboard or focus events and no polling between clicks.
        if (pendingScene || id==='launcher' || id==='dock' || id==='tab-host' || id==='scaffold') {
          pendingScene=false
          canvas.dispatchEvent(new Event('liquiddroid-scene'))
        }
        if(layer) {
          if(id==='app')sync()
          if(id==='page-control')sceneShift=value/3
          if(id==='wallpaper-layer')sceneShift=value
          if(id==='host')sceneShift=value?1:sceneShift===1?0:.62
          moveLayer()
        }
        if(initial)initial(value,id)
        else onChange?.(value,id)
      })
    })
    for (const m of media)m.addEventListener('change',sync)
    return {
      show(id,values={}){
        const update=prepare(values)
        cancelRun?.()
        surface.show(id)
        current=id
        if (!disconnectFocus && id!=='launcher') disconnectFocus=connectControlFocus(canvas,()=>current)
        galleryStyle=calendarSelection=dateStyle=colorStyle=durationStyle=undefined
        pendingScene=true
        sceneShift=.62
        moveLayer()
        last=Symbol()
        apply(values,update)
      },
      launcherSkin(full,selected){
        ensureLive()
        if(current!=='launcher')throw new Error('Choose the launcher preview first')
        if(!Number.isInteger(selected)||selected<0||selected>=2**20)throw new RangeError('Expected 20 app selections')
        surface.launcher_skin(Boolean(full),selected)
      },
      clock(date=new Date()){
        ensureLive()
        if (!Number.isFinite(date?.getTime?.())) throw new TypeError('Expected a valid Date')
        if (current==='launcher') surface.clock(date.getFullYear(),date.getMonth()+1,date.getDate(),date.getHours(),date.getMinutes())
      },
      configure,setValue,setBackdrop,pan,metrics,measure,close,
    }
  } catch(e){close();throw e}
}
