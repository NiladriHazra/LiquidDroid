import * as React from 'react'
import { createRoot } from 'react-dom/client'
import * as bindings from 'liquiddroid-web/react'
import {
  LiquidControl, LiquidSwitch, LiquidSlider, LiquidCalendar, LiquidColorPicker,
  type LiquidControlHandle,
} from 'liquiddroid-web/react'
import type { Component, Settings, Surface } from 'liquiddroid-web'

const root = createRoot(document.querySelector('#app')!)
const ref = React.createRef<LiquidControlHandle>()
const events: unknown[][] = []
const errors: string[] = []
const surfaces: Surface[] = []
const readyLog: string[] = []
const ready = (surface: Surface) => {
  readyLog.push(String(ref.current?.canvas?.getAttribute('aria-label')))
  surfaces.push(surface)
}
const error = (err: unknown) => errors.push(String(err))
const common = {
  ref, onReady: ready, onError: error, renderer: 'cpu' as const,
  style: { width: 360, height: 480 }, id: 'sample',
}

function Audio({ label, accept = true, plain = false }: {
  label: string, accept?: boolean, plain?: boolean,
}) {
  const [enabled, setEnabled] = React.useState(false)
  const [pulse, setPulse] = React.useState(false)
  React.useLayoutEffect(() => {
    if (!pulse) return
    // A second commit before the first setter's observer microtask runs.
    setEnabled(false)
    setPulse(false)
  }, [pulse])
  return <>
    <LiquidSwitch {...common} label={label} value={enabled}
      backdrop={plain ? null : undefined}
      onChange={(next, id) => {
        events.push([next, id, label])
        if (accept) setEnabled(next)
      }}
    />
    <button onClick={() => setEnabled(value => !value)}>Toggle from React</button>
    <button onClick={() => { setEnabled(true); setPulse(true) }}>Pulse from React</button>
    <output>{String(enabled)}</output>
  </>
}

function show(node: React.ReactNode) {
  root.render(<React.StrictMode>{node}</React.StrictMode>)
}

const demo = {
  ref, events, errors, surfaces, readyLog,
  audio(label = 'Spatial audio', accept = true, plain = false) {
    show(<Audio label={label} accept={accept} plain={plain}/>)
  },
  slider(initial: number) {
    show(<LiquidSlider {...common} label="Gain" defaultValue={initial}
      onChange={(level, id) => events.push([level.toFixed(2), id])}/>)
  },
  scene(component: Component, backdrop?: string, reducedMotion = false, options: Settings = {}) {
    show(<LiquidControl {...common} {...options} component={component} backdrop={backdrop}
      reducedMotion={reducedMotion} onChange={(value, id) => events.push([value, id])}/>)
  },
  named(name: keyof typeof bindings) {
    const Control = bindings[name] as React.ComponentType<typeof common>
    show(<Control {...common}/>)
  },
  names: Object.keys(bindings).filter(name => name !== 'LiquidControl'),
  clear() { show(null) },
  unmount() { root.unmount() },
}
Object.assign(window, { demo })
demo.audio()

// These expressions are type checked and never executed.
function examples() {
  const [accent, setAccent] = React.useState('#29a9ff')
  return <>
    <LiquidColorPicker value={accent} onChange={setAccent}/>
    <LiquidControl component="switch" value={true} onChange={v => !v}/>
    <LiquidCalendar onChange={iso => iso.toUpperCase()}/>
    {/* @ts-expect-error a switch requires a boolean */}
    <LiquidSwitch value="on"/>
    {/* @ts-expect-error use controlled or uncontrolled state, never both */}
    <LiquidSlider value={0.5} defaultValue={0.8}/>
    {/* @ts-expect-error calendar emits dates but has no date setter */}
    <LiquidCalendar value="2026-03-25"/>
  </>
}
