'use client'

import {
  createElement, forwardRef, useEffect, useImperativeHandle, useLayoutEffect,
  useReducer, useRef,
} from 'react'
import { mount } from './index.js'

const useCommit = typeof document === 'undefined' ? useEffect : useLayoutEffect
const settings = [
  'appearance', 'quality', 'strength', 'frost', 'reducedMotion', 'opaque', 'label', 'galleryStyle', 'dateStyle', 'calendarSelection', 'colorStyle', 'durationStyle',
  'tint', 'tintOpacity', 'refraction', 'depth', 'zoom', 'dispersion', 'shine',
  'lightAngle', 'shadow', 'saturation', 'brightness', 'elasticity', 'merge', 'followPointer',
]

function presentation(props) {
  const options = { appearance: 'dark', label: '' }
  for (const name of settings) {
    if (props[name] !== undefined) options[name] = props[name]
  }
  return options
}

function report(session, error) {
  if (session.closed) return
  if (session.props.onError) session.props.onError(error)
  else console.error(error)
}

// Rune reports canonical values. A parent may provide an unsorted set, a
// reversed range, or a fully opaque eight-digit color.
function calendarValue(text) {
  if (text.includes('/')) return text.split('/').sort().join('/')
  return [...new Set(text.split(','))].sort().join(',')
}

function hexValue(text) {
  const hex = text.toLowerCase()
  return hex.length === 9 && hex.endsWith('ff') ? hex.slice(0, 7) : hex
}

function equal(id, a, b) {
  if (a === b) return true
  if (a === undefined || b === undefined) return false
  if (id === 'color' || id === 'color-well') return hexValue(a) === hexValue(b)
  if (id === 'calendar') return calendarValue(a) === calendarValue(b)
  if (id.endsWith('slider') || id === 'wallpaper-layer') return Math.fround(a) === Math.fround(b)
  return false
}

// The bridge enqueues observer callbacks in microtasks. Give each committed
// write its own lifetime through that checkpoint. Coalesced or unchanged
// writes may emit nothing, so never wait for a matching callback to expire it.
function written(session, value) {
  session.actual = value
  if (value === undefined) return
  const write = { value }
  session.pendingWrites.add(write)
  queueMicrotask(() => session.pendingWrites.delete(write))
}

function changed(session, value, id) {
  if (session.closed || !session.canvas.isConnected || session.props.component !== id) return
  // Rune emits the initial snapshot and echoes programmatic writes. Neither
  // constitutes a user edit. In particular, do not reset a text field's caret.
  if (session.first) {
    session.first = false
    if (!session.pendingWrites.size) session.actual = value
    return
  }
  for (const write of session.pendingWrites) {
    if (equal(id, write.value, value)) return
  }
  if (equal(id, session.actual, value)) return
  session.actual = value
  const { onChange, value: controlled } = session.props
  onChange?.(value, id)
  // React batches this with setState in onChange. Reconcile after the parent
  // has accepted, transformed or declined the edit, even if it did not render.
  if (controlled !== undefined && !session.closed) session.refresh()
}

// The renderer reports selectable stops. Normalize controlled writes before
// comparing the observer echo, so rounding never looks like a user edit.
function normalizeValue(props, value) {
  if (props.galleryStyle === 'mobile') {
    if (typeof value === 'string' && (props.component === 'time' || props.component === 'date-time')) {
      return value.replace(/:([0-5][0-9])$/, (_, minute) =>
        ':' + String(Math.floor(Number(minute) / 5) * 5).padStart(2, '0'))
    }
    if (Number.isFinite(value)) {
      if (props.component === 'adaptive-slider') return Math.max(0, Math.min(2, Math.round(Math.fround(value) * 2))) / 2
      if (props.component === 'tab-host') return Math.min(1, Math.max(0, Math.trunc(value)))
      if (props.component === 'scaffold') return value < 0 ? -1 : Math.min(17, Math.trunc(value))
    }
  }
  if (props.durationStyle !== 'wheels' || !Number.isFinite(value) ||
      (props.component !== 'timer' && props.component !== 'countdown')) return value
  const step = props.component === 'timer' ? 1 : 300
  return Math.floor(Math.max(0, Math.min(86399, value)) / step) * step
}

