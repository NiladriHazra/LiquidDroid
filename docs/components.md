# Component guide

Start with [the Kotlin mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) for a screen controlled by app state. Start with [the Rust gallery](../glass/src/gallery/mod.rs) for custom layout, swipe actions, layered effects and gesture composition. Both paths use the same native renderer.

## Try the gallery

Open the directory at the top left of Materials. Search for a component or jump to a live example. The tabs return to the five main examples.

- **Glass** shows two different materials above the same artwork. Choose Pearl or Glacier for abstract ribbons, Coast for an interactive landscape, or Photo for an original generated beach scene. Drag across either panel to move the source. Tap it to change wallpaper. Switch appearance using the top right control.
- **Controls** lets you move a lens, scrub the sun across the water, change reflections and adjust volume. Press and hold a thumb to see the track through it.
- **Lists** lets you filter scenes, swipe a row, drag to reorder places and react to messages.
- **Pickers** contains a kinetic wheel, color selection, a calendar and a time wheel.
- **Layers** demonstrates anchored content, modal choices and sheets. Drag the sheet between heights or dismiss it with Back.
- **Magnifier** enlarges the live picture under your finger. Hold and move across the caption, or tap to pin the lens.
- **Morphing** demonstrates a shared glass contour. Move the slider or tap the button to split and rejoin the three actions.

## API map

The Kotlin column lists functions on [SceneBuilder](../liquid/src/main/kotlin/dev/runedroid/liquid/LiquidScene.kt). The Rust column lists public entry points in the linked modules. The Rust API also supports arbitrary child views and custom layout.

| Task | Kotlin | Rust |
| --- | --- | --- |
| Set appearance and motion | `liquidScene`, `GlassQuality`, `GlassAppearance`, `GlassBackground` | [Glass, Material, Quality](../glass/src/material.rs) |
| Style text | `text`, `TextRole` | [TextRole, style, text](../glass/src/typography.rs) |
| Present a glass surface | `surface` | [material, panel, surface](../glass/src/material.rs) |
| Supply a photograph | `GlassBackdrop.jpeg`, `LiquidScene.withBackdrop` | [ImageCache and pixels_fit](../glass/src/gallery/art.rs) |
| Trigger an action | `button`, `iconButton` | [button, button_sized, icon_button](../glass/src/controls.rs) |
| Merge or separate actions | `actionGroup`, `ToolbarAction` | [action_group](../glass/src/actions.rs) |
| Set a value | `toggle`, `stepper`, `slider`, `steppedSlider`, `adaptiveSlider`, `segments` | [switch, stepper, slider, segments](../glass/src/controls.rs), [adaptive_slider](../glass/src/controls/adaptive.rs) |
| Show activity or status | `badge`, `activity`, `progress`, `pageControl`, `unavailable` | [badge, activity, progress, page_control, unavailable_keyed](../glass/src/controls.rs) |
| Edit or search | `field`, `searchToken`, `floatingSearch` | [field, search_token](../glass/src/inputs.rs), [floating_search](../glass/src/inputs/search.rs) |
| Select or inspect text | `editor`, `SelectionLabels`, `magnifiedText` | [selection_bar](../glass/src/inputs/selection.rs), [magnifying_area, magnifier](../glass/src/magnifier.rs) |
| Pick a value | `picker`, `calendar`, `timePicker`, `colorPicker` | [picker, calendar, date_wheel, time_wheel, color_well, color_picker](../glass/src/inputs.rs) |
| Organize content | `section`, `group`, `row`, `swipeRow`, `reorderableList`, `message` | [group, list_row, swipe_row, reorderable, section_index, message, reactions](../glass/src/lists.rs) |
| Navigate | `navigationBar`, `Tab.badge`, `tabRow` | [scaffold, navigation, toolbar, tab_bar, tab_bar_badged, scrollable_tabs, scroll_edges](../glass/src/navigation.rs) |
| Present a choice | `menu`, `popover`, `alert`, `sheet` | [menu_items](../glass/src/overlays/menu.rs), [alert_with_role](../glass/src/overlays/alert.rs), [popover, bottom_sheet, bottom_sheet_with_footer](../glass/src/overlays.rs) |
| Supply an icon | `GlassIcon`, `Tab` | [built-in vectors](../glass/src/symbols.rs) or a static `rune::Icon` |

