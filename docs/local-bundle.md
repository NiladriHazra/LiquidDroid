# Add glass to an Android app

[Download RuneDroid for Compose](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/releases/download/v0.1.0/RuneDroid-Compose-arm64.zip) and extract it into an empty folder. The ZIP contains a small Android app and the libraries it uses. You can run it without cloning the library, installing Rust or building native code.

## Try the starter

1. Open the extracted folder in Android Studio. Use JDK 21 and install Android SDK 37.1.
2. Sync Gradle and run the app on an **arm64 Android 12 or newer** phone or emulator. The first sync downloads Android and Kotlin dependencies from the usual repositories.
3. Toggle night mode, tap **Explore by night**, then tap **Clear Large** and **Return**. The same Kotlin state controls both screens.

The example lives in `src/main/kotlin/dev/runedroid/starter/MainActivity.kt`. To build from the extracted folder, run `./gradlew assembleDebug` on macOS or Linux, or `gradlew.bat assembleDebug` on Windows.

## Add it to an existing Compose app

Use an app with Compose enabled, `minSdk` 31 or higher and `compileSdk` 37.1 or higher. This build includes native libraries for `arm64-v8a` only. Keep your app’s other device targets intact. If you also ship other ABIs, try the library in a dedicated arm64 build variant first.

Copy **only `vendor/runedroid/`** from the extracted starter to the same path beside your app’s `settings.gradle.kts`. Keep the directory intact, including the notices.

**1. In `settings.gradle.kts`**, add this top-level line after the existing plugin and repository blocks.

```kotlin
apply(from = "vendor/runedroid/runedroid.settings.gradle")
```

**2. In the app module’s `build.gradle.kts`**, add this dependency to the existing block.

```kotlin
dependencies {
    implementation(runedroid.compose)
}
```

**3. In your screen**, give the host the content that should show through the glass. Draw actions over it. Keep the callback in your existing view model or screen.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.LiquidButton
import dev.runedroid.compose.LiquidGlassHost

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

> Read vendor/runedroid/runedroid.settings.gradle and inspect this app’s build files. Check for Compose, Android SDK 37.1 or later, minimum SDK 31 and arm64 support. Stop and explain any compatibility issue before changing device support or build versions. Apply the settings script once and add implementation(runedroid.compose). On the screen I name, wrap the existing scroll content in LiquidGlassHost and replace the primary action with LiquidButton. Keep the same callback, state, insets, labels and navigation. Make no other screen changes. Build the app, test the action and check light and dark mode.

## Setup details

- The prebuilt example uses Gradle 9.6.0, Android Gradle Plugin 9.4.1 and Kotlin Compose 2.4.21. Check the example build file for the compile SDK minor version syntax.
- The [settings script](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass/blob/v0.1.0/scripts/runedroid.settings.gradle) registers the local Maven repository for exactly eight modules and creates a `runedroid` version catalog. Keep `google()` and `mavenCentral()`. Avoid a second catalog with that name or a different version of the same renderer.
- This setup uses repositories declared in settings. If project-level repositories take precedence in your build, register the same local Maven directory there or use your team’s private mirror.
- If your team manages repositories manually, mirror the `maven/` directory from the vendor folder to your private repository. Use the exact coordinate from `coordinate.txt`. Keep the source revision, transitive dependency versions and notices together.
- For CI, restore the verified ZIP from your private artifact store before Gradle sync. To upgrade, replace `vendor/runedroid/` as a unit. The APK is a separate gallery app. The standalone AAR only supplies the Rune path.

## Build a new package from source

In a RuneDroid checkout with the [build tools](https://github.com/NiladriHazra/RuneDroid-Liquid-Glass#build-from-source) installed, run

```sh
git submodule update --init --recursive
python3 scripts/export-compose.py
```

The exporter writes `build/deliverables/RuneDroid-Compose-arm64.zip`. Each local export gets a fresh coordinate. The ZIP carries the wrapper, starter, photo, eight release AARs, Gradle metadata, Maven POMs, licenses and source pin. Nothing is published to a registry by this command.
