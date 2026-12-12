plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    buildFeatures { compose = true }
    sourceSets["main"].java.srcDir("../shared-map/src/main/kotlin")
    sourceSets["main"].java.srcDir("../regional-map/src/main/kotlin")
    sourceSets["main"].res.srcDir("../regional-map/src/main/res")
    sourceSets["main"].assets.srcDir("../app/src/main/assets")
    namespace = "family.tracker.lab"
    compileSdk = 35
    defaultConfig {
        applicationId = "family.tracker.lab"
        minSdk = 29
        targetSdk = 35
        versionCode = 5
        versionName = "0.5.0-alpha.4"
        testInstrumentationRunner = "family.tracker.lab.OutboxStorageInstrumentation"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation(project(":core"))
    implementation(platform("com.google.firebase:firebase-bom:34.10.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
}
