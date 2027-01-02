import {createPalette} from './spectrum.js'
import {finishSurface,geometry,illuminate} from './surface-light.js'

const samples = new WeakMap()

// Give an exposed Rune rail and its lens the same optical path as a glass
// surface on the DOM. Keep the transmitted (ungraded) rail for the moving
// lens. The alpha edge, incident field and projection stay in one space.
function railLight(tile, image, x, y, w, h, radius, scale, optics, dark, point, rail, lift, gap, pose) {
  const [refraction, frost, red, green, blue, density, depth, zoom, dispersion, shine,
    angle, shadow, saturation, brightness, , merge, automatic] = optics
  const tintOpacity = automatic ?? density
  // Limit only the raised lens. The underlying glass and the original
  // foreground remain at presentation density throughout the gesture.
  const native = scale
  const raised = lift > .01
  const ratio = raised ? Math.max(1, native / 1.36) : 1
  const focus = Math.min(1, Math.min(w, h) / scale / 140)
  const blur = frost * (.024 + focus*focus*(.25 + .7*focus*focus)) * (.25 + tintOpacity)
  const data = image.read(rail ? 0 : blur)
  let source = samples.get(data)
  if (!source) {
    const detail = image.read(0)
    source = {width:image.w, height:image.h, data, detail:detail === data ? null : detail}
    samples.set(data, source)
  }
  const left = rail ? x - rail.x + (w - rail.w) / 2 : 0
  const top = rail ? y - rail.y + (h - rail.h) / 2 : 0
  const dx = point ? clamp(2 * point.x/w - 1, -1, 1) : 0
  const dy = point ? clamp(2 * point.y/h - 1, -1, 1) : 0
  source.offsetX = x + (w - image.w) / 2 - left
  source.offsetY = y + (h - image.h) / 2 - top
  const settings = {navigation:true, dark, refraction, frost, depth, zoom, dispersion, shine,
    lightAngle:angle*180/Math.PI, shadow, saturation, brightness, tintOpacity,
    followPointer:!!point, merge:gap == null ? 0 : clamp(merge, 0, 16)}
  scale /= ratio
  w = Math.max(2, Math.round(w / ratio))
  h = Math.max(2, Math.round(h / ratio))
  if (rail) radius = h / (2 * scale)
  const key = [w, h, scale, radius, refraction, depth, zoom, !!rail, raised, gap, settings.merge].join()
  let region
  if (pose) {
    // During a pull only the joint changes shape. Map the circular
    // button back into the settled texture so its center and size stay
    // fixed on screen as the rest of the rail stretches underneath.
    const [bar, button] = tile.field.pieces
    const sx = scale*w/pose.width, sy = scale*h/pose.height
    const bw = 58*sx, bh = 58*sy, end = w-bw-pose.gap*sx
    if (Math.max(Math.abs(bar.w-end),Math.abs(bw-button.w),Math.abs(bh-button.h)) < .2) return
    // Include both old and new caps, the support of the smooth union and
    // the stencil for its gradient. A retreat has to erase the old bridge.
    const start = Math.floor(Math.min(bar.w,end) - Math.max(bar.r,2*settings.merge*scale) - 3)
    region = {left:Math.max(0,start), right:w, top:0, bottom:h}
    bar.w = end
    Object.assign(button, {x:w-bw, y:(h-bh)/2, w:bw, h:bh, r:Math.min(bw,bh)/2})
    tile.field = geometry(w, h, scale, [bar,button], settings, null, null, tile.field, region)
    tile.geometryKey = null
  } else if (tile.geometryKey !== key) {
    // One distance field gives both pieces a continuous normal and a
    // single shadow at the join. Neither layout nor hit testing moves.
    const bar = {x:0, y:0, w, h, r:radius*scale, color:[241,248,255], alpha:0}
    const pieces = [bar]
    if (gap != null) {
      const d = 58 * scale
      bar.w -= d + gap * scale
      pieces.push({...bar, x:w-d, y:(h-d)/2, w:d, h:d, r:d/2})
    }
    const rays = !rail ? settings : raised
      ? {...settings, zoom:Math.max(1+.07*Math.min(1,refraction), zoom), refraction:refraction*.38}
      : {...settings, zoom:1, refraction:0}
    tile.field = geometry(w, h, scale, pieces, rays, null, null, tile.field)
    tile.plate = tile.output.createImageData(w, h)
    tile.geometryKey = key
  }
  if (!rail && !region) {
    const [bar, button] = tile.field.pieces
    if (automatic == null) {
      bar.color = [red*255, green*255, blue*255]
      bar.alpha = density * .47
      bar.reflection = bar.color.map(c => c * bar.alpha)
      bar.sky = bar.scatter = bar.diffusion = 0
    } else {
      const ink = finishSurface(source, bar, w, h, settings, dark)
      if (ink !== dark) {
        // Keep authored type readable on photographs of the opposite polarity.
        finishSurface(null, bar, w, h, settings, dark)
        bar.alpha = Math.min(.93, tintOpacity * (dark ? .96 : 1.08))
        bar.reflection = bar.color.map(c => c * bar.alpha)
      } else if (dark) {
        // A narrow rail reflects more of the sky than a full-height panel.
        bar.sky += .235 * tintOpacity * clamp(1 - bar.level/174, 0, 1)
      }
    }
    if (button) {
      const {color, alpha, reflection, sky, scatter, diffusion} = bar
      Object.assign(button, {color, alpha, reflection, sky, scatter, diffusion})
    }
  }
  illuminate(tile.field, source, tile.plate, settings, dx, dy, lift, false,
    left, top, rail?.plate, region, ratio)
  // Apply the color response once, after the second refraction.
  const raw = tile.plate.data, out = tile.rgba.data
  // The resting selection absorbs light without painting over the
  // local hue. Fade that contrast away as the finger lifts the lens.
  const rest = rail ? 1 - lift : 0
  const exposure = brightness * (1 + lift * (dark ? .168 : .072))
  const strength = exposure * (1 + rest*.19)
  const loss = rest * (dark ? 42 : 63)
  const start = region?.left ?? 0
  for (let row = 0; row < h; row++) {
    let j = (row * tile.rgba.width + start) * 4
    for (let i = (row*w+start)*4, end = (row+1)*w*4; i < end; i+=4, j+=4) {
      const luma = raw[i]*.213 + raw[i+1]*.715 + raw[i+2]*.072
      const gray = luma * (1 - saturation)
      const level = luma * strength - loss
      const guard = rest * (dark ? Math.min(0,109-level) : Math.max(0,128-level))
      out[j] = (gray + raw[i]*saturation) * strength - loss + guard
      out[j+1] = (gray + raw[i+1]*saturation) * strength - loss + guard
      out[j+2] = (gray + raw[i+2]*saturation) * strength - loss + guard
      out[j+3] = raw[i+3]
    }
  }
  if (region) tile.output.putImageData(tile.rgba, 0, 0, start, 0, w-start, h)
}

