/** Each name maps to a live Rune example. */
export type Component = "app" | "theme" | "host" | "pane" | "wallpaper" | "wallpaper-layer" | "portable" | "button" | "icon" | "icon-button" | "badge" | "switch" | "slider" | "adaptive-slider" | "volume-slider" | "stepper" | "segments" | "material" | "select" | "calendar" | "month-year" | "date" | "time" | "date-time" | "timer" | "countdown" | "wheel" | "color-well" | "color" | "toolbar" | "dock" | "tab-host" | "scaffold" | "list" | "alert" | "sheet" | "menu" | "menu-item" | "menu-separator" | "native" | "editor" | "swipe" | "reorder" | "progress" | "refresh" | "message" | "page-control" | "popover" | "search" | "actions" | "unavailable"
export type Value=string|number|boolean
export interface Settings {
  appearance?:'light'|'dark'|'system'
  quality?:'auto'|'frosted'|'balanced'|'full'
  /** Refraction overrides strength when both are supplied. */
  strength?:number
  refraction?:number
  tint?:string
  tintOpacity?:number
  depth?:number
  zoom?:number
  dispersion?:number
  shine?:number
  lightAngle?:number
  shadow?:number
  saturation?:number
  brightness?:number
  elasticity?:number
  merge?:number
  followPointer?:boolean
  /** Backdrop diffusion in logical points from zero to 24. */
  frost?:number
  reducedMotion?:boolean
  opaque?:boolean
  label?:string
  /** Match the interactive Mobile gallery examples. Changing style resets the sample state. */
  galleryStyle?:'mobile'|'compact'
  /** Inline shows the calendar and time wheels together. Allow at least 510 CSS pixels of height. */
  dateStyle?:'inline'|'wheels'
  /** Pick a duration in seconds with wheels. Clock keeps the running stopwatch or countdown. */
  durationStyle?:'wheels'|'clock'
  /** Color picker with a close button and an in-place reopening action. Default: inline. */
  colorStyle?:'inline'|'sheet'
  /** Calendar values are local ISO dates. Use commas for multiple dates and / for a range. */
  calendarSelection?:'single'|'multiple'|'range'
  value?:Value
}
export interface Options extends Settings {
  /** Auto prefers hardware WebGPU. Use webgpu to include software adapters when available. */
  renderer?:'auto'|'cpu'|'webgpu'
  component?:Component|'launcher'
  backdrop?:URL|string|Blob|null
  onChange?:(value:Value,component:Component|'launcher')=>void
  /** Opacity of the modal shade, for the surrounding HTML outside the canvas. */
  onDimChange?:(amount:number)=>void
}
export interface Samples {
  intervals:number[]
  duration:number
  median:number
  p95:number
  callbacksPerSecond:number
  longFrames:number
}
export type Workload='backdrop'|'control'
export interface Measurement extends Samples {
  workload:Workload
  changes:number
  draws:number
  browserBackdrop:boolean
  /** Software optical canvas frames with at least one visible pane. */
  backdropDraws:number
  /** CSS wallpaper position updates, independent of foreground drawing. */
  backdropUpdates:number
  meanCpu:number|null
  fallback:boolean
}
export interface Surface {
  show(component:Component|'launcher',settings?:Settings):void
  setValue(value:Value):void
  setBackdrop(image:URL|string|Blob):Promise<void>
  configure(settings:Settings):void
  launcherSkin(full: boolean, selected: number): void
  clock(date?:Date):void
  pan(position:number):void
  metrics():{draws:number,samples:number,cpu:number,fallback:boolean}
  measure(options?:{signal?:AbortSignal,frames?:number,workload?:Workload}):Promise<Measurement>
  close():void
}
export function mount(canvas:HTMLCanvasElement,options?:Options):Promise<Surface>
export function controlReplay(id:Component,style?:Settings['galleryStyle']):string|null
export function optics(settings?:Settings):Float32Array
export function preload():Promise<unknown>
export function summarize(intervals:number[]):Samples
