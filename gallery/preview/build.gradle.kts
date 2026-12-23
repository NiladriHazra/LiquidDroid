plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.liquiddroid.preview"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "dev.liquiddroid.preview"
        minSdk = 31
        targetSdk = 37
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 1
        versionName = "1.0"
    }
    buildFeatures { compose = true }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// Only the approved gallery artwork belongs in this APK. Private wallpaper overrides
// and the recorder's test manifest and automation stay in the gallery project.
abstract class PreviewArt : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val images: ConfigurableFileCollection
    @get:OutputDirectory abstract val destination: DirectoryProperty

    @TaskAction
    fun prepare() {
        images.files.forEach { file ->
            val directory = if (file.name == "lagoon.jpg") "drawable-nodpi" else file.parentFile.name
            val folder = destination.dir(directory).get().asFile
            folder.mkdirs()
            file.copyTo(folder.resolve(file.name), overwrite = true)
        }
    }
}

androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addStaticSourceDirectory("../src/stage/kotlin")
    if (variant.buildType == "debug") {
        variant.sources.kotlin?.addStaticSourceDirectory("../../tools/android-viewer/android")
    }
    val art = tasks.register<PreviewArt>("prepare${variant.name.replaceFirstChar { it.uppercaseChar() }}Art") {
        images.from(rootProject.file("library/glass/assets/lagoon.jpg"))
        images.from(fileTree("../src/main/res") {
            include("drawable/prism*.xml", "mipmap-anydpi-v26/ic_launcher.xml")
        })
    }
    variant.sources.res?.addGeneratedSourceDirectory(art, PreviewArt::destination)
}

// PreviewLinksTest checks the same component links the Android viewer opens.
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("tools/android-viewer/showcase.mjs"))
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(project(":compose"))
    implementation(project(":portable"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation")
    testImplementation("junit:junit:4.13.2")
}
