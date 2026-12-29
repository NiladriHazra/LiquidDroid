'use client'

import {
  createElement, forwardRef, useEffect, useLayoutEffect, useImperativeHandle, useRef,
} from 'react'
import { mountGlassSurface, surfaceKeys } from './surface-core.js'

const useCommit = typeof document === 'undefined' ? useEffect : useLayoutEffect

/** The ref is the host div. Children stay in React's normal DOM and focus order. */
export const GlassSurface = forwardRef(function GlassSurface({ children, ...props }, ref) {
  const element = useRef(null)
  const controller = useRef(null)
  const settings = {}
  for (const name of surfaceKeys) {
    // Include removed props as undefined to restore the optical defaults.
    settings[name] = props[name]
    delete props[name]
  }
  useImperativeHandle(ref, () => element.current, [])
  useCommit(() => {
    if (controller.current) controller.current.update(settings)
    else controller.current = mountGlassSurface(element.current, settings)
  })
  useCommit(() => () => {
    controller.current?.destroy()
    controller.current = null
  }, [])

  // A distinct child slot prevents React's direct textContent optimization from
  // replacing the optical layer when a string child changes.
  return createElement('div', { ...props, ref: element }, null, children)
})
