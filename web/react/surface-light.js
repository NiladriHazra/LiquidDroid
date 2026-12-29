// Distances, light transport and edge highlights in device pixels. Keep the
// coordinates separate from the wallpaper so a pan can reuse the lens.
const clamp = (x, a, b) => Math.min(b, Math.max(a, x))
const unit = x => clamp(x, 0, 1)
const sq = n => n*n

// Approximate the distance to the outline of a supplied SVG or PNG, including
// holes. The two sweeps propagate both axial and diagonal edge distance.
function outline(image, width, height, doc) {
  const input = doc.createElement('canvas')
  input.width = width
  input.height = height
  const ctx = input.getContext('2d', { willReadFrequently: true })
  const ratio = Math.min(width / image.naturalWidth, height / image.naturalHeight)
  const w = image.naturalWidth * ratio, h = image.naturalHeight * ratio
  ctx.drawImage(image, (width - w) / 2, (height - h) / 2, w, h)
  const alpha = ctx.getImageData(0, 0, width, height).data
  const dist = new Float32Array(width * height)
  for (let i = 0; i < dist.length; i++) {
    const x = i % width, y = Math.floor(i / width)
    dist[i] = alpha[4*i+3] < 128 ? 0 : Math.min(x+1, y+1, width-x, height-y)
  }
  for (const step of [1, -1]) {
    const row = width * step
    for (let n = 0; n < dist.length; n++) {
      const i = step === 1 ? n : dist.length - 1 - n
      if (dist[i] <= 1) continue
      dist[i] = Math.min(dist[i], dist[i-step] + 1, dist[i-row] + 1,
        dist[i-row-step] + Math.SQRT2, dist[i-row+step] + Math.SQRT2)
    }
  }
  for (let i = 0; i < dist.length; i++) {
    const coverage = alpha[4*i+3] / 255
    dist[i] = dist[i] ? dist[i] + coverage - 1.5 : coverage - .5
  }
  return dist
}

function shapeField(width, height, pieces, blend, buffers) {
  const distances = (buffers?.distances ?? new Float32Array(width * height)).fill(-1e6)
  const owner = buffers?.owner ?? new Uint16Array(width * height)
  // The rounded union has a compact support. With k = 2 * merge the
  // midpoint of a straight gap reaches the surface at exactly merge pixels.
  const k = 2 * blend
  for (const [index, p] of pieces.entries()) {
    const r = Math.min(p.r, p.w / 2, p.h / 2)
    const left = Math.max(0, Math.floor(p.x-k-2))
    const right = Math.min(width, Math.ceil(p.x+p.w+k+2))
    const top = Math.max(0, Math.floor(p.y-k-2))
    const end = Math.min(height, Math.ceil(p.y+p.h+k+2))
    for (let row = top; row < end; row++) {
      const b = Math.abs(row + .5 - p.y - p.h/2) - p.h/2 + r
      const by = sq(Math.max(0,b))
      for (let col = left, i = row*width + left; col < right; col++, i++) {
        const a = Math.abs(col + .5 - p.x - p.w/2) - p.w/2 + r
        const d = r - Math.min(0, Math.max(a,b)) - Math.sqrt(sq(Math.max(0,a))+by)
        const old = distances[i]
        if (d > old) owner[i] = index
        const overlap = k - Math.abs(d-old)
        distances[i] = Math.max(d, old) + (overlap > 0 ? overlap*overlap/(4*k) : 0)
      }
    }
  }
  return { distances, owner }
}

