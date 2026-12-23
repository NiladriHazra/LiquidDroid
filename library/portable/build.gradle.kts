plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.liquiddroid.portable"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
}

dependencies {
    api("androidx.compose.ui:ui:1.11.4")
    testImplementation("junit:junit:4.13.2")
}
