# Compose guide

The Compose host draws a live backdrop and a separate foreground in the same window. Put the photo, map drawing, scrolling list or existing Compose content in `backdrop`. Keep the glass and its labels in `content`. A child surface with a separate compositor, including a Rune window, cannot be sampled by this host.

## Setup

For an independent project, use the [Android starter](local-bundle.md) or follow the [mobile integration guide](integration.md). For an app in this checkout, initialize the pinned source dependency once per clone, then add the Compose module.

```sh
git submodule update --init --recursive
```

```kotlin
dependencies {
    implementation(project(":compose"))
}
```

This build uses JDK 21, Android 12 or later and a 64-bit ARM device. Keep the source dependency at the revision recorded by Git. The included build resolves the core, graphics, icons, UI, preferences and scaffold modules together. A published binary with the same version number can have different shader and input behavior. The [Kotlin entry points](../compose/src/main/kotlin/dev/runedroid/compose/LiquidGlass.kt) delegate drawing, gesture ownership and motion to these modules. The source modules retain their original package names and notices.

## Keep scrolling content live

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.*
import dev.runedroid.liquid.ButtonStyle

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

The host owns the sampling layer. A control does not need to capture a screenshot or upload the whole screen for each gesture. `LiquidPane` accepts `RegularSmall`, `RegularMedium`, `RegularLarge` and `Clear`. Use a regular material with text over busy content. Clear transmits more detail, so check foreground contrast on the lightest and darkest parts of an image. `GlassSettings` controls appearance, transparency, diffusion and adaptive color. Set `reducedTransparency` to disable sampling. On Android 12 and 12L the Compose path uses the platform blur fallback. The native path uses its own wgpu shader.

When the whole backdrop is a single color, use `LiquidGlassHost(background = Color.White, modifier = Modifier.fillMaxSize()) { … }`. It can reuse the material while the sampled region stays within the same uniform fill. Use the backdrop slot for artwork, gradients and changing content.

Both hosts inherit `GlassSettings` and the font from the surrounding `LiquidGlassTheme`. You can override either at a host without changing the other. A titled `LiquidButton` keeps its name and reports indeterminate progress while loading. For a pane that only opens a context menu, set `onLongClick` and leave `onClick` unset. TalkBack can invoke the hold action directly. With a keyboard, press Menu or Shift+F10.

## Keep a list behind floating controls

Use `LiquidScaffold` when a header or footer needs to sample the page. Pass its padding through to `LiquidListPage` so the first and last rows are reachable. Set `edgeBlur = false` if both bars are opaque.

```kotlin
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
                items(40) { index ->
                    androidx.compose.material3.Text("Track ${index + 1}", Modifier.padding(20.dp))
                }
            }
        }
    }
}
```

## Choose a control

| Need | API and state |
| --- | --- |
| Press or hold | `LiquidButton` and `LiquidIconButton`. Give an icon-only action a content description. |
| Adjust a value | `LiquidSwitch`, `LiquidStepper`, `LiquidSlider` or `LiquidAdaptiveSlider`. Use a positive step and an inclusive range. |
| Choose a mode | `LiquidSegments` accepts stable keys paired with labels. Its adaptive overload can turn a selected segment into a slider. |
| Pick a value | `LiquidSelect`, `LiquidWheelPicker` and `GlassWheelColumn`. Update the selected value when the callback fires. |
| Schedule | `LiquidDatePicker`, `LiquidTimePicker`, `LiquidDateTimePicker` and `LiquidCountdownPicker` use local Java time values. A minute interval must divide 60 and be between 1 and 30. |
| Choose a color | `LiquidColorWell` opens its own picker. For a custom anchor, control `LiquidColorPicker` with `visible`. |
| Show actions | `LiquidMenu` supplies a backdrop and a close callback to its rows. Use `LiquidMenuItem` and `LiquidMenuSeparator` and include both counts. |
| Confirm or edit | Keep `LiquidAlert` and `LiquidSheet` in composition as `visible` changes. Button callbacks decide when to close the alert. |

Give adaptive controls a bounded width in a horizontal list. The wheel defaults to 320 dp and can fill a wider parent with `Modifier.fillMaxWidth()`.

Use `rememberLiquidSheetState(skipPartiallyExpanded = false, mediumHeight = 360.dp)` for a sheet with a medium detent. Pass the state to `LiquidSheet`. A sheet with a custom header exposes `LocalLiquidSheetContentPadding` for its scrolling body.

## Examples

