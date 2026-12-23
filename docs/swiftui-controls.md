# Map SwiftUI controls to LiquidDroid on Android

Use this guide when the SwiftUI and Android apps implement the same feature. Read SwiftUI for intent, grouping, state transitions and visual priority. Keep the Android app’s existing event handlers, navigation, data model, permissions and persistence. Treat a missing Android screen as a separate implementation task.

## Match the action first

1. Find the SwiftUI screen, its presented destinations and the owner of each binding. Check enabled, loading, error, destructive and empty states.
2. Find the corresponding Android route and trace each event to its existing callback. Match stable identifiers first, then verify the screen and action. Repeated labels such as “Done” are weak evidence.
3. Record the Swift file and line, Kotlin file and line, ID, existing callback, intended control and any uncertainty. Leave ambiguous matches for review. Never guess the target of a payment, delete, permission request or account change.
4. Preview the [installer](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/docs/local-bundle.md) from the Android project root. Set `LD` to the extracted LiquidDroid bundle.

```sh
python3 "$LD/adopt.py" --ios ../iOS --project . --module app --report ../private-plan.json
```

Review `ready` entries against the screen’s business logic. Resolve `review` entries manually. Preserve `existing` and Android-only controls unless the task calls for changing them. A supplied ID must match uniquely. Without one, inspect the proposed screen, label and binding match. Use `--mapping` for verified differences in existing screen names or IDs.

Apply from the extracted bundle after review. The command rereads the source, so rerun the preview if either app changed. The report path must be new. Omit it on the apply run.

```sh
python3 "$LD/adopt.py" --ios ../iOS --project . --module app --apply
git diff
```

Keep existing copyright headers, license files and required third-party notices.

### One action, one stable ID

In SwiftUI, use the identifier on the actionable element.

```swift
Button("Save", action: save)
    .buttonStyle(.borderedProminent)
    .disabled(!canSave)
    .accessibilityIdentifier("account.save")
```

On Android, tag the existing Material button with `Modifier.testTag("account.save")` before matching. Keep the original `onSave` and `canSave` expressions, modifier chain and localized label. One valid result uses a local import alias.

```kotlin
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.liquiddroid.compose.material3.Button as GlassButton

@Composable
fun AccountSave(
    label: String,
    canSave: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassButton(
        onClick = onSave,
        modifier = modifier.testTag("account.save"),
        enabled = canSave,
    ) {
        Text(label)
    }
}
```

Identifiers are test hooks. Supply a user-facing accessibility label separately. Keep identifiers stable across locales and use a stable item key for repeated rows. Avoid personal data in IDs. Check that `onNodeWithTag("account.save")` finds one actionable node, and that a tap invokes the existing save handler exactly once.

## Automatic migration boundary

The installer can adapt **11 Material 3 names** from `androidx.compose.material3` to `dev.liquiddroid.compose.material3`. It edits recognized Kotlin call sites. A SwiftUI match alone cannot establish that a Kotlin overload is compatible.

| Material 3 names | Supported call shape |
| --- | --- |
| `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`, `ElevatedButton` | `onClick`, optional `modifier` and `enabled`, plus named `content` or a trailing content lambda |
| `IconButton`, `FilledIconButton`, `OutlinedIconButton`, `FilledTonalIconButton` | The same argument pattern. Preserve the icon and its spoken description. |
| `Switch` | `checked`, `onCheckedChange`, optional `modifier`, then named `enabled`. A fourth positional argument can be a custom thumb. |
| `Slider` | Value overload in order `value`, `onValueChange`, `modifier`, `enabled`, `valueRange`, `steps`, `onValueChangeFinished`. Only the first two are required. |

With `--ios`, only SwiftUI `Button`, `Toggle` and `Slider` matches can produce adapter edits. Automatic button style keeps the Android variant. For a text button, `.glassProminent` or `.borderedProminent` suggests `Button`, `.glass` suggests `FilledTonalButton` and `.bordered` suggests `OutlinedButton`. For icon buttons these map to `FilledIconButton`, `IconButton` and `OutlinedIconButton` respectively. Review other styles manually.

Keep custom colors, shapes, elevation, borders, content padding, interaction sources, slider state overloads, custom tracks and thumbs on their original implementation until reviewed. The scanner can skip ambiguous callbacks, shadowed names and conflicting imports. Check aliases and labeled returns. Never replace a whole import when that would change unsupported calls in the same file. The [button](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/library/compose/src/main/kotlin/dev/liquiddroid/compose/material3/Buttons.kt) and [value control](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/library/compose/src/main/kotlin/dev/liquiddroid/compose/material3/Controls.kt) adapters define the exact signatures.

## Establish the glass source

