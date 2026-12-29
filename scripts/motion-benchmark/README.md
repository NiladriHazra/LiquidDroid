# Rune spring comparison on Android

This isolated experiment asks what one call to [Rune's existing Spring::step](../../library/glass/src/dynamics.rs) costs. No gallery, Gradle project, Android settings or production dependencies change. The harness compares three implementations within one native process.

- **Rust** calls the production implementation directly via the [path import](engine.rs). It includes the command dispatch, position and speed reads, active check and the same optimization barriers as the other paths.
- **Rust ABI** compiles that same source as a second, dynamically linked library. It receives a mutable opaque state pointer, an action, target, speed, elapsed seconds, response, and a two-float output buffer with its length. The Rust library creates its own state once outside timing. No Rust layout is exposed to Blood.
- **Blood ABI** calls a [Blood 0.0.25 implementation](blood/lib.blood) once per update with the same parameters. Its C-compatible state is three doubles. The script checks the compiler's generated header. The port uses Blood's f64 sine, cosine and exponential, with the fixed damping and rounding of the production step. Return zero is a test failure, including a runtime trap.

The two shared libraries provide a control for the cost of using a dynamic call. They also differ in math libraries, generated code, entry checks and runtime behavior. Subtracting two times cannot isolate a language's intrinsic cost. The benchmark covers the fixed-damping spring. Profiles that call the private integrator with other damping values, complete lens motion, Compose invalidations, JNI scene parsing and GPU rendering are outside this measurement.

## Reproduce

Use a 64-bit macOS or Linux host, a Rust compiler with edition 2024, the Android arm64 Rust target, an Android SDK, NDK 27.1.12297006, and a Blood 0.0.25 compiler with its standard library store. Set `BLOOD` to the compiler's absolute path. Run from the repository root.

```sh
export ANDROID_HOME="$HOME/Library/Android/sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.1.12297006"
export BLOOD="$(command -v blood)"
scripts/motion-benchmark/run.sh host
scripts/motion-benchmark/run.sh build-android
```

The standalone Rust and Blood builds use optimization level 3 and release mode respectively. Run them before booting the emulator. The Android executable requires only the two shared libraries created by the script and the system runtime. No APK installation is involved.

Use an isolated disposable arm64 API 35 AVD called `LiquidDroid_Smooth35`. The runner refuses a different name, a physical device, another ABI or a competing emulator. For example, on macOS with the API 35 Google APIs arm64 system image already installed, use a fresh private AVD directory.

```sh
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
mkdir -p build/android-smoothness
export ANDROID_AVD_HOME=$(mktemp -d "$PWD/build/android-smoothness/spring-avd.XXXXXX")
echo no | avdmanager create avd -n LiquidDroid_Smooth35 \
  -k 'system-images;android-35;google_apis;arm64-v8a'
emulator -avd LiquidDroid_Smooth35 -port 5674 -cores 2 -memory 1536 \
  -no-window -no-snapshot -no-audio -no-boot-anim -gpu host -no-metrics \
  >build/android-smoothness/spring/boot.log 2>&1 &
```

Wait for boot and background startup work to finish, with the host quiet. Confirm the name, boot status and two virtual CPUs. Run the standalone comparison, then close only that AVD. The runner removes only the three files it pushes and the temporary directory it creates.

```sh
adb -s emulator-5674 emu avd name
adb -s emulator-5674 shell 'getprop sys.boot_completed; cat /sys/devices/system/cpu/online'
scripts/motion-benchmark/run.sh emulator-5674
adb -s emulator-5674 emu kill
```

Raw data goes to `build/android-smoothness/spring/{host,android}/samples.txt`. Save it before a repeat. The `sample` fields are Hz, workload, engine, zero-based trial, thread CPU ns/update and wall ns/update. The `summary` fields are Hz, workload, engine, CPU median, CPU p95, wall median and wall p95 in the same units.

## Trace and timing

[The driver](compare.rs) checks every output in order before timing. It retargets to 96, reverses toward −72 before arrival, encounters a three-period gap, releases toward 42 with velocity −830, encounters a five-period gap, settles naturally, then checks a full simulated second of unchanged idle state. Response is 225 ms. A further 12 checks per rate cover velocity and response clamping, nonfinite inputs, zero and negative elapsed times, a long interruption, invalid responses and an explicit snap. The snap checks the finish operation only. The Android system preference is outside this executable.

Activity must agree on every update. The Rust library must return the same values as the direct Rust call. Blood must return finite f32 values within 0.00001 absolute error of both outputs. The report also counts bit-level differences. After parity passes, the motion sequence and an independently initialized idle sequence are timed separately. Idle timing deliberately calls an inactive spring to measure its fast return. A renderer that stops scheduling at rest avoids that call entirely.

Each rate and workload uses six warmup and 24 measured blocks. Every block measures all three implementations with all six orders equally represented across the run. A trial repeats complete traces until at least 100,000 updates. State allocation, trace generation, validation, sorting and file output are outside timing. Each sample is the average time per update within one trial. The median averages the middle pair. The nearest-rank p95 is the 23rd sorted trial of 24. The clocks are thread CPU time and monotonic elapsed time. Emulator scheduling can still affect both, especially wall time. The rates select simulated time steps and do not configure the display.

## Host check

On the arm64 Mac with Rust 1.99.1 and Blood 0.0.25, all 353 updates matched exactly for f32 position and velocity, with identical activity. There were 50 motion, 60 idle and 12 edge updates at 60 Hz, and 99 motion, 120 idle and 12 edge updates at 120 Hz. Each cell gives thread CPU median / p95 in ns per call. This development run shared the host with other work.

| Input | Rust | Rust ABI | Blood ABI |
| --- | ---: | ---: | ---: |
| 60 Hz motion | 15.135 / 28.913 | 18.405 / 21.297 | 42.264 / 43.941 |
| 60 Hz idle | 1.797 / 2.015 | 4.532 / 5.091 | 22.432 / 24.792 |
| 120 Hz motion | 14.694 / 16.091 | 17.684 / 19.576 | 40.240 / 42.589 |
| 120 Hz idle | 1.826 / 1.834 | 4.492 / 5.056 | 21.848 / 23.606 |

## Android 15 arm64 results under heavy load

The disposable `LiquidDroid_Smooth35` emulator had two virtual CPUs and no competing emulator. It ran the native executable without the gallery running. All 353 position and velocity pairs matched bit for bit across the two rates, and all active and idle transitions matched. The native binary imports the Rust and Blood functions from their respective shared libraries, confirmed with the NDK's `llvm-readelf`.

**These samples were collected under contention.** There was no quiet run. During 50 preflight checks the guest's highest observed idle share was 32%. The final check had 0% guest idle and 1% host idle. Android's system server restarted during startup. The guest logged application timeouts in several preinstalled services. A separate process snapshot showed system_server, messaging, Google Play services and the diagnostic tool among the busiest processes. The gallery process was absent before timing and at the snapshot. The guest's cumulative idle counter stayed flat across the benchmark. These observations point to background work and scheduling pressure. They cannot establish the cause of every stall.

Each cell gives **median / p95 in ns per update** across the 24 measured trials. The CPU table uses the guest thread's CPU clock. The wall table also includes waiting to run. Virtualization, paging and host preemption can affect even the guest CPU clock.

| Thread CPU | Rust | Rust ABI | Blood ABI |
| --- | ---: | ---: | ---: |
| 60 Hz motion | 45.953 / 121.630 | 74.510 / 154.848 | 255.474 / 1035.042 |
| 60 Hz idle | 3.180 / 20.340 | 10.003 / 34.070 | 156.832 / 392.873 |
| 120 Hz motion | 46.462 / 1246.486 | 45.255 / 493.367 | 273.083 / 1902.482 |
| 120 Hz idle | 2.221 / 6.931 | 8.986 / 75.676 | 213.436 / 1045.943 |

| Elapsed time | Rust | Rust ABI | Blood ABI |
| --- | ---: | ---: | ---: |
| 60 Hz motion | 55.309 / 147.903 | 97.809 / 322.342 | 334.324 / 3690.767 |
| 60 Hz idle | 3.504 / 41.168 | 10.269 / 43.014 | 249.727 / 1051.444 |
| 120 Hz motion | 66.313 / 4032.056 | 75.249 / 2291.732 | 537.008 / 6486.977 |
| 120 Hz idle | 2.337 / 19.035 | 11.638 / 80.648 | 256.139 / 1227.319 |

Direct Rust used less thread CPU than Blood through the C ABI in 24 of 24 paired motion trials at 60 Hz and 23 of 24 at 120 Hz. Median paired differences were 197.522 and 193.411 ns/update respectively. The very wide tails and the reversal of the Rust ABI ordering at 120 Hz make a precise overhead estimate unreliable. Both runtimes' 288 samples were checked independently against the summary statistics.

**Recommendation.** Keep the existing Rust spring. The port reproduced the tested motion and supplied no measured performance advantage to justify replacing the production implementation. The test does not measure battery energy, real display frames, rendering smoothness or the cost of a future batched implementation. Idle-call cost says nothing about how frequently an app schedules work at rest. Follow the [dedicated-device power protocol](../../docs/android-smoothness.md#dedicated-device-power-comparison) for an energy comparison.
