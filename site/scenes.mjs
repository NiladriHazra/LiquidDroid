// Interactive counterparts of the Android FilmNative scenes. No device or network access.
const stops = ['Monterey', 'Carmel', 'Big Sur', 'Morro Bay']
const clamp = (value, low, high) => Math.min(high, Math.max(low, value))
const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches
const focus = element => element.focus({preventScroll: true})
const paths = {
  play: 'M7 4.6v14.8a1 1 0 0 0 1.5.9l11.3-7.4a1 1 0 0 0 0-1.8L8.5 3.7A1 1 0 0 0 7 4.6Z',
  pause: 'M6 5q0-1 1-1h2q1 0 1 1v14q0 1-1 1H7q-1 0-1-1Zm8 0q0-1 1-1h2q1 0 1 1v14q0 1-1 1h-2q-1 0-1-1Z',
  quiet: 'M4 9h4l5-4v14l-5-4H4Z',
  volume: 'M2 9h4l5-4v14l-5-4H2ZM15 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14',
  pin: 'M14 3l7 7m-6-6-6 5-5 1 10 10 1-5 5-6M9 15l-6 6',
  trash: 'M4 6h16M9 3h6M6 6l1 14q0 1 1 1h8q1 0 1-1l1-14M10 10v7m4-7v7',
  grip: 'M4 7h16M4 12h16M4 17h16',
  up: 'm6 15 6-6 6 6',
  down: 'm6 9 6 6 6-6',
  close: 'M6 6l12 12M6 18 18 6',
  check: 'm4 12 5 5L20 6',
  replay: 'M4 4v6h6M4.4 10a8 8 0 1 1 .5 6',
  film: 'M4 4h16q2 0 2 2v12q0 2-2 2H4q-2 0-2-2V6q0-2 2-2ZM7 4v16M17 4v16M2 9h5m-5 6h5m10-6h5m-5 6h5',
  photo: 'M5 4h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V6q0-2 2-2Zm-2 12 5-5 5 5 3-3 5 5M15 8a1 1 0 1 0 2 0 1 1 0 1 0-2 0',
  sunset: 'M2 16h20M5 20h14m-12-4a5 5 0 0 1 10 0M12 3v4M3 7l3 3m15-3-3 3',
  location: 'M19.5 10c0 5-7.5 12-7.5 12S4.5 15 4.5 10a7.5 7.5 0 0 1 15 0ZM9.5 10a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0',
  search: 'M17 10A7 7 0 1 1 3 10a7 7 0 0 1 14 0Zm-2 5 6 6',
  folder: 'M2 7V5q0-1 1-1h6l2 3h10q1 0 1 1v11q0 1-1 1H3q-1 0-1-1ZM2 10h20',
  heart: 'M12 21C3 15 2 11 2 8a5.5 5.5 0 0 1 10-3 5.5 5.5 0 0 1 10 3c0 3-1 7-10 13Z',
}

function el(tag, cls, ...children) {
  const node = document.createElement(tag)
  if (cls) node.className = cls
  node.append(...children)
  return node
}

function icon(name) {
  const ns = 'http://www.w3.org/2000/svg'
  const svg = document.createElementNS(ns, 'svg')
  svg.setAttribute('viewBox', '0 0 24 24')
  svg.setAttribute('aria-hidden', 'true')
  svg.setAttribute('class', 'sc-icon sc-i-' + name)
  const line = document.createElementNS(ns, 'path')
  line.setAttribute('d', paths[name])
  svg.append(line)
  return svg
}

function button(cls, label, ...children) {
  const node = el('button', cls, ...children)
  node.type = 'button'
  node.setAttribute('aria-label', label)
  return node
}

function status(cls = 'sc-hidden') {
  const node = el('div', cls)
  node.setAttribute('role', 'status')
  return node
}