Use `LiquidDroidApp` once inside the existing Material theme around the Android navigation graph. Check whether setup already inserted it. It preserves the Material theme by default and supplies a uniform fallback surface. For a visible image, scrolling layer or canvas behind a control, put that content in `LiquidGlassHost(backdrop = { … })` and put the control in the foreground. Draw the source once. Keep foreground text out of the sampled layer. A separate Android `SurfaceView` cannot be sampled by this Compose host.

Use `LiquidGlassHost(background = color)` for a uniform surface, or `LiquidWallpaperHost(image = bitmap)` for an `ImageBitmap`. See the [Compose guide](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/docs/compose.md) for complete host examples. Use the app’s own artwork, icons and fonts or assets it has permission to distribute.

## Manual component map

The names below are public APIs in `dev.liquiddroid.compose` unless a package is specified. Choose by behavior. Keep the Android implementation when it has requirements the mapped control cannot express.

| SwiftUI intent | Android implementation and checks |
| --- | --- |
| `Button`, prominent, destructive or busy action | `LiquidButton(title, onClick, style = …, enabled = …, loading = …)` or its `RowScope` content overload. `ButtonStyle` comes from `dev.liquiddroid.liquid`. Preserve confirmation and retry logic. |
| `Label`, symbol-only action, badge | `LiquidIcon`, `LiquidIconButton(symbol, contentDescription, onClick = …)`, `LiquidBadgedIcon`. Use a verified `GlassSymbol` such as `Back`, `More` or `Check`, or `GlassSymbol.Vector` for the app’s vector. Verify mirroring in RTL. |
| `Toggle` | `LiquidSwitch(checked, onCheckedChange, enabled = …)`. If a whole Android row owns the toggle, the Material-compatible `Switch` accepts `onCheckedChange = null`. Keep a single state-changing handler and a single accessible toggle. |
| `Slider`, volume, discrete slider | `LiquidSlider(value, onValueChange, valueRange = …, onValueChangeFinished = …)`, `LiquidVolumeSlider` or `LiquidAdaptiveSlider`. Keep continuous preview separate from commit. The Material-compatible `Slider.steps` counts interior stops. Swift’s `step` is a distance. A 0–10 range in increments of 2 has four interior stops. |
| `Stepper` | `LiquidStepper(value, onValueChange, range = …, step = …, wraps = …, autorepeat = …)` accepts integers. Preserve domain rules for decimals, custom increments and limits. |
| Segmented `Picker` | `LiquidSegments(items = listOf(value to label, …), selected = …, onSelected = …)`. Preserve value identity, disabled items, and whether a reselect has an action. |
| Menu-style or wheel `Picker` | `LiquidSelect(selected, items, onSelected, label = { … })` for one choice. `LiquidWheelPicker(components, onSelectedRowChange)` uses zero-based column and row indexes. Supply `GlassWheelColumn(labels, selectedRow, contentDescription = …)` and a positive odd `visibleRowCount`. |
| `NavigationStack`, `NavigationLink`, `TabView` | Keep the existing Android route graph, deep links, selected tab, Back behavior and per-tab scroll state. `LiquidScaffold` supplies bar slots. `LiquidToolbar` accepts `title`, `navigation` and `actions`. Place `LiquidDock` in `bottomBar` when replacing the tab strip. Bind `selectedKey` to the current route and `onSelected` to the existing navigation callback. Keep a separate Search action in `onSearch`. |
| `List`, `Form`, `Section`, `ForEach` | Pass `LiquidScaffold`’s padding to `LiquidListPage(contentPadding = padding)`. Use keyed lazy items, existing section headers, validation and field bindings. Apply insets once. Preserve existing swipe actions and reordering. |
| `TextField`, `SecureField`, `TextEditor`, `.searchable` | Keep the app’s Compose editor and IME behavior, secure entry, focus, autofill and query state. Use `LiquidPane` for surrounding glass when useful. Keep text selection and scrolling available to the editor. |
| `.sheet`, detents | Keep `LiquidSheet(visible, onDismissRequest, sheetState = …)` composed through dismissal. `rememberLiquidSheetState(skipPartiallyExpanded = false)` enables medium and large stops. Use `fitContent` for a short single-stop sheet. Preserve unsaved-change guards, keyboard insets and Back handling. |
| `.alert`, `.confirmationDialog` | `LiquidAlert(visible, onDismissRequest, title, buttons)` takes `GlassAlertButton` actions. A cancel action can use `GlassAlertRole.Cancel`. Button callbacks own dismissal. Use a sheet for a list of actions when that better matches the original interaction. |
| `Menu`, `.contextMenu` | `LiquidMenu` provides an anchor opener and a menu layer. Pass that layer to `LiquidMenuItem`. Count items and separators separately. For a custom context trigger use `LiquidPane(onLongClick = …)` and expose an accessible alternate action. |
| `ProgressView`, map, camera, video, custom chart | Keep the platform component and its lifecycle. Compose a separate toolbar or pane around it. Plan custom rendering, protected content and nested gestures per screen. |

