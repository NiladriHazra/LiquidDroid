# RuneDroid Liquid Glass

An Android UI library for building touch interfaces in Rust and Kotlin. Rune renders the scene into one native surface. Floating controls can blur and refract the content beneath them, while their labels stay sharp.

**Development preview** · Android 12+ · arm64-v8a

### Run the gallery

Install JDK 21, Android SDK 37.1 and NDK 27.1.12297006. Set `JAVA_HOME` and `ANDROID_HOME`. Install Rust with rustup, then run these commands from the repository root.

```sh
rustup target add aarch64-linux-android
./gradlew --max-workers=1 :gallery:assembleDebug :liquid:assembleRelease
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -n dev.runedroid.gallery/.GalleryActivity
```

The default build optimizes the native renderer. Pass `-PruneProfile=debug` for development builds. The library archive is at `liquid/build/outputs/aar/liquid-release.aar`.

### Compose

Add `implementation(project(":liquid"))` to an Android module in this build. Use one active surface per host. Give each control a stable, positive key.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.liquidScene

@Composable
fun Playback() {
    var spatial by remember { mutableStateOf(true) }
    var volume by remember { mutableFloatStateOf(0.65f) }
    val scene = remember(spatial, volume) {
        liquidScene("Playback") {
            toggle(1, "Spatial audio", spatial) { spatial = it }
            slider(2, "Volume", volume) { volume = it }
        }
    }
    RuneDroid(scene, Modifier.fillMaxSize())
}
```

The surface samples its own Rune content. It cannot refract a sibling Android View or Compose subtree. For a Kotlin sample, launch the gallery with `--ez kotlin true`.

### Rust

Start with the [gallery](glass/src/gallery/mod.rs) for the host, input model and compositor setup. Use [the controls](glass/src/controls.rs) from your own Rune view. The [weekly view](rune-demo) is a smaller example with synthetic data.

```sh
cargo test --locked --manifest-path glass/Cargo.toml --lib
cargo run --locked --manifest-path glass/Cargo.toml --bin runedroid-glass
./gradlew :liquid:testDebugUnitTest
```

### License

[Apache 2.0](LICENSE). Dependency licenses are in [docs/licenses](docs/licenses).
