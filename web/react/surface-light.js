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
    const j = 4*i+3, a = alpha[j]
    if (a < 6) { dist[i] = -.5; continue }
    // A translucent SVG stroke may cross 50% opacity halfway along the
    // path. Measure the outside edge against its local paint coverage so
    // such gradients don't cut steps into an otherwise smooth contour.
    if (a < 255) {
      const l = x ? alpha[j-4] : 0, r = x+1<width ? alpha[j+4] : 0
      const t = y ? alpha[j-4*width] : 0, b = y+1<height ? alpha[j+4*width] : 0
      if (Math.min(l,r,t,b) < 6) {
        dist[i] = a/Math.max(16,a,l,r,t,b) - .5
        continue
      }
    }
    dist[i] = Math.min(x+1, y+1, width-x, height-y)-.5
  }
  for (const step of [1, -1]) {
    const row = width * step
    for (let n = 0; n < dist.length; n++) {
      const i = step === 1 ? n : dist.length - 1 - n
      if (dist[i] <= .5) continue
      dist[i] = Math.min(dist[i], dist[i-step] + 1, dist[i-row] + 1,
        dist[i-row-step] + Math.SQRT2, dist[i-row+step] + Math.SQRT2)
    }
  }
  return dist
}

function shapeField(width, height, pieces, blend, buffers, region) {
  const distances = buffers?.distances ?? new Float32Array(width * height)
  if (region) {
    for (let y = region.top; y < region.bottom; y++) {
      distances.fill(-1e6, y*width + region.left, y*width + region.right)
    }
  } else distances.fill(-1e6)
  const owner = buffers?.owner ?? new Uint16Array(width * height)
  // The rounded union has a compact support. With k = 2 * merge the
  // midpoint of a straight gap reaches the surface at exactly merge pixels.
  const k = 2 * blend
  for (const [index, p] of pieces.entries()) {
    const r = Math.min(p.r, p.w / 2, p.h / 2)
    const left = Math.max(region?.left ?? 0, Math.floor(p.x-k-2))
    const right = Math.min(region?.right ?? width, Math.ceil(p.x+p.w+k+2))
    const top = Math.max(region?.top ?? 0, Math.floor(p.y-k-2))
    const end = Math.min(region?.bottom ?? height, Math.ceil(p.y+p.h+k+2))
    if (right <= left || end <= top) continue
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

// Include both poses, the full support of the smooth union and the one
// pixel normal stencil. A retreating edge must erase its old silhouette.
export function affectedArea(w, h, previous, next, blend) {
  let left = w, top = h, right = 0, bottom = 0
  const margin = Math.ceil(blend*2 + 3)
  for (let index=0; index<next.length; index++) {
    const a = previous[index], b = next[index]
    if (a.x === b.x && a.y === b.y && a.w === b.w && a.h === b.h && a.r === b.r &&
        a.contact?.x === b.contact?.x && a.contact?.y === b.contact?.y &&
        a.contact?.pressure === b.contact?.pressure) continue
    left = Math.min(left, Math.floor(Math.min(a.x,b.x)) - margin)
    top = Math.min(top, Math.floor(Math.min(a.y,b.y)) - margin)
    right = Math.max(right, Math.ceil(Math.max(a.x+a.w,b.x+b.w)) + margin)
    bottom = Math.max(bottom, Math.ceil(Math.max(a.y+a.h,b.y+b.h)) + margin)
  }
  left = Math.max(0,left)
  top = Math.max(0,top)
  right = Math.min(w,right)
  bottom = Math.min(h,bottom)
  if (left < right && top < bottom) return {left, top, right, bottom}
}

export function geometry(w, h, scale, pieces, settings, shape, doc, previous, region) {
  // A pressed group changes its outline, but keeps the same backing store.
  // Reuse the large typed arrays across consecutive spring frames.
  const buffers = previous?.distances.length === w*h ? previous : null
  const { distances, owner } = shape
    ? { distances: outline(shape, w, h, doc), owner: new Uint16Array(w*h) }
    : shapeField(w, h, pieces, settings.merge * scale, buffers, region)
  const rays = buffers?.rays ?? new Float32Array(w*h*7)
  // Alpha masks have rasterized stairs. Estimate their slope over a wider
  // footprint so their specular reflection has a continuous direction.
  const step = shape ? Math.max(2,Math.round(scale*2)) : 1
  const left = region?.left ?? 0, right = region?.right ?? w
  const bottom = region?.bottom ?? h
  for (let y = region?.top ?? 0; y < bottom; y++) {
    for (let x = left, i = y*w+left, j = i*7; x < right; x++, i++, j += 7) {
      const edge = distances[i]
      if (edge <= -.5) continue
      const p = pieces[owner[i]]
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
      // A thicker wall displaces more of the image at the lip. Limit travel
      // by the short side so small pills keep a clear center and a narrow fold.
      const travel = Math.min(depth*1.18, .56*Math.min(p.w,p.h))
      const bend = settings.refraction * travel * (.39*t*t + .61*curve)
      const offsetX = x + .5 - (p.x + p.w/2)
      const offsetY = y + .5 - (p.y + p.h/2)
      rays[j]   = x + (1/settings.zoom - 1)*offsetX - nx*bend
      rays[j+1] = y + (1/settings.zoom - 1)*offsetY - ny*bend
      rays[j+2] = nx
      rays[j+3] = ny
      rays[j+4] = curve
      const at = edge / scale
      rays[j+5] = unit(.6*scale + .5 - edge)
      rays[j+6] = Math.exp(-Math.max(0, at) / 2.25)
    }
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

// Wide-angle incident light comes from a neighborhood of the ray. Keep
// this field much coarser than the transmitted image. One patch is shared
// by a whole group, including subsequent changes in light and pressure.
const surroundings = new WeakMap()
function incident(source, pitch) {
  const previous = surroundings.get(source)
  if (previous?.pitch === pitch) return previous
  const w = Math.max(2,Math.ceil(source.width/pitch))
  const h = Math.max(2,Math.ceil(source.height/pitch))
  const dx = source.width/w, dy = source.height/h
  const data = new Float32Array(w*h*4), scratch = new Float32Array(data.length)
  for (let row=0; row<h; row++) for (let col=0; col<w; col++) {
    const i = (row*w+col)*4
    for (let y=0; y<4; y++) for (let x=0; x<4; x++) {
      const u = Math.floor((col+(x+.5)/4)*dx), v = Math.floor((row+(y+.5)/4)*dy)
      const j = (v*source.width+u)*4
      for (let c=0;c<3;c++) data[i+c] += source.data[j+c]/16
    }
  }
  // Two separable box passes approximate a broad soft footprint.
  for (let pass=0;pass<2;pass++) {
    scratch.fill(0)
    for (let i=0;i<h;i++) for (let j=0;j<w;j++) for (let k=-2;k<=2;k++) {
      const a = (i*w+clamp(j+k,0,w-1))*4, b = (i*w+j)*4
      for (let c=0;c<3;c++) scratch[b+c] += data[a+c]*.2
    }
    data.fill(0)
    for (let i=0;i<h;i++) for (let j=0;j<w;j++) for (let k=-2;k<=2;k++) {
      const a = (clamp(i+k,0,h-1)*w+j)*4, b = (i*w+j)*4
      for (let c=0;c<3;c++) data[b+c] += scratch[a+c]*.2
    }
  }
  const field = {data,w,h,dx,dy,pitch}
  surroundings.set(source,field)
  return field
}

// Opaque photo and transparent CSS-backdrop paths share the exact same rim,
// shape coverage and pointer response. The native fallback samples no DOM.
export function illuminate(field, source, frame, settings, x, y, pressure, opaque, left = 0, top = 0, plate = null, region, sourceScale = 1) {
  const { scale, rays, distances, owner, pieces } = field
  const { width, height, data } = frame
  const keyAngle = settings.lightAngle * Math.PI/180 - (settings.navigation ? .12 : .47)
  const shift = settings.refraction * Math.min(3.5, settings.depth*.14) * scale
  const dispersion = settings.navigation && plate
    ? settings.dispersion * unit(pressure) * unit(settings.refraction) : settings.dispersion
  const split = dispersion * scale * sourceScale * 5.2 / (1 + .08*settings.frost)
  const src = source?.data, detail = source?.detail, w = source?.width, h = source?.height
  // Preserve pixel centers when sampling a higher resolution backdrop.
  const originX = left - ((width-1)*sourceScale+1)/2
  const originY = top - ((height-1)*sourceScale+1)/2
  const ox = w/2 + originX + (source?.offsetX || 0)
  const oy = h/2 + originY + (source?.offsetY || 0)
  const light = src && !opaque && pieces.some(p=>p.scatter || p.diffusion)
    ? incident(source,Math.max(5,Math.round(Math.min(16,settings.frost ?? 10)*scale))) : null
  const focus = Math.min(1, settings.shine)
  const base = plate?.data, bw = plate?.width, bh = plate?.height
  // A stretched parent can reuse its settled plate. Map the returning
  // ray back into that texture, independently of the sharp backdrop.
  const scaleX = plate?.scaleX ?? 1, scaleY = plate?.scaleY ?? 1
  const bx = bw/2 + originX*scaleX, by = bh/2 + originY*scaleY
  // A raised selection lens also looks through the glass beneath it. Bend
  // that boundary outwards to reveal a thin, inverted sliver of its rim.
  const lift = base ? unit(pressure) * unit(settings.refraction) : 0
  const flare = lift * Math.min(25*scale,height*.43) * settings.refraction
  // Light follows the pressed member. Unrelated buttons must not pulse
  // or move their wallpaper when their neighbor is tapped.
  const lights = pieces.map(p => {
    const local = p.contact
    const dx = local?.x ?? x, dy = local?.y ?? y
    const angle = keyAngle + dx*.63 - dy*.28
    const px = local ? p.x+(dx+1)*.5*p.w : (dx+1)*.5*width
    const py = local ? p.y+(dy+1)*.5*p.h : (dy+1)*.5*height
    return {dx,dy,px,py,lx:Math.sin(angle),ly:-Math.cos(angle),force:local?.pressure ?? pressure}
  })
  const start = region?.left ?? 0, end = region?.right ?? width
  const bottom = region?.bottom ?? height
  for (let row=region?.top ?? 0; row<bottom; row++) {
    for (let col=start, i=row*width+start, j=i*7, k=i*4; col<end; col++, i++, j+=7, k+=4) {
      const d = distances[i]
      if (d <= -.5) { data[k+3] = 0; continue }
      const piece = pieces[owner[i]]
      const {dx,dy,px,py,lx,ly,force} = lights[owner[i]]
      const nx = rays[j+2], ny = rays[j+3], curve = rays[j+4]
      const lip = rays[j+5], inner = rays[j+6]
      let highlight = 0, shade = 0
      if (inner > .001) {
        const incidence = nx*lx + ny*ly
        const gleam = sq(sq(incidence))
        const glow = (settings.followPointer && (dx || dy)) || force
          ? .42 / (1 + (sq(col-px) + sq(row-py)) / sq(82*scale)) : 0
        // A finite light source leaves an asymmetric glint even along a
        // perfectly straight side. Keep a dark seam at grazing angles.
        const along = (col+.5-piece.x)/piece.w - .5
        const key = unit(.63 - .76*along*incidence + .1*incidence)
        const fleck = gleam*key
        const bounce = Math.max(0, -incidence)*curve
        const rim = lip*(.025 + .6*fleck + glow*.46)*focus*(1-.75*lift)
        highlight = unit(rim + (inner*(.032 + .08*fleck + .04*force + glow*.21) + .082*bounce)*settings.shine)
        shade = ((.018 + .084*(1-gleam))*inner + lip*(.076+.76*(1-gleam)) + lift*(curve*.14+lip*1.1))*settings.shadow
        if (settings.navigation && !base) {
          // A narrow rail returns light on both long edges. As its normal
          // turns away the glint fades into the curvature of the end cap.
          const energy = gleam*(.68-.15*along*incidence+.012*incidence)
          const key = lip*energy*(settings.dark ? .315 : .59)*focus
          highlight = unit(key + (inner*(.028+.086*energy+glow*.3)+.046*bounce)*settings.shine)
          shade = (1-gleam)*(.064*inner+.17*lip)*settings.shadow
        }
      }
      const color = piece.color, tint = opaque ? 1 : piece.alpha
      let r = color[0], g = color[1], b = color[2], a = 1
      if (src && !opaque) {
        const impulse = settings.navigation ? force*unit(settings.refraction) : force
        const offset = shift*(.15+.85*curve)
        const sx = clamp(ox+(rays[j] + offset*dx + (px-rays[j])*.024*impulse)*sourceScale, 0, w-1.001)
        const sy = clamp(oy+(rays[j+1] + offset*dy + (py-rays[j+1])*.024*impulse)*sourceScale, 0, h-1.001)
        const rx = split*curve*nx, ry = split*curve*ny
        const redX = clamp(sx+rx,0,w-1.001), redY = clamp(sy+ry,0,h-1.001)
        const blueX = clamp(sx-rx,0,w-1.001), blueY = clamp(sy-ry,0,h-1.001)
        r = sample(src,w,redX,redY,0)
        g = sample(src,w,sx,sy,1)
        b = sample(src,w,blueX,blueY,2)
        if (detail && curve > .075) {
          const edge = unit((curve - .075)*1.8) * Math.min(.78, settings.refraction)
          r += (sample(detail,w,redX,redY,0)-r)*edge
          g += (sample(detail,w,sx,sy,1)-g)*edge
          b += (sample(detail,w,blueX,blueY,2)-b)*edge
        }
        a = src[(Math.round(sy)*w+Math.round(sx))*4+3]/255
        if (base) {
          highlight *= 1-lift*(.36+.63*nx*nx)
          // At grazing incidence the lower pane leaves the ray's field of
          // view. The resulting crescent is widest around the rounded ends.
          const slope = Math.sqrt(curve)
          // The ends of a capsule return the rail obliquely. Keep the
          // trough shallow on the long edge and widen it around each bend.
          const fold = flare*slope*(settings.navigation ? .80 : .92+.08*ny*ny)
          const span = (col+.5)/width-.5
          const sag = settings.navigation ? .89*unit(1-27*sq(span*span)) : 1
          // The lift reveals a reflected line at the critical angle.
          // Each color meets it at a slightly different distance.
          const horizon = slope-.46+.11*nx*nx
          const spread = lift * ((settings.navigation ? .018 : .002)+.033*settings.dispersion)
          const weight = lift*unit(1-(slope-.71)*3.8)*(.46+.54*ny*ny)
          const returned = (.08+.44*unit(settings.dispersion))*weight*settings.shadow
          const red = unit((horizon-spread)*32)
          const green = unit(horizon*32)
          const blue = unit((horizon+spread)*32)
          highlight += lift*(settings.navigation ? .04 : .1)*settings.shine*ny*ny*unit(1-Math.abs(horizon)*37)
          const u = bx + (rays[j] + nx*fold)*sourceScale*scaleX
          const v = by + (rays[j+1] + ny*fold*sag)*sourceScale*scaleY
          let coverage = 0
          if (u >= 0 && u < bw-1 && v >= 0 && v < bh-1) {
            coverage = sample(base,bw,u,v,3)/255
            if (settings.navigation && lift>0) {
              // The lens compresses several source rows into a pixel at
              // grazing incidence. Approximate that footprint on the plate,
              // including the clear area just outside its straight edge.
              const inset = Math.min(v,bh-1-v)
              coverage *= 1-lift+lift*unit((inset+.25)/(1+1.35*scale))
            }
            if (coverage > 0) {
              const amount = settings.navigation ? coverage : coverage*(.94 + .06*lift)
              const fringe = (split + lift*1.05*scale*sourceScale)*(settings.navigation ? slope : curve)
              const bias = settings.navigation ? coverage*(1-coverage)*lift*(.56+nx*nx) : 0
              r += (sample(base,bw,clamp(u+nx*fringe,0,bw-1.001),clamp(v+ny*fringe,0,bh-1.001),0)-r)*unit(amount-bias)
              g += (sample(base,bw,u,v,1)-g)*amount
              b += (sample(base,bw,clamp(u-nx*fringe,0,bw-1.001),clamp(v-ny*fringe,0,bh-1.001),2)-b)*unit(amount+bias)
            }
          }
          if (settings.navigation && coverage<1) {
            // The ray has missed part of the bright rail. Lose the
            // reflected light of that surface in the exposed sliver.
            const energy = 1-lift*(1-coverage)*(settings.dark ? .18 : .095)
            r *= energy
            g *= energy
            b *= energy
          }
          if (settings.navigation && inner>.04) {
            // A narrow dark lip precedes the bright return. Trace the
            // separation in CSS points, independent of the tile density.
            const at = d/scale, side = nx*nx
            const crest = at - (1.48 + .09*side)
            const width = .42 + .31/scale
            const split = .21+.11*side+.36*settings.dispersion
            const light = lift*settings.shine*(settings.dark ? 68 : 54)*
              (1-.19*side-.64*Math.max(0,nx))
            const dark = (settings.dark ? 1.42 : .77) + side*.35
            shade = Math.min(.87, lift*settings.shadow*dark*unit((1.36-at)*2))
            highlight *= lift*(1-lift*.97)
            r += light*unit(1-Math.abs(crest+split)/width)
            g += light*unit(1-Math.abs(crest)/width)
            b += light*unit(1-Math.abs(crest-split)/width)
          }
          r *= 1-.92*returned*red
          g *= 1-.92*returned*green
          b *= 1-.92*returned*blue
        }
        // Preserve the hue of the ray and compress its luminance against
        // the local light field so adjacent bands keep their own color.
        if (piece.reflection) {
          const mix = piece.scatter, spread = piece.diffusion
          if (light && (mix || spread)) {
            const u = clamp((sx+.5)/light.dx-.5,0,light.w-1.001)
            const v = clamp((sy+.5)/light.dy-.5,0,light.h-1.001)
            const luma = .213*r+.715*g+.072*b
            const white = (141-.38*luma)*mix
            const transmitted = 1-.9*mix-spread
            r = r*transmitted + white + (mix+spread)*sample(light.data,light.w,u,v,0)
            g = g*transmitted + white + (mix+spread)*sample(light.data,light.w,u,v,1)
            b = b*transmitted + white + (mix+spread)*sample(light.data,light.w,u,v,2)
          }
          const through = 1-tint
          r = r*through + piece.reflection[0]
          g = g*through + piece.reflection[1]
          b = b*through + piece.reflection[2]
        } else if (pieces.length > 1 || piece.shaped) {
          r += (color[0]-r)*tint
          g += (color[1]-g)*tint
          b += (color[2]-b)*tint
        }
      } else if (!opaque) a = tint + highlight*(1-tint)
      // On dark backdrops the sky reflected into a curved top edge
      // remains visible even when the transmitted scene is nearly black.
      if (piece.sky && src && !opaque) {
        const v = unit((row-piece.y)/piece.h)
        const veil = piece.sky * (.83+.34*v)
        r += (158-r)*veil
        g += (162-g)*veil
        b += (216-b)*veil
        highlight += piece.sky*.065*sq(1-v)*settings.shine
      }
      const strength = (1-highlight)*(1-shade)
      data[k]   = r*strength + highlight*255
      data[k+1] = g*strength + highlight*255
      data[k+2] = b*strength + highlight*255
      data[k+3] = a * 255 * unit(d+.5)
    }
  }
}

// Apply the canvas filters to a small grid of probes. Decode each channel
// before mixing so saturated colors cast the same light as on the display.
const linear = Float32Array.from({length:256}, (_,i) =>
  i<11 ? i/3294.6 : ((i/255+.055)/1.055)**2.4)

function channel(value, grey, saturation, brightness) {
  const filtered = clamp(grey+(value-grey)*saturation,0,255)
  return linear[Math.round(Math.min(255,filtered*brightness))]
}

function polarity(source, piece, w, h, previous, brightness, saturation) {
  piece.level = null
  if (!source) return previous
  let sum = 0, squares = 0, weight = 0, red = 0, green = 0, blue = 0
  const dx = (source.width-w)/2 + (source.offsetX || 0)
  const dy = (source.height-h)/2 + (source.offsetY || 0)
  for (let v=1; v<6; v++) for (let u=1; u<10; u++) {
    const x = clamp(Math.floor(dx+piece.x+piece.w*u/10), 0, source.width-1)
    const y = clamp(Math.floor(dy+piece.y+piece.h*v/6), 0, source.height-1)
    const i = (y*source.width+x)*4, p = source.data
    if (!p[i+3]) continue
    const grey = .213*p[i]+.715*p[i+1]+.072*p[i+2]
    const value = .2126*channel(p[i],grey,saturation,brightness)
                + .7152*channel(p[i+1],grey,saturation,brightness)
                + .0722*channel(p[i+2],grey,saturation,brightness)
    const level = value < .0031308 ? value*3294.6 : (1.055*value**(1/2.4)-.055)*255
    red += p[i]
    green += p[i+1]
    blue += p[i+2]
    sum += level
    squares += level*level
    weight++
  }
  if (!weight) return previous
  const mean = sum/weight
  piece.level = mean
  piece.ambient = [red/weight, green/weight, blue/weight]
  // Mixed backgrounds need a denser coat than a uniform sky of equal
  // brightness. Use the same probes for both contrast and ink polarity.
  piece.variation = unit(Math.sqrt(Math.max(0,squares/weight-mean*mean))/88)
  // Hysteresis keeps the ink stable near the crossover on a moving photo.
  return mean < (previous ? 124 : 116)
}

// Sample a surface once, then reuse its optical properties while the light
// moves. Keep explicit tints, transparency and the native blur fallback
// independent of a previously sampled image.
export function finishSurface(source, piece, w, h, options, previous, filters = options) {
  const {brightness=1,saturation=1} = filters
  const adaptive = options.adaptive !== false
  const dark = polarity(adaptive ? source : null, piece, w, h, previous, brightness, saturation)
  const explicit = options.tint && options.tint !== 'auto'
  const rgb = explicit ? parseInt(options.tint.slice(1), 16) : dark ? 0x081120 : 0xfcfdff
  const amount = options.tintOpacity
  piece.color = [rgb>>16, rgb>>8&255, rgb&255]
  piece.alpha = amount * (explicit ? .47 : dark ? .40 : .33)
  piece.sky = piece.scatter = piece.diffusion = 0
  piece.reflection = null
  if (!explicit && piece.level != null && amount) {
    const variation = piece.variation
    const absorption = dark ? .32 + Math.max(0,saturation-1.5)*.12 : .16
    piece.alpha = amount * (absorption + (dark ? .32 : .245)*variation)
    // Dark glass catches the cooler light above the scene. Bright glass
    // scatters incident light without desaturating it to plain white.
    const wide = Math.max(unit((piece.w/piece.h - 1)/2),unit(piece.thickness/220 || 0))
    piece.sky = dark ? unit(1-piece.level/150)*amount*(.60-.026*wide)/Math.max(1,brightness) : 0
    // Scatter some of the surrounding scene into the face. Bright
    // stripes otherwise clip to pure white while the adjacent shadow
    // turns muddy. Uniform lighting and untinted glass need no scatter.
    const haze = dark ? 0 : amount*variation*.37
    const diffuse = dark ? 0 : amount*.63*Math.min(125,255-piece.level)*(1-.14*variation)
    const neutral = piece.ambient.reduce((sum,c) => sum+c,0)/3
    const frost = unit(((filters.frost ?? 10)-1)/6)
    const mixed = dark ? 0 : unit((variation-.18)*1.8)*frost
    piece.diffusion = amount*(1-mixed)*frost*unit(variation*40)
    piece.scatter = amount*mixed
    piece.reflection = piece.color.map((channel,i) =>
      channel*piece.alpha + piece.ambient[i]*haze + diffuse +
      (piece.ambient[i]-neutral)*amount*(.064+.37*variation))
    piece.alpha += haze
    if (mixed) {
      piece.alpha *= 1-mixed
      // Partially adapt to the ambient white point when the frosted
      // field itself supplies most of the color.
      piece.reflection = piece.reflection.map((c,i) =>
        c*(1-mixed) + piece.scatter*((neutral-piece.ambient[i])*.25-4))
    }
  }
  return dark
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
