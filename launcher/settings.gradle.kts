pluginManagement {
    resolutionStrategy.eachPlugin {
        if (requested.id.id == "com.android.application") {
            useModule("com.android.tools.build:gradle:${requested.version}")
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
// Keep the Android 10 build usable in a clean checkout with the 37.0 SDK.
if (providers.gradleProperty("liquidHome").isPresent) {
    check(file("vendor/liquiddroid/liquiddroid.settings.gradle").isFile) {
        "Run ./launcher/prepare.sh to install the pinned LiquidDroid Compose libraries."
    }
    apply(from = "vendor/liquiddroid/liquiddroid.settings.gradle")
}
rootProject.name = "LiquidHome"

// Separate application UIDs for the optional, emulator-only provider check.
if (providers.gradleProperty("appearanceProbes").isPresent) include(":probe")
