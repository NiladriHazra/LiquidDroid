# Component guide

Start with [the Kotlin mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) for a screen controlled by app state. Start with [the Rust gallery](../glass/src/gallery/mod.rs) for custom layout, swipe actions, layered effects and gesture composition. Both paths use the same native renderer.

## Try the gallery

Open the directory at the top left of Materials. Search for a component or jump to a live example. The tabs return to the five main examples.

- **Glass** shows two different materials above the same artwork. Drag horizontally across either panel to move the source, then tap the panel to change the wallpaper. Switch the appearance using the top right control.
- **Controls** lets you move a lens, scrub the sun across the water, change reflections and adjust volume. Press and hold a thumb to see the track through it.
- **Lists** lets you filter scenes, swipe a row, drag to reorder places and react to messages.
- **Pickers** contains a kinetic wheel, color selection, a calendar and a time wheel.
- **Layers** demonstrates anchored content, modal choices and sheets. Drag the sheet between heights or dismiss it with Back.

## API map

The Kotlin column lists functions on [SceneBuilder](../liquid/src/main/kotlin/dev/runedroid/liquid/LiquidScene.kt). The Rust column lists public entry points in the linked modules. The Rust API also supports arbitrary child views and custom layout.

| Task | Kotlin | Rust |
| --- | --- | --- |
| Set appearance and motion | `liquidScene`, `GlassQuality`, `GlassAppearance`, `GlassBackground` | [Glass, Material, Quality](../glass/src/material.rs) |
| Style text | System font scale and component styles | [TextRole, style, text](../glass/src/typography.rs) |
| Present a glass surface | `surface` | [material, panel, surface](../glass/src/material.rs) |
| Trigger an action | `button`, `iconButton` | [button, button_sized, icon_button](../glass/src/controls.rs) |
| Set a value | `toggle`, `stepper`, `slider`, `steppedSlider`, `adaptiveSlider`, `segments` | [switch, stepper, slider, segments](../glass/src/controls.rs), [adaptive_slider](../glass/src/controls/adaptive.rs) |
| Show activity or status | `badge`, `activity`, `progress`, `pageControl`, `unavailable` | [badge, activity, progress, page_control, unavailable_keyed](../glass/src/controls.rs) |
| Edit or search | `field`, `searchToken` | [field, search_token](../glass/src/inputs.rs) |
| Pick a value | `picker`, `calendar`, `timePicker`, `colorPicker` | [picker, calendar, date_wheel, time_wheel, color_well, color_picker](../glass/src/inputs.rs) |
| Organize content | `section`, `row`, `message` | [group, list_row, swipe_row, reorderable, section_index, message, reactions](../glass/src/lists.rs) |
| Navigate | `navigationBar`, `tabRow` | [scaffold, navigation, toolbar, tab_bar, scrollable_tabs, scroll_edges](../glass/src/navigation.rs) |
| Present a choice | `menu`, `popover`, `alert`, `sheet` | [menu, popover, alert, bottom_sheet](../glass/src/overlays.rs) |
| Supply an icon | `GlassIcon`, `Tab` | [built-in vectors](../glass/src/symbols.rs) or a static `rune::Icon` |

## State and input

- Use positive, unique IDs and keep them stable across revisions. Change the ID when a control takes on a different meaning. Replacing only a listener keeps the native scene.
- Slider values are normalized to `0f..1f`. Button and row listeners receive a click. Picker, segment, page, menu, sheet and tab callbacks return a zero-based index. A navigation bar accepts two to five destinations.
- The field's initial value is a plain string. Rune owns the current selection and IME composition. Store the text in app state if it needs to survive recreation.
- A Rust screen can share a [ControlMotion](../glass/src/interaction.rs) between controls. Advance it using elapsed time in the poll hook, and request another wake only while it is active. The motion model follows a drag immediately and springs to the selected position on release.
- Give each control a descriptive label. The system's text scale, reduced motion and contrast settings feed the scene. The host also accepts explicit motion and transparency reductions. Test enlarged text, keyboard input, screen readers and gesture cancellation on the target device.

## Composition limits

The Kotlin builder creates a scrollable page in a single native window. Its menu, alert, sheet and popover functions add triggers with built-in presentations. Use Rust when you need a custom overlay body, an arbitrary content hierarchy or direct gesture state. The optical pass samples only the Rune window. See [rendering and input](architecture.md) for the data flow and quality settings.
