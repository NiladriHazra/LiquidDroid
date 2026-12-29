import type { ForwardRefExoticComponent, HTMLAttributes, RefAttributes } from 'react'
import type { GlassSurfaceSettings } from './surface-core.js'

export type { GlassSurfaceSettings } from './surface-core.js'
export type GlassSurfaceProps = GlassSurfaceSettings &
  Omit<HTMLAttributes<HTMLDivElement>, 'onError' | 'dangerouslySetInnerHTML'>

export const GlassSurface: ForwardRefExoticComponent<
  GlassSurfaceProps & RefAttributes<HTMLDivElement>
>
