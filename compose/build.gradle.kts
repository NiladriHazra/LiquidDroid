plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.liquiddroid.compose"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 31 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    api(project(":liquid"))
    // Both are source substitutions. Avoid falling back to older Maven binaries.
    api("io.github.neoruaa.glasmio:glasmio-scaffold")
    api("io.github.neoruaa.glasmio:glasmio-preference")
    testImplementation("junit:junit:4.13.2")
}
