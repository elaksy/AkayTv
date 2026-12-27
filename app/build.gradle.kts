plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.akay.tv"
    compileSdk = 36
    signingConfigs {
        // Sabit imza anahtarı yalnızca GitHub'ın gizli değişkenlerinden gelir (depoda saklanmaz).
        val ks = System.getenv("KEYSTORE_FILE")
        if (ks != null) create("akay") {
            storeFile = file(ks); storePassword = System.getenv("KEYSTORE_PASS"); keyAlias = "akaytv"; keyPassword = System.getenv("KEYSTORE_PASS")
        }
    }
    defaultConfig {
        applicationId = "com.akay.tv"
        minSdk = 23
        targetSdk = 34
        val code = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = code
        versionName = "1.0.$code"
        buildConfigField("String", "TMDB_KEY", "\"" + (System.getenv("TMDB_KEY") ?: "") + "\"")   // CI gizli değişkeninden gömülür; depoda yok
        ndk { abiFilters += ((project.findProperty("abis") as String?)?.split(",") ?: listOf("arm64-v8a", "armeabi-v7a")) }   // FFmpeg eklentisi yalnızca bu iki mimaride: APK küçük kalır
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        debug { signingConfigs.findByName("akay")?.let { signingConfig = it } }
        release { isMinifyEnabled = false; signingConfigs.findByName("akay")?.let { signingConfig = it } }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.10.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.10.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.10.1")
    implementation("androidx.media3:media3-ui:1.10.1")
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")   // AC3/EAC3/DTS vb. ses biçimleri için yedek çözücü
    implementation("androidx.media3:media3-cast:1.10.1")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    implementation("com.google.android.gms:play-services-cast-framework:21.5.0")
}
