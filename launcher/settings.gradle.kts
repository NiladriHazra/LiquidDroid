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
// A prepared checkout always builds the gallery implementation, including
// Android Studio Run. Explicit -PliquidHome fails if preparation was skipped.
val bundle = file("vendor/liquiddroid/liquiddroid.settings.gradle")
val gallery = providers.gradleProperty("liquidHome").orNull?.let { it != "false" } ?: bundle.isFile
if (gallery) {
    check(bundle.isFile) {
        "Run ./launcher/prepare.sh to install the pinned LiquidDroid Compose libraries."
    }
    apply(from = "vendor/liquiddroid/liquiddroid.settings.gradle")
} else {
    logger.lifecycle("Liquid Home compatibility build. Run ./launcher/prepare.sh for LiquidDroid Compose.")
}
rootProject.name = "LiquidHome"

// Separate application UIDs for the optional, emulator-only provider check.
if (providers.gradleProperty("appearanceProbes").isPresent) include(":probe")
