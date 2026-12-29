// Standalone DOM optics. No React, gallery, Wasm, image capture or global styles.
const active = new WeakSet()
const clamp = (x, min, max) => Math.min(max, Math.max(min, x))
const ranges = {
  radius: [28, 0, 10000], depth: [20, 0, 80], zoom: [1, .5, 2],
  frost: [2.4, 0, 24], refraction: [.78, 0, 2], dispersion: [.16, 0, 2],
  shine: [1, 0, 2], shadow: [.5, 0, 2], saturation: [1.15, 0, 3],
  brightness: [1, 0, 2], lightAngle: [0, -360, 360], elasticity: [1, 0, 2],
  tintOpacity: [.7, 0, 1],
}
export const surfaceKeys = Object.freeze([
  ...Object.keys(ranges), 'strength', 'appearance', 'tint', 'reducedMotion', 'opaque',
  'followPointer', 'backdrop', 'backdropRoot', 'backdropFit', 'backdropPosition', 'onError',
])

function resolve(options) {
  const result = { ...options }
  for (const [key, [fallback, min, max]] of Object.entries(ranges)) {
    const value = options[key] ?? (key === 'refraction' ? options.strength : undefined) ?? fallback
    if (!Number.isFinite(value)) throw new TypeError(key + ' must be a finite number')
    result[key] = clamp(value, min, max)
  }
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

// Evaluate the normals of the straight and rounded portions of the same lens.
// Bend the center ray only by the requested zoom. Rays near the lip encounter
// progressively steeper glass, with red and blue exiting at different angles.
function lens(w, h, scale, settings) {
  const radius = Math.min(settings.radius * scale, w / 2, h / 2)
  const depth = Math.min(settings.depth * scale, w * .46, h * .46)
  const band = Math.max(.001, Math.min(Math.max(2 * scale, radius), depth * .85))
  const map = new Float32Array(w * h * 5)
  const hw = w / 2, hh = h / 2
  for (let y = 0, i = 0; y < h; y++) {
    for (let x = 0; x < w; x++, i += 5) {
      const dx = x + .5 - hw, dy = y + .5 - hh
      const a = Math.abs(dx) - hw + radius, b = Math.abs(dy) - hh + radius
      const u = Math.max(0, a), v = Math.max(0, b)
      const norm = Math.sqrt(u*u + v*v)
      const distance = radius - norm - Math.min(0, Math.max(a, b))
      const nx = Math.sign(dx) * (norm ? u / norm : Number(a > b))
      const ny = Math.sign(dy) * (norm ? v / norm : Number(a <= b))
      const slope = clamp(1 - distance / band, 0, 1)
      const curvature = slope * slope * (.55 + .45 * slope)
      const bend = depth * .84 * settings.refraction * curvature
      const split = Math.min(depth * .2, 4 * scale) * settings.dispersion * curvature
      map[i] = dx / settings.zoom - nx * bend
      map[i+1] = dy / settings.zoom - ny * bend
      map[i+2] = nx * split
      map[i+3] = ny * split
      map[i+4] = .15 + .85 * curvature
    }
  }
  return map
}

function channel(data, width, x, y, c) {
  const left = Math.floor(x), top = Math.floor(y)
  const f = x - left, g = y - top
  const a = (top * width + left) * 4 + c, b = a + width * 4
  return (data[a] * (1-f) + data[a+4] * f) * (1-g) +
    (data[b] * (1-f) + data[b+4] * f) * g
}

function transmit(field, source, frame, dx, dy, press) {
  const w = source.width, h = source.height, input = source.data, output = frame.data
  const stretch = 1 - .035 * press
  for (let i = 0, j = 0; j < output.length; i += 5, j += 4) {
    const x = clamp((w - 1) / 2 + field[i] * stretch + dx * field[i+4], 0, w - 1.001)
    const y = clamp((h - 1) / 2 + field[i+1] * stretch + dy * field[i+4], 0, h - 1.001)
    const sx = field[i+2], sy = field[i+3]
    output[j]   = channel(input, w, clamp(x+sx, 0, w-1.001), clamp(y+sy, 0, h-1.001), 0)
    output[j+1] = channel(input, w, x, y, 1)
    output[j+2] = channel(input, w, clamp(x-sx, 0, w-1.001), clamp(y-sy, 0, h-1.001), 2)
    output[j+3] = input[(Math.round(y) * w + Math.round(x)) * 4 + 3]
  }
}

// Sample only the required patch of the image. Downsample before reconstruction
// for diffusion without relying on CanvasRenderingContext2D.filter in WebKit.
function sample(doc, image, rect, target, scale, w, h, options) {
  const source = node(doc, 'canvas', '')
  const buffer = source.getContext('2d', { willReadFrequently: true })
  const iw = image.naturalWidth, ih = image.naturalHeight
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
  const spread = Math.max(1, options.frost * scale * 1.7)
  source.width = Math.max(2, Math.round(sw / spread))
  source.height = Math.max(2, Math.round(sh / spread))
  buffer.scale(source.width / sw, source.height / sh)
  buffer.imageSmoothingQuality = 'high'
  buffer.drawImage(image, (sw - w) / 2 + left * scale, (sh - h) / 2 + top * scale,
    width * scale, height * scale)
  if (spread === 1) return buffer.getImageData(0, 0, sw, sh)
  const full = node(doc, 'canvas', '')
  full.width = sw
  full.height = sh
  const ctx = full.getContext('2d', { willReadFrequently: true })
  ctx.drawImage(source, 0, 0, sw, sh)
  return ctx.getImageData(0, 0, sw, sh)
}

function rootFor(host, options) {
  let root = options.backdropRoot
  if (typeof root === 'function') root = root()
  if (typeof root === 'string') root = host.parentElement?.closest(root)
  if (root && 'current' in root) root = root.current
  return root ?? (options.backdrop?.tagName === 'IMG' ? options.backdrop : host.parentElement) ?? host
}

function crop(root, options) {
  if (root !== options.backdrop) return options
  const css = root.ownerDocument.defaultView.getComputedStyle(root)
  const values = css.objectPosition.split(/\s+/)
  const percent = values.length === 2 && values.every(v => v.endsWith('%'))
  return {
    ...options,
    backdropFit: options.backdropFit ?? css.objectFit,
    backdropPosition: options.backdropPosition ?? (percent ? values.map(v => parseFloat(v) / 100) : undefined),
  }
}

function decorate(layer, veil, rim, canvas, settings, dark, opaque, ready, x, y, pressure) {
  const { radius, tint, tintOpacity, frost, shine, lightAngle, shadow, brightness, saturation } = settings
  const color = tint && tint !== 'auto' ? tint : dark ? '#07101c' : '#f7fbff'
  const alpha = opaque ? 1 : color === tint ? tintOpacity * .58 : dark ? .18 : .14
  const angle = lightAngle + 148 + 14 * x - 6 * y
  const reflect = shine * (1 + .15 * pressure)
  const white = amount => 'rgba(255,255,255,' + Math.min(1, reflect * amount) + ')'
  const contrast = 'saturate(' + saturation + ') brightness(' + brightness + ')'
  const blur = ready || opaque ? 'none' : 'blur(' + frost + 'px) ' + contrast
  layer.dataset.liquidSurface = opaque ? 'opaque' : ready ? 'refracted' : 'blur'
  layer.style.borderRadius = radius + 'px'
  layer.style.webkitBackdropFilter = blur
  layer.style.backdropFilter = blur
  layer.style.boxShadow = '0 2px 6px rgba(0,0,0,' + shadow * .13 +
    '), 0 10px 28px rgba(5,12,26,' + shadow * .32 + ')'
  canvas.style.display = ready ? 'block' : 'none'
  canvas.style.filter = contrast
  veil.style.backgroundColor = color + Math.round(alpha * 255).toString(16).padStart(2, '0')
  veil.style.backgroundImage = 'radial-gradient(ellipse 80% 130% at ' +
    (40 + x*55) + '% ' + (-35 + y*65) + '%, ' + white(.22) + ', transparent 76%)'
  veil.style.boxShadow = 'inset 0 1px 3px ' + white(.18) + ', inset 0 -2px 4px ' +
    white(.08) + ', inset 0 0 9px rgba(5,12,25,' + shadow * .16 + ')'
  rim.style.backgroundImage = 'linear-gradient(' + angle + 'deg,' +
    white(.98) + ', ' + white(.39) + ' 20%, ' + white(.07) + ' 47%, ' +
    white(.20) + ' 67%, ' + white(.82) + ')'
}

/** Put the lens below the original children, leaving focus, gestures and layout to the host. */
export function mountGlassSurface(element, initial = {}) {
  const doc = element?.ownerDocument
  const win = doc?.defaultView
  if (!win || !(element instanceof win.HTMLElement)) throw new TypeError('Expected an HTML element')
  if (active.has(element)) throw new Error('Glass is already mounted on this element')
  let raw = { ...initial }, settings = resolve(raw)
  const saved = []
  function apply(name, value) {
    const style = element.style, original = style.getPropertyValue(name)
    const priority = style.getPropertyPriority(name)
    style.setProperty(name, value)
    saved.push(() => {
      if (style.getPropertyValue(name) === value) style.setProperty(name, original, priority)
    })
  }
  if (win.getComputedStyle(element).position === 'static') apply('position', 'relative')
  apply('isolation', 'isolate')
  const cover = 'position:absolute;display:block;inset:0;pointer-events:none;'
  const layer = node(doc, 'span', cover + 'z-index:-1;overflow:hidden;')
  const canvas = node(doc, 'canvas', cover + 'width:100%;height:100%;')
  const veil = node(doc, 'span', cover + 'border-radius:inherit;')
  const rim = node(doc, 'span', cover + 'border-radius:inherit;box-sizing:border-box;padding:1px;')
  const mask = 'linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0)'
  if (win.CSS.supports('mask-composite', 'exclude')) {
    rim.style.mask = mask
    rim.style.maskComposite = 'exclude'
  } else {
    rim.style.webkitMask = mask
    rim.style.webkitMaskComposite = 'xor'
  }
  layer.setAttribute('aria-hidden', 'true')
  layer.inert = true
  layer.append(canvas, veil, rim)
  element.prepend(layer)
  active.add(element)

  const media = ['reduced-motion: reduce', 'reduced-transparency: reduce', 'contrast: more',
    'color-scheme: dark'].map(query => win.matchMedia('(prefers-' + query + ')'))
  const opaque = () => settings.opaque || media[1].matches || media[2].matches
  const staticGlass = () => opaque() || settings.reducedMotion || media[0].matches
  const targets = [0, 0, 0], position = [0, 0, 0], speed = [0, 0, 0]
  let closed = false, version = 0, image, watched, field, source, pixels, ctx, density
  let frame = 0, previous = 0, dirty = true, geometry = '', sampleKey = '', release
  let paintedX, paintedY, paintedPress, boundImage
  const transitions = new Set()
  const resize = new win.ResizeObserver(refresh)
  resize.observe(element)

  function clear() {
    source = pixels = field = null
    geometry = sampleKey = ''
    paintedX = undefined
    canvas.width = canvas.height = 1
  }
  function failed(error) {
    image = null
    clear()
    if (!closed) {
      schedule()
      settings.onError?.(error)
    }
  }
  function unbindImage() {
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

  function align() {
    const root = rootFor(element, settings)
    if (root !== watched) {
      if (watched && watched !== element) resize.unobserve(watched)
      if (root !== element) resize.observe(root)
      watched = root
    }
    if (!image || opaque()) {
      if (pixels) clear()
      return
    }
    const rect = layer.getBoundingClientRect(), target = root.getBoundingClientRect()
    if (!rect.width || !rect.height || !target.width || !target.height) return clear()
    // Bound both allocation and work on high-density displays and large banners.
    density = Math.min(2, win.devicePixelRatio || 1, Math.sqrt(220000 / (rect.width * rect.height)),
      3900 / Math.max(rect.width, rect.height))
    const w = Math.max(1, Math.round(rect.width * density))
    const h = Math.max(1, Math.round(rect.height * density))
    const options = crop(root, settings)
    const { radius, depth, zoom, refraction, dispersion, frost, backdropFit, backdropPosition } = options
    const shape = [w, h, density, radius, depth, zoom, refraction, dispersion].join()
    if (geometry !== shape) {
      geometry = shape
      field = lens(w, h, density, settings)
      paintedX = undefined
      if (!pixels || canvas.width !== w || canvas.height !== h) {
        canvas.width = w
        canvas.height = h
        ctx = canvas.getContext('2d')
        pixels = ctx.createImageData(w, h)
      }
    }
    const patch = [w, h, density, zoom, frost, backdropFit, backdropPosition,
      target.width, target.height, rect.left - target.left, rect.top - target.top].join()
    if (patch !== sampleKey) {
      source = sample(doc, image, rect, target, density, w, h, options)
      sampleKey = patch
      paintedX = undefined
    }
  }

  function schedule() {
    if (!closed && !frame) frame = win.requestAnimationFrame(draw)
  }
  function refresh() {
    dirty = true
    schedule()
  }
  function draw(now) {
    frame = 0
    if (closed) return
    if (dirty) {
      dirty = false
      try { align() } catch (error) { failed(error) }
    }
    if (staticGlass()) {
      targets.fill(0)
      speed.fill(0)
      position.fill(0)
    }
    const dt = clamp((now - previous) / 16.67, .15, 1.5)
    previous = now
    let moving = false
    for (let i = 0; i < 3; i++) {
      const delta = targets[i] - position[i]
      speed[i] = (speed[i] + delta * .2 * dt) * Math.pow(.55 + .095 * settings.elasticity, dt)
      if (Math.abs(delta) + Math.abs(speed[i]) < .001 || !settings.elasticity) {
        position[i] = targets[i]
        speed[i] = 0
      } else {
        position[i] += speed[i] * dt
        moving = true
      }
    }
    const [x, y, pressure] = position
    const press = pressure * settings.elasticity
    if (source && (x !== paintedX || y !== paintedY || press !== paintedPress)) {
      const travel = density * settings.depth * .14 * settings.refraction
      transmit(field, source, pixels, x * travel, y * travel, press)
      ctx.putImageData(pixels, 0, 0)
      paintedX = x
      paintedY = y
      paintedPress = press
    }
    const dark = settings.appearance === 'system' ? media[3].matches : settings.appearance !== 'light'
    decorate(layer, veil, rim, canvas, settings, dark, opaque(), !!source, x, y, pressure)
    if (source && transitions.size) refresh()
    else if (moving) schedule()
  }

  function follow(event) {
    if (!settings.followPointer || staticGlass()) return
    const rect = element.getBoundingClientRect()
    if (!rect.width || !rect.height) return
    targets[0] = clamp((event.clientX - rect.left) / rect.width * 2 - 1, -1, 1)
    targets[1] = clamp((event.clientY - rect.top) / rect.height * 2 - 1, -1, 1)
    schedule()
  }
  function leave() {
    targets.fill(0)
    schedule()
  }
  const remove = []
  function listen(target, type, handler, capture = false) {
    target.addEventListener(type, handler, { passive: true, capture })
    remove.push(() => target.removeEventListener(type, handler, capture))
  }
  for (const query of media) listen(query, 'change', refresh)
  listen(win, 'resize', refresh)
  listen(win, 'scroll', refresh, true)
  listen(element, 'transitionrun', event => {
    if (event.target !== element ||
        !['transform', 'translate', 'scale', 'left', 'right', 'top', 'bottom'].includes(event.propertyName)) return
    transitions.add(event.propertyName)
    refresh()
  })
  function finishTransition(event) {
    if (event.target === element && transitions.delete(event.propertyName)) refresh()
  }
  listen(element, 'transitionend', finishTransition)
  listen(element, 'transitioncancel', finishTransition)
  listen(element, 'pointermove', follow)
  listen(element, 'pointerdown', event => {
    if (staticGlass() || !settings.elasticity) return
    targets[2] = 1
    follow(event)
    schedule()
  })
  listen(element, 'pointerleave', leave)
  listen(element, 'pointercancel', leave)
  listen(element, 'pointerup', () => { targets[2] = 0; schedule() })
  listen(win, 'blur', leave)
  load(settings.backdrop)
  draw(win.performance.now())

  return {
    update(patch = {}) {
      if (closed) throw new Error('Glass surface has been destroyed')
      const next = { ...raw, ...patch }
      const before = settings
      settings = resolve(next)
      raw = next
      if (!settings.followPointer) targets[0] = targets[1] = 0
      if (before.backdrop !== settings.backdrop) load(settings.backdrop)
      refresh()
    },
    destroy() {
      if (closed) return
      closed = true
      version++
      win.cancelAnimationFrame(frame)
      resize.disconnect()
      for (const dispose of remove) dispose()
      release?.()
      unbindImage()
      layer.remove()
      clear()
      image = null
      for (const restore of saved) restore()
      active.delete(element)
    },
  }
}
