pluginManagement {
    resolutionStrategy.eachPlugin {
        if (requested.id.id in listOf("com.android.application", "com.android.library") && requested.version != null) {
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
    repositories {
        google()
        mavenCentral()
    }
}

apply(from = "vendor/liquiddroid/liquiddroid.settings.gradle")
rootProject.name = "LiquidDroidStarter"
