// Live counterparts of the navigation and presentation scenes in FilmControls.kt.
const symbols = {
  heart: 'M12 20.8C9 18.7 2.1 14 2.1 8.3a5.35 5.35 0 0 1 9.9-2.8 5.35 5.35 0 0 1 9.9 2.8C21.9 14 15 18.7 12 20.8Z',
  play: 'M6 4.3a1.4 1.4 0 0 1 2.15-1.18l12.2 7.7a1.4 1.4 0 0 1 0 2.36l-12.2 7.7A1.4 1.4 0 0 1 6 19.7Z',
  pause: 'M5 5q0-1.5 1.5-1.5h2Q10 3.5 10 5v14q0 1.5-1.5 1.5h-2Q5 20.5 5 19Zm9 0q0-1.5 1.5-1.5h2Q19 3.5 19 5v14q0 1.5-1.5 1.5h-2Q14 20.5 14 19Z',
  check: 'm4.5 12.5 5 5 10-12',
  choose: 'm6.5 9 5.5-5.5L17.5 9m-11 6 5.5 5.5 5.5-5.5',
}
const tracks = [
  'Coastline', 'Sea breeze', 'Pacific light', 'Headlands', 'Driftwood', 'Blue hour',
  'Low tide', 'Montara', 'Cloud cover', 'Waterline', 'Harbor lights', 'Sundown',
  'Afterglow', 'Offshore', 'Moonrise', 'First light', 'Cove', 'Fog on the bridge',
]
const reduceMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches
const focus = element => element.focus({ preventScroll: true })
let serial = 0

function part(tag, classes, content) {
  const node = document.createElement(tag)
  node.className = classes
  if (content != null) node.textContent = content
  return node
}

function icon(name) {
  const node = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
  const path = document.createElementNS(node.namespaceURI, 'path')
  node.setAttribute('viewBox', '0 0 24 24')
  node.setAttribute('aria-hidden', 'true')
  node.classList.add('ly-' + name)
  path.setAttribute('d', symbols[name])
  node.append(path)
  return node
}

function action(classes, text, onClick) {
  const button = part('button', classes, text)
  button.type = 'button'
  button.onclick = onClick
  return button
}

function player(song) {
  const button = action('ly-round ly-glass', null, () => update(!playing))
  let playing = false
  function update(active) {
    playing = active
    button.setAttribute('aria-label', (playing ? 'Pause ' : 'Play ') + song)
    button.setAttribute('aria-pressed', String(playing))
    button.replaceChildren(icon(playing ? 'pause' : 'play'))
  }
  update(false)
  return button
}

function toolbar(hasAction) {
  const bar = part('div', 'ly-toolbar')
  const title = part('div', 'ly-title')
  title.append(
    part('strong', '', hasAction ? 'Now playing' : 'Library'),
    part('span', '', hasAction ? 'Coastline' : 'Field recordings'),
  )
  bar.append(title)
  if (hasAction) {
    const favorite = action('ly-round ly-glass', null, () => {
      const next = favorite.getAttribute('aria-pressed') !== 'true'
      favorite.setAttribute('aria-pressed', String(next))
      if (!reduceMotion()) heart.animate([
        { transform: 'scale(.8)' }, { transform: 'scale(1.22)' }, { transform: 'scale(1)' },
      ], { duration: 365, easing: 'cubic-bezier(.25,.76,.25,1)' })
    })
    const heart = icon('heart')
    favorite.setAttribute('aria-label', 'Favorite')
    favorite.setAttribute('aria-pressed', 'false')
    favorite.append(heart)
    bar.append(favorite)
  }
  return bar
}

function tabHost(host, uid) {
  const container = part('div', 'ly-host')
  const tabList = part('div', 'ly-segments ly-glass')
  const panels = part('div', 'ly-pages ly-glass')
  tabList.setAttribute('role', 'tablist')
  tabList.setAttribute('aria-label', 'Music')
  function choose(next) {
    tabList.style.setProperty('--ly-tab', next)
    tabs.forEach((tab, i) => {
      const active = i === next
      tab.tabIndex = active ? 0 : -1
      tab.setAttribute('aria-selected', String(active))
      const page = panels.children[i]
      page.inert = !active
      page.setAttribute('aria-hidden', String(!active))
    })
  }
  const tabs = ['Library', 'Saved'].map((label, i) => {
    const tab = action('ly-segment', label, () => choose(i))
    tab.id = uid + '-tab-' + i
    tab.setAttribute('role', 'tab')
    tab.setAttribute('aria-controls', uid + '-page-' + i)
    const song = tracks[i]
    const page = part('div', 'ly-page')
    page.id = uid + '-page-' + i
    page.setAttribute('role', 'tabpanel')
    page.setAttribute('aria-labelledby', tab.id)
    page.append(part('span', '', song), player(song))
    panels.append(page)
    tabList.append(tab)
    return tab
  })
  tabList.onkeydown = event => {
    const to = { ArrowLeft: 1 - tabs.indexOf(event.target), ArrowRight: 1 - tabs.indexOf(event.target),
      Home: 0, End: 1 }[event.key]
    if (typeof to !== 'number') return
    event.preventDefault()
    choose(to)
    focus(tabs[to])
  }
  choose(0)
  container.append(tabList, panels)
  host.append(container)
}