The gallery opens on **Components**. Switch between previews and the compact list using the upper-left button. Search for a component, behavior or material. **Settings → Show FPS** adds a readout to both Compose and Rune screens. Turn it off when recording benchmark results.

The [showcase](../gallery/src/main/kotlin/dev/runedroid/gallery/Showcase.kt) provides shared navigation, safe areas, theme and glass layers. Use the functions in these files as starting points for state in your own application.

| Screen | Behaviors |
| --- | --- |
| [Materials](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Materials.kt) | Three regular recipes, Clear, button emphasis, grouped toolbar actions and glass fusion |
| [Adaptive Glass](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Adaptive.kt) | Move one pane over a split light and dark background, using drag or accessibility actions |
| [Controls](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ControlExamples.kt) and [mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/components/MixerSettings.kt) | Switches, steppers, segments, continuous and fixed stops, volume, adaptive listening and count-in |
| [Navigation and indicators](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Navigation.kt) | Collapsing tabs, badges, scrollable tabs, button sizes, a 16-track pager and scrubber, download progress and empty states |
| [Lists](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ListExamples.kt) | Preferences, grids, refresh, filtering, swipe, undo and reordering |
| [Presentations](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PresentationExamples.kt) and [recording sheets](../gallery/src/main/kotlin/dev/runedroid/gallery/components/RecordingSheets.kt) | Cascading menus, switches, popovers, alerts, action sheets and detents |
| [Pickers](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PickerExamples.kt) | Wheels, color, date, time, countdown, inline calendar and multiple dates |
| [Typography and editing](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Reading.kt) | Dynamic Type sizes, selection, keyboard and editing actions |
| [Messages](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Messages.kt) | Reactions, quotes, pins, editing and deletion |
| [Browse and search](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Browse.kt) | Picture grid, compact list, keyword search and a sidebar on wide screens |
| [Settings](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Catalog.kt) | Appearance, diffusion preview, navigation and display options |

Open Browse and select Rune gallery for the [native scene API](components.md). The two renderers have separate input and graphics pipelines. Test a component in its intended renderer before using comparative timings.

## Check the rendering

Build on the local machine. Run the instrumentation package on a dedicated test device selected by serial.

```sh
./gradlew --max-workers=1 :compose:testDebugUnitTest :gallery:assembleDebug :gallery:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/androidTest/debug/gallery-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" shell am instrument -w dev.runedroid.gallery.test/androidx.test.runner.AndroidJUnitRunner
```

[MaterialParityTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/MaterialParityTest.kt) renders the same scene through the direct material APIs and the Compose host. It compares the in-app pixels, changes the background, presses a button, drags a slider and toggles a switch. The test covers these fixtures only. It does not measure frame rate or establish visual equivalence with a different operating system.

[NativeBackdropTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/NativeBackdropTest.kt) uses PixelCopy to read the Rune surface on Android 13 and newer. It compares the interiors and edges of two glass recipes over the same photo in light and dark appearances. Labels are outside the comparison. This test requires a portrait phone layout and normal text scale.

[PublicApiTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/PublicApiTest.kt) exercises scrolling under floating bars and disabling an open color well. [ShowcaseTest](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/ShowcaseTest.kt) opens the real gallery, recreates an activity while a pane is displaced, exercises search and tabs, and uses an action sheet and alert.

The gallery ships an original Pearl wallpaper. To regenerate the light and dark artwork on a Mac, run `scripts/render-wallpaper.sh`. The Rust renderer exports each image directly from its shader. For local review builds, `-PgalleryWallpaperDirectory=path/to/images` accepts a directory with `ios27_wallpaper_light.png` and `ios27_wallpaper_dark.png`. Use images you have permission to use. Default builds use the original artwork in [gallery/art](../gallery/art).

To check the gallery against the pinned source sample, use the same Android device, wallpaper, appearance, system font and default font scale for both debug builds. Capture unedited PNGs at 720 × 1560 pixels and 300 dpi. Let each transition settle. Compare the top of Materials, the end of the list, the ellipsis menu at the end and the initial Adaptive Glass pane separately.

```sh
# Requires Python 3 and Pillow
for screen in top bottom menu adaptive; do
    python3 scripts/compare-materials.py "$screen" "sample/$screen.png" "gallery/$screen.png" || exit 1
done
```

The script prints a full-frame difference for context, including the status bar and app navigation. Each named region is checked independently against a mean absolute RGB error of at most 0.35 on a 0–255 scale. At most 0.5% of pixels may differ by more than three levels in any channel. There is no automatic alignment or color adjustment.
