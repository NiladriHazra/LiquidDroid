# Daypack

Daypack is a small Compose packing list that opts in to Liquid Home. Edit the trip, pick rain or sunset gear, then open **View list** to check things off. The scene changes at sunset. The glass button samples that scene. Both styles edit the same draft.

| Liquid Home response | Daypack |
| --- | --- |
| Full style or this installation selected | LiquidDroid host, live backdrop, glass button and switches |
| Selected apps only, Daypack unselected | Android Material 3 controls |
| Absent, denied, unexpected provider or invalid response | The app's existing default, Material 3 here |

The [original starter](../android) and its Rune and visit-planner demos stay separate. This example makes no app the default launcher.

## What to look for

Open **Daypack** from the app library. The custom backpack adapts to the launcher mask. On Android 13 and newer it also supplies a monochrome layer for themed icons and Liquid Home’s Clear appearance. The active presentation appears beside the wordmark. Both full and selected Home settings can enable Liquid Glass. Daypack receives one Boolean, so it cannot identify which scope the user chose or read another app’s setting.

Turn on **Return after sunset**. The sky, shore and reflected light in the lake change together. On supported glass renderers the water is visible inside **View list**. Material keeps an opaque action over the same scene. **Expect rain** adds ripples and a jacket to the checklist. In glass mode, drag a thumb or activate the whole row with a tap, keyboard or accessibility action. The list shows packed progress. **Edit trip** returns to the draft. The weather illustration has no continuous animation.

## Build from this repository

Use JDK 21 and Android SDK 37.1. From the repository root, run the following once to download the [published Compose bundle](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.4.0), verify its pinned SHA-256 and extract only its vendor directory. This standalone consumer uses the repository Gradle wrapper with prebuilt libraries. It needs neither a source build nor Rust.

```sh
./examples/home-style/prepare.sh
./gradlew -p examples/home-style assembleDebug assembleDebugAndroidTest
```

Open `examples/home-style` as a standalone Gradle project or use the APKs under its `build/outputs/apk`. Target a dedicated Android 12+ arm64 test device. CI adds x86_64 to the debug build for its Compose-only checks. It does not exercise the arm64 Rune renderer.

## Opt in from a native Compose app

1. [Install the Compose library](../../docs/local-bundle.md) and use AndroidX `lifecycle-runtime-compose`. Add the [manifest](src/main/AndroidManifest.xml) declarations to your own launchable application. Put `<queries>` directly under `<manifest>` and the Boolean `<meta-data>` under `<application>`. No broad package visibility, launcher role or accessibility service is needed.
2. Copy [HomeStyle.kt](src/main/kotlin/dev/liquiddroid/daypack/HomeStyle.kt) into your package. Call `followHomeStyle(defaultGlass = false)` once above your navigation graph. Pass your app's own default. On each resume the helper resolves the provider, checks its owner and requests `isGlassEnabled` from `content://dev.liquiddroid.launcher.appearance` off the main thread. Both arguments are null. Only a Boolean `enabled` is accepted. The provider identifies your package. The call sends no form data or target package.
3. Choose real controls in your own code. [MainActivity.kt](src/main/kotlin/dev/liquiddroid/daypack/MainActivity.kt) keeps editable text and selection, toggles, checklist, navigation and scroll state above the style branch. Use your existing view models and saved state for a production app. This demo keeps a local draft for the current task only. Keep an active editor mounted while the surrounding controls change. Replacing the editor on focus loss can collapse an active text selection.

A cold start shows the app default until the first reply. A paused request cannot overwrite a newer one. There is no polling or background service. After changing scope in Liquid Home, return to the app to refresh. A reinstall may need a fresh selection. A launcher icon choice cannot repaint an unrelated app. Only participating apps that implement both paths can change their own controls.

## Verify on a disposable device

Start without Liquid Home. Install the two debug APKs on the named test device, open Daypack and confirm its foreground activity. Use the following command with that serial.

```sh
adb -s "${ANDROID_SERIAL:?Select the disposable test emulator}" shell am instrument -w \
  -e expectHome absent dev.liquiddroid.daypack.test/androidx.test.runner.AndroidJUnitRunner
```

Install a Liquid Home build with its appearance provider on the same emulator. Leave the system Home selection unchanged. Open Liquid Home directly and try the full style, then switch to selected apps only. Repeat the command with `-e class dev.liquiddroid.daypack.ConsumerTest` and replace `absent` with `full` for the full style, `selected` when Daypack is explicitly selected or `plain` when unselected. Check the actual installed package in each mode.

For a manual transition, type a name, enable **Expect rain**, open the list and check **Rain jacket**. Change the selection in Liquid Home and return to the same Daypack task. Check that the list, checked jacket and edited name survive. Use **Edit trip** to verify the draft.

The [consumer workflow](../../.github/workflows/daypack.yml) runs the real app without a launcher provider and then with Liquid Home's full and selected-only settings. On the disposable emulator a launcher instrumentation fixture switches from the full style to an empty selection, then selects this installation of Daypack and restores the default. The consumer cannot write to the provider. Controlled resume checks separately cover delayed replies, draft selection, navigation, checklist state and the change in the rendered button. The rendering checks draw the installed foreground and monochrome resources into Android’s [adaptive icon safe zone](https://developer.android.com/develop/ui/views/launch/icon_design_adaptive). They compare the same button before and after sunset using the mean absolute difference of 8-bit RGB channels in two interior strips, excluding its text, corners and rim. The opaque control is the baseline. The test also exercises repeated thumb drags, reversal and cancellation. No screenshots are exported. These checks do not measure battery use or visual parity with another platform.
