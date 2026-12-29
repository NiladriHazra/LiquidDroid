import {mountGlassSurface, mountGlassGroup, mountGlassLens} from './liquiddroid/surface-core.js'
import {apps, symbol, pigment, clockHands} from './home-art.js'

const motion = matchMedia('(prefers-reduced-motion: reduce)')
const hhmm = date => date.toLocaleTimeString('en-GB', {hour:'2-digit', minute:'2-digit'})
const dateText = date => date.toLocaleDateString('en-US', {month:'long', day:'numeric', weekday:'long'})
const ticks = Array.from({length:60}, (_, i) =>
  `<path transform="rotate(${i*6} 16 16)" stroke="currentColor" opacity="${i%5 ? .55 : 1}"
    stroke-width="${i%5 ? .22 : .59}" d="M16 1.5v${i%5 ? .7 : 1.9}"/>`).join('')

function analog(date) {
  return `<svg class="clock-face" aria-hidden="true" viewBox="0 0 32 32" stroke-linecap="round">
    ${ticks}${clockHands(date)}</svg>`
}

function month(date) {
  const year = date.getFullYear(), m = date.getMonth()
  const offset = new Date(year, m, 1).getDay()
  const days = new Date(year, m+1, 0).getDate()
  return `<span class="month"><b>${date.toLocaleString('en-US', {month:'long'})}</b>
    <span style="--rows:${1+Math.ceil((days+offset)/7)}">${[...'SMTWTFS'].map(d => `<strong>${d}</strong>`).join('')}
    ${'<i></i>'.repeat(offset)}${Array.from({length:days}, (_, i) =>
      `<i class="${date.getDate() === i+1 ? 'today' : ''}">${i+1}</i>`).join('')}</span></span>`
}

function icon(name, state, label = true) {
  const pack = state.full ? state.pack : state.apps.has(name)
    ? state.pack === 'original' ? 'clear' : state.pack : 'android'
  const glass = pack !== 'original' && pack !== 'android'
  return `<button class="app" data-open="${name}" aria-label="${name}">
    <span class="plate ${pack}" style="--pigment:${pigment(name)}"
      ${glass ? 'data-glass="icon"' : ''}>${symbol(name)}</span>
    ${label ? `<span class="label">${name}</span>` : ''}
  </button>`
}

function dashboard(state) {
  const date = new Date()
  return `<div class="dashboard">
    <button class="status-trigger" data-open="Control Center" aria-label="Open Control Center"></button>
    <div class="widgets" data-group>
      <button class="widget" data-open="Clock" data-glass="widget" aria-label="Clock widget, ${hhmm(date)}">${analog(date)}</button>
      <button class="widget" data-open="Calendar" data-glass="widget" aria-label="Calendar widget, ${dateText(date)}">${month(date)}</button>
    </div>
    <div class="app-grid">${apps.slice(0,16).map(name => icon(name, state)).join('')}</div>
    <button data-open="App Search" class="search-pill" data-glass="pill">${symbol('Search')}Search</button>
    <div class="dock ${state.dock}" ${state.dock === 'floating' ? '' : 'data-glass="dock"'}>
      ${apps.slice(16).map(name => icon(name, state, false)).join('')}
    </div>
  </div>`
}

const close = title => `<button class="close" data-open="Home" aria-label="${title}" data-glass="pill">${symbol('Close')}</button>`
const controls = ['Internet', 'Bluetooth', 'Airplane', 'Clock', 'Battery', 'Calendar', 'Sound', 'Settings', 'Notifications']
const controlNames = {Airplane:'Airplane mode', Clock:'Alarms', Sound:'Volume'}
const levels = {Brightness:'Home brightness', Volume:'Media volume'}

function center(state, active) {
  const tools = controls.map(name => {
    const toggle = active.has(name)
    const action = toggle ? `data-toggle="${name}" aria-pressed="${active.get(name)}"` : `data-open="${name}"`
    return `<button data-glass="tool" ${action}>
      <span>${symbol(name)}</span>${controlNames[name] || name}</button>`
  })
  const columns = state.compact ? 4 : 3
  const rows = []
  while (tools.length) rows.push(`<div data-group>${tools.splice(0,columns).join('')}</div>`)
  return `<div class="panel center">
    <div class="bar"><h2>Control Center</h2>${close('Close Control Center')}</div>
    <div class="tools ${state.compact ? 'compact' : ''}">${rows.join('')}</div>
    <div class="adjustments">
    ${Object.entries(levels).map(([key, name]) => `
      <div class="level"><span>${symbol(key)}${key}</span><output></output></div>
      <div data-glass="level" data-level="${key}" aria-label="${name}">
        <span class="level-fill" aria-hidden="true"></span>
      </div>`).join('')}
    </div>
    <div class="actions">
      <button data-glass="pill" data-layout>${state.compact ? 'Tile layout' : 'Compact layout'}</button>
      <button data-glass="pill" data-reset>Reset levels</button>
    </div>
    <small>Preview controls only</small>
  </div>`
}

