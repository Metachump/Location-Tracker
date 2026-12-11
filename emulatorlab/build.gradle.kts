plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "family.tracker.lab"
    compileSdk = 35
    defaultConfig { applicationId = "family.tracker.lab"; minSdk = 29; targetSdk = 35; versionCode = 2; versionName = "0.4.0-alpha.3" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
androidComponents { beforeVariants(selector().withBuildType("release")) { it.enable = false } }
dependencies { implementation(project(":core")) }
