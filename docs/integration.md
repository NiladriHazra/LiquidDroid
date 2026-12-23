# Use LiquidDroid in a mobile app

LiquidDroid is an Android UI library. Add individual Compose controls to a screen you already have, or let the Rust and Rune renderer own a destination. The [gallery APK](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery-arm64.apk) lets you try the controls. The [Android Studio starter ZIP](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Compose-arm64.zip) contains the library and a runnable Kotlin project.

Upgrading an existing 0.2 installation? Follow the [package and import migration](local-bundle.md#upgrade-from-02) before adding the new dependency.

## Apply it across an app

For a Kotlin DSL project, start with the [installer and one-screen examples](local-bundle.md#adopt-controls-across-an-app). The installer previews which buttons, switches and sliders it can adapt. It can also add a shared `LiquidDroidApp` inside a conventional activity theme. Custom screens keep their existing behavior until you choose a replacement.

Have a SwiftUI reference app? Follow the [paired screen walkthrough](../examples/paired/README.md). Your agent can start with the [migration workflow](../.agents/skills/liquiddroid-port/SKILL.md) and [SwiftUI control map](swiftui-controls.md). The source comparison stays local.

Use `--module` to select shared design-system modules. Use `--only` or `--file` to limit the first change. Add `--setup-only` if you only want the library. The manual steps below give the same dependency setup.

## Add it to an existing app

Use Compose, Android 12 or newer, compile SDK 37.1 or higher and an `arm64-v8a` device. The ZIP includes the native libraries, so you can use either renderer from Kotlin without a Rust toolchain.

1. Extract the starter. Copy its `vendor/liquiddroid/` folder, including notices, beside your app’s `settings.gradle.kts`.
2. Add the settings script below after the existing plugin and repository blocks.
3. Add the dependency to the app module and sync Gradle. Keep the usual Google and Maven Central repositories.

```kotlin
// settings.gradle.kts
apply(from = "vendor/liquiddroid/liquiddroid.settings.gradle")
```

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(liquiddroid.compose)
}
```

Paste this function into a Kotlin file and call `FavoriteAction` from a screen that already owns the favorite state. It draws against the theme surface until you add a live host.

```kotlin
import androidx.compose.runtime.Composable
import dev.liquiddroid.compose.GlassSymbol
import dev.liquiddroid.compose.LiquidIconButton

@Composable
fun FavoriteAction(favorite: Boolean, onChange: (Boolean) -> Unit) {
    LiquidIconButton(
        symbol = if (favorite) GlassSymbol.HeartFilled else GlassSymbol.Heart,
        contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
        prominent = favorite,
    ) { onChange(!favorite) }
}
```

Use your app’s localized strings and existing state owner in production. See [bundle setup and troubleshooting](local-bundle.md) for project requirements, other ABIs and repository policies.

## Choose where the glass belongs

| Goal | Working example |
| --- | --- |
| Put a button over a scrolling screen | [Live Compose backdrop](compose.md#keep-scrolling-content-live) |
| Draw over a single photo and control haptics | [Wallpaper host](compose.md#put-controls-on-a-photo) |
| Edit date, time, color or a timer | [Session editor](compose.md#pick-dates-colors-and-durations) |
| Present the controls in a sheet | [Starter visit planner](../examples/android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt#L134-L170) |
| Give Rune a full destination | [Kotlin scene and shared night mode](../examples/android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt#L55-L77) |
| Keep an existing Fragment | [ComposeView binding](#add-one-control-to-an-xml-fragment) |

**Try the starter.** Open the extracted folder in Android Studio using JDK 21 and run the app. Tap the sliders at the top right, select a date, time and marker color, then tap the checkmark. Tap the resulting date chip to edit the plan. The color picker’s eyedropper samples the lagoon photo.

Turn on **Night mode**, tap **Explore by night**, then tap **Clear Large** and **Return**. The switch turns off because both renderers update the same Kotlin value. The visit survives this round trip. The example stores screen state across activity recreation. For long-term storage, connect the callbacks to your app’s persistence layer.

## Embed a Rune example

This destination displays the native Buttons example. Android owns the route and both Back actions use the same callback. Paste it into an activity with Compose and `activity-compose` enabled.

```kotlin
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import dev.liquiddroid.liquid.GalleryExample
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.galleryScene

@Composable
fun ButtonStudy(onExit: () -> Unit) {
    val exit by rememberUpdatedState(onExit)
    BackHandler { exit() }
    val scene = remember {
        galleryScene(GalleryExample.Buttons) { exit() }
    }
    LiquidDroid(scene, Modifier.fillMaxSize())
}
```

For the full native gallery, pass `GalleryExample.Materials`. The optional `onPicker` callback lets your Android navigation open Compose pickers from that gallery. Your app then owns those routes and their Back behavior. See [the gallery scene API](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/GalleryScene.kt).

For your own screen, use [`liquidScene`](components.md#api-map) with stable positive control IDs, rebuild it when its input state changes and keep one `LiquidDroid` host. Rune samples its own scene. Compose glass can sample the content drawn inside its own backdrop.

## Give a coding assistant one change at a time

After setup, paste a prompt and substitute the name of your screen or state owner.

**Add an action to a photo**

> In PhotoDetail, use LiquidWallpaperHost for the existing photo bitmap. Put a LiquidIconButton with GlassSymbol.Heart or HeartFilled inside the top safe area. Bind it to the existing favorite state and localized action label. Honor the app’s haptics preference with GlassSettings. Keep navigation and loading states intact. Check light mode, dark mode, TalkBack and rapid taps.

**Switch between views**

> On the Library screen, replace the All and Favorites selector with LiquidSegments. Pair each existing filter key with a localized label. Bind selected and onSelected to the existing filter state. Keep the scrolling list in LiquidGlassHost’s backdrop and the selector above it. Preserve current insets and scroll position. Build the app and test tapping and dragging in both directions.

**Add a date and time**

> Add LiquidDateTimePicker to the existing event editor. Use its current local date and time and respect the allowed range. Preserve the existing time zone conversion at the save boundary. Keep the editor open until Save or Cancel. Test the earliest and latest times and both clock formats.

**Adjust playback**

> Replace the player’s volume slider with LiquidSlider inside the existing glass host. Preserve valueRange and disabled state. Use onValueChange for live feedback and onValueChangeFinished for the final save. Keep the accessible name and player callbacks. Test both endpoints, a drag and TalkBack adjustment.

**Try a Rune screen**

> Add a settings destination using liquidScene and LiquidDroid. Give the Night mode toggle and Return button distinct, stable positive IDs. Read the same setting as the previous screen. Rebuild the scene when that setting changes. Keep the app’s existing navigation. Verify that Return and Android Back both preserve the setting.

## Add one control to an XML fragment

An Android project with Compose enabled can try a [ComposeView inside a Fragment](https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/compose-in-views). This adaptation uses a solid background. Only content drawn inside the host can show through the glass. Nearby XML views and separate camera or video surfaces are outside it.

Add this row to the fragment layout.

```xml
<androidx.compose.ui.platform.ComposeView
    android:id="@+id/save_action"
    android:layout_width="match_parent"
    android:layout_height="80dp" />
```

Add this binding function to your Kotlin file. The composition ends with the fragment’s view lifecycle.

```kotlin
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost

private fun ComposeView.bindSave(label: String, onSave: () -> Unit) {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        val background = if (isSystemInDarkTheme()) Color.Black else Color.White
        LiquidGlassHost(background = background) {
            LiquidButton(
                title = label,
                onClick = onSave,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
```

Call it from `onViewCreated` with your localized label and callback.

```kotlin
view.findViewById<ComposeView>(R.id.save_action).bindSave(getString(R.string.save), ::save)
```

The starter exercises the two Kotlin paths above. Test this XML adaptation in your fragment, including leaving the screen and coming back.

## Other mobile stacks

React Native and Flutter would each need a custom Android bridge for a native view, its lifecycle and events. This release has no React Native or Flutter binding. It also has no iOS binary or Swift package. For a shared app, keep the existing platform controls elsewhere and evaluate LiquidDroid on one Android screen first.
