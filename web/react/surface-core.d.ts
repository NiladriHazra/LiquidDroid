export interface GlassSurfaceSettings {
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
  /** Use an aligned photo for refraction. Omit for native page blur. */
  backdrop?: string | URL | Blob | HTMLImageElement | null
  /** Parent by default. For an image element, defaults to the image itself. */
  backdropRoot?: Element | string | { readonly current: Element | null } | (() => Element | null) | null
  backdropFit?: 'cover' | 'contain' | 'fill'
  /** CSS background-position fractions, defaulting to [0.5, 0.5]. */
  backdropPosition?: readonly [number, number]
  /** Image failures fall back to live CSS glass. */
  onError?: (error: unknown) => void
}

export interface GlassSurfaceController {
  /** Merge changed settings. An empty call refreshes alignment after a layout transform. */
  update(settings?: GlassSurfaceSettings): void
  /** Release image data, listeners and generated DOM. Safe to call repeatedly. */
  destroy(): void
}

export const surfaceKeys: readonly (keyof GlassSurfaceSettings)[]
export function mountGlassSurface(
  element: HTMLElement, settings?: GlassSurfaceSettings
): GlassSurfaceController
