plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.liquiddroid.liquid"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addStaticSourceDirectory("build/rune/kotlin")
    variant.sources.jniLibs?.addStaticSourceDirectory("build/rune/jni")
    variant.sources.resources?.addStaticSourceDirectory("../../docs/licenses")
}

val buildRune = tasks.register<Exec>("buildRune") {
    workingDir(rootDir)
    commandLine("bash", "scripts/android.sh", providers.gradleProperty("runeProfile").getOrElse("release"))
    inputs.files(fileTree("../glass/src"), fileTree("../glass/assets"), file("../glass/Cargo.lock"), file("../glass/Cargo.toml"),
        file("../glass/build.rs"), file("../../scripts/android.sh"), file("../../rust-toolchain.toml"))
    inputs.property("profile", providers.gradleProperty("runeProfile").getOrElse("release"))
    outputs.dir("build/rune")
}
tasks.named("preBuild") { dependsOn(buildRune) }

dependencies {
    api(platform("androidx.compose:compose-bom:2026.09.00"))
    api("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    testImplementation("junit:junit:4.13.2")
}