function search() {
  return `<div class="panel find">
    <div class="bar">
      <label data-glass="pill">${symbol('Search')}<input type="search" autocomplete="off"
        placeholder="Search apps" aria-label="Filter apps" enterkeyhint="go"></label>
      ${close('Close App Search')}
    </div>
    <div class="app-grid"></div>
    <p hidden>No apps found</p>
  </div>`
}

const items = ['Fresh peaches', 'Blueberries', 'Oat milk', 'Bread', 'Pasta', 'Olive oil']
function lists(glass, checked) {
  return `<div class="inside list-app ${glass ? 'follows' : ''}">
    <div class="bar">
      ${close('Return home')}
      <span data-glass="pill">${glass ? 'Follows Home' : 'Standard style'}</span>
    </div>
    <h2>Lists</h2>
    <section data-glass="card">
      <div class="progress">
        <span>Groceries</span><output></output>
      </div>
      <progress aria-label="Items checked" max="${items.length}" value="${checked.size}"></progress>
    </section>
    <section class="checklist" data-glass="card">${items.map(name => `
      <label><input type="checkbox" value="${name}" ${checked.has(name) ? 'checked' : ''}>
        <span>${name}</span></label>`).join('')}
    </section>
    <button data-glass="pill" data-list><span class="action-label"></span></button>
  </div>`
}

const contents = {
  Contacts:['Maya Chen', 'Jean Laurent', 'Jamie Jones'],
  Files:['Documents', 'Downloads', 'Pictures'],
  Places:['Mission Bay', 'North Beach', 'Presidio'],
  Library:['The Secret Garden', 'Little Women', 'Treasure Island'],
  Favorites:['Ocean', 'Summit', 'Night sky'],
  Reminders:['Charge camera', 'Check the trail map', 'Pick up snacks'],
  Messages:['Maya · See you at the trailhead!', 'Jamie · Saturday works for me.'],
  Settings:['Network & internet', 'Connected devices', 'Apps', 'Notifications'],
  Notifications:['Lists · 1 notification', 'Messages · 2 notifications'],
  Music:['Morning trail', 'Meadow', 'Winter sun'],
  Controls:['Appearance', 'Display', 'Battery'],
}

function sample(name, seconds) {
  let body
  const date = new Date()
  switch (name) {
    case 'Calendar': body = month(date); break
    case 'Clock': body = analog(date) + `<time>${hhmm(date)}</time>`; break
    case 'Weather': body = '<strong>19°</strong><p>Partly cloudy</p><p>San Francisco</p>'; break
    case 'Notes': body = '<textarea aria-label="Preview note" placeholder="Write a note…"></textarea>'; break
    case 'Timer': body = `<strong>${timeLeft(seconds)}</strong><button data-timer>Start timer</button>`; break
    case 'Photos':
      body = `<div class="gallery">${['pearl.png','lagoon.svg','ink.png'].map(file =>
        `<img alt="" src="./liquiddroid/${file}">`).join('')}</div>`
      break
    case 'Colors':
      body = `<div class="palette">${apps.map(app => `<i style="background:${pigment(app)}"></i>`).join('')}</div>`
      break
    default:
      body = (contents[name] || []).map(text => `<p>${text}</p>`).join('')
  }
  return `<div class="inside sample" style="--pigment:${pigment(name)}">
    <div class="bar">${close('Return home')}<span>${name === 'Notifications' ? 'Sample alerts' : 'Icon only'}</span></div>
    <span class="sample-icon">${symbol(name)}</span><h2>${name}</h2>
    <section>${body}</section>
    <small>${name === 'Notifications' ? 'No device notifications are read.' : 'Sample app · Uses its own style'}</small>
  </div>`
}

const timeLeft = n => `${Math.floor(n/60)}:${String(n%60).padStart(2,'0')}`