function mountContext(host, signal) {
  const on = (node, event, fn, options = {}) => node.addEventListener(event, fn, {...options, signal})
  const timers = new Set()
  function later(fn, ms) {
    const handle = setTimeout(() => {
      timers.delete(handle)
      if (!signal.aborted) fn()
    }, ms)
    timers.add(handle)
  }

  // Track the active pointer only. A normal tap keeps its native click, focus and keyboard behavior.
  function drag(node, axis, handlers) {
    let start
    let consumed = false
    const primary = axis === 'x' ? 'clientX' : 'clientY'
    const secondary = axis === 'x' ? 'clientY' : 'clientX'
    on(node, 'pointerdown', event => {
      if (!event.isPrimary || event.button !== 0 || start) return
      consumed = false
      start = {id: event.pointerId, point: event[primary], cross: event[secondary]}
      const owner = event.target.closest('button') ?? node
      owner.setPointerCapture(event.pointerId)
    })
    on(node, 'pointermove', event => {
      if (start?.id !== event.pointerId) return
      const delta = event[primary] - start.point
      const cross = event[secondary] - start.cross
      if (!consumed) {
        if (Math.max(Math.abs(delta), Math.abs(cross)) < 6) return
        if (Math.abs(cross) > Math.abs(delta)) {
          start = null
          return
        }
        consumed = true
        node.classList.add('sc-dragging')
        handlers.start?.()
      }
      handlers.move(delta)
    })
    const finish = event => {
      if (start?.id !== event.pointerId) return
      const delta = event[primary] - start.point
      start = null
      if (!consumed) return
      node.classList.remove('sc-dragging')
      handlers.end(delta, event.type !== 'pointerup')
    }
    for (const name of ['pointerup', 'pointercancel', 'lostpointercapture']) on(node, name, finish)
    on(node, 'click', event => {
      if (consumed && event.detail > 0) {
        event.preventDefault()
        event.stopImmediatePropagation()
      }
      consumed = false
    }, {capture: true})
  }
  signal.addEventListener('abort', () => {
    timers.forEach(clearTimeout)
    host.getAnimations?.({subtree: true}).forEach(animation => animation.cancel())
    host.remove()
  }, {once: true})
  return {host, on, later, drag, signal}
}

function soundscape({host, on, drag}) {
  const stack = el('div', 'sc-stack')
  const bars = el('span', 'sc-bars')
  bars.setAttribute('aria-hidden', 'true')
  const lengths = [4, 10, 17, 6, 12, 22, 28, 20, 11, 18, 12, 5, 9, 20, 31, 18, 11, 13, 21, 10, 6, 13, 6]
  lengths.forEach((length, index) => {
    const bar = el('i')
    bar.style.height = length + 'px'
    bar.style.animationDelay = (-index * .137) + 's'
    bars.append(bar)
  })
  const playing = el('span', 'sc-disc')
  const name = el('span')
  const tile = button('sc-glass sc-track', 'Pause ocean waves', playing, name, bars)
  const volume = el('input', 'sc-volume-input')
  volume.type = 'range'
  volume.min = 0
  volume.max = 100
  volume.value = 25
  volume.setAttribute('aria-label', 'Volume')
  const level = el('span', 'sc-level', icon('quiet'), icon('volume'), volume)
  const toggle = button('sc-switch', 'Play sounds', el('span'))
  toggle.setAttribute('role', 'switch')
  const settings = el('div', 'sc-panel sc-sound',
    el('div', 'sc-volume', level),
    el('div', 'sc-line', 'Play sounds', toggle))
  function setSound(active) {
    toggle.setAttribute('aria-checked', String(active))
    tile.setAttribute('aria-label', active ? 'Pause ocean waves' : 'Play ocean waves')
    tile.classList.toggle('sc-paused', !active)
    name.textContent = active ? 'Ocean waves' : 'Paused'
    playing.replaceChildren(icon(active ? 'pause' : 'play'))
  }
  function setVolume() {
    level.style.setProperty('--volume', volume.value + '%')
    volume.setAttribute('aria-valuetext', volume.value + '%')
    bars.style.opacity = String(.28 + .72 * Number(volume.value) / 100)
  }
  const flip = () => setSound(toggle.getAttribute('aria-checked') !== 'true')
  on(tile, 'click', flip)
  on(toggle, 'click', flip)
  drag(toggle, 'x', {
    move(delta) { toggle.style.setProperty('--thumb', clamp((toggle.getAttribute('aria-checked') === 'true' ? 17 : 0) + delta, 0, 17) + 'px') },
    end(delta, canceled) {
      toggle.style.removeProperty('--thumb')
      if (!canceled && Math.abs(delta) > 8) setSound(delta > 0)
    },
  })
  on(volume, 'input', setVolume)
  setSound(true)
  setVolume()
  stack.append(tile, settings)
  host.append(stack)
}

