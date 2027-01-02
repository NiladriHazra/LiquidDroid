// All rendering is local. The React entry uses these same DOM controllers.
import { affectedArea, geometry, illuminate, finishSurface, backdropMap } from './surface-light.js'
import { createLens, hasLens, spring } from './surface-lens.js'

const surfaces = new WeakMap()
// Panes over the same moving backdrop share a pixel budget during the
// gesture. Keep it local to that backdrop, even with multiple galleries.
const movingOver = new WeakMap()
const groupKey = Symbol()
const active = new WeakSet()
function ancestor(element, groupOnly = false) {
  for (let node = element.parentElement; node; node = node.parentElement) {
    const instance = surfaces.get(node)
    if (instance) return !groupOnly || instance.group ? instance : null
  }
  return null
}
const clamp = (x, min, max) => Math.min(max, Math.max(min, x))
const ranges = {
  radius: [28, 0, 10000], depth: [20, 0, 80], zoom: [1, .5, 2],
  frost: [10, 0, 32], refraction: [1, 0, 2], dispersion: [0, 0, 2],
  shine: [1, 0, 2], shadow: [.5, 0, 2], saturation: [1, 0, 3],
  brightness: [1, 0, 2], lightAngle: [0, -360, 360], elasticity: [1, 0, 2],
  tintOpacity: [.7, 0, 1], merge: [16, 0, 120],
}
export const surfaceKeys = Object.freeze([
  'width', 'height', 'borderRadius', 'shape', 'cutout', 'bare', 'adaptive', 'showFps',
  'intro', 'introDelay', 'interactive', 'onFrame', ...Object.keys(ranges), 'strength', 'appearance', 'tint', 'reducedMotion', 'opaque',
  'followPointer', 'backdrop', 'backdropRoot', 'backdropFit', 'backdropPosition', 'onError',
])

function resolve(options) {
  const result = { ...options }
  for (const [key, [fallback, min, max]] of Object.entries(ranges)) {
    const value = options[key] ?? (key === 'refraction' ? options.strength : undefined) ?? fallback
    if (!Number.isFinite(value)) throw new TypeError(key + ' must be a finite number')
    result[key] = clamp(value, min, max)
  }
  result.radius = clamp(options.borderRadius ?? result.radius, 0, 10000)
  if (!Number.isFinite(result.radius)) throw new TypeError('borderRadius must be finite')
  if (result.tint && result.tint !== 'auto' && !/^#[a-f\d]{6}$/i.test(result.tint)) {
    throw new TypeError('Use a six-digit hex tint or auto')
  }
  const p = result.backdropPosition
  if (p && (p.length !== 2 || !Number.isFinite(p[0]) || !Number.isFinite(p[1]))) {
    throw new TypeError('Expected two finite backdrop position fractions')
  }
  return result
}

function node(doc, tag, style) {
  const el = doc.createElement(tag)
  el.style.cssText = style
  return el
}

