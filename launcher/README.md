# Liquid Home

Liquid Home is an Android launcher for the current user. It shows installed apps, a four-place dock, editable Home pages, a searchable App Library and an in-app Control Center. Open the app to preview it. Android asks for a separate choice before it becomes your default Home app.

## Build

Use JDK 21, Platform Tools, Android SDK Platform 37.1 (`platforms;android-37.1`) and Build Tools 37.0.0. Set `JAVA_HOME` and `ANDROID_HOME`. Run these commands from the repository root.

```sh
./launcher/prepare.sh
./launcher/gradlew -PliquidHome assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
(cd launcher && python3 -B -m unittest -v test_verify_device)
```

The Android 12+ build uses the [LiquidDroid Compose v0.4.0 release](https://github.com/NiladriHazra/LiquidDroid/releases/tag/v0.4.0). Run preparation once. It checks the SHA-256 digest before extracting the packaged Maven repository, licenses and notices into the ignored `launcher/vendor` directory. A prepared checkout uses the gallery controls by default, including in Android Studio. The explicit `-PliquidHome` flag also requires the bundle and fails early if it is missing.

On Windows, prepare in a POSIX shell and run `gradlew.bat -p launcher -PliquidHome assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug`. The app is at `launcher/build/outputs/apk/debug/LiquidHome-debug.apk`. The instrumentation APK is at `launcher/build/outputs/apk/androidTest/debug/LiquidHome-debug-androidTest.apk`.

For Android 10–11, install SDK Platform 37.0 and use `-PliquidHome=false` to select the compatibility build. A checkout without the bundle or the flag also selects that build. Check the APK version before testing. Version `1.1` uses LiquidDroid Compose and `1.1-compat` uses the Android fallback.

The standalone [Gradle build](settings.gradle.kts) uses the repository wrapper, packages the two official [Pearl wallpapers](../gallery/art) and [Lagoon photo](../library/glass/assets/lagoon.jpg) and compiles the [portable Rune backdrop](../library/portable/src/main/kotlin/dev/liquiddroid/portable/RuneBackdrop.kt) from source. A clean checkout contains the motion tables. Building the app needs no Rust installation, submodules, gallery build or local reports. Use `./scripts/liquiddroid` for the library and gallery. The [repository license](../LICENSE) applies.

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

**Make default.** Tap the gear beside Search above the dock. Choose **Set Liquid Home as default** and confirm in Android. Pressing Home closes panels and returns to page one.

**Restore the previous launcher.** Tap the gear, tap **Change default Home app** and select your original launcher. You can also use **Android Settings → Apps → Default apps → Home app**. The following commands open that page and check the result after you choose.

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

Tap the gear above the dock, hold **Search** or tap the gear in App Library. Under **Home settings → LiquidDroid style**, choose one of two modes.

- **Full launcher** is the default. Home, the dock, App Library, settings and Control Center use LiquidDroid surfaces. Choose Clear, Color glass, Tinted or Original color for app icons.
- **Selected apps only** applies the chosen glass finish to selected launcher icons. An existing Original color preference uses Clear in this mode. The surrounding controls start plain. Under **Glass panels**, enable the dock, App Library or Control Center independently. Unselected apps keep Android’s drawable, native mask and colors. With no selection, all icons use Android artwork.

Tap **Choose apps** to search the current profile by name or package. **Follows Home** filters to apps that declare support for applying the preference to their own screens. **Selected** shows just the choices saved for this installation. Rows marked **Icon only** change on Home and in its app lists. Check an app to style all of its launcher activities together, including Home, dock, library and app menus. Tap again to remove glass. You can also hold an app and choose **Use glass icon** or **Use Android icon**. Changes save immediately. Switching modes remembers selections. **Reset app choices** asks for confirmation, clears the choices and restores Full launcher. It leaves the layout and other settings intact.

Liquid Home styles its own surfaces. Apps marked **Follows Home** can opt in to style their own screens. **Android settings**, **Display settings**, **Accessibility settings** and **App info** open Android’s own screens. Other apps and system UI retain their appearance. Android controls device-wide themes and the default Home role.

The picker lists launchable apps including system apps. It excludes synthetic App info entries, other profiles and services without icons. Android’s [LauncherApps](https://developer.android.com/reference/android/content/pm/LauncherApps#getActivityList(java.lang.String,%20android.os.UserHandle)) query is intersected with a [scoped launcher intent query](https://developer.android.com/training/package-visibility/declaring). [LauncherActivityInfo](https://developer.android.com/reference/android/content/pm/LauncherActivityInfo) supplies Android artwork and the first install time. Choices are stored locally by package and installation, separate from pinned activity positions. Updates keep the choice. A new app or a reinstalled package with a new installation time starts unselected. An uninstall callback clears that package’s choice. Temporarily unavailable apps are omitted from the picker until Android makes them available. The launcher sends no inventory or selection list. Supporting apps can check their own setting.

### Change one icon

Hold an app on Home or in App Library, then choose **Edit icon**. The large preview uses that app's installed artwork and the current wallpaper. Choose **Android** for the badged system icon, **Original** for full color, or a glass finish. **Default** follows the current global choice. **Cancel** discards the preview. **Done** saves the choice for the current installation, including other Home shortcuts to the same app. In selected mode the editor tells you before adding an app to the chosen set. A confirmed uninstall clears the override.

### Edit the Home lock preview

Open **Home settings → Lock preview**. Tap the time for four clock faces, size, weight and color. Use the controls beside **Time** to change position and depth. Tap the date, widgets, shortcuts, alert count or wallpaper to edit each directly. **Looks** applies a starting design and keeps your widgets, shortcuts and privacy choices. **Preview** opens the interactive scene. Swipe up or choose **Edit** to return. **Undo** reverses the last change, **Cancel** discards the draft and **Done** saves it.

**Wallpaper → Choose a photo** opens the Android image picker. Home decodes just the selected picture and keeps a private JPEG of up to 2304 px on the long side, without location metadata or a persistent provider grant. You can remove it by saving a different background. Missing images fall back to Midnight. The three drawn wallpapers Tide, Orbit and Silk use the same original curves at thumbnail and wallpaper sizes. The four clock families are Urbanist, Fraunces, Barlow Condensed and Oxanium. [Source and OFL notices](src/main/assets/licenses/lock-type.txt) ship with the app. Localized digits can use the Android fallback.

For Pearl, Midnight and Lagoon the first frame uses a 162 px wide WebP of the chosen wallpaper until the full image is ready. The three files in `src/main/res/drawable-nodpi/lock_*.webp` are resized copies of the gallery’s `rune_pearl_light.png` (Pearl), `rune_pearl_dark.png` (Midnight) and `library/glass/assets/lagoon.jpg` (Lagoon). They retain the original terms. Regenerate each with `ffmpeg -i SOURCE -map_metadata -1 -vf scale=162:-2:flags=lanczos -frames:v 1 -c:v libwebp -quality 91 OUTPUT.webp`. Pearl and Midnight can pass the wallpaper fold over the time. Increased contrast and reduced transparency keep the digits whole.

**Show after unlock** is off by default. When enabled on the default Home app, the scene can appear when Android returns to Home after unlocking. It never covers keyguard and offers no authentication. **Show notification count** displays an example in the editor. After unlock it requires separate Alerts access and shows only the count. The battery and next alarm come from Android when available. If the percentage is missing, Home checks Android’s last battery update, charging state and Battery Saver. Tap a readout in Preview or after unlock to open the corresponding Android settings or alarm app.

**Options → Charging clock** is separately opt-in. On returning to the default Home after unlock in landscape while charging, it shows the time, battery and next alarm. It leaves Android’s screen timeout and keyguard in charge. **Preview charging clock** works without opting in. Return with **Home**, the Home gesture, Back or a swipe up. Leaving the cable connected does not reopen a dismissed clock. A new wake is required.

**Options → Preview wallpaper in Android** first shows the image alone. **Open Android preview** shares a temporary, read-only JPEG with a system wallpaper cropper when available. Android controls final crop, screen choices and confirmation. Changes made there survive **Cancel** in Home. If unavailable, use **Android wallpaper settings** or **Android security**. Home cannot change Android’s clock, shortcuts or authentication.

Under **Android shortcuts**, **Choose keyboard** opens the system input method picker and **Keyboard settings** opens Android settings. Home cannot force a selection or read another app's input.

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

## Plan Home

Tap the gear above the dock, then the pencil in **Home settings**. Tap a preset to review it, or type one or more actions and tap **Preview plan**. **Options** lists the available commands. **View Home** and **View Control Center** open a read-only preview of the proposed layout with your own shortcuts. Switch views, then tap **Back to plan** to edit or apply it. The preview blocks app launches and changes to device controls. The planner recognizes a fixed local vocabulary and never sends the request or app list off the phone.

| Try | Result |
| --- | --- |
| `minimal, midnight, digital clock` | Text list, dark Pearl, digital clock, floating dock and compact controls |
| `vivid, pearl, depth clock` | Color glass, light Pearl, layered Home clock and capsule dock |
| `page dots, hide labels` | Keep the page control next to Search on multi-page layouts and hide app names |
| `controls only, compact controls` | Clear the app selection and apply glass to Control Center alone |
| `only Calendar + Files` | Replace the selection with those apps, if their names match exactly |
| `classic, crystal, show player` | Restore the grid, neutral glass, tray and media panel |

Combine actions with commas. Other actions include **Ocean**, **Iris**, **Ember**, **no clock**, **hide labels**, **show labels**, **large controls**, **hide player**, **search pill** and **full launcher**. Use a package name when an app label is ambiguous. The preview distinguishes **Icon only** from **Icon and app**. Unrecognized or contradictory requests apply nothing. An app or preference refresh can invalidate a pending preview. Applying a plan returns directly to Home. **Undo plan** restores the previous look while it is still the last applied plan in this Home session. Entering Edit from a text list reveals the grid for exact placement. Both presentations share the same shortcuts.

## Installed icon packs

Choose **Home settings → Icon pack → Icon source**. Pick a trusted installed pack or return to **App icons**. Preview the first icons above the settings list. Select **Color glass** to keep a pack's colors, or **Original color** in Full launcher to show complete artwork. Only selected icons use the pack in Selected apps only.

Discovery uses scoped ADW, Lawnchair and Nova intent queries in the current Android profile. The reader uses [package resources](https://developer.android.com/reference/android/content/pm/PackageManager#getResourcesForApplication(java.lang.String)) and compiled `res/xml/appfilter.xml` mappings for exact launcher activities. It accepts local PNG or WebP resources up to 1 MiB and 1024 by 1024 pixels. It bounds XML size, nesting and event count. Missing mappings, invalid data, vector drawables, dynamic calendars and asset-only maps fall back to the app icon. A matching map entry does not guarantee a supported image. Liquid Home neither starts the pack nor executes its code. Reinstalling a pack requires selecting it again.

## Using Home

- **Find apps.** Swipe up or past the last page, or tap Search. Swipe down away from the upper right to focus search. Search by label or package name. An exact name ranks first. You can leave out spaces, hyphens and Latin accents. Press Enter with a nonempty query for the first result. Larger catalogs have an alphabet index with accessibility actions. New apps appear in the library without moving pinned apps.
- **Arrange pages.** Hold a blank area or choose **Edit Home Screen** in settings. The icons move briefly, then settle with edit badges still visible. Moving an app or changing pages brings the motion back. Reduce motion disables the effect. Drag an icon to a slot or the dock. Pause near an edge to turn the page. For tap placement, hold an app, select **Move to a position**, navigate to the page and tap a slot. Moving an existing shortcut onto another swaps them. Removing a shortcut leaves the app installed.
- **Make a folder.** Hold an app, choose **Create folder** and tap another app or a folder with room. A folder holds up to four apps. Tap to open its members or choose **Remove folder** to put them back in free Home slots. Moving the folder keeps its apps together. Pinning an individual member from the library moves it out of the folder.
- **Choose a look.** Tap the gear and open **Icons and dock** for size, finish, glass intensity, labels and the Crystal, Ocean, Iris and Ember themes. Tray and Capsule apply glass behind favorites. Floating leaves the shortcuts directly on the wallpaper. A live preview stays above the list on taller screens.
- **Choose a wallpaper.** **Wallpaper and clock** includes Pearl, Midnight and the existing photo treatments. New installs start on Pearl. Earlier choices remain saved. With two or more Home pages, the gallery page control appears as you swipe. Enable **Keep page dots visible** to keep it beside Search and drag between pages.
- **Pick an icon finish.** Color glass preserves foreground colors. Clear uses monochrome artwork, adaptive foregrounds or desaturated icons. Tinted uses the theme color. Tap the color well under Tinted to customize it or sample the current Home artwork. Opacity blends the chosen ink with white. **Use theme color** clears the override. Original color preserves the full app artwork in Full launcher mode. Other apps keep their Android artwork in Selected apps only mode.
- **Accessibility.** In **Motion and access**, adjust Reduce motion and Reduce transparency independently. Android settings, contrast preferences and Battery Saver can limit effects. Long groups of choices use a checked menu when the labels would be clipped. Large text gets a separate toolbar title line.
- **Open Control Center.** Pull down from the upper right inside Home, below the Android status bar. You can also use the controls button beside Search, the App Library toolbar or the Search accessibility actions. Pull up on the header or handle, use Close or press Back to dismiss. In Edit, drag or tap two shortcuts to reorder, or use accessibility actions. Choose Tiles or Compact under Panel layout. Show Now Playing can hide the player. Sliders remain available. Brightness applies to the Home window until reset. Volume adjusts the media stream on supported devices. Other shortcuts open available system panels or apps.
- **Control music.** Use **Open music** without additional permissions. **Connect** explains the optional Android notification access needed for active media sessions. Tap the title to return to the player, expand the artwork, swipe for supported skips or scrub a seekable track. Live streams, unsupported actions and missing artwork depend on the player. Manage or revoke access through **Home settings → Now Playing access**.

### Clock, wallpaper and system shortcuts

Open **Wallpaper and clock**. Choose Classic for the analog clock and calendar, Digital for a large readout, or Depth to layer the Pearl or Midnight fold over the clock on Home. Other wallpapers use a plain digital clock in Depth mode. The date and clock open Android calendar and alarm apps. Reduce transparency makes the digits solid. **Preview Pearl in Android** and **Preview Midnight in Android** offer one original image through a temporary read-only URI to Android’s [wallpaper picker](https://developer.android.com/reference/android/app/WallpaperManager#getCropAndSetWallpaperIntent(android.net.Uri)). Confirm or cancel in Android. Some phones only expose the generic wallpaper settings. The system decides whether it offers a lock screen destination and draws its own secure clock. Changing the Home preset never changes the system wallpaper.

Add **Files**, **Photos** or **Wallpaper** under **Control Center → Edit**. These route to installed apps through standard Android intents. Devices without a matching app show an unavailable message. Liquid Home never asks for file or photo access.

### Activities on Home

Open **Home settings → Alerts and activities**. Turn on **Show ongoing activities** and connect **Liquid Home · Alerts** to see eligible timers, progress, navigation and calls. For music, enable **Show Now Playing on Home** and grant **Liquid Home · Now Playing**. Both switches start off. With no live source the space returns to the app grid.

Tap a capsule to open its app or expand an event without an open action. Hold or pull down for details. Swipe across events or use **Next activity**. Swipe up, use **Collapse activity** or press Back to return. A keyboard can expand with Down and change compact activities with Left or Right. Escape closes the details. Collapsing the card leaves the source running. On short screens scroll the expanded card and use its collapse button.

Home reads standard fields from up to eight eligible ongoing notifications and up to four active media sessions. A chronometer uses the time an app supplies. Unknown progress stays indeterminate. Home neither parses app text for timers nor reproduces custom notification layouts. A paused player remains available briefly after playing. Secret notifications, summaries, other profiles, expired countdowns and completed progress are omitted. Coverage depends on what each app publishes. Another app’s content appears only in unlocked Home. Home never reposts it to Android.

### Start a Home countdown

Go to **Home settings → Alerts and activities → Home countdown**. Choose 1, 5, 15 or 25 minutes. **Start countdown** shows the remaining time on unlocked Home without either listener or notification permission. Tap the countdown to expand it and choose **Stop countdown** to finish early. The timer uses elapsed time, survives reopening Home during the same boot when Android supplies a boot count and stops on reboot. It runs silently and cannot serve as a wake-up alarm.

**Show outside Home** is off each time you open the countdown editor. Turning it on can prompt for Android’s permission to post notifications on Android 13 and later. Starting that countdown posts one private ongoing notification with a system chronometer and timeout. On Android 16 and later the app also requests [Live Update](https://developer.android.com/develop/ui/views/notifications/live-update) promotion if allowed. Android controls the status chip, notification shade and lock-screen visibility. Use **Android Live Updates** where available or Android’s app notification settings to change access. Home keeps counting if posting fails or you remove the notification. It does not post a replacement. Only the launcher’s own countdown uses this path.

### Alerts and notification settings

**Home settings → Alerts and activities** controls compact rows and a local **Selected apps only** filter shared by alerts, activities and the player. An empty selection hides all alerts, including counts. Choose from current-profile launchable apps. Reinstalling an app requires selecting it again. This changes what Home shows, while Android still grants broad listener access.

Pull from the upper right *inside Home* or use the controls button, then choose **Notifications**. With access off you can still search apps and open per-app Android settings. To view alerts, tap **Connect Alerts → Open Android settings**, select **Liquid Home · Alerts** and confirm the Android warning. If Android restricts listener access or you decline, use the system shade. This grant is separate from **Liquid Home · Now Playing** and from permission to post notifications.

The unlocked, foreground panel shows up to 40 recent current-user alerts, omitting secret entries and group summaries. Android can also redact sensitive content. **Dismiss** asks Android to cancel a clearable, non-ongoing alert. On Android 10 and 11 use the system shade to open or reply to alerts.

On Android 12 and later, **Open** sends the posting app’s activity intent if available. **Reply** appears for a single supported free-form reply action belonging to the posting app. Home sends the draft to that action only when you tap **Send**. It never saves drafts. All three actions recheck the live notification, app selection, access, foreground focus and keyguard. Use the system shade for protected actions or unsupported replies. Choose **Manage alert access** or Android’s **Special app access → Notification access** to revoke access. Device wording varies.

## Privacy and platform limits

Android grants notification listeners broad access. The media listener requests no notification types where filtering is supported. The separate alerts listener invalidates the visible list on changes, retains no history and reads active rows for the open panel, an enabled count after unlock or opted-in activities. Home clears its list when paused, locked or disconnected and protects that window from capture. Android owns sleep, wake, authentication and the secure lock screen. Home never requests keyguard dismissal or draws over it. On returning from sleep it closes controls and gently reveals Home after unlock unless motion is reduced. It stores no media history and fetches no external artwork. Layout and appearance stay in private app storage. The app requests normal audio adjustment permission. It has no network permission, overlay, accessibility service or privileged system settings write.

Android owns the Home role, Quick Settings, Recents, status bar and final app launch transitions. The launcher supplies icon bounds for supported transitions and springs its own Home scene around the tapped icon. Launch requests go to Android immediately. Reduced motion and untouched Android icons skip the launcher effect. The catalog uses current-user `LauncherApps` activities and a scoped launcher query. The interface is in English. Work profiles, private space, notification badges and third-party widgets are outside this version.

## Glass and motion

Home uses the same [wallpaper layer as the gallery](../gallery/src/main/kotlin/dev/runedroid/gallery/Showcase.kt). [LiquidWallpaperLayer](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidWallpaperHost.kt) records the current wallpaper once for moving glass, leaving icons and text outside the recording. The [component bindings](src/glass/kotlin/dev/liquiddroid/launcher/Components.kt) and [navigation bindings](src/glass/kotlin/dev/liquiddroid/launcher/Navigation.kt) live in the launcher. Pearl and Midnight keep their original colors. Home uses a centered crop and downsamples on small displays or low-memory devices. Label contrast comes from the local wallpaper behind the text. Captions on Control Center also account for its dimming layer. The controls themselves use their library foregrounds. The settings list uses the gallery’s uniform grouped background. Its live preview samples the selected artwork separately. Once settings covers Home, the grid and clock leave composition. Home retains the current page and scroll position and warms the icons needed on return. Opening a plan preview still renders its proposed page.

| Home interaction | Gallery and library source |
| --- | --- |
| Home, dock, icon contact and Control Center tiles | [LiquidPane and GlassSurface](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidGlass.kt) and the Clear recipe. The tray holds draggable installed activities. [LiquidDock](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidDock.kt) requires a selected navigation tab. |
| Brightness, volume, progress, app selection and toggles | [ControlExamples](../gallery/src/main/kotlin/dev/runedroid/gallery/components/ControlExamples.kt) with LiquidSlider, LiquidVolumeSlider, LiquidSegments, LiquidSwitch and GlasmioProgressView |
| Now Playing actions and scrubbing | [FadePlaybackActions](../gallery/src/main/kotlin/dev/runedroid/gallery/components/FadePlaybackActions.kt) supplies the layout with a prominent Play or Pause button, a compact symbol at large text sizes or narrow widths, and two 48 dp transport buttons. LiquidSlider previews the elapsed time while dragging. Only a released drag sends a seek. Cancellation restores the session time. |
| Home pages and navigation | [Navigation](../gallery/src/main/kotlin/dev/runedroid/gallery/components/Navigation.kt), [LiquidToolbar](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidToolbar.kt), GlasmioPageControl and GlasmioSearchBar |
| Settings, app sheets, reset and access prompts | [LiquidListPage](../library/compose/src/main/kotlin/dev/liquiddroid/compose/LiquidScaffold.kt), [PresentationExamples](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PresentationExamples.kt), LiquidMenu, LiquidSheet and LiquidAlert |
| Tinted icon customization | [PickerExamples](../gallery/src/main/kotlin/dev/runedroid/gallery/components/PickerExamples.kt), GlasmioColorWell and LiquidColorPicker. The eyedropper receives the in-memory Home wallpaper. |

Crystal adds no theme tint. Home uses adaptive artwork from the current Android profile and the library's continuous rounded shape. Touch feedback follows the pressed icon. Reduced transparency gives controls an opaque alternative. The Android 10 compatibility build retains a separate portable renderer. It does not provide the gallery color picker.

Preferences, app discovery and bitmap work run off the main thread. Gravity filtering runs on a sensor thread and slows from about 30 to 8 Hz after 1.2 seconds of stable readings. The listener pauses when Home loses its resumed lifecycle, when panels cover the icons or when motion or transparency is reduced. Media level reads run while the controls are visible and resumed. A late response cannot replace a newer slider gesture.

Control Center and touch highlights sample the [LiquidDroid spring](../library/glass/src/dynamics.rs). The [generator](tools/spring.rs) samples position and velocity for unit displacement and unit release speed. Cubic Hermite interpolation reconstructs both at frame time. The 61 rows take 976 bytes of raw floats. No JNI call or idle animation timer is needed. The spring carries velocity across a retarget, stops at visible limits and follows Android's animator scale. A cancelled drag returns to the previous destination without a fling. A second touch cannot complete an opening, dismissal or search gesture. Zero scale, reduced motion and power saving bypass it.

Use the repository Rust toolchain to check the generated files. After an intentional change to the spring, run `./launcher/tools/spring --write` and review both generated Kotlin files before rerunning the checks.

```sh
./launcher/tools/spring --check
```

The JVM suite checks direct Rust reference samples, interrupted transitions, 60/90/120 Hz frame clocks, dropped frames, scaling and idle callbacks. For an optional host comparison, run `LIQUID_HOME_BENCH=1 ./launcher/gradlew testDebugUnitTest --rerun` and inspect the MotionTest XML under `launcher/build/test-results/testDebugUnitTest/`. This measures position and velocity evaluation on the host. It does not measure Android rendering or battery use.

### Offline planner and settings motion

The [Blood profile generator](tools/plans/blood/lib.blood) creates twelve combinations of layout and glass theme. The settings transition samples a [Rune spring](tools/plans/morph.rs) from the revision locked in LiquidDroid. Checked-in data keeps Android builds independent of both host compilers. The UI, permissions and lifecycle remain native Android and Compose. The app loads no compiler or downloaded model.

For changes to either generator, set `BLOOD` to the absolute path of Blood 0.0.25 on Linux x86_64 and `RUNE` to the absolute path of an anomalyco/rune checkout at `0d3b016b85bc78ebecd6634d0bed019a9b364b83`. Run `launcher/tools/plans/check --write` with the repository Rust toolchain. CI runs the same check without writing and verifies the compiler download by SHA-256.

## Device tests

A manual run of the [Liquid Home workflow](../.github/workflows/launcher.yml) runs the device suite on a disposable Android 15 x86_64 emulator after the host checks. Select the stress option to run the same APK on a second fresh AVD for frame timing, drawn pixels and CPU samples. Pull requests run only the host checks and APK builds. Only successful manual runs retain the tested debug APK for one day. Its ephemeral key may differ between runs. The workflow checks package identity, signature and wallpaper assets and prints SHA-256. No screenshots, keys, private settings or test packages are uploaded.

Build both APKs, then use a fresh, unlocked phone AVD in portrait with default fonts and several installed apps. These tests require Python 3 and ADB. Use the exact serial and AVD name from the preview steps.

```sh
python3 -B launcher/verify_device.py --serial emulator-5584 --avd LiquidHomeTest --install --gallery
python3 -B launcher/smoke.py --serial emulator-5584 --avd LiquidHomeTest
```

The `--gallery` option requires the Compose build. [GalleryTest](src/glassTest/kotlin/dev/liquiddroid/launcher/GalleryTest.kt) compares direct library renders and Home bindings at the same coordinates on two synthetic backdrops. It also checks the original Pearl and Midnight assets, the crop and the two playback layouts. It measures the held media button, a distant control and the frame after cancellation. The test reads its own Android window through PixelCopy. A component match does not establish whole-screen parity. Omit `--gallery` for the compatibility build.

Before using `--install`, leave the original Home app in the foreground. The harness waits for a stable Home resolver and focus, and checks the Home role holder separately on Android 15+. It installs both debug packages, tests a silent Android media session, exercises playback, seek, session loss, gesture handling including a displaced release without any intermediate moves, native artwork, app selection, icon edit and reset, a silent Home countdown with notification posting off, a cancelled full-distance lock preview swipe, saved clock choices across recreation, returning to a second page and filtered search after opening settings, and checks the original Home resolver. It never grants Home or notification access. Use `--controller-only` for a window-independent check. The optional `--capture` flag writes test screens to the app's private emulator cache. Keep screenshots and logs local.

The lock preview test checks actual Android text layout at 320 dp and 200% scaling, including Fraunces 700 at optical size 104. It rotates the test activity to landscape and checks charging controls, Home while connected, disconnect and role loss. Wake, cable and role signals are test inputs. Android supplies window bounds, keyguard state, battery information and the renderer. The test leaves the device rotation preference, power supply and Home role untouched.

For the optional cross-app check, use a fresh disposable AVD after the smoke suite. Keep the two debug packages installed. The test requires default styling, installs four isolated test packages, selects a small test icon pack through Home settings, checks its fallback and persistence, exercises both modes and reinstalls one fixture. It restores the default style, removes those fixtures and checks the original Home identity. Normal builds exclude the probe module.

```sh
./launcher/gradlew -PliquidHome -PappearanceProbes :probe:assembleDebug
python3 -B launcher/verify_appearance.py --serial emulator-5584 --avd LiquidHomeTest
```

On the fresh GitHub-hosted phone only, `tools/check_alerts.py` first checks that the full listener set, default resolver and Home role survive a deliberate interruption immediately after grant. It then installs an additional test APK with a separate UID. The probe confirms four posts. The harness waits for Home to have focus, grants access to the Alerts component, exercises a real activity intent, a separate private reply receiver, a real progress notification, a countdown and dismissal, and checks that secret, stale and ongoing rows are protected. It revokes access before finishing, removes the probe and checks the original Home. The same hosted fixture separately verifies that posting starts disabled, temporarily grants permission to post the launcher’s own countdown, removes the notification and checks that recreation does not repost it. It revokes posting permission between instrumentation processes and verifies permission, listener and Home state on exit. These Android 15 checks cannot establish promotion or chip appearance on Android 16.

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


Design comparisons included [Olauncher](https://github.com/tanujnotes/Olauncher) for a minimal list and [Omalauncher](https://github.com/SimonSchubert/omalauncher) for prompt-driven actions. The launcher's own local planner and controls use [Blood](https://github.com/anomalyco/blood) and [Rune](https://github.com/anomalyco/rune) as described above.
