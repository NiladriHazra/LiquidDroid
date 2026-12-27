# Signing an Android gallery release

Releases use the app ID `dev.runedroid.gallery` and the arm64 ABI. The release build runs R8 and resource shrinking. It always uses the packaged artwork. Only `demo` and `debug` accept a local comparison wallpaper.

## Signing identity

Use the existing signing identity for updates. Restore the original private `.signing/gallery` directory on the signing machine if needed. Keep its two files together in a secure backup separate from the repository and release artifacts. The folder contains the keystore and its password. Never attach it to a release.

For a **new app identity only**, use `python3 scripts/sign-gallery.py --init-key`. It refuses to overwrite an existing identity. The script uses the JDK in `JAVA_HOME` and Android Build Tools 37.0.0 in `ANDROID_HOME`. A new key cannot install over the previous app. The local `demo` and `debug` variants use a different signing key.

## Build and verify

Start with the [build prerequisites](development.md#build-from-source). Increment `versionCode` for each update, and set the gallery version name to the release version. Use a clean checkout and the pinned submodule.

```sh
git submodule update --init --recursive
./scripts/liquiddroid --no-daemon :gallery:assembleRelease :liquid:assembleRelease
python3 scripts/export-compose.py
python3 scripts/sign-gallery.py
cp library/liquid/build/outputs/aar/liquid-release.aar build/deliverables/LiquidDroid-Liquid-arm64.aar
python3 scripts/check-android.py \
  --apk build/deliverables/LiquidDroid-Gallery-arm64.apk \
  --aar build/deliverables/LiquidDroid-Liquid-arm64.aar \
  --bundle build/deliverables/LiquidDroid-Compose-arm64.zip
```

The signing script aligns a temporary copy, signs it and verifies that the resulting certificate belongs to the local identity before replacing the deliverable. Compare its SHA-256 fingerprint against the previous release before uploading.

Install this exact APK on a dedicated test target and run the [device smoke test](../scripts/device-smoke.py). Check the launch screen, component search, press and release, light and dark modes, large text and rotation. Record [presentation intervals](../scripts/frame-benchmark/README.md) on a quiet device with screen recording off. Measure scene encoding separately.

Extract the starter ZIP into a fresh directory and run `./gradlew assembleDebug lintDebug` there. Use its launcher to check that changing the theme in Compose, opening the native screen and returning preserves state. Test the signed gallery with `python3 scripts/device-smoke.py --serial "$ANDROID_SERIAL" --browse --output build/gallery-smoke` on a dedicated device. Disable Show FPS before the timed runs.

## Chinese gallery

The [`zh-cn`](https://github.com/NiladriHazra/LiquidDroid/tree/zh-cn) branch holds the Simplified Chinese gallery. Merge the release commit into it, build and sign the gallery there with the same identity, and publish the APK as `LiquidDroid-Gallery-zh-CN-arm64.apk`. It has the same app ID as the English gallery, so installing one replaces the other.

## Distribute

Run `python3 -B scripts/verify-adoption.py --output build/adoption-check` in the LiquidDroid checkout. Choose a fresh output directory. This checks the preview, adapts an independent Material 3 project, confirms that a custom button stays intact and a second pass makes no edits, then builds and lints both apps.

After changing the pinned source transforms, a Kotlin cache from a previous source set can report duplicate symbols. Recompile the affected variant with `./scripts/liquiddroid :compose-source:glasmio-ui:compileReleaseKotlin --rerun` before repeating the export. Do the same for the debug task if affected.

Publish only the verified signed APK, the [local Maven bundle](local-bundle.md), the standalone AAR, documented evidence and checksums. Keep the third-party notices intact. The license for the library source does not replace the terms for bundled assets. Retain the matching R8 mapping privately for interpreting crash reports.

```sh
cd build/deliverables
shasum -a 256 LiquidDroid-Gallery-arm64.apk LiquidDroid-Gallery-zh-CN-arm64.apk LiquidDroid-Liquid-arm64.aar \
  LiquidDroid-Compose-arm64.zip LiquidDroid-Gallery.mp4 LiquidDroid-Verification-v0.4.0.zip > SHA256SUMS
shasum -a 256 -c SHA256SUMS
```

Use the archive name for the version being released. After uploading, compare the downloaded assets with the manifest and check that the tag resolves to the tested commit. For 0.1.0, run the [timing verifier](../scripts/verify-benchmarks.py) against the unpacked data and downloaded APK. Keep a release marked as a preview while platform checks remain incomplete.
