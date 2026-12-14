plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "io.github.wa_ys.isolandis"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.wa_ys.isolandis"
        minSdk = 23
        targetSdk = 35
        versionCode = 111
        versionName = "1.1.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.guava:guava:33.0.0-android")
    implementation("androidx.webkit:webkit:1.12.1")
    for (module in listOf("exoplayer", "exoplayer-hls", "exoplayer-dash", "ui"))
        implementation("androidx.media3:media3-$module:1.4.1")
}


