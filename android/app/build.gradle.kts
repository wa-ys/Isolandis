import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "io.github.wa_ys.isolandis"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.wa_ys.isolandis"
        minSdk = 24
        targetSdk = 35
        versionCode = 190
        versionName = "1.9.0"
    }
    packaging.jniLibs.useLegacyPackaging = true
    sourceSets["main"].assets.srcDir("../../app/lookup")
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("extractor"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
val extractor by tasks.registering {
    val output = layout.buildDirectory.file("extractor/yt-dlp")
    val hash = "64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"
    inputs.property("sha256",hash)
    outputs.file(output)
    doLast {
        val file = output.get().asFile
        val data = URI("https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/yt-dlp").toURL().readBytes()
        check(MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it)} == hash)
        file.parentFile.mkdirs()
        file.writeBytes(data)
    }
}
tasks.named("preBuild").configure { dependsOn(extractor) }
dependencies {
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation("com.google.guava:guava:33.0.0-android")
    implementation("androidx.webkit:webkit:1.12.1")
    for (module in listOf("exoplayer", "exoplayer-hls", "exoplayer-dash", "ui"))
        implementation("androidx.media3:media3-$module:1.4.1")
}


