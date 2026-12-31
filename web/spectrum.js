// Browser paint for the Rune color picker. These nodes live inside the
// inert optical backing. All hit testing, color calculations and keyboard
// semantics stay on the original controls in the foreground.
const hex = value => '#' + value.toString(16).padStart(6, '0')
const px = value => value + 'px'
const bound = (value, size, r) => Math.max(r, Math.min(value * size, size - r))

function element(parent, name, style) {
  const node = document.createElement(name)
  node.style.cssText = 'position:absolute;top:0;left:0;pointer-events:none;box-sizing:border-box;' + style
  parent.append(node)
  return node
}

function box(node, x, y, width, height) {
  node.style.width = px(width)
  node.style.height = px(height)
  node.style.transform = 'translate(' + px(x) + ',' + px(y) + ')'
}

function mark(node, x, y, radius, color) {
  box(node, x - radius, y - radius, 2 * radius, 2 * radius)
  node.style.borderWidth = radius > 11 ? '3px' : '2.5px'
  node.style.backgroundColor = color
}

function spectrum(root, pixels) {
  const sheet = element(root, 'div', '')
  const plane = element(sheet, 'canvas', 'border-radius:14px;width:100%;height:100%')
  // Do not re-encode the spectrum or approximate its nonlinear transfer
  // functions with CSS. Upload the same 257 x 385 RGBA texture as the GPU.
  const bytes = pixels()
  const rgba = new Uint8ClampedArray(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const image = new ImageData(rgba, 257)
  plane.width = image.width
  plane.height = image.height
  plane.getContext('2d').putImageData(image, 0, 0)
  const shadow = 'border:solid #fff;border-radius:50%;box-shadow:0 0 4px rgb(0 0 0 / .42)'
  const thumb = element(sheet, 'div', shadow)
  const rail = element(sheet, 'div', 'height:10px;width:100%;border-radius:5px')
  const marker = element(sheet, 'div', shadow)
  function update(color, x, y, w, h, u, v, r, saturation, start, end) {
    box(sheet, x, y, w, h)
    mark(thumb, bound(u, w, r), bound(v, h, r), r, color)
    rail.style.top = px(h + 12)
    rail.style.backgroundImage = `linear-gradient(to right,${hex(start)},${hex(end)})`
    mark(marker, bound(saturation, w, 10), h + 17, 10, color)
  }
  return {update,remove:()=>sheet.remove()}
}

export function createPalette(parent, pixels) {
  const root = element(parent, 'div', 'inset:0;overflow:hidden')
  const checker = element(root, 'div', 'border-radius:12px;background:conic-gradient(#e2e3e6 25%,#b4b5bb 0 50%,#e2e3e6 0 75%,#b4b5bb 0) 0 0 / 24px 24px')
  const opacity = element(checker, 'div', 'inset:0;border-radius:inherit')
  const thumb = element(root, 'div', 'border:2.6px solid #fff;border-radius:50%;box-shadow:0 1px 7px rgb(0 0 0 / .14)')
  const split = element(root, 'div', 'border-radius:25%;background:linear-gradient(to right,#000 50%,#fff 50%)')
  const sample = element(split, 'div', 'inset:0;border-radius:inherit')
  let field
  return {
    update([x, y, w, h, rgb, tx, ty, tw, th, sx, sy, sw, sh, alpha, ...params]) {
      const color = hex(rgb)
      box(checker, x, y, w, h)
      opacity.style.backgroundImage = `linear-gradient(to right,${color}00,${color})`
      // During an opacity drag Rune replaces this resting swatch with
      // its regular elastic lens until the release spring settles.
      thumb.hidden = tw <= 0 || th <= 0
      if (!thumb.hidden) box(thumb, tx, ty, tw, th)
      thumb.style.backgroundColor = color
      box(split, sx, sy, sw, sh)
      sample.style.backgroundColor = color
      sample.style.opacity = alpha
      if (params.length) {
        field ??= spectrum(root, pixels)
        field.update(color, ...params)
      } else if (field) {
        field.remove()
        field = null
      }
    },
    remove() { root.remove() },
  }
}
