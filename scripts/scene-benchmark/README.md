# Android scene encoding benchmark

This opt-in probe compares the Kotlin builder in the working tree with a compatible Git revision. It runs the same nine-control mixer on one Android Runtime thread. There is no window, GPU work or gesture dispatch. Results describe the cost of rebuilding a controlled scene.

Use JDK 21, the Android SDK, Python 3 and a checkout with Git history. The default baseline is the revision immediately before the packet writer changed. Pass `--base <commit>` to compare another compatible version.

```sh
python3 scripts/scene-benchmark/measure.py
python3 scripts/scene-benchmark/measure.py --serial "$ANDROID_SERIAL" --skip-build
```

You can also use `--serial` alone to build and run in one step. Set it to the intended Android test device. The probe copies one temporary APK to the selected device, runs the code with Android's `app_process` and removes that file. It doesn't install an app. Only use trusted source revisions.

The build puts each encoder in a separate package under the module's ignored build directory. It first checks byte equality at all 257 slider positions. Each batch builds 2,056 scenes. The order alternates in blocks of four, with the baseline at both ends and the current code in the middle. Six warmup blocks precede six measured blocks.

The report uses the median of 12 batch averages for each encoder. Thread CPU uses `Debug.threadCpuTimeNanos()`. Allocation uses the process-wide ART counter, so small amounts of runtime activity can be included. Retain the raw data from `build/batches.csv` and repeat on physical devices before drawing conclusions about a target phone.