export function geometry(w, h, scale, pieces, settings, shape, doc, previous) {
  // A pressed group changes its outline, but keeps the same backing store.
  // Reuse the large typed arrays across consecutive spring frames.
  const buffers = previous?.distances.length === w*h ? previous : null
  const { distances, owner } = shape
    ? { distances: outline(shape, w, h, doc), owner: new Uint16Array(w*h) }
    : shapeField(w, h, pieces, settings.merge * scale, buffers)
  const rays = buffers?.rays ?? new Float32Array(w*h*7)
  // Alpha masks have rasterized stairs. Estimate their slope over a wider
  // footprint so their specular reflection has a continuous direction.
  const step = shape ? Math.max(2,Math.round(scale*2)) : 1
  for (let i = 0, j = 0; i < distances.length; i++, j += 7) {
    const edge = distances[i]
    if (edge <= -.5) continue
    const p = pieces[owner[i]], x = i % w, y = Math.floor(i/w)
    const gx = (x>=step ? distances[i-step] : edge-step) - (x+step<w ? distances[i+step] : edge-step)
    const gy = (y>=step ? distances[i-w*step] : edge-step) - (y+step<h ? distances[i+w*step] : edge-step)
    const inv = 1 / Math.max(.001, Math.sqrt(gx*gx+gy*gy))
    const nx = gx*inv, ny = gy*inv
    const depth = Math.min(settings.depth * scale, .43 * Math.min(p.w, p.h))
    const bevel = shape ? depth : Math.min(depth, Math.max(2*scale, p.r*1.05))
    const t = unit(1 - edge / Math.max(.001, bevel))
    // The normal of the rounded lip changes much faster at grazing incidence
    // than near its center. Preserve a clear face between the opposing lips.
    const curve = sq(t) / (1 + Math.sqrt(Math.max(0, 1 - sq(t))))
    const bend = settings.refraction * depth * (.13*t*t + .85*curve)
    const offsetX = x + .5 - (p.x + p.w/2)
    const offsetY = y + .5 - (p.y + p.h/2)
    rays[j]   = x + (1/settings.zoom - 1)*offsetX - nx*bend
    rays[j+1] = y + (1/settings.zoom - 1)*offsetY - ny*bend
    rays[j+2] = nx
    rays[j+3] = ny
    rays[j+4] = curve
    const at = edge / scale
    rays[j+5] = Math.max(0, 1 - Math.abs(at - .66) * 1.05)
    rays[j+6] = Math.exp(-Math.max(0, at) / 3.1)
  }
  return { owner, distances, rays, scale, pieces }
}

function sample(data, width, x, y, channel) {
  const left = Math.floor(x), top = Math.floor(y)
  const f = x - left, g = y - top
  const a = (top * width + left) * 4 + channel, b = a + width * 4
  return (data[a] * (1-f) + data[a+4] * f) * (1-g) +
    (data[b] * (1-f) + data[b+4] * f) * g
}

// Opaque photo and transparent CSS-backdrop paths share the exact same rim,
// shape coverage and pointer response. The native fallback samples no DOM.
export function illuminate(field, source, frame, settings, x, y, pressure, opaque, left = 0, top = 0) {
  const { scale, rays, distances, owner, pieces } = field
  const { width, height, data } = frame
  const angle = settings.lightAngle * Math.PI/180 + x*.63 - y*.28
  const lx = Math.sin(angle), ly = -Math.cos(angle)
  const shift = settings.refraction * Math.min(3.5, settings.depth*.14) * scale
  const split = settings.dispersion * scale * 5.2 / (1 + .08*settings.frost)
  const src = source?.data, w = source?.width, h = source?.height
  const ox = (w - width)/2 + left, oy = (h - height)/2 + top
  const focus = Math.min(1, settings.shine)
  const [px, py] = [(x+1)*.5*width, (y+1)*.5*height]
  for (let i=0, j=0, k=0; i<distances.length; i++, j+=7, k+=4) {
    const d = distances[i]
    if (d <= -.5) { data[k+3] = 0; continue }
    const piece = pieces[owner[i]]
    const nx = rays[j+2], ny = rays[j+3], curve = rays[j+4]
    const lip = rays[j+5], inner = rays[j+6]
    let highlight = 0, shade = 0
    if (inner > .001) {
      const incidence = nx*lx + ny*ly
      const gleam = sq(sq(incidence))
      const glow = (settings.followPointer && (x || y)) || pressure
        ? .42 / (1 + (sq(i%width-px) + sq(Math.floor(i/width)-py)) / sq(82*scale)) : 0
      highlight = unit(lip * (.17 + .66*gleam + glow) * focus +
        inner * (.038 + .125*gleam + .13*pressure + glow*.27)*settings.shine)
      shade = (.095 + .08*(1-gleam)) * inner * (1 - lip) * settings.shadow
    }
    const color = piece.color, tint = opaque ? 1 : piece.alpha
    let r = color[0], g = color[1], b = color[2], a = 1
    if (src && !opaque) {
      const offset = shift*(.15+.85*curve)
      const sx = clamp(ox+rays[j] + offset*x + (px-rays[j])*.024*pressure, 0, w-1.001)
      const sy = clamp(oy+rays[j+1] + offset*y + (py-rays[j+1])*.024*pressure, 0, h-1.001)
      const rx = split*curve*nx, ry = split*curve*ny
      r = sample(src,w,clamp(sx+rx,0,w-1.001),clamp(sy+ry,0,h-1.001),0)
      g = sample(src,w,sx,sy,1)
      b = sample(src,w,clamp(sx-rx,0,w-1.001),clamp(sy-ry,0,h-1.001),2)
      a = src[(Math.round(sy)*w+Math.round(sx))*4+3]/255
      // Leave the flat face unmodified for single-surface content. A very
      // cheap CSS coat applies its color after image reconstruction.
      if (pieces.length > 1 || piece.shaped) {
        r += (color[0]-r)*tint
        g += (color[1]-g)*tint
        b += (color[2]-b)*tint
      }
    } else if (!opaque) a = tint + highlight*(1-tint)
    const strength = (1-highlight)*(1-shade)
    data[k]   = r*strength + highlight*255
    data[k+1] = g*strength + highlight*255
    data[k+2] = b*strength + highlight*255
    data[k+3] = a * 255 * unit(d+.5)
  }
}

