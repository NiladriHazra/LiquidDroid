'use client'

import {
  createElement, forwardRef, useEffect, useLayoutEffect, useImperativeHandle, useRef,
} from 'react'
import { mountGlassSurface, mountGlassGroup, mountGlassLens, surfaceKeys } from './surface-core.js'

const useCommit = typeof document === 'undefined' ? useEffect : useLayoutEffect

function useController(ref, element, mount, options) {
  const controller = useRef(null)
  useImperativeHandle(ref, () => element.current, [])
  useCommit(() => {
    if (controller.current) controller.current.update(options)
    else controller.current = mount(element.current, options)
  })
  useCommit(() => () => {
    controller.current?.destroy()
    controller.current = null
  }, [])
}

function wrapper(name, mount) {
  const Root = forwardRef(function Glass({ children, ...props }, ref) {
    const element = useRef(null)
    const settings = {}
    for (const key of surfaceKeys) {
      settings[key] = props[key]
      delete props[key]
    }
    // Explicit dimensions take priority. Preserve CSS-sized hosts from the
    // original wrapper when an app supplies its own class or inline layout.
    if (mount === mountGlassSurface && !props.className && !props.style && settings.radius == null) {
      settings.width ??= 200
      settings.height ??= 80
      props.style = { display:'flex', alignItems:'center', justifyContent:'center', boxSizing:'border-box' }
    }
    // Reserve the final box in server markup and during the first paint.
    for (const key of ['width','height']) {
      if (settings[key] != null) props.style = { ...props.style, [key]:settings[key] }
    }
    useController(ref, element, mount, settings)
    // A distinct slot prevents a textContent update from removing the canvas.
    return createElement('div', { ...props, ref:element }, null, children)
  })
  Root.displayName = name
  return Root
}

export const GlassSurface = wrapper('GlassSurface',mountGlassSurface)
export const GlassGroup = wrapper('GlassGroup',mountGlassGroup)

export function GlassLens({ children, control = 'tabs', value, onChange, width, height, inset = 0,
  tint = 'auto', vibrant = false, reducedMotion = false, className, style }) {
  const copy = useRef(null)
  const options = { control,value,onChange,width,height,inset,tint,vibrant,reducedMotion }
  useController(null,copy,(element,props) => {
    element.inert = true
    return mountGlassLens(element.parentElement, { ...props, copy:element })
  },options)
  return createElement('div', {
    ref:copy, className, 'aria-hidden':true, 'data-glass-copy':'',
    style: { position:'absolute', inset:0, pointerEvents:'none', overflow:'hidden',
      clipPath:'inset(100%)', ...style },
  },children)
}

export default GlassSurface
