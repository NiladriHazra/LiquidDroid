# Liquid Home

Liquid Home is an Android 10+ launcher for the current user. It shows installed apps, a four-place dock, editable Home pages, a searchable App Library and an in-app Control Center. Open the app to preview it. Android asks for a separate choice before it becomes your default Home app.

## Build

Use JDK 21 and the Android SDK with Platform 37 (`platforms;android-37.0`), Build Tools 37.0.0 and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`, then run these commands from the repository root.

```sh
./launcher/gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
(cd launcher && python3 -B -m unittest -v test_verify_device)
```

On Windows, run `gradlew.bat -p launcher assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug`. The app is at `launcher/build/outputs/apk/debug/LiquidHome-debug.apk`. The test APK is at `launcher/build/outputs/apk/androidTest/debug/LiquidHome-debug-androidTest.apk`.

The standalone [Gradle build](settings.gradle.kts) uses the repository wrapper, packages the gallery’s [Lagoon photo](../library/glass/assets/lagoon.jpg) and compiles the [portable Rune backdrop](../library/portable/src/main/kotlin/dev/liquiddroid/portable/RuneBackdrop.kt) from source. A clean checkout contains the motion tables. Building the app needs no Rust installation, submodules, gallery build or local reports. Use `./scripts/liquiddroid` for the library and gallery. The [repository license](../LICENSE) applies.

## Preview and revert

Start an unlocked, disposable phone AVD. For the refractive shader use a hardware-accelerated API 33+ image. Replace the AVD name and port in this example with your own. Check the reported name and save the original Home resolver before installing.

```sh
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
emulator -avd LiquidHomeTest -port 5584 -read-only -no-snapshot -no-boot-anim &
export ANDROID_SERIAL=emulator-5584
adb -s "$ANDROID_SERIAL" wait-for-device
until [ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done
adb -s "$ANDROID_SERIAL" emu avd name
adb -s "$ANDROID_SERIAL" shell dumpsys user | grep RUNNING_UNLOCKED
adb -s "$ANDROID_SERIAL" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

After the original launcher responds, install and open Liquid Home.

```sh
adb -s "$ANDROID_SERIAL" install launcher/build/outputs/apk/debug/LiquidHome-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -W -n dev.liquiddroid.launcher/.HomeActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER
```

**Make default.** Hold Search above the dock or tap the gear in App Library. Choose **Set Liquid Home as default** and confirm in Android. Pressing Home closes panels and returns to page one.

**Restore the previous launcher.** Hold Search, tap **Change default Home app** and select your original launcher. You can also use **Android Settings → Apps → Default apps → Home app**. The following commands open that page and check the result after you choose.

```sh
adb -s "$ANDROID_SERIAL" shell am start -a android.settings.HOME_SETTINGS
adb -s "$ANDROID_SERIAL" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Revoke optional notification access in Settings if enabled. Uninstalling deletes the layout. On the disposable emulator, remove the test package first if you installed it.

```sh
adb -s "$ANDROID_SERIAL" uninstall dev.liquiddroid.launcher.test
adb -s "$ANDROID_SERIAL" uninstall dev.liquiddroid.launcher
adb -s "$ANDROID_SERIAL" emu kill
```

## Choose where to use glass

Hold **Search** or tap the gear in App Library. Under **Home settings → LiquidDroid style**, choose one of two modes.

- **Full launcher** is the default. Home, the dock, App Library, settings and Control Center use LiquidDroid surfaces. Choose Clear, Color glass, Tinted or Original color for app icons.
- **Selected apps only** applies the chosen glass pack to selected launcher icons. An existing Original color preference uses Clear in this mode. The surrounding controls use plain surfaces. Unselected apps keep Android’s drawable, native mask and colors. With no selection, all icons use Android artwork.

Tap **Choose apps** to search the current profile by name or package. **Follows Home** filters to apps that declare support for applying the preference to their own screens. **Selected** shows just the choices saved for this installation. Rows marked **Icon only** change on Home and in its app lists. Check an app to style all of its launcher activities together, including Home, dock, library and app menus. Tap again to remove glass. You can also hold an app and choose **Use glass icon** or **Use Android icon**. Changes save immediately. Switching modes remembers selections. **Reset app choices** asks for confirmation, clears the choices and restores Full launcher. It leaves the layout and other settings intact.

Liquid Home styles its own surfaces. Apps marked **Follows Home** can opt in to style their own screens. **Android settings**, **Display settings**, **Accessibility settings** and **App info** open Android’s own screens. Other apps and system UI retain their appearance. Android controls device-wide themes and the default Home role.

The picker lists launchable apps including system apps. It excludes synthetic App info entries, other profiles and services without icons. Android’s [LauncherApps](https://developer.android.com/reference/android/content/pm/LauncherApps#getActivityList(java.lang.String,%20android.os.UserHandle)) query is intersected with a [scoped launcher intent query](https://developer.android.com/training/package-visibility/declaring). [LauncherActivityInfo](https://developer.android.com/reference/android/content/pm/LauncherActivityInfo) supplies Android artwork and the first install time. Choices are stored locally by package and installation, separate from pinned activity positions. Updates keep the choice. A new app or a reinstalled package with a new installation time starts unselected. An uninstall callback clears that package’s choice. Temporarily unavailable apps are omitted from the picker until Android makes them available. The launcher sends no inventory or selection list. Supporting apps can check their own setting.

## Follow Home inside a participating app

Apps marked **Follows Home** can apply the preference themselves. Full launcher enables every supporting app, including when the icon finish is Original color. Selected apps only enables a supporting app when that installation is checked. The app controls its own rendering and fallback. Android still owns its system screens.

Add the provider query under the consumer’s manifest and the metadata inside its application element.

```xml
<queries>
    <provider android:authorities="dev.liquiddroid.launcher.appearance" />
</queries>
<application>
    <meta-data android:name="dev.liquiddroid.FOLLOW_HOME_STYLE" android:value="true" />
</application>
```

Read on an IO dispatcher when returning to the foreground. Keep the app’s own preference if the provider is missing or the result is unavailable. The call performs package checks and belongs outside composition and frame callbacks.

```kotlin
val enabled: Boolean? = try {
    val uri = Uri.parse("content://dev.liquiddroid.launcher.appearance")
    context.contentResolver.call(uri, "isGlassEnabled", null, null)
        ?.takeIf { it.containsKey("enabled") }?.getBoolean("enabled")
} catch (_: RuntimeException) {
    null
}
```

The only successful result is a bundle with one Boolean named `enabled`. An unauthorized request returns no value. Supply no package, arguments or extras. The [provider](src/main/kotlin/dev/liquiddroid/launcher/AppearanceProvider.kt) checks [Binder caller identity](https://developer.android.com/reference/android/os/Binder#getCallingUidOrThrow()), [verified package attribution](https://developer.android.com/reference/android/content/ContentProvider#getCallingPackage()), unique UID ownership, the current Android user, manifest opt-in and an ordinary exported launcher activity. Shared identities are ineligible. There is no selection query, write operation, or subscription. Reading the preference does not require changing the default Home app.

## Using Home

- **Find apps.** Swipe up or past the last page, or tap Search. Swipe down away from the upper right to focus search. Search by label or package name and press Enter for the first result. Larger catalogs have an alphabet index with accessibility actions. New apps appear in the library without moving pinned apps.
- **Arrange pages.** Hold a blank area or choose **Edit Home Screen** in settings. Drag an icon to a slot or the dock. Pause near an edge to turn the page. For tap placement, hold an app, select **Move to a position**, navigate to the page and tap a slot. Moving an existing shortcut onto another swaps them. Removing a shortcut leaves the app installed.
- **Choose a look.** Hold Search. Pair the Lagoon wallpaper or one of its color treatments with Crystal, Ocean, Iris or Ember glass. Choose Tray, Capsule or Floating for the dock. Floating leaves the four shortcuts on the wallpaper. Icon size, labels, intensity, clock and date are separate choices.
- **Pick an icon pack.** Clear uses monochrome art, adaptive foregrounds or desaturated icons. Color glass keeps the foreground colors. Tinted picks up the glass theme. Original color preserves the full artwork in Full launcher mode. All four built-in packs use the app’s own drawable. No external icon pack or app list is downloaded.
- **Accessibility.** Reduce motion and Reduce transparency are independent. System settings, contrast preferences and power saving can limit effects.
- **Open Control Center.** Pull down from the upper right inside Home, below the Android status bar. The App Library sliders button and Search accessibility actions also open it. Pull up on the header or handle, use Close or press Back to dismiss. In Edit, drag or tap two shortcuts to reorder, or use accessibility actions. Choose Tiles or Compact under Panel layout. Show Now Playing can hide the player. Sliders remain available. Brightness applies to the Home window until reset. Volume adjusts the media stream on supported devices. Other shortcuts open available system panels or apps.
- **Control music.** Use **Open music** without additional permissions. **Connect** explains the optional Android notification access needed for active media sessions. Tap the title to return to the player, expand the artwork, swipe for supported skips or scrub a seekable track. Live streams, unsupported actions and missing artwork depend on the player. Manage or revoke access through **Home settings → Now Playing access**.

### Notification shortcuts

In Control Center choose **Notifications**, or add it under **Edit → Add a control**. Search by app name or package to open Android’s notification settings for that app. Holding an app on Home also offers **Notification settings**. The panel uses the existing launcher catalog and works without notification access. Reading alerts and changing the system notification shade are outside Liquid Home’s scope.

## Privacy and platform limits

Android grants notification listeners broad access. Liquid Home observes active media sessions, requests no notification types on systems with filtering, and implements no notification processing. It stores no media history and fetches no external artwork. Layout and appearance stay in private app storage. The app requests normal audio adjustment permission. It has no network permission, overlay, accessibility service or privileged system settings write.

Android owns the Home role, Quick Settings, Recents, status bar and final app launch transitions. The launcher supplies icon bounds for supported transitions and springs its own Home scene around the tapped icon. Launch requests go to Android immediately. Reduced motion and untouched Android icons skip the launcher effect. The catalog uses current-user `LauncherApps` activities and a scoped launcher query. The interface is in English. Work profiles, private space, notification badges, folders and third-party widgets are outside this version.

## Glass and motion

The local Rune backdrop, wallpaper and glass reflections share the official Lagoon photo. Wallpaper variations apply color adjustments to that same image on the device. On accelerated Android 13+ canvases an AGSL lens samples the wallpaper beneath each surface. Touch and filtered gravity move its edge reflections. Refraction is limited to this wallpaper. Older renderers use gradients and rim lighting. Reduced transparency gives controls an opaque base.

Liquid Home reads saved preferences and registers system observers on worker threads. It prepares a shared lens off the UI thread and uses a gradient while preparing it. Media level reads run only while the panel is visible and resumed. A late response cannot replace a more recent slider gesture.

Control Center and touch highlights sample the [LiquidDroid spring](../library/glass/src/dynamics.rs). The [generator](tools/spring.rs) samples position and velocity for unit displacement and unit release speed. Cubic Hermite interpolation reconstructs both at frame time. The 61 rows take 976 bytes of raw floats. No JNI call or idle animation timer is needed. The spring carries velocity across a retarget, stops at visible limits and follows Android's animator scale. A cancelled drag returns to the previous destination without a fling. A second touch cannot complete an opening, dismissal or search gesture. Zero scale, reduced motion and power saving bypass it.

Use the repository Rust toolchain to check the generated files. After an intentional change to the spring, run `./launcher/tools/spring --write` and review both generated Kotlin files before rerunning the checks.

```sh
./launcher/tools/spring --check
```

The JVM suite checks direct Rust reference samples, interrupted transitions, 60/90/120 Hz frame clocks, dropped frames, scaling and idle callbacks. For an optional host comparison, run `LIQUID_HOME_BENCH=1 ./launcher/gradlew testDebugUnitTest --rerun` and inspect the MotionTest XML under `launcher/build/test-results/testDebugUnitTest/`. This measures position and velocity evaluation on the host. It does not measure Android rendering or battery use.

## Device tests

A manual run of the [Liquid Home workflow](../.github/workflows/launcher.yml) runs the device suite on a disposable Android 15 x86_64 emulator after the host checks. Pull requests run only the host checks and APK builds. No screenshots or APKs are uploaded by this workflow.

Build both APKs, then use a fresh, unlocked phone AVD in portrait with default fonts and several installed apps. These tests require Python 3 and ADB. Use the exact serial and AVD name from the preview steps.

```sh
python3 -B launcher/verify_device.py --serial emulator-5584 --avd LiquidHomeTest --install
python3 -B launcher/smoke.py --serial emulator-5584 --avd LiquidHomeTest
```

Before using `--install`, leave the original Home app in the foreground. The harness waits for a stable Home resolver and focus, and checks the Home role holder separately on Android 15+. It installs both debug packages, tests a silent Android media session, exercises playback, seek, session loss, gesture handling, native artwork, app selection and reset, and checks the original Home resolver. It never grants Home or notification access. Use `--controller-only` for a window-independent check. The optional `--capture` flag writes test screens to the app's private emulator cache. Keep screenshots and logs local.

For the optional cross-app check, use a fresh disposable AVD after the smoke suite. Keep the two debug packages installed. The test requires default styling, installs four isolated test packages, exercises both modes and reinstalls one fixture. It restores the default style, removes those fixtures and checks the original Home identity. Normal builds exclude the probe module.

```sh
./launcher/gradlew -PappearanceProbes :probe:assembleDebug
python3 -B launcher/verify_appearance.py --serial emulator-5584 --avd LiquidHomeTest
```

The smoke test covers editing, search, empty results and settings persistence through a restart. Foreground checks stop input if another window takes focus. Resolve system dialogs on the disposable device before retrying. Emulator tests cannot establish real-device fluidity, battery use or media compatibility across players.

## Official references

- Android [Home role and user consent](https://developer.android.com/reference/android/app/role/RoleManager), [Home intent](https://developer.android.com/reference/android/content/Intent#CATEGORY_HOME), [LauncherApps](https://developer.android.com/reference/android/content/pm/LauncherApps), [activity artwork](https://developer.android.com/reference/android/content/pm/LauncherActivityInfo) and [scoped visibility](https://developer.android.com/training/package-visibility/declaring) informed role selection, activity discovery and launching.
- Android [settings panels](https://developer.android.com/reference/android/provider/Settings.Panel), [settings actions](https://developer.android.com/reference/android/provider/Settings), [window brightness](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#screenBrightness), [media volume](https://developer.android.com/reference/android/media/AudioManager) and [accessible controls](https://developer.android.com/guide/topics/ui/accessibility/apps) define the supported controls and their boundaries.
- Apple's [Home Screen pages and Dock](https://support.apple.com/en-gb/guide/iphone/iphd2fc8ce30/26/ios/26), [icon appearance](https://support.apple.com/en-us/guide/iphone/iph385473442/ios), [App Library](https://support.apple.com/guide/iphone/find-and-use-your-apps-in-app-library-iph87abad19a/ios) and [Control Center](https://support.apple.com/en-gb/guide/iphone/iph59095ec58/ios) informed arrangement, search and editing.
- Apple's [materials](https://developer.apple.com/design/human-interface-guidelines/materials), [motion](https://developer.apple.com/design/human-interface-guidelines/motion) and [accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility) informed the distinction between controls and content, contrast and optional motion.

## Implementation references

- Android [gesture cancellation](https://developer.android.com/reference/android/view/MotionEvent#ACTION_CANCEL) and Apple's [Designing Fluid Interfaces](https://developer.apple.com/videos/play/wwdc2018/803/) informed gesture interruption and redirection.
- Apple's [iOS 26 Home Screen examples](https://www.apple.com/newsroom/2025/06/apple-elevates-the-iphone-experience-with-ios-26/), [Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/), [app icon appearances](https://developer.apple.com/videos/play/wwdc2025/220/) and [Icon Composer](https://developer.apple.com/videos/play/wwdc2025/361/) helped set icon pitch, dock width, neutral highlights and touch response. [Motion preferences](https://support.apple.com/guide/iphone/stop-or-reduce-onscreen-motion-iph0b691d3ed/ios) and [display accessibility](https://support.apple.com/en-us/111773) informed the two independent reduction controls.
- Android [AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl), [animator status](https://developer.android.com/reference/android/animation/ValueAnimator#areAnimatorsEnabled()), [window blur](https://developer.android.com/reference/android/view/WindowManager#isCrossWindowBlurEnabled()) and [ActivityOptions](https://developer.android.com/reference/android/app/ActivityOptions) define the accelerated and fallback paths. The launcher supplies icon bounds and requests scale-up. Android controls the final animation.
- Android [MediaSessionManager](https://developer.android.com/reference/android/media/session/MediaSessionManager), [MediaController](https://developer.android.com/reference/android/media/session/MediaController), [PlaybackState](https://developer.android.com/reference/android/media/session/PlaybackState) and [NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService) define active session access, callbacks, playback clocks and transport capabilities.
- Local LiquidDroid [lens math](../library/glass/src/lens.wgsl), [system transparency](../library/liquid/src/main/kotlin/dev/liquiddroid/liquid/SystemTransparency.kt) and Glasmio's NativeControlLensOptics in the pinned Compose checkout informed the circular edge rolloff, optical separation and preference handling.
- The [Expressive Launcher revision](https://github.com/kotlalipopus/expressive-launcher/tree/e02d86a/app/src/main/java/com/example/expressivelauncher) was studied for its LiquidGlass, Glass, Motion, SheetDrag, GridLogic, FolderGrid, Widgets, WidgetHolder and AppDrawer implementations. The relevant ideas here are a cheap flat lens interior, gesture ownership, stable lifecycle cleanup and animated placement. The launcher keeps sparse fixed slots and built-in clock and date views.
- [AOSP Launcher3](https://android.googlesource.com/platform/packages/apps/Launcher3/+/refs/heads/main/src/com/android/launcher3/Workspace.java), [Lawnchair](https://github.com/LawnchairLauncher/lawnchair/blob/15-dev/src/com/android/launcher3/Workspace.java) and [Neo Launcher](https://github.com/NeoApplications/Neo-Launcher/blob/main/src/com/android/launcher3/Workspace.java) were compared for drag targets, delayed reordering, cancellation and paging. This implementation uses its own page dwell, root-level gesture, explicit slot swaps and alternate tap placement.
