# Android smoothness and accessibility

## What changes in an app

The reference is LiquidDroid [v0.4.0](https://github.com/NiladriHazra/LiquidDroid/tree/3896a6a96ae284210b48272cc05526c038095595). The work covers the existing Android 12+ Compose library, Material 3 adapters, gallery and Kotlin encoder for Rune. The bundled native target remains arm64-v8a. An existing installation needs rebuilt libraries to receive these changes. Re-running a source migration with the original ZIP leaves the old binaries in place.

- **Scrolling and idle sliders.** In the [pinned slider](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/glasmio-ui/src/main/java/io/github/neoruaa/glasmio/ui/GlasmioSlider.kt), an enabled refraction setting kept the parent capture, track recording, endpoint symbols and thumb observation active even at zero lift. Source changes could invalidate the resting thumb. The [build transform](../scripts/optics/colors.gradle) now gates these on the existing spring's lift threshold. The lens keeps its live source through release and detaches when settled. The switch already draws a solid resting thumb and now releases its parent capture then. Other consumers can still keep the parent active.
- **Shared preferences.** A standalone adapter can supply its own theme when the app lacks a shared host. Each used to read system preferences and register up to five content observer URIs. [One observer per Compose view](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/SystemTransparency.kt) serves all those roots, refreshes before the first read after idle and after registration and disconnects with the last reader. The native view keeps its lifecycle. For an app-wide adoption, put one `LiquidDroidApp` inside the existing theme. That also shares the glass and Material providers.
- **Input.** A standalone `LiquidSwitch` and the Material adapter now share one keyboard and feedback handler. Enter, numpad Enter, D-pad center and Space activate on key release. Losing focus cancels a pending key. In keyboard mode a two-tone outline follows the focused switch or item independently of selection. A null switch callback still leaves the enclosing row in charge. In gallery Settings the row announces switch state and the thumb still accepts direct gestures. Tabs, navigation items and single-choice segments use the app's item for focus and accessibility, with the overlaid lens handling pointer gestures. An unselected navigation item retains its supplied label when `alwaysShowLabel = false`. Supply a localized name for icon-only controls.
- **One-prompt setup.** The 0.4.0 workflow consists of the packaged [skill](../.agents/skills/liquid-glass/SKILL.md), [installer](../scripts/adopt.py) and [control scanner](../scripts/adopt_controls.py). The scanner checks Kotlin tokens for existing host calls, including aliased imports, escaped identifiers and labeled trailing lambdas. A comment or string mentioning a host no longer blocks setup. Each conventional activity root in the file keeps its own host. An existing host in a shared helper leaves the file unchanged for host setup. Nested `setContent` calls need manual review to avoid overlapping source edits. The installer cannot infer the intended spoken name from an icon or a test tag.

## Design and implementation references

The [Glasmio checkout](https://github.com/NEORUAA/Glasmio/tree/53cd0dd45f6cd39244bfd060a06a675632c2bcb1) stayed pinned. GitHub resolved the upstream as [NEORUAA/Glasmio](https://github.com/NEORUAA/Glasmio/tree/6334a14ff3e75da2ff81bafece100e7250a3a1bb) during this review. The slider change adapts the capture lifetime in [Glasmio 9017164](https://github.com/NEORUAA/Glasmio/commit/90171641c3e46b18d0a06e596c5c57627918a1a4) through the existing SHA-256 checked transform. It keeps the pinned thumb shader, tick scale, drag math and accessibility actions. The adaptive slider and upstream menu changes remain outside this backport. There is no new rendering mode or change to default tint, size or spring constants.

Glasmio's [notices](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/THIRD_PARTY_NOTICES.md) also credit Kyant's AndroidLiquidGlass, now documented as Backdrop. Its [slider example](https://github.com/Kyant0/AndroidLiquidGlass/blob/28df770f7a7b4e5aec58b3a27e4e242c72739625/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidSlider.kt) separates track recording from thumb motion. The additional parent-capture lifetime in this build belongs to Glasmio's control lens source.

[Apple's Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) describes how transparency, contrast and motion preferences change the material. On Android, preserve the user's explicit reduction signals and keep controls identifiable when the lens is absent. Rune combines its scene flag with the system motion preference. The Compose transform uses a derived lifted state so crossing the threshold changes capture ownership without recomposing for every spring value. See Android's guidance on [derived state](https://developer.android.com/develop/ui/compose/performance/bestpractices#use-derivedstateof) and [control semantics](https://developer.android.com/develop/ui/compose/accessibility/semantics).

## Which code actually runs

| Entry point | Work performed |
| --- | --- |
| `LiquidDroidApp`, Material adapters, ordinary gallery controls | Compose owns input, semantics and layout. [LiquidGlass.kt](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidGlass.kt) calls Glasmio for the switch and slider. Backdrop recording, Android rendering effects and shaders supply the optics. No scene packet or Rune surface is needed. |
| `rememberRuneBackdrop` in the portable library | Despite the name, [RuneBackdrop.kt](../library/portable/src/main/kotlin/dev/liquiddroid/portable/RuneBackdrop.kt) uses Compose modifier nodes, graphics layers and Android effects. |
| Adaptive color sampling | The optional [Rust readback](../scripts/optics/native/README.md) is a separate JNI optimization. The APK includes `libliquiddroid_optics.so`. Its presence does not prove that an individual frame used it. A separate native Glasmio menu SDF helper is also packaged. |
| [Gallery native examples](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryRoot.kt) and the [mixer](../gallery/src/main/kotlin/dev/runedroid/gallery/GalleryActivity.kt) | Compose hosts `LiquidDroid` as an Android view. `LiquidView` submits Kotlin scene packets to `libliquiddroid_glass.so`. The [Rust bridge](../library/glass/src/gallery/bridge/mod.rs) parses them and Rune renders the surface. Its accessibility bridge and system preference handling belong to this path. |

None of these production paths runs Blood. An equivalent computation benchmark can address the cost of that computation. It cannot predict Compose invalidations, platform accessibility, shader cost, frame presentation or the energy of the whole app. Changing the language of the native renderer would leave the standard Compose slider's subscriptions intact.

## Rune update cost

The Kotlin mixer rebuilds a controlled scene while the volume changes. [LiquidView](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/LiquidDroid.kt) already skips identical packet submissions, updates callbacks even with equal bytes and only resends a changed photo. The [JNI bridge](../library/glass/src/gallery/bridge/jni.rs) returns null for an empty event queue and batches events after a frame. Moving Compose controls to a separate native surface would change input and accessibility ownership. The optimization stays on the Kotlin side of that boundary.

Compose also has a separate [Rust readback helper](../scripts/optics/native/README.md) for adaptive color. On Android 14+ it can map 16-pixel-wide probe strips after the producer fence signals. Bitmap and snapshot fallbacks remain in place. Its four host tests passed for buffer validation, stride, ordering and alpha. No GPU readback timing was collected.

A JDK Flight Recorder allocation sample of both encoders found temporary strings, byte arrays and option-list growth in the old menu encoder and duplicate linked-map entries at scene completion. The new [menu writer](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/MenuEntry.kt) writes each of Rune's five fields directly to the bounded packet, with a single backfilled count. Small decimal values use the same length-prefixed ASCII bytes. A rejected item rolls back. Completed scenes share their callback table until a retained builder writes again. The [Rust parser](../library/glass/src/gallery/bridge/menu.rs) and wire version are unchanged.

### Measured on Android 15

The device was a dedicated API 35 arm64 emulator, `LiquidDroid_Smooth35` on port 5674, 720 × 1560 at 300 dpi. Android's `app_process` ran the release probe with both encoders on one thread. The [Android probe](../scripts/scene-benchmark/README.md) checks all 257 packet positions before timing, uses six warmup blocks and reports thread CPU and process-wide ART allocation. Five trials measure 123,360 updates per version.

The first series overlapped a Gradle build. The median across trial medians changed from 14.201 to 10.248 µs and 4813.2 to 3721.5 bytes per update. CPU was worse in two trials. The current code allocated fewer bytes in all five. These are encoder costs during a controlled volume sweep.

| Trial | 0.4.0 µs | Current µs | 0.4.0 ART bytes | Current ART bytes |
| --- | ---: | ---: | ---: | ---: |
| 1 | 12.397 | 9.726 | 4789.3 | 3729.4 |
| 2 | 14.201 | 10.248 | 4797.3 | 3721.5 |
| 3 | 10.638 | 9.760 | 4813.2 | 3713.5 |
| 4 | 16.871 | 18.713 | 4813.2 | 3713.5 |
| 5 | 23.067 | 25.646 | 4813.2 | 3721.5 |

The median allocation reduction was **22.7%**. A repeat after that build completed had a second emulator running on the host. It produced two pairs of CPU medians (27.986 → 16.975 and 33.660 → 42.148 µs) and allocation medians (4813.2 → 3713.5 and 4821.2 → 3745.4 bytes). The third timed out at 120 seconds. Keep this incomplete series separate. The CPU spread is too large to predict a phone speedup.

### Measured on the build Mac

On arm64 macOS with OpenJDK 21.0.12, median Kotlin encoder thread CPU fell **19.2%** and thread allocations fell **34.3%**. Five fresh JVMs each measured 24,672 scenes per version, totaling 123,360 per version. Every comparison matched for bytes and listener keys. Each row is the median of 12 batches per version. The last row takes the median across trials.

| Trial | 0.4.0 µs | Current µs | 0.4.0 bytes | Current bytes |
| --- | ---: | ---: | ---: | ---: |
| 1 | 5.081 | 4.154 | 6476.7 | 4252.7 |
| 2 | 5.243 | 4.050 | 6476.7 | 4252.7 |
| 3 | 5.194 | 4.333 | 6476.7 | 4268.7 |
| 4 | 5.097 | 4.280 | 6476.7 | 4268.7 |
| 5 | 5.139 | 3.989 | 6476.7 | 4252.7 |
| Median | 5.139 | 4.154 | 6476.7 | 4252.7 |

An exploratory run with 12 warmup blocks showed CPU changing from 4.805 to 4.937 µs while the per-batch times were still falling. The table uses 30 warmup blocks for both versions. The machine had concurrent builds and substantial swap pressure. The saving of about one microsecond is only for scene construction. The test excludes JNI, Rust parsing, the GPU, input latency and presented frames.

The [preference lifetime test](../library/liquid/src/test/kotlin/dev/liquiddroid/liquid/SharedTransparencyTest.kt) attached 32 readers and replaced one reader 200 times while others stayed active. The test source observed one subscription, two initial reads, one more read on a settings change and one final stop. These are call counts with a test source. On reentry, 32 readers also share one refresh before registration. These tests do not time Android settings providers.

### Keeping controls mounted when transparency changes

One-prompt setup can replace the Material `Scaffold` import without changing the app's top bar, bottom bar, snackbar or floating button. The [adapter](../library/compose/src/main/kotlin/dev/liquiddroid/compose/material3/Scaffold.kt) previously called these slots in two different composition branches. Switching between a recorded page and an inherited surface discarded each slot's remembered state. This could reset an edit or interrupt input when battery saver or a transparency preference changed.

All four slots now keep the same composition path. When sampling stops they use the inherited surface and normal bar colors. The scaffold skips creating its body graphics layer and combined backdrop in that mode. The press, shader, highlight and text layout implementations are unchanged.

I compared `945d23b` with the updated adapter in a host probe using Compose Runtime Desktop 1.12.1 and the Kotlin 2.4.21 Compose compiler. The probe used the actual `OverBody` function and pinned `GlasmioBackdropProvider` with identity-only backdrop objects. It composed four slots with `remember` and `DisposableEffect(Unit)` under an inherited surface. The sequence was live A, live B, inherited, live A, inherited, inherited, live B.

| Host observation | Before | After |
| --- | ---: | ---: |
| Remembered objects created | 20 | 4 |
| Disposals before teardown | 16 | 0 |
| Disposals at final teardown | 4 | 4 |
| Correct surface, blur, lens source and bar mode | 28/28 | 28/28 |

These counts measure composition lifetime only. No Android pixels, GPU cost or frame timings were measured by this probe. The earlier pixel comparisons do not cover this change.

I stopped the regular gallery compile when free disk space dropped to 1.7 GiB. A focused offline compile through `./scripts/liquiddroid` succeeded for both changed Kotlin files against the existing library artifacts and cached Android dependencies. The new regression test has not run on a device. To compare both builds, run the [same instrumentation method](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/LiquidDroidAppTest.kt) with both versions of the adapter. Use a dedicated target with sampling initially available. Follow the installation and focus checks below, then run the following command. The test changes the container from opaque to translucent, switches reduction four times and checks the identity and backdrop of each slot. An existing system override skips the test.

```sh
adb -s "${ANDROID_SERIAL:?Choose a test device}" shell am instrument -w \
  -e class 'dev.runedroid.gallery.LiquidDroidAppTest#scaffoldSlotsKeepStateWhileTheSurfaceAndTransparencyChange' \
  dev.runedroid.gallery.test/androidx.test.runner.AndroidJUnitRunner
```

### Motion and idle work

The Android adapter test measured zero resting slider observers, a live observer during lift and zero after cancellation. The native [Rune dynamics tests](../library/glass/src/dynamics.rs) check cancellation, quick taps, display rates from 30 to 240 Hz, and reduced motion. They advance the Rust model on the host. An inactive lens can skip another integration step. These checks do not count Android draws or establish that an OS preference reached a particular view.

```sh
mkdir -p build/android-smoothness
rustc --edition=2024 --test -D warnings library/glass/src/dynamics.rs \
    -o build/android-smoothness/test-dynamics
build/android-smoothness/test-dynamics
```

The isolated [spring benchmark](../scripts/motion-benchmark/README.md) links the same Rust source directly and through a shared library, and compares a Blood implementation through the same C ABI. The 60 and 120 Hz traces agreed on all 353 position, velocity and activity outputs on arm64 Android and macOS. Under emulator contention, direct Rust had the lower thread CPU cost in 47 of 48 paired motion trials. That gives no reason to switch renderers. The experiment covers one spring calculation, with no GPU or battery measurements.

## Reproduce the comparison

Use JDK 21, the [Android build environment](development.md) and the pinned submodule. The host probe uses the same nine-control mixer in two packages within one JVM. It checks identical packets and listener keys at all 257 slider positions. Each trial warms up for 30 blocks, then measures six blocks in baseline, current, current, baseline order. A batch contains 2,056 scenes. The counters measure CPU and allocations on the calling JVM thread. Keep raw samples in the ignored build directory.

```sh
set -e
bench=scripts/scene-benchmark
mkdir -p "$bench/build"
series=$(mktemp -d "$bench/build/host.XXXXXX")
for trial in 1 2 3 4 5; do
    python3 -B "$bench/measure.py" --host --base 3896a6a
    cp "$bench/build/host.csv" "$series/$trial.csv"
done
```

## Local check results

The two library JVM suites passed with 35 Liquid and 18 Compose tests. The installer and tooling suite passed 97 tests. The frame-analysis suite passed 29 tests and the scene summarizer passed six.

The following device runs predate the keyboard outline and the first-read refresh after idle. The new focus image test compares the same switch and navigation item before and after moving focus without activating either. The test compiled but has not run on a device.

The debug gallery and test APKs built with the same wrapper and native profile. Both installed APK hashes matched their local files on the dedicated emulator. All eight Material adapter tests passed, including the live backdrop observer count at rest, during lift and after cancel. Both keyboard-specific tests initially requested focus in touch mode. They now enter keyboard mode explicitly. A combined run encountered a startup ANR before any test started. The emulator also logged a system Settings ANR. The adapter class completed in isolation.

All six feedback tests and five of six material comparisons passed in the next run. The successful checks include light, dark and opaque controls, held-lens cancellation and theme inheritance. The same-frame contact and scrubbing test hit Compose's 2-second forced-redraw timeout while capturing a reference image. A cold retry hit a startup ANR alongside system UI and phone-process ANRs. The comparisons exercise the public wrappers and direct calls against the same transformed dependency. They do not measure visual differences against the v0.4.0 APK or an iPhone.

| Installed APK | SHA-256 |
| --- | --- |
| Debug gallery | `4130d986192ad62a48cb6cad6fc8ee6f06ad7322e4727320c7803edc61ab0a2d` |
| Instrumentation | `34ab17144cb70dc70685f9545a08627a958716938f362da13a5bea653e05fdde` |

After an initial disk-space failure, the full arm64 debug Rune build succeeded with one Cargo job. The library suites and gallery Android test compilation passed with the native build enabled. The generated library exported all four `NativeScene` JNI entry points. No external application or personal device was used.

```sh
CARGO_BUILD_JOBS=1 CARGO_PROFILE_DEV_CODEGEN_UNITS=32 ./scripts/liquiddroid --offline \
  -PruneProfile=debug :liquid:testDebugUnitTest :compose:testDebugUnitTest :gallery:compileDebugAndroidTestKotlin
```

## Verification on Android

Use the wrapper for both library checks and APK builds. The [Material adapter tests](../gallery/src/androidTest/kotlin/dev/runedroid/gallery/MaterialAdaptersTest.kt) include a counting backdrop, a canceled slider drag, keyboard activation, disabled states and localized labels hidden from visual layout.

```sh
python3 -B -m unittest discover -s scripts -p 'test_*.py'
python3 -B -m unittest discover -s scripts/frame-benchmark -p 'test_*.py'
python3 -B scripts/scene-benchmark/test_summarize.py
./scripts/liquiddroid :liquid:testDebugUnitTest :compose:testDebugUnitTest \
  :gallery:assembleDebug :gallery:assembleDebugAndroidTest
```

On a dedicated, authorized arm64 test target, set `ANDROID_SERIAL` and follow the [instrumentation installation steps](compose.md#check-the-rendering). Use the same version of both APKs.

```sh
adb -s "${ANDROID_SERIAL:?Choose a test device}" shell am instrument -w \
  -e class dev.runedroid.gallery.MaterialAdaptersTest,dev.runedroid.gallery.MaterialParityTest,dev.runedroid.gallery.LiquidHapticsTest \
  dev.runedroid.gallery.test/androidx.test.runner.AndroidJUnitRunner
python3 -B scripts/scene-benchmark/measure.py --base 3896a6a --serial "$ANDROID_SERIAL"
```

For display timing, compare separate optimized gallery builds on the same device at the same refresh rate and thermal state. Confirm the gallery is foregrounded before input. Follow the [frame protocol](../scripts/frame-benchmark/README.md) with the FPS overlay off. Compare the Catalog scroll and a press, drag, cancel and release on a slider over moving content. Record p95 intervals and missed slots separately from the encoder. Check the resting and lifted thumb, light and dark backgrounds, reduced transparency, large type, RTL, TalkBack and D-pad traversal. A host allocation profile cannot establish frame pacing, visual parity, battery savings or device responsiveness.

## Reproduce the frame and idle probe

**Build check.** The two comparison APKs and the probe APK built successfully. Comparing all 185 uncompressed gallery APK entries byte for byte found one difference, `classes6.dex`. The resources, assets and native libraries matched. The changed DEX contains the new capture marker in the current APK only.

**Device status.** On the first attempted comparison Android's system server exited during a streamed install. A non-streamed retry failed because Android's package service was unavailable. A fresh, isolated API 35 arm64 emulator with two virtual CPUs, 540 × 1170 pixels and 225 dpi accepted the same saved APKs. The Android gallery was checked for foreground focus before starting instrumentation, and the probe checks focus on its own activity. Both installed gallery hashes and the test APK hash matched the files below. These builds are separate from the earlier adapter run.

| Saved comparison APK | SHA-256 |
| --- | --- |
| Baseline capture | `cd77e6440bf864c7467c920260dad8e1b98f353b53c256157e5dd2aad4eb2dd9` |
| Current capture | `2b685c6611a2de1fb46f295ef1973889af01d0afb6ba66527090c2e7be2d7227` |
| Test APK with probe | `4bc4cffddcb2a857fe61d20f691c2259d70a1fe34656a8c5d84d7987df4ab2ba` |

### What the two APKs did

Both renderers completed a paired pass with Android's animator duration scale explicitly set to zero. Each probe verified that animations were disabled. The fixture supplied 96 changes to the Compose background with stationary controls, then drove a switch and slider through 96 updates. Rune ran the same control sequence on its own surface. One pass per build and renderer met the reduced-motion checks.

| Counter with animations disabled | Baseline | Current |
| --- | ---: | ---: |
| Resting Compose source subscribers | 1 | 0 |
| Source notifications over 96 background changes | 96 | 0 |
| Backdrop samples over those changes | 96 | 0 |
| Android window draws during those changes | 96 | 48 |
| Compose window draws over 96 control updates | 95 | 95 |
| Rune encoded frames over 96 control updates | 94 | 94 |
| Compose window draws in each settled idle window | 0 | 0 |
| Rune encoded frames in each settled idle window | 0 | 0 |

The current resting controls avoided all measured source subscriptions and sampling. A zero draw count during both idle observations shows that neither build kept drawing at rest in this fixture. Process CPU activity continued during some windows. Draws can coalesce and the last requested update can land outside the counted callbacks. The 48 window draws therefore do not establish a frame rate, a speedup or matching presentation of every background change. Android accepted the reduced setting in both renderers. This probe does not prove identical motion trajectories or complete suppression of every visual effect.

**Normal-motion limits.** The initial default-scale baseline reported animations enabled. Its source phase had 96 notifications and samples. The explicit scale-one current Compose retry reported animations enabled and recorded zero notifications and samples. Its gallery launch timed out before focus was acquired. The probe emitted its rows, but the run ended before the final JUnit result. The current normal-scale Rune pass and reverse-order pair were left incomplete when memory pressure rose. Those observations are partial. There is no verified normal-motion timing comparison or physical battery measurement.

**Pixel checks. All 17 expected fixture digests matched across two current-build runs.** The baseline passed all five selected material tests. The first current-build run passed four tests and produced 15 equal digests before Android's PixelCopy timed out during the same-frame comparison. The completed captures included three cancellations, the resting and updated states for light, dark and opaque controls, and six contact frames. The two remaining primary-button frames were unresolved in that run.

The single targeted retry used a new disposable `LiquidDroid_Contact35` AVD on `emulator-5578` with the same API, ABI, two CPUs, 540 × 1170 resolution and 225 dpi. It used only the saved current and instrumentation APKs above. Both installed SHA-256 values matched. The gallery had focus before instrumentation. With the system animation setting unset, `MaterialParityTest#contactAndScrubbingFollowTheSourceAtTheSameFrame` passed. All eight SHA-256 digests of 455,760 ARGB pixels each matched the corresponding baseline frames, including both previously missing primary-button samples. The retry repeated all six previously captured contact frames as well. The original pixel runs had the same unset system setting, although the effective animation scale was not independently confirmed for those captures. These matches cover only the sampled fixture, builds and frames.

| Primary-button sample | Matching baseline and current SHA-256 |
| --- | --- |
| 64 ms | `cab1acb3fb9816bdb48d92f279704fb7c90a69ff171ffc39463a482fa89c987f` |
| 176 ms | `123daeed7366d2e9c9d5ac54996fc551c8a9e618fa19278d3d66f9e786cca992` |

Keep raw logs and captures private. The first emulator's animation setting was restored and verified unset. The targeted retry made no settings changes. Both disposable AVDs were stopped and removed. No personal device was used.

### Procedure

[RuntimeFrameProbe](../gallery/src/frameProbe/kotlin/dev/runedroid/gallery/RuntimeFrameProbe.kt) lives in an opt-in instrumentation source directory. The two debug APKs differ in their generated control capture policy. `liquidBaselineCapture` restores 0.4.0 slider and switch recording while retaining the other local changes. This isolates capture lifetime. Use the same test APK with both. The encoder benchmark above compares the actual two encoder revisions.

```sh
set -e
dir=build/android-smoothness
mkdir -p "$dir"
export CARGO_BUILD_JOBS=1 CARGO_PROFILE_DEV_CODEGEN_UNITS=32
./scripts/liquiddroid -PruneProfile=debug -PliquidBaselineCapture=true :gallery:assembleDebug
cp gallery/build/outputs/apk/debug/gallery-debug.apk "$dir/baseline.apk"
./scripts/liquiddroid -PruneProfile=debug -PliquidFrameProbe=true \
    :gallery:assembleDebug :gallery:assembleDebugAndroidTest
cp gallery/build/outputs/apk/debug/gallery-debug.apk "$dir/current.apk"
```

Use a dedicated, disposable arm64 emulator. Check its serial and name before installation. For each build install the target, confirm its installed SHA-256 matches the local APK and install the test APK. Run the same sequence with `build=baseline` and `build=current`, reversing the order on the next pair.

```sh
device() { adb -s "${ANDROID_SERIAL:?Choose the test emulator}" "$@"; }
device emu avd name
build=baseline
device install -r -t "$dir/$build.apk"
device install -r -t gallery/build/outputs/apk/androidTest/debug/gallery-debug-androidTest.apk
device shell 'pm path dev.runedroid.gallery | cut -d: -f2 | xargs sha256sum'
shasum -a 256 "$dir/$build.apk"
probe() {
    device shell am start -W -n dev.runedroid.gallery/.GalleryActivity
    device shell 'dumpsys window | grep mCurrentFocus' | grep 'dev.runedroid.gallery/.*GalleryActivity' || return 1
    device shell am instrument -w "$@" dev.runedroid.gallery.test/androidx.test.runner.AndroidJUnitRunner
}
warm=dev.runedroid.gallery.MaterialParityTest#aBackdropInheritsThemeAndFontUnlessOverridden
frames=dev.runedroid.gallery.RuntimeFrameProbe
probe -e class "$warm,$frames" -e renderer compose
probe -e class "$warm,$frames" -e renderer rune
probe -e class dev.runedroid.gallery.MaterialParityTest -e frameDigest true
```

Require `OK` from each instrumentation run. Save `device shell settings get global animator_duration_scale` on the disposable emulator. For each pass use `device shell settings put global animator_duration_scale 1` for normal motion or `device shell settings put global animator_duration_scale 0` for reduced motion. Wait two seconds, check the setting again and require `false` or `true` respectively in the probe output. Restore the saved value immediately, including on failure. If it was `null`, put 1 first, wait one second, then use `device shell settings delete global animator_duration_scale`. Do the pixel comparisons at the same animation scale. Compare the `LiquidPixels` rows in matching test order. The SHA-256 covers the ARGB fixture pixels.

Two failed control checks informed this procedure. In a newly started test process, the probe read `ValueAnimator.areAnimatorsEnabled()` before the first activity started and returned the default even at scale zero. Running the existing theme test first in the same instrumentation process established a window before that read. Simply deleting the zero override then left the next warmed probe reporting animations disabled. Exclude those runs and require both the explicit scale and the matching probe flag.

Each `LiquidFrames` row lists renderer, animator-disabled flag, phase, elapsed ns, main-thread CPU ns, process CPU ms, Android window draw count, Rune encoded frame count, source draws, source notifications, end subscribers, callback gap count and p95 callback gap in ns. After 32 warmup updates, the probe lets the screen settle for 1.5 seconds and measures 1.5 seconds without polling. Compose receives 96 background changes with stationary controls. Both paths then advance a switch and a slider over 96 Choreographer callbacks and repeat the settle and idle observations. The probe leaves Rune's scene motion override off. A callback gap describes scheduling, and a window draw can occur independently of Rune rendering. Neither counts presented frames. Compare a path to itself across builds, since the native scene has its own layout and background.

## Dedicated-device power comparison

1. Use an authorized, dedicated arm64 phone that supports the desired counters. Build both complete revisions as matching non-debuggable, profileable APKs with the same compiler, optimization, ABI, assets, settings and signing configuration. The debug comparison switch above is for isolating capture lifetime. It cannot select the old behavior in a release build.
2. Confirm the installed APK digest, focused gallery, renderer and final control state. Fix refresh rate, display brightness, theme, resolution, radios, charge range and background work. Start every trial in the same thermal range after a warmup. Disconnect charging for battery measurements. Disable unrelated overlays and avoid recording the screen during measurement.
3. Measure a settled screen, moving source, repeated drag and release, and a controlled mixer sweep separately. Use identical input schedules and observation windows, for example 60 seconds after settling for idle and 60 seconds of repeated interaction. Include any release motion. Run at least five paired trials per workload, alternating the order, allowing cooling and repeating separately with system animations disabled. Record any failures, throttling, lost focus or missing events.
4. Use calibrated external monitoring or supported [Power Profiler rails](https://developer.android.com/studio/profile/power-profiler) and [Macrobenchmark PowerMetric](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics#power). Keep whole-device readings separate from subsystem rails, which can vary by phone. Record integrated energy per window, average power, completed actions, joules per action and frame timing. Report paired differences and spread, raw idle and active totals, and the matching idle cost when computing incremental energy. Repeat timing without the profiler to estimate overhead.
5. Restore settings and keep traces private. Emulator CPU, callback gaps, native frame counts, estimated battery level and allocation counters cannot establish physical battery savings. No hardware energy samples were taken here.
