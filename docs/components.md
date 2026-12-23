# Rune component guide

Start with [the Kotlin mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) for a screen controlled by app state. Start with [the Rust gallery](../library/glass/src/gallery/mod.rs) for custom layout, swipe actions, layered effects and gesture composition. Both paths use the same native renderer.

## Try the native gallery

The app opens on **Components**. Search by name, choose a preview, or use the list button to see more examples. Open **Rune gallery** for the native tabs. A search for **Buttons**, **Magnifier**, **Morphing** or **Glass study** opens the example directly. For the Compose screens, see the [Compose guide](compose.md).

Open the directory at the top left of Materials. Search for a component or jump to a live example. The tabs return to the five main examples.

To compare fine highlights, choose **Appearance → Full**, go back and select **Photo**. **Auto** can switch smaller controls to Frosted on a busy device. The two large samples keep their refraction. The [visual measurements](performance.md#how-close-is-the-glass) compare these settings on one background.

- **Glass** shows two different materials above the same artwork. Choose Pearl or Glacier for abstract ribbons, Coast for an interactive landscape, or Photo for an original generated beach scene. Drag across either panel to move the source. Tap it to change wallpaper. Switch appearance using the top right control.
- **Controls** lets you move a lens, scrub the sun across the water, change reflections and adjust volume. Press and hold a thumb to see the track through it.
- **Lists** lets you filter scenes, swipe a row, drag to reorder places and react to messages.
- **Pickers** contains a kinetic wheel, color selection, a calendar and a time wheel.
- **Layers** demonstrates anchored content, modal choices and sheets. Drag the sheet between heights or dismiss it with Back.
- **Magnifier** enlarges the live picture under your finger. Hold and move across the caption, or tap to pin the lens.
- **Morphing** demonstrates a shared glass contour. Move the slider or tap the button to split and rejoin the three actions.
- **Glass study** lets you drag a circular lens across a photograph. Switch between Regular and Clear to compare the same part of the image. Tap Shuffle to try another background.

## Open a specific example in Kotlin

Use [galleryScene](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/GalleryScene.kt) for a demo screen. For app-specific data, build your own [Kotlin scene](native.md). Let Android handle system Back and connect the on-screen Back button to the same navigation action.

```kotlin
@Composable
fun InspectGlass(close: () -> Unit) {
    val currentClose by rememberUpdatedState(close)
    BackHandler { currentClose() }
    val scene = remember { galleryScene(GalleryExample.GlassStudy) { currentClose() } }
    LiquidDroid(scene, Modifier.fillMaxSize())
}
```

The other example values are `Materials`, `Buttons`, `Magnifier` and `Morphing`. The Materials entry owns its tab navigation. The four direct examples call the dismissal callback from their toolbar.

## API map

Use `SurfaceStyle.RegularSmall` for compact controls and `RegularMedium` for floating controls. `RegularLarge` softens bright colors and shades the inside of the rim for reading over photographs. Choose `Clear` for fine detail or `ClearLarge` for deeper refraction on a broad transparent pane. The latter keeps the center transparent and bends a wider strip around the edge. Its reach is limited by the shorter dimension.

In the Rune gallery, select Large to see both large recipes over the same image. Select Medium to compare the shallower edge. All earlier material values keep their wire numbers. Use a matching AAR when sending the new style from Kotlin.

The Kotlin column lists functions on [SceneBuilder](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/LiquidScene.kt). The Rust column lists public entry points in the linked modules. The Rust API also supports arbitrary child views and custom layout.

| Task | Kotlin | Rust |
| --- | --- | --- |
| Set appearance and motion | `liquidScene`, `GlassQuality`, `GlassAppearance`, `GlassBackground` | [Glass, Material, Quality](../library/glass/src/material.rs) |
| Style text | `text`, `TextRole` | [TextRole, style, text](../library/glass/src/typography.rs) |
| Present a glass surface | `surface` | [material, panel, surface](../library/glass/src/material.rs) |
| Supply a photograph | `GlassBackdrop.jpeg`, `LiquidScene.withBackdrop` | [ImageCache and pixels_fit](../library/glass/src/gallery/art.rs) |
| Trigger an action | `button`, `iconButton` | [button, button_sized, icon_button](../library/glass/src/controls.rs) |
| Merge or separate actions | `actionGroup`, `ToolbarAction` | [action_group](../library/glass/src/actions.rs) |
| Set a value | `toggle`, `stepper`, `slider`, `steppedSlider`, `adaptiveSlider`, `segments` | [switch, stepper, slider, segments](../library/glass/src/controls.rs), [adaptive_slider](../library/glass/src/controls/adaptive.rs) |
| Show activity or status | `badge`, `activity`, `progress`, `pageControl`, `unavailable` | [badge, activity, progress, page_control, unavailable_keyed](../library/glass/src/controls.rs) |
| Edit or search | `field`, `searchToken`, `floatingSearch` | [field, search_token](../library/glass/src/inputs.rs), [floating_search](../library/glass/src/inputs/search.rs) |
| Select or inspect text | `editor`, `SelectionLabels`, `magnifiedText` | [selection_bar](../library/glass/src/inputs/selection.rs), [magnifying_area, magnifier](../library/glass/src/magnifier.rs) |
| Pick a value | `picker`, `calendar`, `dateWheel`, `timePicker`, `colorWell`, `colorPicker` | [picker, calendar, date_wheel, time_wheel, color_well, color_picker](../library/glass/src/inputs.rs) |
| Organize content | `section`, `group`, `row`, `swipeRow`, `reorderableList`, `message` | [group, list_row, swipe_row, reorderable, section_index, message, reactions](../library/glass/src/lists.rs) |
| Navigate | `navigationBar`, `Tab.badge`, `tabRow`, `navigationAccessory`, `pullToRefresh` | [scaffold, navigation, toolbar, tab_bar, tab_bar_badged, scrollable_tabs, scroll_edges](../library/glass/src/navigation.rs), [tab_accessory](../library/glass/src/navigation/accessory.rs) |
| Present a choice | `menu`, `actionMenu`, `popover`, `alert`, `sheet`, `actionSheet` | [menu_items, menu_page](../library/glass/src/overlays/menu.rs), [alert_with_role](../library/glass/src/overlays/alert.rs), [action_sheet](../library/glass/src/overlays/choices.rs), [popover, bottom_sheet, bottom_sheet_with_footer](../library/glass/src/overlays.rs) |
| Supply an icon | `GlassIcon`, `Tab` | [built-in vectors](../library/glass/src/symbols.rs) or a static `rune::Icon` |

## State and input

- Use positive, unique IDs and keep them stable across revisions. Change the ID when a control takes on a different meaning. Replacing only a listener keeps the native scene.
- Slider values are normalized to `0f..1f`. Button and row listeners receive a click. Picker, segment, page, menu, sheet and tab callbacks return a zero-based index. A navigation bar accepts two to five destinations.
- The field's initial value is a plain string. Rune owns the current selection and IME composition. Store the text in app state if it needs to survive recreation.
- A Rust screen can share a [ControlMotion](../library/glass/src/interaction.rs) between controls. Advance it using elapsed time in the poll hook, and request another wake only while it is active. The motion model follows a drag immediately and springs to the selected position on release.
- Give each control a descriptive label. The system's text scale, reduced motion and contrast settings feed the scene. The host also accepts explicit motion and transparency reductions. Test enlarged text, keyboard input, screen readers and gesture cancellation on the target device.

## Menus and sheets

Use `menu` for a flat list of titles or `actionMenu` for a section with icons, checked values or a submenu. Give every entry a unique positive key within that menu. A tap on a leaf returns its key. Back inside the submenu returns to the parent. Tapping outside dismisses the menu without making a selection.

```kotlin
actionMenu(10, "Format", listOf(
    MenuEntry(1, "Mono", checked = mono),
    MenuEntry(2, "Stereo", checked = !mono),
    MenuEntry(3, "Room", GlassIcon.Layers, separated = true, children = listOf(
        MenuEntry(4, "Studio"),
        MenuEntry(5, "Hall"),
    )),
)) { key -> applySetting(key) }

actionSheet(
    11, "Edit recording", listOf("Delete", "Rename"),
    destructiveIndex = 0, cancel = "Cancel",
) { index ->
    when (index) {
        0 -> deleteRecording()
        1 -> renameRecording()
        else -> Unit
    }
}
```

Keep a short action sheet focused on a single decision. It reports the original choice index, or `null` if the user cancels. Use `sheet` when a list benefits from expandable height. In the Mixer, try Format, open Acoustics, and press Back. Then choose a different input from the action sheet.

## Pickers

`dateWheel` accepts a `LocalDate` from 1900 through 2100. Changing a month or year clamps the day to the last valid date. Pass the same state to `calendar` and `dateWheel` to keep them synchronized. `colorWell` accepts an RGB integer such as `0x0088ff` and a click callback. Use `colorPicker` to edit the color.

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

## Scrolling controls

Add `navigationAccessory` beside `navigationBar` in the builder to keep a secondary action visible. The tab bar minimizes on a deliberate scroll. Tap the current destination to expand it. In the Mixer, scroll the Preset page and try the favorite button in both positions.

`pullToRefresh` is optional. Supply an accessible label and the busy state from your host. A release past the threshold triggers one callback. While the host is busy, the spinner remains visible and the gesture is disabled. Keep refresh and navigation outside groups.

```kotlin
pullToRefresh(20, "Reload tracks", refreshing) { reloadTracks() }
navigationAccessory(21, "Blue hour", GlassIcon.Volume, ToolbarAction("Save", GlassIcon.Heart)) {
    saveTrack()
}
navigationBar(22, listOf(Tab("Mixer", GlassIcon.Controls), Tab("Saved", GlassIcon.Heart)), tab) {
    tab = it
}
```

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
