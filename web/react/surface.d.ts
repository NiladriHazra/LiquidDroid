import type { ForwardRefExoticComponent, HTMLAttributes, RefAttributes, ReactElement } from 'react'
import type { GlassSurfaceSettings, GlassLensSettings } from './surface-core.js'

export type { GlassSurfaceSettings, GlassLensSettings } from './surface-core.js'
export type GlassSurfaceProps = GlassSurfaceSettings &
  Omit<HTMLAttributes<HTMLDivElement>, 'onError' | 'dangerouslySetInnerHTML'>
export type GlassGroupProps = GlassSurfaceProps
export type GlassLensProps = GlassLensSettings & Pick<HTMLAttributes<HTMLDivElement>, 'children' | 'style' | 'className'>

export const GlassSurface: ForwardRefExoticComponent<
  GlassSurfaceProps & RefAttributes<HTMLDivElement>
>
export const GlassGroup: ForwardRefExoticComponent<
  GlassGroupProps & RefAttributes<HTMLDivElement>
>
export function GlassLens(props: GlassLensProps): ReactElement
export default GlassSurface
