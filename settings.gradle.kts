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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "RuneDroid"
include(":liquid", ":gallery")
