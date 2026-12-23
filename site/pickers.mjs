// These controls run entirely inside the device preview. Date arithmetic stays in local time.
const clamp = (n, min, max) => Math.min(max, Math.max(min, n))
const pad = n => String(n).padStart(2, '0')
const range = (start, end, step = 1) =>
  Array.from({ length: Math.floor((end - start) / step) + 1 }, (_, i) => start + i * step)
const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches

function element(tag, name, text) {
  const node = document.createElement(tag)
  node.className = name
  if (text != null) node.textContent = text
  return node
}

function button(name, label, text, action) {
  const node = element('button', name, text)
  node.type = 'button'
  node.setAttribute('aria-label', label)
  node.onclick = action
  return node
}

function panel(name = '') {
  return element('div', 'pk-panel ' + name)
}

// Keep the same column nodes while their neighbours change the valid range.
function rollers(columns, signal) {
  const group = element('div', 'pk-rollers')
  const wheels = columns.map(column => makeWheel(column, signal))
  group.append(...wheels.map(w => w.node))
  return { node: group, refresh: () => wheels.forEach(w => w.refresh()) }
}

function makeWheel({ name, values, get, set, format = String, unit, loop = false }, signal) {
  const node = element('div', 'pk-wheel')
  node.tabIndex = 0
  node.setAttribute('role', 'spinbutton')
  node.setAttribute('aria-label', name)
  const slots = Array.from({ length: 9 }, () => {
    const row = element('span', 'pk-value')
    row.setAttribute('aria-hidden', 'true')
    node.append(row)
    return row
  })
  if (unit) {
    const suffix = element('span', 'pk-unit', unit)
    suffix.setAttribute('aria-hidden', 'true')
    node.classList.add('pk-with-unit')
    node.append(suffix)
  }

  let options, position, target, frame, drag
  const index = i => loop ? (i % options.length + options.length) % options.length : clamp(i, 0, options.length - 1)
  const pitch = () => parseFloat(getComputedStyle(node).getPropertyValue('--pk-row'))
  function draw(p) {
    position = p
    const center = Math.round(p)
    slots.forEach((row, n) => {
      const i = center + n - 4
      const delta = i - p
      const hidden = Math.abs(delta) > 3.7 || (!loop && index(i) !== i)
      row.hidden = hidden
      if (hidden) return
      const label = format(options[index(i)])
      if (row.textContent !== label) row.textContent = label
      const angle = delta * .33
      const shift = Math.sin(angle) * 303
      row.style.transform = `translateY(${shift}%) scale(${.92 + .08 * Math.cos(angle)}, ${Math.cos(angle)})`
      row.style.opacity = String(1 / (1 + 1.05 * Math.abs(delta)))
    })
  }
  function announce(i) {
    node.setAttribute('aria-valuenow', i)
    node.setAttribute('aria-valuetext', format(options[i]) + (unit ? ' ' + unit : ''))
  }
  function refresh() {
    const next = values()
    const i = next.indexOf(get())
    if (options && i === index(target) && next.length === options.length &&
        next.every((v, j) => v === options[j])) return
    cancelAnimationFrame(frame)
    options = next
    target = Math.max(i, 0)
    node.setAttribute('aria-valuemin', 0)
    node.setAttribute('aria-valuemax', options.length - 1)
    node.setAttribute('aria-readonly', String(options.length === 1))
    announce(target)
    draw(target)
  }
  function settle(value) {
    cancelAnimationFrame(frame)
    const rounded = Math.round(value)
    target = loop ? rounded : index(rounded)
    const start = position
    const distance = target - start
    const duration = Math.min(530, 210 + Math.abs(distance) * 45)
    const then = performance.now()
    function animate(now) {
      if (signal.aborted || !node.isConnected) return
      const t = clamp((now - then) / duration, 0, 1)
      draw(target - distance * (1 - t) ** 4)
      if (t < 1) frame = requestAnimationFrame(animate)
    }
    if (reduced() || Math.abs(distance) < .01) draw(target)
    else frame = requestAnimationFrame(animate)
    const i = index(target)
    announce(i)
    if (options[i] !== get()) set(options[i])
  }

  node.onpointerdown = e => {
    if (!e.isPrimary || e.button !== 0) return
    node.setPointerCapture(e.pointerId)
    node.focus({ preventScroll: true })
    cancelAnimationFrame(frame)
    const bounds = node.getBoundingClientRect()
    const row = pitch() * bounds.height / node.offsetHeight
    drag = { row, y: e.clientY, p: position, last: e.timeStamp, speed: 0, center: bounds.top + bounds.height / 2 }
  }
  node.onpointermove = e => {
    if (!drag || !node.hasPointerCapture(e.pointerId)) return
    const value = drag.p + (drag.y - e.clientY) / drag.row
    const bounded = loop ? value : clamp(value, 0, options.length - 1)
    const p = bounded + clamp((value - bounded) * .2, -.48, .48)
    const dt = Math.max(1, e.timeStamp - drag.last)
    drag.speed = (p - position) / dt * .65 + drag.speed * .35
    drag.last = e.timeStamp
    draw(p)
  }
  node.onpointerup = e => {
    if (!drag || !node.hasPointerCapture(e.pointerId)) return
    const { y, row, center, speed, last } = drag
    drag = null
    const momentum = e.timeStamp - last > 80 ? 0 : clamp(speed * 135, -7, 7)
    settle(position + (Math.abs(y - e.clientY) < 4 ? (e.clientY - center) / row : momentum))
  }
  node.onlostpointercapture = () => {
    if (drag) {
      drag = null
      settle(target)
    }
  }
  let delta = 0
  let lastScroll = 0
  node.onwheel = e => {
    if (e.ctrlKey || !e.deltaY) return
    e.preventDefault()
    if (e.timeStamp - lastScroll > 170 || delta * e.deltaY < 0) delta = 0
    lastScroll = e.timeStamp
    delta += e.deltaY * (e.deltaMode ? 34 : 1)
    if (Math.abs(delta) >= 28) {
      settle(target + Math.sign(delta))
      delta = 0
    }
  }
  node.onkeydown = e => {
    const next = { ArrowUp: target + 1, ArrowDown: target - 1, PageUp: target + 5,
      PageDown: target - 5, Home: 0, End: options.length - 1 }[e.key]
    if (typeof next !== 'number') return
    e.preventDefault()
    settle(next)
  }
  refresh()
  return { node, refresh }
}