## State and input

- Use positive, unique IDs and keep them stable across revisions. Change the ID when a control takes on a different meaning. Replacing only a listener keeps the native scene.
- Slider values are normalized to `0f..1f`. Button and row listeners receive a click. Picker, segment, page, menu, sheet and tab callbacks return a zero-based index. A navigation bar accepts two to five destinations.
- The field's initial value is a plain string. Rune owns the current selection and IME composition. Store the text in app state if it needs to survive recreation.
- A Rust screen can share a [ControlMotion](../glass/src/interaction.rs) between controls. Advance it using elapsed time in the poll hook, and request another wake only while it is active. The motion model follows a drag immediately and springs to the selected position on release.
- Give each control a descriptive label. The system's text scale, reduced motion and contrast settings feed the scene. The host also accepts explicit motion and transparency reductions. Test enlarged text, keyboard input, screen readers and gesture cancellation on the target device.

## Lists and search

Open the Mixer shortcut and choose Library to try these together. Swipe a preset to apply or save it. Drag a handle to move the preset. Tap Search to filter, then close the field to restore the entire list.

```kotlin
group(100, "Scenes") {
    swipeRow(101, "Lagoon", "Blue hour",
        leading = SwipeAction("Apply") { applyScene(101) },
        trailing = SwipeAction("Save") { saveScene(101) },
    ) { openScene(101) }
    toggle(102, "Sync changes", syncEnabled) { syncEnabled = it }
}
text(103, "Swipe a scene to save it.", TextRole.Footnote)
floatingSearch(104, "Search scenes", query) { query = it }
```

A group consumes one ID in addition to its children. It takes at least one row. Keep groups, floating search, navigation and empty states at page level. Each row in a `reorderableList` needs a stable positive `ReorderItem.key` unique within that list. For each move, remove the element at the first index and insert it at the second index. A list takes up to 127 entries.

Each page can have one floating search field. Opening it expands the field above the keyboard and gives it focus. Closing clears the query. A badge update keeps the current tab and its motion. A navigation bar and search share the bottom row on wide layouts.

## Photos

Prepare an upright JPEG once and retain its `GlassBackdrop` instance across scene updates. Use up to 4 MiB of encoded data, 4096 pixels on the longest side and 8 million pixels in total. The gallery's [photo picker](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) handles orientation and resizing on Android.

```kotlin
// Prepare once on a worker thread.
val photo = GlassBackdrop.jpeg(bytes)

// Reuse the photo when Kotlin state changes.
val scene = liquidScene("Field notes") {
    magnifiedText(1, "Notes", notes, zoom = 2f)
    editor(2, "Caption", caption) { caption = it }
    actionGroup(3, "Actions", listOf(
        ToolbarAction("Favorite", GlassIcon.Heart),
        ToolbarAction("Edit", GlassIcon.Edit),
    ), spacing = spacing) { index -> handleAction(index) }
}.withBackdrop(photo)
```

The renderer center-crops the image. The selected background remains visible during decoding or if decoding fails. Pass `null` to remove the photo. Choose a photo and appearance with enough contrast for the foreground.

An action group accepts two to five buttons. Change spacing from −8 to 72 logical points to join or separate the outlines. Each button keeps a distinct hit target. Reduced transparency and Frosted quality use individual surfaces.

The magnifier supports zoom factors from 1.1 to 4. The editing toolbar reads the clipboard only on Paste. Cut waits for a successful copy before deleting the selection. Both operations discard late replies when the text, field or selection has changed.

## Composition limits

The Kotlin builder creates a scrollable page in a single native window. Its menu, alert, sheet and popover functions add triggers with built-in presentations. Use Rust when you need a custom overlay body, an arbitrary content hierarchy or direct gesture state. The optical pass samples only the Rune window. See [rendering and input](architecture.md) for the data flow and quality settings.
