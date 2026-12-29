import {mount} from './liquiddroid/index.js'
import {glyph} from './glyphs.js'

const canvas = document.querySelector('#home')
const hint = document.querySelector('#hint')
const loading = document.querySelector('.loading')
const retry = loading.querySelector('button')
const buttons = [...document.querySelectorAll('[data-page]')]
const system = matchMedia('(prefers-color-scheme: dark)')
const params = new URLSearchParams(location.search)
const wallpaper = new URL('./liquiddroid/lagoon.svg', import.meta.url)
let surface, timer, theme, page

// The bit positions match launcher.rs. Only these sample app names are
// persisted, so an installed app list is never required or inferred.
const apps = [
  'Calendar', 'Clock', 'Contacts', 'Files', 'Notes', 'Colors', 'Weather', 'Places',
  'Photos', 'Timer', 'Favorites', 'Library', 'Sound', 'Glass', 'Controls', 'Reminders',
  'Search', 'Music', 'Messages', 'Settings',
]
// Reuse the gallery symbols and leave the label as the native checkbox name.
const symbols = {
  Calendar: 'calendar', Clock: 'time', Contacts: 'contact', Files: 'folder',
  Notes: 'list', Colors: 'color', Weather: 'sun', Places: 'place',
  Photos: 'photo', Timer: 'timer', Favorites: 'star', Library: 'layers',
  Sound: 'wave', Glass: 'glass', Controls: 'slider', Reminders: 'check',
  Search: 'search', Music: 'music', Messages: 'bubble', Settings: 'gear',
}
const key = 'liquiddroid.launcher.preview.v1'
const scopes = document.querySelector('.style')
const picker = document.querySelector('#picker')
const choose = document.querySelector('#choose')
const choices = document.querySelector('.choices')
const filter = document.querySelector('#filter')
const clear = document.querySelector('#clear')
const selected = new Set()
try {
  const saved = JSON.parse(localStorage.getItem(key))
  if (saved?.full === false) scopes.querySelector('[value="selected"]').checked = true
  if (Array.isArray(saved?.apps)) {
    for (const app of apps) if (saved.apps.includes(app)) selected.add(app)
  }
} catch { /* Private or restricted frames still have an in-memory preview. */ }

function skin(save = false) {
  const full = scopes.querySelector('[value="full"]').checked
  choose.hidden = full
  document.querySelector('#scope-description').hidden = !full
  const count = selected.size + ' of ' + apps.length + ' selected'
  document.querySelector('#chosen-count').textContent = count
  document.querySelector('#count').textContent = count
  clear.disabled = !selected.size
  const mask = apps.reduce((bits, app, i) => selected.has(app) ? bits | (1 << i) : bits, 0)
  surface?.launcherSkin(full, mask)
  if (save) {
    try { localStorage.setItem(key, JSON.stringify({full, apps: [...selected]})) } catch {}
  }
}
for (const app of [...apps].sort()) {
  const label = document.createElement('label')
  const check = document.createElement('input')
  check.type = 'checkbox'
  check.value = app
  check.checked = selected.has(app)
  const icon = glyph(symbols[app])
  icon.setAttribute('aria-hidden', 'true')
  label.append(icon, app, check)
  choices.append(label)
}
function filterApps() {
  const query = filter.value.trim().toLowerCase()
  let matches = 0
  for (const label of choices.children) {
    label.hidden = !label.textContent.toLowerCase().includes(query)
    if (!label.hidden) matches++
  }
  document.querySelector('#no-results').hidden = matches !== 0
  choices.scrollTop = 0
}
scopes.addEventListener('change', () => skin(true))
choose.addEventListener('click', () => {
  filter.value = ''
  filterApps()
  picker.showModal()
})
filter.addEventListener('input', filterApps)
choices.addEventListener('change', ({target}) => {
  if (target.checked) selected.add(target.value)
  else selected.delete(target.value)
  skin(true)
})
clear.addEventListener('click', () => {
  selected.clear()
  for (const checkbox of choices.querySelectorAll('input')) checkbox.checked = false
  skin(true)
  document.querySelector('#done').focus()
})
document.querySelector('#done').addEventListener('click', () => picker.close())
skin()

