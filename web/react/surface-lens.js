import { projectContent } from './projection.js'
import { geometry, illuminate } from './surface-light.js'

const bound = new WeakSet()
export const hasLens = host => bound.has(host)
const clamp = (n, low, high) => Math.min(high, Math.max(low, n))
const unit = n => clamp(n, 0, 1)
const px = x => Math.round(x*100)/100 + 'px'

export function spring(now, target, velocity, elapsed, bounce, tracking, rate = 1) {
  // Semi-implicit integration in bounded substeps keeps a delayed frame from
  // kicking the lens off its track. The damping ratio depends on elasticity.
  const dt = Math.min(elapsed, .05)
  const steps = Math.ceil(dt / .006)
  const h = dt / steps
  // The thumb stays close to a captured finger. On release keep its current
  // velocity but give it a softer spring for the return to a stop.
  // Scale both frequency and friction. Slowing only stiffness would
  // overdamp the final approach and leave the lens moving indefinitely.
  const k = (tracking ? 5200 : 820) * rate * rate
  const drag = (tracking ? 121 : 51 - bounce*13) * rate
  for (let i=0; i<steps; i++) {
    velocity += (k*(target-now) - drag*velocity)*h
    now += velocity*h
  }
  if (Math.abs(now-target) < .005 && Math.abs(velocity) < .05) return [target,0]
  return [now,velocity]
}

// Slow the visible lens smoothly to a stop outside the usable track. Limit
// the spring's travel as well, so a fast flick or resize cannot leave it
// running offscreen while the visible thumb waits at the end.
export function constrainLens(position, velocity, start, end, reach) {
  const x = position[0]
  const edge = clamp(x,Math.min(start,end),Math.max(start,end))
  if (edge === x) return [x,velocity[0]]
  const delta = clamp(x-edge,-2*reach,2*reach)
  if (Math.abs(x-edge) >= 2*reach) {
    position[0] = edge+delta
    if ((x-edge)*velocity[0] > 0) velocity[0] = 0
  }
  const t = reach ? Math.abs(delta)/(2*reach) : 1
  return [edge+delta*(1-.5*t),velocity[0]*(1-t)]
}

function knob(doc, style) {
  const element = doc.createElement('span')
  element.style.cssText = style
  element.setAttribute('aria-hidden','true')
  element.inert = true
  return element
}

