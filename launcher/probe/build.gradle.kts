plugins { id("com.android.application") }

android {
    namespace = "dev.liquiddroid.probe"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.liquiddroid.probe"
        minSdk = 29
        targetSdk = 37
        manifestPlaceholders["launcher"] = true
        manifestPlaceholders["follows"] = true
    }
    flavorDimensions += "identity"
    productFlavors {
        listOf("first", "second", "plain", "hidden", "alerts").forEach { name ->
            create(name) {
                dimension = "identity"
                applicationIdSuffix = ".$name"
                if (name == "plain") manifestPlaceholders["follows"] = false
                if (name == "hidden") manifestPlaceholders["launcher"] = false
            }
        }
    }
}