function trackList(host, scaffold, signal) {
  const frame = part('div', scaffold ? 'ly-scaffold' : 'ly-track-panel ly-glass')
  const list = part('div', 'ly-tracks')
  list.setAttribute('role', 'group')
  list.setAttribute('aria-label', 'Field recordings')
  let current = null
  for (const [index, track] of tracks.entries()) {
    const item = action('ly-track', null, () => {
      const next = current === item ? null : item
      if (current) update(current, false)
      if (next) update(next, true)
      current = next
    })
    item.append(icon('play'), part('span', '', track), part('small', '', String(index + 1).padStart(2, '0')))
    item.setAttribute('aria-label', track)
    item.setAttribute('aria-pressed', 'false')
    list.append(item)
  }
  function update(node, active) {
    node.firstElementChild.replaceWith(icon(active ? 'pause' : 'play'))
    node.setAttribute('aria-pressed', String(active))
  }
  const rail = part('div', 'ly-scrollbar')
  const thumb = part('div', 'ly-thumb')
  rail.append(thumb)
  rail.setAttribute('aria-hidden', 'true')
  const span = () => list.scrollHeight - list.clientHeight
  function measure() {
    const height = Math.max(26, rail.clientHeight * list.clientHeight / list.scrollHeight)
    thumb.style.height = height + 'px'
    thumb.style.transform = 'translateY(' + (rail.clientHeight - height) *
      (list.scrollTop / Math.max(1, span())) + 'px)'
  }
  list.onscroll = measure
  const resize = new ResizeObserver(measure)
  resize.observe(list)
  signal.addEventListener('abort', () => resize.disconnect(), { once: true })
  frame.append(list, rail)
  if (scaffold) frame.append(toolbar(false))
  host.append(frame)

  // Keep the native flick and focus-scrolling behaviour. The narrow visual
  // indicator has a wider hit area and tracks screen scaling while dragging.
  function scrub(e) {
    const rect = rail.getBoundingClientRect()
    const size = thumb.offsetHeight * rect.height / rail.offsetHeight
    list.scrollTop = span() * (e.clientY - rect.top - size / 2) / Math.max(1, rect.height - size)
  }
  rail.onpointerdown = e => {
    if (e.button !== 0 || !e.isPrimary) return
    rail.setPointerCapture(e.pointerId)
    scrub(e)
  }
  rail.onpointermove = e => { if (rail.hasPointerCapture(e.pointerId)) scrub(e) }
  let drag
  list.onpointerdown = e => {
    if (e.pointerType !== 'mouse' || e.button !== 0) return
    drag = { y: e.clientY, top: list.scrollTop }
  }
  list.onpointermove = e => {
    if (!drag || !(e.buttons & 1)) return
    const delta = drag.y - e.clientY
    if (!list.hasPointerCapture(e.pointerId)) {
      if (Math.abs(delta) < 5) return
      list.setPointerCapture(e.pointerId)
    }
    list.scrollTop = drag.top + delta * list.offsetHeight / list.getBoundingClientRect().height
  }
  list.onpointercancel = list.onpointerup = () => { drag = null }
  list.onkeydown = e => {
    const index = Array.prototype.indexOf.call(list.children, e.target)
    const next = { ArrowDown: index + 1, ArrowUp: index - 1, Home: 0, End: tracks.length - 1 }[e.key]
    if (typeof next !== 'number') return
    e.preventDefault()
    const item = list.children[Math.min(tracks.length - 1, Math.max(0, next))]
    focus(item)
    const top = item.offsetTop - parseFloat(getComputedStyle(list).paddingTop)
    if (top < list.scrollTop) list.scrollTop = top
    if (item.offsetTop + item.offsetHeight > list.scrollTop + list.clientHeight) {
      list.scrollTop = item.offsetTop + item.offsetHeight - list.clientHeight
    }
  }
  let bouncing = false
  list.onwheel = e => {
    const outward = e.deltaY < 0 && list.scrollTop <= 0 || e.deltaY > 0 && list.scrollTop >= span() - 1
    if (!outward || reduceMotion() || bouncing || e.ctrlKey) return
    bouncing = true
    const offset = -Math.sign(e.deltaY) * Math.min(14, Math.abs(e.deltaY) * .14)
    list.animate([{ transform: 'translateY(0)' }, { transform: 'translateY(' + offset + 'px)', offset: .22 },
      { transform: 'translateY(0)' }], { duration: 380, easing: 'ease-out' }).onfinish = () => { bouncing = false }
  }
}