// All glass samples one of the bundled images, at its actual position in the
// phone. A group shares an optical field between neighbouring tiles. The
// independently moving app plates keep their own pressure and highlight.
function materialize(root, wall, state, accent) {
  const surfaces = []
  const glass = {
    backdrop:wall, adaptive:false, appearance:'dark', intro:false,
    refraction:1.34, depth:15, frost:3, zoom:1.035, dispersion:.45,
    shadow:.48, shine:1.24, saturation:1.15,
    // Keep white foregrounds distinct through the brightest parts of Pearl.
    brightness:state.wall === 'pearl' ? .73 : 1.04,
    tint:accent, tintOpacity:state.glass === 'crystal' ? .27 : .56,
    interactive:true, followPointer:true, elasticity:.72,
  }
  const style = {
    icon:{depth:9, refraction:1.42, zoom:1.072, frost:2, shadow:.37, shine:1.4},
    widget:{depth:18, zoom:1.085, frost:6},
    dock:{depth:17, zoom:1.09, frost:6, shine:1.45, shadow:.6},
    pill:{depth:7, frost:5},
    card:{depth:18, frost:12, zoom:1.025},
    level:{depth:7, frost:6, interactive:false, tint:'#112449', tintOpacity:.65},
    tool:{depth:12, frost:8},
  }
  if (state.full) {
    for (const group of root.querySelectorAll('[data-group]')) {
      const kind = group.firstElementChild.dataset.glass
      surfaces.push({handle:mountGlassGroup(group, {...glass, ...style[kind], merge:7})})
    }
  }
  const radius = (kind, size) => {
    switch (kind) {
      case 'widget': return size * .099
      case 'icon': return size * .043
      case 'tool': return size * (state.compact ? .047 : .06)
      case 'dock': return state.dock === 'tray' ? size * .084 : 999
      case 'card': return size * .074
      default: return 999
    }
  }
  const size = root.clientWidth
  for (const host of root.querySelectorAll('[data-glass]')) {
    const kind = host.dataset.glass
    if (kind !== 'icon' && !state.full && !host.closest('.follows')) continue
    const settings = {...glass, ...style[kind], radius:radius(kind, size)}
    if (kind === 'icon' && host.classList.contains('color')) {
      settings.tint = host.style.getPropertyValue('--pigment')
      settings.tintOpacity = .7
    }
    if (kind === 'icon' && host.classList.contains('tinted')) {
      settings.brightness *= .79
      settings.tintOpacity = .62
    }
    surfaces.push({handle:mountGlassSurface(host, settings), kind})
  }
  return {
    resize(width) {
      for (const {handle, kind} of surfaces) handle.update(kind ? {radius:radius(kind, width)} : {})
    },
    destroy() {
      for (const {handle} of surfaces.reverse()) handle.destroy()
    },
  }
}