function editor({host, on}) {
  const field = el('input', 'sc-field')
  field.type = 'text'
  field.value = 'Morning on the coast'
  field.setAttribute('aria-label', 'Name')
  field.autocomplete = 'off'
  const clear = button('sc-small sc-clear', 'Clear name', icon('close'))
  const strip = el('div', 'sc-commands sc-glass')
  const info = status('sc-edit-status')
  const commands = ['Select All', 'Cut', 'Copy', 'Paste'].map(label => button('', label, label))
  for (const action of commands.slice(1)) {
    action.title = 'Uses the preview’s temporary copy buffer'
    action.setAttribute('aria-description', action.title)
  }
  strip.append(...commands)
  // The demo's copy buffer is local. Browser keyboard shortcuts still work inside the input.
  let buffer = ''
  const update = () => {
    const empty = field.value === ''
    const selected = field.selectionStart !== field.selectionEnd
    clear.hidden = empty
    commands[0].disabled = empty
    commands[1].disabled = commands[2].disabled = !selected
    commands[3].disabled = !buffer
  }
  for (const event of ['select', 'input', 'click', 'keyup', 'pointerup']) on(field, event, update)
  on(field, 'input', () => { info.textContent = '' })
  on(field, 'keydown', event => {
    if (event.key === 'Enter') field.blur()
  })
  on(clear, 'click', () => {
    field.value = ''
    info.textContent = ''
    focus(field)
    update()
  })
  commands.forEach((command, index) => {
    on(command, 'pointerdown', event => event.preventDefault())
    on(command, 'click', () => {
      focus(field)
      if (index === 0) {
        field.select()
      } else if (index === 3) {
        field.setRangeText(buffer, field.selectionStart, field.selectionEnd, 'end')
        info.textContent = 'Pasted'
      } else {
        buffer = field.value.slice(field.selectionStart, field.selectionEnd)
        if (index === 1) field.setRangeText('', field.selectionStart, field.selectionEnd, 'end')
        info.textContent = index === 1 ? 'Cut in preview' : 'Copied in preview'
      }
      update()
    })
  })
  host.append(el('div', 'sc-stack sc-edit', strip, el('div', 'sc-panel',
    el('div', 'sc-label', 'Name', info), el('div', 'sc-textbox', field, clear))))
  update()
}

function emptyState(title, detail, action, kind) {
  return el('div', 'sc-panel sc-empty', icon(kind), el('strong', '', title), el('p', '', detail), action)
}