function durationPicker(id, signal) {
  const panelNode = panel(id === 'wheel' ? 'pk-simple' : 'pk-duration pk-' + id)
  if (id === 'wheel') {
    let size = 'Medium'
    const sizes = rollers([{
      name: 'Cup size', values: () => ['Small', 'Medium', 'Large'], get: () => size, set: next => { size = next },
    }], signal)
    panelNode.append(sizes.node)
  } else {
    const seconds = id === 'timer'
    const current = seconds ? [0, 1, 30] : [0, 25]
    const units = seconds ? ['hr', 'min', 'sec'] : ['hr', 'min']
    const columns = units.map((unit, i) => ({
      unit, name: ['Hours', 'Minutes', 'Seconds'][i], loop: true,
      values: () => range(0, i === 0 ? 23 : 59, i === 1 && !seconds ? 5 : 1),
      get: () => current[i], set: n => { current[i] = n },
    }))
    panelNode.append(rollers(columns, signal).node)
  }
  return panelNode
}

const monthNumber = date => date.getFullYear() * 12 + date.getMonth()
const inMonth = (serial, day = 1) => new Date(Math.floor(serial / 12), serial % 12, day, 12)
const lastDay = serial => inMonth(serial + 1, 0).getDate()
const formatMonth = new Intl.DateTimeFormat(undefined, { month: 'long', year: 'numeric' })
const formatDay = new Intl.DateTimeFormat(undefined, { dateStyle: 'full' })
const formatCompact = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' })
const monthName = new Intl.DateTimeFormat(undefined, { month: 'long' })
const weekdayName = new Intl.DateTimeFormat(undefined, { weekday: 'short' })

