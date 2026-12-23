# Checking the website

Run these commands from the repository root. The Node checks cover the catalog against Kotlin sources, search, imports, related links and agent prompts.

```sh
node --test site/tests/*.test.mjs
```

## Compile all the examples

Use the [Android build environment](../../docs/development.md). The generator writes one Kotlin file per page to an ignored build directory, with the same imports the page displays. Each example runs inside a private composable. The wallpaper example uses the test app’s drawable resource. No phone is required.

```sh
LIQUID_SITE_EXAMPLES="$(node site/tests/compile-examples.mjs)"
export LIQUID_SITE_EXAMPLES
./scripts/liquiddroid -I site/tests/catalog.init.gradle :gallery:compileDebugAndroidTestKotlin
```

If a file fails to compile, its name identifies the page. Fix the example in [catalog.mjs](../catalog.mjs) or its imports in [explorer.mjs](../explorer.mjs) and regenerate. Keep the test harness free of component-specific workarounds.

## Exercise the site

Use Python Playwright with a local Chrome installation that supports H.264. Serve the site as described in the [site guide](../README.md). Then run the matrix in a separate terminal.

```sh
python3 -B site/tests/browser.py --base http://127.0.0.1:4397/
```

This runs an isolated browser profile, blocks off-site requests and stubs clipboard writes. It checks each theme, device and example at phone and laptop widths. Media requests must start only after the visitor chooses a recording. Use an HTTPS base URL for the post-deploy check. Headless route timings include request interception overhead.

## Record real Android components

Use a dedicated, unlocked test handset with a 1080 × 2340 portrait display and the same font scale, density and insets as the test setup. This opt-in instrumentation captures the display, including anything the system overlays. Keep notifications out of the recording and watch the run. Use only a device you are authorized to record. A normal test run records nothing.

The init script gives the debug build a separate `.uitest` application ID. The harness checks the package and focus before input. Set `ANDROID_SERIAL` explicitly and choose a fresh lowercase alphanumeric batch ID between 4 and 20 characters. Make sure the raw paths are unused. Here is one small batch.

```sh
: "${ANDROID_SERIAL:?Select a dedicated test device}"
./scripts/liquiddroid -I site/tests/film.init.gradle :gallery:assembleDebug :gallery:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/androidTest/debug/gallery-debug-androidTest.apk
batch="demo$(date +%s)"
adb -s "$ANDROID_SERIAL" shell am instrument -w \
  -e class dev.runedroid.gallery.ComponentFilmTest \
  -e liquidFilms dock,calendar -e liquidBatch "$batch" \
  dev.runedroid.gallery.uitest.test/androidx.test.runner.AndroidJUnitRunner
raw="$(mktemp -d)"
for id in dock calendar; do
  clip="/data/local/tmp/liquiddroid-$batch-$id.mp4"
  adb -s "$ANDROID_SERIAL" pull "$clip" "$raw/$id.mp4"
done
```

Review both raw takes privately. After confirming that no private information appeared, run the encoder with FFmpeg and FFprobe on the path.

```sh
python3 -B scripts/film-clips.py --source "$raw" --output "$raw-reviewed" dock calendar
```

It crops the status bar and edge handle, removes audio, holds short stills and checks the output format. Watch every encoded clip again for stray overlays, gestures, focus and readable text before intentionally replacing its corresponding file under `site/clips/`. Remove just the temporary device files and isolated packages created for this run after verifying the local copies. Keep raw takes outside Git.