function swipe({host, on, drag}) {
  const list = el('div', 'sc-panel sc-list sc-swipe')
  const group = el('div', 'sc-stack', el('div', 'sc-label', 'California'), list)
  const restore = button('sc-primary', 'Restore', 'Restore')
  const empty = emptyState('No saved places', 'Show your original list.', restore, 'location')
  const info = status()
  host.append(group, empty, info)
  empty.hidden = true
  let active = null

  const rows = stops.map(place => {
    const pin = button('sc-choice sc-leading', 'Pin ' + place, icon('pin'), el('span', '', 'Pin'))
    const remove = button('sc-choice sc-trailing', 'Remove ' + place, icon('trash'), 'Remove')
    const detail = el('small')
    const arrow = icon('pin')
    const main = button('sc-swipe-face sc-line', place, el('span', 'sc-pair', place, detail), arrow)
    main.setAttribute('aria-keyshortcuts', 'ArrowLeft ArrowRight Escape Delete')
    main.setAttribute('aria-description', 'Tap to pin. Swipe left to remove or right to pin.')
    const row = el('div', 'sc-swipe-row', pin, remove, main)
    list.append(row)
    let offset = 0
    let pinned = false
    let origin = 0
    const width = 82
    function reveal(delta) {
      if (active && active !== reveal) active(0)
      offset = delta
      active = delta ? reveal : null
      main.style.setProperty('--swipe', delta + 'px')
      pin.inert = delta <= 0
      remove.inert = delta >= 0
      main.setAttribute('aria-expanded', String(delta !== 0))
    }
    function update() {
      detail.textContent = pinned ? 'Pinned' : 'Pacific Coast'
      pin.lastElementChild.textContent = pinned ? 'Unpin' : 'Pin'
      pin.setAttribute('aria-label', pin.lastElementChild.textContent + ' ' + place)
      arrow.classList.toggle('sc-on', pinned)
      main.setAttribute('aria-pressed', String(pinned))
    }
    function toggle() {
      pinned = !pinned
      update()
      reveal(0)
      info.textContent = place + (pinned ? ' pinned' : ' unpinned')
      focus(main)
    }
    function discard() {
      reveal(0)
      row.hidden = true
      info.textContent = 'Removed ' + place
      const next = list.querySelector('.sc-swipe-row:not([hidden]) .sc-swipe-face')
      group.hidden = !next
      empty.hidden = Boolean(next)
      focus(next ?? restore)
    }
    on(main, 'click', () => offset ? reveal(0) : toggle())
    on(pin, 'click', toggle)
    on(remove, 'click', discard)
    on(row, 'keydown', event => {
      if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
        const left = event.key === 'ArrowLeft'
        reveal(left ? -width : width)
        focus(left ? remove : pin)
      } else if (event.key === 'Delete') discard()
      else if (event.key === 'Escape') {
        reveal(0)
        focus(main)
      } else return
      event.preventDefault()
    })
    drag(main, 'x', {
      start() { origin = offset },
      move(delta) { reveal(clamp(origin + delta, -width, width)) },
      end(delta, canceled) {
        if (canceled) return reveal(origin)
        const distance = origin + delta
        reveal(Math.abs(distance) > width / 3 ? Math.sign(distance) * width : 0)
      },
    })
    update()
    reveal(0)
    return () => {
      row.hidden = false
      pinned = false
      update()
      reveal(0)
    }
  })
  on(restore, 'click', () => {
    rows.forEach(reset => reset())
    group.hidden = false
    empty.hidden = true
    focus(list.querySelector('.sc-swipe-face'))
  })
}

