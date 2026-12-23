<h1 align="center">LiquidDroid</h1>

<p align="center">Liquid Glass for Android, from a single Compose switch to a full screen rendered with Rune.</p>

<p align="center">
  <a href="https://liquiddroid.pages.dev/"><strong>Try 51 components</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery-arm64.apk">Gallery APK</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Compose-arm64.zip">Android Studio starter</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.3.0/LiquidDroid-Gallery.mp4">Watch the 22s tour ↗</a>
</p>

<p align="center">
  <a href="https://liquiddroid.pages.dev/#/components">
    <picture>
      <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/gallery-still.png">
      <img src="docs/images/gallery.gif" width="896" alt="Android controls in motion on a Galaxy S24 FE. Slide between tabs, scrub a slider, spin a time picker and choose a color.">
    </picture>
  </a>
</p>

## Bring it to your app

[**One control**](docs/local-bundle.md#one-control) · [**App-wide setup**](docs/local-bundle.md#adopt-controls-across-an-app) · [**Match a SwiftUI app**](docs/local-bundle.md#match-an-ios-app) · [**Rust & Rune**](docs/native.md) · [**Upgrade from 0.2**](docs/local-bundle.md#upgrade-from-02)

Open the starter in Android Studio with JDK 21 and SDK 37.1. Run on **arm64 Android 12+**. We recommend [Android 15+](docs/performance.md#scope-and-limitations) for live backdrops. For older apps, try the [Android 8+ backdrop](library/portable/README.md).

[![How the volume slider works. The live backdrop moves independently, the glass bends light and the controls stay sharp.](docs/images/inside-glass.svg)](docs/compose.md#keep-scrolling-content-live)

## Dock performance

Galaxy S24 FE · Android 17 · 120 Hz · 45 taps per run · Adaptive color, reflections and HDR highlights on

| Gallery | Presented FPS¹ | First frame² | Late intervals |
| :--- | ---: | ---: | ---: |
| 0.2.0 | 100.8 | 41.7 ms | 10.0% |
| 0.3.0 after recording | 97.9 | 33.4 ms | 13.6% |
| 0.3.0 after cooling | **104.5** | **33.4 ms** | **9.4%** |

<sub>¹ Average across measured animation intervals. ² Median from scheduled refresh to presentation. A gap over 12.5 ms counts as late. <a href="docs/benchmarks/v0.3.0/README.md">Method and data ↗</a></sub>

---

[0.3.0 preview](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.3.0) · [Components](docs/compose.md#choose-a-control) · [Build from source](docs/development.md#build-from-source) · [Architecture](docs/architecture.md) · [Agent guide](AGENTS.md) · [Apache 2.0](LICENSE) · [Notices](docs/development.md#licenses)
