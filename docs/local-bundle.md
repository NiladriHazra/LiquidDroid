# Use the Compose library in a separate Android app

The local ZIP includes eight release AARs, Maven POMs, Gradle module metadata and notices. It targets Android 12 or later on arm64-v8a. Use the same toolchain as the library for the first build, including JDK 21, Kotlin Compose 2.4.21, AGP 9.4.1 and Android SDK 37.1. Other AndroidX and Maven dependencies resolve through the app's normal repositories.

## Build the package

From the RuneDroid checkout, follow the Android build setup, then run

```sh
git submodule update --init --recursive
python3 scripts/export-compose.py
```

This creates `build/deliverables/RuneDroid-Compose-arm64.zip`. The script generates release metadata locally. It does not publish to a server or change the user's Maven repository. Each export has a fresh version. The source dependency version also includes its Git revision.

## Connect the app

Extract the ZIP into `vendor/runedroid/` under the app's Gradle root. Keep that directory local. In `settings.gradle.kts`, add the exclusive repository inside the existing dependency repositories block.

```kotlin
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository {
                maven { url = settingsDir.resolve("vendor/runedroid/maven").toURI() }
            }
            filter {
                includeGroup("dev.runedroid")
                includeGroup("io.github.neoruaa.glasmio")
            }
        }
        google()
        mavenCentral()
    }
}
```

In the Compose application's `build.gradle.kts`, set the minimum SDK and native architecture, then read the coordinate from the same package.

```kotlin
android {
    defaultConfig {
        minSdk = 31
        ndk {
            abiFilters.clear()
            abiFilters += "arm64-v8a"
        }
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(rootProject.file("vendor/runedroid/coordinate.txt").readText().trim())
}
```

This example targets an arm64-only app. If you ship other architectures, put this bundle in an arm64 product flavor and check the final APK splits. Loading the native renderer on an unsupported ABI will fail.

Remove any previous direct dependencies on these eight modules and any source substitutions for them. The Compose entry point provides the native Rune library and its consumer rules transitively. Applying a second copy can introduce duplicate classes or conflicting native binaries. To update, replace the extracted directory as a unit.

## Assets and notices

This is a local development package. Keep the included licenses and `compose-source/THIRD_PARTY_NOTICES.md` with it. The selected symbols, listening artwork and message reactions have separate terms. Review those terms before distributing an app. The native library includes the original Lagoon image. The bundle excludes the comparison wallpapers and SF Pro fonts. The icon catalog follows the build's source selection. An application using additional names can supply its own icon resolver.
