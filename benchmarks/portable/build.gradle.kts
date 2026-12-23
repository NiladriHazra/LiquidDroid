plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Only the opt-in benchmark module builds this reference. Resolve a fixed local Git
// object so both renderers use the same compiler, Compose artifacts and signing key.
val reference = providers.exec {
    workingDir(rootProject.projectDir)
    commandLine("git", "show", "e49c08116a207fd2f99b20e5d5bff2d86d8a83ae:portable/src/main/kotlin/dev/runedroid/portable/RuneBackdrop.kt")
}.standardOutput.asText
abstract class GenerateReference : DefaultTask() {
    @get:Input abstract val text: Property<String>
    @get:OutputDirectory abstract val destination: DirectoryProperty

    @TaskAction
    fun prepare() {
        val source = text.get()
        check(source.startsWith("package dev.runedroid.portable\n"))
        destination.get().file("Reference.kt").asFile.apply {
            parentFile.mkdirs()
            writeText(source.replaceFirst("package dev.runedroid.portable", "package dev.liquiddroid.reference"))
        }
    }
}

android {
    namespace = "dev.liquiddroid.bench"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.liquiddroid.bench"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1"
    }
    buildFeatures { compose = true }
    buildTypes {
        // Standalone local workload, never distributed or signed with a gallery key.
        getByName("release") { signingConfig = signingConfigs.getByName("debug") }
    }
}

androidComponents.onVariants { variant ->
    val task = tasks.register<GenerateReference>("generate${variant.name.replaceFirstChar { it.uppercase() }}Reference") {
        text.set(reference)
    }
    variant.sources.kotlin?.addGeneratedSourceDirectory(task, GenerateReference::destination)
}

dependencies {
    implementation(project(":portable"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.11.4")
}