function reorder({host, on, drag}) {
  const list = el('ol', 'sc-panel sc-list sc-sort')
  const info = status()
  const stack = el('div', 'sc-stack', el('div', 'sc-label', 'Stops'), list, info)
  host.append(stack)
  const rows = []
  let moving = null
  function closeTools() {
    for (const row of rows) {
      row.tools.hidden = true
      row.handle.setAttribute('aria-expanded', 'false')
    }
  }
  function sync() {
    rows.forEach((row, index) => {
      row.number.textContent = String(index + 1)
      row.handle.setAttribute('aria-label', `Move ${row.name}, stop ${index + 1} of ${rows.length}`)
      row.up.disabled = index === 0
      row.down.disabled = index === rows.length - 1
      row.node.style.removeProperty('transform')
    })
  }
  function move(row, to) {
    const from = rows.indexOf(row)
    rows.splice(from, 1)
    rows.splice(to, 0, row)
    list.insertBefore(row.node, rows[to + 1]?.node ?? null)
    sync()
    focus(row.handle)
    info.textContent = `${row.name} is stop ${to + 1} of ${rows.length}`
  }
  for (const name of stops) {
    const number = el('span', 'sc-number')
    const handle = button('sc-sort-handle', 'Move ' + name, number, el('span', '', name), icon('grip'))
    handle.setAttribute('aria-keyshortcuts', 'ArrowUp ArrowDown Home End')
    handle.setAttribute('aria-description', 'Drag, use arrow keys or tap to show move controls.')
    const up = button('sc-small', 'Move ' + name + ' up', icon('up'))
    const down = button('sc-small', 'Move ' + name + ' down', icon('down'))
    const tools = el('div', 'sc-sort-tools', up, down)
    const node = el('li', '', handle, tools)
    const row = {node, handle, number, name, tools, up, down}
    rows.push(row)
    list.append(node)
    on(up, 'click', () => move(row, rows.indexOf(row) - 1))
    on(down, 'click', () => move(row, rows.indexOf(row) + 1))
    on(handle, 'click', () => {
      const show = tools.hidden
      closeTools()
      tools.hidden = !show
      handle.setAttribute('aria-expanded', String(show))
    })
    on(node, 'keydown', event => {
      if (moving) return
      if (event.key === 'Escape') {
        closeTools()
        focus(handle)
        return
      }
      const from = rows.indexOf(row)
      const to = {ArrowUp: from - 1, ArrowDown: from + 1, Home: 0, End: rows.length - 1}[event.key]
      if (!Number.isInteger(to)) return
      event.preventDefault()
      move(row, clamp(to, 0, rows.length - 1))
    })
    let from, destination, height
    drag(handle, 'y', {
      start() {
        moving = row
        closeTools()
        from = destination = rows.indexOf(row)
        height = node.getBoundingClientRect().height
        node.classList.add('sc-lift')
      },
      move(delta) {
        const shift = clamp(delta, -from * height, (rows.length - 1 - from) * height)
        destination = from + Math.round(shift / height)
        rows.forEach((item, index) => {
          const amount = index === from ? shift :
            index > from && index <= destination ? -height :
              index < from && index >= destination ? height : 0
          item.node.style.transform = `translateY(${amount}px)`
        })
      },
      end(_, canceled) {
        moving = null
        node.classList.remove('sc-lift')
        // Clear all preview translations with the reorder in one layout.
        list.classList.add('sc-settled')
        move(row, canceled ? from : destination)
        void list.offsetHeight
        list.classList.remove('sc-settled')
      },
    })
  }
  closeTools()
  sync()
}

function progress({host, on, later, signal}) {
  const amount = el('span', 'sc-percent')
  const replay = button('sc-small', 'Replay export', icon('replay'))
  const line = el('div', 'sc-export-title', icon('film'), 'Coastline.mov', amount)
  const fill = el('div', 'sc-fill')
  const rail = el('div', 'sc-rail', fill)
  rail.setAttribute('role', 'progressbar')
  rail.setAttribute('aria-label', 'Coastline.mov')
  const result = status('sc-activity')
  host.append(el('div', 'sc-panel sc-export', line, rail, el('div', 'sc-line', result, replay)))
  let frame, run = 0
  function update(percent) {
    amount.textContent = percent + '%'
    fill.style.transform = `scaleX(${percent / 100})`
    rail.setAttribute('aria-valuenow', String(percent))
  }
  function start() {
    cancelAnimationFrame(frame)
    const key = ++run
    result.replaceChildren(el('i', 'sc-spinner'), 'Saving video')
    update(8)
    later(() => {
      if (key !== run) return
      const start = performance.now()
      function render(time) {
        if (signal.aborted) return
        const t = reduced() ? 1 : clamp((time - start) / 1900, 0, 1)
        update(Math.floor(8 + 92 * t * t * (3 - 2 * t)))
        if (t < 1) frame = requestAnimationFrame(render)
        else result.replaceChildren(icon('check'), 'Saved to Photos')
      }
      frame = requestAnimationFrame(render)
    }, 650)
  }
  signal.addEventListener('abort', () => cancelAnimationFrame(frame), {once: true})
  on(replay, 'click', start)
  start()
}

