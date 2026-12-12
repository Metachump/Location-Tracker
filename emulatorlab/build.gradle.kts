plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    buildFeatures { compose = true }
    sourceSets["main"].java.srcDir("../shared-map/src/main/kotlin")
    sourceSets["main"].assets.srcDir("../app/src/main/assets")
    namespace = "family.tracker.lab"
    compileSdk = 35
    defaultConfig { applicationId = "family.tracker.lab"; minSdk = 29; targetSdk = 35; versionCode = 4; versionName = "0.5.0-alpha.3" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation(project(":core"))
    implementation(platform("com.google.firebase:firebase-bom:34.10.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
}