// Browser fallback for transparent Rune canvases. Only the decoded wallpaper
// is sampled. Rune owns geometry, hit testing and IME.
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
  const r = Math.min(n - 1, Math.floor(radius))
  const edge = Math.min(n - 1 - r, radius - r), inv = 1 / ((r+edge) * 2 + 1)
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
      const before = Math.max(first, i - r * step), after = Math.min(last, i + (r + 1) * step)
      if (edge) {
        const prior = Math.max(first, before-step)
        dst[i] = (red + (src[prior]+src[after])*edge) * inv
        dst[i+1] = (green + (src[prior+1]+src[after+1])*edge) * inv
        dst[i+2] = (blue + (src[prior+2]+src[after+2])*edge) * inv
      } else {
        dst[i] = red * inv
        dst[i + 1] = green * inv
        dst[i + 2] = blue * inv
      }
      red += src[after] - src[before]
      green += src[after + 1] - src[before + 1]
      blue += src[after + 2] - src[before + 2]
    }
  }
}

// Average every source texel. A single large drawImage reduction can
// preserve a high-frequency pattern as bands, even at "high" quality.
function half({data, w, h, pad=0}) {
  const width = Math.ceil((w-2*pad)/2)+2, height = Math.ceil((h-2*pad)/2)+2
  const pixels = new Uint8ClampedArray(width*height*4)
  // Preserve one sample of the true boundary for boxPass to repeat. The
  // first downsampled block can be very different from the edge texel.
  for (let y=0, p=0; y<height; y++) {
    const top = clamp((y-1)*2+pad,0,h-1)
    const dy = y>0 && top+1<h-pad ? w*4 : 0
    for (let x=0; x<width; x++, p+=4) {
      const left = clamp((x-1)*2+pad,0,w-1)
      const i = (top*w+left)*4, j = x>0 && left+1<w-pad ? i+4 : i
      for (let c=0; c<3; c++) {
        pixels[p+c] = (data[i+c]+data[j+c]+data[i+dy+c]+data[j+dy+c])*.25
      }
      pixels[p+3] = 255
    }
  }
  return {data:pixels, w:width, h:height, pad:1}
}

