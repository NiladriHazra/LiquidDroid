# RuneDroid Liquid Glass

A Kotlin UI library for **Android 12+**. Adopt glass controls across a Jetpack Compose app, add a single button, or build a full screen with Rune, Rust and wgpu. The Android package includes both renderers.

**0.2.0 preview** · Start with an arm64 Android 15 device. The Android 12 emulator showed stale and opaque Compose backdrops. [See the compatibility notes](docs/performance.md#scope-and-limitations).

**[Try the gallery APK](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery-arm64.apk)** · **[Get the Android Studio starter](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Compose-arm64.zip)** · [Watch the recording](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery.mp4)

<a href="https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery.mp4">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/gallery-still.png">
    <img src="docs/images/gallery.gif" width="744" alt="Real Android interaction with live glass, the color picker and date and time wheels">
  </picture>
</a>

Three clips from the [Android 15 emulator recording](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Gallery.mp4). [Browse](docs/images/browse.png) · [Glass over a photo](docs/images/lagoon.png) · [Color picker](docs/images/color.png) · [Date and time](docs/images/date-time.png) · [Calendar](docs/images/calendar.png) · [Timer](docs/images/timer.png)

## Try it on a phone

Install the APK on an **arm64** device. The gallery opens on **Components**. Search by name or switch to the compact list with the upper-left button.

- For the most detailed glass, open **Rune gallery → Appearance → Full**. Go back, choose **Photo** and drag across **Clear Large**. The shoreline bends while the label stays sharp. **Auto** can simplify the controls when frames run long.
- Open **Pickers** for the calendar, wheels, color controls and timer. In **Settings**, try **Haptic feedback → Stronger taps**.
- Open **Kotlin mixer** to press a switch, drag the selected segment and scrub the volume.
- Turn on [**Settings → Show FPS**](docs/images/fps.png) to see the current drawing rate. The indicator reads **FPS idle** when the screen stops drawing.

## Use it in your app

For **Android 8+** apps that already have Compose controls, the [portable backdrop](portable/README.md) adds glass behind an existing toolbar, composer or panel. It uses the Android graphics stack, supports all ABIs and includes a solid fallback through Android 11. This module is available from source separately from the 0.2.0 ZIP.

Download the [Compose ZIP](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/RuneDroid-Compose-arm64.zip) and unzip it outside your app. Open the extracted folder in Android Studio to run the example. For your own project choose the scope below. You need **arm64-v8a**, **min SDK 31**, **compile SDK 37.1** and Compose. The ZIP includes the Android libraries and notices. No Rust installation or package registry account is required.

### Match your SwiftUI app

Give the agent the RuneDroid folder and the two app paths. The [agent instructions](AGENTS.md), [SwiftUI control map](docs/swiftui-controls.md) and [worked example](examples/paired) ship in the repository and the starter ZIP.

> Read RuneDroid’s AGENTS.md and use runedroid-port. Compare my read-only iOS source at ../iOS with ../Android. Start with shared components, adapt the verified matches, and handle the manual cases in the same pass. Preserve Android state, navigation, accessibility and callbacks. Build and test the affected screens. Summarize remaining differences together.

You can preview locally from the Android project. For a multi-module app, repeat `--module` for each relevant module.

```sh
RD="$HOME/Downloads/RuneDroid-Compose-arm64"
python3 "$RD/adopt.py" --ios ../iOS --project . --module app --report ../new-plan.json
```

Review the proposed calls and keep the report private. To write the matches, replace `--report ../new-plan.json` with `--apply`. In the [sample screen](docs/images/paired.png), the installer recognized the toggle, slider and two buttons. A reviewed bridge connected the graphical date picker. The next scan recognized all five and made no edits. An agent still needs to check behavior and visual details for each app.

### Apply across a Kotlin app

From the root of a Kotlin DSL project, preview changes first. The installer needs Python 3.9 or later.

```sh
RD="$HOME/Downloads/RuneDroid-Compose-arm64"
python3 "$RD/adopt.py" --project .
python3 "$RD/adopt.py" --project . --apply
./gradlew :app:assembleDebug
```

The installer configures the library, adapts **11 standard Material 3 controls** and adds a shared host inside a conventional activity theme. Review the diff and the reported exceptions. For a design system, pass `--module app --module design-system` with your module paths. Use `--only Switch` or `--file` to limit changes.

If you have a custom activity root, wrap your existing navigation graph once. The wrapper shares settings and keeps the app’s Material theme. It leaves custom drawing, XML views and unsupported calls in your control.

```kotlin
AppTheme {
    RuneDroidApp { AppNavHost() }
}
```

[Supported calls and agent prompt](docs/local-bundle.md#adopt-controls-across-an-app) · [Manual Gradle setup](docs/local-bundle.md#manual-gradle-setup) · [Starter source](examples/android/src/main/kotlin/dev/runedroid/starter/MainActivity.kt)

### Add one component

Run the same installer with `--setup-only --apply` to leave Kotlin source untouched. Then add a single glass action to an existing screen.

```kotlin
import dev.runedroid.compose.material3.Button as GlassButton

GlassButton(onClick = onSave, enabled = canSave) { Text("Save") }
```

### Put live content behind glass

The standalone button samples the theme surface. For a moving backdrop, place the content behind the controls in a separate slot.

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

`PhotoList()` and `onSave` stand for your content and callback. [Complete example with imports](docs/local-bundle.md#manual-gradle-setup) · [Starter source](examples/android/src/main/kotlin/dev/runedroid/starter/MainActivity.kt) · [Copyable coding prompts](docs/integration.md#give-a-coding-assistant-one-change-at-a-time)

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

On a Samsung SM-S721B with a 120 Hz target, a **0.2.0 test build** presented 89.2 frames/s on Materials and 78.3 on the component catalog. The same gestures on 0.1.0 measured 13.9 and 18.5. Adaptive glass stayed close to 120. The catalog still had a 217 ms stall.

The [phone comparison](docs/benchmarks/v0.2.0/comparison.md) covers four gestures per screen and predates the last haptic changes. See [release verification](docs/benchmarks/v0.2.0/README.md) for the exact APK and Android 15 emulator results.

[Timings and visual comparisons](docs/performance.md) · [Raw results](docs/benchmarks/v0.2.0) · [Repeat the frame test](scripts/frame-benchmark/README.md) · [Download checksums](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.2.0/SHA256SUMS)

## Build from source

Use JDK 21, Android SDK 37.1, NDK 27.1.12297006, CMake 3.22.1, Git, rustup and Python 3. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
git clone --recurse-submodules https://github.com/NiladriHazra/RuneDroid-Liquid-Glass.git
cd RuneDroid-Liquid-Glass
rustup target add aarch64-linux-android
./scripts/runedroid :gallery:assembleDebug
```

The app is at `gallery/build/outputs/apk/debug/gallery-debug.apk`. For an existing checkout, run `git submodule update --init --recursive` first.

[Source layout and tests](docs/development.md) · [Rendering and input](docs/architecture.md) · [Build a release](docs/releasing.md) · [Apache 2.0](LICENSE) · [Dependency and asset terms](docs/development.md#licenses)