function monthYear(serial, min, max, signal, onChange = () => {}) {
  const firstYear = Math.floor(min / 12), lastYear = Math.floor(max / 12)
  const year = () => Math.floor(serial / 12)
  const columns = [
    { name: 'Month', get: () => serial % 12,
      values: () => range(year() === firstYear ? min % 12 : 0, year() === lastYear ? max % 12 : 11),
      format: n => monthName.format(new Date(2024, n, 1)),
      set: n => change(year() * 12 + n) },
    { name: 'Year', get: year, values: () => range(firstYear, lastYear),
      set: n => change(n * 12 + serial % 12) },
  ]
  const firstPart = formatMonth.formatToParts(inMonth(serial)).find(part => part.type !== 'literal')
  if (firstPart?.type === 'year') columns.reverse()
  const picker = rollers(columns, signal)
  picker.node.classList.add('pk-months')
  function change(next) {
    serial = clamp(next, min, max)
    picker.refresh()
    onChange(serial)
  }
  return picker.node
}

function clock(inline, signal) {
  let hour = 9
  let minute = inline ? 0 : 30
  let min = inline ? 9 : 8
  const max = inline ? 23 : 18
  const clockFormat = new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: 'numeric' })
  const twelve = clockFormat.resolvedOptions().hour12
  const hours = range(0, 23)
  const half = n => Math.floor(n / 12)
  const chooseHour = n => {
    hour = clamp(n, min, max)
    if (!inline && hour === max) minute = 0
    picker.refresh()
  }
  const fields = [
    { name: 'Hours', get: () => hour, set: chooseHour,
      values: () => hours.filter(n => n >= min && n <= max && (!twelve || half(n) === half(hour))),
      format: n => twelve ? String(n % 12 || 12) : pad(n) },
    { name: 'Minutes', get: () => minute, set: n => { minute = n }, format: pad,
      values: () => !inline && hour === max ? [0] : range(0, 59, inline ? 10 : 15) },
  ]
  if (twelve) {
    const period = { name: 'Day period', get: () => half(hour), values: () => [0, 1],
      format: n => n ? 'PM' : 'AM', set: n => chooseHour(n * 12 + hour % 12) }
    if (clockFormat.formatToParts().at(0).type === 'dayPeriod') fields.unshift(period)
    else fields.push(period)
  }
  const picker = rollers(fields, signal)
  return {
    node: picker.node,
    setDay(isToday) {
      min = isToday ? 9 : 0
      chooseHour(hour)
    },
  }
}

