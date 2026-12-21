# RuneDroid Liquid Glass

An Android UI library for building touch interfaces in Rust and Kotlin. Rune renders the scene into one native surface. Floating controls can blur and refract the content beneath them, while their labels stay sharp.

**Development preview** · Android 12+ · arm64-v8a

[Component guide](docs/components.md) · [Rendering and input](docs/architecture.md)

### Run the gallery

Install JDK 21, Android SDK 37.1 and NDK 27.1.12297006. Set `JAVA_HOME` and `ANDROID_HOME`. Install Rust with rustup, then run these commands from the repository root.

```sh
rustup target add aarch64-linux-android
./gradlew --max-workers=1 :gallery:assembleDebug :liquid:assembleRelease
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -n dev.runedroid.gallery/.GalleryActivity
```

The default build optimizes the native renderer. Pass `-PruneProfile=debug` for development builds. The library archive is at `liquid/build/outputs/aar/liquid-release.aar`.

Run `./gradlew --max-workers=1 :gallery:assembleDemo` for an installable, minified preview signed with the local debug key. The APK is at `gallery/build/outputs/apk/demo/gallery-demo.apk`. Open Photo on the Materials screen and drag across the clear pane to see the image move under the glass. Open the grid in the top corner to browse the components.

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

The surface samples its own Rune content, including a photo passed to [`scene.withBackdrop`](docs/components.md#photos). It cannot refract a sibling Android View or Compose subtree. For a Kotlin sample, long-press the gallery icon and open the mixer. Choose **Preset** to edit text or try a photo. You can also launch the sample directly.

```sh
adb -s "$ANDROID_SERIAL" shell am start -S -n dev.runedroid.gallery/.GalleryActivity --ez kotlin true
```

### Use the AAR in a separate app

Copy `liquid-release.aar` into the app module's `libs` directory. Local AARs have no Maven dependency metadata. With Compose enabled, add these dependencies to the app's `build.gradle.kts`.

```kotlin
dependencies {
    implementation(files("libs/liquid-release.aar"))
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
}
```

Keep one `RuneDroid` surface mounted per process. Change the scene to navigate. In a View-based app, create a `LiquidView`, attach it to a lifecycle, submit a scene on the main thread and release it when the screen closes. See [hosting from Android](docs/architecture.md#hosting-from-android) for details.

### Rust

Start with the [gallery](glass/src/gallery/mod.rs) for the host, input model and compositor setup. Use [the controls](glass/src/controls.rs) from your own Rune view. The [weekly view](rune-demo) is a smaller example with synthetic data.

```sh
cargo test --locked --manifest-path glass/Cargo.toml --lib
cargo run --locked --manifest-path glass/Cargo.toml --bin runedroid-glass
./gradlew :liquid:testDebugUnitTest
```

### Check the packages

Set `ANDROID_HOME`, install SDK Build Tools 37.0.0 and build both packages. The checker compares the APK and AAR renderer, checks the JNI exports and consumer rules, verifies the bundled notices and checks the APK signature and 16 KB alignment.

```sh
./gradlew --max-workers=1 :liquid:assembleRelease :gallery:assembleDemo
python3 scripts/check-android.py
```

On a dedicated test device with the gallery installed, run the following check. It restarts the gallery, uses Android's accessibility tree to locate controls, and saves captures of the gallery and Kotlin mixer.

```sh
python3 scripts/device-smoke.py --serial "$ANDROID_SERIAL" --output build/device-captures
```

### Check the glass

On a Mac with Rust, Python 3 and Pillow, run `scripts/render-gallery.sh`. It renders the gallery into `build/gallery-checks` and checks contrast, edge displacement, the opaque fallback, magnification and toolbar spacing. A scripted drag checks the light on both sides of a lens and compares the released frame with the untouched surface. These are renderer checks. Use device measurements to evaluate Android frame pacing.

### License

[Apache 2.0](LICENSE). Dependency licenses are in [docs/licenses](docs/licenses).