// One small central luminance probe per piece. Hysteresis prevents the text
// from switching polarity repeatedly as it moves across fine photo detail.
export function polarity(source, piece, w, h, previous, brightness = 1) {
  if (!source) return previous
  let sum = 0, squares = 0, weight = 0
  const dx = (source.width-w)/2, dy = (source.height-h)/2
  for (let v=1; v<6; v++) for (let u=1; u<10; u++) {
    const x = clamp(Math.floor(dx+piece.x+piece.w*u/10), 0, source.width-1)
    const y = clamp(Math.floor(dy+piece.y+piece.h*v/6), 0, source.height-1)
    const i = (y*source.width+x)*4, p = source.data
    if (!p[i+3]) continue
    const level = Math.min(255,(p[i]*.213 + p[i+1]*.715 + p[i+2]*.072)*brightness)
    sum += level
    squares += level*level
    weight++
  }
  if (!weight) return previous
  const mean = sum/weight
  // Mixed backgrounds need a denser coat than a uniform sky of equal
  // brightness. Use the same probes for both contrast and ink polarity.
  piece.variation = unit(Math.sqrt(Math.max(0,squares/weight-mean*mean))/88)
  return mean < (previous ? 149 : 131)
}

// DOM pixels remain in the compositor. Feed it the same ray offsets used by
// the photo path, encoded as signed red and green channels in an SVG map.
let nextFilter = 0
export function backdropMap(layer) {
  const doc = layer.ownerDocument
  const { CSS } = doc.defaultView
  // WebKit accepts url() in the CSS grammar but drops the filtered backdrop.
  if (!CSS?.supports('backdrop-filter','url(#glass)') ||
      CSS.supports('-webkit-backdrop-filter','blur(1px)')) return
  const make = (name, attrs) => {
    const el = doc.createElementNS('http://www.w3.org/2000/svg',name)
    for (const [key, value] of Object.entries(attrs)) el.setAttribute(key, value)
    return el
  }
  const svg = make('svg',{width:0,height:0,'aria-hidden':true})
  svg.style.cssText = 'position:absolute;pointer-events:none'
  let id
  do { id = 'ld-bend-' + ++nextFilter } while (doc.getElementById(id))
  const filter = make('filter',{id,x:0,y:0,width:1,height:1,'color-interpolation-filters':'sRGB'})
  const image = make('feImage',{preserveAspectRatio:'none',result:'rays'})
  const bend = make('feDisplacementMap',{in:'SourceGraphic',in2:'rays',xChannelSelector:'R',yChannelSelector:'G'})
  filter.append(image,bend)
  svg.append(filter)
  layer.append(svg)
  let previous
  return (field, width, height) => {
    if (field !== previous) {
      const { rays, scale, distances } = field
      const map = doc.createElement('canvas')
      const resolution = Math.min(1,Math.sqrt(80000/(width*height)))
      map.width = Math.max(1,Math.round(width*resolution))
      map.height = Math.max(1,Math.round(height*resolution))
      const ctx = map.getContext('2d')
      const pixels = ctx.createImageData(map.width,map.height)
      const data = pixels.data
      // Quantize only once and choose the tightest range for this geometry.
      let span = 1
      for (let i = 0; i < distances.length; i++) {
        if (distances[i] <= -.5) continue
        span = Math.max(span,Math.abs(rays[i*7]-i%width),Math.abs(rays[i*7+1]-Math.floor(i/width)))
      }
      for (let row = 0, p = 0; row < map.height; row++) {
        const y = Math.floor((row+.5)*height/map.height)
        for (let col = 0; col < map.width; col++,p+=4) {
          const x = Math.floor((col+.5)*width/map.width), i = y*width+x
          const amount = distances[i] <= -.5 ? 0 : 127.5/span
          data[p] = 127.5 + (rays[i*7]-x)*amount
          data[p+1] = 127.5 + (rays[i*7+1]-y)*amount
          data[p+3] = 255
        }
      }
      ctx.putImageData(pixels,0,0)
      image.setAttribute('width',String(width/scale))
      image.setAttribute('height',String(height/scale))
      image.setAttribute('href',map.toDataURL())
      bend.setAttribute('scale',String(2*span/scale))
      previous = field
    }
    return 'url(#'+id+') '
  }
}
