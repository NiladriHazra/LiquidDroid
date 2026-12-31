// Browser fallback for transparent Rune canvases. Only the decoded wallpaper
// is sampled. The renderer keeps all foreground pixels, hit testing and IME.
const clamp = (x, lo, hi) => Math.min(hi, Math.max(lo, x))
const stride = 8 // x, y, width, height, radius, depth, diffusion, opacity

function backing(width, height) {
  const node = document.createElement('canvas')
  node.width = width
  node.height = height
  return node
}

// Two separable box passes approximate a Gaussian. A rolling sum makes the
// work independent of radius, and repeated boundary samples avoid black seams.
function boxPass(src, dst, width, height, radius, vertical) {
  const n = vertical ? height : width, lines = vertical ? width : height
  const step = vertical ? width * 4 : 4, stride = vertical ? 4 : width * 4
  const r = Math.min(n - 1, radius), inv = 1 / (r * 2 + 1)
  for (let k = 0; k < lines; k++) {
    const first = k * stride, last = first + (n - 1) * step
    let red = src[first] * (r + 1), green = src[first + 1] * (r + 1), blue = src[first + 2] * (r + 1)
    for (let j = 1; j <= r; j++) {
      const at = first + j * step
      red += src[at]
      green += src[at + 1]
      blue += src[at + 2]
    }
    for (let i = first; i <= last; i += step) {
      dst[i] = red * inv
      dst[i + 1] = green * inv
      dst[i + 2] = blue * inv
      const before = Math.max(first, i - r * step), after = Math.min(last, i + (r + 1) * step)
      red += src[after] - src[before]
      green += src[after + 1] - src[before + 1]
      blue += src[after + 2] - src[before + 2]
    }
  }
}

// Use the same 15% overscan and centered cover crop as Studio::view. Keep
// blur levels in wallpaper coordinates, so changing the pan doesn't decode,
// blur, read back, or resample the source again.
function backdrop(photo, width, height, scale) {
  const w = Math.ceil((width + Math.round(width * .15)) * scale)
  const h = Math.ceil(height * scale)
  const texture = backing(w, h)
  const ctx = texture.getContext('2d', {willReadFrequently: true})
  const wide = Math.max(w, h * photo.ratio)
  const tall = wide / photo.ratio
  ctx.fillStyle = '#1d364c'
  ctx.fillRect(0, 0, w, h)
  ctx.drawImage(photo.image, (w - wide) / 2, (h - tall) / 2, wide, tall)
  const source = ctx.getImageData(0, 0, w, h).data
  texture.width = 0
  const levels = new Map()
  let row
  return {
    w, h,
    read(sigma) {
      const radius = Math.round(clamp(sigma, 0, 40) * scale * 2) / 2
      if (levels.has(radius)) return levels.get(radius)
      if (radius < .5) return source
      const pixels = new Uint8ClampedArray(source.length)
      row ??= new Uint8ClampedArray(source.length)
      const r = Math.max(1, Math.round(radius * 1.22 - .5))
      boxPass(source, row, w, h, r, false)
      boxPass(row, pixels, w, h, r, true)
      if (radius > 1.25) {
        boxPass(pixels, row, w, h, r, false)
        boxPass(row, pixels, w, h, r, true)
      }
      if (levels.size >= 4) levels.delete(levels.keys().next().value)
      levels.set(radius, pixels)
      return pixels
    }
  }
}

// A lifted tab looks through the immediately preceding rail. Interpolate
// its cached edge, falling through rounded corners to the original photo.
// This is a small, private RGBA tile. It never contains labels or page text.
function throughRail(rail, x, y, channel, background) {
  x -= rail.x
  y -= rail.y
  if (x < 0 || y < 0 || x >= rail.w - 1 || y >= rail.h - 1) return background
  const {width, data} = rail.rgba
  const col = x | 0, row = y | 0
  const i = (row * width + col) * 4, j = i + 4 * width
  const u = x - col, v = y - row
  const a = (1 - u) * (1 - v) * data[i + 3]
  const b = u * (1 - v) * data[i + 7]
  const c = (1 - u) * v * data[j + 3]
  const d = u * v * data[j + 7]
  return background + ((data[i + channel] - background) * a +
    (data[i + 4 + channel] - background) * b +
    (data[j + channel] - background) * c +
    (data[j + 4 + channel] - background) * d) / 255
}