function reconcile(session) {
  const { props, applied, surface } = session
  const next = presentation(props)
  const before = presentation(applied)
  // Both show and configure merge with prior options, so also clear removed settings.
  for (const key of settings) {
    if (key in before && !(key in next)) next[key] = undefined
  }
  if (applied.component !== props.component) {
    session.first = true
    session.pendingWrites.clear()
    const value = normalizeValue(props, props.value ?? props.defaultValue)
    surface.show(props.component, { ...next, value })
    written(session, value)
  } else {
    if (settings.some(key => next[key] !== before[key])) {
      if (next.galleryStyle !== before.galleryStyle) {
        session.first = true
        session.pendingWrites.clear()
        const value = normalizeValue(props, props.value ?? props.defaultValue)
        surface.configure({ ...next, value })
        written(session, value)
      } else if (props.component === 'calendar' && next.calendarSelection !== before.calendarSelection) {
        // Changing selection mode clears the old selection. Reapply even
        // an unchanged value, since it now describes a different mode.
        const value = props.value ?? ''
        surface.configure({ ...next, value })
        written(session, value)
      } else if ((props.component === 'timer' || props.component === 'countdown') &&
                 next.durationStyle !== before.durationStyle) {
        const value = normalizeValue(props, props.value ?? props.defaultValue)
        session.first = true
        surface.configure({ ...next, value })
        written(session, value)
      } else surface.configure(next)
    }
    const value = normalizeValue(props, props.value)
    if (value !== undefined && !equal(props.component, value, session.actual)) {
      surface.setValue(value)
      written(session, value)
    }
  }
  session.applied = props
  if (props.backdrop !== null && (!session.hasImage || props.backdrop !== applied.backdrop)) {
    session.hasImage = true
    const image = ++session.image
    surface.setBackdrop(props.backdrop ?? new URL('./pearl.png', import.meta.url)).catch(error => {
      if (session.image === image) report(session, error)
    })
  }
}

async function start(session) {
  if (session.closed) return
  const props = session.props
  session.applied = props
  session.actual = normalizeValue(props, props.value ?? props.defaultValue)
  const surface = await mount(session.canvas, {
    ...presentation(props), component: props.component, renderer: props.renderer,
    value: session.actual, onChange: (value, id) => changed(session, value, id),
    onDimChange: amount => { if (!session.closed) session.props.onDimChange?.(amount) },
    // Decode independently so a slow image cannot hold a renderer open on unmount.
    backdrop: null,
  })
  if (session.closed || !session.canvas.isConnected) {
    surface.close()
    return
  }
  session.surface = surface
  reconcile(session)
  session.props.onReady?.(surface)
}

export const LiquidControl = forwardRef(function LiquidControl(props, ref) {
  const {
    component, renderer = 'auto', backdrop, value, defaultValue, onChange, onReady,
    onDimChange, onError, style, children, dangerouslySetInnerHTML, ...host
  } = props
  for (const key of settings) delete host[key]
  const canvas = useRef(null)
  const session = useRef(null)
  const committed = useRef(null)
  const [, refresh] = useReducer(n => n + 1, 0)
  // A canvas may only have one context type. Switching GPU mode or explicitly
  // removing the photo needs a fresh canvas. Ordinary edits reuse the renderer.
  const mode = renderer + (backdrop === null ? '-plain' : '-photo')

  useCommit(() => {
    // An abandoned concurrent render must never replace a live callback.
    committed.current = props
    const state = session.current
    if (state && !state.closed && state.canvas === canvas.current) {
      state.props = props
      if (state.surface) {
        try { reconcile(state) }
        catch (error) { report(state, error) }
      }
    }
  })

  // A warm Wasm module can finish mounting between layout and passive effects.
  // Start in the passive phase so Strict Mode can discard its probe first.
  useEffect(() => {
    const previous = session.current
    const state = {
      canvas: canvas.current, props: committed.current,
      refresh, image: 0, first: true, closed: false, pendingWrites: new Set(),
    }
    session.current = state
    // If React reconnects this exact node mid-initialization, let the prior
    // mount dispose of it first.
    const pending = previous?.canvas === state.canvas ? previous.pending : Promise.resolve()
    state.pending = pending.then(() => start(state)).catch(error => report(state, error))
    return () => {
      state.closed = true
      state.surface?.close()
      state.surface = null
    }
  }, [mode])

  useImperativeHandle(ref, () => ({
    get canvas() { return canvas.current },
    get surface() {
      const state = session.current
      return state?.canvas === canvas.current ? state.surface ?? null : null
    },
  }), [])

  const label = host['aria-label'] || props.label || component.replaceAll('-', ' ')
  return createElement('div', {
    ...host, style: { position: 'relative', width: '100%', height: 480, ...style },
  }, createElement('canvas', {
    key: mode, ref: canvas, 'aria-label': label,
    'aria-labelledby': host['aria-labelledby'], 'aria-describedby': host['aria-describedby'],
    style: { display: 'block', width: '100%', height: '100%' },
  }))
})

function named(component, name) {
  const Control = forwardRef((props, ref) => createElement(LiquidControl, { ...props, ref, component }))
  Control.displayName = name
  return Control
}