function refresh({host, on, drag, later}) {
  const refresh = button('sc-small', 'Refresh album', icon('replay'))
  const list = el('div', 'sc-panel sc-list sc-album')
  const spinner = el('div', 'sc-pull', el('i', 'sc-spinner'))
  const group = el('div', 'sc-stack sc-refresh', el('div', 'sc-label', 'Pacific Coast', refresh), spinner, list)
  const info = status()
  host.append(group, info)
  const albums = [
    ['Sunset at Big Sur', 'Just now', '4 photos'],
    ['Point Lobos', 'Yesterday', '12 photos'],
    ['Carmel Beach', 'Friday', '8 photos'],
  ]
  const rows = albums.map(([name, date, count]) => {
    const detail = el('small', '', date)
    const row = button('sc-line', name + ', ' + date, el('span', 'sc-thumb', icon('photo')), el('span', 'sc-pair', name, detail))
    on(row, 'click', () => {
      rows.forEach((other, i) => {
        const text = albums[i][other === row ? 2 : 1]
        other.querySelector('small').textContent = text
        other.setAttribute('aria-label', albums[i][0] + ', ' + text)
      })
    })
    list.append(row)
    return row
  })
  rows[0].hidden = true
  let busy = false
  function pulled(distance) {
    group.style.setProperty('--pull', distance + 'px')
    group.style.setProperty('--show', String(Math.min(1, distance / 38)))
  }
  function load() {
    if (busy) return
    busy = true
    refresh.disabled = true
    list.setAttribute('aria-busy', 'true')
    info.textContent = 'Refreshing album'
    pulled(40)
    later(() => {
      rows[0].hidden = false
      info.textContent = 'Album updated. Sunset at Big Sur, just now.'
      list.setAttribute('aria-busy', 'false')
      busy = false
      refresh.disabled = false
      pulled(0)
    }, 680)
  }
  on(refresh, 'click', load)
  drag(list, 'y', {
    move(delta) {
      if (!busy) pulled(clamp(delta * .56, 0, 60))
    },
    end(delta, canceled) {
      if (busy) return
      if (!canceled && delta >= 70) load()
      else pulled(0)
    },
  })
}

function messages({host, on}) {
  const chat = el('div', 'sc-stack sc-chat')
  chat.setAttribute('role', 'group')
  chat.setAttribute('aria-label', 'Conversation')
  const incoming = button('sc-bubble', 'Meet at the beach?', 'Meet at the beach?')
  const outgoing = button('sc-bubble sc-out', 'Just before sunset', 'Just before sunset')
  const reply = button('sc-bubble', 'See you there!', 'See you there!')
  const info = status()
  let sender
  function show(active) {
    reply.hidden = !active
    incoming.setAttribute('aria-expanded', String(active))
    outgoing.setAttribute('aria-expanded', String(active))
    info.textContent = active ? 'See you there!' : ''
  }
  for (const bubble of [incoming, outgoing]) {
    on(bubble, 'click', () => {
      sender = bubble
      show(true)
    })
  }
  on(reply, 'click', () => {
    show(false)
    focus(sender)
  })
  show(false)
  chat.append(incoming, outgoing, reply, info)
  host.append(chat)
}

function postcards({host, on, drag}) {
  const stack = el('div', 'sc-stack sc-postcards')
  const title = status('sc-place-name')
  const card = button('sc-glass sc-postcard', 'Next postcard', icon('location'), title)
  const dots = el('div', 'sc-glass sc-dots')
  dots.setAttribute('role', 'group')
  dots.setAttribute('aria-label', 'Stops')
  let current = 0
  function go(index) {
    const next = (index + stops.length) % stops.length
    const name = stops[next]
    title.textContent = name
    if (next !== current && !reduced()) {
      title.getAnimations().forEach(animation => animation.cancel())
      title.animate([
        {opacity: .3, transform: 'translateY(5px)'},
        {opacity: 1, transform: 'translateY(0)'},
      ], {duration: 230, easing: 'ease-out'})
    }
    current = next
    card.setAttribute('aria-label', `${name}, show next postcard`)
    card.dataset.stop = String(next)
    buttons.forEach((dot, i) => dot.setAttribute('aria-current', i === next ? 'page' : 'false'))
  }
  const buttons = stops.map((name, i) => {
    const dot = button('', name)
    on(dot, 'click', () => go(i))
    dots.append(dot)
    return dot
  })
  on(stack, 'keydown', event => {
    if (!['ArrowRight', 'ArrowLeft', 'Home', 'End'].includes(event.key)) return
    event.preventDefault()
    go({ArrowRight: current + 1, ArrowLeft: current - 1, Home: 0, End: stops.length - 1}[event.key])
    if (dots.contains(event.target)) focus(buttons[current])
  })
  on(card, 'click', () => go(current + 1))
  drag(card, 'x', {
    move(delta) { card.style.setProperty('--offset', clamp(delta * .25, -32, 32) + 'px') },
    end(delta, canceled) {
      card.style.removeProperty('--offset')
      if (!canceled && Math.abs(delta) > 34) go(current - Math.sign(delta))
    },
  })
  go(0)
  stack.append(card, dots)
  host.append(stack)
}