// For wide frost use the level that still fits about two samples
// either side of the ray. Preserve the requested radius in screen space.
function wideBlur(levels, radius) {
  const scale = radius < 9 ? 2 : radius < 19 ? 4 : 8
  for (let step=2; step<=scale; step*=2) {
    levels[step] ??= half(levels[step/2])
  }
  const {data, w, h} = levels[scale]
  const r = (radius+.5)/scale - .5
  const row = new Uint8ClampedArray(data.length)
  const image = new ImageData(w, h)
  boxPass(data, row, w, h, r, false)
  boxPass(row, image.data, w, h, r, true)
  const words = new Uint32Array(image.data.buffer)
  for (let i=w; i<words.length-w; i+=w) {
    words[i] = words[i+1]
    words[i+w-1] = words[i+w-2]
  }
  words.copyWithin(0, w, w*2)
  words.copyWithin(-w, -2*w, -w)
  boxPass(image.data, row, w, h, r, false)
  boxPass(row, image.data, w, h, r, true)
  for (let i=3; i<data.length; i+=4) image.data[i] = 255
  const tile = backing(w, h)
  tile.getContext('2d').putImageData(image, 0, 0)
  const {w:width, h:height} = levels[1]
  const full = backing(width, height)
  const out = full.getContext('2d', {willReadFrequently:true})
  out.drawImage(tile, 1, 1, w-2, h-2, 0, 0, (w-2)*scale, (h-2)*scale)
  const pixels = out.getImageData(0, 0, width, height).data
  tile.width = full.width = 0
  return pixels
}

