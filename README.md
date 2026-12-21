# RuneDroid Liquid Glass

A UI library for **Android 12+**. Add glass controls to a Jetpack Compose screen, or render a complete screen with Rune, Rust and wgpu. You can use both from Kotlin.

**0.1.0 preview** · Start with an arm64 Android 15 device. The Android 12 emulator showed stale and opaque Compose backdrops. [See the compatibility notes](docs/performance.md#scope-and-limitations).

**[Try the gallery APK](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Gallery-arm64.apk)** · **[Get the Android Studio starter](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Compose-arm64.zip)** · [Watch the recording](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Gallery.mp4)

<a href="https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Gallery.mp4">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/gallery-still.png">
    <img src="docs/images/gallery.gif" width="744" alt="Android demo showing component search, a glass lens over a shoreline and the mixer controls">
  </picture>
</a>

Three clips from the [55-second Android 15 emulator recording](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Gallery.mp4). [Browse](docs/images/browse.png) · [Glass over a photo](docs/images/lagoon.png) · [Dark mode](docs/images/night.png)

## Try it on a phone

Install the APK on an **arm64** device. The gallery opens on **Components**. Search by name or switch to the compact list with the upper-left button.

- For the most detailed glass, open **Rune gallery → Appearance → Full**. Go back, choose **Photo** and drag across **Clear Large**. The shoreline bends while the label stays sharp. **Auto** can simplify the controls when frames run long.
- Open **Kotlin mixer** to press a switch, drag the selected segment and scrub the volume.
- Turn on [**Settings → Show FPS**](docs/images/fps.png) to see the current drawing rate. The indicator reads **FPS idle** when the screen stops drawing.

## Use it in your app

Unzip the [starter](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Compose-arm64.zip) and open it in Android Studio. It includes a runnable example, prebuilt libraries and notices. You can write everything in Kotlin.

For an existing Compose app, copy `vendor/runedroid/` to the Gradle project root. This release uses **min SDK 31**, **compile SDK 37.1** and **arm64-v8a**. Add these two lines to the indicated files.

```kotlin
// settings.gradle.kts, after repository setup
apply(from = "vendor/runedroid/runedroid.settings.gradle")

// app/build.gradle.kts, inside dependencies { }
implementation(runedroid.compose)
```

Put the content you already draw behind the glass. Your screen still owns the action and its state.

```kotlin
LiquidGlassHost(Modifier.fillMaxSize(), backdrop = { PhotoList() }) {
    LiquidButton(
        title = "Save",
        onClick = onSave,
        modifier = Modifier.align(Alignment.BottomCenter)
            .navigationBarsPadding().padding(20.dp).width(180.dp),
    )
}
```

`PhotoList()` and `onSave` stand for your content and callback. [Complete example with imports](docs/local-bundle.md#add-it-to-an-existing-compose-app) · [Starter source](examples/android/src/main/kotlin/dev/runedroid/starter/MainActivity.kt) · [Copyable coding prompts](docs/integration.md#give-a-coding-assistant-one-change-at-a-time)

## Choose a component

| What you’re building | Where to start |
| --- | --- |
| Floating buttons, switches, sliders or segments | [Compose controls](docs/compose.md#choose-a-control) |
| Menus, sheets, alerts, pickers or navigation | [Gallery examples](docs/compose.md#examples) |
| A screen where Rune handles gestures and rendering | [Kotlin scene](docs/native.md) and [component map](docs/components.md#api-map) |
| A control in an XML layout | [ComposeView example](docs/integration.md#add-one-control-to-an-xml-fragment) |
| A custom Rust view | [Renderer](glass/src/gallery/mod.rs), [controls](glass/src/controls.rs) and [weekly example](examples/weekly) |

Each host samples content it draws. Keep camera previews, video surfaces and other independent windows outside the sampled layer. The release includes Android bindings only.

## Performance

On an Android 15 emulator, the Kotlin scene encoder used **55% less CPU time** and **34% fewer allocated bytes** per update than the earlier RuneDroid encoder. That measures scene creation. Across 16 swipes per screen, p95 presentation intervals reached **31.4 ms** scrolling the Compose list and **40.0 ms** dragging the Rune wallpaper. Both exceeded the 16.7 ms budget for 60 Hz.

[Timings and visual comparisons](docs/performance.md) · [Raw results](docs/benchmarks/v0.1.0) · [Repeat the frame test](scripts/frame-benchmark/README.md) · [Download checksums](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/SHA256SUMS)

## Build from source

Use JDK 21, Android SDK 37.1, NDK 27.1.12297006, CMake 3.22.1, Git, rustup and Python 3. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
git clone --recurse-submodules https://github.com/NiladriHazra/RuneDroid-Liquid-Glass.git
cd RuneDroid-Liquid-Glass
rustup target add aarch64-linux-android
./gradlew --max-workers=1 :gallery:assembleDebug
```

The app is at `gallery/build/outputs/apk/debug/gallery-debug.apk`. For an existing checkout, run `git submodule update --init --recursive` first.

[Source layout and tests](docs/development.md) · [Rendering and input](docs/architecture.md) · [Build a release](docs/releasing.md) · [Apache 2.0](LICENSE) · [Dependency and asset terms](docs/development.md#licenses)
