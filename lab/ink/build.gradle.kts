plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// 서명 키는 저장소에 넣지 않는다. 빌드하는 곳에서 환경 변수로 알려 준 경우에만 쓴다.
val keystore: String? = System.getenv("ITDA_KEYSTORE_PATH")?.takeIf { file(it).exists() }

android {
    namespace = "kr.itda.inktest"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.itda.inktest"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        if (keystore != null) create("stable") {
            storeFile = file(keystore)
            storePassword = System.getenv("ITDA_KEYSTORE_PASSWORD")
            keyAlias = "itda"
            keyPassword = System.getenv("ITDA_KEYSTORE_PASSWORD")
        }
    }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName(if (keystore != null) "stable" else "debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.1")
    testImplementation(libs.robolectric)
    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
}
