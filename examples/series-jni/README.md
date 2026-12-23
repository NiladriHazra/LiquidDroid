# LiquidDroid · dense time series

`dev.liquiddroid.series.TelemetryDecimator` selects original samples for a chart.
Supply a time-sorted snapshot of the visible series. Compute once on a worker when
the snapshot or viewport changes and retain the result for subsequent draws.

```kotlin
val indices = TelemetryDecimator.decimate(timestamps, values, columns = plotWidthPx)
var move = true
for (index in indices) {
    if (!values[index].isFinite()) {
        move = true
        continue
    }
    val x = toScreenX(timestamps[index])
    val y = toScreenY(values[index])
    if (move) path.moveTo(x, y) else path.lineTo(x, y)
    move = false
}
```

The first and last timestamps define the horizontal extent. Duplicate timestamps
retain their input order. Each column keeps the first, low, high and last points
of each continuous run, without duplicate indices. Each non-finite run keeps
one gap marker. Insert a NaN at a known outage when the source provides only
a time jump. The algorithm cannot infer a sampling cadence. Alternating gaps
and finite readings may keep every index. Use the original data for calculations.

## Optional Android plugin

Kotlin is the default. `preferNative = true` requests one JNI call for inputs of
65,536 or more samples. Smaller inputs, missing libraries or missing symbols use
Kotlin. The threshold limits overhead and does not imply a measured crossover.
JNI copies input arrays into private buffers and allocates a worst-case output
buffer, approximately 20 temporary native bytes per sample. Allocation failure in
those buffers falls back to Kotlin. JVM exceptions, including Java heap exhaustion,
propagate. Keep both input arrays unchanged during either implementation.

From the repository root, with an installed NDK and Rust Android ARM64 target:

```sh
rustup target add aarch64-linux-android
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.1.12297006"
examples/series-jni/build.sh arm64-v8a library/liquid/build/generated/runeJni
```

The script defaults to API 31. Override `ANDROID_API` to match the consuming
module if needed. Register the output directory as a main JNI source directory
in the module packaging the optional library, e.g.
`android.sourceSets["main"].jniLibs.srcDir("build/generated/runeJni")`.
Run the script after cleaning and before packaging. Other ABIs use Kotlin.
When shrinking, retain the JNI name with this consumer rule:

```pro
-keep class dev.liquiddroid.series.NativeSeries { native <methods>; }
```

## Standalone checks

Rust needs no third-party crates. The host comparison needs a JDK and Kotlin CLI.

```sh
mkdir -p examples/series-jni/build
rustc --edition 2021 --test examples/series-jni/src/lib.rs -o examples/series-jni/build/series-test
examples/series-jni/build/series-test
examples/series-jni/build.sh host
kotlinc library/liquid/src/main/kotlin/dev/liquiddroid/series/TelemetryDecimator.kt \
  examples/series-jni/Bench.kt -include-runtime -d examples/series-jni/build/bench.jar
java -Djava.library.path=examples/series-jni/build -jar examples/series-jni/build/bench.jar
```

The JUnit 4 suite also exercises the host JNI implementation when present.
Use `-Xcheck:jni -Djava.library.path=examples/series-jni/build -Dliquiddroid.requireNative=true`
on the test JVM to prevent fallback from concealing a missing plugin.

## Host measurements

Single run on Apple M5, macOS ARM64, OpenJDK 21, Kotlin 2.2.21, Rust 1.94.0
with optimization. Median of 51 calls per implementation after 25 warmups,
alternating order. The 1,080-column input is a sine wave sampled every 17 ms
with periodic gaps. Timing includes allocations and JNI copies. Output equality
is checked outside the timer.

| Samples | Retained | Kotlin | Rust via JNI |
| ---: | ---: | ---: | ---: |
| 100,000 | 2,599 | 793 µs | 832 µs |
| 1,000,000 | 5,090 | 9,695 µs | 13,888 µs |

Kotlin was faster on this host. The Android ARM64 library was cross-compiled and
its ELF checked. Android runtime performance remains unmeasured.