// The lens has a flat, single-sample face. Only the curved lip needs the
// signed-distance normal, edge transport, color separation and reflected ray.
// Use the same point units and optical settings as library/glass/src/web.wgsl.
function shade(tile, src, image, x0, y0, w, h, radius, depth, scale, optics, dark, point, relight, control, rail, lift) {
  const [power, , red, green, blue, amount, bevel, zoom, split, shine, angle, shadow, sat, gain] = optics
  const {width: pitch, data: dst} = tile
  const {w: sw, h: sh} = image
  // At glancing angles the ray path through the frosted interior is
  // shorter. Resolve a narrow band of the original texture at the bevel.
  const sharp = control && power > 0 ? image.read(0) : src
  const transmission = sharp === src ? 0 : Math.min(.92, power)
  const halfW = w / 2, halfH = h / 2
  const short = Math.min(halfW, halfH)
  const r = Math.min(radius * scale, short)
  const lipWidth = lift ? Math.max(.01, Math.min(bevel * scale, short * .86)) :
    Math.max(.01, Math.min(bevel * .7 * scale, r * .84, short * .7))
  const travel = control ? Math.min(bevel * 1.52 * scale, short * 1.12) * power :
    Math.min(bevel * .63 * scale * power, short * .86)
  const edge = Math.max(lipWidth, 3 * scale)
  // Pointer light changes only the bevel. Keep the center of a stationary
  // pane, including when the light leaves. End caps include rounded corners.
  const side = Math.ceil(edge)
  const cap = Math.ceil(Math.max(r, edge))
  const ring = relight && 2 * side < w && 2 * cap < h
  const cutX = halfW - r, cutY = halfH - r
  const lx = Math.cos(angle - 2.09), ly = Math.sin(angle - 2.09)
  const film = amount * .26
  const inv = 1 / (lift ? Math.max(1.07, zoom) : zoom)
  const minX = lift ? 0 : Math.max(0, x0), maxX = lift ? sw - 1 : Math.min(sw - 1, x0 + w - 1)
  const minY = lift ? 0 : Math.max(0, y0), maxY = lift ? sh - 1 : Math.min(sh - 1, y0 + h - 1)
  for (let y = 0; y < h; y++) {
    const dy = y + .5 - halfH, ey = Math.abs(dy) - cutY
    const baseY = y0 + halfH + dy * inv - .5
    const falloff = 1 - (y + .5) / h
    const mist = (.018 + .046 * power + .10 * falloff * falloff) * (1 - depth * .36)
    const skip = ring && y >= cap && y < h - cap
    for (let x = 0; x < w; x++) {
      if (skip && x === side) x = w - side
      const i = (y * pitch + x) * 4
      const dx = x + .5 - halfW, ex = Math.abs(dx) - cutX
      let sx = x0 + halfW + dx * inv - .5, sy = baseY
      let coverage = 1, reflection = 0, shade = 0, dispersion = 0, clarity = 0
      let nx = 0, ny = 0
      if (ex > r - edge || ey > r - edge || (ex > 0 && ey > 0)) {
        let distance
        if (ex > 0 && ey > 0) {
          const len = Math.sqrt(ex * ex + ey * ey)
          distance = r - len
          nx = Math.sign(dx) * ex / len
          ny = Math.sign(dy) * ey / len
        } else if (ex > ey) {
          distance = r - ex
          nx = Math.sign(dx)
        } else {
          distance = r - ey
          ny = Math.sign(dy)
        }
        if (distance <= -.5) {
          dst[i + 3] = 0
          continue
        }
        coverage = Math.min(1, distance + .5)
        if (distance < edge) {
          const u = 1 - clamp(distance / lipWidth, 0, 1)
          const lip = 1 - Math.sqrt(1 - u * u)
          const d = Math.max(0, distance) / scale
          let light = nx * lx + ny * ly, touch = 0
          if (point) {
            const ax = (point.x - x) / scale, ay = (point.y - y) / scale
            const t = Math.max(0, 1 - Math.sqrt(ax * ax + ay * ay) / 135)
            touch = t * t * (3 - 2 * t)
            const vx = lx + ax * touch * .022, vy = ly + ay * touch * .022
            light = (nx * vx + ny * vy) / Math.max(.001, Math.sqrt(vx * vx + vy * vy))
          }
          const spec = light * light * light * light
          const focus = Math.max(0, 1 - Math.abs(d - .67) * 1.34)
          const rim = Math.exp(-d / 1.48)
          const glow = (.15 * lip + .32 * rim + .55 * focus) *
            (.10 + spec * .78 + .19 * Math.abs(ny)) * (.48 + power * .86)
          reflection = Math.min(.97, shine * (glow + rim * touch * .48 + .15 * lip * Math.max(-light, 0)))
          if (control) {
            const key = clamp(.63 - .38 * dx / halfW * light + .10 * light, 0, 1)
            clarity = transmission * clamp((lip - .04) * 2.35, 0, 1)
            const glint = (.08 + .55 * spec * key) * focus
            const depthLight = (.035 + .09 * spec * key) * rim + lip * .07 * Math.max(-light, 0)
            reflection = Math.min(.87, shine * (glint + depthLight + rim * touch * .36))
          }
          shade = lip * (.08 + power * .1) * (1 - spec)
          let bend = lip * (travel + touch * scale)
          dispersion = lip * 4.5 * scale * split
          if (lift) {
            const slope = Math.sqrt(lip), vertical = ny * ny
            const fold = lift * Math.min(28 * scale, short * .94) * slope * (.30 + .70 * vertical)
            const inward = .2 * Math.min(lipWidth * 1.56, short * 1.12) * (.18 * u * u + .82 * lip)
            bend = clamp((inward - fold) * power, -16 * scale, 16 * scale)
            dispersion = lip * (2.15 * lift + 4.5 * split) * power * scale
            const band = clamp((slope - .32 - .06 * vertical) * 8, 0, 1) * clamp((1 - slope) * 4, 0, 1)
            shade = Math.min(.82, band * lift * vertical * shadow * 1.52)
            const glint = (.04 + .32 * spec) * Math.max(0, 1 - Math.abs(d - .9) * 1.4)
            const caustic = .085 * vertical * Math.max(0, 1 - Math.abs(slope - .43) * 21)
            reflection = Math.min(.85, shine * (glint + caustic))
          }
          sx -= nx * bend
          sy -= ny * bend
        }
      }
      const px = clamp(Math.round(sx), minX, maxX)
      const py = clamp(Math.round(sy), minY, maxY)
      const j = (py * sw + px) * 4
      let a = src[j], b = src[j + 1], c = src[j + 2]
      if (rail) {
        a = throughRail(rail, sx + nx * dispersion, sy + ny * dispersion, 0, a)
        b = throughRail(rail, sx, sy, 1, b)
        c = throughRail(rail, sx - nx * dispersion, sy - ny * dispersion, 2, c)
      } else if (dispersion > .25) {
        const ox = Math.round(nx * dispersion), oy = Math.round(ny * dispersion)
        const ir = 4 * (clamp(py + oy, minY, maxY) * sw + clamp(px + ox, minX, maxX))
        const ib = 4 * (clamp(py - oy, minY, maxY) * sw + clamp(px - ox, minX, maxX)) + 2
        a = src[ir] + (sharp[ir] - src[ir]) * clarity
        b += (sharp[j + 1] - b) * clarity
        c = src[ib] + (sharp[ib] - src[ib]) * clarity
      } else if (clarity > 0) {
        a += (sharp[j] - a) * clarity
        b += (sharp[j + 1] - b) * clarity
        c += (sharp[j + 2] - c) * clarity
      }
      const gray = a * .213 + b * .715 + c * .072
      // Rune's translucent coat supplies the remaining body tint and rim.
      const contrast = dark ? 1 - (.08 + .35 * depth) * Math.max(0, gray / 255 - .45) : 1
      const k = (1 - reflection) * (1 - shade) * contrast
      const mul = k * (1 - mist) * gain * (1 - film)
      const add = k * (1 - film) * mist * 255 + reflection * 255 + gray * mul * (1 - sat)
      dst[i] = a * mul * sat + add + k * red * film * 255
      dst[i + 1] = b * mul * sat + add + k * green * film * 255
      dst[i + 2] = c * mul * sat + add + k * blue * film * 255
      dst[i + 3] = coverage * 255
    }
  }
  return ring ? {side, cap} : null
}