export function createLens(host, initial, surface) {
  if (!host?.ownerDocument) throw new TypeError('Expected a glass surface')
  if (bound.has(host)) throw new Error('A lens is already mounted here')
  bound.add(host)
  const doc = host.ownerDocument, win = doc.defaultView
  const state = { ...initial }
  const motion = win.matchMedia('(prefers-reduced-motion: reduce)')
  const transparency = win.matchMedia('(prefers-reduced-transparency: reduce)')
  const body = knob(doc,'position:absolute;display:block;left:0;top:0;z-index:-1;'+
    'pointer-events:none;overflow:hidden;border-radius:9999px;transform-origin:center')
  body.dataset.glassLens = ''
  const lens = doc.createElement('canvas')
  lens.style.cssText = 'width:100%;height:100%;display:block;border-radius:inherit;pointer-events:none;'
  const context = lens.getContext('2d')
  const tint = knob(doc,'position:absolute;inset:0;border-radius:inherit;')
  body.append(lens,tint)
  // Insert immediately above the glass but below the native item labels.
  host.append(body)
  const tabLens = () => !state.control || state.control === 'tabs'
  let rail, validRail = false
  // A switch or slider needs the native fill immediately below the
  // thumb. Only tab rows use a separate pressure layer.
  function syncRail() {
    if (tabLens() && !rail) {
      rail = doc.createElement('canvas')
      rail.style.cssText = 'position:absolute;inset:0;z-index:-1;pointer-events:none;width:100%;height:100%;display:none'
      rail.setAttribute('aria-hidden','true')
      rail.inert = true
      host.insertBefore(rail,body)
    } else if (!tabLens() && rail) {
      rail.remove()
      rail = null
    }
  }
  let projection, labelLayer, labelOrigin, scaleX = 1, scaleY = 1
  const remove = []
  const changed = new Map()
  function set(node, name, next) {
    let attrs = changed.get(node)
    if (!attrs) changed.set(node,attrs = new Map())
    const current = node.getAttribute(name)
    const old = attrs.get(name)
    if (!old || old.assigned !== current) attrs.set(name,{ original:current })
    attrs.get(name).assigned = next
    if (current !== next) node.setAttribute(name,next)
  }
  function restore(item) {
    const attrs = changed.get(item)
    if (!attrs) return
    for (const [name,{ original,assigned }] of attrs) {
      // Preserve any later changes made by the application.
      if (item.getAttribute(name) !== assigned) continue
      if (original == null) item.removeAttribute(name)
      else item.setAttribute(name,original)
    }
    changed.delete(item)
  }
  function resetControl() {
    for (const item of previousFocus.keys()) releaseFocus(item)
    for (const item of changed.keys()) restore(item)
    host.style.setProperty('--glass-fill',previousFill)
    host.style.setProperty('--glass-accent',previousAccent)
  }
  let downY = 0, dragY = 0, liftUntil = 0
  const previousFocus = new Map()
  function releaseFocus(item) {
    const old = previousFocus.get(item)
    if (old) {
      item.style.setProperty('--glass-coverage',old.coverage)
      item.style.setProperty('--glass-lift',old.lift)
      previousFocus.delete(item)
    }
  }
  const previousAccent = host.style.getPropertyValue('--glass-accent')
  const previousFill = host.style.getPropertyValue('--glass-fill')
  const oldTouch = host.style.touchAction
  const oldSelect = host.style.userSelect
  if (!oldSelect) host.style.userSelect = 'none'
  if (!oldTouch) host.style.touchAction = 'pan-y pinch-zoom'
  const ownedTouch = !oldTouch && host.style.touchAction
  let closed = false, frame = 0, lastTime = 0, selected = state.value ?? 0
  let pointer, dragged = false, downX = 0, dragX = 0, preview = null, suppressClick = false
  let model, items = [], direction = 1, box, values, extents, field, chip, signature
  let position = [], velocity = [0,0,0,0,0], held = false, returning = false
  let lastSpeed = 0, squeeze = 0, squeezeRate = 0
  let sourceListener
  const tabs = () => !['slider','switch'].includes(state.control)
  const inset = () => Math.max(0,state.inset || 0)
  const resize = new win.ResizeObserver(updateLayout)
  resize.observe(host)
  // Scale and zoom on a preview wrapper need not change any layout box,
  // so ResizeObserver alone cannot realign the finger, text and rail.
  function moved() {
    const r = host.getBoundingClientRect()
    return !box || box.width !== r.width || box.height !== r.height ||
      box.left !== r.left || box.top !== r.top
  }
  function sourceChanged() {
    validRail = false
    // A draggable host can move without resizing. Sample the new plate
    // with the corresponding host rectangle, including CSS transforms.
    if (moved()) updateLayout()
    else request()
  }
  let checkTransform = 0
  const wrappers = new win.MutationObserver(() => {
    if (checkTransform) return
    checkTransform = win.requestAnimationFrame(() => {
      checkTransform = 0
      if (moved()) {
        updateLayout()
        model?.refresh()
      }
    })
  })
  for (let el=host.parentElement; el; el=el.parentElement) {
    wrappers.observe(el,{attributes:true,attributeFilter:['class','style']})
  }
  const tree = new win.MutationObserver(records => {
    if (records.some(record => !record.target.closest?.('[data-glass-fps]'))) updateLayout()
  })
  tree.observe(host,{subtree:true, childList:true, characterData:true})

  function displayState() {
    if (!tabs()) {
      if (!host.hasAttribute('role') || changed.get(host)?.has('role')) {
        set(host,'role',state.control === 'switch' ? 'switch' : 'slider')
      }
      if (!host.hasAttribute('tabindex')) set(host,'tabindex','0')
      if (state.control === 'switch') set(host,'aria-checked', String(selected >= .5))
      else {
        set(host,'aria-valuemin','0')
        set(host,'aria-valuemax','1')
        set(host,'aria-valuenow',String(selected))
      }
      return
    }
    items.forEach((item,i) => {
      const role = item.getAttribute('role')
      if (role === 'tab' || role === 'option') set(item,'aria-selected',String(i === selected))
      else if (role === 'radio') set(item,'aria-checked',String(i === selected))
      else if (item.tagName === 'BUTTON' || role === 'button') set(item,'aria-pressed',String(i === selected))
    })
  }

  // Expand the real row about its center. Keep the layout used for hit
  // tests and spring targets independent of the current animated pose.
  let canStretch, ownedScale, pivotX = 0, pivotY = 0
  function releaseRow() {
    if (ownedScale && labelLayer?.style.scale === ownedScale) labelLayer.style.scale = ''
    ownedScale = null
  }
  function updateLayout() {
    if (closed) return
    releaseRow()
    syncRail()
    validRail = false
    model = surface()
    box = host.getBoundingClientRect()
    // Pointer coordinates, optical samples and spring state use viewport
    // pixels. Convert back to layout units only when positioning DOM layers
    // inside a scaled preview, or a container with CSS zoom.
    const width = host.offsetWidth, height = host.offsetHeight
    scaleX = width && box.width && Math.abs(box.width-width) > .5 ? box.width/width : 1
    scaleY = height && box.height && Math.abs(box.height-height) > .5 ? box.height/height : 1
    direction = win.getComputedStyle(host).direction === 'rtl' ? -1 : 1
    const next = tabs() ? Array.from(host.querySelectorAll(
      '[data-glass-item],button,[role=tab],[role=radio],[role=option],a[href]')).filter(item =>
        !item.closest('[data-glass-copy],[data-glass-lens],[inert]')) : []
    for (const item of items) if (!next.includes(item)) {
      releaseFocus(item)
      resize.unobserve(item)
      restore(item)
    }
    for (const item of next) if (!items.includes(item)) resize.observe(item)
    items = next
    // Keep displacement off the optical canvas and any adjacent action.
    const parent = items[0]?.parentElement
    labelLayer = parent && parent !== host && items.every(el=>el.parentElement===parent)
      ? parent : null
    if (labelLayer) {
      const style = win.getComputedStyle(labelLayer)
      const rect = labelLayer.getBoundingClientRect()
      // Individual CSS scale acts about the row's own transform origin.
      // Measure it in viewport pixels alongside the unscaled button boxes.
      // An author transform may rotate the axes or shift the reference box.
      const [ox,oy] = style.transformOrigin.split(/\s+/).map(parseFloat)
      canStretch = !labelLayer.style.scale && style.scale === 'none' && style.transform === 'none' &&
        style.rotate === 'none' && Number.isFinite(ox) && Number.isFinite(oy)
      if (canStretch) {
        pivotX = rect.left-box.left + ox*scaleX
        pivotY = rect.top-box.top + oy*scaleY
      }
      labelOrigin = {x:(rect.left-box.left)/scaleX, y:(rect.top-box.top)/scaleY}
      projection ??= projectContent(host,body)
    } else projection?.clear()
    extents = items.map(item => {
      const rect = item.getBoundingClientRect()
      return { x:rect.left-box.left, y:rect.top-box.top, w:rect.width, h:rect.height }
    })
    selected = tabs() ? clamp(Math.round(selected),0,Math.max(0,items.length-1)) :
      state.control === 'switch' ? Math.round(unit(selected)) : unit(selected)
    displayState()
    request()
  }

  function target() {
    if (tabs()) {
      if (!items.length) return
      const index = clamp(preview ?? selected,0,items.length-1)
      const a = extents[Math.floor(index)], b = extents[Math.ceil(index)]
      if (!a || !b) return
      const t = index - Math.floor(index)
      const between = key => a[key] + (b[key]-a[key])*t
      const w = Math.max(1,between('w')-2*inset()), h = Math.max(1,between('h')-2*inset())
      let center = between('x')+between('w')/2
      // Give the end stops a little travel without ever stretching the lens
      // to match the pointer's distance outside the track.
      if (dragged && (index === 0 || index === items.length-1) &&
          !state.reducedMotion && !motion.matches && !transparency.matches && !model?.settings().reducedMotion && !model?.settings().opaque) {
        const reach = Math.min(20,w*.22)*(model?.settings().elasticity ?? 1)
        center += reach*Math.tanh((dragX-box.left-center)/Math.max(w*.6,1))
      }
      return [center,between('y')+inset()+h/2,w,h,Number(held)]
    }
    const h = state.height || Math.max(8,box.height - 2*inset())
    const w = state.width || (state.control === 'switch' ? h : h*1.25)
    let fraction = preview ?? selected
    if (direction < 0) fraction = 1-fraction
    return [w/2 + inset() + fraction*Math.max(0,box.width-w-2*inset()),box.height/2,w,h,Number(held)]
  }

  function at(clientX) {
    const local = clientX - box.left
    if (tabs()) {
      if (!items.length) return 0
      const center = e => e.x + e.w/2
      const first = center(extents[0])
      if ((local-first)*direction <= 0) return 0
      for (let i=1;i<extents.length;i++) {
        const a = center(extents[i-1]), b = center(extents[i])
        if ((local-b)*direction <= 0) return i-1 + unit((local-a)/(b-a || 1))
      }
      return items.length-1
    }
    const w = target()[2]
    const fraction = unit((local-inset()-w/2) / Math.max(1,box.width-w-2*inset()))
    return direction > 0 ? fraction : 1-fraction
  }

  function commit(next) {
    if (tabs()) {
      next = clamp(Math.round(next),0,items.length-1)
      if (!items[next] || items[next].matches(':disabled,[aria-disabled=true]')) return
    } else next = unit(next)
    if (next === selected) return
    selected = next
    displayState()
    request()
    state.onChange?.(next)
  }

  function request() {
    if (!frame && !closed) frame = win.requestAnimationFrame(paint)
  }

  // Lift only the pressed member of a group. Reuse the last optically
  // resolved plate so a stationary rail needs no per-frame ray tracing.
  function raiseRail(optics, options, lift, strain, dark) {
    if (!rail) return
    if (!lift || !optics?.source || options.bare || options.shape || options.opaque) {
      rail.style.display = 'none'
      return
    }
    const {canvas, rootFrame:root, density, settings} = optics
    if (!validRail) {
      const width = box.width*density, height = box.height*density
      rail.width = Math.max(1,Math.round(width))
      rail.height = Math.max(1,Math.round(height))
      rail.getContext('2d').drawImage(canvas,(box.left-root.left)*density,
        (box.top-root.top)*density,width,height,0,0,rail.width,rail.height)
      rail.style.borderRadius = px(options.radius)
      validRail = true
    }
    rail.style.display = 'block'
    rail.style.transform = 'scale('+(1+strain)+')'
    rail.style.filter = 'saturate('+settings.saturation+') brightness('+
      settings.brightness*(1+lift*(dark ? .16 : .051))+')'
    rail.style.opacity = String(unit(lift*4))
  }

  function glassAt(x, y, w, h, pressure, optics, vx, moving) {
    const source = optics?.source
    const refractBar = tabLens()
    if (!source || (!pressure && !refractBar) || optics.settings.opaque) {
      lens.style.display = 'none'
      return
    }
    const { rootFrame: root, density: native, settings } = optics
    // Only the small moving lens uses a bounded ray count. Keep text, the
    // original rail and the settled lens at the display's own density.
    const density = moving ? Math.min(native,Math.max(1,Math.sqrt(10240/(w*h)))) : native
    const width = Math.max(2,Math.round(w*density)), height = Math.max(2,Math.round(h*density))
    const key = [width,height,density,settings.depth,settings.refraction,settings.zoom,refractBar].join()
    if (signature !== key) {
      const part = { x:0,y:0,w:width,h:height,r:height/2,color:[241,248,255],alpha:.2 }
      field = geometry(width,height,density,[part],{
        ...settings, zoom:Math.max(1.07,settings.zoom),
        refraction:settings.refraction*(refractBar ? .38 : 1)
      },null,doc,field)
      lens.width = width
      lens.height = height
      chip = context.createImageData(width,height)
      signature = key
    }
    // Project the underlying plate and the live foreground separately.
    const left = (box.left-root.left + x - root.width/2)*native
    const top = (box.top-root.top + y - root.height/2)*native
    const lean = clamp(vx/Math.max(720,w*11),-1,1)
    illuminate(field,source,chip,settings,lean,0,pressure,false,left,top,
      refractBar ? optics.pixels : null,undefined,native/density)
    context.putImageData(chip,0,0)
    lens.style.display = 'block'
    // The parent texture is pre-filter. Carry its color response into the
    // lens so a lifted selection does not desaturate the plate beneath it.
    const light = refractBar ? 1+pressure*(model.ink() ? .31 : .076) : 1
    lens.style.filter = 'saturate('+settings.saturation+') brightness('+settings.brightness*light+')'
    lens.style.opacity = String(refractBar ? .42+.58*pressure : pressure*.85)
  }

  function paint(now) {
    frame = 0
    if (closed) return
    model = surface()
    const optics = model?.optical()
    if (optics?.changed !== sourceListener) {
      sourceListener?.delete(sourceChanged)
      sourceListener = optics?.changed
      sourceListener?.add(sourceChanged)
    }
    const options = model?.settings() || {}
    const desired = target()
    if (!desired || !box.width || !box.height) {
      releaseRow()
      projection?.clear()
      if (rail) rail.style.display = 'none'
      body.style.display = 'none'
      return
    }
    body.style.display = 'block'
    const calm = state.reducedMotion || motion.matches || options.reducedMotion || transparency.matches || options.opaque
    const elasticity = calm ? 0 : options.elasticity ?? 1
    const dt = Math.max(.001,(now - lastTime)/1000)
    lastTime = now
    // A tap can begin and end between frames. Keep the short lift visible
    // independently of the pointer capture and the controlled value.
    if (calm) liftUntil = 0
    if (liftUntil === -1) liftUntil = now+78
    const impulse = elasticity > 0 && now < liftUntil
    if (impulse && !held) desired[4] = .73
    if (dragged && tabs()) desired[1] += 4 * Math.tanh((dragY-downY)/44)*elasticity
    const tab = tabLens()
    let moving = impulse
    for (let i=0; i<desired.length; i++) {
      if (position[i] === undefined || !elasticity) {
        position[i] = desired[i]
        velocity[i] = 0
      } else {
        // A thumb tracks a scalar value tightly. A tab has more visible
        // mass and keeps its raised shoulder while the center returns.
        const tracking = dragged && i<2
        let rate = 1, elapsed = dt, bounce = elasticity
        if (tab) {
          rate = tracking ? .31 : .76
          if (i === 4) {
            rate = held || impulse ? .63 : returning ? .25 : .48
            if (held && position[i] <= .14) elapsed = Math.min(.016,dt)
          } else if (returning && i === 0) {
            rate = .42
            bounce *= .55
          }
        }
        ;[position[i],velocity[i]] = spring(position[i],desired[i],velocity[i],elapsed,bounce,tracking,rate)
        // Compression stops at full contact or separation. The position
        // and aspect springs can continue without a second flash of light.
        if (i === 4 && (position[i] >= 1 && desired[i] === 1 || position[i] <= 0 && !desired[i])) {
          position[i] = desired[i]
          velocity[i] = 0
        }
        if (position[i] !== desired[i]) moving = true
      }
    }
    const w = Math.max(1,position[2]), h = Math.max(1,position[3])
    const pressure = options.interactive === false || calm ? 0 : unit(position[4])
    const stretch = Math.min(1,elasticity) + Math.max(0,elasticity-1)*.22
    const first = tabs() ? extents[0].x+extents[0].w/2 : w/2+inset()
    const last = tabs() ? extents.at(-1).x+extents.at(-1).w/2 : Math.max(first,box.width-first)
    const reach = (tab ? Math.min(20,w*.23) : Math.min(tabs() ? 14 : 7,w*.16))*stretch
    const [center,vx] = constrainLens(position,velocity,first,last,reach)
    if (ownedScale && labelLayer?.style.scale !== ownedScale) canStretch = false
    const strain = tab && labelLayer && canStretch && !state.copy?.childElementCount
      ? pressure*stretch*Math.min(.04,16/box.width) : 0
    if (strain) {
      labelLayer.style.scale = String(1+strain)
      ownedScale = labelLayer.style.scale
    } else releaseRow()
    const x = center + (center - pivotX)*strain
    const y = position[1] + (position[1] - pivotY)*strain
    const speed = unit(Math.abs(vx) / Math.max(500,w*10))
    // Acceleration compresses the leading edge. On braking, the rim
    // carries on briefly before the face recovers its resting aspect.
    if (tab && stretch && options.interactive !== false) {
      const kick = (lastSpeed-speed)*w*4.9
      ;[squeeze,squeezeRate] = spring(squeeze,0,squeezeRate+kick,dt,2,false,.83)
      lastSpeed = speed
      moving ||= squeeze !== 0 || squeezeRate !== 0
    } else squeeze = squeezeRate = lastSpeed = 0
    // Once the center meets an end stop, carry a small part of the
    // remaining travel in the width, even while the finger is still.
    const excess = center - clamp(center,Math.min(first,last),Math.max(first,last))
    const tension = reach ? .056*pressure*unit(Math.abs(excess)/reach) : 0
    const pull = (tab ? clamp(squeeze/w+.011*speed+tension,-.14,.14) : speed*.115)*stretch
    const sx = 1 + pull + pressure*(tab ? .246 : .095)*stretch
    const sy = 1 - pull*(tab ? .87 : .53) + pressure*(tab ? .375 : .22)*stretch
    const dark = model?.ink() ?? true
    raiseRail(optics,options,tab ? pressure : 0,strain,dark)
    const custom = state.tint && state.tint !== 'auto'
    const color = custom ? state.tint : '#ffffff'
    const selectedAlpha = state.control === 'segments' ? .54 : optics?.source ? .06 : dark ? .22 : .46
    const alpha = tabs() ? selectedAlpha*(1-.84*pressure) : 1-pressure*.79
    // Grouped controls can approach the lens at the end of a drag. Keep
    // the state on the inert lens so the host's attributes stay untouched.
    const edge = tab && stretch && pressure>.12
      ? Math.abs(x-last)<w*.55 ? 'end' : Math.abs(x-first)<w*.55 ? 'start' : '' : ''
    if ((body.dataset.glassEdge || '') !== edge) {
      if (edge) body.dataset.glassEdge = edge
      else delete body.dataset.glassEdge
    }
    body.style.width = px(w/scaleX)
    body.style.height = px(h/scaleY)
    body.style.transform = 'translate3d('+px((x-w/2)/scaleX)+','+px((y-h/2)/scaleY)+',0) scale('+sx+','+sy+')'
    body.style.background = color+Math.round(clamp(alpha,0,1)*255).toString(16).padStart(2,'0')
    const shadow = optics?.settings.shadow ?? .5
    const shine = optics?.settings.shine ?? 1
    const clearTab = tab && optics?.source
    const raised = clearTab ? pressure : 1
    body.style.boxShadow = '0 '+px(1+pressure*3)+' '+px(4+8*pressure)+' rgba(0,8,24,'+(.085+pressure*.135)*shadow*raised+')'
    tint.style.boxShadow = 'inset 0 0 '+px(2+pressure*4)+' rgba(5,14,37,'+(.1+.22*pressure)*shadow*raised+'),'+
      'inset .5px 1px 1px rgba(255,255,255,'+(.01+.02*pressure)*shine*raised+'),'+
      'inset -.5px -1px 1px rgba(255,255,255,'+(.01+.03*pressure)*shine*raised+')'
    // A neutral optical density leaves the hue and detail of the rail
    // visible. Fade the coat as the air gap opens above it.
    const wash = custom ? color : dark ? '#000051' : '#813500'
    const coat = clearTab ? wash + Math.round((custom ? .3 : dark ? .34 : .145)*(1-pressure)*255).toString(16).padStart(2,'0') : 'transparent'
    tint.style.background = 'linear-gradient(148deg,rgba(255,255,255,'+(.022+.018*pressure)*shine+'),transparent 57%),'+coat
    projection?.draw(labelLayer,labelOrigin,center/scaleX,position[1]/scaleY,w/scaleX,h/scaleY,
      sx/(1+strain),sy/(1+strain),
      tab && !state.copy?.childElementCount ? pressure*unit(options.refraction ?? 1) : 0)
    glassAt(x,y,w,h,pressure,optics,vx,moving)
    if (!tabs()) host.style.setProperty('--glass-fill',px((direction > 0 ? x : box.width-x)/scaleX))
    if (tab) {
      host.style.setProperty('--glass-accent',previousAccent || (dark ? '#40cfff' : '#003582'))
      // Weight the real buttons as the lens crosses their centers. Clients
      // can opt in with CSS, without duplicating glyphs or changing hit areas.
      for (let i=0; i<items.length; i++) {
        const item = items[i], rect = extents[i]
        const amount = unit(1-Math.abs(rect.x+rect.w/2-center)/Math.max(1,w*.72))
        if (!previousFocus.has(item)) previousFocus.set(item,{
          coverage:item.style.getPropertyValue('--glass-coverage'),
          lift:item.style.getPropertyValue('--glass-lift'),
        })
        item.style.setProperty('--glass-coverage',Math.round(100*amount)+'%')
        item.style.setProperty('--glass-lift',String(.105*pressure*amount))
      }
    }
    if (state.copy) {
      const half = w*sx/2
      const high = h*sy/2
      state.copy.style.clipPath = 'inset('+px((y-high)/scaleY)+' '+px((box.width-x-half)/scaleX)+' '+px((box.height-y-high)/scaleY)+' '+px((x-half)/scaleX)+' round 999px)'
      state.copy.style.mixBlendMode = state.vibrant ? 'plus-lighter' : 'normal'
    }
    if (!moving) returning = false
    if (moving) {
      model?.recordDraw(now)
      request()
    }
  }

  function on(node, type, fn, capture = false) {
    node.addEventListener(type,fn,capture)
    remove.push(() => node.removeEventListener(type,fn,capture))
  }
  function cancel(tap = false, committed = false) {
    returning = dragged && !committed
    liftUntil = tap === true ? -1 : 0
    const id = pointer
    pointer = null
    if (id != null && host.hasPointerCapture?.(id)) host.releasePointerCapture(id)
    held = dragged = false
    preview = null
    request()
  }
  const disabled = () => host.matches(':disabled,[disabled],[aria-disabled=true],[inert]')
  function cancelIfDisabled() {
    if (pointer == null || !disabled()) return false
    suppressClick = true
    cancel()
    return true
  }
  const availability = new win.MutationObserver(cancelIfDisabled)
  availability.observe(host,{ attributes:true, attributeFilter:['disabled','aria-disabled','inert'] })
  on(host,'selectstart',event=>{ if (pointer != null) event.preventDefault() })
  on(host,'pointerdown',event => {
    if (pointer != null || event.button !== 0 || !event.isPrimary ||
        disabled()) return
    if (event.target.closest(':disabled,[aria-disabled=true]')) return
    updateLayout()
    pointer = event.pointerId
    liftUntil = 0
    downY = dragY = event.clientY
    downX = dragX = event.clientX
    // Give even the first frame of a new contact visible pressure. If
    // the lens is returning, keep its current position and velocity.
    position[4] = Math.max(position[4] || 0, tabs() ? .06 : .14)
    held = true
    returning = false
    suppressClick = false
    preview = state.control === 'switch' ? selected : tabs() ? Math.round(at(downX)) : at(downX)
    if (state.control === 'slider') commit(preview)
    request()
  })
  on(win,'pointermove',event => {
    if (pointer !== event.pointerId || cancelIfDisabled()) return
    if (!dragged && Math.abs(event.clientX-downX)>3) {
      dragged = true
      host.setPointerCapture?.(pointer)
    }
    if (!dragged) return
    dragX = event.clientX
    dragY = event.clientY
    preview = at(dragX)
    if (state.control === 'slider') commit(preview)
    request()
  })
  on(win,'pointerup',event => {
    if (pointer !== event.pointerId || cancelIfDisabled()) return
    const next = at(event.clientX)
    if (state.control === 'switch') commit(dragged ? Math.round(next) : 1-selected)
    else commit(next)
    suppressClick = true
    cancel(!dragged && position[4] < .65,true)
  })
  on(host,'click',event => {
    if (disabled()) return
    if (suppressClick && event.detail) {
      suppressClick = false
      return
    }
    if (tabs()) {
      const index = items.findIndex(item => item.contains(event.target))
      if (index >= 0) commit(index)
    } else if (state.control === 'switch') commit(1-selected)
  })
  on(host,'keydown',event => {
    if (disabled() || event.defaultPrevented || event.altKey || event.shiftKey || event.metaKey || event.ctrlKey) return
    const delta = state.control === 'slider' ? .05 : 1
    const keys = { ArrowLeft:-direction,ArrowRight:direction,ArrowDown:-1,ArrowUp:1 }
    let next
    if (event.key in keys) next = selected + keys[event.key]*delta
    else if (event.key === 'Home') next = 0
    else if (event.key === 'End') next = tabs() ? items.length-1 : 1
    else if (state.control === 'switch' && (event.key === ' ' || event.key === 'Enter')) next = 1-selected
    else return
    event.preventDefault()
    if (tabs()) {
      const step = event.key === 'Home' || (event.key !== 'End' && next > selected) ? 1 : -1
      while (items[next]?.matches(':disabled,[aria-disabled=true]')) next += step
      if (!items[next]) return
    }
    returning = false
    if (next !== selected) liftUntil = -1
    commit(next)
    if (tabs()) items[selected]?.focus({ preventScroll:true })
  })
  // Touch may transfer implicit capture from a child button to this host.
  // Only a loss on the host itself ends the drag in that case.
  on(host,'lostpointercapture',event => {
    if (event.target === host && pointer === event.pointerId) cancel()
  })
  on(doc,'visibilitychange',() => { if (doc.hidden) cancel() })
  on(win,'pagehide',cancel)
  on(win,'pointercancel',event => { if (pointer === event.pointerId) cancel() })
  on(win,'blur',cancel)
  on(motion,'change',request)
  on(transparency,'change',request)
  updateLayout()
  return {
    update(patch = {}) {
      if (closed) throw new Error('Glass lens has been destroyed')
      if (patch.control !== undefined && state.control !== patch.control) {
        cancel()
        resetControl()
      }
      Object.assign(state,patch)
      if (patch.value != null) selected = patch.value
      updateLayout()
    },
    destroy() {
      if (closed) return
      closed = true
      cancel()
      tree.disconnect()
      wrappers.disconnect()
      availability.disconnect()
      win.cancelAnimationFrame(checkTransform)
      resize.disconnect()
      sourceListener?.delete(sourceChanged)
      for (const off of remove) off()
      win.cancelAnimationFrame(frame)
      resetControl()
      if (ownedTouch && host.style.touchAction === ownedTouch) host.style.touchAction = oldTouch
      if (!oldSelect && host.style.userSelect === 'none') host.style.userSelect = ''
      releaseRow()
      projection?.clear()
      rail?.remove()
      body.remove()
      bound.delete(host)
    },
  }
}
