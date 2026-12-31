import type {
  ForwardRefExoticComponent, HTMLAttributes, ReactElement, RefAttributes,
} from 'react'
import type { Component, Options, Settings, Surface } from './index.js'

/** The runtime value reported by each Rune scene. */
export type LiquidValue<C extends Component> =
  C extends 'app' | 'theme' | 'host' | 'pane' | 'icon-button' | 'badge' | 'switch'
          | 'alert' | 'sheet' | 'popover' | 'unavailable' ? boolean :
  C extends 'button' | 'progress' ? 'idle' | 'busy' | 'complete' :
  C extends 'material' | 'calendar' | 'month-year' | 'date' | 'time' | 'date-time'
          | 'color-well' | 'color' | 'native' | 'editor' | 'swipe' | 'reorder' | 'search'
    ? string : number

/** These scenes accept a writable value in the same format they emit. */
export type ControlledComponent =
  | 'app' | 'theme' | 'pane' | 'wallpaper' | 'wallpaper-layer' | 'portable'
  | 'icon' | 'icon-button' | 'badge' | 'switch' | 'slider' | 'adaptive-slider'
  | 'volume-slider' | 'stepper' | 'segments' | 'select' | 'wheel' | 'color-well'
  | 'color' | 'dock' | 'tab-host' | 'scaffold' | 'menu' | 'editor' | 'page-control'
  | 'search' | 'unavailable' | 'calendar' | 'month-year' | 'date' | 'time' | 'date-time'

export interface LiquidControlHandle {
  readonly canvas: HTMLCanvasElement | null
  /** Available from onReady until automatic disposal on unmount. */
  readonly surface: Surface | null
}

type HostProps = Omit<HTMLAttributes<HTMLDivElement>,
  keyof Settings | 'onChange' | 'onError' | 'defaultValue' | 'children' | 'dangerouslySetInnerHTML'>

type ValueProps<C extends Component> = C extends ControlledComponent
  ? { value: LiquidValue<C>, defaultValue?: never } | { value?: never, defaultValue?: LiquidValue<C> }
  : C extends 'timer' | 'countdown'
    ? { durationStyle: 'wheels', value: number, defaultValue?: never }
      | { durationStyle: 'wheels', value?: never, defaultValue?: number }
      | { durationStyle?: 'clock', value?: never, defaultValue?: C extends 'countdown' ? number : never }
  : { value?: never, defaultValue?: never }

/** Styles and DOM attributes apply to the wrapper around the canvas and Rune's accessibility tree. */
export type LiquidControlProps<C extends Component = Component> =
  HostProps & Omit<Settings, 'value'> & Pick<Options, 'renderer' | 'backdrop' | 'onDimChange'> & ValueProps<C> & {
    /** User edits only. The initial snapshot and prop updates are silent. */
    onChange?: (value: LiquidValue<C>, component: C) => void
    /** Called once per renderer. Backdrop images load independently. */
    onReady?: (surface: Surface) => void
    onError?: (error: unknown) => void
  }

type WithRef<C extends Component> = LiquidControlProps<C> & RefAttributes<LiquidControlHandle>
type Control<C extends Component> = ForwardRefExoticComponent<WithRef<C>>

/** Set component to switch examples while keeping the current renderer. */
export function LiquidControl<C extends Component>(
  props: WithRef<C> & { component: C }
): ReactElement | null

export const LiquidDroidApp: Control<'app'>
export const LiquidGlassTheme: Control<'theme'>
export const LiquidGlassHost: Control<'host'>
export const LiquidPane: Control<'pane'>
export const LiquidWallpaperHost: Control<'wallpaper'>
export const LiquidWallpaperLayer: Control<'wallpaper-layer'>
export const LiquidPortableBackdrop: Control<'portable'>
export const LiquidButton: Control<'button'>
export const LiquidIcon: Control<'icon'>
export const LiquidIconButton: Control<'icon-button'>
export const LiquidBadgedIcon: Control<'badge'>
export const LiquidSwitch: Control<'switch'>
export const LiquidSlider: Control<'slider'>
export const LiquidAdaptiveSlider: Control<'adaptive-slider'>
export const LiquidVolumeSlider: Control<'volume-slider'>
export const LiquidStepper: Control<'stepper'>
export const LiquidSegments: Control<'segments'>
export const LiquidMaterial: Control<'material'>
export const LiquidSelect: Control<'select'>
export const LiquidCalendar: Control<'calendar'>
export const LiquidMonthYearPicker: Control<'month-year'>
export const LiquidDatePicker: Control<'date'>
export const LiquidTimePicker: Control<'time'>
export const LiquidDateTimePicker: Control<'date-time'>
export const LiquidTimerPicker: Control<'timer'>
export const LiquidCountdownPicker: Control<'countdown'>
export const LiquidWheelPicker: Control<'wheel'>
export const LiquidColorWell: Control<'color-well'>
export const LiquidColorPicker: Control<'color'>
export const LiquidToolbar: Control<'toolbar'>
export const LiquidDock: Control<'dock'>
export const LiquidTabHost: Control<'tab-host'>
export const LiquidScaffold: Control<'scaffold'>
export const LiquidListPage: Control<'list'>
export const LiquidAlert: Control<'alert'>
export const LiquidSheet: Control<'sheet'>
export const LiquidMenu: Control<'menu'>
export const LiquidMenuItem: Control<'menu-item'>
export const LiquidMenuSeparator: Control<'menu-separator'>
export const LiquidNativeScene: Control<'native'>
export const LiquidTextEditor: Control<'editor'>
export const LiquidSwipeActions: Control<'swipe'>
export const LiquidReorderableList: Control<'reorder'>
export const LiquidProgress: Control<'progress'>
export const LiquidPullToRefresh: Control<'refresh'>
export const LiquidMessage: Control<'message'>
export const LiquidPageControl: Control<'page-control'>
export const LiquidPopover: Control<'popover'>
export const LiquidSearch: Control<'search'>
export const LiquidActionSheet: Control<'actions'>
export const LiquidUnavailable: Control<'unavailable'>
