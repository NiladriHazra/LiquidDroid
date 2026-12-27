<h1 align="center">LiquidDroid</h1>

<p align="center">Liquid Glass for Android with Jetpack Compose, Rust and Rune.</p>

<p align="center"><strong>English</strong> &nbsp; · &nbsp; <a href="README.zh-CN.md">简体中文</a></p>

<p align="center">
  <a href="https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/components"><strong>Watch 51 components</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Gallery-arm64.apk">Gallery APK</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Gallery-zh-CN-arm64.apk">中文版 APK</a>
  &nbsp; · &nbsp;
  <a href="tools/android-viewer">Android emulator</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Compose-arm64.zip">Android Studio starter</a>
  &nbsp; · &nbsp;
  <a href="https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour">All 32 screens ↗</a>
</p>

<p align="center">
  <a href="https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour">
    <picture>
      <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/app-tour-still.png">
      <img src="docs/images/app-tour.gif" width="100%" alt="Four screens from the LiquidDroid app. Adjust glass over a photo, choose a color, spin the date wheels and start a timer.">
    </picture>
  </a>
  <br><sub>Android 15 gallery · <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-32-Screens.mp4">Watch the 50-second tour</a> · <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Phones.mp4">24 controls on a Galaxy S24 FE ↗</a></sub>
</p>

<details>
<summary><strong>See the other 28 app screens</strong></summary>

Open a row to watch its four Android recordings. The tour includes Gallery 0.2 and 0.3.

[![Daylight and night materials, adaptive glass and backdrops](docs/images/tour/light-and-glass.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/light-and-glass)

[![Component browser, tab bar, search and appearance](docs/images/tour/getting-around.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/getting-around)

[![Morphing controls, refraction, magnification and buttons](docs/images/tour/touch-and-motion.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/touch-and-motion)

[![Color spectrum, time, countdown and month wheels](docs/images/tour/making-a-choice.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/making-a-choice)

[![Menus, popovers, message reactions and date selection](docs/images/tour/menus-and-messages.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/menus-and-messages)

[![Audio controls, lists, navigation and progress](docs/images/tour/working-with-controls.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/working-with-controls)

[![Component index, mixer, calendar and glass controls](docs/images/tour/more-from-the-gallery.webp)](https://liquiddroid-landing.klipeo-scheduling.workers.dev/#/tour/more-from-the-gallery)

</details>

## Bring it to your app

**One prompt for your whole Compose app.** Open your project in Claude Code, Codex or Cursor and paste:

```text
Make my app Liquid Glass with LiquidDroid. Follow https://raw.githubusercontent.com/NiladriHazra/LiquidDroid/main/.agents/skills/liquid-glass/SKILL.md
```

Your agent works on a separate branch, swaps the Material 3 components it can, builds the app and shows you before and after screenshots. It lists anything it leaves on Material. Your app needs Kotlin, Jetpack Compose and Android 12 or newer.

Prefer to do it yourself?

[**One control**](docs/local-bundle.md#one-control) · [**App-wide setup**](docs/local-bundle.md#adopt-controls-across-an-app) · [**Match a SwiftUI app**](docs/local-bundle.md#match-an-ios-app) · [**Rust & Rune**](docs/native.md) · [**Upgrade from 0.2**](docs/local-bundle.md#upgrade-from-02)

Open the starter in Android Studio with JDK 21 and SDK 37.1. Run on **arm64 Android 12+**. We recommend [Android 15+](docs/performance.md#scope-and-limitations) for live backdrops. For older apps, try the [Android 8+ backdrop](library/portable/README.md).

## How fast is it?

The dock’s first frame arrived **8.4 ms sooner** in 0.3.0, about one refresh at 120 Hz. Sustained smoothness varied between runs.

Galaxy S24 FE · Android 17 · 120 Hz · 45 taps per run · Adaptive color, reflections and HDR highlights on

| Gallery | Presented FPS¹ | First frame² | Late intervals |
| :--- | ---: | ---: | ---: |
| 0.2.0 | 100.8 | 41.7 ms | 10.0% |
| 0.3.0 after recording | 97.9 | 33.4 ms | 13.6% |
| 0.3.0 after cooling | **104.5** | **33.4 ms** | **9.4%** |

<sub>¹ Average across measured animation intervals. ² Median from scheduled refresh to presentation. A gap over 12.5 ms counts as late. <a href="docs/benchmarks/v0.3.0/README.md">Method and data ↗</a></sub>

### Kotlin Compose and Rune

Rune used **55.6% less process CPU time** for the segmented control in the [0.1.0 replay](docs/benchmarks/v0.1.0/control-replay.csv). Both paths handled the same inputs.

| Control | Compose CPU | Rune CPU | CPU saved | p95 frame interval, Compose → Rune |
| :--- | ---: | ---: | ---: | ---: |
| Segments | 16.60 ms | 7.37 ms | **55.6%** | 51.71 → **43.81 ms** |
| Slider | 17.44 ms | 11.38 ms | **34.7%** | 58.02 → **51.33 ms** |
| Switch | 16.30 ms | 9.90 ms | **39.3%** | **48.92** → 58.32 ms |

<sub>Four runs × 240 intervals per control and renderer. CPU time covers all threads per interval. Rune used more main-thread time on all three controls and the switch had longer p95 intervals. <a href="docs/performance.md#touch-and-animation">Replay method and tradeoffs ↗</a></sub>

---

[0.4.0 preview](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.4.0) · [Components](docs/compose.md#choose-a-control) · [Build from source](docs/development.md#build-from-source) · [Architecture](docs/architecture.md) · [Agent guide](AGENTS.md) · [Apache 2.0](LICENSE) · [Notices](docs/development.md#licenses)