// A preview-local presentation keeps overlays, focus and outside clicks inside the mock device.
function presentation(host, anchor, surface, target) {
  const shade = part('div', 'ly-shade')
  shade.append(surface)
  host.append(shade)
  shade.inert = true
  shade.setAttribute('aria-hidden', 'true')
  anchor.setAttribute('aria-controls', surface.id)
  anchor.setAttribute('aria-expanded', 'false')
  anchor.setAttribute('aria-haspopup', surface.getAttribute('role') === 'alertdialog' ? 'dialog' : surface.getAttribute('role'))
  function show() {
    shade.inert = false
    shade.setAttribute('aria-hidden', 'false')
    anchor.inert = true
    anchor.setAttribute('aria-expanded', 'true')
    focus(target())
  }
  function close() {
    shade.inert = true
    shade.setAttribute('aria-hidden', 'true')
    anchor.inert = false
    anchor.setAttribute('aria-expanded', 'false')
    focus(anchor)
  }
  shade.onclick = e => { if (e.target === shade) close() }
  shade.onkeydown = e => {
    if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      close()
    } else if (e.key === 'Tab') {
      const buttons = [...surface.querySelectorAll('button:not(:disabled)')]
      if (!buttons.length) return
      const index = buttons.indexOf(document.activeElement)
      e.preventDefault()
      focus(buttons[(index + (e.shiftKey ? -1 : 1) + buttons.length) % buttons.length])
    }
  }
  anchor.onclick = show
  return { show, close }
}

function alertDemo(host, uid) {
  const open = action('ly-launch ly-glass', 'Save draft')
  const alert = part('div', 'ly-alert ly-glass')
  alert.id = uid
  alert.setAttribute('role', 'alertdialog')
  alert.setAttribute('aria-labelledby', uid + '-title')
  alert.setAttribute('aria-describedby', uid + '-message')
  const title = part('strong', '', 'Save this draft?')
  title.id = uid + '-title'
  const message = part('span', '', 'You can finish it later.')
  message.id = uid + '-message'
  const controls = part('div', 'ly-decisions')
  const cancel = action('ly-cancel', 'Cancel', () => close())
  const save = action('ly-primary', 'Save', () => {
    open.textContent = 'Saved'
    close()
  })
  controls.append(cancel, save)
  alert.append(title, message, controls)
  host.append(open)
  const { close } = presentation(host, open, alert, () => cancel)
}

function sheetDemo(host, uid) {
  const open = action('ly-launch ly-glass ly-details', 'Details')
  const sheet = part('div', 'ly-sheet ly-glass')
  sheet.id = uid
  sheet.setAttribute('role', 'dialog')
  sheet.setAttribute('aria-label', 'Track details')
  const handle = action('ly-grabber', '')
  const title = part('strong', 'ly-sheet-name', 'Coastline')
  const info = part('span', 'ly-sheet-detail', 'Field recordings · 3 min')
  const done = action('ly-primary', 'Done', () => close())
  sheet.append(handle, title, info, done)
  host.append(open)
  function expand(large) {
    sheet.classList.toggle('ly-large', large)
    handle.setAttribute('aria-label', large ? 'Collapse sheet' : 'Expand sheet')
    handle.setAttribute('aria-expanded', String(large))
  }
  expand(false)
  const { show, close } = presentation(host, open, sheet, () => handle)
  open.onclick = () => {
    expand(false)
    show()
  }
  let drag, ignoreClick = false
  handle.onclick = e => {
    if (ignoreClick && e.detail) return
    expand(!sheet.classList.contains('ly-large'))
  }
  handle.onkeydown = e => {
    if (!['ArrowDown', 'ArrowUp'].includes(e.key)) return
    e.preventDefault()
    if (e.key === 'ArrowDown' && !sheet.classList.contains('ly-large')) close()
    else expand(e.key === 'ArrowUp')
  }
  sheet.onpointerdown = e => {
    if (e.button !== 0 || !e.isPrimary || done.contains(e.target)) return
    ignoreClick = false
    const rect = sheet.getBoundingClientRect()
    const start = new DOMMatrix(getComputedStyle(sheet).transform).m42
    e.target.setPointerCapture(e.pointerId)
    drag = { start, y: e.clientY, ratio: sheet.offsetHeight / rect.height }
  }
  sheet.onpointermove = e => {
    if (!drag || !e.isPrimary || !e.buttons) return
    const delta = (e.clientY - drag.y) * drag.ratio
    if (!ignoreClick) {
      if (Math.abs(delta) < 4) return
      sheet.classList.add('ly-dragging')
      ignoreClick = true
    }
    const y = drag.start + delta
    sheet.style.transform = 'translateY(' + (y < 0 ? y * .15 : y) + 'px)'
  }
  function release(e) {
    if (!drag) return
    const dy = (e.clientY - drag.y) * drag.ratio
    drag = null
    sheet.classList.remove('ly-dragging')
    sheet.style.removeProperty('transform')
    if (e.type !== 'pointerup' || !ignoreClick) return
    if (dy < -32) expand(true)
    if (dy > 42) {
      if (sheet.classList.contains('ly-large') && dy < sheet.offsetHeight * .64) expand(false)
      else close()
    }
  }
  sheet.onpointerup = sheet.onpointercancel = sheet.onlostpointercapture = release
}

