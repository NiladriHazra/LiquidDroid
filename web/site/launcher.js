import {apps, pigment, symbol} from './home-art.js'
import {mountHome} from './home-screen.js'

const $ = selector => document.querySelector(selector)
const params = new URLSearchParams(location.search)
const system = matchMedia('(prefers-color-scheme: dark)')
let theme = params.get('theme')

function applyTheme() {
  document.documentElement.dataset.theme = ['light', 'dark'].includes(theme)
    ? theme : system.matches ? 'dark' : 'light'
}
applyTheme()
if (params.get('embed') === '1') document.documentElement.dataset.embed = ''
system.addEventListener('change', applyTheme)
window.addEventListener('message', event => {
  const {type, theme: next} = event.data ?? {}
  if (event.source !== parent || event.origin !== location.origin ||
      type !== 'liquiddroid-theme' || !['light','dark'].includes(next)) return
  theme = next
  applyTheme()
})

const wallpapers = {lagoon: 'lagoon.svg', pearl: 'pearl.png', ink: 'ink.png'}
const accents = {crystal:'#e5f6ff', ocean:'#7deaff', iris:'#deb0ff', ember:'#ffc181'}
const labels = {
  wall: {lagoon:'Lagoon', pearl:'Pearl', ink:'Ink'},
  glass: {crystal:'Crystal', ocean:'Ocean', iris:'Iris', ember:'Ember'},
  pack: {clear:'Clear', color:'Color glass', tinted:'Tinted', original:'Original color'},
  dock: {tray:'Tray', capsule:'Capsule', floating:'Floating'},
}
const key = 'liquiddroid.launcher.preview.v1'
let saved
try { saved = JSON.parse(localStorage.getItem(key)) } catch {}
const state = {
  full: saved?.full !== false,
  // Preserve choices from the first preview, where Lists was called Glass.
  apps: new Set(apps.filter(name => Array.isArray(saved?.apps) &&
    (saved.apps.includes(name) || (name === 'Lists' && saved.apps.includes('Glass'))))),
  compact: saved?.compact === true,
}

function save() {
  try {
    localStorage.setItem(key, JSON.stringify({...state, apps:[...state.apps]}))
  } catch { /* Restricted frames can still use the in-memory preview. */ }
}

const home = mountHome($('#home'), $('#wall'), state, save)
const picker = $('#picker')
const choose = $('#choose')
const filter = $('#filter')
const clear = $('#clear')
const scope = $('.scopes')
const options = [...document.querySelectorAll('[data-options]')]
const pages = [...document.querySelectorAll('[data-page]')]
const path = name => './liquiddroid/' + wallpapers[name]
const allowed = (values, key) => Object.hasOwn(values, key)

function swatch(key, value, title) {
  if (key === 'dock') return title
  if (key === 'wall') return `<img alt="" src="${path(value)}">${title}`
  if (key === 'glass') return `<i style="--tint:${accents[value]}"></i><span class="sr">${title}</span>`
  return `<i class="sample-icon ${value}">${symbol('Lists')}</i>${title}`
}

for (const row of options) {
  const key = row.dataset.options
  const choices = labels[key]
  state[key] = [params.get(key), saved?.[key]].find(value => allowed(choices, value))
    ?? Object.keys(choices)[0]
  row.innerHTML = Object.entries(choices).map(([value, title]) =>
    `<button value="${value}" title="${title}">${swatch(key, value, title)}</button>`).join('')
  row.addEventListener('click', event => {
    const button = event.target.closest('button')
    if (!button || button.value === state[key]) return
    state[key] = button.value
    update()
  })
}

function update(persist = true) {
  $('#glass-name').textContent = labels.glass[state.glass]
  for (const row of options) {
    const key = row.dataset.options
    for (const button of row.children) {
      const original = !state.full && button.value === 'original'
      button.hidden = original
      const value = !state.full && state[key] === 'original' ? 'clear' : state[key]
      button.setAttribute('aria-pressed', button.value === value)
    }
  }
  choose.hidden = state.full
  $('#chosen-count').textContent = count(state.apps.size)
  $('#follows').textContent = state.full || state.apps.has('Lists')
    ? 'Example app · Supports glass' : 'Select Lists to style its interior'
  if (persist) save()
  home.update(path(state.wall), accents[state.glass])
}

scope.querySelector(state.full ? '[value=full]' : '[value=selected]').checked = true
scope.addEventListener('change', event => {
  state.full = event.target.value === 'full'
  update()
})
function navigate(screen) {
  home.show(screen)
  const device = $('.device')
  if (device.getBoundingClientRect().top < 0 && matchMedia('(max-width:740px)').matches) {
    device.scrollIntoView({block:'start'})
  }
}
for (const button of pages) button.addEventListener('click', () => navigate(button.dataset.page))
$('#example .sample-icon').innerHTML = symbol('Lists')
$('#example').addEventListener('click', () => navigate('Lists'))
$('#home').addEventListener('screenchange', ({detail}) => {
  $('#hint').textContent = detail
  for (const button of pages) button.setAttribute('aria-pressed', detail === button.dataset.page)
  $('#example b').textContent = detail === 'Lists' ? 'Lists' : 'Open Lists'
})

// Use a draft while the dialog is open. Escape and the native Back action
// abandon edits, and Done applies them to both Home and any open sample app.
const choices = $('.choices')
const filters = [...picker.querySelectorAll('[data-show]')]
let draft, shown
const count = n => n + ' of ' + apps.length + ' selected'
choices.innerHTML = ['Lists', ...apps.filter(app => app !== 'Lists').sort()].map(name => `
  <label>
    <span style="--pigment:${pigment(name)}">${symbol(name)}</span>
    <span>${name}<small>${name === 'Lists' ? 'Follows Home' : 'Icon only'}</small></span>
    <input type="checkbox" value="${name}" aria-label="${name}">
  </label>`).join('')

function filterApps() {
  const query = filter.value.trim().toLowerCase()
  let matches = 0
  for (const button of filters) button.setAttribute('aria-pressed', shown === button.dataset.show)
  for (const row of choices.children) {
    const check = row.querySelector('input')
    check.checked = draft.has(check.value)
    row.hidden = !check.value.toLowerCase().includes(query) ||
      (shown === 'follows' && check.value !== 'Lists') || (shown === 'selected' && !check.checked)
    if (!row.hidden) matches++
  }
  $('#no-results').hidden = matches > 0
  $('#count').textContent = count(draft.size)
  clear.disabled = !draft.size
}
choose.addEventListener('click', () => {
  draft = new Set(state.apps)
  shown = 'all'
  filter.value = ''
  filterApps()
  picker.showModal()
  choices.scrollTop = 0
})
filter.addEventListener('input', filterApps)
for (const button of filters) button.addEventListener('click', () => {
  shown = button.dataset.show
  filterApps()
  choices.scrollTop = 0
})
choices.addEventListener('change', ({target}) => {
  if (target.checked) draft.add(target.value)
  else draft.delete(target.value)
  filterApps()
})
clear.addEventListener('click', () => {
  draft.clear()
  filterApps()
})
$('#done').addEventListener('click', () => {
  state.apps = draft
  picker.close()
  update()
})
window.addEventListener('keydown', event => {
  if (event.key === 'Escape' && !picker.open) home.show('Home')
})
const initial = {controls:'Control Center', search:'App Search', lists:'Lists'}
if (allowed(initial, params.get('screen'))) home.show(initial[params.get('screen')])
update(false)
