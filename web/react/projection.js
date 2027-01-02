const clamp = (n, low, high) => Math.min(high, Math.max(low, n))
const unit = n => clamp(n, 0, 1)

// Project the original labels through the raised lens. A neutral field
// outside the capsule keeps the rest of the navigation fixed. The browser
// paints the actual type and icons, including custom fonts and live states.
// No DOM copies, external image requests, hit targets or text readback.
let nextProjection = 0
export function projectContent(host, layer, foreground = false) {
  const doc = host.ownerDocument
  const svg = (tag, attrs = {}) => {
    const el = doc.createElementNS('http://www.w3.org/2000/svg', tag)
    for (const [key,value] of Object.entries(attrs)) el.setAttribute(key, value)
    return el
  }
  const defs = svg('svg', {width:0, height:0, 'aria-hidden':true})
  defs.style.cssText = 'position:absolute;top:0;left:0;width:0;height:0;pointer-events:none'
  let id
  do { id = 'ld-project-' + ++nextProjection } while (doc.getElementById(id))
  const filter = svg('filter',{id, x:'-10%', y:'-30%', width:'120%', height:'160%',
    'color-interpolation-filters':'sRGB',primitiveUnits:'userSpaceOnUse'})
  const image = svg('feImage',{preserveAspectRatio:'none',result:'field'})
  // The blue channel holds the projected shoulder. Split the outermost
  // rays of lettering there, keeping the face and uncovered text neutral.
  const ray = (input, result) => svg('feDisplacementMap',{in:input,in2:'offsets',
    xChannelSelector:'R',yChannelSelector:'G',scale:0,result})
  const warp = ray('SourceGraphic','type')
  const near = ray('SourceAlpha','near'), far = ray('SourceAlpha','far')
  const color = (input, r,g,b) => svg('feColorMatrix',{in:input,result:input+'Tint',
    values:'0 0 0 0 '+r+'  0 0 0 0 '+g+'  0 0 0 0 '+b+'  0 0 0 .57 0'})
  const merge = svg('feMerge',{result:'projected'})
  merge.append(svg('feMergeNode',{in:'fringe'}),svg('feMergeNode',{in:'type'}))
  // A full-size foreground already has a colored optical layer behind
  // it. Avoid allocating intermediate full-viewport fringe textures.
  filter.append(svg('feFlood',{'flood-color':'#808080',result:'neutral'}),image,
    svg('feComposite',{in:'field',in2:'neutral',operator:'over',result:'offsets'}))
  const blur = svg('feGaussianBlur',{in:'type',stdDeviation:.34,result:'smooth'})
  if (foreground) filter.append(warp,blur,
    svg('feComposite',{in:'smooth',in2:'field',operator:'in',result:'inside'}),
    svg('feComposite',{in:'SourceGraphic',in2:'field',operator:'out',result:'outside'}),
    svg('feComposite',{in:'inside',in2:'outside',operator:'arithmetic',k2:1,k3:1}))
  else filter.append(
    svg('feColorMatrix',{in:'field',result:'edge',values:'0 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 1 0 0'}),
    near,far,color('near',.11,.8,1),color('far',1,.38,.13),
    svg('feComposite',{in:'nearTint',in2:'farTint',operator:'over',result:'colors'}),
    svg('feComposite',{in:'colors',in2:'edge',operator:'in',result:'fringe'}),
    // Blend a narrow reconstruction footprint with the original rays.
    // A full blur here washes out the strokes in a two-line tab.
    warp,merge,svg('feGaussianBlur',{stdDeviation:.44,result:'soft'}),
    svg('feComposite',{in:'soft',in2:'projected',operator:'arithmetic',k2:.35,k3:.65,result:'smooth'}),
    svg('feComposite',{in:'smooth',in2:'field',operator:'in',result:'inside'}),
    svg('feComposite',{in:'SourceGraphic',in2:'field',operator:'out',result:'outside'}),
    svg('feComposite',{in:'inside',in2:'outside',operator:'arithmetic',k2:1,k3:1}))
  defs.append(filter)
  layer.append(defs)
  const url = 'url("#'+id+'")'
  let applied, previous, key, assigned

  function clear() {
    if (applied && applied.style.filter === assigned) applied.style.filter = previous
    applied = null
  }

  function prepare(width, height) {
    const size = Math.round(width)+':'+Math.round(height)
    if (key === size) return
    key = size
    const map = doc.createElement('canvas')
    const resolution = Math.min(2, Math.sqrt(36000/(width*height)))
    const w = map.width = Math.max(2,Math.round(width*resolution))
    const h = map.height = Math.max(2,Math.round(height*resolution))
    const ctx = map.getContext('2d')
    const texture = ctx.createImageData(w,h)
    const data = texture.data
    const radius = Math.min(width,height)/2
    // Short tabs have type almost all the way to the rounded ends. Ease
    // the magnification back to unity there, before the returning ray
    // can pull an outer letter into the lower corner a second time.
    const room = unit((width/height-1.08)/.58)
    const foldWidth = Math.min(foreground ? 9 : 1.2+9.6*room,radius*.55)
    for (let row=0, i=0; row<h; row++) {
      const y = ((row+.5)/h-.5)*height
      for (let col=0; col<w; col++,i+=4) {
        const x = ((col+.5)/w-.5)*width
        const dx = x-clamp(x,radius-width/2,width/2-radius)
        const dy = y-clamp(y,radius-height/2,height/2-radius)
        const r = Math.hypot(dx,dy)
        const depth = radius-r
        if (depth < 0) continue
        // The center enlarges type. The shoulder sweeps a strip back
        // across the tangent before the outer edge returns to unity.
        const t = unit(1-depth/Math.min(10,radius))
        const fold = t*t * foldWidth/Math.max(1,r)
        const focus = 1-t*t*(1-room*.36)
        data[i] = 128 + 5.1*(-dx*fold - x*(foreground ? .092 : .16*focus))
        // Keep the reflection of a low caption at the long edge out of
        // the lettering. Most of the fold occurs on the rounded ends.
        const tangent = Math.abs(dx)/Math.max(1,r)
        data[i+1] = 128 + 5.1*(-dy*fold*(foreground ? .05+.95*tangent : .22+.78*tangent) - y*(foreground ? .12 : .18*focus))
        data[i+2] = 255*unit(t*2)*(foreground ? 1 : room)
        data[i+3] = 255*unit(depth*1.3)
      }
    }
    ctx.putImageData(texture,0,0)
    image.setAttribute('href',map.toDataURL())
  }

  return {clear, destroy() { clear(); defs.remove() }, draw(target, origin, x, y, w, h, sx, sy, strength) {
    if (!target || !origin || strength < .02) return clear()
    if (applied !== target) {
      clear()
      previous = target.style.filter
      // Respect author filters. This pass only owns the plain label layer.
      if (doc.defaultView.getComputedStyle(target).filter !== 'none') return
      target.style.filter = url
      assigned = target.style.filter
      applied = target
    }
    // The canvas control reports its animated ellipse. A small number
    // of aspect buckets keeps one field through an entire pressure ramp.
    if (foreground) prepare(Math.max(20, Math.round(2*w/h)*30),60)
    else prepare(w,h)
    // Limit the smoothing operation to the projected pixels, even when
    // the foreground is the full canvas of a phone-size application.
    for (const rect of foreground ? [image,warp,blur] : [image]) {
      rect.setAttribute('x', x-origin.x-w*sx/2)
      rect.setAttribute('y', y-origin.y-h*sy/2)
      rect.setAttribute('width', w*sx)
      rect.setAttribute('height', h*sy)
    }
    if (!foreground) {
      near.setAttribute('scale', 40*strength)
      far.setAttribute('scale', 60*strength)
    }
    warp.setAttribute('scale', 50*strength)
  }}
}
