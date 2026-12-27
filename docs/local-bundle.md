# Add glass to an Android app

[Download LiquidDroid for Compose](https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Compose-arm64.zip) and extract it into an empty folder. The ZIP contains a small Android app and the libraries it uses. You can run it without cloning the library, installing Rust or building native code.

## Try the starter

1. Open the extracted folder in Android Studio. Use JDK 21 and install Android SDK 37.1.
2. Sync Gradle and run the app on an **arm64 Android 12 or newer** phone or emulator. The first sync downloads Android and Kotlin dependencies from the usual repositories.
3. Toggle night mode, tap **Explore by night**, then tap **Clear Large** and **Return**. The same Kotlin state controls both screens.

The example lives in `src/main/kotlin/dev/liquiddroid/starter/MainActivity.kt`. To build from the extracted folder, run `./gradlew assembleDebug` on macOS or Linux, or `gradlew.bat assembleDebug` on Windows.

## Add it to an existing Compose app

Use an app with Compose enabled, `minSdk` 31 or higher and `compileSdk` 37.1 or higher. This build includes native libraries for `arm64-v8a` only. Keep your app’s other device targets intact. If you also ship other ABIs, try the library in a dedicated arm64 build variant first.

## Upgrade from 0.2

The library package changed in 0.3. Keep your app ID, state and callbacks. The gallery keeps its original Android app ID so it can update in place.