function popover({host, on}) {
  const anchor = button('sc-glass sc-tip-button', 'Golden hour', icon('sunset'), 'Golden hour', icon('down'))
  const tip = el('div', 'sc-panel sc-popover', 'Warm, soft light just before sunset.')
  const box = el('div', 'sc-tip', anchor, tip)
  tip.setAttribute('role', 'status')
  function setOpen(open) {
    tip.hidden = !open
    anchor.setAttribute('aria-expanded', String(open))
  }
  on(anchor, 'click', () => setOpen(tip.hidden))
  on(document, 'pointerdown', event => {
    if (!tip.hidden && !box.contains(event.target)) setOpen(false)
  })
  on(box, 'focusout', event => {
    if (!box.contains(event.relatedTarget)) setOpen(false)
  })
  on(box, 'keydown', event => {
    if (event.key === 'Escape') setOpen(false)
  })
  setOpen(false)
  host.append(box)
}

function places({host, on}, searchMode) {
  const saved = new Set()
  const panel = el('div', 'sc-panel sc-list sc-places')
  const info = status()
  const stack = el('div', 'sc-stack sc-library')
  const heading = el('div', 'sc-label', 'California')
  const entries = stops.map(place => {
    const label = el('small')
    const row = button('sc-line', place, place, label, icon('heart'))
    on(row, 'click', () => {
      if (saved.has(place)) saved.delete(place)
      else saved.add(place)
      update()
      if (row.hidden) focus(input.closest('.sc-find')?.hidden ? opener : input)
    })
    panel.append(row)
    return row
  })
  const input = el('input', 'sc-field')
  const clear = button('sc-small sc-clear', 'Clear text', icon('close'))
  const token = button('sc-chip', 'Remove Favorites filter', 'Favorites', icon('close'))
  const enable = button('sc-small', 'Show Favorites', icon('heart'))
  const opener = button('sc-panel sc-open-search', 'Search places', icon('search'))
  const reset = button('sc-primary', 'Clear search', 'Clear search')
  const empty = emptyState('No matches', 'Try another place.', reset, 'search')
  let filtered = searchMode

  function update() {
    const query = input.value.trim().toLowerCase()
    let count = 0
    entries.forEach((row, index) => {
      const place = stops[index]
      const favorite = saved.has(place)
      row.hidden = !place.toLowerCase().includes(query) || (filtered && place !== 'Big Sur' && !favorite)
      if (!row.hidden) count++
      row.setAttribute('aria-pressed', String(favorite))
      row.querySelector('small').textContent = favorite ? (searchMode ? 'Saved' : 'Favorite') : ''
    })
    clear.hidden = !input.value
    token.hidden = !filtered
    enable.hidden = filtered
    panel.hidden = heading.hidden = count === 0
    empty.hidden = count > 0
    info.textContent = count + (count === 1 ? ' place' : ' places')
  }

  if (searchMode) {
    input.type = 'search'
    input.placeholder = 'Search places'
    input.setAttribute('aria-label', 'Search places')
    input.autocomplete = 'off'
    const closer = button('sc-small sc-close-search', 'Close search', icon('close'))
    const bar = el('div', 'sc-panel sc-find', icon('search'), input, clear, closer)
    const field = el('div', 'sc-find-bar', opener, bar)
    opener.setAttribute('aria-expanded', 'false')
    bar.hidden = true
    function expand(open) {
      bar.hidden = !open
      opener.hidden = open
      opener.setAttribute('aria-expanded', String(open))
      if (!open) {
        input.value = ''
        update()
      }
      focus(open ? input : opener)
    }
    on(opener, 'click', () => expand(true))
    on(closer, 'click', () => expand(false))
    on(field, 'keydown', event => {
      if (event.defaultPrevented || event.key !== 'Escape') return
      event.preventDefault()
      expand(false)
    })
    function clearQuery() {
      input.value = ''
      update()
      focus(input)
    }
    on(input, 'input', update)
    on(input, 'keydown', event => {
      if (event.key === 'Escape' && input.value) {
        event.preventDefault()
        clearQuery()
      }
      if (event.key === 'Enter' || event.key === 'ArrowDown') {
        event.preventDefault()
        focus(entries.find(row => !row.hidden) ?? reset)
      }
    })
    on(stack, 'keydown', event => {
      if (event.key === 'Escape' && !bar.hidden) expand(false)
    })
    on(clear, 'click', clearQuery)
    on(reset, 'click', clearQuery)
    for (const item of [token, enable]) {
      on(item, 'click', () => {
        filtered = item === enable
        update()
        focus(bar.hidden ? (filtered ? token : enable) : input)
      })
    }
    stack.classList.add('sc-results')
    stack.append(token)
    heading.append(enable)
    host.append(field)
  } else {
    const open = button('sc-primary', 'Browse places', 'Browse places')
    const start = emptyState('No favorites yet', 'Save a place to find it here.', open, 'heart')
    stack.hidden = true
    host.append(start)
    on(open, 'click', () => {
      start.hidden = true
      stack.hidden = false
      focus(entries[0])
    })
  }
  stack.append(heading, panel, empty, info)
  host.append(stack)
  update()
}

