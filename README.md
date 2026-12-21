# RuneDroid Liquid Glass

Build a glass interface in Kotlin or Rust. Use a live Compose backdrop for controls over an existing screen, or render a complete scene with Rune, Rust and wgpu. Both paths keep foreground text separate from the optical layer.

**Development preview** · Android 12+ · arm64-v8a

[Compose guide](docs/compose.md) · [Install in another app](docs/local-bundle.md) · [Rune controls](docs/components.md) · [Rendering and input](docs/architecture.md)

<p align="center">
  <img src="docs/images/pearl.png" alt="Three sizes of Regular glass over Pearl in Compose" width="31%">
  <img src="docs/images/lagoon.png" alt="Regular Large and Clear Large refracting a beach photograph in native Rune" width="31%">
  <img src="docs/images/night.png" alt="The same Compose surfaces with Pearl in dark mode" width="31%">
</p>

These are Android 15 emulator captures. To try the middle example, open Browse, choose Rune gallery and tap Photo. Drag across Clear Large to move the shoreline under the lens.

### Run the gallery

Install JDK 21, Android SDK 37.1, NDK 27.1.12297006, CMake 3.22.1, Git and Python 3. Set `JAVA_HOME` and `ANDROID_HOME`. Install Rust with rustup, then run these commands from the repository root.

```sh
git submodule update --init --recursive
rustup target add aarch64-linux-android
./gradlew --max-workers=1 :gallery:assembleDebug :liquid:assembleRelease
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -n dev.runedroid.gallery/.GalleryActivity
```

The default build optimizes the native renderer. Pass `-PruneProfile=debug` for development builds. The library archive is at `liquid/build/outputs/aar/liquid-release.aar`.

Run `./gradlew --max-workers=1 :gallery:assembleDemo` for an installable, minified preview signed with the local debug key. The APK is at `gallery/build/outputs/apk/demo/gallery-demo.apk`. Scroll through the three Regular panes and Clear. Tap a pane to switch between a photograph and an original wallpaper rendered by Rune. Open Browse for the native Rune gallery and Kotlin mixer.

### Glass over Compose content

Use `:compose` in an Android app in this build. Put the content you want the glass to sample in the backdrop slot. Place controls in the foreground. Android 12 and 12L use platform blur. On Android 13 and later the material can use GPU refraction. See the [Compose guide](docs/compose.md) for the full host and test setup.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.*

@Composable
fun PhotoOverlay(photo: @Composable BoxScope.() -> Unit) {
    LiquidGlassHost(Modifier.fillMaxSize(), backdrop = photo) {
        LiquidPane(
            Modifier.padding(16.dp).fillMaxWidth().height(148.dp),
            recipe = GlassRecipe.Clear,
        ) { Text("Clear") }
    }
}
```

### A native Rune scene in Compose

Add `implementation(project(":liquid"))` to an Android module in this build. Use one active Rune surface per process. Give each control a stable, positive key.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.runedroid.liquid.GlassBackground
import dev.runedroid.liquid.RuneDroid
import dev.runedroid.liquid.SurfaceStyle
import dev.runedroid.liquid.liquidScene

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
    RuneDroid(scene, Modifier.fillMaxSize())
}
```

The surface samples its own Rune content, including a photo passed to [`scene.withBackdrop`](docs/components.md#photos). It cannot refract a sibling Android View or Compose subtree. For a Kotlin sample, long-press the gallery icon and open the mixer. Choose **Preset** to edit text or try a photo. You can also launch the sample directly.

```sh
adb -s "$ANDROID_SERIAL" shell am start -S -n dev.runedroid.gallery/.GalleryActivity --ez kotlin true
```

### Use the standalone Rune AAR

The standalone AAR contains the Rune renderer and the Kotlin scene API. For the Compose backdrop and component APIs, use the [local Maven bundle](docs/local-bundle.md) or the [source modules](docs/compose.md). Copy the standalone AAR into the app module's `libs` directory as `liquid-release.aar`. Local AARs have no Maven dependency metadata. With Compose enabled, add these dependencies to the app's `build.gradle.kts`.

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

Start with the [gallery](glass/src/gallery/mod.rs) for the host, input model and compositor setup. Use [the controls](glass/src/controls.rs) from your own Rune view. The [weekly view](examples/weekly) is a smaller example with synthetic data.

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

After exporting the [local Maven bundle](docs/local-bundle.md), pass `--bundle build/deliverables/RuneDroid-Compose-arm64.zip` to the checker. It validates the bundle and compares its embedded Rune AAR byte for byte with the standalone file.

On a dedicated test device with the gallery installed, run the following check. It opens the Rune path, uses Android's accessibility tree to locate controls, and saves captures of the native gallery and Kotlin mixer.

```sh
python3 scripts/device-smoke.py --serial "$ANDROID_SERIAL" --output build/device-captures
```

### Check the glass

Run `scripts/verify-components.sh` on macOS or Linux with JDK 21 and a C++17 compiler. It builds the host library used by component tests, runs the JVM suites and reports failures and skips. For Android tests, follow the [device instructions](docs/compose.md#check-the-rendering).

On a Mac with Rust, Python 3 and Pillow, run `scripts/render-gallery.sh`. It renders the gallery into `build/gallery-checks` and checks contrast, edge displacement, the opaque fallback, magnification and toolbar spacing. A scripted drag checks the light on both sides of a lens and compares the released frame with the untouched surface. These are renderer checks. Use device measurements to evaluate Android frame pacing.

### Measure scene updates

The [Android benchmark](scripts/scene-benchmark/README.md) checks that two revisions send identical bytes to Rune, then measures CPU time and allocated bytes while rebuilding a nine-control mixer. It runs separately from the gallery. Frame pacing, touch latency and GPU time require their own measurements.

### License

[Apache 2.0](LICENSE). Dependencies retain their own [licenses](docs/licenses) and [asset notices](dependencies/compose/THIRD_PARTY_NOTICES.md).
