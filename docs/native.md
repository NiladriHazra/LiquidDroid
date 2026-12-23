# Render a Rune scene from Kotlin

The [Android starter](local-bundle.md) already includes the scene API. Inside the LiquidDroid source build, add `implementation(project(":liquid"))` to an Android module. Use one active Rune surface per process. Give each control a stable, positive key.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.liquiddroid.liquid.GlassBackground
import dev.liquiddroid.liquid.LiquidDroid
import dev.liquiddroid.liquid.SurfaceStyle
import dev.liquiddroid.liquid.liquidScene

@Composable
fun Playback() {
    var spatial by remember { mutableStateOf(true) }
    var volume by remember { mutableFloatStateOf(0.65f) }
    val scene = remember(spatial, volume) {
        liquidScene("Playback", background = GlassBackground.Lagoon) {
            toggle(1, "Spatial audio", spatial) { spatial = it }
            slider(2, "Volume", volume) { volume = it }
            surface(3, "Reset volume", SurfaceStyle.ClearLarge) { volume = 0.65f }
        }
    }
    LiquidDroid(scene, Modifier.fillMaxSize())
}
```

The surface samples its own Rune content, including a photo passed to [`scene.withBackdrop`](components.md#photos). It cannot refract a sibling Android View or Compose subtree. For a Kotlin sample, long-press the gallery icon and open the mixer. Choose **Edit preset** to edit text or try a photo. You can also launch the sample directly.

```sh
adb -s "$ANDROID_SERIAL" shell am start -S -n dev.runedroid.gallery/.GalleryActivity --ez kotlin true
```

## Use the standalone Rune AAR

The standalone AAR contains the Rune renderer and the Kotlin scene API. For the Compose backdrop and component APIs, use the [local Maven bundle](local-bundle.md) or the [source modules](compose.md). Copy the standalone AAR into the app module's `libs` directory as `LiquidDroid-Liquid-arm64.aar`. Local AARs have no Maven dependency metadata. With Compose enabled, add these dependencies to the app's `build.gradle.kts`.

```kotlin
dependencies {
    implementation(files("libs/LiquidDroid-Liquid-arm64.aar"))
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
}
```

Keep one `LiquidDroid` surface mounted per process. Change the scene to navigate. In a View-based app, create a `LiquidView`, attach it to a lifecycle, submit a scene on the main thread and release it when the screen closes. See [hosting from Android](architecture.md#hosting-from-android) for details.