// Sample only the required patch of the image. Downsample before reconstruction
// for diffusion without relying on CanvasRenderingContext2D.filter in WebKit.
function sample(doc, image, rect, target, scale, w, h, thickness, options) {
  const source = node(doc, 'canvas', '')
  const buffer = source.getContext('2d', { willReadFrequently: true })
  const iw = image.naturalWidth || image.videoWidth || image.width
  const ih = image.naturalHeight || image.videoHeight || image.height
  const fit = options.backdropFit ?? 'cover'
  const sx = target.width / iw, sy = target.height / ih
  const ratio = fit === 'none' ? 1
    : fit === 'scale-down' ? Math.min(1, sx, sy)
    : fit === 'contain' ? Math.min(sx, sy)
    : Math.max(sx, sy)
  const width = fit === 'fill' ? target.width : iw * ratio
  const height = fit === 'fill' ? target.height : ih * ratio
  const [px, py] = options.backdropPosition ?? [.5, .5]
  const left = target.left + (target.width-width) * px - rect.left
  const top = target.top + (target.height-height) * py - rect.top
  const pad = Math.ceil((options.frost * 2 + 6) * scale)
  const sw = Math.ceil(w / Math.min(options.zoom, 1)) + 2 * pad
  const sh = Math.ceil(h / Math.min(options.zoom, 1)) + 2 * pad
  // The natural amount varies with tint and physical size. A small control
  // keeps more of the scene than a large panel at the same frost setting.
  // Empty space between rows of buttons is not part of their thickness.
  const coverage = Math.min(1, thickness / 140)
  const blur = options.frost * (.024 + coverage * coverage * (.25+.7*coverage*coverage)) * (.25 + options.tintOpacity)
  // Downsample before applying the soft footprint, then reconstruct at
  // display density. A single coarse resample makes diagonal edges jagged.
  const diffuse = image.tagName === 'IMG' && blur * scale > 2 && 'filter' in buffer
  const spread = Math.max(1, blur * scale * (diffuse ? .65 : 1.52))
  source.width = Math.max(2, Math.round(sw / spread))
  source.height = Math.max(2, Math.round(sh / spread))
  buffer.scale(source.width / sw, source.height / sh)
  buffer.imageSmoothingQuality = 'high'
  if (diffuse) buffer.filter = 'blur('+Math.min(1.45,blur*scale/spread)+'px)'
  // Filter vector edges before decimation too. Drawing the SVG into a
  // tiny target directly aliases diagonal details into a staircase.
  const vector = spread > 1 && sw*sh <= 600000 && image.tagName === 'IMG' &&
    /(?:\.svg(?:$|[?#])|^data:image\/svg)/i.test(image.currentSrc || image.src)
  let original
  if (vector) {
    original = node(doc,'canvas','')
    original.width = sw
    original.height = sh
    original.getContext('2d',{willReadFrequently:true}).drawImage(image,
      (sw-w)/2+left*scale, (sh-h)/2+top*scale, width*scale, height*scale)
    buffer.drawImage(original,0,0)
  } else {
    buffer.drawImage(image, (sw - w) / 2 + left * scale, (sh - h) / 2 + top * scale,
      width * scale, height * scale)
  }
  if (spread === 1) return buffer.getImageData(0, 0, sw, sh)
  const full = node(doc, 'canvas', '')
  full.width = sw
  full.height = sh
  const ctx = full.getContext('2d', { willReadFrequently: true })
  ctx.drawImage(source, 0, 0, sw, sh)
  const diffused = ctx.getImageData(0, 0, sw, sh)
  // At shallow incidence, a smaller footprint of the scene is in focus.
  // Cache that image once for a stationary photo. Video and live canvases
  // have to pay for readback every frame, so keep those single-sampled.
  if (image.tagName !== 'IMG' || !options.refraction || !options.depth || sw*sh > 600000) return diffused
  if (original) return {width:sw,height:sh,data:diffused.data,
    detail:original.getContext('2d').getImageData(0,0,sw,sh).data}
  ctx.clearRect(0, 0, sw, sh)
  ctx.drawImage(image, (sw - w) / 2 + left * scale, (sh - h) / 2 + top * scale,
    width * scale, height * scale)
  return { width: sw, height: sh, data: diffused.data, detail: ctx.getImageData(0, 0, sw, sh).data }
}

function rootFor(host, options) {
  let root = options.backdropRoot
  if (typeof root === 'function') root = root()
  if (typeof root === 'string') root = host.parentElement?.closest(root)
  if (root && 'current' in root) root = root.current
  return root ?? (options.backdrop?.tagName === 'IMG' ? options.backdrop : host.parentElement) ?? host
}

function crop(root, options) {
  if (root !== options.backdrop && root !== options.backdrop?.current) return options
  const css = root.ownerDocument.defaultView.getComputedStyle(root)
  const values = css.objectPosition.split(/\s+/)
  const percent = values.length === 2 && values.every(v => v.endsWith('%'))
  return {
    ...options,
    backdropFit: options.backdropFit ?? css.objectFit,
    backdropPosition: options.backdropPosition ?? (percent ? values.map(v => parseFloat(v) / 100) : undefined),
  }
}

/** Put the lens below the original children, leaving focus, gestures and layout to the host. */
export function mountGlassSurface(element, initial = {}) {
  const doc = element?.ownerDocument
  const win = doc?.defaultView
  if (!win || !(element instanceof win.HTMLElement)) throw new TypeError('Expected an HTML element')
  if (active.has(element)) throw new Error('Glass is already mounted on this element')
  let raw = { ...initial }, settings = resolve(raw)
  const group = !!initial[groupKey]
  const members = new Set()
  let parent = null, shape, fps, stopIntro, sourceElement, map, outerEvents
  const saved = new Map()
  function apply(name, value) {
    const style = element.style, original = style.getPropertyValue(name)
    const savedValue = saved.get(name)
    if (!savedValue || savedValue.assigned !== original) {
      saved.set(name, { original, priority: style.getPropertyPriority(name) })
    }
    style.setProperty(name, value)
    saved.get(name).assigned = style.getPropertyValue(name)
  }
  function restore(name) {
    const previous = saved.get(name)
    if (!previous) return
    if (element.style.getPropertyValue(name) === previous.assigned) {
      element.style.setProperty(name, previous.original, previous.priority)
    }
    saved.delete(name)
  }
  if (win.getComputedStyle(element).position === 'static') apply('position', 'relative')
  apply('isolation', 'isolate')
  const cover = 'position:absolute;display:block;inset:0;pointer-events:none;'
  const layer = node(doc, 'span', cover + 'z-index:-1;overflow:visible;')
  // Group pieces can swell past their layout boxes while held. Reserve
  // optical overscan so the rim remains continuous at every spring pose.
  if (group) layer.style.inset = '-12px'
  const canvas = node(doc, 'canvas', cover + 'width:100%;height:100%;')
  const veil = node(doc, 'span', cover + 'border-radius:inherit;')
  layer.setAttribute('aria-hidden', 'true')
  layer.inert = true
  layer.append(canvas, veil)
  element.prepend(layer)
  active.add(element)

  const media = ['reduced-motion: reduce', 'reduced-transparency: reduce', 'contrast: more',
    'color-scheme: dark'].map(query => win.matchMedia('(prefers-' + query + ')'))
  const opaque = () => settings.opaque || media[1].matches || media[2].matches
  const staticGlass = () => opaque() || settings.reducedMotion || media[0].matches || parent?.calm()
  const targets = [0, 0, 0], position = [0, 0, 0], speed = [0, 0, 0]
  let closed = false, version = 0, image, watched, field, source, pixels, ctx, density
  let frame = 0, previous = 0, dirty = true, geometryKey = '', sampleKey = '', release
  let paintedX, paintedY, paintedPress, boundImage, shapeVersion = 0, poseChanged = false
  let rootFrame, maskKey, currentInk, previousSource, shapeNumber = 0, settle = 0
  const baseline = win.getComputedStyle(element).color
  const usePose = { x: 0, y: 0, pressure: 0 }
  const changed = new Set()
  const transitions = new Set()
  // The window and its ResizeObserver can report the same size in
  // consecutive frames. Share the motion budget across panes on this
  // backdrop until resizing stops, then resolve at display density once.
  function resized() {
    if (!parent && placement && !group && !hasLens(element)) {
      if (!scrollMoved()) return
      beginMovement()
    }
    refresh()
  }
  const resize = new win.ResizeObserver(resized)
  resize.observe(element)

  function clear() {
    source = pixels = field = null
    geometryKey = sampleKey = ''
    paintedX = undefined
    canvas.width = canvas.height = 1
    if (maskKey) layer.style.maskImage = ''
    maskKey = null
  }
  function failed(error) {
    image = null
    clear()
    if (!closed) {
      refresh()
      settings.onError?.(error)
    }
  }
  const videoEvents = ['loadeddata','playing','pause','seeked','emptied']
  function unbindImage() {
    if (boundImage?.tagName === 'VIDEO') {
      for (const type of videoEvents) boundImage.removeEventListener(type,reload)
    }
    boundImage?.removeEventListener('load', reload)
    boundImage?.removeEventListener('error', imageError)
    boundImage = null
  }
  function reload() {
    clear()
    image = boundImage
    refresh()
  }
  function imageError() {
    failed(new Error('Could not load the glass backdrop image'))
  }
  async function load(backdrop) {
    const request = ++version
    release?.()
    release = null
    unbindImage()
    image = null
    clear()
    if (!backdrop) return
    if (backdrop instanceof win.HTMLCanvasElement || backdrop instanceof win.HTMLVideoElement) {
      if (backdrop instanceof win.HTMLVideoElement) {
        boundImage = backdrop
        for (const type of videoEvents) boundImage.addEventListener(type,reload)
        boundImage.addEventListener('error',imageError)
      }
      image = backdrop
      refresh()
      return
    }
    if (backdrop instanceof win.HTMLImageElement) {
      // Follow the element through later src/srcset changes, including a
      // failed request and a subsequent recovery. Avoid racing decode() with
      // those events when the browser is still fetching its first image.
      boundImage = backdrop
      boundImage.addEventListener('load', reload)
      boundImage.addEventListener('error', imageError)
      if (boundImage.complete && boundImage.naturalWidth) reload()
      else if (boundImage.complete && (boundImage.currentSrc || boundImage.src)) imageError()
      return
    }
    const own = backdrop instanceof win.Blob
    const photo = new win.Image()
    photo.crossOrigin = 'anonymous'
    const src = own ? win.URL.createObjectURL(backdrop) : String(backdrop)
    if (own) release = () => win.URL.revokeObjectURL(src)
    photo.src = src
    try {
      await photo.decode()
      if (request !== version) return
      image = photo
      refresh()
    } catch (error) {
      if (request === version) failed(error)
    } finally {
      if (request === version) {
        release?.()
        release = null
      }
    }
  }

  function schedule() {
    if (!closed && !frame) frame = win.requestAnimationFrame(draw)
  }
  function refresh() {
    dirty = true
    parent?.refresh()
    schedule()
  }
  // A transform can change the sampled part of the photo without changing
  // any optical setting. Keep interactive updates coalesced. Reconstruct the
  // resting face at display resolution once the last movement has stopped.
  let cohort
  function finishPreview() {
    cohort?.delete(element)
    cohort = null
    win.clearTimeout(settle)
    settle = 0
    refresh()
  }
  function preview() {
    win.clearTimeout(settle)
    settle = win.setTimeout(finishPreview, 120)
  }
  function beginMovement() {
    if (image?.tagName === 'IMG' && !shape && !opaque() && !settings.bare) {
      const root = watched || element
      if (!movingOver.has(root)) movingOver.set(root, new Set())
      const next = movingOver.get(root)
      if (cohort !== next) cohort?.delete(element)
      cohort = next
      cohort.add(element)
      preview()
    }
  }
  function reposition() {
    if (parent) return parent.reposition()
    beginMovement()
    if (group) runtime.repose()
    else refresh()
  }
  function follow(event) {
    if (!(settings.followPointer || (targets[2] && !hasLens(element))) || staticGlass()) return
    const rect = element.getBoundingClientRect()
    if (!rect.width || !rect.height) return
    targets[0] = clamp((event.clientX - rect.left) / rect.width * 2 - 1, -1, 1)
    targets[1] = clamp((event.clientY - rect.top) / rect.height * 2 - 1, -1, 1)
    if (!parent && !group && !hasLens(element) && image?.tagName === 'IMG' &&
        (settle || canvas.width * canvas.height > 32000)) reposition()
    else schedule()
  }
  let pressPointer=null, pressKey=null, pulse=0
  function leave() {
    pressPointer=pressKey=null
    pulse=0
    targets.fill(0)
    schedule()
  }
  const remove = []
  function listen(target, type, handler, capture = false) {
    target.addEventListener(type, handler, { passive: true, capture })
    remove.push(() => target.removeEventListener(type, handler, capture))
  }
  for (const query of media) listen(query, 'change', refresh)
  listen(win, 'resize', () => {
    if (!parent && placement && !group && !hasLens(element)) beginMovement()
    refresh()
  })
  // Scrolling the page often translates the pane and its image together.
  // Check once per frame and leave the cached rays and pixels alone then.
  let scrolled = false, internalScroll = false, placement
  listen(win, 'scroll', event => {
    if (parent || settings.bare) return
    const target = event.target
    if (group && target instanceof win.Node && element.contains(target)) internalScroll = true
    else if (target !== win && target !== doc && !target?.contains?.(element) &&
             !(watched && target?.contains?.(watched))) return
    scrolled = true
    schedule()
  }, true)
  function scrollMoved() {
    if (internalScroll || !watched || !placement || image?.tagName === 'CANVAS') return true
    const rect = (group ? layer : element).getBoundingClientRect()
    const root = watched.getBoundingClientRect()
    rootFrame = rect
    return rect.left-root.left !== placement.x || rect.top-root.top !== placement.y ||
      rect.width !== placement.w || rect.height !== placement.h ||
      root.width !== placement.rw || root.height !== placement.rh
  }
  function trackTransition() {
    // A translated member only changes the local outline of its parent.
    // Reuse the sampled backdrop and leave the rest of the group alone.
    if (parent && !hasLens(element)) {
      parent.repose()
      if (transitions.size) schedule()
    } else refresh()
  }
  listen(element, 'transitionrun', event => {
    if (event.target !== element ||
        !['transform', 'translate', 'scale', 'left', 'right', 'top', 'bottom'].includes(event.propertyName)) return
    transitions.add(event.propertyName)
    trackTransition()
  })
  function finishTransition(event) {
    if (event.target === element && transitions.delete(event.propertyName)) trackTransition()
  }
  listen(element, 'transitionend', finishTransition)
  listen(element, 'transitioncancel', finishTransition)

  function syncSize() {
    for (const name of ['width', 'height']) {
      const n = settings[name]
      if (n == null) restore(name)
      else apply(name, typeof n === 'number' ? n + 'px' : n)
    }
    if (!group && !settings.shape) apply('border-radius', settings.radius + 'px')
    else restore('border-radius')
    if (!settings.showFps || parent) {
      fps?.remove()
      fps = null
    } else if (!fps) {
      fps = node(doc,'span','position:absolute;left:0;top:-26px;pointer-events:none;'+
        'font:600 11px/20px ui-monospace,monospace;color:white;padding:0 7px;background:#111c;border-radius:6px')
      fps.setAttribute('aria-hidden','true')
      fps.dataset.glassFps = ''
      fps.textContent = 'Idle'
      element.append(fps)
    }
    if (parent || (!fps && !settings.onFrame)) stopRate()
  }

  // A group, its members and its lens can update in the same animation frame.
  // Deduplicate their timestamps and drop the meter back to Idle without
  // running any additional rendering loop or interval of its own.
  const draws = []
  let idleTimer, lastReport = 0
  function stopRate() {
    win.clearTimeout(idleTimer)
    draws.length = 0
    lastReport = 0
  }
  function reportRate(value) {
    const text = value === null ? 'Idle' : value + ' FPS'
    if (fps && fps.textContent !== text) fps.textContent = text
    settings.onFrame?.(value)
  }
  function recordDraw(now) {
    if (parent) return parent.recordDraw(now)
    if (closed || (!fps && !settings.onFrame) || now <= draws.at(-1)) return
    draws.push(now)
    while (draws[0] < now - 380) draws.shift()
    win.clearTimeout(idleTimer)
    idleTimer = win.setTimeout(() => {
      stopRate()
      if (!closed) reportRate(null)
    },400)
    if (draws.length >= 3 && now - draws[0] >= 32 && (!lastReport || now - lastReport >= 140)) {
      lastReport = now
      reportRate(Math.round((draws.length - 1)*1000 / (now - draws[0])))
    }
  }

  function shapeFrom(url) {
    const epoch = ++shapeVersion
    shape = null
    shapeNumber++
    if (!url) return
    const photo = new win.Image()
    photo.crossOrigin = 'anonymous'
    photo.src = String(url)
    photo.decode().then(() => {
      if (closed || epoch !== shapeVersion) return
      shape = photo
      shapeNumber++
      refresh()
    }, error => {
      if (!closed && epoch === shapeVersion) settings.onError?.(error)
    })
  }

  // A reference can describe the image itself or a frame which owns it.
  // Avoid copying DOM, external styles, or text. Unsupported content falls
  // through to live native backdrop filtering.
  function locate() {
    let provided = settings.backdrop
    if (typeof provided === 'function') provided = provided()
    if (provided && typeof provided === 'object' && 'current' in provided) provided = provided.current
    let target = rootFor(element, settings)
    sourceElement = null
    const outer = settings.cutout && !group ? ancestor(element) : null
    const events = outer?.optical().changed
    if (outerEvents !== events) {
      outerEvents?.delete(refresh)
      outerEvents = events
      outerEvents?.add(refresh)
    }
    if (outer) return { provided:outer.image(), target:outer.root() || target }
    if (provided === null) return {provided, target}
    if (provided instanceof win.Element && !settings.backdropRoot) target = provided
    if (provided == null && !settings.backdropRoot && !settings.cutout) {
      for (let el = element.parentElement; el; el = el.parentElement) {
        if (win.getComputedStyle(el).backgroundImage.startsWith('url(')) {
          target = el
          break
        }
      }
    }
    if (provided == null || provided instanceof win.Element) {
      const owner = provided || target
      const styles = win.getComputedStyle(owner)
      if (owner.matches('img,video,canvas')) provided = sourceElement = owner
      else {
        const match = /^url\(["']?(.+?)["']?\)$/.exec(styles.backgroundImage)
        if (match) provided = match[1]
        else {
          const bounds = element.getBoundingClientRect()
          const x = bounds.left + bounds.width/2, y = bounds.top + bounds.height/2
          sourceElement = Array.from(owner.querySelectorAll('img,video,canvas')).find(node => {
            if (element.contains(node) || node.closest('[data-liquid-surface],[data-glass-lens],[inert]')) return false
            const rect = node.getBoundingClientRect()
            if (rect.width < bounds.width*.5 || x < rect.left || x > rect.right ||
                y < rect.top || y > rect.bottom) return false
            const style = win.getComputedStyle(node)
            return style.visibility === 'visible' && style.opacity !== '0'
          })
          provided = sourceElement
          if (sourceElement && !settings.backdropRoot) target = sourceElement
        }
      }
    }
    return { provided, target }
  }

  function chooseInk(photo, p, w, h, model) {
    const options = model.settings()
    const fallback = options.appearance === 'system' ? media[3].matches :
      options.appearance ? options.appearance === 'dark' : model.inheritedLight
    const previous = options.adaptive === false ? fallback : model.ink() ?? fallback
    const dark = finishSurface(photo, p, w, h, options, previous, settings)
    model.adapt(dark, !!photo || opaque())
  }

  function piece(model, area, dpr) {
    const rect = model.element.getBoundingClientRect()
    const { radius, elasticity, interactive } = model.settings()
    const pose = model.pose
    const intensity = interactive === false || staticGlass() ? 0 : pose.pressure * elasticity
    // The lens takes the pressure. Its rail stays in the cached plate.
    const extra = hasLens(model.element) ? 0 : Math.min(rect.height * .07, 4.5) * intensity
    const weight = clamp(intensity*2, 0, 1)
    return {
      contact: group && !settings.followPointer && extra > 0
        ? {x:pose.x*weight, y:pose.y*weight, pressure:intensity} : null,
      x: (rect.left-area.left - extra + pose.x*extra)*dpr,
      y: (rect.top-area.top - extra*.75 + pose.y*extra*.5)*dpr,
      w: (rect.width+extra*2)*dpr, h: (rect.height+extra*1.5)*dpr,
      r: (radius+extra)*dpr, shaped:group || !!shape,
      thickness: Math.round(Math.min(rect.width, rect.height)*64)/64,
    }
  }
  function align(motionOnly) {
    if (parent || settings.bare || (group && !members.size)) {
      if (previousSource) { previousSource = undefined; load(null) }
      outerEvents?.delete(refresh)
      outerEvents = null
      layer.style.display = 'none'
      delete layer.dataset.liquidSurface
      if (pixels) clear()
      return
    }
    layer.style.display = 'block'
    const { provided, target } = locate()
    if (provided !== previousSource) {
      previousSource = provided
      load(provided)
    }
    if (target !== watched) {
      if (watched && watched !== element) resize.unobserve(watched)
      if (target !== element) resize.observe(target)
      watched = target
    }
    const rect = (group ? layer : element).getBoundingClientRect()
    const root = target.getBoundingClientRect()
    placement = {x:rect.left-root.left, y:rect.top-root.top,
      w:rect.width, h:rect.height, rw:root.width, rh:root.height}
    if (!rect.width || !rect.height) return clear()
    rootFrame = rect
    const share = Math.max(9000, 32000 / (cohort?.size || 1))
    const budget = settle ? (group ? Math.min(22000,share) : share) : 260000
    // A fractional translation can change the last few bits of DOMRect
    // dimensions. Stabilize the raster scale without snapping its position.
    const rw = Math.round(rect.width*64)/64, rh = Math.round(rect.height*64)/64
    density = Math.min(2, win.devicePixelRatio || 1, Math.sqrt(budget / (rw*rh)),
      3800/Math.max(rw,rh))
    const w = Math.max(1, Math.round(rect.width*density))
    const h = Math.max(1, Math.round(rect.height*density))
    const list = group ? [...members].filter(m => !m.settings().bare) : [runtime]
    const pieces = list.map(m => piece(m, rect, density))
    if (!pieces.length) return clear()
    const { zoom, depth, refraction, merge, frost, tintOpacity } = settings
    const key = [w,h,density,shapeNumber,zoom,depth,refraction,merge,
      ...pieces.flatMap(p => [p.x,p.y,p.w,p.h,p.r].map(n => Math.round(n*32)))].join()
    // A new texture, layout or theme always forces a complete paint.
    // Only change the affected region for a spring on a stationary image.
    const incremental = motionOnly && (group || hasLens(element)) && !shape && !settings.followPointer &&
      source && image?.tagName === 'IMG' && field?.pieces.length === pieces.length &&
      w === canvas.width && h === canvas.height && field.scale === density
    const region = incremental ? affectedArea(w,h,field.pieces,pieces,merge*density) : undefined
    if (geometryKey !== key || region) {
      field = geometry(w,h,density,pieces,settings,shape,doc,field,region)
      geometryKey = key
      if (!pixels || canvas.width !== w || canvas.height !== h) {
        canvas.width = w
        canvas.height = h
        ctx = canvas.getContext('2d')
        pixels = ctx.createImageData(w,h)
      }
    }
    if (group) field.pieces = pieces
    const options = sourceElement
      ? crop(sourceElement, { ...settings, backdrop:sourceElement }) : settings
    const thickness = pieces.reduce((sum,p) => sum + p.thickness, 0) / pieces.length
    // Moving a loupe across a still should not read the photograph back
    // from the browser on every frame. Reuse a bounded patch of the root.
    const track = settle && !group && image?.tagName === 'IMG' && zoom >= 1 &&
      root.width*root.height*density*density <= 540000 && Math.max(root.width,root.height)*density <= 4096 &&
      rect.left >= root.left && rect.top >= root.top && rect.right <= root.right && rect.bottom <= root.bottom
    const area = track ? root : rect
    const sw = track ? Math.round(root.width*density) : w
    const sh = track ? Math.round(root.height*density) : h
    const patch = [sw,sh,density,zoom,frost,tintOpacity,thickness,!!(depth && refraction),options.backdropFit,options.backdropPosition,
      root.width,root.height,root.left-area.left,root.top-area.top].join()
    const reuse = incremental && patch === sampleKey && !opaque()
    if (!image || opaque() || !root.width || !root.height || (image.tagName === 'VIDEO' && image.readyState < 2)) {
      source = null
      sampleKey = ''
    } else if (patch !== sampleKey || image.tagName === 'VIDEO' || image.tagName === 'CANVAS') {
      source = sample(doc,image,area,root,density,sw,sh,thickness,options)
      sampleKey = patch
    }
    if (source) {
      source.offsetX = track ? (rect.left-root.left + (rect.width-root.width)/2)*density : 0
      source.offsetY = track ? (rect.top-root.top + (rect.height-root.height)/2)*density : 0
    }
    field.pieces.forEach((p, i) => chooseInk(source, p, w, h, list[i]))
    paintedX = undefined
    // A CSS transition can be reported once more at its final pose.
    // An empty dirty area here means there is nothing left to upload.
    if (reuse) return region ?? false
  }

  function finishGlass(x, y, press) {
    const { shine, shadow, brightness, saturation, radius, frost } = settings
    const photo = !!source, solid = opaque()
    const mode = solid ? 'opaque' : photo ? 'refracted' : 'blur'
    if (layer.dataset.liquidSurface !== mode) layer.dataset.liquidSurface = mode
    const shadowCss = shadow > 0 ?
      'drop-shadow(0 3px 5px rgba(4,10,22,'+shadow*.17+'))' : ''
    canvas.style.filter = 'saturate('+saturation+') brightness('+brightness+') '+shadowCss
    const native = !photo && !solid
    let displacement = ''
    if (native && field && (settings.refraction || settings.zoom !== 1) && !image && !previousSource) {
      if (map === undefined) map = backdropMap(layer) || null
      displacement = map?.(field,canvas.width,canvas.height) ?? ''
    }
    const filter = native ? displacement+'blur('+frost+'px) saturate('+saturation+') brightness('+brightness+')' : 'none'
    layer.style.webkitBackdropFilter = filter
    layer.style.backdropFilter = filter
    layer.style.borderRadius = !group && !shape ? radius+'px' : ''
    if (native && (group || shape) && pixels) {
      if (maskKey !== geometryKey) {
        // Clip the live DOM blur to the same merged silhouette as the rim.
        const mask = doc.createElement('canvas')
        mask.width = canvas.width
        mask.height = canvas.height
        const maskContext = mask.getContext('2d')
        const silhouette = maskContext.createImageData(mask.width, mask.height)
        for (let i=0; i<field.distances.length; i++) {
          silhouette.data[4*i+3] = clamp(field.distances[i]+.5,0,1)*255
        }
        maskContext.putImageData(silhouette,0,0)
        layer.style.maskImage = 'url('+mask.toDataURL()+')'
        layer.style.maskSize = '100% 100%'
        maskKey = geometryKey
      }
    } else if (maskKey) {
      layer.style.maskImage = ''
      maskKey = null
    }
    if (!group && !shape && photo && field) {
      const { color, alpha, reflection, sky } = field.pieces[0]
      veil.style.backgroundColor = reflection ? '' : 'rgba('+color.join(',')+','+alpha+')'
      veil.style.backgroundImage = 'radial-gradient(ellipse 88% 120% at '+(42+x*25)+'% '+
        (-37+y*55)+'%, rgba(255,255,255,'+shine*((sky ? .04 : .115)+.1*press)+'), transparent 83%)'
      veil.style.display = 'block'
    } else veil.style.display = 'none'
    if (group || staticGlass()) layer.style.transform = ''
    else {
      const s = press * .038
      layer.style.transform = 'translate('+x*s*95+'px,'+y*s*65+'px) scale('+(1+s*.48)+','+(1+s)+')'
    }
  }

  function draw(now) {
    frame = 0
    if (closed) return
    if (scrolled) {
      if (!dirty && !parent && scrollMoved()) {
        if (!group && !hasLens(element)) beginMovement()
        dirty = true
      }
      scrolled = internalScroll = false
    }
    const calm = staticGlass()
    if (calm) {
      pressPointer=pressKey=null
      pulse=0
      targets.fill(0)
      speed.fill(0)
      position.fill(0)
    }
    // Use the same time-based spring as the lens. Start a short tap on
    // its first rendered frame, even if both events arrived before vsync.
    const dt = clamp((now - previous)/1000, .001, .033)
    previous = now
    const elasticity = runtime.settings().elasticity
    if (pulse === -1) pulse = now + 68
    const impulse = pulse > now
    if (!impulse) pulse = 0
    let moving = impulse
    for (let i=0; i<3; i++) {
      const goal = i===2 && impulse ? .84 : targets[i]
      if (position[i]===goal && !speed[i]) continue
      if (elasticity) {
        const next = spring(position[i],goal,speed[i],dt,elasticity,false)
        position[i] = next[0]
        speed[i] = next[1]
        moving ||= position[i]!==goal || speed[i]!==0
      } else {
        position[i] = goal
        speed[i] = 0
      }
    }
    const [x,y] = position
    // A damped spring can briefly overshoot its stop. Negative contact
    // pressure would cut a dent in the rail after the finger leaves.
    const pressure = clamp(position[2],0,1)
    const press = elasticity*pressure
    const updated = x !== paintedX || y !== paintedY || press !== paintedPress
    usePose.x = x
    usePose.y = y
    usePose.pressure = pressure
    if (!group && updated) apply('--glass-press', String(pressure))
    let region
    const invalidated = dirty || poseChanged
    if (invalidated) {
      const motionOnly = !dirty && !updated
      dirty = poseChanged = false
      try { region = align(motionOnly) }
      catch (error) {
        shape = null
        if (image) failed(error)
        else settings.onError?.(error)
      }
    }
    // Leave CSS pressure live on the host. A drag changes only the small
    // lens texture, unless the caller also asked the whole rail to track light.
    const railChanged = updated && (!hasLens(element) || settings.followPointer)
    if (parent && railChanged) parent.repose()
    if (!parent && !settings.bare && region !== false && (railChanged || invalidated)) {
      if (field && pixels) {
        illuminate(field,source,pixels,settings,x,y,press,opaque(),0,0,null,region)
        if (region) {
          const {left,top,right,bottom} = region
          ctx.putImageData(pixels,0,0,left,top,right-left,bottom-top)
        } else ctx.putImageData(pixels,0,0)
        settings.onDraw?.(now)
        recordDraw(now)
      }
      finishGlass(x,y,press)
      for (const notify of changed) notify()
    }
    paintedX = x
    paintedY = y
    paintedPress = press
    const video = image?.tagName === 'VIDEO' && !image.paused && !image.ended
    if (video && !doc.hidden) refresh()
    else if (transitions.size) trackTransition()
    else if (moving) {
      if (settle) preview()
      schedule()
    }
  }

  function join(next) {
    if (parent === next) return
    parent?.remove(runtime)
    parent = next
    parent?.add(runtime)
    syncSize()
    refresh()
  }
  function canPress(event) {
    return !staticGlass() && runtime.settings().interactive !== false &&
      !(group && event.composedPath().some(node => hasLens(node) ||
        (!settings.followPointer && members.has(surfaces.get(node))))) &&
      !event.target.closest?.(':disabled,[aria-disabled=true],[inert]')
  }
  function push(event) {
    if (event.button !== 0 || !event.isPrimary || !canPress(event)) return
    pressPointer = event.pointerId
    pulse = 0
    targets[2] = 1
    follow(event)
    schedule()
  }
  function releasePress() {
    if (!targets[2] || pressPointer!=null || pressKey!=null) return
    if (position[2] < .55) pulse = -1
    targets[2] = 0
    if (!settings.followPointer) targets[0] = targets[1] = 0
    schedule()
  }
  listen(element,'pointermove',follow)
  listen(element,'pointerdown',push)
  listen(element,'pointerleave',event=>{
    if (pressPointer==null && pulse) return
    if (pressPointer===event.pointerId || (pressPointer==null && !pressKey)) leave()
  })
  listen(win,'pointerup',event=>{
    if (event.pointerId!==pressPointer) return
    pressPointer=null
    releasePress()
  })
  listen(win,'pointercancel',event=>{ if (event.pointerId===pressPointer) leave() })
  listen(element,'lostpointercapture',event=>{ if (event.pointerId===pressPointer) leave() })
  listen(element,'keydown',event=>{
    if (event.repeat || event.isComposing || !['Enter',' '].includes(event.key) ||
        !event.target.closest?.('button,[role=button],[role=tab],[role=switch],a[href]') ||
        !canPress(event)) return
    pressKey=event.key
    pulse=0
    targets[2]=1
    schedule()
  })
  listen(win,'keyup',event=>{
    if (event.key!==pressKey) return
    pressKey=null
    releasePress()
  })
  listen(element,'focusout',()=>{ if (pressKey!=null) leave() })
  listen(doc,'visibilitychange',() => { if (doc.hidden) leave() })
  listen(win,'pagehide',leave)
  listen(win,'blur',leave)

  const runtime = {
    element, group, pose:usePose, inheritedLight: Number(baseline.match(/\d+/)?.[0]) > 145,
    calm:staticGlass,
    settings() {
      if (!parent) return settings
      const group = parent.settings()
      return { ...settings,
        tint:raw.tint ?? group.tint, tintOpacity:raw.tintOpacity ?? group.tintOpacity,
        elasticity:raw.elasticity ?? group.elasticity, appearance:raw.appearance ?? group.appearance,
        adaptive:raw.adaptive ?? group.adaptive, interactive:raw.interactive ?? group.interactive,
        reducedMotion:staticGlass(), opaque:opaque() || group.opaque }
    },
    image: () => parent ? parent.image() : image,
    ink: () => currentInk,
    root: () => parent ? parent.root() : watched,
    join, refresh, reposition, recordDraw,
    repose() { poseChanged = true; schedule() },
    adapt(dark, usable) {
      currentInk = dark
      if (usable && runtime.settings().adaptive !== false && !settings.bare) apply('color',dark?'#fff':'#000')
      else restore('color')
    },
    add(member) { members.add(member); resize.observe(member.element); refresh() },
    remove(member) { members.delete(member); resize.unobserve(member.element); refresh() },
    optical() {
      if (parent) return parent.optical()
      const outer = settings.bare && ancestor(element)
      if (outer) return outer.optical()
      return { source, pixels, rootFrame, density, settings, canvas, changed }
    },
  }
  surfaces.set(element,runtime)
  if (group) {
    for (const child of element.querySelectorAll('*')) {
      const other = surfaces.get(child)
      if (other && !other.group && ancestor(child,true) === runtime) other.join(runtime)
    }
  } else {
    join(ancestor(element,true))
  }
  syncSize()
  shapeFrom(settings.shape)
  if (!group && settings.intro !== false && !settings.bare && !staticGlass() && element.animate) {
    stopIntro = element.animate([{opacity:0},{opacity:1}],
      {duration:270,delay:Math.max(0,(settings.introDelay || 0)*1000),fill:'backwards',easing:'cubic-bezier(.16,.8,.3,1)'})
  }
  win.cancelAnimationFrame(frame)
  draw(win.performance.now())
  // A child layout effect runs before React attaches its ancestor's ref.
  // A matching rectangle on the first ResizeObserver notification does
  // not mean that the backdrop was available during this synchronous draw.
  const pending = ref => ref && typeof ref === 'object' && 'current' in ref && ref.current == null
  if (pending(settings.backdrop) || pending(settings.backdropRoot)) refresh()

  return {
    update(patch = {}) {
      if (closed) throw new Error('Glass surface has been destroyed')
      // A caller can replace a tainted bitmap without replacing its canvas.
      // Retry only on an explicit update. The fallback draw scheduled by
      // failed() must not continuously retry an unreadable source.
      if (!image && previousSource instanceof win.HTMLCanvasElement) previousSource = undefined
      if (!arguments.length) return reposition()
      // A controlled selection normally re-renders its React ancestors
      // with the same glass props. Still check positions, the media root
      // and every group member, but keep the resolved plate if unchanged.
      // An explicit update({}) continues to request a full refresh.
      const keys = Object.keys(patch)
      const layoutOnly = keys.length && (parent || group || hasLens(element)) &&
        keys.every(key => Object.is(raw[key],patch[key]))
      const next = { ...raw, ...patch }
      const before = settings
      settings = resolve(next)
      raw = next
      if (settle) finishPreview()
      if (!settings.followPointer) targets[0] = targets[1] = 0
      if (before.shape !== settings.shape) shapeFrom(settings.shape)
      if (staticGlass() || settings.intro === false) stopIntro?.cancel()
      syncSize()
      if (layoutOnly) (parent || runtime).repose()
      else refresh()
    },
    destroy() {
      if (closed) return
      closed = true
      version++
      stopIntro?.cancel()
      win.cancelAnimationFrame(frame)
      win.clearTimeout(settle)
      cohort?.delete(element)
      stopRate()
      resize.disconnect()
      for (const dispose of remove) dispose()
      release?.()
      unbindImage()
      outerEvents?.delete(refresh)
      surfaces.delete(element)
      if (group) for (const member of [...members]) member.join(null)
      parent?.remove(runtime)
      fps?.remove()
      layer.remove()
      clear()
      image = null
      for (const name of saved.keys()) restore(name)
      active.delete(element)
    },
  }
}

export function mountGlassGroup(element, settings = {}) {
  return mountGlassSurface(element, { ...settings, [groupKey]:true })
}

export function mountGlassLens(element, settings = {}) {
  return createLens(element,settings,() => surfaces.get(element))
}
