# Examples

[Download the Android Studio starter](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Compose-arm64.zip) and open the extracted folder. Use JDK 21, Android SDK 37.1 and an Android 12 or newer arm64 phone or emulator. The ZIP includes the Gradle wrapper, lagoon photo and prebuilt libraries. The `android/` directory here supplies the source files used to assemble it.

## Follow Liquid Home in your own app

[Daypack](home-style/README.md) is a separate Compose example. Its packing list follows the launcher’s choice between Material and LiquidDroid while keeping your draft and current screen. It uses Material when the launcher is unavailable.

## Match an iOS screen

The [paired settings screen](paired/README.md) shows the SwiftUI source, existing Android controls, a reviewed calendar bridge and the commands to inspect the result. The [Android capture](../docs/images/paired.png) shows the two callback counters after testing both actions.

## Try the Android starter

1. Tap the sliders at the top right. Set a date and time, pick a marker color and tap the checkmark. Tap the date chip to edit it again.
2. Toggle **Haptic feedback** in the sheet to try the same controls with feedback enabled or disabled.
3. Turn on **Night mode**. Tap **Explore by night**, **Clear Large**, then **Return**. The Kotlin screen and Rune scene share the same night setting.

The visit is a local preview. It never creates a system calendar event or schedules a notification.

| Goal | Start here |
| --- | --- |
| Read the complete Kotlin example | [Starter activity](android/src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt) |
| Add a control to an existing app | [Installation and copyable prompts](../docs/integration.md) |
| Pick a date, color or duration | [Session editor](../docs/compose.md#pick-dates-colors-and-durations) |
| Embed the native Buttons example | [Hosted Rune destination](../docs/integration.md#embed-a-rune-example) |
| Build a chart in Rust with seven days of synthetic data | [Weekly view](weekly) |
| Compare a Kotlin time series with an optional Rust JNI helper | [Series helper](series-jni) |

For the full component browser, see the [gallery](../gallery). The [bundle guide](../docs/local-bundle.md) covers installation and troubleshooting.
