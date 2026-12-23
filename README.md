<h1 align="center">LiquidDroid</h1>

<p align="center">
  Liquid Glass controls for Android, built for Jetpack Compose.<br>
  Use a single switch, bring glass to an existing app, or render a screen with Rust and Rune.
</p>

<p align="center">
  <a href="https://liquiddroid.pages.dev/"><strong>Explore 51 examples</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery-arm64.apk">Install the gallery</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Compose-arm64.zip">Get the Android Studio starter</a>
</p>

<p align="center">
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery.mp4">
    <picture>
      <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/gallery-still.png">
      <img src="docs/images/gallery.gif" width="896" alt="The Android gallery in motion. A sliding tab bar, switch, sliders, calendar wheels and color picker on a Galaxy S24 FE.">
    </picture>
  </a>
  <br>
  <sub>Recorded on a Galaxy S24 FE running Android 17. <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery.mp4">Watch the full 22-second tour</a>.</sub>
</p>

## Start here

| I want to… | Start with |
| --- | --- |
| See how the controls move | [Browse the gallery](https://liquiddroid.pages.dev/#/components) or try [the tab bar](https://liquiddroid.pages.dev/#/components/dock), [calendar](https://liquiddroid.pages.dev/#/components/calendar) and [color picker](https://liquiddroid.pages.dev/#/components/color). |
| Feel gestures and haptics on Android | Install the [gallery APK](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery-arm64.apk). Move between Browse and Settings, try a picker and enable **Show FPS** in Settings. |
| Try the library in Android Studio | Extract the [starter ZIP](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Compose-arm64.zip), open the folder with JDK 21, sync Gradle and run. The ZIP includes the native libraries. |
| Upgrade an existing installation | Follow the [0.2 migration guide](docs/local-bundle.md#upgrade-from-02). The public Kotlin packages changed in 0.3. |

**[0.3.0 preview](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.3.0)** · The full library targets Android 12+ and ships for `arm64-v8a`. We recommend Android 15 or later for evaluation. On the Android 12 emulator, some Compose backdrops went opaque or stopped updating. [Compatibility notes](docs/performance.md#scope-and-limitations)

For an existing Compose app on Android 8+, use the separate [portable backdrop](library/portable/README.md). It adds glass behind your own controls. The full picker, navigation and Rune APIs require the Android 12+ package.

## Add it to your app

Use a clean branch, Kotlin DSL, Compose, `minSdk` 31+, `compileSdk` 37.1+ and Python 3.9+. Set `LD` to the folder you extracted, then run the commands from your Android project root.

### Add one component

This installs the dependencies and leaves your Kotlin files alone.

```sh
LD="$HOME/Downloads/LiquidDroid-Compose-arm64"
python3 "$LD/adopt.py" --project . --setup-only --apply
```

In an existing settings row, pass the same state and callback you use today.

```kotlin
import androidx.compose.runtime.Composable
import dev.liquiddroid.compose.LiquidSwitch

@Composable
fun NotificationsSwitch(enabled: Boolean, onChange: (Boolean) -> Unit) {
    LiquidSwitch(checked = enabled, onCheckedChange = onChange)
}
```

For a moving list or image, put the content behind the controls in [`LiquidGlassHost`](docs/compose.md#keep-scrolling-content-live). Camera and video surfaces in separate windows are outside the sampled layer.

### Adopt controls across an app

Preview the proposed edits, review the exceptions, then apply them.

```sh
python3 "$LD/adopt.py" --project .
python3 "$LD/adopt.py" --project . --apply
./gradlew :app:assembleDebug
```

The installer adapts 11 supported Material 3 controls. You can limit changes to a module, file or control. Custom components and unusual call sites stay on a review list. For an XML screen, embed a [ComposeView](docs/integration.md#add-one-control-to-an-xml-fragment).

[Supported controls and flags](docs/local-bundle.md#adopt-controls-across-an-app) · [Manual Gradle setup](docs/local-bundle.md#manual-gradle-setup) · [Starter source](examples/android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt)

### Match an existing SwiftUI app

Give your coding agent the extracted starter and both project paths. Replace the paths in this prompt.

> Read LiquidDroid’s AGENTS.md and follow liquiddroid-port. Use ../iOS as a read-only reference. Compare it with ../Android and start with shared controls. Preview the matches, apply the supported changes, preserve Android state, navigation and accessibility, and build the app. Test the changed screens and list anything that still needs a design decision.

[SwiftUI control map](docs/swiftui-controls.md) · [Worked example](examples/paired/README.md) · [Agent workflow](.agents/skills/liquiddroid-port/SKILL.md)

## Find a component

| Area | Guide |
| --- | --- |
| Glass, buttons, switches, sliders and icons | [Compose reference](docs/compose.md#choose-a-control) |
| Calendar, date, time, duration and color | [Pickers](docs/compose.md#pick-dates-colors-and-durations) |
| Tab bars, sheets, menus and alerts | [Navigation](docs/compose.md#connect-a-dock-to-existing-routes) · [Examples](docs/compose.md#examples) |
| Haptics, gestures and frame rate | [Feedback settings](docs/compose.md#stronger-taps) · [Motion](docs/performance.md#touch-and-animation) |
| GPU scenes using Rust, Rune and wgpu | [Kotlin scene API](docs/native.md) · [Controls](docs/components.md#api-map) · [Rendering](docs/architecture.md) |

## Performance

We ran the same 45 dock taps on a 120 Hz Samsung with adaptive color, reflections, HDR highlights and the FPS overlay enabled. The median first frame improved by about one refresh cycle. Frame spacing varied with the run.

| Signed gallery | Median first frame | Intervals over 12.5 ms |
| --- | ---: | ---: |
| 0.2.0 | 41.7 ms | 10.0% |
| 0.3.0 after recording | 33.4 ms | 13.6% |
| 0.3.0 after cooling | 33.4 ms | 9.4% |

The first-frame metric starts at the scheduled refresh for the input frame. It excludes time before that refresh. The warmer run had more late intervals than 0.2.0. These numbers describe one phone and one navigation task.

[Method and measurements](docs/benchmarks/v0.3.0/README.md) · [Per-tap data](docs/benchmarks/v0.3.0/dock.json) · [Repeat the test](scripts/frame-benchmark/README.md) · [Other renderer tests](docs/performance.md)

## Build from source

For library development, install JDK 21, Android SDK 37.1, NDK 27.1.12297006, CMake 3.22.1, Git, rustup and Python 3. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
git clone --recurse-submodules https://github.com/NiladriHazra/LiquidDroid.git
cd LiquidDroid
rustup target add aarch64-linux-android
./scripts/liquiddroid :gallery:assembleDebug
```

The APK is at `gallery/build/outputs/apk/debug/gallery-debug.apk`. In an existing checkout, run `git submodule update --init --recursive` first.

[Source layout and tests](docs/development.md) · [Website](site/README.md) · [Release process](docs/releasing.md) · [SHA-256 checksums](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/SHA256SUMS) · [Apache 2.0](LICENSE) · [Dependency and artwork terms](docs/development.md#licenses)
