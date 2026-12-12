plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "family.tracker.lab"
    compileSdk = 35
    defaultConfig {
        applicationId = "family.tracker.mapbenchmark"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
    sourceSets["main"].java.srcDir("../regional-map/src/main/kotlin")
    sourceSets["main"].res.srcDir("../regional-map/src/main/res")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }

dependencies {
    implementation("org.maplibre.gl:android-sdk:13.8.0")
}