const choices = {
  select: ['Small', 'Medium', 'Large'],
  menu: ['Newest', 'Oldest', 'Title'],
  'menu-item': ['Pin to top', 'Add to favorites'],
  'menu-separator': ['All tracks', 'Favorites', 'Clear filter'],
}

function menuDemo(host, id, uid) {
  const options = choices[id]
  const select = id === 'select'
  let selected = select ? 1 : id === 'menu-item' ? -1 : 0
  const anchor = action((select ? 'ly-select' : 'ly-launch ly-glass'), '')
  const display = part('span', '')
  anchor.append(display)
  if (select) {
    anchor.append(icon('choose'))
    const field = part('div', 'ly-size ly-glass')
    field.append(part('span', '', 'Size'), anchor)
    host.append(field)
  } else host.append(anchor)
  const menu = part('div', 'ly-menu ly-glass' + (select ? ' ly-options' : ''))
  menu.id = uid
  menu.setAttribute('role', select ? 'listbox' : 'menu')
  menu.setAttribute('aria-label', ({ select: 'Size', menu: 'Sort order', 'menu-item': 'Options', 'menu-separator': 'Filter' })[id])
  const rows = options.map((value, i) => {
    const clear = id === 'menu-separator' && i === 2
    if (clear) {
      const separator = part('div', 'ly-rule')
      separator.setAttribute('role', 'separator')
      menu.append(separator)
    }
    const row = action('ly-option', '', () => {
      selected = clear ? 0 : i
      update()
      close()
    })
    row.setAttribute('role', select ? 'option' : clear ? 'menuitem' : 'menuitemradio')
    row.append(icon('check'), part('span', '', value))
    menu.append(row)
    return row
  })
  function update() {
    const name = options[selected] ?? 'Options'
    display.textContent = name
    if (select) anchor.setAttribute('aria-label', 'Size, ' + name)
    rows.forEach((row, i) => {
      if (row.getAttribute('role') !== 'menuitem') {
        row.setAttribute(select ? 'aria-selected' : 'aria-checked', String(i === selected))
      }
      row.tabIndex = i === Math.max(0, selected) ? 0 : -1
    })
  }
  update()
  const { show, close } = presentation(host, anchor, menu, () => rows[Math.max(0, selected)])
  anchor.onkeydown = e => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      show()
      focus(e.key === 'ArrowDown' ? rows[0] : rows.at(-1))
    }
  }
  menu.onkeydown = e => {
    const i = rows.indexOf(e.target)
    const count = rows.length
    let next = { Home: 0, End: count - 1, ArrowDown: (i + 1) % count,
      ArrowUp: (i + count - 1) % count }[e.key]
    if (e.key.length === 1 && /[a-z]/i.test(e.key) && !e.metaKey && !e.ctrlKey) {
      next = options.findIndex(label => label.toLowerCase().startsWith(e.key.toLowerCase()))
    }
    if (!rows[next]) return
    e.preventDefault()
    focus(rows[next])
  }
}

export function mountLayer(root, id, signal) {
  if (signal.aborted) return
  const host = part('div', 'layer-demo')
  const uid = 'ld-layer-' + ++serial
  root.replaceChildren(host)
  signal.addEventListener('abort', () => host.remove(), { once: true })
  switch (id) {
    case 'toolbar': host.append(toolbar(true)); break
    case 'tab-host': tabHost(host, uid); break
    case 'scaffold':
    case 'list': trackList(host, id === 'scaffold', signal); break
    case 'alert': alertDemo(host, uid); break
    case 'sheet': sheetDemo(host, uid); break
    default:
      if (Object.hasOwn(choices, id)) menuDemo(host, id, uid)
  }
}