1. In a clean branch, replace the old `vendor/runedroid/` installation with the new `vendor/liquiddroid/` folder. Follow [Manual Gradle setup](#manual-gradle-setup) to replace the settings script and switch the dependency to `implementation(liquiddroid.compose)`. Remove any standalone gallery renderer AAR from your dependencies. The Compose bundle already includes it.
2. Change your library imports from `dev.runedroid.compose` and `dev.runedroid.liquid` to `dev.liquiddroid.compose` and `dev.liquiddroid.liquid`. Rename the app host to `LiquidDroidApp` and the native scene composable to `LiquidDroid`. Single controls such as `LiquidButton` keep their names.
3. Sync Gradle, compile your debug and minified release builds, then check navigation, saved state, TalkBack and touch feedback on a phone. For a standalone native integration, replace its previous AAR instead of adding the Compose dependency.

## Match an iOS app

If you already have SwiftUI and Android apps, point your agent at `AGENTS.md` in this package. For example, use the following prompt with your paths.

> Read the LiquidDroid AGENTS.md and use liquiddroid-port. Treat ../iOS as a read-only reference. Compare it with ../Android across app and features/settings. Adapt the confirmed matches, starting with shared controls. Handle the remaining cases in one pass, preserve the existing Android logic and verify the build and interactions. Summarize unresolved product decisions together.

To preview locally, set `LD` to the extracted folder. Run this command from your Android project, choosing a new private report path.

```sh
python3 "$LD/adopt.py" --ios ../iOS --project . --module app --report ../private-plan.json
```

Review the locations and actions. Use the same options with `--apply` in place of `--report ../private-plan.json`. The [paired example](https://github.com/NiladriHazra/LiquidDroid/tree/v0.3.0/examples/paired) covers IDs, styles, manual reviews and a calendar conversion. The ZIP includes these files under `examples/paired/`.

## Adopt controls across an app

Extract the ZIP outside your project. In a clean Git working tree, open a terminal in the Android project root. Set `LD` to the extracted folder. The installer needs Python 3.9 or newer and Kotlin DSL build files.

```sh
LD="$HOME/Downloads/LiquidDroid-Compose-arm64"
python3 "$LD/adopt.py" --project .
```

Read the preview. It lists source locations, planned edits and calls that need review. When the selection looks right, apply it and build.

```sh
python3 "$LD/adopt.py" --project . --apply
git diff
./gradlew :app:assembleDebug
```

The installer checks the package inventory, copies the local libraries to `vendor/liquiddroid/` and adds the Gradle settings and dependency. It scans `app/src/main/kotlin` and `app/src/main/java` for Kotlin source files. It uses one shared host for a conventional `setContent { AppTheme { … } }` entry point. It leaves your callbacks, navigation graph, content and state in place. It never runs Gradle or changes device support. Keep the new vendor files alongside the edits, or restore the same verified files before your CI build.

| Goal | Options to add to either command |
| --- | --- |
| Multiple Android modules | `--module app --module features/player` |
| A project with the app at its root | `--module .` |
| Just switches on one screen | `--only Switch --file app/src/main/kotlin/example/Settings.kt` |
| Buttons and sliders in a module | `--module features/editor --only Button --only Slider` |
| Keep the activity root untouched | `--controls-only` |
| Install without changing any source | `--setup-only` |

The standard Material 3 button, tonal, outlined, text, elevated and four icon button variants, switches and value sliders have compatible adapters. So do the parts that shape a screen: `Scaffold`, the four top app bars, `BottomAppBar`, `NavigationBar`, `NavigationRail`, `ModalDrawerSheet`, fixed tab rows, `ModalBottomSheet`, `AlertDialog`, `DropdownMenu`, the date and time picker dialogs, `SnackbarHost` and the floating action buttons. Chips, icon toggle buttons, single-choice segmented buttons and text fields are covered too. Text fields get a soft fill rather than glass, so typed text stays readable. A clean import can change once for the entire file. Mixed files use qualified calls so custom styling stays intact. Selecting a file or control type leaves the activity root alone.

The scanner reads Kotlin syntax. It cannot resolve every name across a project. Check the diff, compile, and try the affected screens. A custom overload, app-specific design system, XML layout, search bar, scrollable tab row, range slider or multiple-choice segmented row needs a separate decision. Material's own date and time pickers keep working inside the glass dialogs. For shared components, start in your design-system module so all callers inherit the change.

Two things to know before you upgrade or convert. A file with star imports from both `androidx.compose.material3` and `dev.liquiddroid.compose.material3` now has two candidates for names such as `Scaffold`, so import the one you want by name. Bar, tab and segment labels are composed more than once, so keep effects such as analytics out of them. A call that passes its own `interactionSource` stays on Material, except for text fields.

### Let pages scroll beneath the glass

A bar looks like glass only when something passes behind it. If a list sits inside `Modifier.padding(innerPadding)`, move the padding into the list.

```kotlin
Scaffold(bottomBar = { AppBottomBar() }) { innerPadding ->
    LazyColumn(contentPadding = innerPadding) { … }
}
```

### One shared host

If the preview flags a custom entry point, put the wrapper inside your app’s theme. Keep each activity’s navigation graph where it is.

```kotlin
import dev.liquiddroid.compose.LiquidDroidApp

AppTheme {
    LiquidDroidApp {
        AppNavHost()
    }
}
```

The host preserves your Material colors, typography and shapes by default. Pass `preserveMaterialTheme = false` to use the LiquidDroid palette and typography. The host supplies a uniform surface, shared settings and haptics. It cannot intercept custom drawing or replace other controls by itself. Use `LiquidGlassHost` for live content behind glass.

### One control

After setup, change the import in a file containing a standard Material 3 button. Keep the original call. For a single instance in a mixed file, use an alias.

```kotlin
import dev.liquiddroid.compose.material3.Button as GlassButton

GlassButton(onClick = onSave, enabled = canSave) {
    Text("Save")
}
```

This button works in an existing Material theme without an app wrapper. An individual `LiquidButton` inside a live host gives you more control over size, style and loading.

### Ask an agent to do it

> Use the extracted LiquidDroid Compose package at [path]. Check that this is a compatible Kotlin Compose app and find our shared UI modules. Preview adopt.py in the Android project root for those modules. Review its changes, apply supported controls, and preserve our app theme, callbacks, state, semantics, navigation and platform support. Where it flags a custom root, add one LiquidDroidApp inside our theme. Show me every skipped item. Build the affected modules and test a button, switch, slider and navigation before handing it back.

To try one action, add `Use --setup-only and replace only the Save action on the editor screen. Leave every other call unchanged.`

### Manual Gradle setup

Use this path if your team manages dependencies centrally or prefers a manual setup.

Copy **only `vendor/liquiddroid/`** from the extracted starter to the same path beside your app’s `settings.gradle.kts`. Keep the directory intact, including the notices.

**1. In `settings.gradle.kts`**, add this top-level line after the existing plugin and repository blocks.

```kotlin
apply(from = "vendor/liquiddroid/liquiddroid.settings.gradle")
```

**2. In the app module’s `build.gradle.kts`**, add this dependency to the existing block.

```kotlin
dependencies {
    implementation(liquiddroid.compose)
}
```

**3. In your screen**, give the host the content that should show through the glass. Draw actions over it. Keep the callback in your existing view model or screen.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidGlassHost

@Composable
fun GlassActions(onSave: () -> Unit, screen: @Composable () -> Unit) {
    LiquidGlassHost(Modifier.fillMaxSize(), backdrop = { screen() }) {
        LiquidButton(
            title = "Save",
            onClick = onSave,
            modifier = Modifier.align(Alignment.BottomCenter)
                .navigationBarsPadding().padding(20.dp).width(180.dp),
        )
    }
}
```

Pass your real screen in place of `screen()`. A list, image or canvas drawn inside that slot moves under the button. A separate video surface, camera preview or Rune window has its own compositor and cannot provide this host’s backdrop.

## Ask a coding assistant

Paste this into your mobile project after copying the folder.

> Read vendor/liquiddroid/liquiddroid.settings.gradle and inspect this app’s build files. Check for Compose, Android SDK 37.1 or later, minimum SDK 31 and arm64 support. Stop and explain any compatibility issue before changing device support or build versions. Apply the settings script once and add implementation(liquiddroid.compose). On the screen I name, wrap the existing scroll content in LiquidGlassHost and replace the primary action with LiquidButton. Keep the same callback, state, insets, labels and navigation. Make no other screen changes. Build the app, test the action and check light and dark mode.

## Setup details

- The prebuilt example uses Gradle 9.6.0, Android Gradle Plugin 9.4.1 and Kotlin Compose 2.4.21. Check the example build file for the compile SDK minor version syntax.
- The [settings script](https://github.com/NiladriHazra/LiquidDroid/blob/v0.4.0/scripts/liquiddroid.settings.gradle) registers the local Maven repository for exactly eight modules and creates a `liquiddroid` version catalog. Keep `google()` and `mavenCentral()`. Avoid a second catalog with that name or a different version of the same renderer.
- This setup uses repositories declared in settings. If project-level repositories take precedence in your build, register the same local Maven directory there or use your team’s private mirror.
- If your team manages repositories manually, mirror the `maven/` directory from the vendor folder to your private repository. Use the exact coordinate from `coordinate.txt`. Keep the source revision, transitive dependency versions and notices together.
- For CI, restore the verified ZIP from your private artifact store before Gradle sync. To upgrade, replace `vendor/liquiddroid/` as a unit. The APK is a separate gallery app. The standalone AAR only supplies the Rune path.

## Build a new package from source

In a LiquidDroid checkout with the [build tools](https://github.com/NiladriHazra/LiquidDroid#build-from-source) installed, run

```sh
git submodule update --init --recursive
python3 scripts/export-compose.py
```

The exporter writes `build/deliverables/LiquidDroid-Compose-arm64.zip`. Each local export gets a fresh coordinate. The ZIP carries the wrapper, starter, photo, eight release AARs, Gradle metadata, Maven POMs, licenses and source pin. Nothing is published to a registry by this command.
