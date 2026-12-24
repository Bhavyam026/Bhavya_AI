plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bhavya.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bhavya.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Offline speech recognition engine for the upcoming wake-phrase service.
    implementation("com.alphacephei:vosk-android:0.3.45")

    // Async model setup and audio-processing lifecycle.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Android notification compatibility helpers for the foreground service.
    implementation("androidx.core:core-ktx:1.15.0")
}
