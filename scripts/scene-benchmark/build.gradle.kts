plugins { id("com.android.application") }

android {
    namespace = "dev.liquiddroid.benchmark"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addStaticSourceDirectory("build/inputs")
}

dependencies { testImplementation("junit:junit:4.13.2") }

tasks.withType<Test>().configureEach {
    maxHeapSize = "128m"
    systemProperty("scene.samples", layout.buildDirectory.file("host.csv").get().asFile.absolutePath)
}
