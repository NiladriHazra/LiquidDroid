# Compose guide

The Compose host draws a live backdrop and a separate foreground in the same window. Put the photo, map drawing, scrolling list or existing Compose content in `backdrop`. Keep the glass and its labels in `content`. A child surface with a separate compositor, including a Rune window, cannot be sampled by this host.

## Setup

Initialize the pinned source dependency once per clone, then add the Compose module to the Android application.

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

## Examples

The [showcase](../gallery/src/main/kotlin/dev/runedroid/gallery/Showcase.kt) provides shared navigation, safe areas, theme and glass layers. Use the functions in these files as starting points for state in your own application.

| Screen | Behaviors |
| --- | --- |
| [Materials](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Materials.kt) | Three regular recipes, Clear, button emphasis, grouped toolbar actions and glass fusion |
| [Controls](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ControlExamples.kt) | Switches, steppers, segments, tick marks, volume, adaptive slider, animated progress |
| [Navigation and indicators](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Navigation.kt) | Collapsing tabs, badges, scrollable tabs, button sizes, page scrubber and empty states |
| [Lists](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ListExamples.kt) | Preferences, filtering, swipe, undo and reordering |
| [Presentations](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PresentationExamples.kt) | Menus, checks, submenus, tooltip, popover, alerts, action sheet and detents |
| [Pickers](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PickerExamples.kt) | Combined wheels, color picker, date, time and calendar |
| [Typography, text editing and messages](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Reading.kt) | Text styles, selection, keyboard, message bubbles, reactions and context actions |
| [Browse, search and settings](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Catalog.kt) | Full-text filtering, appearance and diffusion controls |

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

The gallery ships an original pearl wallpaper. To regenerate both sizes of the light and dark artwork on a Mac, run `scripts/render-wallpaper.sh`. The Rust renderer exports each image directly from its shader. For local review builds, `-PgalleryWallpaperDirectory=path/to/images` accepts a directory with `ios27_wallpaper_light.png` and `ios27_wallpaper_dark.png`. Use images you have permission to use. Default builds use the original artwork in [gallery/art](../gallery/art).
