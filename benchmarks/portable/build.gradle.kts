plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.runedroid.bench"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.runedroid.bench"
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

dependencies {
    implementation(project(":portable"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.11.4")
}
