plugins {
    id("com.android.application") version "9.4.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

val liquidHome = extensions.findByType(VersionCatalogsExtension::class.java)
    ?.catalogNames?.contains("liquiddroid") == true

android {
    namespace = "dev.liquiddroid.launcher"
    if (liquidHome) {
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_21
            targetCompatibility = JavaVersion.VERSION_21
        }
        // The Compose host draws into Android's canvas. No native Rune SurfaceView
        // is instantiated, so the same APK runs on ARM phones and x86_64 test devices.
        packaging.jniLibs.excludes.add("**/libliquiddroid_glass.so")
        sourceSets["androidTest"].kotlin.directories.add("src/glassTest/kotlin")
    } else {
        compileSdk = 37
    }
    sourceSets["main"].kotlin.directories.add(if (liquidHome) "src/glass/kotlin" else "src/compat/kotlin")
    defaultConfig {
        applicationId = "dev.liquiddroid.launcher"
        minSdk = if (liquidHome) 31 else 29
        targetSdk = 37
        versionCode = 2
        versionName = if (liquidHome) "1.1" else "1.1-compat"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    // Only the two checked-in Rune Pearl wallpapers and the original Lagoon photo.
    sourceSets["main"].assets.directories.add("../gallery/art")
    sourceSets["main"].assets.directories.add("../library/glass/assets")
    // Compile the standalone Rune backdrop directly. No root build or shared outputs.
    sourceSets["main"].kotlin.directories.add("../library/portable/src/main/kotlin")
}

dependencies {
    if (liquidHome) {
        val catalog = project.extensions.getByType<VersionCatalogsExtension>().named("liquiddroid")
        implementation(catalog.findLibrary("compose").get())
    }
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.11.4")
    implementation("androidx.compose.material3:material3:1.4.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
