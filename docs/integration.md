# Use RuneDroid in a mobile app

**Start with Compose** if you want to change a few controls on an Android screen. Choose Rune when you want the native renderer to own the whole screen. Both paths ship in the [Android starter ZIP](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Compose-arm64.zip). The gallery APK is a separate demo.

This release targets **Android 12+ on arm64** and requires **compile SDK 37.1 or newer**. Follow the [install guide](local-bundle.md#add-it-to-an-existing-compose-app) to copy `vendor/runedroid/`, apply the settings script and add `implementation(runedroid.compose)`. You can use either path from Kotlin without installing Rust.

## Choose where the glass belongs

| Goal | What to change | Working example |
| --- | --- | --- |
| Float an action over a photo or list | Put the scrolling content in the `backdrop` slot of `LiquidGlassHost`. Put the button or switch in its foreground. | [Compose controls](../examples/android/src/main/kotlin/dev/runedroid/starter/MainActivity.kt#L64-L89) |
| Render a full page with Rune | Create a `liquidScene` with stable, positive control IDs. Pass it to one `RuneDroid` host. Each scene samples its own background. | [Native scene](../examples/android/src/main/kotlin/dev/runedroid/starter/MainActivity.kt#L45-L62) |

Try both in the starter. Turn on **Night mode**, tap **Explore by night**, tap **Clear Large**, then **Return**. The switch is off because both screens update the same Kotlin value. Keep your own screen state in one place, following Android’s [state hoisting guide](https://developer.android.com/develop/ui/compose/state-hoisting).

For more options, see the [Compose control list](compose.md#choose-a-control) or the [Rune API map](components.md#api-map).

## Give a coding assistant one change at a time

After setup, paste the prompt that fits your screen. Replace the example names with your own.

**Switch between views**

> On the Library screen, replace the All and Favorites selector with LiquidSegments. Pair each existing filter key with its localized label. Bind selected and onSelected to the existing filter state. Keep the scrolling list in LiquidGlassHost’s backdrop and the selector above it. Preserve the current insets and scroll position. Build the app and test tapping and dragging in both directions.

**Adjust playback**

> Replace the player’s volume slider with LiquidSlider inside the existing glass host. Preserve the valueRange and disabled state. Use onValueChange for live feedback and onValueChangeFinished for the final save. Keep the accessible name and the current player callbacks. Test both endpoints, a drag and TalkBack adjustment. Report what you could verify.

**Try a Rune screen**

> Add a settings screen using liquidScene and RuneDroid. Use one toggle for Night mode and a Return button with distinct, stable positive IDs. Read the same setting as the previous screen. Rebuild the scene when that setting changes. Keep the app’s existing navigation. Verify that Return and Android Back both preserve the setting.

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
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidGlassHost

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

React Native and Flutter would each need a custom Android bridge for a native view, its lifecycle and events. This release has no React Native or Flutter binding. It also has no iOS binary or Swift package. For a shared app, keep the existing platform controls elsewhere and evaluate RuneDroid on one Android screen first.