function appearance(value) {
  theme = ['light', 'dark'].includes(value) ? value : null
  const mode = theme || (system.matches ? 'dark' : 'light')
  document.documentElement.dataset.theme = mode
  surface?.configure({appearance: mode})
}
appearance(params.get('theme'))
system.addEventListener('change', () => { if (!theme) appearance() })
window.addEventListener('message', e => {
  if (e.source === parent && e.origin === location.origin && e.data?.type === 'liquiddroid-theme') {
    appearance(e.data.theme)
  }
})

const cues = {
  'Home': 'Swipe up from the dock to browse apps.',
  'Control Center': 'Drag a slider or tap a shortcut.',
  'App Search': 'Type an app name and press Enter.',
}

// The text field is mounted after a view change by Rune's accessibility
// bridge. Focus its real editor without synthesizing a pointer or key press.
const editorReady = new MutationObserver(() => {
  const editor = canvas.parentElement.querySelector('[role="textbox"]')
  if (document.activeElement !== canvas || editor) {
    editorReady.disconnect()
    if (document.activeElement === canvas) editor?.focus({preventScroll: true})
  }
})
function changed(title) {
  page = title
  if (title !== 'App Search') editorReady.disconnect()
  for (const button of buttons) {
    button.disabled = false
    button.setAttribute('aria-pressed', String(title === button.dataset.page))
  }
  hint.textContent = cues[title] || title + ' · Tap the bottom bar to go Home.'
  loading.hidden = true
}

function syncClock() {
  clearTimeout(timer)
  if (!surface || document.hidden) return
  const now = new Date()
  surface.clock(now)
  timer = setTimeout(syncClock, 60_000 - now.getSeconds() * 1000 - now.getMilliseconds() + 25)
}

for (const [index, button] of buttons.entries()) {
  button.addEventListener('click', () => {
    // Rune can focus its editor after the view changes, but the browser
    // still routes keystrokes to the button until the canvas has focus.
    if (button.dataset.page === 'App Search') {
      canvas.focus({preventScroll: true})
      const field = canvas.parentElement.querySelector('[role="textbox"]')
      if (page === 'App Search' && field) field.focus({preventScroll: true})
      else editorReady.observe(canvas.parentElement, {subtree: true, childList: true})
    }
    surface?.setValue(index)
  })
}
window.addEventListener('keydown', event => {
  if (picker.open) return
  if (event.key !== 'Escape' || event.isComposing || !surface || !page || page === 'Home') return
  event.preventDefault()
  surface.setValue(0)
  canvas.focus({preventScroll: true})
}, true)
document.addEventListener('visibilitychange', syncClock)
window.addEventListener('pageshow', syncClock)
window.addEventListener('pagehide', event => {
  clearTimeout(timer)
  editorReady.disconnect()
  if (!event.persisted) {
    surface?.close()
    surface = null
  }
})

async function start() {
  loading.hidden = false
  retry.hidden = true
  loading.querySelector('span').textContent = 'Opening Liquid Home…'
  try {
    surface = await mount(canvas, {
      component: 'launcher',
      appearance: document.documentElement.dataset.theme,
      backdrop: wallpaper,
      onChange: changed,
    })
    // A theme message may have arrived while Wasm or the image was loading.
    appearance(theme)
    skin()
    syncClock()
  } catch (error) {
    surface?.close()
    surface = null
    loading.hidden = false
    loading.querySelector('span').textContent = 'Couldn’t open the preview.'
    retry.hidden = false
    console.error('Liquid Home preview', error)
  }
}
retry.addEventListener('click', start)
start()