function calendar(today, mode, signal, onChange) {
  const cal = element('div', 'pk-calendar')
  const header = element('div', 'pk-calendar-head')
  const body = element('div', 'pk-calendar-body')
  const minimum = mode === 'date' ? inMonth(monthNumber(today) - 1200) : today
  const end = monthNumber(today) + 3
  const maximum = mode === 'calendar' ? inMonth(end, Math.min(today.getDate(), lastDay(end))) :
    inMonth(monthNumber(today) + 1201, 0)
  const min = monthNumber(minimum), max = monthNumber(maximum)
  let shown = monthNumber(today)
  let selected = today
  let choosing = false
  const title = button('pk-month', 'Select month and year', '', () => {
    choosing = !choosing
    render()
  })
  const previous = button('pk-chevron pk-prev', 'Previous month', '', () => browse(-1))
  const next = button('pk-chevron', 'Next month', '', () => browse(1))
  header.append(title, previous, next)
  cal.append(header, body)
  let origin = null
  let ignoreClick = false
  body.onpointerdown = e => {
    if (!e.isPrimary || e.button !== 0) return
    ignoreClick = false
    origin = choosing ? null : e.clientX
  }
  body.onpointerup = e => {
    if (origin == null || !e.isPrimary) return
    const delta = e.clientX - origin
    origin = null
    if (Math.abs(delta) < 32) return
    ignoreClick = true
    browse(delta > 0 ? -1 : 1)
  }
  body.onpointercancel = () => { origin = null }

  function browse(delta) {
    if (choosing || shown + delta < min || shown + delta > max) return
    shown += delta
    render()
    if (!reduced()) body.animate([
      { opacity: .15, transform: `translateX(${delta * 28}px)` },
      { opacity: 1, transform: 'translateX(0)' },
    ], { duration: 255, easing: 'cubic-bezier(.16,.84,.3,1)' })
  }
  function updateTitle() {
    const label = formatMonth.format(inMonth(shown))
    title.textContent = label
    title.setAttribute('aria-label', label + ', select month and year')
    title.setAttribute('aria-expanded', String(choosing))
    previous.hidden = next.hidden = choosing
    previous.disabled = shown <= min
    next.disabled = shown >= max
  }
  function render() {
    updateTitle()
    body.replaceChildren()
    if (choosing) {
      body.append(monthYear(shown, min, max, signal, value => { shown = value; updateTitle() }))
      return
    }
    const grid = element('div', 'pk-days')
    const locale = new Intl.Locale(formatDay.resolvedOptions().locale)
    const weekStart = (locale.getWeekInfo?.().firstDay ?? locale.weekInfo?.firstDay ?? 7) % 7
    for (let i = 0; i < 7; i++) {
      const text = weekdayName.format(new Date(2023, 0, 1 + weekStart + i))
      grid.append(element('span', 'pk-weekday', text.slice(0, 3)))
    }
    const offset = (inMonth(shown).getDay() + 7 - weekStart) % 7
    for (let i = 0; i < offset; i++) grid.append(element('span', ''))
    for (let i = 1; i <= lastDay(shown); i++) {
      const date = inMonth(shown, i)
      const day = button('pk-day', formatDay.format(date), i, e => {
        if (ignoreClick && e.detail) return
        selected = date
        grid.querySelector('[aria-pressed=true]')?.setAttribute('aria-pressed', 'false')
        day.setAttribute('aria-pressed', 'true')
        onChange(date)
      })
      day.disabled = date < minimum || date > maximum
      day.setAttribute('aria-pressed', String(+date === +selected))
      if (+date === +today) day.setAttribute('aria-current', 'date')
      grid.append(day)
    }
    body.append(grid)
  }
  render()
  return cal
}

function popup(host, anchor, contents, label) {
  const shade = element('div', 'pk-shade')
  const card = panel('pk-dialog')
  card.setAttribute('role', 'dialog')
  card.setAttribute('aria-label', label)
  const close = () => {
    shade.hidden = true
    anchor.hidden = false
    anchor.setAttribute('aria-expanded', 'false')
    anchor.focus({ preventScroll: true })
  }
  const heading = element('div', 'pk-heading')
  const dismiss = button('pk-close', 'Close ' + label, '', close)
  heading.append(dismiss, element('strong', '', label))
  card.append(heading, contents)
  shade.append(card)
  shade.hidden = true
  shade.onclick = e => { if (e.target === shade) close() }
  shade.onkeydown = e => {
    if (e.key === 'Escape') {
      e.stopPropagation()
      close()
    }
  }
  anchor.setAttribute('aria-haspopup', 'dialog')
  anchor.setAttribute('aria-expanded', 'false')
  anchor.onclick = () => {
    anchor.hidden = true
    shade.hidden = false
    anchor.setAttribute('aria-expanded', 'true')
    dismiss.focus({ preventScroll: true })
  }
  host.append(anchor, shade)
  return close
}

function datePicker(host, id, signal) {
  const today = new Date()
  today.setHours(12, 0, 0, 0)
  const month = monthNumber(today)
  if (id === 'date') {
    const open = button('pk-field', 'Choose date, ' + formatCompact.format(today), formatCompact.format(today))
    const field = calendar(today, id, signal, day => {
      open.textContent = formatCompact.format(day)
      open.setAttribute('aria-label', 'Choose date, ' + open.textContent)
      close()
    })
    const close = popup(host, open, field, 'Date')
    return
  }
  const base = panel('pk-' + id + '-panel')
  if (id === 'month-year') base.append(monthYear(month, month - 11, month, signal))
  if (id === 'time') base.append(clock(false, signal).node)
  if (id === 'calendar') base.append(calendar(today, id, signal, () => {}))
  if (id === 'date-time') {
    const time = clock(true, signal)
    base.append(calendar(today, id, signal, date => time.setDay(+date === +today)), time.node)
  }
  host.append(base)
}