function actions({host, on}) {
  const trigger = button('sc-panel sc-move', 'Move track', icon('folder'), 'Move track', icon('down'))
  trigger.setAttribute('aria-haspopup', 'dialog')
  const caption = status('sc-folder-caption sc-glass')
  const controls = el('div', 'sc-stack sc-move-stack', trigger, caption)
  const showFolder = name => { caption.textContent = 'Folder · ' + name }
  showFolder('Favorites')
  const sheet = el('div', 'sc-sheet')
  sheet.setAttribute('role', 'dialog')
  sheet.setAttribute('aria-modal', 'true')
  sheet.setAttribute('aria-label', 'Move track')
  const menu = el('div', 'sc-panel', el('strong', '', 'Move track'))
  const cancel = button('sc-panel', 'Cancel', 'Cancel')
  sheet.append(el('div', 'sc-sheet-content', menu, cancel))
  sheet.hidden = true
  host.append(controls, sheet)
  const close = () => {
    sheet.hidden = true
    controls.inert = false
    focus(trigger)
  }
  const choices = ['Favorites', 'Archive'].map(name => {
    const item = button('', name, name)
    on(item, 'click', () => {
      close()
      showFolder(name)
    })
    menu.append(item)
    return item
  })
  const buttons = [...choices, cancel]
  on(cancel, 'click', close)
  on(sheet, 'click', event => { if (event.target === sheet) close() })
  on(sheet, 'keydown', event => {
    if (event.key === 'Escape') {
      event.preventDefault()
      close()
    } else if (event.key === 'Tab' || event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      const step = event.shiftKey || event.key === 'ArrowUp' ? -1 : 1
      focus(buttons[(buttons.indexOf(document.activeElement) + step + buttons.length) % buttons.length])
    }
  })
  on(trigger, 'click', () => {
    controls.inert = true
    sheet.hidden = false
    focus(choices[0])
  })
}

const demos = {
  native: soundscape, editor, swipe, reorder, progress, refresh, message: messages,
  'page-control': postcards, popover, search: ctx => places(ctx, true), actions,
  unavailable: ctx => places(ctx, false),
}

export function mountScene(root, id, signal) {
  if (signal.aborted) return
  if (!Object.hasOwn(demos, id)) throw new RangeError('Unknown scene ' + id)
  const host = el('div', 'scene-demo')
  host.dataset.scene = id
  root.replaceChildren(host)
  demos[id](mountContext(host, signal))
}
