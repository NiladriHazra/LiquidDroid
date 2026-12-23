# Work on LiquidDroid

For a first integration use the [Android starter](local-bundle.md). Keep the submodule at the revision recorded by this repository.

## Build from source

For library development, install JDK 21, Android SDK 37.1, NDK 27.1.12297006, CMake 3.22.1, Git, rustup and Python 3. Set `JAVA_HOME` and `ANDROID_HOME`.

```sh
git clone --recurse-submodules https://github.com/NiladriHazra/LiquidDroid.git
cd LiquidDroid
rustup target add aarch64-linux-android
./scripts/liquiddroid :gallery:assembleDebug
```

The APK is at `gallery/build/outputs/apk/debug/gallery-debug.apk`. In an existing checkout, run `git submodule update --init --recursive` first.

## Source layout

| Folder | Purpose |
| --- | --- |
| [library/compose](../library/compose) | Kotlin controls and the live Compose backdrop |
| [library/portable](../library/portable) | Standalone Compose backdrop for apps supporting Android 8 and newer |
| [benchmarks/portable](../benchmarks/portable) | Opt-in Android performance tests for scrolling, dock motion and tint changes |
| [library/liquid](../library/liquid) | Android lifecycle, accessibility and the scene API for the native engine |
| [library/glass](../library/glass) | Rust widgets, gestures, rendering and WGSL shaders |
| [gallery](../gallery) | The installable Android app, search, examples and the optional frame meter |
| [examples](../examples) | Standalone Android, Rust and JNI examples |
| [dependencies](../dependencies) | The pinned source build used for Compose controls |
| [scripts](../scripts) | Packaging, checks and benchmarks |

For a local development build you can pass `-PruneProfile=debug` to Gradle. Release measurements use an optimized native library.

## Check a change

From the repository root, run the checks that cover the files you changed.

```sh
cargo test --locked --manifest-path library/glass/Cargo.toml --lib
./scripts/liquiddroid :portable:testDebugUnitTest :portable:assembleRelease :portable:lintRelease
bash scripts/verify-components.sh
python3 -B scripts/test_android_bundle.py
python3 -B scripts/test_pixel_diff.py
python3 -B -m unittest discover -s scripts -p 'test_*.py'
python3 -B -m unittest discover -s scripts/frame-benchmark -p 'test_*.py'
python3 -B scripts/scene-benchmark/test_summarize.py
python3 -B scripts/verify-benchmarks.py docs/benchmarks/v0.1.0
python3 -B scripts/frame-benchmark/check_release.py
```

The host component tests need JDK 21 and a C++17 compiler. On macOS with Python 3 and Pillow, `bash scripts/render-gallery.sh` renders the gallery, checks the edges of the refracted image, holds the controls and verifies that the released scene settles. Run the interactive Rust view with `cargo run --locked --manifest-path library/glass/Cargo.toml --bin liquiddroid-glass`.

Use [Android instrumentation](compose.md#check-the-rendering) for the full app. To walk an installed gallery on a dedicated test device, set `ANDROID_SERIAL` to that device and run

```sh
python3 scripts/device-smoke.py --serial "$ANDROID_SERIAL" --browse --output build/device-captures
```

[Measure the scene encoder](../scripts/scene-benchmark/README.md) for Kotlin packet changes. [Measure presented frames](../scripts/frame-benchmark/README.md) for scrolling and wallpaper movement. See the [release checklist](releasing.md) for signing, ABI and archive verification.

## Licenses

The original LiquidDroid source is available under [Apache 2.0](../LICENSE). Retain the [bundled notices](licenses), the source dependency’s [license](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/LICENSE) and [third-party asset terms](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/THIRD_PARTY_NOTICES.md). The library license covers its own source. Check the separate terms before redistributing any included fonts, symbols or artwork. The starter retains the notices under `vendor/liquiddroid/`.
