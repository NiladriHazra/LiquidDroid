# Android component examples

[The catalog](catalog.mjs) holds Kotlin examples, parameter notes and library source paths. [The explorer](explorer.mjs) provides search, imports and prompts for coding agents. Component IDs match the [Android viewer](../android-viewer/README.md) and the preview app’s deep links.

Run commands from the repository root. The Node checks use only built-in modules. The Gradle commands use the [Android development environment](../../docs/development.md).

## Find an example

```sh
node --input-type=module -e "import { findComponents, agentPrompt } from './tools/components/explorer.mjs'; console.log(agentPrompt(findComponents('calendar')[0]))"
```

## Check the catalog

```sh
node --test tools/components/tests/*.test.mjs
./scripts/liquiddroid :preview:testDebugUnitTest
LIQUID_COMPONENT_EXAMPLES="$(node tools/components/tests/compile-examples.mjs)"
export LIQUID_COMPONENT_EXAMPLES
./scripts/liquiddroid -I tools/components/tests/catalog.init.gradle :gallery:compileDebugAndroidTestKotlin
```

The generator writes a separate Kotlin file per example under `gallery/build/component-tests/`. Each file has its own imports and private composable. Fix compilation errors in the catalog or explorer and regenerate. These checks require no device.

## Record components on Android

Use a dedicated, authorized 1080 × 2340 portrait test phone. Unlock it, silence notifications and set `ANDROID_SERIAL` to its serial. The opt-in recorder captures the entire display, including overlays. Watch the run. The init script isolates the debug gallery under the `.uitest` application ID.

```sh
: "${ANDROID_SERIAL:?Select a dedicated test phone}"
./scripts/liquiddroid -I tools/components/tests/film.init.gradle :gallery:assembleDebug :gallery:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/debug/gallery-debug.apk
adb -s "$ANDROID_SERIAL" install -r gallery/build/outputs/apk/androidTest/debug/gallery-debug-androidTest.apk
batch="demo$(date +%s)"
adb -s "$ANDROID_SERIAL" shell am instrument -w \
  -e class dev.runedroid.gallery.ComponentFilmTest \
  -e liquidFilms dock,calendar -e liquidBatch "$batch" \
  dev.runedroid.gallery.uitest.test/androidx.test.runner.AndroidJUnitRunner
raw="$(mktemp -d)"
for id in dock calendar; do
  adb -s "$ANDROID_SERIAL" pull "/data/local/tmp/liquiddroid-$batch-$id.mp4" "$raw/$id.mp4"
done
```

Use a fresh batch ID of 4–20 lowercase letters or digits. Review both takes privately for system overlays and personal information. With FFmpeg and FFprobe installed, encode the reviewed clips into a separate directory.

```sh
python3 -B scripts/film-clips.py --source "$raw" --output "$raw-reviewed" dock calendar
```

Check the encoded files again for overlays, focus and gestures. Keep recordings outside Git. After verifying the copies, remove only this batch’s temporary device files and any isolated packages installed for this run.