### An anchored menu

Import `LiquidMenu`, `LiquidMenuItem`, `LiquidIconButton` and `GlassSymbol` from `dev.liquiddroid.compose`. Use this inside a composable with the screen’s `expanded` state, `setExpanded` callback and existing `onRename` action. `moreLabel` and `renameLabel` are localized strings.

```kotlin
LiquidMenu(
    expanded = expanded,
    onExpandedChange = setExpanded,
    itemCount = 1,
    anchor = { open ->
        LiquidIconButton(
            symbol = GlassSymbol.More,
            contentDescription = moreLabel,
            onClick = open,
        )
    },
) { layer, close ->
    LiquidMenuItem(
        title = renameLabel,
        backdrop = layer,
        onClick = {
            onRename()
            close()
        },
    )
}
```

## Dates, durations and colors

| SwiftUI intent | LiquidDroid input and callback | What the Android owner decides |
| --- | --- | --- |
| Day-only `DatePicker` | `LiquidDatePicker(date, onDateChange)` with `java.time.LocalDate` | Use inclusive `minimumDate` and `maximumDate`. `GlassDatePickerStyle.Inline` displays a calendar. `Compact`, `Automatic` and `Wheels` are also available. |
| Time-only or combined `DatePicker` | `LiquidTimePicker(time, onTimeChange)` with `LocalTime` or `LiquidDateTimePicker(dateTime, onDateTimeChange)` with `LocalDateTime` | Use the app’s zone when converting an instant. Define daylight-saving behavior at the persistence boundary. Follow the device 12/24-hour preference unless the feature overrides it. `minuteInterval` must divide 60 and be between 1 and 30. |
| `MultiDatePicker`, calendar, month/year selection | `LiquidCalendar(date, onDateChange, selectedDates = …)` or `LiquidMonthYearPicker(month, onMonthChange)` with `YearMonth` | The owner updates the highlighted set on each tap. Implement range endpoints and invalid dates in the app. Pair controlled `visibleMonth` with `onVisibleMonthChange`. |
| Countdown or timer duration | `LiquidCountdownPicker(duration, onDurationChange)` or `LiquidTimerPicker(duration, onDurationChange)` with `java.time.Duration` | Countdown uses hours and minutes. Timer adds seconds and displays up to 23:59:59. The app owns start, pause, elapsed time, alarms, notifications and longer durations. |
| `ColorPicker` | `LiquidColorWell(color, onColorChange, title)` for a self-presenting control. `LiquidColorPicker(visible, color, onColorChange, onDismiss, title)` for a custom anchor. | Use Compose `Color`. Preserve alpha, gamut and serialization rules explicitly. Pass an authorized `ImageBitmap` as `eyedropperSource` when available. Use draft state if Cancel must revert edits. |

## State, touch and verification

- Translate `@Binding` to the current Android value plus a callback. Keep persistent state in the existing owner. Use `rememberSaveable` for appropriate transient UI state. Persist stable IDs rather than translated labels or list offsets.
- Let controls handle their own gestures and haptics. Avoid a second clickable wrapper or pulse. Check drag cancellation, disabled controls, nested scrolling, and a vertical swipe that starts on a slider. Respect `GlassSettings(haptics = false)` and `reducedTransparency`. Honor the app’s motion preferences when adding transitions.
- Verify TalkBack names, roles, values and focus order. Test large text, RTL, light and dark themes, rotation, process recreation, system Back and keyboard dismissal. Keep useful touch targets even when the visual is compact.
- Compare the same data, locale, state and gesture on both platforms. Record mismatches in layout, transitions, accessibility and input. A matching ID establishes a test target. It cannot prove pixel or timing parity.
- Compile the affected module and run its existing focused tests. Report each adapted call, each manual screen and anything unverified. The current bundle targets Android 12+ and arm64-v8a. Check the [installation requirements](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/docs/local-bundle.md) before changing an app’s device support.

## Optional native Rune surface

For an isolated Rust-rendered scene, use `dev.liquiddroid.liquid.liquidScene` and `LiquidDroid(scene, modifier)`. The scene builder has `button`, `toggle`, `slider`, `segments`, `picker`, `calendar`, `actionMenu`, `actionSheet` and `navigationBar`. Assign stable positive integer IDs and map them to app actions. Keep one active Rune surface per process. A Compose test tag on its host identifies the surface, so verify individual native controls through their own accessibility semantics and interaction tests. See the [native setup](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/docs/native.md) and [Rune API map](https://github.com/NiladriHazra/LiquidDroid/blob/v0.3.0/docs/components.md).
