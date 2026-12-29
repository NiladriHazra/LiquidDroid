plugins {
    id("com.android.application") version "9.4.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

android {
    namespace = "dev.liquiddroid.launcher"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.liquiddroid.launcher"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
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
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.11.4")
    implementation("androidx.compose.material3:material3:1.4.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