const toHex = channels => channels.map(n => n.toString(16).padStart(2, '0')).join('').toUpperCase()
const fromHex = hex => hex.match(/../g).map(pair => parseInt(pair, 16))

// Across the spectrum the hue changes by one revolution. The vertical axis
// mixes toward white above the equator and black below it.
function spectrumColor(x, y, saturation = 1) {
  const l = 1 - y
  return [0, 8, 4].map(offset => {
    const k = (offset + x * 12) % 12
    return Math.round(255 * (l - saturation * Math.min(l, 1 - l) * Math.max(-1, Math.min(k - 3, 9 - k, 1))))
  })
}

function colorPicker(host, id) {
  const well = id === 'color-well'
  let rgb = fromHex(well ? '4868E8' : '5775DF')
  let opacity = 100
  const title = well ? 'Calendar color' : 'Accent color'
  const open = button('pk-color-launch' + (well ? ' pk-well' : ''), title, well ? title : 'Edit color')
  open.append(element('span', 'pk-swatch'))
  const editor = element('div', 'pk-editor')
  const tabs = element('div', 'pk-tabs')
  const grid = element('div', 'pk-grid')
  const spectrum = element('div', 'pk-spectrum')
  const mix = element('div', 'pk-mix')
  const views = [grid, spectrum, mix]
  const labels = ['Grid', 'Spectrum', 'Sliders']
  function chooseMode(index) {
    tabs.style.setProperty('--pk-mode', index)
    views.forEach((view, i) => {
      view.hidden = i !== index
      tabs.children[i].setAttribute('aria-pressed', String(i === index))
    })
  }
  labels.forEach((label, i) => tabs.append(button('pk-tab', label, label, () => chooseMode(i))))
  chooseMode(0)

  function swatch(channels) {
    const hex = toHex(channels)
    const item = button('pk-chip', '#' + hex, '', () => { rgb = channels.slice(); update() })
    item.style.backgroundColor = '#' + hex
    item.dataset.hex = hex
    return item
  }
  const hues = [193, 218, 252, 283, 337, 5, 23, 38, 48, 58, 79, 104]
  for (const i of range(0, 11)) grid.append(swatch(Array(3).fill(Math.round(255 * (11 - i) / 11))))
  for (const light of [.16, .24, .32, .42, .51, .61, .71, .81, .91]) {
    for (const hue of hues) grid.append(swatch(spectrumColor(hue / 360, 1 - light, .92)))
  }
  for (const chip of grid.children) chip.tabIndex = -1
  grid.firstElementChild.tabIndex = 0
  grid.onfocusin = e => {
    grid.querySelector('[tabindex="0"]').tabIndex = -1
    e.target.tabIndex = 0
  }
  grid.onkeydown = e => {
    const step = { ArrowUp: -12, ArrowDown: 12, ArrowLeft: -1, ArrowRight: 1 }[e.key]
    if (typeof step !== 'number') return
    e.preventDefault()
    const i = Array.from(grid.children).indexOf(e.target)
    grid.children[clamp(i + step, 0, grid.children.length - 1)].focus()
  }

  let hue = 0, shade = .5
  const cursor = element('span', 'pk-cursor')
  spectrum.tabIndex = 0
  spectrum.setAttribute('role', 'group')
  spectrum.setAttribute('aria-label', 'Spectrum. Use arrow keys to change hue and lightness.')
  spectrum.append(cursor)
  function sample(x, y) {
    hue = clamp(x, 0, 1)
    shade = clamp(y, 0, 1)
    rgb = spectrumColor(hue, shade)
    update()
  }
  function drag(e) {
    const b = spectrum.getBoundingClientRect()
    sample((e.clientX - b.left) / b.width, (e.clientY - b.top) / b.height)
  }
  spectrum.onpointerdown = e => {
    if (!e.isPrimary || e.button !== 0) return
    spectrum.setPointerCapture(e.pointerId)
    drag(e)
  }
  spectrum.onpointermove = e => { if (spectrum.hasPointerCapture(e.pointerId)) drag(e) }
  spectrum.onkeydown = e => {
    const steps = { ArrowUp: [0, -.02], ArrowDown: [0, .02], ArrowLeft: [-.01, 0], ArrowRight: [.01, 0] }
    if (!Object.hasOwn(steps, e.key)) return
    e.preventDefault()
    const [dx, dy] = steps[e.key]
    sample(hue + dx, shade + dy)
  }

  function rangeRow(label, max, onChange) {
    const line = element('label', 'pk-channel')
    const input = element('input', 'pk-range')
    input.type = 'range'
    input.max = max
    input.setAttribute('aria-label', label)
    input.oninput = () => { onChange(input.valueAsNumber); update() }
    const value = element('output', 'pk-number')
    line.append(element('span', '', label), input, value)
    return { line, input, value }
  }
  const channels = ['Red', 'Green', 'Blue'].map((label, i) => {
    const row = rangeRow(label, 255, n => { rgb[i] = n })
    mix.append(row.line)
    return row
  })
  const hexLabel = element('label', 'pk-hex', 'Hex color')
  const hex = element('input', '')
  hex.type = 'text'
  hex.spellcheck = false
  hex.maxLength = 7
  hex.autocomplete = 'off'
  hex.oninput = () => {
    if (!/^#?[0-9a-f]{6}$/i.test(hex.value)) return
    rgb = fromHex(hex.value.replace('#', ''))
    update()
  }
  hex.onblur = () => { hex.value = toHex(rgb) }
  hex.onkeydown = e => { if (e.key === 'Enter') hex.blur() }
  hexLabel.append(hex)
  mix.append(hexLabel)

  const alpha = rangeRow('Opacity', 100, n => { opacity = n })
  alpha.line.classList.add('pk-opacity')
  const palette = element('div', 'pk-palette')
  const preview = element('span', 'pk-preview')
  const add = button('pk-add', 'Save color', '+', () => {
    const current = toHex(rgb)
    const existing = palette.querySelector('[data-hex="' + current + '"]')
    if (existing) existing.remove()
    else palette.lastElementChild.remove()
    add.after(swatch(rgb.slice()))
    update()
  })
  palette.append(preview, add)
  for (const hex of ['007AFF', '34C759', 'FF9500', 'FF3B30', 'AF52DE']) palette.append(swatch(fromHex(hex)))
  editor.append(tabs, ...views, alpha.line, palette)
  popup(host, open, editor, title)

  function update() {
    const color = toHex(rgb)
    host.style.setProperty('--pk-color', '#' + color)
    host.style.setProperty('--pk-alpha', opacity / 100)
    open.setAttribute('aria-label', (well ? title : 'Edit color') + ', #' + color)
    if (hex !== document.activeElement) hex.value = color
    alpha.input.value = opacity
    alpha.value.textContent = opacity + '%'
    channels.forEach(({ input, value }, i) => {
      input.value = value.textContent = rgb[i]
      const edge = n => '#' + toHex(rgb.map((v, j) => i === j ? n : v))
      input.style.background = 'linear-gradient(to right, ' + edge(0) + ',' + edge(255) + ')'
    })
    for (const chip of editor.querySelectorAll('[aria-pressed=true].pk-chip')) chip.setAttribute('aria-pressed', 'false')
    for (const chip of editor.querySelectorAll('[data-hex="' + color + '"]')) chip.setAttribute('aria-pressed', 'true')
    const [r, g, b] = rgb
    const top = Math.max(...rgb), bottom = Math.min(...rgb), spread = top - bottom
    if (spread) {
      const sector = top === r ? (g - b) / spread : top === g ? 2 + (b - r) / spread : 4 + (r - g) / spread
      hue = (sector + 6) % 6 / 6
    }
    shade = 1 - (top + bottom) / 510
    cursor.style.left = hue * 100 + '%'
    cursor.style.top = shade * 100 + '%'
    cursor.style.backgroundColor = '#' + color
  }
  update()
}

export function mountPicker(root, id, signal) {
  if (signal.aborted) return
  const host = element('div', 'picker-demo')
  root.replaceChildren(host)
  signal.addEventListener('abort', () => host.remove(), { once: true })
  if (id === 'color' || id === 'color-well') colorPicker(host, id)
  else if (['timer', 'countdown', 'wheel'].includes(id)) host.append(durationPicker(id, signal))
  else datePicker(host, id, signal)
}