export function mountHome(root, wall, state, save) {
  let screen = 'Home', accent, glass, drag, lastApp, searchTerm = '', note = ''
  const checked = new Set(items.slice(0,2))
  const active = new Map([['Internet',true], ['Bluetooth',true], ['Airplane',false], ['Battery',false]])
  const values = {Brightness:.76, Volume:.44}
  const lenses = new Map()
  let seconds = 60, alarm, tick
  const $ = selector => root.querySelector(selector)
  const reduced = () => motion.matches
  const brightness = () => {
    const amount = values.Brightness
    root.parentElement.style.filter = amount === .76 ? '' : `brightness(${.54 + amount*.605})`
  }

  function updateLevel(key, value) {
    const control = $(`[data-level="${key}"]`)
    values[key] = value
    const text = Math.round(value*100) + '%'
    control.previousElementSibling.querySelector('output').textContent = text
    const input = control.querySelector('input')
    if (input) input.value = String(value)
    const slider = input || control
    slider.setAttribute('aria-valuetext', text)
    if (key === 'Brightness') brightness()
  }

  function setUpCenter() {
    for (const key of Object.keys(values)) {
      const track = $(`[data-level="${key}"]`)
      if (state.full) {
        lenses.set(key, mountGlassLens(track, {
          control:'slider', value:values[key], inset:3, tint:accent,
          onChange:value => updateLevel(key,value),
        }))
      } else {
        const input = document.createElement('input')
        input.type = 'range'
        input.min = 0
        input.max = 1
        input.step = .01
        input.setAttribute('aria-label', levels[key])
        track.removeAttribute('aria-label')
        input.oninput = () => updateLevel(key,input.valueAsNumber)
        track.append(input)
      }
      updateLevel(key, values[key])
    }
  }

  function updateList() {
    $('.progress output').textContent = checked.size + ' of ' + items.length
    $('progress').value = checked.size
    $('[data-list] .action-label').textContent = checked.size === items.length ? 'Uncheck all' : 'Check all'
  }

  function updateSearch() {
    glass?.destroy()
    const query = searchTerm.trim().toLowerCase()
    const shown = apps.filter(name => name.toLowerCase().includes(query))
    $('.app-grid').innerHTML = shown.map(name => icon(name,state)).join('')
    $('.find p').hidden = shown.length > 0
    glass = materialize(root, wall, state, accent)
  }

  function refreshClock() {
    clearTimeout(tick)
    if (document.hidden) return
    const now = new Date()
    root.parentElement.querySelector('.status time').textContent = hhmm(now)
    const date = dateText(now)
    const clock = $('.widget[data-open=Clock]')
    if (clock) {
      clock.querySelector('.clock-face').outerHTML = analog(now)
      clock.setAttribute('aria-label', 'Clock widget, ' + hhmm(now))
      const calendar = $('.widget[data-open=Calendar]')
      if (calendar.getAttribute('aria-label') !== 'Calendar widget, ' + date) {
        calendar.querySelector('.month').outerHTML = month(now)
        calendar.setAttribute('aria-label','Calendar widget, ' + date)
      }
    }
    for (const name of ['Calendar','Clock']) {
      const art = $(`[data-open="${name}"] .plate svg`)
      if (art) art.outerHTML = symbol(name, now)
    }
    if (screen === 'Clock') {
      $('.sample time').textContent = hhmm(now)
      $('.clock-face').outerHTML = analog(now)
    }
    if (screen === 'Calendar') $('.month').outerHTML = month(now)
    tick = setTimeout(refreshClock, 60000 - Date.now()%60000)
  }
  document.addEventListener('visibilitychange', refreshClock)
  refreshClock()

  function timer() {
    if (alarm) {
      clearInterval(alarm)
      alarm = 0
      $('[data-timer]').textContent = 'Resume timer'
      return
    }
    if (!seconds) seconds = 60
    const end = Date.now() + seconds*1000
    $('[data-timer]').textContent = 'Pause timer'
    $('.sample strong').textContent = timeLeft(seconds)
    alarm = setInterval(() => {
      seconds = Math.max(0,Math.ceil((end-Date.now())/1000))
      $('.sample strong').textContent = timeLeft(seconds)
      if (!seconds) {
        timer()
        $('[data-timer]').textContent = 'Start timer'
      }
    }, 1000)
  }

  function render() {
    const resume = alarm && screen === 'Timer'
    if (alarm) timer()
    for (const lens of lenses.values()) lens.destroy()
    lenses.clear()
    glass?.destroy()
    glass = undefined
    const follows = screen === 'Lists' && (state.full || state.apps.has(screen))
    root.dataset.flat = !state.full
    root.parentElement.classList.toggle('plain', screen !== 'Home' && screen !== 'App Search'
      && screen !== 'Control Center' && !follows)
    root.dataset.screen = screen
    switch (screen) {
      case 'Home': root.innerHTML = dashboard(state); break
      case 'Control Center': root.innerHTML = center(state, active); break
      case 'App Search': root.innerHTML = search(); break
      case 'Lists': root.innerHTML = lists(follows, checked); break
      default: root.innerHTML = sample(screen, seconds)
    }
    if (screen === 'Notes') {
      $('textarea').value = note
      $('textarea').oninput = event => { note = event.target.value }
    }
    if (resume) timer()
    if (screen === 'Lists') updateList()
    if (screen === 'App Search') {
      const input = $('.find input')
      input.value = searchTerm
      input.oninput = () => {
        searchTerm = input.value
        updateSearch()
      }
      input.onkeydown = event => {
        if (event.key !== 'Enter' || event.isComposing) return
        // Consume Enter before moving focus. Otherwise the browser may also
        // activate the newly focused close button and immediately return Home.
        event.preventDefault()
        $('.app')?.click()
      }
      updateSearch()
      input.focus({preventScroll:true})
    } else {
      glass = materialize(root, wall, state, accent)
    }
    if (screen === 'Control Center') setUpCenter()
    root.dispatchEvent(new CustomEvent('screenchange', {detail:screen}))
  }

  function animate(start) {
    if (reduced()) return
    const page = root.firstElementChild
    const panel = screen === 'App Search' || screen === 'Control Center'
    const origin = start || {x:.5,y:.5}
    const from = panel ? `translateY(${screen === 'App Search' ? 14 : -14}%)`
      : `scale(${screen === 'Home' ? .94 : .18})`
    page.style.transformOrigin = `${origin.x * 100}% ${origin.y * 100}%`
    const animation = page.animate([
      {transform:from, opacity:.35, borderRadius:'18%'},
      {transform:'scale(1.018)', opacity:1, borderRadius:'1%', offset:.76},
      {transform:'none', opacity:1, borderRadius:'0'},
    ],{duration:380,easing:'cubic-bezier(.16,.8,.3,1)'})
    // A gesture can open another screen before the end of this transition.
    animation.onfinish = () => {
      if (page.isConnected) glass?.resize(root.clientWidth)
    }
  }

  function show(name, origin) {
    if (name === 'Search') name = 'App Search'
    if (name === 'Controls') name = 'Control Center'
    if (name === screen) {
      if (name === 'App Search') $('.find input')?.focus({preventScroll:true})
      return
    }
    const focusInside = root.contains(document.activeElement) || document.activeElement?.matches('#example,[data-page]')
    if (name !== 'Home') lastApp = name
    screen = name
    searchTerm = ''
    if (!accent) return
    render()
    animate(origin)
    if (focusInside && name !== 'App Search') {
      const target = name === 'Home' ? $(`[data-open="${lastApp}"]`) || $('.widget') : $('.close')
      target?.focus({preventScroll:true})
    }
  }

  root.addEventListener('change', event => {
    if (!event.target.matches('.checklist input')) return
    if (event.target.checked) checked.add(event.target.value)
    else checked.delete(event.target.value)
    updateList()
  })

  let swiped = false
  root.addEventListener('click', event => {
    if (event.detail && swiped) return
    const button = event.target.closest('button')
    if (!button) return
    const data = button.dataset
    if (data.open) {
      const box = root.getBoundingClientRect(), spot = button.getBoundingClientRect()
      show(data.open, {x:(spot.left + spot.width/2-box.left)/box.width, y:(spot.top+spot.height/2-box.top)/box.height})
    } else if (data.toggle) {
      const on = !active.get(data.toggle)
      active.set(data.toggle, on)
      if (on && data.toggle === 'Airplane') active.set('Internet',false)
      if (on && data.toggle === 'Internet') active.set('Airplane',false)
      for (const [key, value] of active) $(`[data-toggle="${key}"]`).setAttribute('aria-pressed',value)
    } else if ('layout' in data) {
      state.compact = !state.compact
      save()
      render()
      $('[data-layout]').focus({preventScroll:true})
    } else if ('reset' in data) {
      for (const [key, value] of [['Brightness',.76],['Volume',.44]]) {
        lenses.get(key)?.update({value})
        updateLevel(key,value)
      }
    } else if ('list' in data) {
      const check = checked.size !== items.length
      for (const input of root.querySelectorAll('.checklist input')) {
        input.checked = check
        if (check) checked.add(input.value)
        else checked.delete(input.value)
      }
      updateList()
    } else if ('timer' in data) timer()
  })

  root.addEventListener('pointerdown', event => {
    if (!event.isPrimary || event.button !== 0) return
    swiped = false
    if (event.target.closest('[data-level], input, textarea')) return
    const box = root.getBoundingClientRect()
    const controls = event.clientX > box.left + box.width*.62 && event.clientY < box.top + box.height*.42
    drag = {id:event.pointerId, x:event.clientX, y:event.clientY, controls}
  })
  root.addEventListener('pointermove', event => {
    if (drag?.id !== event.pointerId) return
    const dy = event.clientY - drag.y
    if (!swiped && (Math.abs(dy) < 8 || Math.abs(dy) < Math.abs(event.clientX-drag.x))) return
    swiped = true
    if (!root.hasPointerCapture(event.pointerId)) root.setPointerCapture(event.pointerId)
    if (!reduced()) root.firstElementChild.style.translate = `0 ${Math.max(-30,Math.min(30,dy*.22))}px`
  })
  function finish(event) {
    if (drag?.id !== event.pointerId) return
    const {y, controls} = drag
    drag = null
    root.firstElementChild.style.translate = ''
    if (!swiped || event.type !== 'pointerup') return
    const dy = event.clientY - y
    if (Math.abs(dy) < Math.max(32,root.clientHeight*.075)) return
    if (screen !== 'Home') show('Home')
    else show(controls && dy > 0 ? 'Control Center' : 'App Search')
  }
  window.addEventListener('pointerup', finish)
  window.addEventListener('pointercancel', finish)
  new ResizeObserver(() => glass?.resize(root.clientWidth)).observe(root)

  let version = 0
  return {
    show,
    async update(path, color) {
      const stamp = ++version
      if (wall.getAttribute('src') !== path) wall.src = path
      if (!wall.complete) {
        try { await wall.decode() } catch { /* The material can fall back to native composition. */ }
      }
      if (stamp !== version) return
      accent = color
      root.dataset.wall = state.wall
      root.style.setProperty('--accent',accent)
      render()
      root.parentElement.querySelector('.loading').hidden = true
    },
  }
}