function parameters(values) {
  const v = Array.from(values)
  const hi = [2, 24, 1, 1, 1, 1, 48, 1.5, 1, 2, 360, 1, 2, 1.5]
  for (let i = 0; i < hi.length; i++) {
    if (i === 10) v[i] = (v[i] % 360) * Math.PI / 180
    else v[i] = clamp(v[i], i === 7 ? .75 : i === 13 ? .5 : 0, hi[i])
  }
  return v
}

export function createLayer(canvas) {
  const style = canvas.style
  const keys = ['background-color', 'background-image', 'background-repeat',
    'background-size', 'background-position', 'background-blend-mode', 'position']
  const saved = keys.map(k => [k, style.getPropertyValue(k), style.getPropertyPriority(k)])
  const host = document.createElement('div')
  host.setAttribute('aria-hidden', 'true')
  host.setAttribute('data-liquiddroid-optics', '')
  host.inert = true
  // Keep the optical backing out of public canvas selectors and tab order.
  // No required wrapper or changes to the embedding parent's positioning.
  const pixels = backing(1, 1)
  pixels.style.cssText = 'width:100%;height:100%;display:block'
  host.attachShadow({mode: 'open'}).append(pixels)
  host.style.cssText = 'display:none;position:absolute;pointer-events:none;overflow:hidden;contain:strict;background:#1d364c center/cover no-repeat'
  host.style.left = host.style.top = '0px'
  const ctx = pixels.getContext('2d')
  const tiles = []
  let width = canvas.clientWidth, height = canvas.clientHeight, pan = .5
  let photo, image, frame = 0, closed = false, unavailable = false
  let panes = [], lens, follow = false, pointer = null, dark, opaque, scene
  let version = 0, active = false, draws = 0, updates = 0
  let movement, hostWidth, hostHeight

  // The transparent Rune canvas sits above the optical backing. Let the
  // browser composite the dimmer below the text and above both kinds of
  // wallpaper without rasterizing a full-screen rectangle in Wasm.
  let dim = 0
  function wallpaper() {
    if (!photo) return
    const extra = Math.round(width * .15)
    const size = Math.max(width + extra, height * photo.ratio) + 'px auto'
    const x = 'calc(50% + ' + extra * (.5 - pan) + 'px) center'
    style.backgroundPosition = host.style.backgroundPosition = x
    host.style.backgroundSize = size
    style.backgroundSize = active ? '0 0' : size
  }
  function visible(on) {
    if (on === active) return
    active = on
    host.style.display = on ? 'block' : 'none'
    wallpaper()
    if (!on) {
      movement?.disconnect()
      clipped.disconnect()
      movement = null
      tiles.length = 0
      pixels.width = pixels.height = 1
    }
  }
  // A scroller can clip both ends of the canvas, keeping the visible
  // fraction constant. Only while clipped, watch local changes before it.
  const clipped = new MutationObserver(records => {
    if (records.some(({target}) => target !== host &&
        (target.compareDocumentPosition(canvas) & Node.DOCUMENT_POSITION_FOLLOWING))) place()
  })
  // A fixed-size canvas can move when content above it changes. Limit the
  // intersection root to its current bounds. Leaving that box wakes up JS,
  // without scheduling animation frames to poll a settled layout.
  function watchPosition(box) {
    if (!window.IntersectionObserver) return
    const root = document.documentElement
    const margin = [-box.top, box.right - root.clientWidth,
      box.bottom - root.clientHeight, -box.left].map(n => Math.ceil(n) + 'px').join(' ')
    if (movement?.rootMargin === margin) return
    movement?.disconnect()
    clipped.disconnect()
    movement = new IntersectionObserver(([entry], observer) => {
      if (observer !== movement || !active || closed) return
      const {left, top} = entry.boundingClientRect
      if (left !== box.left || top !== box.top) place()
      if (observer !== movement) return
      clipped.disconnect()
      if (entry.isIntersecting && entry.intersectionRatio < 1 && canvas.parentNode) {
        clipped.observe(canvas.parentNode, {childList: true, subtree: true, attributes: true,
          attributeFilter: ['class', 'style', 'hidden']})
      }
    }, {rootMargin: margin, threshold: [0, 1]})
    movement.observe(canvas)
  }
  function place(event) {
    if (!active || closed || !canvas.isConnected) return
    if (event?.type === 'scroll' && event.target !== window && !event.target.contains(canvas)) return
    if (host.parentNode !== canvas.parentNode) {
      const computed = getComputedStyle(canvas)
      if (computed.position === 'static') style.position = 'relative'
      host.style.position = computed.position === 'fixed' ? 'fixed' : 'absolute'
      host.style.zIndex = computed.zIndex
      canvas.before(host)
    }
    if (hostWidth !== width || hostHeight !== height) {
      hostWidth = width
      hostHeight = height
      host.style.width = width + 'px'
      host.style.height = height + 'px'
      host.style.borderRadius = getComputedStyle(canvas).borderRadius
    }
    // An unpositioned scroller can move the canvas independently of its
    // absolute sibling. Convert their visible separation to local CSS pixels.
    const box = canvas.getBoundingClientRect(), back = host.getBoundingClientRect()
    if (!back.width || !back.height) return
    const dx = (box.left - back.left) * width / back.width + canvas.clientLeft
    const dy = (box.top - back.top) * height / back.height + canvas.clientTop
    if (Math.abs(dx) > .1) host.style.left = parseFloat(host.style.left) + dx + 'px'
    if (Math.abs(dy) > .1) host.style.top = parseFloat(host.style.top) + dy + 'px'
    watchPosition(box)
  }
  function paint() {
    frame = 0
    if (closed) return
    if (!ctx || opaque || unavailable || !photo?.image || !lens || !panes.length ||
        width < 1 || height < 1 || !canvas.isConnected) {
      visible(false)
      return
    }
    // The foreground retains native resolution. Cap the wallpaper's work
    // when many panes animate together (notably during launcher gestures).
    const scale = Math.min(window.devicePixelRatio || 1, scene === 'launcher' ? 1.2 : 1.6,
      Math.sqrt(560_000 / (width * height)), 3584 / Math.max(width, height))
    const w = Math.ceil(width * scale), h = Math.ceil(height * scale)
    if (!active || pixels.width !== w || pixels.height !== h) {
      pixels.width = w
      pixels.height = h
      image = null
      version++
    } else {
      ctx.clearRect(0, 0, w, h)
    }
    try {
      image ??= backdrop(photo, width, height, scale)
      const shift = Math.round((image.w - w) * pan)
      const shadow = lens[11]
      let drawn = false
      tiles.length = panes.length / stride
      for (let n = 0; n < panes.length; n += stride) {
        const x = Math.round(panes[n] * scale), y = Math.round(panes[n + 1] * scale)
        const tw = Math.round((panes[n] + panes[n + 2]) * scale) - x
        const th = Math.round((panes[n + 1] + panes[n + 3]) * scale) - y
        const radius = Math.max(0, panes[n + 4]), depth = panes[n + 5]
        const sigma = panes[n + 6], alpha = clamp(panes[n + 7], 0, 1)
        if (tw < 2 || th < 2 || tw * th > 2 * w * h || x + tw <= 0 || y + th <= 0 ||
            x >= w || y >= h || alpha <= .001) continue
        const spot = pointFor(x, y, tw, th, scale)
        let tile = tiles[n / stride]
        // Poses that stretch by a few points reuse their backing stores.
        // A shrinking panel shouldn't retain its full-screen allocation.
        if (!tile || tile.node.width < tw || tile.node.height < th ||
            tile.node.width * tile.node.height > 5 * Math.max(256, tw * th)) {
          const node = backing(Math.ceil(tw / 16) * 16, Math.ceil(th / 16) * 16)
          const output = node.getContext('2d')
          tile = tiles[n / stride] = {node, output, rgba: output.createImageData(node.width, node.height)}
        }
        // WebOptics encodes pressure as negative diffusion for tab lenses.
        const lift = sigma < 0 ? -sigma : 0
        const rail = lift ? tiles[n / stride - 1] : null
        const key = [version, x + shift, y, tw, th, radius, depth, sigma, scale, rail?.key].join(',')
        const relight = tile.key === key
        if (!relight || tile.lightX !== spot?.x || tile.lightY !== spot?.y) {
          const ring = shade(tile.rgba, image.read(sigma), image, x + shift, y, tw, th,
            radius, depth, scale, lens, dark, spot, relight, scene !== 'launcher', rail, lift)
          // WebKit shadows can sample beyond the drawImage source crop.
          // Clear a larger previous pose before reusing its backing store.
          if (tile.w > tw || tile.h > th) tile.output.clearRect(0, 0, tile.node.width, tile.node.height)
          if (ring) {
            const {side, cap} = ring
            tile.output.putImageData(tile.rgba, 0, 0, 0, 0, tw, cap)
            tile.output.putImageData(tile.rgba, 0, 0, 0, th - cap, tw, cap)
            tile.output.putImageData(tile.rgba, 0, 0, 0, cap, side, th - 2 * cap)
            tile.output.putImageData(tile.rgba, 0, 0, tw - side, cap, side, th - 2 * cap)
          } else {
            tile.output.putImageData(tile.rgba, 0, 0, 0, 0, tw, th)
          }
          tile.lightX = spot?.x
          tile.lightY = spot?.y
          tile.x = x + shift
          tile.y = y
          tile.w = tw
          tile.h = th
          tile.key = key
        }
        ctx.globalAlpha = alpha
        // A canvas crops the blur at its own boundary. Leave room for the
        // penumbra on snug picker hosts so there is no straight cutoff line.
        const space = Math.max(0, Math.min(x, y, w - x - tw, h - y - th))
        const blur = shadow ? Math.min(12, th * .10, space * .54) : 0
        ctx.shadowColor = 'rgba(0,8,35,' + shadow * .46 * Math.min(1, space / 15) + ')'
        ctx.shadowBlur = blur
        ctx.shadowOffsetY = Math.min(5, blur * .42)
        ctx.drawImage(tile.node, 0, 0, tw, th, x, y, tw, th)
        drawn = true
      }
      if (drawn) draws++
      visible(true)
      place()
    } catch (error) {
      // Cross-origin images can be displayed but must not be sampled. Keep
      // Rune's original coat and CSS wallpaper until a new backdrop arrives.
      unavailable = true
      image = null
      visible(false)
      if (error.name !== 'SecurityError') console.warn('LiquidDroid software glass unavailable', error.name)
    }
  }
  function pointFor(x, y, w, h, scale) {
    if (!pointer || !follow) return null
    const px = pointer.x * scale - x, py = pointer.y * scale - y
    const reach = 135 * scale
    if (px < -reach || py < -reach || px > w + reach || py > h + reach) return null
    return {x: px, y: py}
  }
  function request() {
    if (!closed && !frame) frame = requestAnimationFrame(paint)
  }
  function light(e) {
    if (!follow) return
    const exit = e.type === 'pointerleave' || e.type === 'pointercancel' ||
      (e.type === 'pointerup' && e.pointerType === 'touch')
    pointer = exit ? null : {x: e.offsetX, y: e.offsetY}
    request()
  }
  const events = ['pointermove', 'pointerdown', 'pointerleave', 'pointerup', 'pointercancel']
  events.forEach(type => canvas.addEventListener(type, light, {passive: true}))
  const resize = new ResizeObserver(([entry]) => {
    width = entry.contentRect.width
    height = entry.contentRect.height
    image = null
    version++
    wallpaper()
    if (active) place()
    request()
  })
  resize.observe(canvas)
  window.addEventListener('resize', place)
  window.addEventListener('scroll', place, {capture: true, passive: true})
  // Start transparent. Chromium can retain an opaque compositing layer
  // when the canvas background is cleared in the first frame.
  style.backgroundColor = 'transparent'
  style.backgroundRepeat = 'no-repeat'
  return {
    set(next) {
      photo?.release()
      photo = next
      style.backgroundImage = host.style.backgroundImage = 'url(' + JSON.stringify(next.url) + ')'
      unavailable = false
      image = null
      version++
      wallpaper()
      request()
    },
    configure(values, config, track, id) {
      const next = parameters(values)
      const changed = !lens || dark !== config[0] || opaque !== config[1] || track !== follow ||
        scene !== id || next.some((n, i) => n !== lens[i])
      if (!changed) return
      if (scene && scene !== id) panes = []
      scene = id
      lens = next
      dark = config[0]
      opaque = config[1]
      follow = track
      if (!follow) pointer = null
      version++
      request()
    },
    layout(next, amount = 0) {
      if (closed || next.length % stride) return
      if (dim !== amount) {
        dim = amount
        style.backgroundColor = dim ? 'rgba(0,0,0,' + dim + ')' : 'transparent'
        // Darken cross-origin CSS wallpaper too, without reading its pixels.
        style.backgroundBlendMode = dim ? 'multiply' : 'normal'
      }
      if (next.length === panes.length &&
          next.every((n, i) => Math.abs(n - panes[i]) < .01)) return
      panes = Float32Array.from(next)
      // Rune reports the current drawn geometry during its own frame. Don't
      // defer that update to a second frame or create an independent loop.
      cancelAnimationFrame(frame)
      paint()
    },
    get draws() { return draws },
    get updates() { return updates },
    pan(next) {
      if (pan === next) return
      pan = next
      wallpaper()
      if (photo && width && height) updates++
      request()
    },
    close() {
      if (closed) return
      closed = true
      resize.disconnect()
      movement?.disconnect()
      clipped.disconnect()
      window.removeEventListener('resize', place)
      window.removeEventListener('scroll', place, true)
      cancelAnimationFrame(frame)
      events.forEach(type => canvas.removeEventListener(type, light))
      host.remove()
      photo?.release()
      image = photo = null
      tiles.length = 0
      for (const [name, value, priority] of saved) style.setProperty(name, value, priority)
    },
  }
}
