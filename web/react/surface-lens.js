import { geometry, illuminate } from './surface-light.js'

const bound = new WeakSet()
const clamp = (n, low, high) => Math.min(high, Math.max(low, n))
const unit = n => clamp(n, 0, 1)
const px = x => Math.round(x*100)/100 + 'px'

function spring(now, target, velocity, elapsed, bounce) {
  // Semi-implicit integration in bounded substeps keeps a delayed frame from
  // kicking the lens off its track. The damping ratio depends on elasticity.
  const dt = Math.min(elapsed, .05)
  const steps = Math.ceil(dt / .006)
  const h = dt / steps
  const k = 670, drag = 53 - bounce*12
  for (let i=0; i<steps; i++) {
    velocity += (k*(target-now) - drag*velocity)*h
    now += velocity*h
  }
  if (Math.abs(now-target) < .005 && Math.abs(velocity) < .05) return [target,0]
  return [now,velocity]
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
    for (const item of changed.keys()) restore(item)
    host.style.setProperty('--glass-fill',previousFill)
  }
  const previousFill = host.style.getPropertyValue('--glass-fill')
  const oldTouch = host.style.touchAction
  if (!oldTouch) host.style.touchAction = 'pan-y pinch-zoom'
  let closed = false, frame = 0, lastTime = 0, selected = state.value ?? 0
  let pointer, dragged = false, downX = 0, dragX = 0, preview = null, suppressClick = false
  let model, items = [], direction = 1, box, values, extents, field, chip, signature
  let position = [], velocity = [0,0,0,0,0], held = false
  let sourceListener
  const tabs = () => !['slider','switch'].includes(state.control)
  const inset = () => Math.max(0,state.inset || 0)
  const resize = new win.ResizeObserver(updateLayout)
  resize.observe(host)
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

  function updateLayout() {
    if (closed) return
    model = surface()
    box = host.getBoundingClientRect()
    direction = win.getComputedStyle(host).direction === 'rtl' ? -1 : 1
    const next = tabs() ? Array.from(host.querySelectorAll(
      '[data-glass-item],button,[role=tab],[role=radio],[role=option],a[href]')).filter(item =>
        !item.closest('[data-glass-copy],[data-glass-lens],[inert]')) : []
    for (const item of items) if (!next.includes(item)) {
      resize.unobserve(item)
      restore(item)
    }
    for (const item of next) if (!items.includes(item)) resize.observe(item)
    items = next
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
      let center = between('x')+inset()+w/2
      // Give the end stops a little travel without ever stretching the lens
      // to match the pointer's distance outside the track.
      if (dragged && (index === 0 || index === items.length-1) &&
          !motion.matches && !transparency.matches && !model?.settings().reducedMotion && !model?.settings().opaque) {
        const reach = Math.min(12,w*.14)*(model?.settings().elasticity ?? 1)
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

  function glassAt(x, y, w, h, pressure, optics) {
    const source = optics?.source
    if (!source || !pressure) {
      lens.style.display = 'none'
      return
    }
    const { rootFrame: root, density, settings } = optics
    const width = Math.max(2,Math.round(w*density)), height = Math.max(2,Math.round(h*density))
    const key = [width,height,settings.depth,settings.refraction,settings.zoom].join()
    if (signature !== key) {
      const part = { x:0,y:0,w:width,h:height,r:height/2,color:[241,248,255],alpha:.2 }
      field = geometry(width,height,density,[part],{...settings,zoom:Math.max(1.07,settings.zoom)},null,doc)
      lens.width = width
      lens.height = height
      chip = context.createImageData(width,height)
      signature = key
    }
    // Refract the original texture, not a screenshot of the tab labels.
    const left = (box.left-root.left + x - root.width/2)*density
    const top = (box.top-root.top + y - root.height/2)*density
    illuminate(field,source,chip,settings,0,0,pressure,false,left,top)
    context.putImageData(chip,0,0)
    lens.style.display = 'block'
    lens.style.opacity = String(unit(pressure)*.85)
  }

  function paint(now) {
    frame = 0
    if (closed) return
    model = surface()
    const optics = model?.optical()
    if (optics?.changed !== sourceListener) {
      sourceListener?.delete(request)
      sourceListener = optics?.changed
      sourceListener?.add(request)
    }
    const options = model?.settings() || {}
    const desired = target()
    if (!desired || !box.width || !box.height) {
      body.style.display = 'none'
      return
    }
    body.style.display = 'block'
    const calm = motion.matches || options.reducedMotion || transparency.matches || options.opaque
    const elasticity = calm ? 0 : options.elasticity ?? 1
    const dt = Math.max(.001,(now - lastTime)/1000)
    lastTime = now
    let moving = false
    for (let i=0; i<desired.length; i++) {
      if (position[i] === undefined || !elasticity) {
        position[i] = desired[i]
        velocity[i] = 0
      } else {
        ;[position[i],velocity[i]] = spring(position[i],desired[i],velocity[i],dt,elasticity)
        if (position[i] !== desired[i]) moving = true
      }
    }
    const [x,y,w,h] = position
    const pressure = options.interactive === false || calm ? 0 : unit(position[4])
    const speed = unit(Math.abs(velocity[0]) / Math.max(500,w*10))
    const pull = speed*.135*elasticity
    const sx = 1 + pull + pressure*.095*elasticity
    const sy = 1 - pull*.57 + pressure*.22*elasticity
    const color = state.tint && state.tint !== 'auto' ? state.tint : '#ffffff'
    const selectedAlpha = state.control === 'segments' ? .54 : model?.ink() ? .5 : .32
    const alpha = tabs() ? selectedAlpha*(1-.66*pressure) : 1-pressure*.79
    body.style.width = px(w)
    body.style.height = px(h)
    body.style.transform = 'translate3d('+px(x-w/2)+','+px(y-h/2)+',0) scale('+sx+','+sy+')'
    body.style.background = color+Math.round(clamp(alpha,0,1)*255).toString(16).padStart(2,'0')
    body.style.boxShadow = '0 2px '+px(3+7*pressure)+' rgba(0,8,24,'+(.07+.16*pressure)+')'
    tint.style.boxShadow = 'inset 0 0 0 1px rgba(8,18,35,'+(.32*pressure)+'),'+
      'inset 0 0 5px rgba(8,18,35,'+(.48*pressure)+'),'+
      'inset 0 1px 1px rgba(255,255,255,'+(.27+.34*pressure)+'),'+
      'inset 0 -1px 1px rgba(255,255,255,'+(.15+.39*pressure)+')'
    tint.style.background = 'linear-gradient(145deg,rgba(255,255,255,'+(.09+.21*pressure)+'),transparent 70%)'
    glassAt(x,y,w,h,pressure,optics)
    if (!tabs()) host.style.setProperty('--glass-fill',px(direction > 0 ? x : box.width-x))
    if (state.copy) {
      const half = w*sx/2
      const high = h*sy/2
      state.copy.style.clipPath = 'inset('+px(y-high)+' '+px(box.width-x-half)+' '+px(box.height-y-high)+' '+px(x-half)+' round 999px)'
      state.copy.style.mixBlendMode = state.vibrant ? 'plus-lighter' : 'normal'
    }
    if (moving) {
      model?.recordDraw(now)
      request()
    }
  }

  function on(node, type, fn, capture = false) {
    node.addEventListener(type,fn,capture)
    remove.push(() => node.removeEventListener(type,fn,capture))
  }
  function cancel() {
    const id = pointer
    pointer = null
    if (id != null && host.hasPointerCapture?.(id)) host.releasePointerCapture(id)
    held = dragged = false
    preview = null
    request()
  }
  on(host,'pointerdown',event => {
    if (pointer != null || event.button !== 0 || !event.isPrimary) return
    if (event.target.closest(':disabled,[aria-disabled=true]')) return
    updateLayout()
    pointer = event.pointerId
    downX = event.clientX
    held = true
    suppressClick = false
    preview = state.control === 'switch' ? selected : tabs() ? Math.round(at(downX)) : at(downX)
    if (state.control === 'slider') commit(preview)
    request()
  })
  on(win,'pointermove',event => {
    if (pointer !== event.pointerId) return
    if (!dragged && Math.abs(event.clientX-downX)>3) {
      dragged = true
      host.setPointerCapture?.(pointer)
    }
    if (!dragged) return
    dragX = event.clientX
    preview = at(dragX)
    if (state.control === 'slider') commit(preview)
    request()
  })
  on(win,'pointerup',event => {
    if (pointer !== event.pointerId) return
    const next = at(event.clientX)
    if (state.control === 'switch') commit(dragged ? Math.round(next) : 1-selected)
    else commit(next)
    suppressClick = true
    cancel()
  })
  on(host,'click',event => {
    if (host.matches(':disabled,[aria-disabled=true]')) return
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
    if (host.matches(':disabled,[aria-disabled=true]') || event.defaultPrevented || event.altKey || event.shiftKey || event.metaKey || event.ctrlKey) return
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
      resize.disconnect()
      sourceListener?.delete(request)
      for (const off of remove) off()
      win.cancelAnimationFrame(frame)
      resetControl()
      host.style.touchAction = oldTouch
      body.remove()
      bound.delete(host)
    },
  }
}