export const LiquidDroidApp = /* @__PURE__ */ named('app', 'LiquidDroidApp')
export const LiquidGlassTheme = /* @__PURE__ */ named('theme', 'LiquidGlassTheme')
export const LiquidGlassHost = /* @__PURE__ */ named('host', 'LiquidGlassHost')
export const LiquidPane = /* @__PURE__ */ named('pane', 'LiquidPane')
export const LiquidWallpaperHost = /* @__PURE__ */ named('wallpaper', 'LiquidWallpaperHost')
export const LiquidWallpaperLayer = /* @__PURE__ */ named('wallpaper-layer', 'LiquidWallpaperLayer')
export const LiquidPortableBackdrop = /* @__PURE__ */ named('portable', 'LiquidPortableBackdrop')
export const LiquidButton = /* @__PURE__ */ named('button', 'LiquidButton')
export const LiquidIcon = /* @__PURE__ */ named('icon', 'LiquidIcon')
export const LiquidIconButton = /* @__PURE__ */ named('icon-button', 'LiquidIconButton')
export const LiquidBadgedIcon = /* @__PURE__ */ named('badge', 'LiquidBadgedIcon')
export const LiquidSwitch = /* @__PURE__ */ named('switch', 'LiquidSwitch')
export const LiquidSlider = /* @__PURE__ */ named('slider', 'LiquidSlider')
export const LiquidAdaptiveSlider = /* @__PURE__ */ named('adaptive-slider', 'LiquidAdaptiveSlider')
export const LiquidVolumeSlider = /* @__PURE__ */ named('volume-slider', 'LiquidVolumeSlider')
export const LiquidStepper = /* @__PURE__ */ named('stepper', 'LiquidStepper')
export const LiquidSegments = /* @__PURE__ */ named('segments', 'LiquidSegments')
export const LiquidMaterial = /* @__PURE__ */ named('material', 'LiquidMaterial')
export const LiquidSelect = /* @__PURE__ */ named('select', 'LiquidSelect')
export const LiquidCalendar = /* @__PURE__ */ named('calendar', 'LiquidCalendar')
export const LiquidMonthYearPicker = /* @__PURE__ */ named('month-year', 'LiquidMonthYearPicker')
export const LiquidDatePicker = /* @__PURE__ */ named('date', 'LiquidDatePicker')
export const LiquidTimePicker = /* @__PURE__ */ named('time', 'LiquidTimePicker')
export const LiquidDateTimePicker = /* @__PURE__ */ named('date-time', 'LiquidDateTimePicker')
export const LiquidTimerPicker = /* @__PURE__ */ named('timer', 'LiquidTimerPicker')
export const LiquidCountdownPicker = /* @__PURE__ */ named('countdown', 'LiquidCountdownPicker')
export const LiquidWheelPicker = /* @__PURE__ */ named('wheel', 'LiquidWheelPicker')
export const LiquidColorWell = /* @__PURE__ */ named('color-well', 'LiquidColorWell')
export const LiquidColorPicker = /* @__PURE__ */ named('color', 'LiquidColorPicker')
export const LiquidToolbar = /* @__PURE__ */ named('toolbar', 'LiquidToolbar')
export const LiquidDock = /* @__PURE__ */ named('dock', 'LiquidDock')
export const LiquidTabHost = /* @__PURE__ */ named('tab-host', 'LiquidTabHost')
export const LiquidScaffold = /* @__PURE__ */ named('scaffold', 'LiquidScaffold')
export const LiquidListPage = /* @__PURE__ */ named('list', 'LiquidListPage')
export const LiquidAlert = /* @__PURE__ */ named('alert', 'LiquidAlert')
export const LiquidSheet = /* @__PURE__ */ named('sheet', 'LiquidSheet')
export const LiquidMenu = /* @__PURE__ */ named('menu', 'LiquidMenu')
export const LiquidMenuItem = /* @__PURE__ */ named('menu-item', 'LiquidMenuItem')
export const LiquidMenuSeparator = /* @__PURE__ */ named('menu-separator', 'LiquidMenuSeparator')
export const LiquidNativeScene = /* @__PURE__ */ named('native', 'LiquidNativeScene')
export const LiquidTextEditor = /* @__PURE__ */ named('editor', 'LiquidTextEditor')
export const LiquidSwipeActions = /* @__PURE__ */ named('swipe', 'LiquidSwipeActions')
export const LiquidReorderableList = /* @__PURE__ */ named('reorder', 'LiquidReorderableList')
export const LiquidProgress = /* @__PURE__ */ named('progress', 'LiquidProgress')
export const LiquidPullToRefresh = /* @__PURE__ */ named('refresh', 'LiquidPullToRefresh')
export const LiquidMessage = /* @__PURE__ */ named('message', 'LiquidMessage')
export const LiquidPageControl = /* @__PURE__ */ named('page-control', 'LiquidPageControl')
export const LiquidPopover = /* @__PURE__ */ named('popover', 'LiquidPopover')
export const LiquidSearch = /* @__PURE__ */ named('search', 'LiquidSearch')
export const LiquidActionSheet = /* @__PURE__ */ named('actions', 'LiquidActionSheet')
export const LiquidUnavailable = /* @__PURE__ */ named('unavailable', 'LiquidUnavailable')