// Match Studio::view's centered crop and overscan for each scene. Keep
// blur levels in wallpaper coordinates, so changing the pan doesn't decode,
// blur, read back, or resample the source again.
function backdrop(photo, width, height, scale, overscan) {
  const w = Math.ceil((width + Math.round(width * overscan)) * scale)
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
  const pyramid = {1:{w,h,data:source}}
  const levels = new Map()
  let row
  return {
    w, h,
    read(sigma) {
      const radius = Math.round(clamp(sigma, 0, 40) * scale * 2) / 2
      if (levels.has(radius)) return levels.get(radius)
      if (radius < .5) return source
      const r = Math.max(1, Math.round(radius * 1.22 - .5))
      let pixels
      if (r >= 4) {
        pixels = wideBlur(pyramid, r)
      } else {
        pixels = new Uint8ClampedArray(source.length)
        row ??= new Uint8ClampedArray(source.length)
        boxPass(source, row, w, h, r, false)
        boxPass(row, pixels, w, h, r, true)
        if (radius > 1.25) {
          boxPass(pixels, row, w, h, r, false)
          boxPass(row, pixels, w, h, r, true)
        }
        // The decoded wallpaper was flattened onto an opaque backing.
        // boxPass only processes RGB. Keep coverage for nested optics.
        for (let i=3; i<pixels.length; i+=4) pixels[i]=255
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
function shade(tile, src, image, x0, y0, w, h, radius, depth, scale, optics, dark, point, relight, control, rail, lift, dim = 0) {
  const [power, frost, red, green, blue, amount, bevel, zoom, split, shine, angle, shadow, sat, gain] = optics
  const panel = depth < 0
  const raised = rail?.coated && lift > 0
  depth = Math.abs(depth)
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
  const hasFace = 2 * side < w && 2 * cap < h
  const ring = relight && hasFace
  const cutX = halfW - r, cutY = halfH - r
  const lx = Math.cos(angle - 2.09), ly = Math.sin(angle - 2.09)
  const film = amount * .26
  const inv = 1 / (lift ? Math.max(1.07, zoom) : zoom)
  const minX = lift ? 0 : Math.max(0, x0), maxX = lift ? sw - 1 : Math.min(sw - 1, x0 + w - 1)
  const minY = lift ? 0 : Math.max(0, y0), maxY = lift ? sh - 1 : Math.min(sh - 1, y0 + h - 1)
  // At unit zoom the interior of a moving pane samples one contiguous
  // span per row. Skip the normal, ray rounding and clamps in that span.
  // The rim and any lens looking through another tile still trace rays.
  const scan = hasFace && control && !rail && inv === 1 && x0+side >= 0 && x0+w-side <= sw
  const redFilm = 255*red*film, greenFilm = 255*green*film, blueFilm = 255*blue*film
  const body = dark ? .08 + .35*depth : 0
  // A negative depth delegates the foreground coat from WebOptics to the
  // cached tile. Match the four color stops in WebOptics::coat per scanline.
  const veil = Math.min(.90, (.064 + .36 * depth + frost * .008 + amount * .21) * ((optics[16] ?? .7) / .7))
  const cr = amount ? 255*red : dark ? 16 : 248
  const cg = amount ? 255*green : dark ? 33 : 251
  const cb = amount ? 255*blue : dark ? 57 : 255
  for (let y = 0; y < h; y++) {
    const dy = y + .5 - halfH, ey = Math.abs(dy) - cutY
    const baseY = y0 + halfH + dy * inv - .5
    const falloff = 1 - (y + .5) / h
    const mist = (.018 + .046 * power + .10 * falloff * falloff) * (1 - depth * .36)
    const sky = Math.max(0,(falloff-.79)/.21)
    const foot = Math.min(falloff/.13, (.79-falloff)/.66)
    const coat = panel ? Math.max(0,veil + .07*sky - .06*Math.max(0,foot)) : 0
    const reflect = coat * sky * .56
    // When the entire rail is already in the sample the lens needs
    // only its front reflection. Leave the two folded edges transparent.
    const face = raised ? (dark ? .055 : .085) * clamp((Math.min(falloff, 1 - falloff) - .055) / .115, 0, 1) : 0
    const density = raised ? (dark ? .32 : .14)*(1-lift) : 0
    const rr = cr*coat + ((dark ? 89 : 255)-cr)*reflect + face*(dark ? 129 : 255) + density*(dark ? 5 : 89)
    const gg = cg*coat + ((dark ? 120 : 255)-cg)*reflect + face*(dark ? 186 : 255) + density*(dark ? 8 : 46)
    const bb = cb*coat + ((dark ? 153 : 255)-cb)*reflect + face*255 + density*(dark ? 35 : 18)
    // The photo is behind the dimmer. The reflected light, surface
    // color and text are in front of it.
    const through = (1-coat-face-density) * (1-dim)
    const skip = (ring || scan) && y >= cap && y < h - cap
    if (skip && !ring) {
      const mul = (1-mist)*gain*(1-film)*through
      const slope = mul*sat, grayGain = mul*(1-sat), light = (1-film)*mist*255*through
      let j = (clamp(y0+y, minY, maxY)*sw + x0+side)*4
      const end = (y*pitch + w-side)*4
      for (let i = (y*pitch + side)*4; i < end; i += 4, j += 4) {
        const a = src[j], b = src[j+1], c = src[j+2]
        const gray = a*.213 + b*.715 + c*.072
        const k = 1-body*Math.max(0,gray/255-.45)
        const add = gray*grayGain + light
        dst[i] = k*(a*slope + add + redFilm*through) + rr
        dst[i+1] = k*(b*slope + add + greenFilm*through) + gg
        dst[i+2] = k*(c*slope + add + blueFilm*through) + bb
        dst[i+3] = 255
      }
    }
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
            const glint = (.032 + .42 * spec * key) * focus
            const depthLight = (.024 + .083 * spec * key) * rim + lip * .066 * Math.max(-light, 0)
            reflection = Math.min(.87, shine * (glint + depthLight + rim * touch * .36))
          }
          shade = lip * (.08 + power * .1) * (1 - spec)
          let bend = (control ? .24*u*u + .62*lip : lip) * travel + lip * touch * scale
          dispersion = lip * 4.5 * scale * split
          if (lift) {
            const slope = Math.sqrt(lip), vertical = ny * ny
            const fold = lift * Math.min(26 * scale, short * .86) * slope * (.3 + .7 * vertical)
            const inward = .2 * Math.min(lipWidth * 1.56, short * 1.12) * (.18 * u * u + .82 * lip)
            bend = clamp((inward - fold) * power, -16 * scale, 16 * scale)
            dispersion = lip * (1.8 * lift + 4.5 * split) * power * scale
            const band = clamp((slope - .32 - .06 * vertical) * 8, 0, 1) * clamp((1 - slope) * 4, 0, 1)
            shade = Math.min(.63, band * lift * (.16+.84*vertical) * shadow * (raised ? dark ? .91 : .57 : 1.04))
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
      // The panel coat follows the curved edge while transmitting its glint.
      const contrast = dark ? 1 - (.08 + .35 * depth) * Math.max(0, gray / 255 - .45) : 1
      const k = (1 - reflection) * (1 - shade) * contrast
      const mul = k * (1 - mist) * gain * (1 - film)
      const add = k * (1 - film) * mist * 255 + reflection * 255 + gray * mul * (1 - sat)
      const glint = panel ? reflection*coat*46 : 0
      dst[i] = (a * mul * sat + add + k * redFilm)*through + rr + glint
      dst[i + 1] = (b * mul * sat + add + k * greenFilm)*through + gg + glint
      dst[i + 2] = (c * mul * sat + add + k * blueFilm)*through + bb + glint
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

export function createLayer(canvas, onSampleable, projectContent) {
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
  let width = canvas.clientWidth, height = canvas.clientHeight, pan = .5, overscan = .15, travel = 0
  let photo, image, frame = 0, closed = false, unavailable = false
  let panes = [], lens, follow = false, pointer = null, dark, opaque, scene, projection
  let version = 0, active = false, draws = 0, updates = 0
  let movement, hostWidth, hostHeight, palette, paletteError = false

  // The transparent Rune canvas sits above the optical backing. Let the
  // browser composite the dimmer below the text and above both kinds of
  // wallpaper without rasterizing a full-screen rectangle in Wasm.
  let dim = 0, sampleable = false, behind = false
  function sampling(ok) {
    if (paletteError || ok === sampleable) return
    sampleable = ok
    onSampleable?.(ok)
  }
  function dimmer(amount) {
    // The active panel stays in front of its dimmer. When the wallpaper
    // cannot be sampled, multiply it in CSS beneath the Rune foreground.
    const next = active && !!amount && panes.some((n,i)=>i%stride===5 && n<0)
    if (dim === amount && next === behind) return
    const shade = amount ? 'rgba(0,0,0,' + amount + ')' : 'transparent'
    pixels.style.backgroundColor = next ? shade : 'transparent'
    style.backgroundColor = next ? 'transparent' : shade
    style.backgroundBlendMode = !next && amount ? 'multiply' : 'normal'
    dim = amount
    behind = next
  }
  function wallpaper() {
    if (!photo) return
    const extra = Math.round(width * overscan)
    const size = Math.max(width + extra, height * photo.ratio) + 'px auto'
    const x = 'calc(50% + ' + extra * (.5 - clamp(pan + travel, 0, 1)) + 'px) center'
    style.backgroundPosition = host.style.backgroundPosition = x
    host.style.backgroundSize = size
    style.backgroundSize = active ? '0 0' : size
  }
  function visible(on) {
    if (!on) projection?.clear()
    if (on === active) return
    active = on
    dimmer(dim)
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
    watchPosition(box)
    if (Math.abs(dx) > .1) host.style.left = parseFloat(host.style.left) + dx + 'px'
    if (Math.abs(dy) > .1) host.style.top = parseFloat(host.style.top) + dy + 'px'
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
    // Preserve a two-sample highlight on short, exposed navigation rails.
    // Full pages, the Launcher and larger hosts retain their existing caps.
    const rail = scene === 'dock' || scene === 'tab-host'
    const scale = Math.min(window.devicePixelRatio || 1, scene === 'launcher' ? 1.2 : rail ? 2 : 1.6,
      Math.sqrt((rail ? 620_000 : 560_000) / (width * height)), 3584 / Math.max(width, height))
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
      image ??= backdrop(photo, width, height, scale, overscan)
      const shift = Math.round((image.w - w) * clamp(pan + travel, 0, 1))
      const shadow = lens[11]
      let drawn = false, panel, presented, projected = false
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
        const paired = depth === -1.4375
        const bar = Math.abs(depth + .68) < .001
        // During a press the rail only stretches a few percent. Project
        // its settled transmission with the same transform as the labels.
        // Pair contours, moving light and scrolling sources stay live.
        const stretch = (bar || paired) && !follow && !dim && tile?.plate && tile.depth === depth &&
          tile.version === version && tile.shift === shift && panes[n+stride+6] < -.01 &&
          Math.abs(tile.w - tw) <= tw*.08 && Math.abs(tile.h - th) <= th*.08
        if (stretch && paired) {
          railLight(tile, image, tile.x, tile.y, tile.w, tile.h, tile.h/(2*scale), scale,
            lens, dark, null, null, 0, sigma, {width:tw, height:th, gap:sigma})
        }
        // Poses that stretch by a few points reuse their backing stores.
        // A shrinking panel shouldn't retain its full-screen allocation.
        if (!stretch && (!tile || tile.node.width < tw || tile.node.height < th ||
            tile.node.width * tile.node.height > 5 * Math.max(256, tw * th))) {
          const node = backing(Math.ceil(tw / 16) * 16, Math.ceil(th / 16) * 16)
          const output = node.getContext('2d')
          tile = tiles[n / stride] = {node, output, rgba: output.createImageData(node.width, node.height)}
        }
        // WebOptics encodes pressure as negative diffusion for tab lenses.
        const lift = sigma < 0 ? -sigma : 0
        const rail = lift ? presented : null
        // Rune draws the labels at native density on a transparent canvas.
        // Project that live foreground without reading or copying its pixels.
        if (lift > .01 && projectContent && scene !== 'launcher' && lens[0] && canvas.parentElement) {
          projection ??= projectContent(canvas,canvas.parentElement,true)
          const width = panes[n+2], height = panes[n+3]
          projection.draw(canvas,{x:0,y:0},panes[n]+width/2,panes[n+1]+height/2,
            width,height,1,1,lift*Math.min(1,lens[0]))
          projected = true
        }
        const shadeBehind = depth < 0 ? dim : 0
        const key = [version, x + shift, y, tw, th, radius, depth, sigma, scale, shadeBehind, rail?.key].join(',')
        const relight = tile.key === key && (!paired || tile.geometryKey != null)
        if (!stretch && (!relight || tile.lightX !== spot?.x || tile.lightY !== spot?.y)) {
          const exposed = paired || (!shadeBehind && (lift ? rail?.plate : bar))
          let ring
          if (exposed) {
            railLight(tile, image, x+shift, y, tw, th, radius, scale, lens, dark,
              spot, rail, lift, paired ? sigma : null)
          } else {
            tile.plate = tile.field = tile.geometryKey = null
            ring=shade(tile.rgba, image.read(sigma), image, x + shift, y, tw, th,
              radius, depth, scale, lens, dark, spot, relight, scene !== 'launcher', rail, lift, shadeBehind)
          }
          // WebKit shadows can sample beyond the drawImage source crop.
          // Clear a larger previous pose before reusing its backing store.
          const sw = tile.plate?.width ?? tw, sh = tile.plate?.height ?? th
          if (tile.sw > sw || tile.sh > sh) tile.output.clearRect(0, 0, tile.node.width, tile.node.height)
          if (ring) {
            const {side, cap} = ring
            tile.output.putImageData(tile.rgba, 0, 0, 0, 0, tw, cap)
            tile.output.putImageData(tile.rgba, 0, 0, 0, th - cap, tw, cap)
            tile.output.putImageData(tile.rgba, 0, 0, 0, cap, side, th - 2 * cap)
            tile.output.putImageData(tile.rgba, 0, 0, tw - side, cap, side, th - 2 * cap)
          } else {
            tile.output.putImageData(tile.rgba, 0, 0, 0, 0, sw, sh)
          }
          tile.sw = sw
          tile.sh = sh
          tile.version = version
          tile.depth = depth
          tile.shift = shift
          tile.lightX = spot?.x
          tile.lightY = spot?.y
          tile.x = x + shift
          tile.y = y
          tile.w = tw
          tile.h = th
          tile.coated = depth < 0
          tile.key = key
        }
        // A small child such as the picker's segmented control already
        // sits over a coated pane. Transmit part of its parent's color.
        const nested = panel && !lift && depth >= 0 && x >= panel.x && y >= panel.y &&
          x + tw <= panel.right && y + th <= panel.bottom
        ctx.globalAlpha = nested ? alpha*.46 : alpha
        if (depth < 0) panel = {x,y,right:x+tw,bottom:y+th}
        // A canvas crops the blur at its own boundary. Leave room for the
        // penumbra on snug picker hosts so there is no straight cutoff line.
        const space = Math.max(0, Math.min(x, y, w - x - tw, h - y - th))
        const contact = bar || paired
        const raised = lift && rail?.plate
        const blur = shadow ? Math.min(12, th * (contact ? .035 : .10), space * .54) : 0
        const opacity = shadow * (contact ? .08+.32*shadow*shadow : raised ? .29*lift : .46)
        ctx.shadowColor = 'rgba(0,8,35,' + opacity * Math.min(1, space / 15) + ')'
        ctx.shadowBlur = blur
        ctx.shadowOffsetY = Math.min(5, blur * (contact ? .12 : .42))
        ctx.drawImage(tile.node, 0, 0, tile.sw, tile.sh, x, y, tw, th)
        presented = stretch ? {key, x:x+shift, y, w:tw, h:th, coated:true, plate:{
          width:tile.w, height:tile.h, data:tile.plate.data, scaleX:tile.w/tw, scaleY:tile.h/th
        }} : tile
        drawn = true
      }
      if (!projected) projection?.clear()
      if (drawn) {
        draws++
        sampling(true)
      }
      visible(true)
      // Moving a panel inside the canvas does not move the canvas. Resize,
      // scroll and intersection observers handle changes to the host box.
      if (!movement || host.parentNode !== canvas.parentNode) place()
    } catch (error) {
      // Cross-origin images can be displayed but must not be sampled. Keep
      // Rune's original coat and CSS wallpaper until a new backdrop arrives.
      unavailable = true
      sampling(false)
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
    configure(values, config, track, id, moving = false, auto) {
      const extent = moving ? .4 : .15
      if (overscan !== extent) {
        overscan = extent
        travel = 0
        image = null
        version++
        wallpaper()
        request()
      }
      const next = parameters(values)
      next[16] = auto == null ? null : clamp(auto, 0, 1)
      const changed = !lens || dark !== config[0] || opaque !== config[1] || track !== follow ||
        scene !== id || next.some((n, i) => n !== lens[i])
      if (!changed) return
      if (scene && scene !== id) {
        panes = []
        palette?.remove()
        palette = null
      }
      scene = id
      lens = next
      dark = config[0]
      opaque = config[1]
      follow = track
      if (!follow) pointer = null
      version++
      request()
    },
    layout(next, amount = 0, shift = 0) {
      if (closed || next.length % stride) return
      if (travel === shift && next.length === panes.length &&
          next.every((n, i) => Math.abs(n - panes[i]) < .01)) {
        dimmer(amount)
        return
      }
      if (travel !== shift) {
        travel = shift
        wallpaper()
        updates++
      }
      panes = Float32Array.from(next)
      dimmer(amount)
      // Rune reports the current drawn geometry during its own frame. Don't
      // defer that update to a second frame or create an independent loop.
      cancelAnimationFrame(frame)
      paint()
    },
    palette(data, pixels) {
      if (closed || paletteError) return
      if (!data.length || !active) {
        palette?.remove()
        palette = null
        return
      }
      try {
        palette ??= createPalette(host.shadowRoot, pixels)
        palette.update(data)
      } catch {
        // If a browser denies Canvas access, restore the full Rune controls
        // on the next commit. Never leave a transparent slider or field.
        palette?.remove()
        palette = null
        sampling(false)
        paletteError = true
      }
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
      projection?.destroy()
      host.remove()
      photo?.release()
      image = photo = null
      tiles.length = 0
      for (const [name, value, priority] of saved) style.setProperty(name, value, priority)
    },
  }
}
