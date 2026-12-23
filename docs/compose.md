# Compose guide

[Download the Android starter](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Compose-arm64.zip) · [Install in an existing app](integration.md) · [Find a control](#choose-a-control) · [Browse the examples](#examples)

LiquidDroid supplies Kotlin composables for Android 12 and later. You own the state and callbacks. The release includes the renderer for `arm64-v8a` devices. Open the [starter activity](../examples/android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt) to see a complete screen, a planning sheet and a Rune destination in one file.

## Setup

To adopt several screens at once, [preview the installer](local-bundle.md#adopt-controls-across-an-app). It can adapt common Material 3 calls in the modules you choose. For a single button, import `dev.liquiddroid.compose.material3.Button as GlassButton` and change just that call. Both paths can share an app host.

```kotlin
AppTheme {
    LiquidDroidApp(settings = GlassSettings(adaptiveColor = true)) {
        AppNavHost()
    }
}
```

The host preserves Material styles by default. `GlassSettings(haptics = false)` mutes LiquidDroid feedback. For stronger taps, declare `android.permission.VIBRATE` in the app manifest and set `strongHaptics = true` on `LiquidDroidApp`. The app still respects device feedback settings. A plain host uses your theme’s surface. Add a local `LiquidGlassHost` where the controls should refract a real image, list or canvas.

For an existing app, copy the [bundled libraries](local-bundle.md#add-it-to-an-existing-compose-app) and add `implementation(liquiddroid.compose)`. Inside this repository, initialize the pinned source dependency with `git submodule update --init --recursive` and use `implementation(project(":compose"))`. The build uses JDK 21 and compile SDK 37.1. Keep the source dependency at the revision recorded by Git so the UI and graphics modules match.

## Add an icon button

This example works inside a plain Compose screen. It uses a uniform theme surface until you provide a backdrop.

```kotlin
import androidx.compose.runtime.Composable
import dev.liquiddroid.compose.GlassSymbol
import dev.liquiddroid.compose.LiquidIconButton

@Composable
fun PlaybackButton(playing: Boolean, onPlayingChange: (Boolean) -> Unit) {
    LiquidIconButton(
        symbol = if (playing) GlassSymbol.Pause else GlassSymbol.Play,
        contentDescription = if (playing) "Pause" else "Play",
        prominent = true,
    ) { onPlayingChange(!playing) }
}
```

The default button is 48 dp across with a 22 dp icon. Adjust `size` and `iconSize` independently. Use `GlassSymbol.Vector(yourImageVector)` for app artwork or `GlassSymbol.Named("slider.horizontal.3")` for a catalog symbol. `GlassSymbol.Back` and `Forward` mirror in right-to-left layouts. When a text label already names the action, use `LiquidIcon(GlassSymbol.Check, contentDescription = null)` inside `LiquidButton`. See [the playback controls](../gallery/src/main/kotlin/dev/runedroid/gallery/components/FadePlaybackActions.kt).

## Choose a backdrop

| What sits behind the controls | Use |
| --- | --- |
| A single photo | `LiquidWallpaperHost(image)` crops the bitmap to fill its bounds and reuses the recorded image. |
| A scrolling list, a changing image or a gradient | `LiquidGlassHost(backdrop = { ... })` draws the content and controls in separate layers. |
| A flat fill | `LiquidGlassHost(background = color)` can reuse the sampled color while the control moves. |
| A page with a floating header or footer | `LiquidScaffold` and `LiquidListPage` share a page backdrop and content padding. |

The host samples Compose content inside its own layer. Camera and video `SurfaceView` instances and native Rune windows have separate compositors.

## Put controls on a photo

Pass a decoded `ImageBitmap`. For a local JPEG you can call `ImageBitmap.imageResource(R.drawable.lagoon)` with `androidx.compose.ui.res.imageResource` imported. The starter ZIP includes this photo.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*

@Composable
fun PhotoOptions(photo: ImageBitmap) {
    var haptics by rememberSaveable { mutableStateOf(true) }
    LiquidGlassTheme(GlassSettings(haptics = haptics)) {
        LiquidWallpaperHost(photo, Modifier.fillMaxSize()) {
            LiquidPane(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .safeDrawingPadding().padding(20.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Haptic feedback", Modifier.weight(1f))
                    LiquidSwitch(
                        haptics, { haptics = it },
                        Modifier.semantics { contentDescription = "Haptic feedback" },
                    )
                }
            }
        }
    }
}
```

`GlassSettings.haptics` defaults to true. Android still controls whether feedback plays. Turning it off silences requests from the themed controls and embedded Rune views. The example keeps the setting across activity recreation. For a lasting preference, save the value in your settings store as the [gallery does](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryOptions.kt).

`GlassSettings` also controls appearance, reduced transparency, diffusion, refraction and adaptive color. Hosts inherit the surrounding theme and font. Set `reducedTransparency = true` to disable sampling. Android 12 and 12L use a blur fallback in Compose. Use a regular glass recipe for labels over busy images. Check foreground contrast in both light and dark mode before switching to Clear.

### Stronger taps

The default delegates to Android. To use the stronger clicks from the gallery, add
`<uses-permission android:name="android.permission.VIBRATE" />` to the app manifest.
This is a normal permission. The reusable library leaves the choice to your app.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidGlassTheme
import dev.liquiddroid.compose.rememberLiquidTouchFeedback

@Composable
fun AppGlass(enabled: Boolean, strong: Boolean, content: @Composable () -> Unit) {
    val feedback = rememberLiquidTouchFeedback(strong)
    CompositionLocalProvider(LocalHapticFeedback provides feedback) {
        LiquidGlassTheme(GlassSettings(haptics = enabled), content = content)
    }
}
```

Apply this once above your app's controls. Taps and confirmations get a distinct click.
Choices and wheel detents use lighter feedback. `LiquidVolumeSlider` ticks at mute and
full volume. A continuous drag between those limits stays quiet. Avoid vibrating again
in the callback. Without vibration permission the same code uses Android's built-in feedback.
On a phone, use **Settings → Haptic feedback → Test haptics** in the gallery and compare
both positions of **Stronger taps**. Android's touch settings and the device motor affect the result.

## Keep scrolling content live

Pass your existing screen to `library`. Keep the button in the foreground slot so the backdrop never samples the button itself.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.liquid.ButtonStyle

@Composable
fun Player(
    library: @Composable BoxScope.() -> Unit,
    playing: Boolean,
    setPlaying: (Boolean) -> Unit,
) {
    LiquidGlassHost(Modifier.fillMaxSize(), backdrop = library) {
        LiquidButton(
            title = if (playing) "Pause" else "Play",
            onClick = { setPlaying(!playing) },
            style = ButtonStyle.Prominent,
            modifier = Modifier.align(Alignment.BottomCenter)
                .navigationBarsPadding().padding(20.dp).width(196.dp),
        )
    }
}
```

## Pick dates, colors and durations

Paste this screen into a Compose app. A date and time edit the same local appointment. The timer selects a duration. The app decides when that timer starts.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*
import java.time.Duration
import java.time.LocalDate

@Composable
fun SessionEditor(photo: ImageBitmap? = null) {
    var start by rememberSaveable { mutableStateOf(LocalDate.now().atTime(9, 0)) }
    var marker by rememberSaveable { mutableIntStateOf(0xFF007AFF.toInt()) }
    var seconds by rememberSaveable { mutableLongStateOf(1_500L) }
    LiquidGlassTheme {
        LiquidGlassHost(MaterialTheme.colorScheme.surface, Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().safeDrawingPadding()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Starts", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidDatePicker(start.toLocalDate(), { start = start.with(it) })
                    LiquidTimePicker(start.toLocalTime(), { start = start.with(it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Marker", Modifier.weight(1f))
                    LiquidColorWell(
                        color = Color(marker), onColorChange = { marker = it.toArgb() },
                        title = "Marker color", eyedropperSource = photo,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Text("Duration", style = MaterialTheme.typography.titleMedium)
                LiquidTimerPicker(
                    Duration.ofSeconds(seconds), { seconds = it.seconds },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
```

- Use `LiquidDateTimePicker` when the first or last day has time limits. Use `GlassDatePickerStyle.Inline` for an embedded calendar or `Wheels` for rotating columns. Date and time values use the caller’s local calendar, without time zone conversion.
- The clock follows the device’s 12 or 24-hour setting. A custom `minuteInterval` must divide 60 and be between 1 and 30. Initialize the time on that interval.
- Supply a CPU-readable bitmap to enable the color eyedropper. It samples that bitmap. The well still opens the color selector without a bitmap.
- `LiquidTimerPicker` uses hours, minutes and seconds from zero through 23:59:59. `LiquidCountdownPicker` selects hours and minutes with an optional minute interval. To start, pause or resume a timer, see the [gallery clock](../gallery/src/main/kotlin/dev/runedroid/gallery/components/TimerExample.kt).

## Keep a list behind floating controls

Pass the scaffold padding to the list so the first and last rows stay reachable. Set `edgeBlur = false` if the bars are opaque.

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*

@Composable
fun ListeningModes(selected: Int, choose: (Int) -> Unit) {
    val modes = remember { listOf(0 to "Day", 1 to "Night") }
    LiquidGlassTheme {
        LiquidScaffold(
            topBar = {
                LiquidSegments(
                    modes, selected, choose,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            },
        ) { insets ->
            LiquidListPage(contentPadding = insets) {
                items(40) { index -> Text("Track ${index + 1}", Modifier.padding(20.dp)) }
            }
        }
    }
}
```

### Connect a dock to existing routes

Put [`LiquidDock`](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidDock.kt) in the scaffold’s `bottomBar`. Pass the current top-level destination as `selected`. Reuse the same route keys when restoring state or opening a deep link.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.liquiddroid.compose.LiquidDock
import dev.liquiddroid.compose.LiquidDockItem
import dev.liquiddroid.compose.LiquidDockSymbol

@Composable
fun MusicDock(selected: String, navigate: (String) -> Unit, openSearch: () -> Unit) {
    val tabs = remember {
        listOf(
            LiquidDockItem("home", "Home", LiquidDockSymbol.House),
            LiquidDockItem("saved", "Saved", LiquidDockSymbol.Star),
            LiquidDockItem("audio", "Audio", LiquidDockSymbol.Waveform),
            LiquidDockItem("settings", "Settings", LiquidDockSymbol.Gearshape),
        )
    }
    LiquidDock(items = tabs, selectedKey = selected, onSelected = navigate, onSearch = openSearch)
}
```

Search opens independently and leaves the selected tab in place. Use `onReselect` to scroll the current page to the top. The dock already handles navigation bar insets. Pass `windowInsets = WindowInsets(0)` if the parent applies them.

For a screen that owns its tab content directly, [`LiquidTabHost`](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidTabHost.kt) retains visited tabs. Its content receives the tab key and an `active` flag. Use the flag to pause playback and disable Back handlers on hidden tabs. Only list inexpensive, side-effect-free pages in `prepare`.

## Choose a control

| Need | API and state |
| --- | --- |
| Press or hold | `LiquidButton`, `LiquidIconButton` and `LiquidPane`. A titled loading button keeps its name and reports progress. For a hold-only pane, supply just `onLongClick`. |
| Adjust a value | `LiquidSwitch`, `LiquidStepper`, `LiquidSlider` or `LiquidAdaptiveSlider`. Use a positive step and an inclusive range. |
| Choose a mode | `LiquidSegments` accepts stable keys paired with labels. The adaptive overload expands one segment into a slider. |
| Navigate across tabs | [`LiquidDock`, `LiquidDockItem` and `LiquidTabHost`](#connect-a-dock-to-existing-routes). Bind selection to the app’s destination. |
| Pick a value | `LiquidSelect`, `LiquidWheelPicker` and `GlassWheelColumn`. Write the requested selection to state when the callback fires. |
| Schedule | `LiquidDatePicker`, `LiquidTimePicker`, `LiquidDateTimePicker` and `LiquidMonthYearPicker` take local date and time values. |
| Mark dates | `LiquidCalendar` accepts inclusive bounds and optional `selectedDates`. Toggle the tapped day in your set, and use `decoration` to mark events. |
| Set a duration | `LiquidCountdownPicker` for two wheels or `LiquidTimerPicker` for three. |
| Choose a color | `LiquidColorWell` opens its picker. For a custom anchor, control `LiquidColorPicker` with `visible`. |
| Show actions | `LiquidMenu` supplies a backdrop and close callback. Include both item and separator counts. |
| Confirm or edit | Keep `LiquidAlert` and `LiquidSheet` composed as `visible` changes. Your callbacks decide when to close them. |

A hold-only pane exposes the action to TalkBack and keyboard users through Menu or Shift+F10. Give adaptive controls a bounded width in a horizontal list. Wheels default to 320 dp and can fill a wider parent with `Modifier.fillMaxWidth()`.

For a short sheet, use `fitContent = true` as in the [starter](../examples/android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt#L134-L170). For a medium detent, pass `rememberLiquidSheetState(skipPartiallyExpanded = false, mediumHeight = 360.dp)` as the sheet state. A custom header exposes `LocalLiquidSheetContentPadding` for the scrolling body.

## Examples

The gallery opens on **Components**. Switch between previews and the compact list using the upper-left button. Search for a component, behavior or material. **Settings → Haptic feedback** controls touch feedback. **Show FPS** adds a readout to both Compose and Rune screens. Turn it off when recording benchmark results.

The [showcase](../gallery/src/main/kotlin/dev/runedroid/gallery/Showcase.kt) provides shared navigation, safe areas, theme and glass layers. Use the functions in these files as starting points for state in your own application.

| Screen | Behaviors |
| --- | --- |
| [Materials](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Materials.kt) | Three regular recipes, Clear, button emphasis, grouped toolbar actions and glass fusion |
| [Adaptive Glass](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Adaptive.kt) | Move one pane over a split light and dark background, using drag or accessibility actions |
| [Controls](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ControlExamples.kt) and [mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/components/MixerSettings.kt) | Switches, steppers, segments, continuous and fixed stops, volume, adaptive listening and count-in |
| [Navigation and indicators](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Navigation.kt) | Collapsing tabs, badges, scrollable tabs, button sizes, a 16-track pager and scrubber, download progress and empty states |
| [Lists](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ListExamples.kt) | Preferences, grids, refresh, filtering, swipe, undo and reordering |
| [Presentations](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PresentationExamples.kt) and [recording sheets](../gallery/src/main/kotlin/dev/runedroid/gallery/components/RecordingSheets.kt) | Cascading menus, switches, popovers, alerts, action sheets and detents |
| [Pickers](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PickerExamples.kt) | Wheels, color, [date and time](../gallery/src/main/kotlin/dev/runedroid/gallery/components/DatePickerExamples.kt), countdown, inline calendar, multiple dates and a [timer](../gallery/src/main/kotlin/dev/runedroid/gallery/components/TimerExample.kt) |
| [Typography and editing](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Reading.kt) | Dynamic Type sizes, selection, keyboard and editing actions |
| [Messages](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Messages.kt) | Reactions, quotes, pins, editing and deletion |
| [Browse and search](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Browse.kt) | Picture grid, compact list, keyword search and a sidebar on wide screens |
| [Settings](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Catalog.kt) | Appearance, diffusion preview, navigation and display options |

Open **Rune gallery** to try the [native scene API](components.md). The two renderers have separate input and graphics pipelines. Test a component in its intended renderer before using comparative timings.

## Check the rendering

Build on the local machine. Run the instrumentation package on a dedicated test device selected by serial.

```sh
./scripts/liquiddroid --max-workers=1 :compose:testDebugUnitTest :gallery:assembleDebug :gallery:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/androidTest/debug/gallery-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" shell am instrument -w dev.runedroid.gallery.test/androidx.test.runner.AndroidJUnitRunner
```

[MaterialParityTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/MaterialParityTest.kt) renders the same scene through the direct material APIs and the Compose host. It compares the in-app pixels, changes the background, presses a button, drags a slider and toggles a switch. The test covers these fixtures only. It does not measure frame rate or establish visual equivalence with a different operating system.

[NativeBackdropTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/NativeBackdropTest.kt) uses PixelCopy to read the Rune surface on Android 13 and newer. It compares the interiors and edges of two glass recipes over the same photo in light and dark appearances. Labels are outside the comparison. This test requires a portrait phone layout and normal text scale.

[LiquidHapticsTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/LiquidHapticsTest.kt) checks requested feedback with a test recorder. [PublicApiTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/PublicApiTest.kt) exercises scrolling under floating bars and disabling an open color well. [ShowcaseTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/ShowcaseTest.kt) opens the real gallery, recreates an activity while a pane is displaced, exercises search and tabs, and uses an action sheet and alert.

The gallery ships an original Pearl wallpaper. To regenerate the light and dark artwork on a Mac, run `scripts/render-wallpaper.sh`. The Rust renderer exports each image directly from its shader. For local review builds, `-PgalleryWallpaperDirectory=path/to/images` accepts a directory with `ios27_wallpaper_light.png` and `ios27_wallpaper_dark.png`. Use images you have permission to use. Default builds use the original artwork in [gallery/art](../gallery/art).

To check the gallery against the pinned source sample, use the same Android device, wallpaper, appearance, system font and default font scale for both debug builds. Capture unedited PNGs at 720 × 1560 pixels and 300 dpi. Let each transition settle. Compare the top of Materials, the end of the list, the ellipsis menu at the end and the initial Adaptive Glass pane separately.

```sh
# Requires Python 3 and Pillow
for screen in top bottom menu adaptive; do
    python3 scripts/compare-materials.py "$screen" "sample/$screen.png" "gallery/$screen.png" || exit 1
done
```

The script prints a full-frame difference for context, including the status bar and app navigation. Each named region is checked independently against a mean absolute RGB error of at most 0.35 on a 0–255 scale. At most 0.5% of pixels may differ by more than three levels in any channel. There is no automatic alignment or color adjustment.
