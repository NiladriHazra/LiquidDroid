import { icon } from './icons.mjs'

export const devices = {
  duo: ['iPhone Duo', 620, 460],
  fold: ['Pixel Fold', 496, 488],
  pixel: ['Pixel', 293, 564],
  phone: ['iPhone', 297, 568],
}
const reduced = matchMedia('(prefers-reduced-motion: reduce)')
const clamp = x => Math.max(0, Math.min(1, x))
const smooth = x => { x = clamp(x); return x * x * (3 - 2 * x) }
const frames = Object.keys(devices)
const status = `<div class="phone-status" aria-hidden="true"><b>9:41</b><span></span><div>${icon('wifi',15)}<i></i></div></div>`

// Animated leaves and their grips exist only for the fold. The interactive screen
// lives in one DOM subtree so focus, form values and drags survive a frame change.
export function frame(node, initial, {signal, onChange, animate = false}) {
  node.classList.add('device-stage')
  node.innerHTML = `<div class="fixture">
    <div class="hand left-hand"></div><div class="hand right-hand"></div>
    <div class="hinge">
      <div class="leaf side-right"><div class="half"></div><i></i></div>
      <div class="leaf side-left"><div class="half"></div><i></i>
        <div class="outer-screen"><i></i><b>9:41</b><div>LiquidDroid</div></div>
      </div>
    </div>
    <div class="device-body">
      <div class="screen">${status}<div class="display"></div><div class="phone-home" aria-hidden="true"></div></div>
      <i class="crease"></i>
    </div>
    <div class="thumb left-hand"></div><div class="thumb right-hand"></div>
  </div>`
  const fixture = node.querySelector('.fixture')
  const hinge = node.querySelector('.hinge')
  const left = node.querySelector('.side-left')
  const right = node.querySelector('.side-right')
  const body = node.querySelector('.device-body')
  const display = node.querySelector('.display')
  const hands = [...node.querySelectorAll('.hand,.thumb')]
  let device, raf, width, height
  let playing = false
  const setDimensions = () => {
    const {width: w, height:h} = node.getBoundingClientRect()
    if (!w || !h) return
    const scale = Math.min(w / width, h / height)
    fixture.style.setProperty('--fit',scale.toFixed(5))
  }
  const observer = new ResizeObserver(setDimensions)
  observer.observe(node)
  function finish() {
    if (raf) cancelAnimationFrame(raf)
    playing = false
    raf = 0
    node.classList.remove('unfolding')
    body.style.opacity = ''
    body.inert = false
    fixture.style.removeProperty('--grip')
  }
  function unfold() {
    finish()
    if (!['duo','fold'].includes(device) || reduced.matches) return
    let start
    playing = true
    node.classList.add('unfolding')
    body.inert = true
    const corner = parseFloat(getComputedStyle(node).getPropertyValue('--round'))
    const tick = time => {
      start ??= time
      const p = clamp((time - start) / 2110)
      const amount = smooth((p - .105) / .64)
      const angle = 178 * (1 - amount)
      const shift = -width * .25 * (1 - amount)
      const perspective = Math.sin(Math.PI * amount)
      const turn = 10 * perspective
      const z = 1 - .095 * perspective
      // The hinge is an outside corner only while the leaves overlap.
      if (amount < .57) hinge.style.setProperty('--joint', 4 + (corner - 4) * (1-smooth(amount/.43)) + 'px')
      else hinge.style.removeProperty('--joint')
      hinge.style.transform = `translateX(${shift}px) scale(${z}) rotateY(${turn}deg)`
      left.style.transform = `rotateY(${angle}deg)`
      right.style.transform = `rotateY(${-turn*.48}deg)`
      left.style.setProperty('--shade', .44 * perspective)
      right.style.setProperty('--shade', .20 * perspective)
      const reveal = smooth((p - .626) / .154)
      body.style.opacity = reveal
      hinge.style.opacity = 1 - smooth((p - .775) / .045)
      fixture.style.setProperty('--grip', 1 - smooth((p - .74) / .25))
      const slide = smooth((p - .735) / .265)
      const reach = smooth((p - .2) / .39)
      const leftX = shift + (1 - Math.cos(angle * Math.PI / 180) * z) * width / 2
      const rightX = shift - (1 - z) * width / 2
      for (const hand of hands) {
        const l = hand.classList.contains('left-hand')
        hand.style.opacity = l ? reach : 1
        hand.style.transform = `translate(${l ? leftX - slide*98 : rightX + slide*98}px,${slide*180 + (l ? 72*(1-reach) : 0)}px) rotate(${l ? -4+8*slide : 4-8*slide}deg) scaleX(${l ? 1 : -1})`
      }
      if (p < 1) raf = requestAnimationFrame(tick)
      else finish()
    }
    tick(performance.now())
  }
  function change(next, replay = false) {
    if (!frames.includes(next)) next = 'duo'
    finish()
    device = next
    node.dataset.device = device
    ;[, width, height] = devices[device]
    fixture.style.width = width + 'px'
    fixture.style.height = height + 'px'
    setDimensions()
    if (replay) unfold()
    onChange?.(device)
  }
  // An impatient visitor should land on a usable control immediately.
  node.addEventListener('pointerdown', () => { if (playing) finish() }, {signal, capture:true})
  reduced.addEventListener('change',finish,{signal})
  signal.addEventListener('abort', () => { observer.disconnect(); finish() },{once:true})
  change(initial, animate)
  return { display, change, finish, unfold, get device() {return device} }
}
