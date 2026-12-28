plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 서명 키는 저장소에 넣지 않는다. 빌드하는 곳에서 환경 변수로 알려 준 경우에만 쓴다.
val keystore: String? = System.getenv("ITDA_KEYSTORE_PATH")?.takeIf { file(it).exists() }
val buildNumber: Int = System.getenv("ITDA_BUILD")?.toIntOrNull() ?: 1

android {
    namespace = "kr.itda"
    compileSdk = 35
    defaultConfig {
        applicationId = "kr.itda"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
    }
    signingConfigs {
        if (keystore != null) create("stable") {
            storeFile = file(keystore)
            storePassword = System.getenv("ITDA_KEYSTORE_PASSWORD")
            keyAlias = "itda"
            keyPassword = System.getenv("ITDA_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            // 압축한 앱을 실제 기기에서 확인하기 전까지는 켜지 않는다
            isMinifyEnabled = false
            // 쓰는 기기(갤럭시, Y700)는 모두 arm64다. 다른 기기용 손글씨 부품까지 넣으면 26MB가 늘어난다
            ndk { abiFilters += "arm64-v8a" }
            signingConfig = signingConfigs.getByName(if (keystore != null) "stable" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // 한글 변환 부품(19MB)을 눌러 담아 설치 파일을 줄인다
    packaging.jniLibs { useLegacyPackaging = true }
    packaging.resources { merges += setOf("META-INF/LICENSE.txt", "META-INF/NOTICE.txt") }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "3g"; it.maxParallelForks = 2 }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", "true")
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
tasks.matching { it.name == "testReleaseUnitTest" }.configureEach { enabled = false }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":core"))
    implementation(project(":kit"))
    implementation(project(":note"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.room.runtime)
    // 동기화를 켤 때 구글의 허락을 받는다
    implementation("com.google.android.gms:play-services-auth:21.5.1")
    ksp(libs.room.compiler)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.robolectric)
    testImplementation(libs.pdfbox.android)
    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}

// 노트의 필기 그림(Android Ink)을 컴퓨터에서도 그린다. note 모듈의 시험과 같은 방법이다
val hostInk by configurations.creating
dependencies {
    hostInk("androidx.ink:ink-nativeloader-jvm:1.0.0@jar")
    testRuntimeOnly(files(hostInk))
}
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "androidx.ink", module = "ink-nativeloader")
    exclude(group = "androidx.ink", module = "ink-nativeloader-android")
}
