plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// A review build can supply a pair of reference images from outside the app.
// Neither the library nor a normal gallery build packages those images.
val reviewArt = providers.gradleProperty("galleryWallpaperDirectory")
abstract class GalleryArt : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val images: ConfigurableFileCollection
    @get:OutputDirectory abstract val destination: DirectoryProperty

    @TaskAction
    fun prepare() {
        val folder = destination.dir("drawable-nodpi").get().asFile
        folder.mkdirs()
        images.files.forEach { input ->
            val drawable = input.name.replace("ios27_wallpaper_", "rune_pearl_")
            input.copyTo(folder.resolve(drawable), overwrite = true)
        }
    }
}
android {
    namespace = "dev.runedroid.gallery"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "dev.runedroid.gallery"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 31
        targetSdk = 37
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 6
        versionName = "0.4.0"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        // Installable local preview that exercises the library's R8 consumer rules.
        create("demo") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}
androidComponents.onVariants { variant ->
    variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/stage/kotlin")
    if (providers.gradleProperty("liquidFrameProbe").orNull == "true") {
        variant.androidTest?.sources?.kotlin?.addStaticSourceDirectory("src/frameProbe/kotlin")
    }
    val useReview = reviewArt.isPresent && variant.buildType != "release"
    val folder = if (useReview) rootProject.file(reviewArt.get()) else project.file("art")
    val prefix = if (useReview) "ios27_wallpaper" else "rune_pearl"
    val prep = tasks.register<GalleryArt>("prepare${variant.name.replaceFirstChar { it.uppercaseChar() }}GalleryArt") {
        images.from(rootProject.file("library/glass/assets/lagoon.jpg"))
        for (tone in listOf("light", "dark")) images.from(folder.resolve("${prefix}_$tone.png"))
    }
    variant.sources.res?.addGeneratedSourceDirectory(prep, GalleryArt::destination)
}
dependencies {
    implementation(project(":compose"))
    implementation("androidx.compose.foundation:foundation-layout")
    implementation("androidx.activity:activity-compose:1.13.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation(project(":portable"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // API 37 removed the hidden InputManager.getInstance used by Espresso 3.7.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.8.0-alpha04")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
