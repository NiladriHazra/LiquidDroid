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
rootProject.name = "LiquidDroid"
include(":liquid", ":compose", ":gallery", ":portable")
include(":preview")
project(":preview").projectDir = file("gallery/preview")
for (module in listOf("compose", "liquid", "portable")) {
    project(":$module").projectDir = file("library/$module")
}
if (providers.gradleProperty("portableBench").isPresent) {
    include(":portableBench")
    project(":portableBench").projectDir = file("benchmarks/portable")
}

// Resolve all six modules to the same immutable Git dependency. Its current
// source and the binary release have the same version string but different code.
val composeSource = file("dependencies/compose")
check(composeSource.resolve("settings.gradle.kts").isFile) {
    "Initialize the Compose dependency with git submodule update --init --recursive"
}
includeBuild(composeSource) {
    name = "compose-source"
    dependencySubstitution {
        for (component in listOf("core", "icons", "glass", "ui", "preference", "scaffold")) {
            substitute(module("io.github.neoruaa.glasmio:glasmio-$component"))
                .using(project(":glasmio-$component"))
        }
    }
}
