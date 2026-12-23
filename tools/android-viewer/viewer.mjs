import { showcase } from './showcase.mjs'

const get = selector => document.querySelector(selector)
const canvas = get('canvas')
const device = get('.device')
const frameButton = get('#frame')
frameButton.onclick = () => {
  const bare = device.classList.toggle('bare')
  frameButton.setAttribute('aria-pressed', String(!bare))
}
const context = canvas.getContext('2d', {alpha:false})
const picker = get('#pick')
const status = get('#state')
const notice = get('#notice')
const items = new Map(showcase.map(item => [item.id, item]))
const token = location.hash.slice(1) || sessionStorage.getItem('viewer')
history.replaceState(null, '', '/')
let current, timer, pointer, reading = false, offline = false, movingUntil = 0, generation = 0

function hide(state, text) {
  canvas.hidden = true
  notice.hidden = false
  notice.textContent = text
  status.textContent = state
  status.removeAttribute('data-live')
}

function disconnect() {
  offline = true
  clearTimeout(timer)
  sessionStorage.removeItem('viewer')
  hide('Disconnected', 'Open the private address printed in the terminal. Restart the viewer if it has stopped.')
}

async function request(packet) {
  const response = await fetch('/session', {
    method: 'POST', credentials: 'omit', cache: 'no-store', redirect: 'error',
    headers: {'Content-Type':'application/json', 'X-Preview-Key': token},
    body: JSON.stringify(packet),
  })
  if (response.status === 409) {
    hide('Paused', 'Bring the LiquidDroid preview to the front in your emulator.')
    return null
  }
  if (!response.ok) throw Error('Session unavailable')
  return response
}

function renderList() {
  const query = get('#search').value.trim().toLowerCase()
  const rows = showcase.filter(item => [item.name, item.id, item.group, ...item.keywords]
    .some(s => s.toLowerCase().includes(query)))
  get('nav').replaceChildren(...rows.map(item => {
    const button = document.createElement('button')
    button.textContent = item.name
    button.dataset.id = item.id
    button.setAttribute('aria-current', item.id === current)
    return button
  }))
}

function selected(id) {
  const item = items.get(id)
  if (!item) throw Error('Unknown component')
  current = id
  picker.value = id
  get('#title').textContent = item.name
  get('#hint').textContent = item.hint
  for (const row of get('nav').children) row.setAttribute('aria-current', row.dataset.id === id)
  get('nav [aria-current=true]')?.scrollIntoView({block:'nearest'})
}

// One image in flight. Decode and draw only the newest requested component.
async function readFrame() {
  if (offline || reading || document.hidden) return
  reading = true
  const start = performance.now()
  const sequence = generation
  try {
    const response = await request({action:'frame'})
    if (!response) return
    const frame = await createImageBitmap(await response.blob())
    try {
      if (sequence !== generation || document.hidden || offline) return
      if (canvas.width !== frame.width || canvas.height !== frame.height) {
        canvas.width = frame.width
        canvas.height = frame.height
        device.style.setProperty('--shape',String(frame.width/frame.height))
        device.classList.toggle('landscape', frame.width>=frame.height)
      }
      context.drawImage(frame, 0, 0)
      if (canvas.hidden) {
        canvas.hidden = false
        notice.hidden = true
        status.textContent = 'Live on this computer'
        status.setAttribute('data-live', '')
      }
    } finally { frame.close() }
  } catch { disconnect() }
  finally {
    reading = false
    if (!offline && !document.hidden) {
      const interval = canvas.hidden ? 350 : pointer != null || performance.now() < movingUntil ? 1000/30 : 400
      timer = setTimeout(readFrame, Math.max(0, interval - (performance.now()-start)))
    }
  }
}

function wake() {
  movingUntil = performance.now() + 1700
  clearTimeout(timer)
  if (!reading && !offline) timer = setTimeout(readFrame, 0)
}

// Coalesce only consecutive moves. Preserve down, up and cancel ordering.
const queue = []
let sending = false
async function send(packet) {
  if (offline) return
  if (packet.action === 'move' && queue.at(-1)?.action === 'move') queue.pop()
  queue.push(packet)
  if (sending) return
  sending = true
  try {
    while (queue.length) {
      const next = queue.shift()
      const result = await request(next)
      if (next.action === 'open') {
        if (result) {
          generation++
          selected(next.id)
        } else picker.value = current
      }
      wake()
    }
  } catch { disconnect() }
  finally { sending = false }
}

function cancel() {
  if (pointer == null) return
  pointer = null
  send({action:'cancel', x:0, y:0})
}

function choose(id) {
  if (!items.has(id) || offline) return
  cancel()
  send({action:'open',id})
}

function touch(event) {
  if (!event.isPrimary || canvas.hidden) return
  const rect = canvas.getBoundingClientRect()
  const scale = Math.min(rect.width/canvas.width, rect.height/canvas.height)
  const x = (event.clientX-rect.left-rect.width/2)/(scale*canvas.width)+.5
  const y = (event.clientY-rect.top-rect.height/2)/(scale*canvas.height)+.5
  if (event.type === 'pointerdown') {
    if (event.button !== 0 || pointer != null || x < 0 || x > 1 || y < 0 || y > 1) return
    pointer = event.pointerId
    canvas.setPointerCapture(pointer)
  }
  if (pointer !== event.pointerId) return
  const clamp = n => Math.max(0, Math.min(n, 1))
  send({action:event.type.slice(7), x:clamp(x), y:clamp(y)})
  if (event.type === 'pointerup') pointer = null
}

async function start() {
  if (!/^[a-f0-9]{64}$/.test(token)) return disconnect()
  const response = await request({action:'selected'})
  if (!response) return disconnect()
  sessionStorage.setItem('viewer',token)
  for (const item of showcase) picker.add(new Option(item.name, item.id))
  renderList()
  selected(await response.text())
  picker.onchange = () => choose(picker.value)
  get('nav').onclick = event => choose(event.target.dataset.id)
  get('#search').oninput = renderList
  get('#search').onkeydown = event => {
    if (event.key === 'Enter') get('nav button')?.click()
  }
  for (const [name, offset] of [['previous',-1], ['next',1]]) {
    get('#'+name).onclick = () => choose(showcase[(picker.selectedIndex+offset+showcase.length)%showcase.length].id)
  }
  canvas.onpointerdown = canvas.onpointermove = canvas.onpointerup = touch
  canvas.onpointercancel = canvas.onlostpointercapture = cancel
  window.addEventListener('blur', cancel)
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
      generation++
      cancel()
      clearTimeout(timer)
      hide('Paused', 'Preview paused')
    } else wake()
  })
  wake()
}
start().catch(disconnect)
