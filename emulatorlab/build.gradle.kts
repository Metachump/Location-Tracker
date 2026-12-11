plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "family.tracker.lab"
    compileSdk = 35
    defaultConfig { applicationId = "family.tracker.lab"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "0.4.0-alpha.2" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }
dependencies { implementation(project(":core")) }
