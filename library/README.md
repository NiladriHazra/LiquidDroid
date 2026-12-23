# LiquidDroid libraries

For an existing Android app, start with the [Compose guide](../docs/compose.md). To try the controls on a phone, build the [gallery](../gallery).

| Directory | Use it for |
| --- | --- |
| [compose](compose) | Compose controls and live backdrops on Android 12+ |
| [portable](portable) | A glass backdrop behind existing controls on Android 8+ |
| [liquid](liquid) | Hosting a native Rune screen from Kotlin |
| [glass](glass) | Native Rust controls, motion and GPU rendering |

The Android modules keep their Gradle names `:compose`, `:liquid` and `:portable`. Existing scripts that read source files or build outputs directly should prefix those four directory names with `library/`. See [development](../docs/development.md) for builds and checks.
