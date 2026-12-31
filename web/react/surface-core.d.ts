export interface GlassSurfaceSettings {
  width?: number | string
  height?: number | string
  borderRadius?: number
  shape?: string | URL
  adaptive?: boolean
  interactive?: boolean
  intro?: boolean
  introDelay?: number
  bare?: boolean
  cutout?: boolean
  showFps?: boolean
  /** Actual surface/lens paint rate, or null after 400 ms at rest. */
  onFrame?: (fps: number | null) => void
  merge?: number
  appearance?: 'light' | 'dark' | 'system'
  /** A six-digit hex color or auto. */
  tint?: string
  tintOpacity?: number
  /** Overrides strength when both are present. */
  refraction?: number
  strength?: number
  frost?: number
  depth?: number
  zoom?: number
  dispersion?: number
  shine?: number
  lightAngle?: number
  shadow?: number
  saturation?: number
  brightness?: number
  elasticity?: number
  followPointer?: boolean
  opaque?: boolean
  reducedMotion?: boolean
  /** Corner radius in CSS pixels. Use a large value for a capsule. */
  radius?: number
  /** Supply media or a scene element. Omit to auto-detect, or use null for native compositing. */
  backdrop?: string | URL | Blob | HTMLElement | null |
    { readonly current: HTMLElement | null } | (() => HTMLElement | null)
  /** Parent by default. For an image element, defaults to the image itself. */
  backdropRoot?: Element | string | { readonly current: Element | null } | (() => Element | null) | null
  backdropFit?: 'cover' | 'contain' | 'fill' | 'none' | 'scale-down'
  /** CSS background-position fractions, defaulting to [0.5, 0.5]. */
  backdropPosition?: readonly [number, number]
  /** Image failures fall back to live CSS glass. */
  onError?: (error: unknown) => void
}

export interface GlassSurfaceController {
  /** Merge settings. Call without arguments to track custom motion, or with {} to refresh the full image. */
  update(settings?: GlassSurfaceSettings): void
  /** Release image data, listeners and generated DOM. Safe to call repeatedly. */
  destroy(): void
}

export const surfaceKeys: readonly (keyof GlassSurfaceSettings)[]
export function mountGlassSurface(
  element: HTMLElement, settings?: GlassSurfaceSettings
): GlassSurfaceController

export interface GlassLensSettings {
  control?: 'tabs' | 'segments' | 'slider' | 'switch'
  value?: number
  onChange?: (value: number) => void
  width?: number
  height?: number
  inset?: number
  tint?: string
  vibrant?: boolean
  /** Disable lens stretch and spring motion, including on unwrapped DOM controls. */
  reducedMotion?: boolean
}
export interface GlassLensController {
  update(settings?: GlassLensSettings): void
  destroy(): void
}
export function mountGlassGroup(element: HTMLElement, settings?: GlassSurfaceSettings): GlassSurfaceController
export function mountGlassLens(element: HTMLElement, settings?: GlassLensSettings): GlassLensController
